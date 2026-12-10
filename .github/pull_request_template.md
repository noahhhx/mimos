## What and why

<!-- The change, and the reason for it. Link the issue or ADR. -->

## How it was checked

<!-- Tests added or run, harness scenarios or flows, and their results. -->

## Screenshots or video

<!--
Required when the change alters what a user sees (web, Android, Keycloak
theme): before and after, at phone and desktop width where layout changed.
Drag files in here, or run
  .agents/skills/verify-mimos/scripts/pr-media <pr> <file>...
and paste what it prints. If nothing on screen differs, replace this with
"No visible change: <why>". CI's "Screenshots for visible changes" checks it.
-->

## Before merging

- [ ] Each commit is one reviewable step with a conventional subject:
      no `fixup!`, `wip`, or merge commits (`git rebase -i --autosquash origin/main`).
      Pull requests are rebase-merged, so these commits land on main as they are.
