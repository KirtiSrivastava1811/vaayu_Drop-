# Implementation progress

## Complete

- Repository and VayuDrop web protocol review.
- Original logo SVG converted to Android vector resources.
- Original dark/light CSS color tokens applied to Compose theme.
- Socket.IO challenge/hello signaling and pairing code flows.
- QR generation and CameraX/ML Kit scanning.
- Native WebRTC SDP, ICE and ordered data channel.
- Keystore P-256 identity and browser-compatible transcript/SAS verification.
- 64 KiB framed transfer, approximately 4 MiB blocks, block hashes, ACKs and final digest.
- SAF file picker, destination selection, text preview, notes and cancellation UI.
- Unit coverage for frame/checkpoint behavior.
- Debug APK build/deployment validation performed during this work.

## Remaining verification

- Android-to-Android, Android-to-browser, TURN relay and network-switch tests need two reachable peers and the externally deployed signaling/TURN service.
- Receiver checkpoints are persisted; full sender-side Room-backed history and a process-death recovery workflow are not yet complete.
- Active-transfer foreground-service integration still needs device-specific validation.
