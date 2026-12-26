# VasuPod release checklist

- [ ] Set the production endpoint with `-PSIGNALING_ENDPOINT=https://...` when building if it differs from the default.
- [ ] Confirm the signaling service, Redis, TURN credentials, HTTPS/WSS, and rate limits are deployed.
- [ ] Configure a release keystore outside source control and sign the release artifact.
- [ ] Run `./gradlew test`, `./gradlew connectedAndroidTest`, and `./gradlew assembleRelease`.
- [ ] Test on at least two physical Android devices across Wi-Fi and a restrictive/mobile network.
- [ ] Verify QR/code pairing, verification codes, resume, notes, print-counter recovery, and camera denial flows.
- [ ] Review the generated lint report and R8 mapping output.
- [ ] Complete Play Console data-safety, privacy-policy, screenshots, icon, and content-rating declarations.
- [ ] Confirm no credentials, keystores, or backend secrets are committed.
