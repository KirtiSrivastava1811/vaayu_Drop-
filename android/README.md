# VayuDrop Android

Native Kotlin/Jetpack Compose client for the existing VayuDrop web application.

The root Android module (app/) provides the VayuDrop UI, original SVG-derived branding, Socket.IO signaling, QR/manual pairing, native WebRTC data channels, P-256 device identity and peer verification, SAF file selection/save flows, notes, and framed file transfer.

The web application remains the protocol source of truth under .reference/VayuDrop/.

## Build

On Windows:

    .\gradlew.bat test
    .\gradlew.bat lintDebug
    .\gradlew.bat assembleDebug

Configure a different signaling origin with -PSIGNALING_ENDPOINT=https://host.example when supported by the Gradle invocation.

The debug APK is produced under app/build/outputs/apk/debug/.

Cross-network transfers require the externally deployed VayuDrop signaling service and its server-side STUN/TURN configuration. No server credentials are bundled in the app.
