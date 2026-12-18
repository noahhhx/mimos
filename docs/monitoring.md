# Monitoring

Mimos can show you its metrics, traces, errors, and logs in the tools you
already run. All of it is opt-in: nothing leaves your server until you set
a variable, and nothing is ever sent to the Mimos project or to any
service you didn't choose.

| You want            | Set                                          | Speaks                       |
| ------------------- | -------------------------------------------- | ---------------------------- |
| Metrics             | nothing: point Prometheus at the API         | Prometheus                   |
| Traces              | `OTEL_EXPORTER_OTLP_ENDPOINT` in `.env`      | OTLP over HTTP               |
| Errors              | `SENTRY_DSN` in `.env`                       | Sentry (GlitchTip works too) |
| Logs                | nothing: they are JSON on stdout             | any log shipper              |

Set the variables in `.env` next to `compose.yml` and run
`docker compose up -d`. An empty value means off.

## Metrics

The API serves Prometheus metrics at `/actuator/prometheus`, with its
health details at `/actuator/health`, on port 8082 inside the compose
network. That port is **not published**, because the API's own port is on
a public hostname and metrics don't belong there. Don't publish 8082 to
the internet. The API's own port still answers `/actuator/health` with a
bare `{"status":"UP"}`, which is what the compose health check reads.

The easiest scraper runs in the same compose project. Add it to
`compose.yml`, or to a `compose.override.yml`:

```yaml
services:
  prometheus:
    image: prom/prometheus
    volumes:
      - ./prometheus.yml:/etc/prometheus/prometheus.yml:ro
```

with this `prometheus.yml` next to it:

```yaml
scrape_configs:
  - job_name: mimos-api
    metrics_path: /actuator/prometheus
    static_configs:
      - targets: ["api:8082"]
```

A scraper on another machine needs a route to the port. Publish it on a
private address only, such as a VPN or LAN interface:

```yaml
services:
  api:
    ports:
      - "10.0.0.5:8082:8082"
```

[Grafana Alloy](https://grafana.com/docs/alloy/) scrapes the same way and
forwards to any backend:

```alloy
prometheus.scrape "mimos_api" {
  targets      = [{"__address__" = "api:8082"}]
  metrics_path = "/actuator/prometheus"
  forward_to   = [prometheus.remote_write.default.receiver]
}
```

What you get:

- **HTTP server:** `http_server_requests_seconds_*`, by method, route
  template, and status. Health probes and scrapes aren't counted.
- **HTTP client:** `http_client_requests_seconds_*` for the calls the API
  makes to your plugins. Calls to intervals.icu and Open Food Facts are
  left out, so no trace header reaches them.
- **Database:** `hikaricp_connections_*`, the connection pool.
- **JVM and process:** `jvm_memory_*`, `jvm_gc_*`, `jvm_threads_*`,
  `process_cpu_*`, `process_uptime_seconds`.
- **intervals.icu:** `mimos_intervals_sync_total` by `outcome`: `synced`,
  `refused` (a revoked key), `rate_limited`, or `failed`. A rising
  `failed` means intervals.icu can't be reached.
- **AI agents:** `mimos_mcp_tool_calls_total` by `tool` and `outcome`
  (`ok` or `error`).

## Traces

Set `OTEL_EXPORTER_OTLP_ENDPOINT` to an OTLP collector's HTTP address,
such as `http://alloy:4318` (4318 is OTLP over HTTP; 4317 is gRPC and
doesn't work here). Both the API and the web server send traces, and they
join: a page the web server renders shows its call to the API as one
trace. A `traceparent` header from your proxy is continued, and the trace
and span IDs appear in the API's log lines. The API passes the trace on to
your plugins and never to intervals.icu or Open Food Facts. A shared
recipe's secret in a request address is replaced with `{token}` in the
spans.

The API samples every request. To sample less, add
`MANAGEMENT_TRACING_SAMPLING_PROBABILITY` (such as `0.1`) to the `api`
service. Other standard `OTEL_*` variables, such as
`OTEL_EXPORTER_OTLP_HEADERS` for a collector that needs a token, work when
you add them to both the `api` and `web` services.

An Alloy collector that forwards traces to Tempo:

```alloy
otelcol.receiver.otlp "default" {
  http { endpoint = "0.0.0.0:4318" }
  output { traces = [otelcol.exporter.otlp.tempo.input] }
}

otelcol.exporter.otlp "tempo" {
  client {
    endpoint = "tempo:4317"
    tls { insecure = true }
  }
}
```

Mimos sends traces only. Metrics go through Prometheus and logs stay on
stdout.

## Errors

Set `SENTRY_DSN` to the address a Sentry-compatible tracker gives your
project: [GlitchTip](https://glitchtip.com) and self-hosted
[Sentry](https://develop.sentry.dev/self-hosted/) both work. The API and
the web server report unhandled errors with a stack trace and the app's
version. Reports leave out the request address, the person who made it,
and everything leading up to the error, because a shared recipe's address
holds its secret. The error message stays, and can quote a value from a
failed database query.

The browser and the Android app report to the same DSN. The web app
publishes it in `/runtime-config.json`, where they read it. A DSN only
lets a sender submit errors, so publishing it is safe. The Android app
reads it when it connects: people already connected report after they
connect again.

Nothing else is collected: no performance data, session recordings, or
usage analytics. Browser stack traces are minified, since source maps
aren't uploaded, and the Android app's release stack traces are
obfuscated, since its mapping file isn't uploaded either.

## Logs

The API logs one JSON object per line, in the Elastic Common Schema.
Each line carries `requestId` (the `X-Request-Id` the API echoes),
`traceId`, and `spanId`, and the access line adds `method`, `path`,
`status`, and `durationMs`. Ship stdout with the agent you already run:
Alloy, Promtail, or Vector, for example. Mimos has no log exporter of its
own.

To read plain lines instead, remove `LOGGING_STRUCTURED_FORMAT_CONSOLE`
from the `api` service in `compose.yml`.
