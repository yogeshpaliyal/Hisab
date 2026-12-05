package com.yogeshpaliyal.hisab.sync

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object Wire {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }
}

/** What's inside the invite QR / code: everything needed to join and decrypt the group. */
@Serializable
data class GroupInvite(
    val v: Int = 1,
    val groupId: String,
    val name: String,
    val key: String,
)

@OptIn(ExperimentalEncodingApi::class)
object Invites {
    private const val PREFIX = "hisab:"

    fun encode(invite: GroupInvite): String =
        PREFIX + Base64.UrlSafe.encode(Wire.json.encodeToString(GroupInvite.serializer(), invite).encodeToByteArray())

    fun decode(text: String): GroupInvite? = runCatching {
        val body = text.trim().removePrefix(PREFIX)
        Wire.json.decodeFromString(GroupInvite.serializer(), Base64.UrlSafe.decode(body).decodeToString())
    }.getOrNull()?.takeIf { it.groupId.isNotBlank() && it.key.isNotBlank() }
}

/**
 * An encrypted snapshot of a group's events, for syncing with someone who isn't nearby:
 * share it on WhatsApp (or anything), and they import it. Only phones in the group (with its
 * key) can read it. Importing is the same merge as a live sync, so importing an old file, the
 * same file twice, or files in any order is safe.
 *
 * Text form: "hisab-sync1:<groupId>:<sealed JSON>".
 */
@Serializable
data class SyncBundle(
    val groupId: String,
    val fromDeviceId: String,
    val fromName: String,
    val createdAtMillis: Long,
    val events: List<com.yogeshpaliyal.hisab.core.Envelope>,
)

object SyncBundles {
    private const val PREFIX = "hisab-sync1:"

    fun encode(groupId: String, sealed: String): String = "$PREFIX$groupId:$sealed"

    /** Splits a bundle into (groupId, sealed payload), or null if it isn't one. */
    fun parse(text: String): Pair<String, String>? {
        val body = text.trim().takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: return null
        val groupId = body.substringBefore(':', "").takeIf { it.isNotEmpty() } ?: return null
        return groupId to body.substringAfter(':')
    }

    fun isBundle(text: String): Boolean = text.trim().startsWith(PREFIX)
}
