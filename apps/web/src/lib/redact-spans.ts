import type { ReadableSpan, SpanProcessor } from "@opentelemetry/sdk-trace-base";

import { redactShareToken } from "./share.ts";

/**
 * Keeps a share link's token out of traces (ADR-0043). Next.js names a
 * request's span after its address, and the URL attributes of the span and of
 * its fetches to the API carry it too. It runs before the exporter queues the
 * span, so only the redacted span ever leaves the server.
 */
export class RedactShareTokens implements SpanProcessor {
  onStart(): void {}

  onEnd(span: ReadableSpan): void {
    (span as { name: string }).name = redactShareToken(span.name);
    const attributes = span.attributes as Record<string, unknown>;
    for (const [key, value] of Object.entries(attributes)) {
      if (typeof value === "string") attributes[key] = redactShareToken(value);
    }
  }

  forceFlush(): Promise<void> {
    return Promise.resolve();
  }

  shutdown(): Promise<void> {
    return Promise.resolve();
  }
}
