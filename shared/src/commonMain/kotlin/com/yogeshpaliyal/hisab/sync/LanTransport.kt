package com.yogeshpaliyal.hisab.sync

import com.yogeshpaliyal.hisab.platform.GroupCipher
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.ServerSocket
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readUTF8Line
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

class SyncException(message: String) : Exception(message)

/**
 * Sync over a plain TCP socket on the local network. One line per message; every line is
 * the JSON message sealed with the group key, so other devices on the Wi-Fi can neither read
 * the data nor inject events, and a phone from another group can't sync with this one.
 */
object LanTransport {
    private const val MAX_LINE = 16 * 1024 * 1024
    private const val TIMEOUT_MS = 30_000L

    val selector by lazy { SelectorManager(Dispatchers.Default) }

    suspend fun connect(host: String, port: Int): Socket =
        withTimeout(10_000) { aSocket(selector).tcp().connect(host, port) }

    /** Runs one full [SyncSession] over [socket] and closes it. [lock] guards the replica. */
    suspend fun run(socket: Socket, session: SyncSession, cipher: GroupCipher, lock: Mutex) {
        socket.closing {
            val input = socket.openReadChannel()
            val output = socket.openWriteChannel(autoFlush = true)

            suspend fun send(message: SyncMessage) {
                val plain = Wire.json.encodeToString(SyncMessage.serializer(), message)
                output.writeStringUtf8(cipher.seal(plain) + "\n")
            }

            withTimeout(TIMEOUT_MS) {
                send(lock.withLock { session.start() })
                while (!session.isFinished) {
                    val line = input.readUTF8Line(MAX_LINE)
                        ?: throw SyncException("Connection closed early")
                    val plain = cipher.open(line)
                        ?: throw SyncException("Couldn't decrypt. Is the other phone in this group?")
                    val message = Wire.json.decodeFromString(SyncMessage.serializer(), plain)
                    val replies = lock.withLock { session.onMessage(message) }
                    replies.forEach { send(it) }
                }
            }
            session.error?.let { throw SyncException(it) }
        }
    }
}

private inline fun <T> Socket.closing(block: (Socket) -> T): T =
    try { block(this) } finally { runCatching { close() } }

/** Accepts sync connections from peers on a random port. */
class LanSyncServer(
    private val scope: CoroutineScope,
    private val onConnection: suspend (Socket) -> Unit,
) {
    private var server: ServerSocket? = null
    private var acceptJob: Job? = null

    /** Starts listening (if not already) and returns the port. */
    suspend fun start(): Int {
        server?.let { return (it.localAddress as InetSocketAddress).port }
        val s = aSocket(LanTransport.selector).tcp().bind("0.0.0.0", 0)
        server = s
        acceptJob = scope.launch {
            while (isActive) {
                val socket = runCatching { s.accept() }.getOrNull() ?: break
                launch { runCatching { onConnection(socket) } }
            }
        }
        return (s.localAddress as InetSocketAddress).port
    }

    fun stop() {
        acceptJob?.cancel()
        runCatching { server?.close() }
        server = null
    }
}
