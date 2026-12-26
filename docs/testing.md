# VasuPod testing strategy

## Current layers

- Local unit tests cover transfer framing and persisted receive checkpoints.
- Instrumented tests verify the application package and launch the main activity.
- Two-device manual tests remain required for WebRTC, signaling, QR pairing, Nearby discovery, and large-file resume.

## Commands

```powershell
.\gradlew.bat test
.\gradlew.bat connectedAndroidTest
.\gradlew.bat assembleDebug
```

Run `connectedAndroidTest` with an emulator or device attached. For transfer validation, use two devices and test:

1. QR pairing and six-digit code pairing.
2. Decline/accept flows and verification-code mismatch.
3. Small files, multi-file transfers, large files, cancellation, and reconnect/resume.
4. Notes, saved-file opening, remembered devices, Nearby discovery, and print-counter recovery.
5. Camera permission grant, denial, permanent denial, and returning from system settings.
6. Compact phone and expanded/tablet window sizes, rotation, and process recreation.

## Test ownership

Business logic belongs in `app/src/test`. Device and system integration belongs in `app/src/androidTest`. Avoid treating a successful unit build as proof that WebRTC or the remote signaling service is available.
