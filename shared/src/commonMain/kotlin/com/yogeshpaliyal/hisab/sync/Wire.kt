package com.yogeshpaliyal.hisab.sync

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.uuid.Uuid
import com.yogeshpaliyal.hisab.core.Sha256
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
    /** For groups made since short links: 16 random bytes (base64url) that the id and key come from. */
    val secret: String? = null,
)

@OptIn(ExperimentalEncodingApi::class)
object Invites {
    private const val PREFIX = "hisab:"

    /** Invite links open this page (docs/j/, GitHub Pages), which hands the code to the app. */
    const val LINK_BASE = "https://github.yogeshpaliyal.com/Hisab/j#"

    /** In-app deep link the join page opens: hisab://join/<code>. */
    const val APP_LINK_PREFIX = "hisab://join/"

    private const val COMPACT_V2: Byte = 2
    private const val SECRET_V3: Byte = 3
    private val b64url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    /** A new group's id and key, both derived from one short random secret, so its link stays short. */
    fun fromSecret(secret: ByteArray, name: String): GroupInvite {
        require(secret.size == 16)
        val id = Sha256.hash("hisab-group-id:".encodeToByteArray() + secret).copyOf(16)
        val key = Sha256.hash("hisab-group-key:".encodeToByteArray() + secret)
        return GroupInvite(
            groupId = Uuid.fromByteArray(id).toString(),
            name = name,
            key = Base64.Default.encode(key),
            secret = b64url.encode(secret),
        )
    }

    /** The long, original text form ("hisab:" + base64 JSON). Still accepted everywhere. */
    fun encode(invite: GroupInvite): String =
        PREFIX + Base64.UrlSafe.encode(Wire.json.encodeToString(GroupInvite.serializer(), invite).encodeToByteArray())

    /**
     * A short link to share: the code sits after "#", so it never reaches the web server.
     * Compact form: [2][group id, 16 bytes][key, 32 bytes][name, UTF-8], base64url without padding.
     */
    fun link(invite: GroupInvite): String = LINK_BASE + (compact(invite) ?: encode(invite).removePrefix(PREFIX))

    private fun compact(invite: GroupInvite): String? = runCatching {
        // Short form: [3][secret, 16 bytes][name]. Only if the secret really gives this id and key.
        invite.secret?.let { s ->
            val secret = b64url.decode(s)
            val derived = fromSecret(secret, invite.name)
            if (derived.groupId == invite.groupId && derived.key == invite.key) {
                return b64url.encode(byteArrayOf(SECRET_V3) + secret + invite.name.encodeToByteArray())
            }
        }
        val id = Uuid.parse(invite.groupId).toByteArray()
        val key = Base64.Default.decode(invite.key)
        if (key.size != 32) return null
        val bytes = byteArrayOf(COMPACT_V2) + id + key + invite.name.encodeToByteArray()
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)
    }.getOrNull()

    /** Accepts a link, an app link, the long "hisab:" code, or a bare code. */
    fun decode(text: String): GroupInvite? {
        val t = text.trim()
        val body = when {
            t.startsWith(APP_LINK_PREFIX) -> t.removePrefix(APP_LINK_PREFIX)
            t.startsWith("http") && t.contains("#") -> t.substringAfter("#")
            else -> t.removePrefix(PREFIX)
        }.trim().trimEnd('/')
        return (fromCompact(body) ?: fromJson(body))?.takeIf { it.groupId.isNotBlank() && it.key.isNotBlank() }
    }

    private fun fromCompact(body: String): GroupInvite? = runCatching {
        val bytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(body)
        if (bytes.size >= 17 && bytes[0] == SECRET_V3) {
            return fromSecret(bytes.copyOfRange(1, 17), bytes.copyOfRange(17, bytes.size).decodeToString())
        }
        if (bytes.size < 49 || bytes[0] != COMPACT_V2) return null
        GroupInvite(
            groupId = Uuid.fromByteArray(bytes.copyOfRange(1, 17)).toString(),
            key = Base64.Default.encode(bytes.copyOfRange(17, 49)),
            name = bytes.copyOfRange(49, bytes.size).decodeToString(),
        )
    }.getOrNull()

    private fun fromJson(body: String): GroupInvite? = runCatching {
        Wire.json.decodeFromString(
            GroupInvite.serializer(),
            Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(body).decodeToString(),
        )
    }.getOrNull()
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
    /** The sync version of the app that made it (files from before version 4 don't say). */
    val protocol: Int = 3,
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
