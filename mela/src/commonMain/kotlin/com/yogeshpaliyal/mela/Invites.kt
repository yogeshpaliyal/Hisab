package com.yogeshpaliyal.mela

import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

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

/**
 * Invite codes and links for one app. [namespace] salts the id and key derivation (keep it
 * fixed forever: changing it changes every new group's id). The text forms are:
 *  - long: [prefix] + base64 JSON (accepted everywhere),
 *  - link: [linkBase] + compact code (the code sits after "#", so it never reaches a server),
 *  - app link: [appLinkPrefix] + compact code (opened by your join page).
 */
class InviteCodec(
    private val prefix: String,
    val LINK_BASE: String,
    val APP_LINK_PREFIX: String,
    private val namespace: String,
) {
    private val COMPACT_V2: Byte = 2
    private val SECRET_V3: Byte = 3
    private val b64url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    /** A new group's id and key, both derived from one short random secret, so its link stays short. */
    fun fromSecret(secret: ByteArray, name: String): GroupInvite {
        require(secret.size == 16)
        val id = Sha256.hash("$namespace-group-id:".encodeToByteArray() + secret).copyOf(16)
        val key = Sha256.hash("$namespace-group-key:".encodeToByteArray() + secret)
        return GroupInvite(
            groupId = Uuid.fromByteArray(id).toString(),
            name = name,
            key = Base64.Default.encode(key),
            secret = b64url.encode(secret),
        )
    }

    /** The long, original text form ([prefix] + base64 JSON). Still accepted everywhere. */
    fun encode(invite: GroupInvite): String =
        prefix + Base64.UrlSafe.encode(MelaJson.json.encodeToString(GroupInvite.serializer(), invite).encodeToByteArray())

    /**
     * A short link to share: the code sits after "#", so it never reaches the web server.
     * Compact form: [2][group id, 16 bytes][key, 32 bytes][name, UTF-8], base64url without padding.
     */
    fun link(invite: GroupInvite): String = LINK_BASE + (compact(invite) ?: encode(invite).removePrefix(prefix))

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

    /** Accepts a link, an app link, the long code, or a bare code. */
    fun decode(text: String): GroupInvite? {
        val t = text.trim()
        val body = when {
            t.startsWith(APP_LINK_PREFIX) -> t.removePrefix(APP_LINK_PREFIX)
            t.startsWith("http") && t.contains("#") -> t.substringAfter("#")
            else -> t.removePrefix(prefix)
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
        MelaJson.json.decodeFromString(
            GroupInvite.serializer(),
            Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(body).decodeToString(),
        )
    }.getOrNull()
}

