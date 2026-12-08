package com.spacegoose.carlauncher.system

import android.app.ActivityManager
import android.content.Context

/** A rough read of how much drawing the device can take, for "Automatic" effects. */
object DeviceClass {
    private const val MIN_MEMORY_BYTES = 3L * 1024 * 1024 * 1024
    private const val MIN_CORES = 6

    @Volatile
    private var cached: Boolean? = null

    /** True on low-memory or few-core devices, typical of budget head units: they get the light effects. */
    fun isSlow(context: Context): Boolean = cached ?: compute(context).also { cached = it }

    private fun compute(context: Context): Boolean {
        val am = context.getSystemService(ActivityManager::class.java) ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        return info.totalMem in 1 until MIN_MEMORY_BYTES || Runtime.getRuntime().availableProcessors() < MIN_CORES
    }
}
