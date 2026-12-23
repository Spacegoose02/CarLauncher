# Car Launcher

A home-screen launcher for landscape Android tablets and head units, built with an Atoto S8 in mind.
Waze (or Google Maps) runs right next to the dashboard, so you keep its police and hazard reports, while the
launcher shows the time, your speed, what's playing, the weather, your teams' scores and your car's engine data,
with a dock of your car apps along the bottom.

![The dashboard on a 10-inch tablet: clock, speed, weather, live scores and music on the left, the map box on the right, and the dock with heads-up chips along the bottom](docs/screenshots/dashboard.png)

**Contents:** [Install](#install) · [First-time setup](#first-time-setup) · [The map box and Waze](#the-map-box-and-waze) ·
[Dashboard cards](#dashboard-cards) · [While you drive](#while-you-drive) · [Your car](#your-car-live-data-engine-codes-and-maintenance) ·
[Make it yours](#make-it-yours) · [Updates](#updates) · [Backup to USB](#backup-to-a-file-or-usb-stick) · [Config server](#config-server-layouts-themes-backups) · [Atoto S8 and other head units](#atoto-s8-and-other-head-units) ·
[Build it yourself](#build-it-yourself)

> The screenshots are drawn from the app's real screens with made-up data (no real accounts, contacts or
> artwork). The map box shows its "Open Waze" button here; in the car, Waze's own window sits in that box.

## Install

1. Download the APK from the [latest release](../../releases/latest). The **release** APK is smaller and starts
   faster; the **debug** one is for troubleshooting. Builds of the newest code are under
   [latest debug build](../../releases/tag/latest-debug).
2. On the tablet or head unit, allow "install unknown apps" for your browser or file manager, then open the APK.
3. Press Home and choose **Car Launcher** as the default home app. You can also do this later from
   **Settings → Launcher → Choose default home app**.

To update, use **Settings → Updates** (see [Updates](#updates)), or install the new APK over the old one. Your
settings stay.

## First-time setup

Everything works without these, but each one switches on more of the launcher. Settings is the gear at the
right end of the dock.

| To get | Do this |
|---|---|
| Speed, weather where you are, the trip computer | Tap **Allow** on the speed card (location). |
| The media card following Spotify, YouTube Music, podcasts…, the next-turn card, message chips and the incoming-call screen | **Settings → Media → Let the launcher follow other music apps and turn-by-turn directions** (notification access). Wavelength works without it. |
| Contacts on the phone card, and recent calls | Tap **Allow** on the phone card. |
| Engine data, trouble codes and spoken alerts | Pick your ELM327 OBD-II adapter (Bluetooth, Wi-Fi or USB) in **Settings → Car data (OBD-II)**. See [Adapters](#adapters). |
| The launcher coming back by itself when the car starts (head units that sleep) | **Settings → Driving → Display over other apps** (Android 10 and later). |
| Waze opening beside the launcher on Android 7 to 11 | Turn on **Car Launcher split-screen helper** in Android's Accessibility settings. **Settings → Map** has a button that takes you there. |
| Weather and scores | They work out of the box with the default servers. See [Weather and scores](#weather-and-sports-scores) to use your own. |
| Layouts and themes from your laptop, and settings backups | Run the [config server](#config-server-layouts-themes-backups) and enter its address in **Settings → Config server**. |

![Launcher settings open beside the map box](docs/screenshots/settings.png)

## The map box and Waze

Other apps can't embed Waze or read its alerts, so the launcher shows Waze's real window next to its own.
Tap **Open Waze** in the map box (or turn on **Settings → Map → Open the map when the car starts**).

| Device | What happens with "Automatic" |
|---|---|
| Floating windows available (Samsung pop-up view, freeform head units, Android desktop windowing) | Waze opens as a floating window exactly over the map box. If Android opens it full screen instead, Automatic switches to split-screen from then on. |
| Android 12L or newer (most current tablets) | Waze opens beside the launcher and the system splits the screen. |
| Already in split-screen | Waze opens in the other half. |
| Android 7 to 11 with the split-screen helper on | The helper enters split-screen, then Waze opens in the other half. |
| None of the above | Waze opens full screen. Press Home to come back. |

You can force a mode under **Settings → Map → Open the map as**, and pick Google Maps instead of Waze. The map box
itself can show the launcher's own **OpenStreetMap** map, the **Waze Live Map**, **videos**, or just the button.

**Videos in the map box**: pick **Videos (when parked)**, then **Pick a folder of videos** (on the tablet, an SD card
or a USB stick; sub-folders one level down count too). They play in order, with previous, play/pause, next and
mute buttons. Whenever the car is moving the video stops and the picture goes away; it carries on once you're
parked. With the sound off, your music keeps playing.

### Over the map

- A **tray down the left edge** of the map box holds the **Android Auto** and **CarPlay** buttons and your map
  shortcuts; the arrow folds it away to a small tab. The buttons open ZLink, AutoKit, Open Headunit or a similar
  app found on the head unit (pick one under **Settings → Map** when there are several). While the phone plays
  music through one of them, the music card follows it.
- **Map only** (top corner) puts the cards away so the map fills the dashboard; tap it again to bring them back.
- **Any app in the map box**: long-press an app in All apps and pick **Show in the map box**. A **Show …** button on
  the map box then swaps that app with the map, and **Settings → Map** can open it there when the car starts.
- **Add to map shortcuts** in the same menu puts the app on the tray.
- **Glass over the map** (**Settings → Look**) makes the map fill the whole screen behind see-through cards.

When the launcher is one half of a split screen, it drops the map and stacks its cards in one column, so Waze
gets the other half:

<img src="docs/screenshots/dashboard-split-screen.png" alt="The launcher as one half of split-screen: clock, speed, weather, scores and music in one column" width="360">

### OpenStreetMap extras

When the map box shows OpenStreetMap, it can navigate on its own, and **Settings → Map** has these extras:

| | |
|---|---|
| **Turn-by-turn navigation** | Tap the search button on the map, type a place, an address or coordinates (or pick Home, Work or a recent place), and the route is drawn on the map with the next turn in a big banner, time, distance and arrival time along the bottom, and spoken directions (mute with the speaker button). Leave the route and a new one is found. Routes come from the free OSRM router and need a signal to start; once found, directions keep going with no signal, and behind other apps too. Search is Photon (OpenStreetMap). |
| **Road info** | The street you're on, under the car, with the next cross streets and how far they are; the speed limit as a road sign (it turns red when you're over); and a banner for level crossings, speed bumps, tolls and tunnels ahead (a beep is optional). From OpenStreetMap, about a kilometre around the car at a time, saved so roads you've driven before work with no signal. |
| **Speed cameras** | Speed, red light and average speed cameras from OpenStreetMap appear on the map. When one is ahead in your direction of travel, a banner shows how far it is (and the limit, when mapped), with a beep. Cameras within about 40 km are saved, so alerts work with no signal. |
| **Offline maps** | Download a state or country from the free Mapsforge map server (or add a `.map` file from storage), and the map keeps working with no signal. The download list shows each map's size and date, can be searched, and marks maps you already have (and when a newer one is out). Use it only when there's no signal (default) or always. Places already seen on the online map are also kept, up to about 600 MB. |
| **Traffic** | Live traffic colours and incident icons (crashes, roadworks, closures) from TomTom. Needs a free key from [developer.tomtom.com](https://developer.tomtom.com). |

The built-in map also shows a **P** where you parked, once you've walked away from the car.

## Dashboard cards

The dashboard is made of cards ("modules"). Pick a ready-made layout in **Settings → Layout**, or
[edit it on screen](#edit-the-dashboard-on-screen).

| Card | What it shows |
|---|---|
| **Clock** | Time and date, in big type. |
| **Speed** | GPS speed in mph or km/h on a gauge. It works out the speed itself when the GPS doesn't report it. |
| **Media** | Song, artist and cover with big previous, play/pause and next buttons and a progress bar. It talks to [Wavelength](https://github.com/Spacegoose02/wavelength) directly; with notification access it follows any other music app too (**Settings → Media → Media card follows**: Wavelength first, Wavelength only, or whatever is playing). Tap the card for the full-screen player. |
| **Wavelength widget** | Wavelength's own "Now playing" home-screen widget, added from **Settings → Media**. |
| **Weather** | Temperature, conditions, "rain in 15 min", high and low, and the top alert, for where the car is. Tap to refresh. |
| **Sports scores** | Live games first, then each team's next game or latest result. |
| **Phone** | Favourite and frequent contacts as big one-tap call buttons, recent calls to call back (missed ones in red), and a keypad button that opens the dialer or the head unit's Bluetooth phone app. |
| **Car data** | Rpm, coolant temperature, fuel level and battery voltage from an OBD-II adapter. It reconnects by itself when the ignition comes on. |
| **Trip** | Distance, driving time, average and top speed, and fuel used or economy (with the OBD-II adapter and your tank size in **Settings → Car data**). A new trip starts after four hours parked. |
| **Maintenance** | What's due next (oil, tires, filters, brakes, insurance, registration), with a bar for each. Tap for the [schedule](#maintenance). |
| **My car** | A photo of your car with the background cut out, its name, speed, odometer, the next service, and fuel and battery with an OBD-II adapter. |
| **Map** | The [map box](#the-map-box-and-waze). |

![No-map layout with the clock, speed and trip computer on the left and a large media card, in the Exo 2 font on the Aurora background](docs/screenshots/dashboard-no-map.png)

The **dock** along the bottom has the app drawer, the map, the voice assistant (mic), your favourite apps,
**heads-up chips** (rain on the way, live games, drive times home and to work, new messages, check engine,
maintenance due),
quick controls and settings. Long-press an app in the drawer to add it to the dock, and long-press a dock icon to
remove it. Swipe up on the dock for all apps.

![The app drawer with search, open beside the map box](docs/screenshots/app-drawer.png)

### Weather and sports scores

Weather comes from a [Weather Scout](https://github.com/Spacegoose02/weather-scout) server and scores from a
[Stat Scraps](https://github.com/Spacegoose02/sports-tracker) server. Both default to the public ones
(wx.sgiu.net and scores.sgiu.net); change the addresses in **Settings → Weather** and **Settings → Sports scores**.
For scores, either add your Stat Scraps key to show the teams you follow there, or search for teams in settings.
The last reading is kept, so the cards aren't empty with no signal.

## While you drive

Everything is sized for driving: touch targets are at least 64 dp and the text is large.

- **Bigger buttons** (**Settings → Driving**) makes the dock, media controls, app list and settings bigger,
  either always or only while the car is moving (on above about 12 km/h, off after a minute stopped). Animations
  also hold still while moving.
- **Next turn.** While Google Maps, Waze or another navigation app is guiding you, the next turn takes the clock's
  place (or the next of weather, scores, phone, car data), so nothing else moves. Tap it to bring the navigation
  app forward.
- **Messages.** Texts from SMS, WhatsApp, Telegram, Signal and other messaging apps show as chips in the dock.
  Tap one for **Read aloud** and one-tap quick replies. While moving, the text is hidden and only read aloud.
- **Calls.** A ringing call covers the dashboard with the caller's name and huge Answer and Decline buttons.
- **Quick controls.** Volume and brightness sliders and Wi-Fi, Bluetooth and hotspot tiles, from the dock.
- **Voice.** The mic in the dock talks to [Claude](#talk-to-claude) once you've added a key, and otherwise opens the
  device's own voice assistant ("navigate home", "call Mom").
- **Car start.** When the car starts (a reboot, or a head unit waking after two minutes or more asleep), the
  launcher comes to the front and can open the map and resume the music (**Settings → Driving**).
- **Parked.** Parked and untouched for a minute, a big clock with the date, weather and song covers the dashboard
  (it drifts a little against burn-in). Any touch closes it. The launcher also remembers where you parked.
- **Keeps tracking.** Speed, the trip and OBD-II keep running while Waze is full screen, and stop by themselves
  after ten minutes parked.

| | |
|---|---|
| ![Navigating: the next turn has taken the clock's place, and a check engine chip is in the dock](docs/screenshots/dashboard-navigating.png) | ![A message from Alex with Read aloud and quick replies; the text is hidden while driving](docs/screenshots/message.png) |
| ![Quick controls: volume and brightness sliders, Wi-Fi, Bluetooth and hotspot tiles](docs/screenshots/quick-controls.png) | ![Incoming call screen with big Decline and Answer buttons](docs/screenshots/incoming-call.png) |
| ![The full-screen player](docs/screenshots/now-playing.png) | ![The parked clock with the date, weather and the song playing](docs/screenshots/parked-clock.png) |

## Talk to Claude

Add your own Claude API key (from console.anthropic.com) in **Settings → Claude** and the mic button talks to Claude,
which can run the launcher and answer questions about the car:

- "Take me home and play something."
- "Why is my engine light on?" or "When is my oil due?"
- "Find a gas station and take me to the closest one."
- "Read my messages", then "Tell Alex I'm on my way."
- "Call Mom", "Turn it down to 30 percent", "Open Spotify."

![The assistant asking whether to call Mom, with big No and Yes buttons](docs/screenshots/assistant.png)

![Claude explaining a P0420 engine code in plain words beside the map](docs/screenshots/assistant-reply.png)

Replies are spoken, and the mic opens again when Claude asks something back. Before a call, a message reply, clearing
engine codes or recording maintenance, the launcher itself asks you to say or tap **Yes**. Directions use the
launcher's own map, or Waze or Google Maps when the map box is set to something else or you name one.

It needs a signal, the microphone permission (asked for the first time) and speech recognition on the device, which the
Google app provides on most head units. Without a signal, tap **Use this device's assistant**.

What you say goes to your device's speech recognition and then to Claude, along with the car's name, readings, engine
codes, mileage and maintenance, the trip, the song, directions, weather, scores, who your waiting messages are from, and
any places, contacts or apps found for you. Your GPS position isn't sent to Claude, though the weather's place name shows
the area. Neither is what your messages say (the launcher reads those out itself) or the rest of your contacts. It's
billed to your key, which stays on the device. To keep the device's own assistant on the mic, turn off
**The mic button talks to Claude**.

## Your car: live data, engine codes and maintenance

Tap the car data, maintenance or My car card for the car screen, with three tabs.

**Live data** graphs the last five minutes of rpm, speed, coolant, battery, engine load, throttle, intake air and
fuel, with the value now in large type and a dashed line where coolant, battery or fuel turns worrying.

![Live data: five minutes of rpm, speed, coolant, battery, load, throttle and intake air as line graphs](docs/screenshots/live-data.png)

**Engine codes**: with the OBD-II adapter connected, the launcher reads the car's stored, pending and permanent
trouble codes and the check engine light. When the light is on, the car data card and the dock show **Check
engine** with the code. Codes are described in plain words (common generic codes are described; maker-specific
ones say which system they're about). **Clear codes** asks first and only works with the car stopped.

With your own Claude API key in **Settings → Claude**, each code also gets an
**Explain** button: what it means for your car, the likely causes and how urgent it is. Only the code, its generic
description, your car's name and the light's state are sent, and it's billed to your key, which stays on the device.

![Engine codes: the check engine light is on, with P0420 (catalytic converter efficiency below threshold) and P0171 (system too lean)](docs/screenshots/trouble-codes.png)

### Spoken alerts

While an adapter is connected (also behind a full-screen map), the launcher says out loud when the engine
overheats, the battery isn't charging with the engine running or is low with it off, fuel is low, or the check
engine light comes on. Each is said once, then again at most every 15 minutes. Turn them off in
**Settings → Car data (OBD-II)**.

### Maintenance

The schedule starts with oil changes, tire rotation, air and cabin filters, a brake check, insurance renewal and
registration; add your own or change the intervals. Each comes due by distance, by date, or whichever is first.
Tap **Done today** after a service, or tap an item to enter when it was last done. Distance comes from the trip
computer as you drive; enter the odometer from your dashboard once so it matches, or let cars that report their
odometer over OBD-II fill it in. Something due or due soon shows as a chip in the dock.

![Maintenance: odometer 48,210 mi, the oil change due soon, the tire rotation overdue, and the other items with their bars](docs/screenshots/maintenance.png)

### My car card

Add a photo of your car in **Settings → My car**. Its background is cut out on the device with Google's on-device
subject segmentation (the model downloads through Play services the first time); without Play services a simpler
cut-out is used, which works best against a plain wall or sky. Nothing is uploaded.

![The My car and Maintenance cards beside the map box](docs/screenshots/dashboard-my-car.png)

### Adapters

Any ELM327 adapter works, picked in **Settings → Car data (OBD-II)**:

| Adapter | Set up |
|---|---|
| Bluetooth (classic) | Pair it in Android's Bluetooth settings, then choose it. |
| Wi-Fi | Join its Wi-Fi network (often WiFi_OBDII or V-LINK), then choose Wi-Fi. The usual address, 192.168.0.10 port 35000, is filled in. |
| USB cable | Plug it into the head unit, choose USB cable, and allow access when Android asks. FTDI, CH340, CP210x and PL2303 cables work. |

## Make it yours

### Layouts

Built in: **Map on the right** (default), **Map on the left**, **No map**, **Map with weather and scores**,
**Wide screen (Atoto S8)**, **Wide** and **Cockpit**. More can come from the [config server](#config-server-layouts-themes-backups).

**Wide** gives the map most of the screen: a slim top bar (time, date, speed, fuel from an OBD-II adapter, weather,
quick controls and settings), your apps in a dock down the left side, and a tall player whose album art sits in a
ring that fills as the song plays. **Cockpit** has the top bar too, with a dial speedometer and the trip on the left,
the map in the middle and the tall player on the right. **Settings → Layout → Bars around the cards** puts the top bar
or the side dock on any layout.

![The Wide layout: top bar, side dock, tall player with a progress ring, and the map with the Android Auto and CarPlay tray](docs/screenshots/dashboard-wide.png)

![The Cockpit layout at 1280x720: a dial speedometer and trip on the left, the map in the middle, the tall player on the right](docs/screenshots/dashboard-cockpit.png)

### Edit the dashboard on screen

Long-press an empty part of the dock (or **Settings → Layout → Edit dashboard on screen**). Each card gets buttons to
move it, make it wider or taller, or remove it; **Add card** adds one to a column, and **Add page** adds a page of
cards you swipe between (the map stays put while the cards beside it swipe). Your edit is saved as "My dashboard";
**Reset** goes back to the built-in layout.

![Editing the dashboard: move, resize and remove buttons on each card, Add card under the column, and Add page, Reset, Cancel and Done along the bottom](docs/screenshots/edit-dashboard.png)

### Look

Under **Settings → Look**:

- **Theme**: dark, light, follow the system, or **light by day and dark at night** (from sunrise and sunset where
  the car is), with six accent colours, or a theme from the config server.
- **Colours follow the music**: the album art tints the launcher while a song plays.
- **Big numbers font** for the clock, speed, trip and next turn: Orbitron, Exo 2 or Rajdhani.
- **Background**: plain, Aurora or Sunset (slowly moving, still while driving), your own photo, or the device wallpaper.
- **Icon pack**: any ADW/Nova-format icon pack you have installed.
- **Effects**: Automatic picks a lighter version on slower head units.

![Light theme with the coral accent, the Orbitron font and the Sunset background, map on the left](docs/screenshots/dashboard-themed.png)

### Portrait screens

**Settings → Start-up and screen → Screen** turns the launcher **Portrait** (or lets it turn with the screen).
On a tall screen the map box runs across the top and the cards sit below it, side by side; the dock stays along
the bottom.

### Welcome animation

When the car starts, a dial sweeps round in your accent colour and the launcher says good morning (or afternoon,
evening, or "night drive"). About two seconds; tap to skip. Turn it off, or watch it again, under
**Settings → Start-up and screen**.

### GPS satellites

**Settings → GPS satellites → Show satellites** shows a live sky view of the satellites the GPS can see (GPS,
GLONASS, Galileo, BeiDou and the rest), how many are used for the position, how strong they are, and how close
the position is. Handy when the speed or the map seems off.

## Updates

**Settings → Updates** looks for a new release on this repository's GitHub releases (once a day when **Look for
updates once a day** is on, or when you tap **Check for updates now**). When there is one, a note appears at the top
of the dashboard, only while parked. It shows what's new and a QR code that opens the release page on your phone.

**Update now** downloads the APK and checks it before installing: it must match GitHub's SHA-256 checksum, be a
newer build of Car Launcher, and be signed with the same key as the copy you have. Android then asks you to confirm.
The first time, Android asks you to let Car Launcher install apps.

For releases to install over each other, the repository needs a fixed signing key. Add these repository secrets
(Settings → Secrets and variables → Actions) and the Release workflow uses them: `RELEASE_KEYSTORE_BASE64` (the
`.jks` file, base64-encoded), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` if it
differs from the keystore's. Without them the release APK is signed with a throwaway key and has to be installed by
hand. The first release with the new key needs one uninstall and reinstall; back up your settings first.

## Backup to a file or USB stick

**Settings → Backup to a file or USB stick** saves your settings, the map's included, to a `.json` file wherever you pick (a USB stick
works), and restores it on this or another head unit. No server needed. It's the same format as the config
server's backups, so either kind of file restores.

## Config server (layouts, themes, backups)

The [`server/`](server) folder is a small Docker app with a web editor. Run it on a home server (there's an Unraid
template too), then in the launcher go to **Settings → Config server**, enter its address and tap **Save and sync**.

- **Design layouts and colour themes** on a laptop, with a live preview. Saved changes show up in the car within a
  second or two.
- **Share** a layout or theme as a short `CL1.` code, a link or a file, and **Import** other people's.
- **Settings backup**: the launcher backs up all its settings to the server shortly after each change, and you can
  restore them on another head unit from **Settings → Config server → Settings backup**. Restoring needs the
  server's token, which is in its log ([more](server/README.md#the-token)).
- **Car page**: the editor's **Car** button shows where the car is parked and its backups.

| | |
|---|---|
| ![The layout editor with a preview of "Map on the right"](docs/screenshots/server-layout-editor.png) | ![The theme editor with the Synthwave colours and preview](docs/screenshots/server-theme-editor.png) |

![Sharing the Synthwave theme as a CL1 code](docs/screenshots/server-share.png)

Setup, Docker and Unraid instructions, the file formats and the API are in [server/README.md](server/README.md).

## Atoto S8 and other head units

![The Wide screen (Atoto S8) layout at 1280x720: clock, speed and car data on the left, the map in the middle, music and phone on the right](docs/screenshots/dashboard-atoto-s8.png)

- Pick **Settings → Layout → Wide screen (Atoto S8)**: three columns so nothing is squashed on a wide, short screen,
  with media and phone on the driver's side. Short screens also get tighter spacing and a shorter dock.
- Most head units sleep rather than power off. Turn on **Display over other apps** so the launcher can come back to
  the front when the car starts.
- Many run Android 10 or 11: turn on the **split-screen helper** in Accessibility so Waze can open beside the
  launcher.
- If the launcher crashes repeatedly, it starts in **safe mode** (a built-in layout, the map as a button, no OBD-II);
  the crash log is under **Settings → Launcher → Crashes**.

## Build it yourself

You need JDK 17 and the Android SDK (Android Studio installs both).

```bash
./gradlew assembleDebug          # → app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit tests
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

You can also open the folder in Android Studio and press Run.

- Every push to `main` builds the APKs on GitHub Actions and replaces the `latest-debug` pre-release.
- **Release** (Actions tab → Release → Run workflow, then type a version like `0.3.0`) builds, tags and publishes a release.
- **Screenshots**: the pictures in this README are drawn by tests in
  [`app/src/test/.../screenshots`](app/src/test/java/com/spacegoose/carlauncher/screenshots), which render the real
  screens with made-up data. After UI changes, run the **Screenshots** workflow from the Actions tab and it commits
  fresh PNGs to `docs/screenshots`. Locally: `./gradlew testDebugUnitTest -Pscreenshots`. The config server shots
  were taken from its web editor in a browser.

How the code is laid out, and where new features plug in: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
