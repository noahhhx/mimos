import assert from "node:assert/strict";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { gunzipSync } from "node:zlib";
import { after, it } from "node:test";

import * as Sentry from "@sentry/node";

import { onRequestError, register } from "../src/instrumentation.ts";

const envelopes: string[] = [];
const tracker = createServer((request, response) => {
  const chunks: Buffer[] = [];
  request.on("data", (chunk: Buffer) => chunks.push(chunk));
  request.on("end", () => {
    const body = Buffer.concat(chunks);
    envelopes.push((request.headers["content-encoding"] === "gzip" ? gunzipSync(body) : body).toString());
    response.writeHead(200).end("{}");
  });
});

after(() => {
  tracker.close();
});

it("reports a server error to the tracker without the request that caused it", async () => {
  await new Promise<void>((resolve) => tracker.listen(0, "127.0.0.1", resolve));
  process.env.NEXT_RUNTIME = "nodejs";
  process.env.SENTRY_DSN = `http://key@127.0.0.1:${(tracker.address() as AddressInfo).port}/1`;
  delete process.env.OTEL_EXPORTER_OTLP_ENDPOINT;

  await register();
  await onRequestError(new Error("recipe page failed"), {} as never, {} as never);
  await Sentry.flush(5000);

  const reported = envelopes.find((envelope) => envelope.includes("recipe page failed"));
  assert.ok(reported, `an envelope with the error, got ${envelopes.length} envelopes`);
  assert.ok(!reported.includes('"request"'));
  assert.ok(!reported.includes("breadcrumbs"));
});
