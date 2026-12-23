package com.spacegoose.carlauncher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.spacegoose.carlauncher.assistant.AssistantState
import com.spacegoose.carlauncher.config.ServerConfig
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.WidgetType
import com.spacegoose.carlauncher.settings.AccentColor
import com.spacegoose.carlauncher.settings.BackgroundStyle
import com.spacegoose.carlauncher.settings.DisplayFont
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.settings.ThemeMode
import com.spacegoose.carlauncher.ui.AmbientScreen
import com.spacegoose.carlauncher.ui.AppDrawer
import com.spacegoose.carlauncher.ui.AssistantPanel
import com.spacegoose.carlauncher.ui.IncomingCallScreen
import com.spacegoose.carlauncher.ui.MessagePanel
import com.spacegoose.carlauncher.ui.NowPlayingScreen
import com.spacegoose.carlauncher.ui.QuickControlsPanel
import com.spacegoose.carlauncher.ui.SettingsPanel
import com.spacegoose.carlauncher.ui.TroubleCodesScreen
import com.spacegoose.carlauncher.ui.CarScreen
import com.spacegoose.carlauncher.ui.CarTab
import com.spacegoose.carlauncher.ui.LiveDataPane
import com.spacegoose.carlauncher.ui.MaintenanceActions
import com.spacegoose.carlauncher.ui.MaintenancePane
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.obd.ObdStatus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone

/**
 * Draws the launcher's real screens with made-up data and saves them to docs/screenshots for the README.
 * Run with: ./gradlew testDebugUnitTest -Pscreenshots (or the Screenshots workflow on GitHub).
 *
 * Sizes are in dp. A 10-inch tablet is about 1280x800 dp; the Atoto S8 head unit is about 1280x720.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = TABLET)
class DocScreenshots {
    @get:Rule
    val compose = createComposeRule()

    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots")

    @Before
    fun setUp() {
        // The clock cards show the local time: make it an evening in the US rather than the CI machine's UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        dir.mkdirs()
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent(content)
        // Let the music glow and the cards settle.
        compose.mainClock.advanceTimeBy(5_000)
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    private val overlayLeft = Modifier.fillMaxHeight().fillMaxWidth(0.42f)

    @Test
    fun dashboard() = shoot("dashboard") {
        DocDashboard(DocScene(layout = DashboardLayout.MapWithInfo))
    }

    @Test
    @Config(qualifiers = ATOTO_S8)
    fun dashboardAtotoS8() = shoot("dashboard-atoto-s8") {
        DocDashboard(DocScene(layout = DashboardLayout.WideShort))
    }

    @Test
    fun dashboardWide() = shoot("dashboard-wide") {
        DocDashboard(DocScene(layout = DashboardLayout.Wide))
    }

    @Test
    @Config(qualifiers = ATOTO_S8)
    fun dashboardCockpit() = shoot("dashboard-cockpit") {
        DocDashboard(DocScene(layout = DashboardLayout.Cockpit, settings = LauncherSettings(speedUnit = com.spacegoose.carlauncher.vehicle.SpeedUnit.KMH)))
    }

    @Test
    fun dashboardNavigating() = shoot("dashboard-navigating") {
        DocDashboard(
            DocScene(
                layout = DashboardLayout.MapRight,
                navigation = DocFakes.navigation,
                codes = DocFakes.codesCheckEngine,
                headsUp = DocFakes.headsUpCheckEngine,
            ),
        )
    }

    @Test
    fun dashboardThemed() = shoot("dashboard-themed") {
        DocDashboard(
            DocScene(
                settings = LauncherSettings(
                    themeMode = ThemeMode.LIGHT,
                    accent = AccentColor.CORAL,
                    displayFont = DisplayFont.ORBITRON,
                    background = BackgroundStyle.SUNSET,
                ),
                layout = DashboardLayout.MapLeft,
                nowPlaying = null,
            ),
        )
    }

    @Test
    fun dashboardTrip() = shoot("dashboard-no-map") {
        DocDashboard(
            DocScene(
                settings = LauncherSettings(accent = AccentColor.LIME, displayFont = DisplayFont.EXO, background = BackgroundStyle.AURORA),
                layout = DashboardLayout.NoMap.copy(
                    columns = listOf(
                        DashboardLayout.NoMap.columns[0].copy(
                            rows = DashboardLayout.NoMap.columns[0].rows + com.spacegoose.carlauncher.layout.WidgetRow(listOf(WidgetType.TRIP), weight = 1.6f),
                        ),
                        DashboardLayout.NoMap.columns[1],
                    ),
                ),
                nowPlaying = null,
                headsUp = emptyList(),
            ),
        )
    }

    @Test
    @Config(qualifiers = "w560dp-h800dp-port-hdpi")
    fun splitScreenHalf() = shoot("dashboard-split-screen") {
        DocDashboard(DocScene(layout = DashboardLayout.MapWithInfo.without { it == WidgetType.MAP }.singleColumn()))
    }

    @Test
    fun editing() = shoot("edit-dashboard") {
        DocDashboard(DocScene(layout = DashboardLayout.MapWithInfo, editing = true))
    }

    @Test
    fun nowPlaying() = shoot("now-playing") {
        DocTheme(LauncherSettings(), DocFakes.artTint) {
            NowPlayingScreen(DocFakes.nowPlaying, DocFakes.artTint, {}, {}, {}, {}, {})
        }
    }

    @Test
    fun troubleCodes() = shoot("trouble-codes") {
        DocTheme(LauncherSettings(), null) {
            TroubleCodesScreen(DocFakes.codesCheckEngine, ObdStatus.CONNECTED, carMoving = false, {}, {}, {})
        }
    }

    @Test
    fun maintenance() = shoot("maintenance") {
        DocTheme(LauncherSettings(), null) {
            CarScreen(CarTab.MAINTENANCE, CarTab.entries, "2019 Mazda 3", {}, {}) {
                MaintenancePane(DocFakes.maintenance, SpeedUnit.MPH, MaintenanceActions({}, {}, {}, {}), Modifier.fillMaxSize())
            }
        }
    }

    @Test
    fun liveData() = shoot("live-data") {
        DocTheme(LauncherSettings(), null) {
            CarScreen(CarTab.LIVE, CarTab.entries, "2019 Mazda 3", {}, {}) {
                LiveDataPane(DocFakes.history, DocFakes.obd, ObdStatus.CONNECTED, SpeedUnit.MPH, Modifier.fillMaxSize())
            }
        }
    }

    @Test
    fun dashboardMyCar() = shoot("dashboard-my-car") {
        DocDashboard(
            DocScene(
                layout = DashboardLayout.MapRight.copy(
                    columns = listOf(
                        com.spacegoose.carlauncher.layout.LayoutColumn(
                            listOf(
                                com.spacegoose.carlauncher.layout.WidgetRow(listOf(WidgetType.MY_CAR), weight = 1.3f),
                                com.spacegoose.carlauncher.layout.WidgetRow(listOf(WidgetType.MAINTENANCE), weight = 1f),
                            ),
                            weight = 0.42f,
                        ),
                        DashboardLayout.MapRight.columns[1],
                    ),
                ),
                nowPlaying = null,
                headsUp = emptyList(),
            ),
        )
    }

    @Test
    fun parkedClock() = shoot("parked-clock") {
        DocTheme(LauncherSettings(), DocFakes.artTint) {
            AmbientScreen(DocFakes.nowPlaying, DocFakes.weather.now, DocFakes.artTint, {})
        }
    }

    @Test
    fun settings() = shoot("settings") {
        DocDashboard(DocScene(layout = DashboardLayout.MapRight)) {
            Box(overlayLeft) {
                SettingsPanel(
                    settings = LauncherSettings(),
                    onChange = {},
                    serverConfig = ServerConfig(),
                    configStatus = null,
                    configSyncing = false,
                    onSetConfigServer = {},
                    onSyncConfig = {},
                    wavelengthInstalled = true,
                    wavelengthWidgetAvailable = true,
                    onAddWavelengthWidget = {},
                    onRemoveWavelengthWidget = {},
                    pairedObdDevices = { emptyList() },
                    onSetObdAdapter = {},
                    onOpenTroubleCodes = {},
                    onBluetoothPermissionResult = {},
                    weather = DocFakes.weather,
                    sports = DocFakes.sports,
                    onSearchTeams = { Result.success(emptyList()) },
                    onAddTeam = {},
                    onRemoveTeam = {},
                    onSetPlaceHere = { true },
                    onClearPlace = {},
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun appDrawer() = shoot("app-drawer") {
        DocDashboard(DocScene(layout = DashboardLayout.MapRight)) {
            Box(overlayLeft) {
                AppDrawer(DocFakes.apps, { it in DocFakes.dock }, {}, {}, {}, {}, {})
            }
        }
    }

    @Test
    fun message() = shoot("message") {
        DocDashboard(DocScene(layout = DashboardLayout.MapWithInfo)) {
            MessagePanel(DocFakes.message, driving = true, {}, {}, {}, {})
        }
    }

    @Test
    fun assistant() = shoot("assistant") {
        DocDashboard(DocScene(layout = DashboardLayout.MapRight)) {
            Box(overlayLeft, contentAlignment = Alignment.BottomCenter) {
                AssistantPanel(AssistantState.Confirming("Call Mom?"), {}, {}, {}, {}, Modifier.padding(16.dp))
            }
        }
    }

    @Test
    fun assistantReply() = shoot("assistant-reply") {
        DocDashboard(DocScene(layout = DashboardLayout.MapRight)) {
            Box(overlayLeft, contentAlignment = Alignment.BottomCenter) {
                AssistantPanel(
                    AssistantState.Replying(
                        "Why is my engine light on?",
                        "The code is P0420, which means the catalytic converter isn't cleaning the exhaust as well as it " +
                            "should. It's often a worn converter or an oxygen sensor. You can keep driving, but get it checked soon.",
                    ),
                    {}, {}, {}, {}, Modifier.padding(16.dp),
                )
            }
        }
    }

    @Test
    fun quickControls() = shoot("quick-controls") {
        DocDashboard(DocScene(layout = DashboardLayout.MapWithInfo)) {
            QuickControlsPanel(DocFakes.quick, {}, {}, {}, {}, {}, {}, {})
        }
    }

    @Test
    fun incomingCall() = shoot("incoming-call") {
        DocTheme(LauncherSettings(), null) {
            Box(Modifier.fillMaxSize()) {
                IncomingCallScreen(DocFakes.call, {}, {})
            }
        }
    }
}

private const val TABLET = "w1280dp-h800dp-land-hdpi"
private const val ATOTO_S8 = "w1280dp-h720dp-land-hdpi"
