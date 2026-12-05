# Hisab privacy policy

**Effective date:** 5 December 2026

Hisab is an expense-sharing app for Android and iPhone, developed by Yogesh Paliyal. In short: **Hisab has no server and no account. It does not collect, upload, share or sell any of your data.**

## What Hisab keeps on your phone

In the app's private storage:

- your name, and a random id for this phone
- the groups you're in, with each group's key
- each group's expenses, payments and member names

All of it is deleted when you uninstall the app or clear its storage. Android cloud backup is turned off for Hisab, so the group key never leaves your phone that way.

## What leaves your phone

Only one thing: when Hisab is open, it syncs a group's expenses **directly with other phones in that group on the same local network**. Nothing goes to the internet or to any server.

- Every sync message is encrypted with the group's key (AES-256-GCM). Other devices on the network can't read it or change it.
- To find each other, phones announce a service on the local network (mDNS/Bonjour). The announcement contains a short random id for the group and for the phone, and the port to connect to. It contains no names or amounts.
- Anyone with a group's invite code can join that group and see its expenses. Share the code only with the people in the group.

## Permissions

| Permission | Why |
| --- | --- |
| Network, Wi-Fi state, multicast (Android) | Find roommates' phones on the Wi-Fi and sync with them. |
| Local Network (iPhone) | The same, on iOS. iOS asks once. |

Hisab has no analytics, ads or crash reporting.

## Contact

Questions: open an issue at https://github.com/yogeshpaliyal/Hisab/issues.
