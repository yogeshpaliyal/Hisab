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
import kotlinx.coroutines.withTimeout

/**
 * Sync over a plain TCP socket on the local network, one sealed message per line. Other
 * devices on the Wi-Fi can neither read the data nor inject events, and a phone from another
 * group can't sync with this one.
 */
object LanTransport {
    private const val MAX_LINE = 16 * 1024 * 1024

    val selector by lazy { SelectorManager(Dispatchers.Default) }

    suspend fun connect(host: String, port: Int): Socket =
        withTimeout(10_000) { aSocket(selector).tcp().connect(host, port) }

    /** Runs one full [SyncSession] over [socket] and closes it. [lock] guards the replica. */
    suspend fun run(socket: Socket, session: SyncSession, cipher: GroupCipher, lock: Mutex) {
        try {
            val input = socket.openReadChannel()
            val output = socket.openWriteChannel(autoFlush = true)
            val channel = object : MessageChannel {
                override suspend fun send(message: String) = output.writeStringUtf8(message + "\n")
                override suspend fun receive(): String? = input.readUTF8Line(MAX_LINE)
            }
            SyncRunner.run(channel, session, cipher, lock)
        } finally {
            runCatching { socket.close() }
        }
    }
}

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
