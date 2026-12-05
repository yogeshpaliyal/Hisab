package com.yogeshpaliyal.hisab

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

    @Test fun garbageIsRejected() {
        assertNull(Invites.decode("hello"))
        assertNull(Invites.decode(Invites.LINK_BASE + "AAAA"))
    }
}
