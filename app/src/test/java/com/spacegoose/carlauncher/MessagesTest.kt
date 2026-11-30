package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.notifications.CallRole
import com.spacegoose.carlauncher.notifications.IncomingMessage
import com.spacegoose.carlauncher.notifications.Messages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesTest {
    private fun msg(key: String, sender: String, at: Long, pkg: String = "com.whatsapp") =
        IncomingMessage(key, pkg, "WhatsApp", sender, "hi", at, canReply = true)

    @Test fun newestFirstOnePerSenderAndRecentOnly() {
        val now = 100_000_000L
        val shown = Messages.forDisplay(
            listOf(
                msg("a", "Mom", now - 5_000),
                msg("b", "Mom", now - 1_000),
                msg("c", "Sam", now - 2_000),
                msg("d", "Old", now - Messages.SHOW_FOR_MS - 1),
            ),
            now,
        )
        assertEquals(listOf("b", "c"), shown.map { it.key })
    }

    @Test fun summariesAreSkipped() {
        assertTrue(Messages.isSummaryText("3 new messages"))
        assertTrue(Messages.isSummaryText("12 messages from 4 chats"))
        assertFalse(Messages.isSummaryText("Running 5 minutes late"))
    }

    @Test fun callButtonsByLabel() {
        assertEquals(CallRole.ANSWER, Messages.callActionRole("Answer"))
        assertEquals(CallRole.ANSWER, Messages.callActionRole("Answer as video"))
        assertEquals(CallRole.DECLINE, Messages.callActionRole("Decline"))
        assertEquals(CallRole.DECLINE, Messages.callActionRole("Hang up"))
        assertNull(Messages.callActionRole("Speaker"))
    }

    @Test fun spokenText() {
        assertEquals("Mom says: hi", Messages.spoken(msg("a", "Mom", 0)))
    }
}
