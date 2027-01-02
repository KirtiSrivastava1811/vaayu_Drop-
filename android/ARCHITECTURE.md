# Architecture

- Presentation: Compose screens in MainActivity.kt, with a lifecycle-scoped TransferViewModel exposing SessionUi.
- Session orchestration: TransferSession coordinates signaling, pairing, WebRTC, file selection, notes, and UI state.
- Signaling: Socket.IO client using the existing /api/socket endpoint, challenge/hello authentication, code create/join, request/response and signal events.
- WebRTC: WebRtcPeerLink creates a native PeerConnectionFactory and ordered DataChannel, exchanging SDP/ICE through signaling.
- Protocol: TransferFrame and FileTransfer implement the VayuDrop 16-byte frame header, 64 KiB chunks, block hashing, ACKs and final root digest.
- Security: DeviceIdentity stores a non-exportable P-256 key in Android Keystore; PeerVerification mirrors the browser transcript/SAS model.
- Storage: Android Storage Access Framework and app-private checkpoint files are used for receiving files and restart-safe receiver checkpoints.

The native app uses a single Android module. Its application ID is `com.vayudrop.app`, its Kotlin namespace is `com.example.vasupod`, and its display name is Vaayu Drop.
