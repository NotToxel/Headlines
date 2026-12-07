# Headlines project guidance

Use [README.md](README.md) for build and user instructions. Check the current code and Git state before relying on historical details.

- Keep code modular and small. Keep publisher URLs and metadata in the source catalogue or user configuration.
- Preserve stable source IDs, user-selected order, saved audio, queue jumps, and Android background playback. Keep dedicated publisher shortcuts and voice-launch settings out of the player.
- Preserve the original audio downloads. Ad detection is experimental and opt-in. Distinguish acoustic guesses, synthetic tests, and verified skips on real episodes.
- Verify changes through their normal entry points. Check Android media controls and shortcuts when playback changes. Keep build signing keys, downloaded audio, and local test data out of Git.
