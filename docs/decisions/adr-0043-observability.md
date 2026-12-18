# ADR-0043: Opt-in observability for operators

- Status: Accepted
- Date: 2026-12-18
- Amends: the crash-reporting clause of
  [ADR-0029](adr-0029-android-app.md)

## Context

Whoever runs a Mimos server is blind when it misbehaves: the API's health
is one yes or no, a slow page leaves no trace, and an exception shows up
only if someone reads the log. Operators already run monitoring for their
other services, and want Mimos to join it.

Two constraints from earlier decisions apply. Mimos depends on no provider
(ADR-0031), so nothing can be sent to the project or to a hosted service
by default. The images are built once and configured at run time
(ADR-0012), so a monitoring address cannot be baked into them.

## Decision

- **Opt-in, one variable each, the same names in every container.**
  Nothing leaves the server unless the operator sets one:

    | Variable                      | Container | Effect                                               |
    | ----------------------------- | --------- | ---------------------------------------------------- |
    | `SENTRY_DSN`                  | api, web  | Errors go to a Sentry-protocol tracker. Unset: none. |
    | `OTEL_EXPORTER_OTLP_ENDPOINT` | api, web  | Traces go to an OTLP collector. Unset: none.         |

  An empty value means unset. Metrics need no variable: Prometheus pulls
  them.
- **Open protocols, not a vendor.** Metrics are Prometheus text, traces
  are OTLP over HTTP, and errors use the Sentry wire protocol, which
  GlitchTip and self-hosted Sentry also speak. Any backend works and
  none is required. The SDKs are Sentry's (MIT) and OpenTelemetry's
  (Apache-2.0).
- **Metrics on a separate port.** The API serves `prometheus`, and
  `health` with its details, on the management port (8082), and the
  self-host compose file does not publish it: `mimos-api` sits on a public
  hostname, and a scrape endpoint does not belong there. Scrapers reach
  it on the compose network. 8081 is Keycloak's, in the dev stack and the
  self-host one. The API's own port serves one actuator path,
  `/actuator/health`, with the status and nothing else: compose files from
  before this decision probe it there, and an operator who upgrades by
  pulling new images keeps their old file. The dev stack publishes the
  management port on `127.0.0.1:8082`.
  Beyond what Spring and the JVM give (HTTP server and client, JVM,
  connection pool), two meters were added because nothing else shows
  them: `mimos_intervals_sync_total` by outcome, and
  `mimos_mcp_tool_calls_total` by tool and outcome.
- **Traces over OTLP, in both containers.** The API continues an incoming
  `traceparent` and sends one on its calls to the plugins (which the
  operator runs) and on its own tool calls. It sends none to intervals.icu
  or Open Food Facts, whose calls are not instrumented: a third party
  learns nothing from a trace ID. The web server sends one on its fetches
  to the API, so one trace covers a page. The API samples every request
  unless `MANAGEMENT_TRACING_SAMPLING_PROBABILITY` says otherwise. A share
  link's token, which is its whole credential, is replaced by `{token}` in
  span names and URLs, in both containers, as the access log already does.
  Metrics and logs have no OTLP exporter: they have their own paths.
- **Errors, not Sentry's whole product.** The SDKs report exceptions
  only. No Sentry tracing (traces go over OTLP, and two tracing setups in
  one process would fight), no session replay, profiling, session health
  or source-map upload. Reports carry no personal data: the SDKs are set
  to collect none, and a filter drops the request URL (a shared recipe's
  address holds its secret token), the breadcrumbs and the user. The
  error's message stays, and a failed database query can quote a value in
  it. The API
  reports the exception its catch-all handler logs, and the access line of
  the same failure is dropped so one failure is one event. The release is
  the app's version.
- **The browser and the Android app use the web's DSN.** The web
  publishes `SENTRY_DSN` as an optional `sentryDsn` in
  `/runtime-config.js` and `/runtime-config.json`. A DSN is built to be
  public, since it only allows sending. The browser loads the Sentry SDK
  by a dynamic import only when the field is present, so a server without
  one pays nothing. The Android app reads the field when it connects, and
  starts the SDK only then, only for an `https://` address (ADR-0030), and
  never without one. The app's SDK is the core module: no NDK, no replay,
  and a filter drops the installation ID the SDK would send as the user.
- **This amends ADR-0029.** Its "no crash reporting" becomes: no analytics
  and no crash reporting except to the tracker the connected server's
  operator named. The Google Play Services ban stands, and the build
  check still passes.
- **JSON logs, with the trace.** The self-host compose file sets
  `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`, so the API logs one JSON object
  per line, and `traceId` and `spanId` sit beside `requestId` in every
  line, structured or not. Operators ship stdout with the agent they
  already run (Alloy, Promtail, Vector). Mimos has no log exporter.
- **A development overlay.** `deploy/docker/compose.observability.yml`
  runs Grafana's `otel-lgtm` and points the API and web at it, so a
  developer sees traces and metrics as an operator would.

## Consequences

- The API gains the Prometheus registry, Spring Boot's OpenTelemetry
  starter and the Sentry Spring Boot and Logback modules. The web gains
  `@vercel/otel`, `@sentry/node` and `@sentry/browser`. The Android app
  gains `sentry-android-core`.
- The management port has no authentication, as scrapers expect. Anyone
  who publishes it publishes the metrics, so the docs say not to.
- A phone reads the DSN when it connects. After an operator sets one,
  people already connected report once they connect again.
- The Sentry JS SDK's data-collection settings are listed in full and
  checked by the type checker, so an SDK update that adds a category
  fails the build until someone decides on it.
- Source maps are not uploaded, so browser stack traces are minified, and
  the app's release stack traces are R8-obfuscated: there is no mapping
  upload yet.

Alternatives considered:

- **A hosted default**, such as a Sentry project for all installs: breaks
  ADR-0031 and sends one family's errors to a stranger.
- **The full Sentry SDKs with tracing**: a second trace pipeline, and
  more data collected than an operator asked for.
- **Pushing metrics over OTLP**: operators with Prometheus would need a
  collector in front of it, and the port could not stay internal.
- **Metrics on the API's port behind a token**: every scraper needs
  Keycloak credentials, and the public hostname still serves the route.
