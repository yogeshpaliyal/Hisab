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
