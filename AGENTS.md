# AGENTS.md

Rules are checks; a failing check names its fix. Decisions are ADRs in
`docs/decisions/`.

Run tools as `devenv shell -- <cmd>`.

Words a user reads (app, API errors, the guide) are design: write the
shortest text that keeps the meaning, per the Words section of
`docs/design/index.md`. `npm run check` enforces the mechanical part.

- `./mvnw -B verify` (needs Docker)
- `npm run check`: repository rules and the checks against the last release
- `npm run lint`, `npm test -w <ws>`, `npm run typecheck -w <ws>` for
  `@mimos/web`, `@mimos/harness`, `@mimos/country-week`
- `npm run generate -w @mimos/api-client` and `-w @mimos/plugin-sdk` after
  a spec change; commit the result
- `cd apps/mobile && ./gradlew check assembleDebug`
- `mkdocs build --strict`

Pull requests are rebase-merged (`gh pr merge --rebase`; the repo allows
nothing else), so their commits land on main as they are:

- Before opening or updating one, tidy the branch into reviewable steps
  with conventional subjects: `git rebase -i --autosquash origin/main`, no
  `fixup!`, `wip`, or merge commits. CI's commit check fails otherwise.
- Write the description from `.github/pull_request_template.md`.
- A change a user or self-hoster notices adds a line under `## Unreleased`
  in `CHANGELOG.md`, which the guide publishes as its Changelog page.
- A change a user sees (web, Android, Keycloak theme) shows it in the
  description: screenshots or a video from the running app, via the
  `verify-mimos` skill. Otherwise say `No visible change: <why>`. CI's
  "Screenshots for visible changes" fails otherwise.
- Main's ruleset takes changes only through a pull request whose "CI
  passed" and "Screenshots for visible changes" checks pass, and nobody
  bypasses it.
