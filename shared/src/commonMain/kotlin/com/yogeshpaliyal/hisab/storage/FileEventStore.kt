package com.yogeshpaliyal.hisab.storage

import com.yogeshpaliyal.hisab.core.Envelope
import com.yogeshpaliyal.hisab.core.InMemoryEventStore
import com.yogeshpaliyal.hisab.sync.Wire
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/**
 * The event log as an append-only JSON-lines file. The log only ever grows, so appending is
 * all we need; a half-written last line (app killed mid-write) is skipped on load and the
 * event arrives again on the next sync.
 */
class FileEventStore private constructor(
    private val file: Path,
    private val fs: FileSystem,
    initial: List<Envelope>,
) : InMemoryEventStore(initial) {

    override fun onAccepted(events: List<Envelope>) {
        fs.appendingSink(file, mustExist = false).buffer().use { sink ->
            events.forEach {
                sink.writeUtf8(Wire.json.encodeToString(Envelope.serializer(), it))
                sink.writeUtf8("\n")
            }
        }
    }

    companion object {
        fun open(file: Path, fs: FileSystem = FileSystem.SYSTEM): FileEventStore {
            file.parent?.let { fs.createDirectories(it) }
            val events = if (!fs.exists(file)) emptyList() else fs.read(file) {
                generateSequence { readUtf8Line() }
                    .filter { it.isNotBlank() }
                    .mapNotNull { runCatching { Wire.json.decodeFromString(Envelope.serializer(), it) }.getOrNull() }
                    .toList()
            }
            return FileEventStore(file, fs, events)
        }
    }
}
