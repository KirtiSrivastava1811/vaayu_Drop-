# Security

The Android identity key is generated as a non-exportable P-256 ECDSA key in Android Keystore. The public key is serialized as the browser-compatible SPKI base64url value. Android Keystore DER signatures are converted to the browser-compatible fixed-width raw r || s form before transcript verification.

The handshake uses the VayuDrop transcript labels, session ID, ordered fingerprints/public keys/nonces, SHA-256 hashing and six-digit SAS derived from the transcript hash. Users must compare the SAS on both devices before trusting a new peer.

TLS certificate validation is delegated to the platform/OkHttp trust store. Private keys, pairing secrets and server credentials are not logged or shipped in the APK.

The security model protects the pairing handshake and detects an active man-in-the-middle when users compare the SAS. It does not make an untrusted device trustworthy after the user accepts an incorrect comparison, and it does not replace operating-system or physical-device security.
