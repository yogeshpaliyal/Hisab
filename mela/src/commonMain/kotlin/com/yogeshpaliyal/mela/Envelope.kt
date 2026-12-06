package com.yogeshpaliyal.mela

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/** The JSON settings every Mela message, file and log line uses. */
object MelaJson {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }
}

fun randomId(): String = Uuid.random().toString()

/**
 * One immutable entry in a group's log, carrying an app event [payload] of type [P] (usually
 * a sealed interface of the app's events). Events are never changed or removed; edits and
 * deletes are new events.
 *
 * (author, seq) is unique and gap-free per author: an install's events are numbered 1, 2, 3…
 * The author is the install, not the person: a phone restored from a backup gets a new
 * author id (while keeping the person's member id), so it can never reuse a number that
 * the old phone already gave out after the backup was taken.
 * That is what makes the version vector ("I have A up to 5, B up to 2") enough to know
 * exactly which events a peer is missing.
 */
@Serializable
data class Envelope<P>(
    val id: String,
    /** The install that wrote it; numbers its events 1, 2, 3… */
    val author: String,
    val seq: Long,
    val hlc: Hlc,
    val payload: P,
    /** The person (member id) it's from, when that differs from [author] (e.g. after a restore). */
    val member: String? = null,
) {
    /** Who made this change, as a group member. */
    val by: String get() = member ?: author
}
