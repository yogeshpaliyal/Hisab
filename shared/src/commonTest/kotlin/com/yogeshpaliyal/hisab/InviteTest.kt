package com.yogeshpaliyal.hisab

import com.yogeshpaliyal.hisab.core.Sha256
import com.yogeshpaliyal.hisab.sync.GroupInvite
import com.yogeshpaliyal.hisab.sync.Invites
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InviteTest {
    private val invite = GroupInvite(
        groupId = "3f2a9c1e-7b4d-4e8a-9f10-2c3d4e5f6a7b",
        name = "Flat 302 · घर",
        key = Base64.Default.encode(ByteArray(32) { (it * 7).toByte() }),
    )

    @Test fun linkRoundTrips() {
        val link = Invites.link(invite)
        assertTrue(link.startsWith(Invites.LINK_BASE))
        assertTrue(link.length < 140, "link is short: ${link.length}")
        assertEquals(invite, Invites.decode(link))
    }

    @Test fun appLinkAndBareCodeWork() {
        val code = Invites.link(invite).substringAfter("#")
        assertEquals(invite, Invites.decode(Invites.APP_LINK_PREFIX + code))
        assertEquals(invite, Invites.decode(code))
        assertEquals(invite, Invites.decode("  Join us: ${Invites.link(invite)}  ".substringAfter("Join us: ")))
    }

    @Test fun oldLongCodeStillWorks() {
        assertEquals(invite, Invites.decode(Invites.encode(invite)))
    }

    @Test fun nonUuidGroupFallsBackToLongForm() {
        val odd = invite.copy(groupId = "not-a-uuid")
        assertEquals(odd, Invites.decode(Invites.link(odd)))
    }

    @Test fun sha256MatchesKnownVectors() {
        fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(Sha256.hash("abc".encodeToByteArray())))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(Sha256.hash(ByteArray(0))))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            hex(Sha256.hash("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())),
        )
    }

    @Test fun newGroupLinkIsShort() {
        val fresh = Invites.fromSecret(ByteArray(16) { (it * 13 + 5).toByte() }, "Flat 302")
        val link = Invites.link(fresh)
        assertTrue(link.length <= 80, "short link: ${link.length} $link")
        assertEquals(fresh, Invites.decode(link))
        // Same secret, same group: everyone who joins derives the same id and key.
        assertEquals(fresh.groupId, Invites.fromSecret(ByteArray(16) { (it * 13 + 5).toByte() }, "x").groupId)
    }

    @Test fun oldGithubIoLinkStillWorks() {
        val code = Invites.link(invite).substringAfter("#")
        assertEquals(invite, Invites.decode("https://yogeshpaliyal.github.io/Hisab/join#$code"))
    }

    @Test fun garbageIsRejected() {
        assertNull(Invites.decode("hello"))
        assertNull(Invites.decode(Invites.LINK_BASE + "AAAA"))
    }
}
