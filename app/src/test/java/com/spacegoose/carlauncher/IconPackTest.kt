package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.apps.IconPacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IconPackTest {
    @Test fun normalizesAppFilterComponents() {
        assertEquals("com.waze/com.waze.FreeMapAppActivity", IconPacks.normalize("ComponentInfo{com.waze/com.waze.FreeMapAppActivity}"))
        assertEquals("com.app/com.app.Main", IconPacks.normalize("ComponentInfo{com.app/.Main}"))
        assertEquals("com.app/com.app.Main", IconPacks.normalize(" ComponentInfo{com.app/com.app.Main} "))
    }

    @Test fun rejectsMalformed() {
        assertNull(IconPacks.normalize("ComponentInfo{}"))
        assertNull(IconPacks.normalize("ComponentInfo{com.app/}"))
        assertNull(IconPacks.normalize("ComponentInfo{/com.app.Main}"))
    }
}
