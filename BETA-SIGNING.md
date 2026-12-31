# Buddy Beta
Permanent beta application ID: `com.vijay.joyride.beta`. Existing B21.1 is
`com.vijay.joyride.cleaninstall` and must remain installed and unchanged.
The beta's display label and accessibility entry distinguish it from B21.1.
Only one Buddy listener should be enabled at a time; never disable Gemini or
banking protections.

The B25 GitHub workflow builds the pinned prior stable-beta source
(2769e6a1c28b629e56961b7814993b0c60bf2e69, version 30) as an upgrade seed
and version 31 as a candidate. It tests both with the same runner debug certificate, checks the
actual B21.1 APK's coexistence, and tests preservation of a harmless preference
and a marker across version 30 -> 31. Those runner artifacts are CI-only;
their certificate is not the long-term delivery certificate.

Delivery is signed outside the repository with the dedicated private Buddy
beta signing identity. Never upload the private key or password to this
repository. Record and verify the delivered APK's fingerprint, app ID and
version; do not mistake runner-certificate tests for exact delivered APK or
physical-device verification. Future beta versions must use the existing
delivery signing identity and strictly increasing version codes.
