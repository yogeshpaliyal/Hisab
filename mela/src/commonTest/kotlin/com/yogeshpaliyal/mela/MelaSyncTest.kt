package com.yogeshpaliyal.mela

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A tiny app on top of Mela: a shared shopping list. */
@Serializable
sealed interface Shop {
    @Serializable
    @SerialName("item_added")
    data class Added(val item: String) : Shop

    @Serializable
    @SerialName("item_bought")
    data class Bought(val item: String) : Shop
}

class MelaSyncTest {
    private var millis = 1_000L
    private var ids = 0

    private fun log(id: String) = EventLog(id, InMemoryEventStore<Shop>(), { millis }, { "$id-${ids++}" })

    private fun session(log: EventLog<Shop>, protocol: Int = 1) =
        SyncSession(log, Shop.serializer(), "home", log.deviceId, protocol, "ShopList")

    /** Runs a full exchange between two sessions in memory, through JSON like a real transport. */
    private fun sync(a: SyncSession<Shop>, b: SyncSession<Shop>) {
        fun wire(m: SyncMessage) = MelaJson.json.decodeFromString(SyncMessage.serializer(), MelaJson.json.encodeToString(SyncMessage.serializer(), m))
        val toB = ArrayDeque(listOf(a.start()))
        val toA = ArrayDeque(listOf(b.start()))
        while (toA.isNotEmpty() || toB.isNotEmpty()) {
            toB.removeFirstOrNull()?.let { m -> b.onMessage(wire(m)).forEach { toA.addLast(it) } }
            toA.removeFirstOrNull()?.let { m -> a.onMessage(wire(m)).forEach { toB.addLast(it) } }
        }
    }

    private fun items(log: EventLog<Shop>) =
        log.store.all().sortedBy { it.hlc }.map { it.payload }

    @Test
    fun two_phones_end_up_with_the_same_events() {
        val a = log("A")
        val b = log("B")
        a.write(Shop.Added("milk"))
        millis += 10
        b.write(Shop.Added("bread"))
        sync(session(a), session(b))
        assertEquals(items(a), items(b))
        assertEquals(2, items(a).size)
    }

    @Test
    fun changes_pass_along_through_someone_else() {
        val a = log("A")
        val b = log("B")
        val c = log("C")
        a.write(Shop.Added("rice"))
        sync(session(a), session(b))
        millis += 10
        sync(session(b), session(c)) // C never met A
        assertEquals(listOf<Shop>(Shop.Added("rice")), items(c))
        millis += 10
        c.write(Shop.Bought("rice"))
        sync(session(c), session(b))
        sync(session(b), session(a))
        assertEquals(items(a), items(c))
    }

    @Test
    fun different_app_versions_refuse_to_sync() {
        val a = session(log("A"), protocol = 1)
        val b = session(log("B"), protocol = 2)
        sync(a, b)
        assertNotNull(a.error)
        assertEquals(2, a.peerProtocol)
        assertTrue(a.error!!.contains("Update ShopList"))
    }

    @Test
    fun the_log_line_format_is_plain_json() {
        val a = log("A")
        val e = a.write(Shop.Added("eggs"))
        val line = MelaJson.json.encodeToString(Envelope.serializer(Shop.serializer()), e)
        assertTrue(line.contains("\"author\":\"A\"") && line.contains("\"seq\":1") && line.contains("\"type\":\"item_added\""), line)
        assertEquals(e, MelaJson.json.decodeFromString(Envelope.serializer(Shop.serializer()), line))
    }

    @Test
    fun invite_links_round_trip_and_bundles_wrap() {
        val invites = InviteCodec("shop:", "https://example.com/j#", "shop://join/", "shop")
        val fresh = invites.fromSecret(ByteArray(16) { it.toByte() }, "Home")
        assertEquals(fresh, invites.decode(invites.link(fresh)))
        val bundles = BundleCodec("shop-sync1:")
        assertEquals("home" to "abc", bundles.parse(bundles.encode("home", "abc")))
    }
}
