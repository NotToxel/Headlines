# Headlines project guidance

Use [README.md](README.md) for build and user instructions. Check the current code and Git state before relying on historical details.

- Keep code modular and small. Keep publisher names, URLs, metadata and defaults in the source catalogue or user configuration. Never hard-code publisher or edition references in app logic, player copy, or audio detection rules. Use publisher examples only in local development and verification. Never commit machine-specific paths, local audio, or training manifests.
- Preserve stable source IDs, user-selected order, saved audio, queue jumps, and Android background playback. Keep dedicated publisher shortcuts and voice-launch settings out of the player.
- Preserve the original audio downloads. Ad detection is experimental and opt-in. Distinguish acoustic guesses, synthetic tests, and verified skips on real episodes.
- Verify changes through their normal entry points. Check Android media controls and shortcuts when playback changes. Keep build signing keys, downloaded audio, and local test data out of Git.
- Follow [CONTRIBUTING.md](CONTRIBUTING.md) for Android development and verification. Run the app module’s lint, unit tests, and debug assembly before considering code changes complete. Follow [the release guide](docs/releasing.md) when changing versions.

## Version every change

- Bump the app version once for every change set before committing, including documentation and tooling changes. Use the highest applicable increment across the whole change. Keep the version in `app/build.gradle.kts` as the single source of truth.
- Follow [Semantic Versioning](https://semver.org/) and [the release guide](docs/releasing.md). Increment patch for fixes, documentation or maintenance, minor for new features, and major for breaking changes. During initial development use a minor bump for breaking changes and document migration steps. Reset lower components to zero.
- Increment Android `versionCode` by one, including for prereleases. Never reuse a published name, code or tag. Add a dated [changelog](CHANGELOG.md) entry and verify the installed version. Create release tags only for reviewed releases.

## Review before publishing

- Use string resources for new UI copy, label controls and check scrolling with enlarged text. Keep network and disk operations off the main thread. Add deterministic regression tests for behaviour changes.
- Resolve storage through Android APIs and build inputs relative to the checkout. Review staged files for secrets, personal details, machine paths, private fixtures and generated output. Check `git diff --cached --check` and `git status --short`. Preserve unrelated work.
- Keep CI permissions minimal and actions pinned to full commit hashes. Verify wrapper checksums when upgrading Gradle. Report checks run, warnings and remaining device coverage.
