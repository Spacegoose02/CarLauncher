package com.spacegoose.carlauncher

import android.app.Application
import android.content.Context
import com.spacegoose.carlauncher.apps.AppRepository
import com.spacegoose.carlauncher.automation.CarStart
import com.spacegoose.carlauncher.phone.ContactsRepository
import com.spacegoose.carlauncher.vehicle.obd.Elm327Source
import com.spacegoose.carlauncher.config.ConfigRepository
import com.spacegoose.carlauncher.integrations.ImageCache
import com.spacegoose.carlauncher.integrations.sports.SportsRepository
import com.spacegoose.carlauncher.integrations.weather.WeatherRepository
import com.spacegoose.carlauncher.maps.MapLauncher
import com.spacegoose.carlauncher.media.MediaRepository
import com.spacegoose.carlauncher.media.WavelengthWidgetHost
import com.spacegoose.carlauncher.settings.SettingsRepository
import com.spacegoose.carlauncher.vehicle.GpsSpeedSource
import com.spacegoose.carlauncher.vehicle.VehicleDataSource

class CarLauncherApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // First, so a crash anywhere after this is logged and the dashboard comes back.
        com.spacegoose.carlauncher.system.CrashGuard.install(this)
        graph = AppGraph(this)
        CarStart.register(this)
    }
}

/**
 * Hand-wired dependencies. Small on purpose: later features plug in here
 * (profile sync, more vehicle sources).
 */
class AppGraph(context: Context) {
    val settings = SettingsRepository(context)
    val apps = AppRepository(context)
    val media = MediaRepository(context)
    val vehicle: VehicleDataSource = GpsSpeedSource(context)
    val maps = MapLauncher()
    val wavelengthWidget = WavelengthWidgetHost(context)
    val config = ConfigRepository(context)
    val contacts = ContactsRepository(context)
    /** The Bluetooth OBD-II adapter, for the car data module. */
    val obd = Elm327Source(context)
    val weather = WeatherRepository(context)
    val sports = SportsRepository(context)
    /** Drive times home and to work, for the heads-up strip. */
    val driveTimes = com.spacegoose.carlauncher.headsup.DriveTimeRepository()
    val images = ImageCache()
    /** Reads messages aloud. */
    val speaker = com.spacegoose.carlauncher.notifications.Speaker(context)
    /** Distance, driving time, speeds and fuel for the trip so far. */
    val trips = com.spacegoose.carlauncher.vehicle.TripRepository(context)
    /** The photo picked as the background. */
    val wallpaper = com.spacegoose.carlauncher.system.WallpaperStore(context)
    /** Where the car was left. */
    val parking = com.spacegoose.carlauncher.vehicle.ParkingRepository(context)
    /** Keeps GPS, the trip and OBD-II going while the map covers the dashboard. */
    /** The maintenance schedule and odometer. */
    val maintenance = com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceRepository(settings)
    val drive = com.spacegoose.carlauncher.vehicle.DriveTracker(context, vehicle, obd, trips, parking, maintenance, speaker)
    /** The car photo for the My car card. */
    val carPhoto = com.spacegoose.carlauncher.vehicle.CarPhotoStore(context)
    /** Trouble codes explained by Claude, with the person's own key. */
    val codeExplainer = com.spacegoose.carlauncher.vehicle.obd.CodeExplainer()
    /** Settings backups and the parked car on the config server. */
    val carSync = com.spacegoose.carlauncher.config.CarSync(context, settings, parking)
}
