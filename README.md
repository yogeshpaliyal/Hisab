<img src="docs/logo.svg" width="96" alt="Hisab logo: a coin cut into three by an equals sign">

# Hisab

Share expenses with your roommates, with no account and no server. Everyone's phone keeps its own copy, and phones sync directly with each other over your Wi-Fi.

Android and iPhone, built with Kotlin Multiplatform and Compose Multiplatform.

## What it does

- **Groups** for a flat, a trip or anything shared. Invite roommates with a QR code or invite code.
- **Expenses** split equally, by exact amounts, by percentage or by shares. All amounts are kept in whole paise, so totals always add up.
- **Payments**: record any amount between any two people (a settle-up suggestion pre-fills it; change it for a part payment). Undo right after, or tap a payment later to revert it if it was a mistake: it stays crossed out, balances go back, and it can be restored. Roommates are notified.
- **Safe deletes**: deleting asks first, and it's a soft delete: the expense stays in the list crossed out, stops counting, and anyone can restore it. Roommates are notified of deletes and restores like edits. Recording a payment asks first too.
- **History**: an edited expense moves back to the top and shows who changed it and when; open it to see every version (added by, each edit, what changed).
- **What changed**: after a sync, a notification lists what roommates added, edited or deleted ("Bala edited Dinner: amount ₹900.00 → ₹1,200.00"). Tap it to open the group.
- **Updates in the app (Android)**: Hisab checks GitHub Releases about twice a day, shows what's new, downloads the APK and installs it through Android's installer (you confirm). Release builds follow the latest release; debug builds follow *Latest master*.
- **Share the app**: Settings › Share Hisab (or the Sync tab's invite card) sends the installed app as an APK, or a download link, to a roommate who doesn't have it yet.
- **Backup**: Android's Google backup includes Hisab, end-to-end encrypted only. Restoring a new phone brings you back as the same person; each install numbers its own changes, so restoring an older backup never clashes with changes made since. iCloud Backup covers iPhones.
- **Report**: for this month, last month, the last 30 days, all time or any dates you pick: what the group spent, the average per person, and for each person what they paid and their effective expense (their share of the bills).
- **Balances and settle-up**: who owes whom, and the fewest payments that clear everything. Tap *Mark paid* once the money moves.
- **Offline-first sync**, two ways at once while a group is open:
  - **Wi-Fi**: phones on the same network find each other (mDNS/Bonjour) and sync over TCP. Works between Android and iPhone.
  - **Nearby** (Android): Google Nearby Connections over Bluetooth and Wi-Fi Direct, so phones sync even with no shared Wi-Fi, or on a router that hides devices from each other.
  The Sync tab shows the status of both, and which way each roommate's phone was seen.
- **Background sync (Android, on by default)**: a foreground service with a silent notification keeps the last opened group syncing when Hisab is closed, and starts again after a restart. Turn it off on the Sync tab. iOS doesn't allow this, so iPhones sync while Hisab is open.
- **Roommate away? Send a file.** *Send* shares the group as a small encrypted `.hisab` file on WhatsApp or any app. Tapping it on the other phone opens Hisab and merges it in (the file has its own MIME type, `application/vnd.yogeshpaliyal.hisab`, so no app chooser). Only group members can open it, and importing the same or an older file again is harmless. On iPhone the update is shared as text and imported by pasting it.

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

- **CI** (`ci.yml`): shared tests plus Android build on Linux, and iOS simulator tests plus the Xcode build on macOS, for every PR and push.
- **Latest master** (`latest-master.yml`): every push to `main` that touches the app publishes a debug APK to the *Latest master* pre-release.
- **Release** (`release.yml`): run it from the Actions tab and pick patch, minor or major. It bumps the Android and iOS versions, builds a signed APK and AAB, tags the commit, publishes the GitHub release and announces it.
- **Stats** (`stats.yml`): daily download and traffic snapshot to the `stats` branch.

Release signing needs these repository secrets: `HISAB_KEYSTORE_BASE64`, `HISAB_KEYSTORE_PASSWORD`, `HISAB_KEY_ALIAS`, `HISAB_KEY_PASSWORD`. Announcements optionally use `TELEGRAM_*`, `BLUESKY_*` and `MASTODON_*`, as in Halo.

## Roadmap

- Scan the invite QR on iPhone (Android scans it in Join group)
- Material 3 Expressive components (MaterialExpressiveTheme, ButtonGroup…) once they are stable in Compose Multiplatform; the UI already follows the style with stable APIs
- Nearby Connections on iOS too (Google ships an iOS SDK), so iPhones can sync without Wi-Fi
- Keep the group key in the Android Keystore and iOS Keychain
- UPI "Pay" button on settle-up suggestions
- Categories, monthly summary, CSV export

## Privacy

See [PRIVACY.md](PRIVACY.md). In short: no account, no server, no analytics.

## License

MIT, see [LICENSE](LICENSE).
