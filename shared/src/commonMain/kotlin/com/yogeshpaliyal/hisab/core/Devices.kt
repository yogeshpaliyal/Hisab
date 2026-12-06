package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.mela.Approval
import com.yogeshpaliyal.mela.DeviceAuth
import com.yogeshpaliyal.mela.DeviceEvents
import com.yogeshpaliyal.mela.Removal
import com.yogeshpaliyal.mela.Restore

/** Tells Mela's device rules which Hisab events create the group, publish proofs and approve, remove or restore devices. */
object HisabDeviceEvents : DeviceEvents<Payload> {
    override fun groupCreated(p: Payload) = (p as? Payload.GroupCreated)?.groupId
    override fun proof(p: Payload) = (p as? Payload.MemberJoined)?.let { m -> m.proof?.let { m.memberId to it } }
    override fun approval(p: Payload) = (p as? Payload.DeviceApproved)?.let { Approval(it.code, it.asId, it.sharedName) }
    override fun removal(p: Payload) = (p as? Payload.DeviceRemoved)?.let { Removal(it.installId, it.memberId) }
    override fun restore(p: Payload) = (p as? Payload.DeviceRestored)?.let { Restore(it.memberId, it.reveal, it.nextProof) }
    override fun guestAdded(p: Payload) = (p as? Payload.GuestAdded)?.guestId
}

/**
 * Which device may write as whom in a Hisab group (Mela's [DeviceAuth]). The "hisab"
 * namespace salts approval codes and restore steps: never change it.
 */
val Devices = DeviceAuth("hisab", HisabDeviceEvents)
