# AGENTS.md: rules for every AI agent in this repo

`README.md` has the setup and build steps, `docs/ENGINE_NOTES.md` the technical notes and `docs/BACKLOG.md` the open work.

## AI agent rules

- Read this file first. Before changing code, read the files you will change and their tests, and say in one line what you found.
- Run `scripts/verify.ps1` (Windows) or `scripts/verify.sh` before every PR and paste its PASS/FAIL table, with the line `verify: PASS`, in the PR and in the final report. A PR without a full PASS is not ready. `-Quick` runs lint and tests only and is not enough for a PR.
- Full verify runs: a Python syntax check, Android lint, the Kotlin and Python unit tests and a debug build. It stops at the first failure and sends nothing.
- Never claim a check passed that you did not run.
- Never print, log or commit secrets. Dry-run before anything goes live.
- If you find something else broken, fix it and list every change in plain words.
- Only the owner publishes a release (`tools/release.ps1`). The signing key stays outside the repo: never read, copy or commit it.
- gallery-dl is GPL-2.0-only and must never be bundled in the app.
