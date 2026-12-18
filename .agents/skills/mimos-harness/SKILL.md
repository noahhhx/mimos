---
name: mimos-harness
description: Run, reproduce, and debug the Mimos stack locally with the agent harness. Use when asked to run or launch the app, to reproduce a bug or failing flow, or to find out why something fails on the running stack (a 4xx/5xx, a broken page, a request the API rejects).
---

# Mimos harness

`devenv shell -- harness <command>` from the repo root; `harness --help` and
`harness <command> --help` list the commands, `docs/harness/usage.md` explains
them. Never a bare `docker compose up`: it does not rebuild images.

1. `harness up --debug`, then reproduce before changing code: `harness ui
   <scenario>` (browser) or `harness api` (HTTP). Sign in as `test` /
   `mimos-test` (`test2` for a second user); web :3000, API :8080,
   Keycloak :8081.
2. Read `.harness/runs/latest/summary.md`, then the HAR, `harness logs
   --request-id <id>`, and `harness diag`. Explain the cause by quoting that
   evidence (request ID, log line, status, header), not a guess from code.
3. Fix at the layer the cause sits in, with a test there; rerun the
   reproduction until it passes and keep it as a scenario in
   `tools/harness/scenarios/`.

## Diagnosing with the observability overlay

When the cause is not in the logs you already have (a slow page, a failure
across web and API, an error rate), run with `deploy/docker/compose.observability.yml`
([usage](../../../docs/harness/usage.md), [monitoring](../../../docs/monitoring.md)):
Grafana is at :3001. Take the `traceId` from the API's ECS log line (or find
the request by its `X-Request-Id` there), open that trace in Explore → Tempo,
then check Prometheus on :8082 for the error rate and latency of the route
(`http_server_requests_seconds_*`). Error reports the API and web send land at
`localhost:9000/envelopes`. Quote the trace, not a guess.

`.harness/android/` is the emulator's storage; never delete it.
