package com.yogeshpaliyal.hisab.sync

import com.yogeshpaliyal.hisab.platform.GroupCipher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

class SyncException(message: String) : Exception(message)

/** A two-way pipe of text messages: a TCP socket on Wi-Fi, or a Nearby Connections link. */
interface MessageChannel {
    suspend fun send(message: String)

    /** Next message, or null when the other side has gone. */
    suspend fun receive(): String?
}

/** Runs one [SyncSession] over any [MessageChannel], sealing every message with the group key. */
object SyncRunner {
    suspend fun run(
        channel: MessageChannel,
        session: SyncSession,
        cipher: GroupCipher,
        lock: Mutex,
        timeoutMs: Long = 30_000,
    ) {
        suspend fun send(message: SyncMessage) {
            channel.send(cipher.seal(Wire.json.encodeToString(SyncMessage.serializer(), message)))
        }

        withTimeout(timeoutMs) {
            send(lock.withLock { session.start() })
            while (!session.isFinished) {
                val sealed = channel.receive() ?: throw SyncException("Connection closed early")
                val plain = cipher.open(sealed)
                    ?: throw SyncException("Couldn't decrypt. Is the other phone in this group?")
                val message = Wire.json.decodeFromString(SyncMessage.serializer(), plain)
                val replies = lock.withLock { session.onMessage(message) }
                replies.forEach { send(it) }
            }
        }
        session.error?.let { throw SyncException(it) }
    }
}

/**
 * Nearby Connections caps a bytes payload at 32 KB, so long messages go out in pieces.
 * Each piece starts with "1|" (more follow) or "0|" (last piece).
 */
object Chunks {
    const val MAX_CHARS = 24_000

    fun split(message: String): List<String> {
        val parts = message.chunked(MAX_CHARS).ifEmpty { listOf("") }
        return parts.mapIndexed { i, p -> (if (i == parts.lastIndex) "0|" else "1|") + p }
    }

    class Assembler {
        private val buffer = StringBuilder()

        /** Returns the whole message once its last piece arrives, otherwise null. */
        fun add(piece: String): String? {
            buffer.append(piece.substring(2))
            if (piece.startsWith("1|")) return null
            return buffer.toString().also { buffer.clear() }
        }
    }
}
