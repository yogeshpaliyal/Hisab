package com.yogeshpaliyal.mela

import kotlinx.serialization.KSerializer
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/**
 * The event log as an append-only JSON-lines file. The log only ever grows, so appending is
 * all we need; a half-written last line (app killed mid-write) is skipped on load and the
 * event arrives again on the next sync.
 */
class FileEventStore<P> private constructor(
    private val file: Path,
    private val fs: FileSystem,
    private val serializer: KSerializer<Envelope<P>>,
    initial: List<Envelope<P>>,
) : InMemoryEventStore<P>(initial) {

    override fun onAccepted(events: List<Envelope<P>>) {
        fs.appendingSink(file, mustExist = false).buffer().use { sink ->
            events.forEach {
                sink.writeUtf8(MelaJson.json.encodeToString(serializer, it))
                sink.writeUtf8("\n")
            }
        }
    }

    companion object {
        /** Opens (or creates) the log at [file]; [payload] is the serializer of the app's event type. */
        fun <P> open(file: Path, payload: KSerializer<P>, fs: FileSystem = FileSystem.SYSTEM): FileEventStore<P> {
            val serializer = Envelope.serializer(payload)
            file.parent?.let { fs.createDirectories(it) }
            val events = if (!fs.exists(file)) emptyList() else fs.read(file) {
                generateSequence { readUtf8Line() }
                    .filter { it.isNotBlank() }
                    .mapNotNull { runCatching { MelaJson.json.decodeFromString(serializer, it) }.getOrNull() }
                    .toList()
            }
            return FileEventStore(file, fs, serializer, events)
        }
    }
}
