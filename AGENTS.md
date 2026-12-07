# Headlines project guidance

Use [README.md](README.md) for build and user instructions. Check the current code and Git state before relying on historical details.

- Keep code modular and small. Keep publisher names, URLs, metadata and defaults in the source catalogue or user configuration. Never hard-code publisher or edition references in app logic, player copy, or audio detection rules. Use publisher examples only in local development and verification. Never commit machine-specific paths, local audio, or training manifests.
- Preserve stable source IDs, user-selected order, saved audio, queue jumps, and Android background playback. Keep dedicated publisher shortcuts and voice-launch settings out of the player.
- Preserve the original audio downloads. Ad detection is experimental and opt-in. Distinguish acoustic guesses, synthetic tests, and verified skips on real episodes.
- Verify changes through their normal entry points. Check Android media controls and shortcuts when playback changes. Keep build signing keys, downloaded audio, and local test data out of Git.
- Follow [CONTRIBUTING.md](CONTRIBUTING.md) for Android development and verification. Run the app module’s lint, unit tests, and debug assembly before considering code changes complete. Follow [the release guide](docs/releasing.md) when changing versions.
