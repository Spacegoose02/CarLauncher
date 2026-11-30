package com.spacegoose.carlauncher.system

import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings

/** Where each quick control stands right now, for the panel's tiles. */
data class QuickState(
    /** 0..1 */
    val volume: Float,
    /** 0..1 */
    val brightness: Float,
    /** Whether system brightness can be changed (WRITE_SETTINGS granted); otherwise only the launcher dims. */
    val systemBrightness: Boolean,
    val wifiOn: Boolean,
    val wifiConnected: Boolean,
    val bluetoothOn: Boolean,
)

/**
 * Volume, brightness and the radios, from inside the launcher. Volume and brightness change directly.
 * Android doesn't let apps switch Wi-Fi or Bluetooth on their own any more, so those tiles open the system's
 * own quick panel for them.
 */
class QuickControls(context: Context) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)

    fun read(activity: Activity?): QuickState {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        val canWrite = Settings.System.canWrite(appContext)
        val brightness = if (canWrite) {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        } else {
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 1f
        }
        @Suppress("DEPRECATION")
        val wifiOn = runCatching { appContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == true }.getOrDefault(false)
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val wifiConnected = runCatching {
            cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
        val btOn = runCatching { appContext.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
        return QuickState(volume, brightness.coerceIn(0f, 1f), canWrite, wifiOn, wifiConnected, btOn)
    }

    fun setVolume(fraction: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(fraction.coerceIn(0f, 1f) * max), 0)
    }

    /**
     * Sets the screen brightness: system-wide when allowed, otherwise for the launcher's own window
     * (which is the screen you see while driving anyway).
     */
    fun setBrightness(activity: Activity?, fraction: Float) {
        val f = fraction.coerceIn(MIN_BRIGHTNESS, 1f)
        if (Settings.System.canWrite(appContext)) {
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, Math.round(f * 255))
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = -1f } }
        } else {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = f } }
        }
    }

    fun wifiIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)

    fun bluetoothIntent(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)

    /** The hotspot screen: Android's tether settings, or the network settings where a head unit hides it. */
    fun hotspotIntents(): List<Intent> = listOf(
        Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
    )

    fun allowBrightnessIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${appContext.packageName}"))

    companion object {
        /** Never fully black: a dark screen you can't find the controls on is worse than a dim one. */
        const val MIN_BRIGHTNESS = 0.04f
    }
}
