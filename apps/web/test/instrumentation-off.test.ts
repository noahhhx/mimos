import assert from "node:assert/strict";
import { it } from "node:test";

import { trace } from "@opentelemetry/api";
import * as Sentry from "@sentry/node";

import { onRequestError, register } from "../src/instrumentation.ts";

it("starts nothing and sends nothing until the operator sets a variable", async () => {
  process.env.NEXT_RUNTIME = "nodejs";
  delete process.env.SENTRY_DSN;
  delete process.env.OTEL_EXPORTER_OTLP_ENDPOINT;
  const provider = trace.getTracerProvider();

  await register();
  await onRequestError(new Error("boom"), {} as never, {} as never);

  assert.equal(trace.getTracerProvider(), provider);
  assert.equal(Sentry.getClient(), undefined);
});

it("treats blank variables as unset", async () => {
  process.env.NEXT_RUNTIME = "nodejs";
  process.env.SENTRY_DSN = "  ";
  process.env.OTEL_EXPORTER_OTLP_ENDPOINT = "";

  await register();

  assert.equal(Sentry.getClient(), undefined);
});
