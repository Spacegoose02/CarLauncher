package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.projection.InstalledApp
import com.spacegoose.carlauncher.projection.Projection
import com.spacegoose.carlauncher.projection.ProjectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionTest {
    private val zlink = InstalledApp("com.zjinnova.zlink", "ZLink")
    private val openHeadunit = InstalledApp("com.andrerinas.headunitrevived", "Open Headunit")
    private val renamedAutokit = InstalledApp("com.vendor.mirror", "AutoKit")
    private val spotify = InstalledApp("com.spotify.music", "Spotify")

    @Test fun `known packages and tell-tale names both count`() {
        assertEquals(setOf(ProjectionKind.ANDROID_AUTO), Projection.kindsOf(openHeadunit))
        assertEquals(ProjectionKind.entries.toSet(), Projection.kindsOf(renamedAutokit))
        assertTrue(Projection.kindsOf(spotify).isEmpty())
    }

    @Test fun `carplay never picks an android auto only app`() {
        assertEquals(listOf(renamedAutokit), Projection.candidates(ProjectionKind.CARPLAY, listOf(openHeadunit, renamedAutokit, spotify)))
    }

    @Test fun `known apps come before ones found by name`() {
        assertEquals(
            listOf("com.zjinnova.zlink", "com.andrerinas.headunitrevived", "com.vendor.mirror"),
            Projection.candidates(ProjectionKind.ANDROID_AUTO, listOf(renamedAutokit, openHeadunit, zlink)).map { it.packageName },
        )
    }

    @Test fun `the chosen app wins while it is installed`() {
        val installed = listOf(zlink, openHeadunit)
        assertEquals(openHeadunit.packageName, Projection.pick(ProjectionKind.ANDROID_AUTO, openHeadunit.packageName, installed))
        assertEquals(zlink.packageName, Projection.pick(ProjectionKind.ANDROID_AUTO, "gone.app", installed))
        assertNull(Projection.pick(ProjectionKind.CARPLAY, "", listOf(openHeadunit, spotify)))
    }
}
