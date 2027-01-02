# Protocol compatibility

The Android client follows the existing files under .reference/VayuDrop/shared/ and .reference/VayuDrop/server/.

- Signaling transport: Socket.IO, websocket-only, path /api/socket.
- Pairing events: challenge, hello, code:create, code:join, request, response, session, signal.
- WebRTC signaling payloads are forwarded without changing SDP or ICE fields.
- Frame header is 16 bytes: version, kind, file index, chunk index and payload length.
- Maximum payload is 65,520 bytes; 64 chunks form a block.
- Block integrity uses SHA-256; final file integrity is SHA-256 over the ordered base64url block hashes joined with |.
- Android accepts the browser binary frames and emits the same frame layout.

No backend endpoint, secret, Redis value or TURN credential is hardcoded into the Android source.
