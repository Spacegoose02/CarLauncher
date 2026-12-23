package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.notifications.SpeechTracker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTrackerTest {
    @Test fun musicComesBackAfterTheLastOne() {
        val t = SpeechTracker()
        val first = t.begin()
        val second = t.begin()
        assertFalse(t.end(first))
        assertTrue(t.end(second))
    }

    @Test fun lateReportsAfterStoppingDoNothing() {
        val t = SpeechTracker()
        val cutOff = t.begin()
        t.clear()
        val next = t.begin()
        assertFalse(t.end(cutOff))
        assertTrue(t.end(next))
    }
}
