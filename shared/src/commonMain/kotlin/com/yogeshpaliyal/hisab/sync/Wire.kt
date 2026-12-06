package com.yogeshpaliyal.hisab.sync

import com.yogeshpaliyal.hisab.core.Payload
import com.yogeshpaliyal.mela.BundleCodec
import com.yogeshpaliyal.mela.InviteCodec
import com.yogeshpaliyal.mela.MelaJson

object Wire {
    val json = MelaJson.json
}

/** What's inside an invite: everything needed to join and decrypt the group. */
typealias GroupInvite = com.yogeshpaliyal.mela.GroupInvite

/**
 * Hisab's invite codes and links. The "hisab" namespace salts new groups' ids and keys from
 * their secret: never change it. Links open docs/j/ (GitHub Pages), which hands the code to
 * the app as hisab://join/<code>.
 */
val Invites = InviteCodec(
    prefix = "hisab:",
    LINK_BASE = "https://github.yogeshpaliyal.com/Hisab/j#",
    APP_LINK_PREFIX = "hisab://join/",
    namespace = "hisab",
)

/** An encrypted snapshot of a group's events, shared on WhatsApp (see Mela's SyncBundle). */
typealias SyncBundle = com.yogeshpaliyal.mela.SyncBundle<Payload>

val SyncBundleSerializer = com.yogeshpaliyal.mela.SyncBundle.serializer(Payload.serializer())

/** Text form: "hisab-sync1:<groupId>:<sealed JSON>". */
val SyncBundles = BundleCodec("hisab-sync1:")

