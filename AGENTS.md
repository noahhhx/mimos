# AGENTS.md

Rules are checks; a failing check names its fix. Decisions are ADRs in
`docs/decisions/`.

Run tools as `devenv shell -- <cmd>`.

- `./mvnw -B verify` (needs Docker)
- `npm run check`: repository rules and the checks against the last release
- `npm run lint`, `npm test -w <ws>`, `npm run typecheck -w <ws>` for
  `@mimos/web`, `@mimos/harness`, `@mimos/country-week`
- `npm run generate -w @mimos/api-client` and `-w @mimos/plugin-sdk` after
  a spec change; commit the result
- `cd apps/mobile && ./gradlew check assembleDebug`
- `mkdocs build --strict`
