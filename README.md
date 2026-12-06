<p align="center"><img src="docs/social-card.jpg" alt="Hisab: split shared expenses with your group, shown with the Expenses tab and the Sync tab on two phones" width="100%"></p>

<h1 align="center"><img src="docs/logo.svg" width="44" align="center" alt=""> Hisab: Split Expenses, No Server</h1>

<p align="center"><b>For flatmates, trips, hostels, couples and any group that shares costs.</b><br>
Add an expense and everyone's phone has it, synced directly over Wi-Fi, Bluetooth or WhatsApp.</p>

<p align="center">
  <a href="https://github.com/yogeshpaliyal/Hisab/releases/latest"><b>⬇ Download the latest APK</b></a> &nbsp;·&nbsp; <a href="https://github.yogeshpaliyal.com/Hisab/"><b>Website</b></a>
</p>

<p align="center">
  <a href="https://github.com/yogeshpaliyal/Hisab/releases/latest"><img src="https://img.shields.io/github/v/release/yogeshpaliyal/Hisab?label=latest&style=flat-square" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0 and later">
  <img src="https://img.shields.io/badge/server-none-006C4C?style=flat-square" alt="No server">
  <img src="https://img.shields.io/badge/account-none-006C4C?style=flat-square" alt="No account">
  <img src="https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Multiplatform">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/yogeshpaliyal/Hisab?style=flat-square" alt="License"></a>
  <a href="https://github.com/sponsors/yogeshpaliyal"><img src="https://img.shields.io/github/sponsors/yogeshpaliyal?label=sponsor&logo=githubsponsors&style=flat-square&color=EA4AAA" alt="Sponsor on GitHub"></a>
</p>

---

## What is Hisab?

Hisab (हिसाब, "the accounts") tracks what a group spends together and who owes whom. **No sign-up, no server**:
each phone keeps its own copy, and phones catch each other up whenever they meet.

Made for groups that are together in person:

- **Flatmates and roommates**: rent, groceries, Wi-Fi and the maid, month after month
- **Trips**: hotels, cabs and meals, even in the hills with no signal
- **Hostels and PGs**: mess bills and shared supplies in one room or a whole floor
- **Couples**: who paid for what, without a spreadsheet
- **Office lunch groups, families, clubs**: anything you split often

## How it works

<table>
  <tr>
    <td width="50%"><img src="docs/intro/book.svg" alt="A phone with the group's expenses, the Hisab logo and three people around it"><br><b>One account book for your group</b><br>Flatmates, a trip, a hostel room or a couple: add what you spend together, and Hisab works out who owes whom.</td>
    <td width="50%"><img src="docs/intro/nearby.svg" alt="Two phones side by side with a Wi-Fi signal between them and the same new expense on both"><br><b>Phones update each other</b><br>On the same Wi-Fi or near each other, phones swap new expenses by themselves. No internet, no sign-up.</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/intro/relay.svg" alt="Three phones in a row passing the same new expense along, each with its owner below"><br><b>Changes pass along</b><br>Missed someone today? Their expenses reach you through whoever they met. Or send an update on WhatsApp.</td>
    <td width="50%"><img src="docs/intro/settle.svg" alt="One person paying another with an arrow and the Hisab coin between them, and a check mark"><br><b>Settle up simply</b><br>See the fewest payments that clear everything. Free, no limits, and your records stay on your phones.</td>
  </tr>
</table>

## Features

- **Split any way**: equally, exact amounts, percentages or shares
- **Settle up** in the fewest payments, with part payments and undo
- **Syncs without internet**: same Wi-Fi, Bluetooth nearby, or an encrypted file on WhatsApp
- **Changes travel through the group**: A meets B, B meets C, and C has A's expense
- **See what changed**: edit history, safe deletes you can restore, and notifications
- **Reports** for any date range: who paid what and each person's real share
- **Private**: end-to-end encrypted, no account, no analytics

## Get Hisab

- **Android 8.0+**: download `hisab-vX.Y.Z.apk` from the [latest release](https://github.com/yogeshpaliyal/Hisab/releases/latest). It updates itself from inside the app.
- **iPhone (beta)**: download the `.ipa` from the same release and install it with [Sideloadly](https://sideloadly.io) using your own Apple ID (reinstall every 7 days).

## How sync works

Every change is saved as a small event, and phones swap only the events the other is missing,
including ones they got from someone else. Everyone ends up with the same balances, in any order.
More in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md), along with how to build and release.

## Privacy

No account, no server, no analytics. See [PRIVACY.md](PRIVACY.md).

## License

MIT, see [LICENSE](LICENSE).
