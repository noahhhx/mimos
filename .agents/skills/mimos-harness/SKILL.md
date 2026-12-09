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

`.harness/android/` is the emulator's storage; never delete it.
