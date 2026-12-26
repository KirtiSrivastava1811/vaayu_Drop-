# VasuPod development notes

The testing strategy and release validation steps are documented in [docs/testing.md](docs/testing.md) and [docs/release-checklist.md](docs/release-checklist.md).

Use the following before handoff:

- `./gradlew test`
- `./gradlew connectedAndroidTest`
- `./gradlew assembleRelease`

The Android client depends on an externally deployed signaling service and TURN configuration. Unit tests cannot validate those network paths.
