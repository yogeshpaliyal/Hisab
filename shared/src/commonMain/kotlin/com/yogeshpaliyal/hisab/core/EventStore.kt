package com.yogeshpaliyal.hisab.core

/** authorDeviceId -> highest seq we hold from that author (all lower seqs are held too). */
typealias VersionVector = com.yogeshpaliyal.mela.VersionVector

/** A group's events (Mela's store, holding Hisab [Payload]s). */
typealias EventStore = com.yogeshpaliyal.mela.EventStore<Payload>
typealias InMemoryEventStore = com.yogeshpaliyal.mela.InMemoryEventStore<Payload>
