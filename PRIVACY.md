# Hisab privacy policy

**Effective date:** 5 December 2026

Hisab is an expense-sharing app for Android and iPhone, developed by Yogesh Paliyal. In short: **Hisab has no server and no account. It does not collect, upload, share or sell any of your data.**

## What Hisab keeps on your phone

In the app's private storage:

- your name, and a random id for this phone
- the groups you're in, with each group's key
- each group's expenses, payments and member names

All of it is deleted when you uninstall the app or clear its storage.

**Google backup (Android):** Hisab's data is included in Android's backup to your Google account only when that backup is end-to-end encrypted with your screen lock (Android 9 and newer, with a PIN, pattern or password set). Google can't read it, and it lets you restore Hisab on a new phone as the same person. Without that encryption, Hisab's data is left out of the backup. You can turn backup off in your phone's settings.

## What leaves your phone

Only one thing: when a group is open, Hisab syncs that group's expenses **directly with other phones in the group**, over the local Wi-Fi network or, on Android, over Bluetooth / Wi-Fi Direct using Google Play services' Nearby Connections. Nothing goes to the internet or to any server.

- Every sync message is encrypted with the group's key (AES-256-GCM). Other devices on the network can't read it or change it.
- To find each other, phones announce themselves on the local network (mDNS/Bonjour) and, on Android, over Bluetooth via Nearby Connections. The announcement contains a short random id for the group and for the phone (and on Wi-Fi, the port to connect to). It contains no names or amounts.
- Anyone with a group's invite code can join that group and see its expenses. Share the code only with the people in the group.

## Permissions

| Permission | Why |
| --- | --- |
| Network, Wi-Fi state, multicast (Android) | Find roommates' phones on the Wi-Fi and sync with them. |
| Notifications, run in background, start at boot (Android) | Keep syncing when Hisab is closed (shown as a silent notification), and start again after the phone restarts. You can turn this off on the Sync tab. |
| Install apps (Android) | Installing Hisab's own updates from GitHub, after you confirm. |
| Nearby devices / Bluetooth (Android) | Find and connect to roommates' phones directly when you're not on the same Wi-Fi (Nearby Connections). Android also asks for Location, because Google's Nearby library requires it for Bluetooth scanning. Hisab never reads your location. |
| Local Network (iPhone) | The same, on iOS. iOS asks once. |

Hisab has no analytics, ads or crash reporting.

## Updates (Android)

About twice a day, and when you tap *Check for updates*, Hisab asks GitHub (api.github.com) for the newest release of Hisab, and downloads it from github.com if you choose to update. Like any web request, GitHub sees your IP address; nothing about you or your groups is sent. Android asks you to confirm every install.

## Contact

Questions: open an issue at https://github.com/yogeshpaliyal/Hisab/issues.
