package com.yogeshpaliyal.hisab.storage

import com.yogeshpaliyal.hisab.core.EventStore
import com.yogeshpaliyal.hisab.core.Payload
import okio.FileSystem
import okio.Path

/** A group's log on disk: Mela's JSON-lines file of Hisab events. */
object FileEventStore {
    fun open(file: Path, fs: FileSystem = FileSystem.SYSTEM): EventStore =
        com.yogeshpaliyal.mela.FileEventStore.open(file, Payload.serializer(), fs)
}
