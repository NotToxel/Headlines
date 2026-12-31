# Cloud development

Use [the Android Studio instructions](../CONTRIBUTING.md#build-and-run) for a local build. For Codex Cloud, use an x86-64 Linux workspace with Bash, Python 3, curl, tar, coreutils and Git. No signing credentials are needed.

## Environment

Check the active branches, tags and working tree against upstream before starting. Follow [the project guidance](../AGENTS.md). Use the repository root for both commands below.

With network access enabled, review [the setup script](../tools/cloud.sh) and [Gradle build](../app/build.gradle.kts). Run setup only where the project’s Android SDK licence has been accepted.

```bash
bash tools/cloud.sh setup
```

Setup installs Temurin 25 and Android command-line tools in the user cache, requests SDK Platform 37.0 and Build Tools 37.0.0, then runs lint, JVM tests and debug assembly. Keep the same user and cache directories for verification. Repeat setup after dependency changes.

## Verification

Disable network access for routine work. If a dependency is missing, check the first download or build error from setup.

```bash
bash tools/cloud.sh verify
git diff --check
git status --short
```

Reports are in `app/build/reports/`. The APK is in `app/build/outputs/apk/debug/`. Keep private media, SDK files, local properties and keys out of uploads.

## Continuing work

Start each task from the latest reviewed commit. A fresh checkout cannot see another task’s uncommitted changes. Avoid concurrent writers and resolve pending reviews before continuing.

Use the [roadmap](implementation-roadmap.md#ordered-backlog) to choose one testable change. Record results and outstanding [device checks](README.md#device-checks) in the handoff. Offline builds alone cannot verify installation, Android Auto, widgets or audible playback.
