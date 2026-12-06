package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.hisab.sync.Wire
import kotlin.test.Test
import kotlin.test.assertEquals

/** Logs written before the sync engine became Mela must still load, and new lines look the same. */
class WireCompatTest {
    private val oldLine =
        """{"id":"e1","author":"A","seq":1,"hlc":{"wallMillis":1000,"counter":0,"node":"A"},""" +
            """"payload":{"type":"group_created","groupId":"g1","name":"Flat 302","currency":"INR"},"member":null}"""

    @Test
    fun old_log_lines_still_load_and_encode_the_same() {
        val e = Wire.json.decodeFromString(EnvelopeSerializer, oldLine)
        assertEquals(Payload.GroupCreated("g1", "Flat 302"), e.payload)
        assertEquals(Hlc(1000, 0, "A"), e.hlc)
        assertEquals(oldLine, Wire.json.encodeToString(EnvelopeSerializer, e))
    }
}
