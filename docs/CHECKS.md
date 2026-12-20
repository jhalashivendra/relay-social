# Pilot checks

The project was checked on an isolated Android 15 ARM64 emulator, using generated photos, procedural video, synthetic accounts and a loopback HTTPS fixture with a simulated inbox. That fixture used a separate copy of the client with a private test trust anchor. Neither the test trust anchor nor its credentials belong in this project. No mail was sent and no NVIDIA service was used.

| Check | Result |
| --- | --- |
| Android local JVM suite | 16 tests passed, including time zones and DST, scheduled delivery, post and comment ownership, offline persistence, story expiry and API serialization |
| Node.js API suite | 5 tests passed, including roster revocation, strict email domain, code expiry, sharing, blocking, file authorization, range responses and scheduled media privacy |
| Offline Android flow | Opened feed, discovery, stories, clips, inbox and composer. Picked a photo and video, applied a filter and crop, published, liked, saved, commented and verified the result after restart |
| Connected Android flow | Verified code sign-in, profile save, a second account’s photo, clip upload and playback, session recovery after restart, message scheduling and server logout |
| Build variants | Demo and connected clients each installed on the same emulator with separate app data |

## Repeating the automated checks

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assemblePreview
node --test server/api.test.js
```

The server tests need Node 24 and permission to bind an ephemeral loopback port. They create and remove their own databases. They inject a simulated mail function directly into the test process. Production startup has no test login path.

## Before a pilot

- Confirm the approved authentication mechanism, employee lifecycle feed and sender configuration. Test real SMTP delivery and removal with approved test identities.
- Check on supported company phones, including camera capture, codecs, managed-profile sharing, screen readers, network changes, low memory and battery use. The emulator checks used the Android picker for media.
- Review data handling, backups, moderation, reporting, media scanning, metadata disclosure and acceptable use. The operator has access to server data.
- Choose a cleared name, review the UI and third-party licenses, sign with an organization-managed key, and distribute through the approved internal channel.

The handoff APK passed Android APK Signature Scheme v2 verification. Its manifest contains no internet permission. I installed the optimized APK and checked feed display, swiping between playing clips, theme switching and Explore. A first-run clip briefly appeared black in an earlier build, so the player now shows a local preview while the decoder prepares. After adjusting idle connection reuse, a fresh sign-in, a scheduled message and server-side logout all succeeded in the HTTPS fixture. Android lint reported zero errors and 17 warnings, primarily dependency updates and optional Kotlin helper suggestions. The final manifest includes backup restrictions for both older and newer devices.
