package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.media.chooseMediaSource
import com.spacegoose.carlauncher.settings.MediaSourcePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSelectionTest {
    private data class S(val name: String, val playing: Boolean)

    private fun pick(pref: MediaSourcePreference, wl: S?, vararg others: S) =
        chooseMediaSource(pref, wl, others.toList()) { it.playing }?.name

    private val wlPaused = S("wavelength", false)
    private val wlPlaying = S("wavelength", true)
    private val spotifyPlaying = S("spotify", true)
    private val podcastPaused = S("podcast", false)

    @Test fun `wavelength first prefers wavelength when it plays`() {
        assertEquals("wavelength", pick(MediaSourcePreference.WAVELENGTH_FIRST, wlPlaying, spotifyPlaying))
    }

    @Test fun `wavelength first yields to another app that is playing`() {
        assertEquals("spotify", pick(MediaSourcePreference.WAVELENGTH_FIRST, wlPaused, spotifyPlaying))
    }

    @Test fun `wavelength first keeps paused wavelength over paused others`() {
        assertEquals("wavelength", pick(MediaSourcePreference.WAVELENGTH_FIRST, wlPaused, podcastPaused))
    }

    @Test fun `wavelength only ignores other apps`() {
        assertNull(pick(MediaSourcePreference.WAVELENGTH_ONLY, null, spotifyPlaying))
    }

    @Test fun `any app prefers whatever plays`() {
        assertEquals("spotify", pick(MediaSourcePreference.ANY_APP, wlPaused, podcastPaused, spotifyPlaying))
        assertEquals("wavelength", pick(MediaSourcePreference.ANY_APP, wlPlaying, podcastPaused))
    }

    private val zlinkPlaying = S("zlink", true)
    private val zlinkPaused = S("zlink", false)

    private fun pickWithProjection(pref: MediaSourcePreference, wl: S?, vararg others: S) =
        chooseMediaSource(pref, wl, others.toList(), isProjection = { it.name == "zlink" }) { it.playing }?.name

    @Test fun `a playing phone projection wins over playing wavelength`() {
        assertEquals("zlink", pickWithProjection(MediaSourcePreference.WAVELENGTH_FIRST, wlPlaying, spotifyPlaying, zlinkPlaying))
        assertEquals("zlink", pickWithProjection(MediaSourcePreference.ANY_APP, wlPlaying, spotifyPlaying, zlinkPlaying))
    }

    @Test fun `wavelength only ignores phone projection`() {
        assertEquals("wavelength", pickWithProjection(MediaSourcePreference.WAVELENGTH_ONLY, wlPaused, zlinkPlaying))
    }

    @Test fun `a paused phone projection does not take over`() {
        assertEquals("wavelength", pickWithProjection(MediaSourcePreference.WAVELENGTH_FIRST, wlPlaying, zlinkPaused))
    }
}
