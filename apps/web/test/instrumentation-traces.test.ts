import assert from "node:assert/strict";
import { createServer, type IncomingHttpHeaders } from "node:http";
import type { AddressInfo } from "node:net";
import { after, it } from "node:test";

import { context, trace } from "@opentelemetry/api";

import { register } from "../src/instrumentation.ts";

const seen: { url: string; headers: IncomingHttpHeaders; body: string }[] = [];
const server = createServer((request, response) => {
  const chunks: Buffer[] = [];
  request.on("data", (chunk: Buffer) => chunks.push(chunk));
  request.on("end", () => {
    seen.push({
      url: request.url ?? "",
      headers: request.headers,
      body: Buffer.concat(chunks).toString("latin1"),
    });
    response.writeHead(200).end("{}");
  });
});

after(() => {
  server.close();
});

it("exports traces over OTLP and sends the traceparent to the API", async () => {
  await new Promise<void>((resolve) => server.listen(0, "0.0.0.0", resolve));
  const origin = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  process.env.NEXT_RUNTIME = "nodejs";
  process.env.OTEL_EXPORTER_OTLP_ENDPOINT = `${origin}/collector`;
  // Not localhost, so only API_SERVER_URL makes the fetch carry the trace.
  process.env.API_SERVER_URL = `http://127.0.0.2:${(server.address() as AddressInfo).port}`;
  delete process.env.SENTRY_DSN;

  await register();
  const span = trace.getTracer("test").startSpan("page");
  await context.with(trace.setSpan(context.active(), span), () =>
    fetch(`${process.env.API_SERVER_URL}/api/v1/public/recipes`).then((response) => response.text()),
  );
  span.end();
  const shared = trace.getTracer("test").startSpan("GET /shared/s3cr3t-token", {
    attributes: {
      "http.target": "/shared/s3cr3t-token?x=1",
      "http.url": `${process.env.API_SERVER_URL}/api/v1/public/shared-recipes/s3cr3t-token`,
    },
  });
  shared.end();

  const api = seen.find((request) => request.url === "/api/v1/public/recipes");
  assert.match(String(api?.headers.traceparent), /^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/);
  assert.ok(String(api?.headers.traceparent).includes(span.spanContext().traceId));
  const exported = await waitFor(() => seen.find((request) => request.url === "/collector/v1/traces"));
  assert.ok(exported, "spans reach the collector at /v1/traces under the endpoint");

  const sent = await waitFor(() => seen.find((request) => request.body.includes("GET /shared/")));
  assert.ok(sent, "the share page's span reaches the collector");
  assert.ok(sent.body.includes("GET /shared/{token}"), "its name has the placeholder");
  assert.ok(sent.body.includes("/shared/{token}?x=1"), "and so do its attributes");
  assert.ok(sent.body.includes("/shared-recipes/{token}"));
  assert.ok(!seen.some((request) => request.body.includes("s3cr3t-token")), "no export carries the token");
});

async function waitFor<T>(find: () => T | undefined, ms = 10_000): Promise<T | undefined> {
  const deadline = Date.now() + ms;
  while (Date.now() < deadline) {
    const found = find();
    if (found) return found;
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  return undefined;
}
