package com.spacegoose.carlauncher.maps

import android.app.Activity
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.spacegoose.carlauncher.HomeActivity
import org.lsposed.hiddenapibypass.HiddenApiBypass

data class LaunchOutcome(val strategy: LaunchStrategy?, val message: String)

/**
 * Opens Waze (or Google Maps) next to the dashboard. Third-party apps can't embed Waze, so the map is
 * Waze's own window: split-screen where the device allows it, a floating window over the map pane where
 * freeform windows are enabled, and plain full screen otherwise.
 */
class MapLauncher {

    fun capabilities(activity: Activity, freeformKnownBroken: Boolean = false) = WindowCapabilities(
        sdkInt = Build.VERSION.SDK_INT,
        supportsSplitScreen = systemBool("config_supportsSplitScreenMultiWindow", default = true) &&
            systemBool("config_supportsMultiWindow", default = true),
        inMultiWindow = activity.isInMultiWindowMode,
        freeformSupported = freeformSupported(activity),
        splitHelperEnabled = SplitScreenAccessibilityService.isRunning,
        freeformKnownBroken = freeformKnownBroken,
    )

    /** [paneBounds] is the dashboard's map pane in screen coordinates, used for the floating window. */
    fun launch(
        activity: Activity,
        app: MapApp,
        mode: MapLaunchMode,
        paneBounds: Rect?,
        freeformKnownBroken: Boolean = false,
        shrinkPercent: Int = 0,
    ): LaunchOutcome = launchApp(
        activity,
        activity.packageManager.getLaunchIntentForPackage(app.packageName),
        app.packageName,
        app.label,
        mode,
        paneBounds,
        freeformKnownBroken,
        shrinkPercent,
    )

    /**
     * Opens any app the way the map app opens: floating in the map box, in split-screen or full screen. [intent]
     * is its launch intent, or null when it isn't installed (the app store opens instead).
     */
    fun launchApp(
        activity: Activity,
        intent: Intent?,
        packageName: String,
        label: String,
        mode: MapLaunchMode,
        paneBounds: Rect?,
        freeformKnownBroken: Boolean = false,
        shrinkPercent: Int = 0,
    ): LaunchOutcome {
        if (intent == null) return openStore(activity, packageName, label)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return when (val strategy = MapLaunchPlanner.plan(mode, capabilities(activity, freeformKnownBroken))) {
            LaunchStrategy.LAUNCH_ADJACENT -> {
                start(activity, intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
                LaunchOutcome(strategy, "Opened $label in split-screen.")
            }

            LaunchStrategy.ENTER_SPLIT_THEN_ADJACENT -> {
                HomeActivity.suppressForwardUntil = SystemClock.elapsedRealtime() + SPLIT_SETTLE_GUARD_MS
                if (SplitScreenAccessibilityService.toggleSplitScreen()) {
                    activity.window.decorView.postDelayed({
                        start(activity, intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
                    }, SPLIT_SETTLE_DELAY_MS)
                    LaunchOutcome(strategy, "Entering split-screen, then opening $label beside the dashboard.")
                } else {
                    HomeActivity.suppressForwardUntil = 0L
                    start(activity, intent)
                    LaunchOutcome(LaunchStrategy.FULLSCREEN, "Couldn't enter split-screen, so $label opened full screen.")
                }
            }

            LaunchStrategy.FREEFORM -> {
                val bounds = fitWindow(activity, paneBounds ?: defaultPaneBounds(activity), shrinkPercent)
                val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
                setFreeformWindowingMode(options)
                start(activity, intent, options.toBundle())
                LaunchOutcome(strategy, "Opened $label inside the map box.")
            }

            LaunchStrategy.FULLSCREEN -> {
                start(activity, intent)
                val why = if (mode == MapLaunchMode.FULLSCREEN) "" else
                    " This device didn't offer split-screen or floating windows; press Home to come back."
                LaunchOutcome(strategy, "Opened $label full screen.$why")
            }
        }
    }

    private fun start(activity: Activity, intent: Intent, options: android.os.Bundle? = null) {
        try {
            activity.startActivity(intent, options)
        } catch (e: RuntimeException) {
            // Some head units reject launch bounds or adjacent flags outright: retry as a normal launch.
            val plain = Intent(intent).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            activity.startActivity(plain)
        }
    }

    private fun openStore(activity: Activity, packageName: String, label: String): LaunchOutcome {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(market)
            LaunchOutcome(null, "$label isn't installed. Opening the Play Store.")
        } catch (e: ActivityNotFoundException) {
            LaunchOutcome(null, "$label isn't installed, and there's no app store to get it from.")
        }
    }

    /**
     * Floating windows get a title bar and border drawn around the bounds we ask for (Samsung's pop-up handle
     * sits above them), so ask for a slightly smaller rect, then shrink it further by the user's adjustment,
     * keeping it centred in the box.
     */
    private fun fitWindow(activity: Activity, box: Rect, shrinkPercent: Int): Rect {
        val density = activity.resources.displayMetrics.density
        val side = (FRAME_SIDE_DP * density).toInt()
        val top = (FRAME_TOP_DP * density).toInt()
        val r = Rect(box.left + side, box.top + top, box.right - side, box.bottom - side)
        val pct = shrinkPercent.coerceIn(0, 40) / 100f
        val dx = (r.width() * pct / 2).toInt()
        val dy = (r.height() * pct / 2).toInt()
        r.inset(dx, dy)
        return r
    }

    private fun defaultPaneBounds(activity: Activity): Rect {
        val metrics = activity.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        return Rect((w * 0.42f).toInt(), 0, w, h)
    }

    private fun freeformSupported(activity: Activity): Boolean {
        val feature = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        val devOption = try {
            Settings.Global.getInt(activity.contentResolver, "enable_freeform_support", 0) != 0
        } catch (e: Exception) {
            false
        }
        // Samsung tablets support "pop-up view" (freeform) even where the feature flag isn't declared.
        val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        return feature || devOption || samsung
    }

    /**
     * ActivityOptions.setLaunchWindowingMode is a hidden API. Without it, most devices (Samsung included) ignore
     * the launch bounds and open the app full screen, so the hidden-API check is lifted for ActivityOptions only.
     */
    private fun setFreeformWindowingMode(options: ActivityOptions) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("Landroid/app/ActivityOptions;")
            } catch (t: Throwable) {
                // Fall through: plain reflection may still work on some builds.
            }
        }
        try {
            ActivityOptions::class.java
                .getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                .invoke(options, WINDOWING_MODE_FREEFORM)
        } catch (t: Throwable) {
            // Not available: launch bounds alone still work where freeform is the default mode.
        }
    }

    private fun systemBool(name: String, default: Boolean): Boolean {
        val res = Resources.getSystem()
        val id = res.getIdentifier(name, "bool", "android")
        return if (id == 0) default else try {
            res.getBoolean(id)
        } catch (e: Resources.NotFoundException) {
            default
        }
    }

    private companion object {
        const val WINDOWING_MODE_FREEFORM = 5
        const val FRAME_SIDE_DP = 6
        const val FRAME_TOP_DP = 28
        const val SPLIT_SETTLE_DELAY_MS = 700L
        const val SPLIT_SETTLE_GUARD_MS = 4000L
    }
}
