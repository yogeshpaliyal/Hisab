package com.yogeshpaliyal.mela

import kotlinx.serialization.Serializable

/**
 * An encrypted snapshot of a group's events, for syncing with someone who isn't nearby:
 * share it on WhatsApp (or anything), and they import it. Only phones in the group (with its
 * key) can read it. Importing is the same merge as a live sync, so importing an old file, the
 * same file twice, or files in any order is safe.
 *
 * Text form: see [BundleCodec].
 */
@Serializable
data class SyncBundle<P>(
    val groupId: String,
    val fromDeviceId: String,
    val fromName: String,
    val createdAtMillis: Long,
    val events: List<Envelope<P>>,
    /** The sync version of the app that made it. */
    val protocol: Int = 3,
)

/** The text wrapper around a sealed bundle: "[prefix]<groupId>:<sealed>". */
class BundleCodec(private val prefix: String) {
    fun encode(groupId: String, sealed: String): String = "$prefix$groupId:$sealed"

    /** Splits a bundle into (groupId, sealed payload), or null if it isn't one. */
    fun parse(text: String): Pair<String, String>? {
        val body = text.trim().takeIf { it.startsWith(prefix) }?.removePrefix(prefix) ?: return null
        val groupId = body.substringBefore(':', "").takeIf { it.isNotEmpty() } ?: return null
        return groupId to body.substringAfter(':')
    }

    fun isBundle(text: String): Boolean = text.trim().startsWith(prefix)
}
