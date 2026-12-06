# Mela

**Phone-to-phone sync for small groups. No server, no account.**

Mela (मेला, "a gathering") is a Kotlin Multiplatform library for apps where a few people who
meet in person keep one shared record: flatmates, a family, a trip, a shop. Every phone keeps
the whole log; when two phones meet, they swap what the other is missing, including changes
they picked up from someone else. It powers [Hisab](../README.md).

## What you get

- **An append-only event log** with hybrid logical clocks: a total order that follows real time
  and never breaks cause and effect, even with wrong phone clocks.
- **A gossip sync protocol** over any text channel: version vectors, batches, relay through
  third phones (A meets B, B meets C, C has A's changes).
- **Transports:** local Wi-Fi (TCP + mDNS, interoperates with iOS Bonjour) and Google Nearby
  Connections (Bluetooth, Wi-Fi Direct) on Android, with chunking for Nearby's size limit.
- **Encryption:** every message and file sealed with the group's AES-256-GCM key.
- **Files for people far away:** an encrypted bundle to share on WhatsApp; importing merges.
- **Invites:** short links and QR codes; a new group's id and key come from one 16-byte secret.
- **Device approval:** one person on several devices, shared household devices, removing a
  lost phone, and restoring your own phone from backup, all decided from the log itself.

You bring your own event types (a sealed interface) and fold them into your app's state.

## Quick look

```kotlin
@Serializable sealed interface Shop {
    @Serializable @SerialName("item_added") data class Added(val item: String) : Shop
}

val log = EventLog(deviceId, FileEventStore.open(path, Shop.serializer()), clock::now)
log.write(Shop.Added("milk"))

// When two phones connect (LanTransport, Nearby, or your own MessageChannel):
val session = SyncSession(log, Shop.serializer(), groupId, myName, protocol = 1, appName = "ShopList")
SyncRunner.run(channel, session, cipher, lock)

val items = log.store.all().sortedBy { it.hlc }.map { it.payload }
```

See `src/commonTest/kotlin/com/yogeshpaliyal/mela/MelaSyncTest.kt` for a whole example.

## Platforms

| | Android | iOS |
|---|---|---|
| Event log, sync protocol, files, invites, device approval | Yes | Yes |
| Encryption | `AesGcmCrypto` | Implement `CryptoProvider` (CryptoKit) |
| Wi-Fi discovery | `NsdDiscovery` | Implement `PeerDiscovery` (Bonjour) |
| Bluetooth / Wi-Fi Direct | `NearbyConnectionsTransport` | Not yet |

Hisab's Swift implementations for iOS are in `iosApp/` and can be copied.

## Status

Early: the API follows what Hisab needs and may change. It lives inside the Hisab repo for
now and will move to its own repo and Maven Central once it settles. MIT licensed.
