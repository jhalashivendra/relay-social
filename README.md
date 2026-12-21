# Relay for Android

Relay lets coworkers share updates, explore posts by city and schedule messages across time zones. You can try it offline with sample posts and conversations.

<p>
  <img src="docs/screens/feed.png" alt="Relay home feed" width="30%">
  <img src="docs/screens/explore.png" alt="Explore by city and local time" width="30%">
  <img src="docs/screens/clips.png" alt="Clips viewer" width="30%">
</p>

[See the sign-in, sharing and messaging screens](docs/SCREENS.md)

## Try the offline app

The demo opens directly on a fictional feed. The **Demo** badge opens settings. Posts, comments, messages and edited photos in this build stay on that device. **Reset demo** removes local changes, including sample conversations and newly uploaded demo files, and restores the starter feed.

- Swipe between the photos in the first post. Tap to zoom or double tap to like. Use the bookmark to find it later under **My profile → Saved**.
- Tap a story to advance and hold to pause. Try sharing a reply. Stories expire after 24 hours.
- Search for a city, a person or `#CreativeCoding` in **Explore**. Tap a city clock to see colleagues there.
- Tap **+** for a post, story or clip. Use the system camera or media picker, adjust photos, reorder a carousel, or post just text. A post accepts up to ten files. Stories and clips take one. A clip requires a video. Each file has a 100 MiB limit.
- Swipe vertically in **Clips** and use the audio control to unmute. The three demo animations are silent.
- In **Messages**, tap the clock beside the text box to schedule a message. Check both local times, then tap send. Scheduled messages can be cancelled before delivery. The demo has no live recipients.

## Build

Relay uses Kotlin, Jetpack Compose, Media3 and Coil. The app requires Android 8.0 (API 26) or later. An optional Node.js and SQLite server supports a small, private pilot.

Install JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Point `ANDROID_HOME` or an untracked `local.properties` file at the SDK. Open the project in Android Studio or run the Gradle wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Build the optimized offline demo with `./gradlew :app:assemblePreview`. Its APK is `app/build/outputs/apk/preview/app-preview.apk`. This variant strips the Android internet permission and uses the local debug key for installation.

For the debug build, the output is `app/build/outputs/apk/debug/app-debug.apk`. To install on a dedicated test phone or emulator, select its serial with `adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk`. The APK is debug-signed for evaluation. Use your organization's release signing and managed distribution process before any rollout.

## Connect employees

Follow [the server setup guide](server/README.md) to provide an approved roster of active individual mailboxes, SMTP, a private service host and HTTPS. Set the API address at build time.

```sh
./gradlew :app:assembleDebug -PapiBaseUrl=https://relay.example.invalid
```

Replace the placeholder with the authorized HTTPS address. No company service, mailbox or domain is provisioned by this repository. Never include SMTP secrets or an employee roster in the APK.

| Build | Application ID | Access |
| --- | --- | --- |
| Relay Demo | `com.teamrelay.android.demo` | Local sample data with no API configuration |
| Relay | `com.teamrelay.android` | Verified mailbox on the active roster, no demo sign-in |

The connected build starts at email sign-in. An employee receives a six-digit code through the configured relay. Session tokens are encrypted under an [Android Keystore](https://developer.android.com/privacy-and-security/keystore) key and bound to that server address. The app requests individual files via the [Android photo picker](https://developer.android.com/training/data-storage/shared/photo-picker) and hands capture to the system camera. Edited photos are exported as new JPEGs. Unedited files can include original location metadata.

The feed is visible to the active network. Following filters the feed. Bookmarks are personal. One-to-one messages can include a shared post or an attachment. The server checks which accounts can view a shared post and separately restricts message attachments to the two participants. Scheduled delivery uses a timestamp on the server, so the sender can close the app. Blocking or removing an account cancels pending deliveries between affected parties. The app refreshes while open and supports pull to refresh. The activity list reflects current reactions, comments and follows.

## Pilot boundaries

Use only synthetic or approved pilot material. This is not an official NVIDIA product. Real mailbox delivery, employee roster synchronization, enterprise SSO, content scanning, retention policy and release distribution need company review and configuration. The server uses a single host with complete state refreshes, which limits scale. Device playback depends on supported codecs. There is no live broadcasting, group chat, calling, push delivery, licensed music catalog, AR effects or full video editing suite. These omissions preclude claiming feature parity with a large consumer platform.

Relay is a working name. The code, two-stroke mark, layouts and demo media were created for this project. The app uses Material icons and Android libraries. See [demo asset provenance and prompts](docs/DEMO-MEDIA.md). Before distribution, have company counsel check branding, design, dependencies and employee content permissions. The [U.S. Copyright Office](https://www.copyright.gov/help/faq/faq-protect.html) explains the distinction between ideas and their expression. The [USPTO](https://www.uspto.gov/trademarks/search/comprehensive-clearance-search-similar-trademarks) describes how to check potential naming conflicts.
