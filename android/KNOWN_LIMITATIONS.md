# Known limitations

- The root Android module is the existing native client; documentation is placed here under android/ rather than creating a duplicate Gradle project.
- The external signaling/TURN deployment must be reachable and correctly configured.
- Full Android-to-web and Android-to-Android validation cannot be completed without two devices/peers.
- Receiver checkpoint persistence is implemented with app-private atomic files. A complete Room-backed multi-transfer history and sender-side recovery workflow remain follow-up work.
- Foreground/background transfer behavior needs validation on target Android versions and OEM battery policies.
- The original web CSS requests Inter. No Inter font file is present in the supplied repository, so Compose uses the platform sans-serif fallback while preserving the original weights and tokens.
