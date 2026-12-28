# Headlines project guidance

Read [README.md](README.md) and [CONTRIBUTING.md](CONTRIBUTING.md) before making changes. Check the current code and Git status. Preserve unrelated work.

## Before starting any task

Check the live remote branches and tags, compare the current commit with
the latest upstream commit and verify the app version in `app/build.gradle.kts`.
Use the latest version unless the user requests a specific revision. Preserve
local work in a separate worktree when needed. If the remote is unavailable,
report which revision you could verify and that its freshness is unconfirmed.

## Continuing between chats

For "Continue next" or a roadmap run, read docs/implementation-roadmap.md
and check the current branch, Git status and latest commits. Use the first
unfinished item there. Work on one testable change set at a time. Preserve
unrelated edits and avoid concurrent writers. Update the handoff with the
next action, evidence and remaining checks before checkpointing locally.
No prior chat history is needed. Do not push, tag or publish without approval.

## Android development

- Keep Compose screens focused on UI and user actions. Use string resources, accessible controls and layouts that scroll with enlarged text. Keep disk and network work off the main thread.
- Keep publisher names, URLs, metadata and defaults in the source catalogue or user configuration. Use generic examples in tests. Keep publisher-specific shortcuts and voice-launch settings out of the player.
- Preserve the application ID, source IDs, user-selected order, saved editions, routine settings, queue jumps and background playback across upgrades.
- Preserve original audio. Automatic ad skipping is experimental and opt-in. Distinguish acoustic guesses, synthetic tests and verified skips on real recordings.

## Version every change

- Bump the version once per change set before committing, including documentation and tooling. Use the highest applicable [Semantic Versioning](https://semver.org/) increment in `app/build.gradle.kts` and reset lower components to zero.
- Use patch for fixes and maintenance, minor for features and major for breaking changes. On the initial 0.x line, use minor for breaking changes and document the migration.
- Increment Android `versionCode` by one, including for prereleases. Add a dated [changelog](CHANGELOG.md) entry and verify the installed version. Follow the [release guide](docs/releasing.md) for signing and tags.

## Verification

- Run `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` or use `.\gradlew.bat` on Windows. Add deterministic regression tests for logic changes.
- Exercise changed behaviour through normal entry points. Check Android media controls, shortcuts and screen-off playback when playback changes. Record results and outstanding device checks.
- Use Android storage APIs and checkout-relative build paths. Keep credentials, signing keys, downloaded media, training manifests and machine-specific files out of Git. Review `git diff --cached --check` and `git status --short`.
- Keep CI permissions minimal and pin actions to full commit hashes. Verify wrapper checksums when upgrading Gradle.
