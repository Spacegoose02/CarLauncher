package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.extras.BackupFile
import com.spacegoose.carlauncher.extras.VideoFiles
import com.spacegoose.carlauncher.ui.greetingFor
import com.spacegoose.carlauncher.update.ApkAsset
import com.spacegoose.carlauncher.update.Releases
import com.spacegoose.carlauncher.update.Signers
import com.spacegoose.carlauncher.vehicle.Constellation
import com.spacegoose.carlauncher.vehicle.Gnss
import com.spacegoose.carlauncher.vehicle.Satellite
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private val sha = "a".repeat(64)
    private val latest = """
        {
          "tag_name": "v0.3.0",
          "name": "Car Launcher 0.3.0",
          "draft": false,
          "prerelease": false,
          "html_url": "https://github.com/Spacegoose02/carlauncher/releases/tag/v0.3.0",
          "body": "## What's new\n* **Videos** in the map box\n* See [the docs](https://example.com)",
          "assets": [
            {"name": "CarLauncher-v0.3.0-debug.apk", "browser_download_url": "https://github.com/x/debug.apk", "size": 20, "digest": "sha256:${"b".repeat(64)}"},
            {"name": "CarLauncher-v0.3.0.apk", "browser_download_url": "https://github.com/x/release.apk", "size": 10, "digest": "sha256:$sha"}
          ]
        }
    """.trimIndent()

    @Test fun readsTheLatestRelease() {
        val r = Releases.parseLatest(latest)!!
        assertEquals("0.3.0", r.version)
        assertEquals("Car Launcher 0.3.0", r.title)
        assertEquals("https://github.com/Spacegoose02/carlauncher/releases/tag/v0.3.0", r.pageUrl)
        assertEquals(ApkAsset("CarLauncher-v0.3.0.apk", "https://github.com/x/release.apk", 10, sha), r.apk)
    }

    @Test fun skipsDraftsPrereleasesAndJunk() {
        assertNull(Releases.parseLatest(latest.replace("\"prerelease\": false", "\"prerelease\": true")))
        assertNull(Releases.parseLatest(latest.replace("\"draft\": false", "\"draft\": true")))
        assertNull(Releases.parseLatest(latest.replace("v0.3.0\",\n  \"name", "latest-debug\",\n  \"name")))
        assertNull(Releases.parseLatest("not json"))
        assertNull(Releases.parseLatest("[]"))
    }

    @Test fun ignoresBadDigestsAndPlainHttp() {
        val r = Releases.parseLatest(latest.replace("sha256:$sha", "md5:123"))!!
        assertNull(r.apk!!.sha256)
        val http = Releases.parseLatest(latest.replace("https://github.com/x/release.apk", "http://github.com/x/release.apk"))!!
        assertEquals("CarLauncher-v0.3.0-debug.apk", http.apk!!.name)
    }

    @Test fun picksTheReleaseApkOverTheDebugOne() {
        val debug = ApkAsset("CarLauncher-v1-debug.apk", "https://a", 1, null)
        val release = ApkAsset("CarLauncher-v1.apk", "https://b", 1, null)
        val notes = ApkAsset("notes.txt", "https://c", 1, null)
        assertEquals(release, Releases.pickApk(listOf(debug, notes, release)))
        assertEquals(debug, Releases.pickApk(listOf(notes, debug)))
        assertNull(Releases.pickApk(listOf(notes)))
    }

    @Test fun comparesVersions() {
        assertTrue(Releases.isNewer("0.3.0", "0.2.1"))
        assertTrue(Releases.isNewer("0.10.0", "0.9.9"))
        assertTrue(Releases.isNewer("1.0", "0.99.99"))
        assertTrue(Releases.isNewer("0.2.1", "?"))
        assertFalse(Releases.isNewer("0.2.1", "0.2.1"))
        assertFalse(Releases.isNewer("0.2.0", "0.2.1"))
        assertFalse(Releases.isNewer("0.2", "0.2.0"))
        assertFalse(Releases.isNewer("latest", "0.1.0"))
        assertEquals(listOf(1, 2, 3), Releases.parseVersion("v1.2.3-beta"))
    }

    @Test fun makesNotesPlain() {
        val notes = Releases.plainNotes("## What's new\n* **Videos** here\n- See [the docs](https://x)\n\n")
        assertEquals("What's new\n• Videos here\n• See the docs", notes)
        assertTrue(Releases.plainNotes((1..30).joinToString("\n") { "line $it" }, maxLines = 3).endsWith("…"))
    }

    @Test fun signersMustOverlap() {
        assertTrue(Signers.sameDeveloper(setOf("a"), setOf("old", "a")))
        assertFalse(Signers.sameDeveloper(setOf("a"), setOf("b")))
        assertFalse(Signers.sameDeveloper(emptySet(), emptySet()))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Signers.sha256Hex("abc".toByteArray()),
        )
    }
}

class BackupFileTest {
    private val settings = buildJsonObject { put("speed_unit", buildJsonObject { put("t", JsonPrimitive("s")); put("v", JsonPrimitive("KMH")) }) }
    private val extras = buildJsonObject { put("welcome_animation", JsonPrimitive(false)) }

    @Test fun roundTrips() {
        val text = BackupFile.build(settings, extras, "Atoto S8", "2026-12-19T10:00:00Z")
        val back = BackupFile.parse(text).getOrThrow()
        assertEquals(settings, back.settings)
        assertEquals(extras, back.extras)
        assertEquals("Atoto S8", back.device)
    }

    @Test fun readsAServerBackupToo() {
        val server = """{"format":"carlauncher-settings","formatVersion":1,"device":"Car","settings":$settings}"""
        val back = BackupFile.parse(server).getOrThrow()
        assertEquals(settings, back.settings)
        assertNull(back.extras)
    }

    @Test fun refusesOtherFiles() {
        assertTrue(BackupFile.parse("hello").isFailure)
        assertTrue(BackupFile.parse("""{"format":"something-else","settings":{}}""").isFailure)
        assertTrue(BackupFile.parse("""{"format":"carlauncher-settings"}""").isFailure)
        val newer = BackupFile.parse("""{"format":"carlauncher-settings","formatVersion":9,"settings":{}}""")
        assertTrue(newer.exceptionOrNull()!!.message!!.contains("newer"))
    }

    @Test fun namesTheFileByDate() {
        val date = java.util.GregorianCalendar(2026, 11, 19).time
        assertEquals("carlauncher-settings-2026-12-19.json", BackupFile.fileName(date))
    }
}

class VideoFilesTest {
    @Test fun knowsVideos() {
        assertTrue(VideoFiles.isVideo("trip.MP4", null))
        assertTrue(VideoFiles.isVideo("clip", "video/webm"))
        assertFalse(VideoFiles.isVideo("song.mp3", "audio/mpeg"))
        assertFalse(VideoFiles.isVideo("notes.txt", null))
    }

    @Test fun sortsNaturally() {
        assertEquals(
            listOf("Episode 1.mp4", "Episode 2.mp4", "episode 10.mp4", "Extra.mp4"),
            VideoFiles.sorted(listOf("episode 10.mp4", "Extra.mp4", "Episode 2.mp4", "Episode 1.mp4")),
        )
    }
}

class GnssTest {
    private fun sat(c: Constellation, used: Boolean) = Satellite(1, c, 30f, 45f, 90f, used)

    @Test fun describesTheFix() {
        assertEquals("No fix", Gnss.quality(0, 5f))
        assertEquals("No fix", Gnss.quality(9, null))
        assertEquals("Excellent", Gnss.quality(9, 4f))
        assertEquals("Good", Gnss.quality(6, 12f))
        assertEquals("Fair", Gnss.quality(5, 40f))
        assertEquals("Weak", Gnss.quality(3, 40f))
    }

    @Test fun barsFollowSignal() {
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0f, 12f, 25f, 35f, 45f).map(Gnss::bars))
    }

    @Test fun groupsBySystem() {
        val sats = listOf(
            sat(Constellation.GPS, true), sat(Constellation.GPS, true), sat(Constellation.GPS, false),
            sat(Constellation.GALILEO, true), sat(Constellation.GLONASS, false),
        )
        val groups = Gnss.bySystem(sats)
        assertEquals(Triple(Constellation.GPS, 3, 2), groups[0])
        assertEquals(Constellation.GALILEO, groups[1].first)
        assertNotNull(groups.firstOrNull { it.first == Constellation.GLONASS })
    }
}

class GreetingTest {
    @Test fun greetsByTimeOfDay() {
        assertEquals("Good morning", greetingFor(7))
        assertEquals("Good afternoon", greetingFor(13))
        assertEquals("Good evening", greetingFor(20))
        assertEquals("Night drive", greetingFor(2))
    }
}
