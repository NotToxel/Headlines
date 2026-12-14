# Headlines in Codex Cloud

Use the GitHub repository `NotToxel/Headlines` and select
`codex/briefing-experience` as the starting branch while the roadmap is in
development. The scripts are on this branch. A checkout of main will not
have them until integration. Use a fresh x86-64 Linux environment with Bash,
Python 3, curl, tar, coreutils and Git. No signing credentials are needed.

## Environment

Run the following in the repository root during setup and maintenance
with network access. Review changes to this script and the Gradle build
before running it in a privileged environment. Use only where the project’s
Android SDK licence has been accepted.

```bash
bash tools/cloud.sh setup
```

This installs Temurin 25 and Android command-line tools in the user cache,
requests platform 37.0 and Build Tools 37.0.0, and warms Gradle caches by
running lint, JVM tests and debug assembly. Keep the same user and cache
directories between setup and work. No shell exports need to persist.
Allow time for the first build. If setup fails, inspect the first download
or Gradle error before retrying. Refresh setup after dependency changes.

## Verification

Keep agent internet disabled for routine code changes. Run

```bash
bash tools/cloud.sh verify
git diff --check
git status --short
```

Reports are under `app/build/reports`. The debug APK is under
`app/build/outputs/apk/debug`. GitHub Actions also checks branch pushes and
pull requests. Cloud builds cannot establish installed versions, widget
interactions, Android Auto compatibility or audible playback on their own.
Record outstanding device checks in the handoff. Never upload private media,
local.properties, signing material or local SDK directories.

## Continuing work

Start with a manual task. Confirm it can read the roadmap on the intended
branch, run offline verification and retain its result in GitHub. Only then
switch off the local schedule. A new cloud checkout cannot see another
task’s uncommitted changes. Base each new task on the last reviewed result.
Avoid simultaneous writers. Stop on a pending review or unresolved conflict.

Suggested task prompt

> Read AGENTS.md, README.md, CONTRIBUTING.md and docs/implementation-roadmap.md.
> Check for outstanding work first. Implement one independent unfinished
> item, preserving user data and playback behaviour. Version the change
> once, add deterministic tests, run bash tools/cloud.sh verify and update
> the changelog and handoff. Record unverified device behaviour. Prepare
> a draft PR targeting codex/briefing-experience for review. Do not merge,
> publish, sign or tag. Stop when the backlog is complete or blocked.
