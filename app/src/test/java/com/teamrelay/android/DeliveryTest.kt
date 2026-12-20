package com.teamrelay.android

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class DeliveryTest {
    private val beforeSpring = Instant.parse("2026-03-07T15:30:00Z").toEpochMilli()
    private val recipient = User("peer", "Peer", zone = "America/Los_Angeles")

    @Test fun suggestedTimesFollowRecipientThroughSpringForward() {
        val times = deliveryTimes(recipient, beforeSpring)
        assertEquals(28, times.size)
        assertEquals(ZoneOffset.ofHours(-8), recipient.local(times.first()).offset)
        assertEquals(ZoneOffset.ofHours(-7), recipient.local(times[4]).offset)
        assertEquals(23 * 3_600_000L, times[4] - times[0])
        assertTrue(times.all { recipient.local(it).hour in listOf(9,12,15,18) && it > beforeSpring })
    }

    @Test fun scheduledMediaIsVisibleOnlyToSenderUntilDue() {
        val db = SocialState("me", listOf(User("me", "Me"), recipient), emptyList())
        val at = beforeSpring + 3_600_000L
        val media = listOf(Media("file:///demo/avatar.jpg"))
        val sent = db.applyDemo(Action("message", recipient.id, media = media, sendAt = at), beforeSpring)
        val pending = sent.visible(beforeSpring).messages.single()
        assertEquals(media, pending.media)
        val peer = sent.copy(me = recipient.id)
        assertTrue(peer.visible(at - 1).messages.isEmpty())
        assertEquals(media, peer.visible(at).messages.single().media)
        assertEquals(db, sent.applyDemo(Action("cancel", pending.id), beforeSpring))
        assertEquals(sent, sent.applyDemo(Action("cancel", pending.id), at))
        assertTrue(sent.applyDemo(Action("block", recipient.id, true), beforeSpring).messages.isEmpty())
    }
}
