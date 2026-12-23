# Architecture

Kotlin, Jetpack Compose, a single `app` module. Package `com.spacegoose.carlauncher`.

```
HomeActivity            HOME intent. Forwards to DashboardActivity and finishes.
DashboardActivity       The real launcher screen (normal activity, own task, resizeable).
DashboardViewModel      UI state + actions; reads everything from AppGraph.
CarLauncherApp/AppGraph Hand-wired singletons.

settings/   LauncherSettings (one data class) + SettingsRepository (DataStore)
layout/     DashboardLayout: which widgets go in which row
config/     ServerConfig (pure: parse the config server's JSON), ConfigRepository (fetch + cache)
maps/       MapLaunchPlanner (pure: which strategy), MapLauncher (does it), SplitScreenAccessibilityService
maps/osm    The built-in OpenStreetMap map's extras, all held by MapExtras: OfflineMaps, SpeedCameras, TrafficTiles,
            Roads (pure: Overpass roads and hazards, RoadMatcher for the current road, speed limit and cross streets,
            RoadTile grid), RoadDataRepository (fetches ~1 km squares around the car and keeps them in files/roads)
maps/nav    Turn-by-turn on the built-in map: Route/OsrmRoutes (pure: OSRM steps, polyline), Guidance (pure: Instructions,
            RouteTracker for progress and leaving the route, VoicePrompts for when to speak), PlaceSearch (pure: Photon),
            Navigator (state, rerouting, text-to-speech, recent places, resumes after a restart), fed by
            MapExtras from the GPS rather than by the map on screen, so directions go on behind other apps
media/      MediaRepository (Wavelength via MediaBrowserCompat + other apps via MediaSessionManager),
            chooseMediaSource (pure), WavelengthWidgetHost (AppWidgetHost), MediaNotificationListener
vehicle/    VehicleDataSource interface, GpsSpeedSource, DrivingState (pure: "is the car moving" for bigger buttons)
vehicle/obd ObdProtocol (pure: ELM327 commands and answers), Elm327Source (connection and polling),
            ObdEndpoint (pure: Bluetooth address, "wifi:host:port" or "usb" in one setting), ObdLink (Bluetooth SPP,
            Wi-Fi TCP bound to the Wi-Fi network, USB serial), ObdHistory (pure: the live graphs' last 5 minutes),
            ObdAlerts (pure: spoken warnings with hold times and hysteresis), CodeExplainer (Claude, person's own key)
            TroubleCodeProtocol (pure: modes 03/07/0A/04 and PID 0101), DtcDescriptions (pure: codes in words)
vehicle/maintenance  Maintenance (pure: due by distance or date), MaintenanceRepository (odometer + schedule as
            JSON in the settings store, fed by the trip computer or PID A6)
vehicle/    CarPhotoStore (ML Kit subject segmentation, BackgroundRemoval as the pure fallback)
daynight/   SunPosition (pure: sun elevation, so ThemeMode.AUTO_SUN goes dark at sunset)
phone/      ContactsRepository: favourite/frequent contacts, calling, finding the dialer or BT phone app
assistant/  The mic button's Claude assistant. CarAssistant (listen, ask, confirm, speak; plain interfaces, so it's unit
            tested), ClaudeConversation (the tool loop on the person's own key), AssistantTools (pure: the tools and
            reading calls to them), CarBriefing (pure: the car's state in words, sent with each thing said), SpokenWords
            (pure: yes or no, matching names), SpeechInput (SpeechRecognizer), LauncherHands (does it, on the view model)
automation/ CarStart (boot, screen-on after a long sleep, power back: bring the dashboard up), CarStartRules (pure)
apps/       AppRepository: installed apps, icons, launching
projection/ Projection (pure: which installed app the Android Auto and CarPlay buttons open)
integrations/  Self-hosted services: Http (GET + Bearer key), ImageCache (team logos),
            weather/ (Weather Scout GET /api/connect/widget), sports/ (Stat Scraps GET /api/account/teams with
            a feed key, or GET /api/ha/scorecards?items=cfb:259,... without one). Parsing is pure (Scores, WeatherNow).
extras/     Extras (own DataStore "launcher_extras"): ExtrasSettings, VideoLibrary (videos from a SAF folder or USB
            stick), LocalBackup + BackupFile (pure: the settings file, same format as the server's backups)
update/     Releases (pure: GitHub's latest release, versions), Updater (download, checksum, signature and version
            checks, PackageInstaller), InstallResultReceiver
vehicle/GnssMonitor  Satellites in view for the GPS readout; Gnss (pure: fix quality, bars, per-system counts)
ui/         Compose screens and cards
```

Tests are plain JVM unit tests of the pure parts, except `app/src/test/.../screenshots`: Robolectric tests that draw
the real cards and screens with made-up data (`DocFakes`) and save the README's PNGs in `docs/screenshots`. They only
run with `-Pscreenshots` (the Screenshots workflow). A new card or screen worth showing gets a scene there.

## Why two activities

Android never puts an activity of the HOME type into split-screen, so a launcher that is itself the
home activity can't sit next to Waze. `HomeActivity` handles the Home button and immediately brings up
`DashboardActivity`, which has its own `taskAffinity` and is an ordinary, resizeable activity, so the
system can split it with Waze. While the accessibility helper is entering split-screen on Android 7 to
11, `HomeActivity` briefly stops forwarding, so it doesn't cover the second pane.

## Wavelength

Wavelength (`com.tonearm.app`) exports `MediaPlaybackService`, a `MediaBrowserServiceCompat`. Any app can
connect to it and get its session token. Untrusted callers get an empty browse root, which is enough to
read metadata and send play, pause and skip. So the media card follows Wavelength with no permissions.
Browsing Wavelength's library from the launcher would need `com.spacegoose.carlauncher` added to
`CarAccess.trusted` in the Wavelength repo.

Wavelength also has a `NowPlayingWidget` app widget. `WavelengthWidgetHost` hosts it with
`AppWidgetHost`. The system asks the user once to allow the binding.

## Where planned features plug in

- **Driving mode**: `LocalCarSizes` (in `ui/Common.kt`) holds the touch target, dock height and similar sizes.
  `DashboardActivity` provides `CarSizes.Driving` while `DashboardViewModel.drivingMode` is on. New cards should
  size their buttons from `TouchTarget` or `LocalCarSizes` so they grow too.
- **OBD2**: `Elm327Source` connects only between the dashboard's onStart and onStop. The `CAR_DATA` module is
  hidden until an adapter is picked. More PIDs: add an `ObdPid` and a field on `ObdReading`. Trouble codes: `Elm327Source` checks
  PID 0101 (check engine light) every 30 s and reads all three code lists every 5 minutes, at once when the light or
  the count changes, and on request. Clearing (mode 04) is queued the same way, so commands never overlap.
- **Car start**: head units mostly sleep instead of powering off, so `CarStart` watches screen-on (after 2+ minutes
  off), boot, and power coming back, and starts `DashboardActivity` with `EXTRA_CAR_START`. Android 10+ blocks
  activity starts from the background unless "display over other apps" is granted; settings offer that.
- **Layouts are modular**: a `DashboardLayout` is columns of rows of `WidgetType` modules (the map is
  just the `MAP` module), with the dock along the bottom. It serialises to JSON (`toJson`/`fromJson`),
  so a layout editor, shared layout files, or a config server (for example a small Docker service that
  builds layouts and themes) only need to hand the launcher JSON. Built-in layouts: map right, map left,
  no map. `DashboardScreen` renders whatever layout it is given.
- **Config server**: `server/` is that Docker service (Node, no dependencies, web editor). The launcher's
  `ConfigRepository` fetches `/api/config`, keeps the last good copy in `files/server_config.json`, and
  `ServerConfig.parseServerResponse` skips any layout or theme it can't read (for example a module added to
  the server before the app). A server layout with a built-in's id replaces it. Server themes map onto the
  Material colour scheme in `CarLauncherTheme`. Adding a module means a new `WidgetType` here and in
  `WIDGET_TYPES` in `server/server.js`.
- **Weather and sports modules**: `WEATHER` and `SPORTS`. `DashboardViewModel` polls them only while the
  dashboard is on screen and the chosen layout shows the module (weather every 10 minutes at the car's GPS
  position, scores every 45 seconds while a game is live and every 5 minutes otherwise). The last reading is
  cached in `files/`, so the cards aren't empty in a car with no signal.
- **Frames**: `DashboardLayout.frame` puts a `TopBar` over the cards and, for `SIDE_DOCK`, a `SideDock` in place of
  the bottom dock. Narrow windows always use the bottom dock. **Glass over the map** draws the map module full screen
  behind the cards (`LocalGlassAlpha` makes them see-through); the map's column is then a clear gap that still
  reports its bounds, so the floating map app lands there. `MapBoxControls` draws the tray, Map only and the swap.
- **Assistant tools**: add a `ToolSpec`, an `AssistantCommand` and its case in `AssistantTools.parse`, then carry it out
  in `LauncherHands`. Anything that reaches other people or can't be undone goes through `confirm`, so the launcher asks,
  not Claude. Keep message texts and coordinates out of results and `CarBriefing`; text for the driver's ears only goes in
  `CommandResult.aloud`.
- **Profile sync**: everything user-facing is in the one `launcher_settings` DataStore, so export and
  import cover the whole profile.
