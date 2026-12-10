package com.spacegoose.carlauncher.screenshots

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.ui.graphics.asImageBitmap
import com.spacegoose.carlauncher.apps.AppEntry
import com.spacegoose.carlauncher.headsup.HeadsUpItem
import com.spacegoose.carlauncher.headsup.HeadsUpKind
import com.spacegoose.carlauncher.integrations.sports.GameState
import com.spacegoose.carlauncher.integrations.sports.SportsState
import com.spacegoose.carlauncher.integrations.sports.TeamScore
import com.spacegoose.carlauncher.integrations.weather.WeatherNow
import com.spacegoose.carlauncher.integrations.weather.WeatherState
import com.spacegoose.carlauncher.media.NowPlaying
import com.spacegoose.carlauncher.media.Wavelength
import com.spacegoose.carlauncher.notifications.IncomingCall
import com.spacegoose.carlauncher.notifications.IncomingMessage
import com.spacegoose.carlauncher.notifications.NavInstruction
import com.spacegoose.carlauncher.phone.QuickContact
import com.spacegoose.carlauncher.system.QuickState
import com.spacegoose.carlauncher.vehicle.SpeedReading
import com.spacegoose.carlauncher.vehicle.Trip
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.MonitorStatus
import com.spacegoose.carlauncher.vehicle.obd.ObdReading
import com.spacegoose.carlauncher.vehicle.obd.TroubleCode
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport

/** Made-up but believable data for the docs screenshots. Nothing here talks to a real service. */
object DocFakes {
    private val now get() = System.currentTimeMillis()

    /** 60 mph. */
    val speed get() = SpeedReading(metersPerSecond = 26.82f, timeMillis = now)

    val weather
        get() = WeatherState(
            now = WeatherNow(
                place = "Home",
                temp = "72°",
                feels = "Feels like 74°",
                label = "Partly cloudy",
                hiLo = "High 78° · Low 61°",
                rain = "30%",
                rainSoon = "Rain in 40 min",
                rainText = "Light rain from 7:20 PM",
                icon = "partly-cloudy",
                isDay = true,
                updatedAt = "6:30 PM",
            ),
            fetchedAt = now,
        )

    val sports
        get() = SportsState(
            rows = listOf(
                TeamScore("cfb:52", "Florida State", "FSU", null, "9-2", 12, GameState.LIVE, "FSU 24 – 17 UF", "Q3 6:41"),
                TeamScore("nfl:15", "Miami Dolphins", "MIA", null, "8-5", null, GameState.UPCOMING, "vs Buffalo", "Sun 1:00 PM · CBS"),
                TeamScore("cfb:259", "Virginia Tech", "VT", null, "7-5", null, GameState.FINAL, "VT 31 – 20 UVA", "Final", won = true),
            ),
            fetchedAt = now,
        )

    val obd = ObdReading(
        rpm = 2150, speedKmh = 97, coolantC = 91, fuelPercent = 64, batteryVolts = 14.2f, intakeC = 28, engineLoadPercent = 34,
    )

    val codesClear get() = TroubleCodeReport(monitor = MonitorStatus(milOn = false, storedCount = 0), scannedAt = now)

    val codesCheckEngine
        get() = TroubleCodeReport(
            codes = listOf(
                TroubleCode("P0420", setOf(DtcKind.STORED, DtcKind.PERMANENT)),
                TroubleCode("P0171", setOf(DtcKind.PENDING)),
            ),
            monitor = MonitorStatus(milOn = true, storedCount = 1),
            scannedAt = now - 2 * 60_000,
        )

    val trip
        get() = Trip(
            startedAt = now - 42 * 60_000,
            distanceMeters = 38_600.0,
            movingMillis = 36 * 60_000L,
            maxMetersPerSecond = 31.3f,
            fuelStartPercent = 70,
            fuelNowPercent = 64,
            lastAt = now,
        )

    val contacts = listOf(
        QuickContact(1, "Mom", "+1 555 0101", favourite = true),
        QuickContact(2, "Alex", "+1 555 0102", favourite = true),
        QuickContact(3, "Work", "+1 555 0103", favourite = false),
        QuickContact(4, "Sam", "+1 555 0104", favourite = false),
    )

    val navigation = NavInstruction(
        packageName = "com.waze",
        appLabel = "Waze",
        distance = "0.3 mi",
        instruction = "Turn left onto Main St",
        eta = "12 min · 5.2 mi · 6:42 PM ETA",
        arrow = null,
    )

    val headsUp = listOf(
        HeadsUpItem(HeadsUpKind.RAIN, "🌧️", "Rain in 40 min", "Light rain"),
        HeadsUpItem(HeadsUpKind.LIVE_SCORE, "🏈", "FSU 24 – 17", "Q3 6:41"),
        HeadsUpItem(HeadsUpKind.DRIVE_TIME, "🏠", "Home", "18 min"),
    )

    val headsUpCheckEngine = listOf(
        HeadsUpItem(HeadsUpKind.CHECK_ENGINE, "⚠️", "Check engine", "P0420", urgent = true),
    ) + headsUp.take(2)

    val message = IncomingMessage(
        key = "msg:1",
        packageName = "com.google.android.apps.messaging",
        appLabel = "Messages",
        sender = "Alex",
        text = "Running 10 minutes late, grab a table and I'll meet you there",
        postedAt = System.currentTimeMillis() - 60_000,
        canReply = true,
    )

    val call = IncomingCall(key = "call:1", caller = "Mom", appLabel = "Phone", canAnswer = true)

    val quick = QuickState(volume = 0.6f, brightness = 0.75f, systemBrightness = true, wifiOn = true, wifiConnected = true, bluetoothOn = true)

    /** Album art: a made-up cover (a sunset over a road), drawn here so no real artwork is used. */
    val albumArt: Bitmap by lazy {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sky = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, size * 0.62f, intArrayOf(0xFF2A1B5C.toInt(), 0xFFE0407B.toInt(), 0xFFFF9A45.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, size.toFloat(), size * 0.62f, sky)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(size / 2f, size * 0.62f, size * 0.22f, 0xFFFFE08A.toInt(), 0xFFFF7A45.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawCircle(size / 2f, size * 0.62f, size * 0.2f, sun)
        c.drawRect(0f, size * 0.62f, size.toFloat(), size.toFloat(), Paint().apply { color = 0xFF140E2E.toInt() })
        val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2250.toInt() }
        val path = android.graphics.Path().apply {
            moveTo(size * 0.47f, size * 0.62f); lineTo(size * 0.53f, size * 0.62f)
            lineTo(size * 0.85f, size.toFloat()); lineTo(size * 0.15f, size.toFloat()); close()
        }
        c.drawPath(path, road)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC46B.toInt(); strokeWidth = 6f }
        var y = size * 0.66f
        var len = 10f
        while (y < size) {
            c.drawLine(size / 2f, y, size / 2f, y + len, line)
            y += len * 2.2f
            len *= 1.35f
        }
        bmp
    }

    val nowPlaying
        get() = NowPlaying(
            title = "Midnight Drive",
            artist = "The Night Shift",
            album = "Neon Roads",
            art = albumArt,
            isPlaying = true,
            packageName = Wavelength.PACKAGE,
            appLabel = "Wavelength",
            durationMs = 214_000,
            positionMs = 81_000,
            positionAtMs = SystemClock.elapsedRealtime(),
            speed = 1f,
        )

    /** The colour the launcher would take from [albumArt]. */
    val artTint = androidx.compose.ui.graphics.Color(0xFFE0407B)

    private val appColors = listOf(
        "Waze" to 0xFF33CCFF, "Wavelength" to 0xFFB388FF, "Phone" to 0xFF43A047, "Messages" to 0xFF1E88E5,
        "Podcasts" to 0xFFFF7043, "Weather Scout" to 0xFF29B6F6, "Stat Scraps" to 0xFFFFB300, "Files" to 0xFF78909C,
        "Camera" to 0xFF5C6BC0, "Settings" to 0xFF607D8B, "YouTube Music" to 0xFFE53935, "Calendar" to 0xFF26A69A,
    )

    /** Apps with plain letter icons (no real app artwork). */
    val apps: List<AppEntry> by lazy {
        appColors.map { (label, color) ->
            AppEntry(ComponentName("demo.${label.lowercase().replace(" ", "")}", "Main"), label, letterIcon(label.first(), color.toInt()).asImageBitmap())
        }
    }

    val dock: List<AppEntry> get() = apps.take(6)

    private fun letterIcon(letter: Char, color: Int): Bitmap {
        val size = 144
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
            textSize = 76f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val y = size / 2f - (text.descent() + text.ascent()) / 2f
        c.drawText(letter.toString(), size / 2f, y, text)
        return bmp
    }
}
