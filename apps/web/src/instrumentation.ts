import type { Instrumentation } from "next";

import { NO_PERSONAL_DATA, scrubEvent } from "./lib/error-scrub.ts";
import { publicConfigFromEnv } from "./lib/public-config.ts";
import { RedactShareTokens } from "./lib/redact-spans.ts";

/**
 * Observability for the server (ADR-0043), each part only when the operator
 * sets its variable, so a stock install loads none of it:
 *
 * - OTEL_EXPORTER_OTLP_ENDPOINT: traces over OTLP, and the traceparent of
 *   the server's fetches to the API.
 * - SENTRY_DSN: errors, to any Sentry-protocol tracker. No tracing here:
 *   traces go over OTLP, and the Sentry SDK starts no OpenTelemetry setup.
 */
export async function register() {
  if (process.env.NEXT_RUNTIME !== "nodejs") return;

  if (process.env.OTEL_EXPORTER_OTLP_ENDPOINT?.trim()) {
    const { registerOTel } = await import("@vercel/otel");
    // The server reaches the API at API_SERVER_URL (ADR-0012). Only localhost
    // gets the trace by default, and the API is another host.
    const api = process.env.API_SERVER_URL?.trim() || publicConfigFromEnv(process.env).apiUrl;
    registerOTel({
      serviceName: "mimos-web",
      instrumentationConfig: { fetch: { propagateContextUrls: [api] } },
      // The redaction runs before the exporter's own processor queues a span.
      spanProcessors: [new RedactShareTokens(), "auto"],
    });
  }

  const dsn = process.env.SENTRY_DSN?.trim();
  if (dsn) {
    const Sentry = await import("@sentry/node");
    Sentry.init({
      dsn,
      release: process.env.SENTRY_RELEASE?.trim() || undefined,
      dataCollection: NO_PERSONAL_DATA,
      beforeSend: scrubEvent,
      beforeBreadcrumb: () => null,
      // Spans are off, and the standalone output leaves the hooks' files out.
      enableRuntimeChannelInjection: false,
    });
  }
}

/** Server components, route handlers and the like that throw. */
export const onRequestError: Instrumentation.onRequestError = async (error) => {
  if (process.env.NEXT_RUNTIME !== "nodejs" || !process.env.SENTRY_DSN?.trim()) return;
  const Sentry = await import("@sentry/node");
  Sentry.captureException(error);
};
