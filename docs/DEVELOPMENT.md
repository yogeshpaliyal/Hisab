# Hisab for developers

How sync works, how the code is laid out, and how to build and release. For what the app does, see the [README](../README.md).

## How sync works

Every change (add, edit, delete, payment) is saved as an **event** that never changes. Each phone numbers its own events 1, 2, 3… When two phones meet:

1. Each sends a short summary of what it has, e.g. "A up to 5, B up to 2".
2. Each sends back only the events the other is missing, **including events written by other phones**.
3. Balances are recomputed from the full event list.

So if A adds an expense, then A meets B, A leaves, and B meets C, C gets A's expense through B. Phones that hold the same events always show the same balances, in whatever order the events arrived.

- **Ordering** uses a hybrid logical clock, so an edit made after seeing an event always sorts after it, even if a phone's clock is wrong.
- **Conflicts**: if two people edit the same expense offline, the later edit wins on every phone, and the expense shows who edited it last. Deletes are soft (the expense is kept, crossed out); between a delete and a restore, the later one wins, and an edit never undeletes.
- **Privacy**: every sync message is encrypted with the group's key (AES-256-GCM), which only travels inside the invite. Other devices on the Wi-Fi can't read the data or slip in fake expenses.

The protocol and all the money logic live in `shared/` and are covered by tests (`SyncTest`, `MoneyTest`), including the A → B → C case, concurrent edits, wrong phone clocks, duplicate and out-of-order delivery, and large logs.

## Project layout

```
shared/          Kotlin Multiplatform library, used by both apps
  core/          events, hybrid clock, splits, ledger (balances), settle-up, Replica
  sync/          sync protocol (SyncSession, SyncRunner), wire format and invites, TCP transport (ktor-network), message chunking for Nearby
  storage/       append-only JSON-lines event log per group (okio)
  app/           HisabApp (groups, identity) and GroupController (state + sync loop)
  platform/      interfaces each OS implements: discovery, Nearby, crypto
composeApp/      Compose Multiplatform UI (common), Android entry point, NSD, Nearby Connections and AES-GCM for Android
iosApp/          SwiftUI host, Bonjour discovery and CryptoKit for iOS, XcodeGen project spec
```

## Build

Requires JDK 17.

```bash
./gradlew :shared:jvmTest                 # shared tests, fast, no emulator
./gradlew :composeApp:installDebug         # Android, installs as "Hisab Debug"
```

iOS (on a Mac with Xcode). On iPhone: Wi-Fi sync with Android and iPhones, "what changed" notifications while Hisab is open, QR scanning to join (VisionKit), and `.hisab` update files that open in Hisab from WhatsApp or Files. Not on iPhone: Nearby (Bluetooth) sync (planned) and background sync (iOS doesn't allow it). iCloud Backup includes Hisab, except the install id, for the same reason as on Android.

```bash
brew install xcodegen
cd iosApp && xcodegen && open iosApp.xcodeproj
```

Pick your team under *Signing & Capabilities* and run. The Kotlin framework is built automatically by a build phase. Syncing needs two real devices on the same Wi-Fi; on first launch iOS asks for Local Network access.

On Android, opening a group asks for the *Nearby devices* (Bluetooth) permission used by Nearby sync. Emulators can't test either kind of sync; use two phones.

## Releases

Same setup as [Halo](https://github.com/yogeshpaliyal/Halo):

- **CI** (`ci.yml`): shared tests plus the Android build, for every PR and push.
- **iOS build** (`ios.yml`, manual): iOS simulator tests, the Xcode build, and an unsigned `.ipa` as a run artifact.
- **Latest master** (`latest-master.yml`): every push to `main` that touches the app publishes a debug APK to the *Latest master* pre-release.
- **Release** (`release.yml`): run it from the Actions tab and pick patch, minor or major. It bumps the Android and iOS versions, builds a signed APK and AAB, tags the commit, publishes the GitHub release and announces it. A second job then attaches an unsigned iPhone `.ipa`.
- **Stats** (`stats.yml`): daily download and traffic snapshot to the `stats` branch.

Release signing needs these repository secrets: `HISAB_KEYSTORE_BASE64`, `HISAB_KEYSTORE_PASSWORD`, `HISAB_KEY_ALIAS`, `HISAB_KEY_PASSWORD`. Announcements optionally use `TELEGRAM_*`, `BLUESKY_*` and `MASTODON_*`, as in Halo.

## Roadmap

- Material 3 Expressive components (MaterialExpressiveTheme, ButtonGroup…) once they are stable in Compose Multiplatform; the UI already follows the style with stable APIs
- Nearby Connections on iOS too (Google ships an iOS SDK), so iPhones can sync without Wi-Fi
- Keep the group key in the Android Keystore and iOS Keychain
- UPI "Pay" button on settle-up suggestions
- Categories, monthly summary, CSV export
