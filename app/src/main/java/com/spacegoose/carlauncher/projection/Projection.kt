package com.spacegoose.carlauncher.projection

/** Phone projection: the phone's Android Auto or CarPlay screen shown on the head unit by a receiver app. */
enum class ProjectionKind(val label: String) {
    ANDROID_AUTO("Android Auto"),
    CARPLAY("CarPlay"),
}

/** A receiver app that shows a phone's screen on the head unit, and which kinds it handles. */
data class ProjectionApp(val packageName: String, val label: String, val kinds: Set<ProjectionKind>)

/** An installed app, as far as picking a projection app goes. */
data class InstalledApp(val packageName: String, val label: String)

/**
 * The known receiver apps, and how to pick one for each button. Pure, so it can be unit tested.
 *
 * Head unit makers ship these under many names and package names (Carlinkit's AutoKit alone has several), so an
 * installed app also counts when its name matches one of [labelHints].
 */
object Projection {
    val Known = listOf(
        ProjectionApp("com.zjinnova.zlink", "ZLink", setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO)),
        ProjectionApp("cn.manstep.phonemirrorBox", "AutoKit", setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO)),
        // Open Headunit (github.com/andreknieriem/open-headunit) kept the package of Headunit Revived.
        ProjectionApp("com.andrerinas.headunitrevived", "Open Headunit", setOf(ProjectionKind.ANDROID_AUTO)),
        ProjectionApp("gb.xxy.hr", "Headunit Reloaded", setOf(ProjectionKind.ANDROID_AUTO)),
    )

    /** Names that give a receiver app away, in lower case, with the kinds it handles. */
    private val labelHints = listOf(
        "zlink" to setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO),
        "autokit" to setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO),
        "carlink" to setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO),
        "tlink" to setOf(ProjectionKind.CARPLAY, ProjectionKind.ANDROID_AUTO),
        "carplay" to setOf(ProjectionKind.CARPLAY),
        "headunit" to setOf(ProjectionKind.ANDROID_AUTO),
        "head unit" to setOf(ProjectionKind.ANDROID_AUTO),
    )

    /** The kinds [app] handles, or an empty set when it isn't a receiver app. */
    fun kindsOf(app: InstalledApp): Set<ProjectionKind> {
        Known.firstOrNull { it.packageName == app.packageName }?.let { return it.kinds }
        val name = app.label.lowercase()
        return labelHints.filter { (hint, _) -> hint in name }.flatMap { it.second }.toSet()
    }

    /** The installed receiver apps that handle [kind], known ones first. */
    fun candidates(kind: ProjectionKind, installed: List<InstalledApp>): List<InstalledApp> {
        val known = Known.map { it.packageName }
        return installed.filter { kind in kindsOf(it) }
            .sortedBy { a -> known.indexOf(a.packageName).let { if (it < 0) Int.MAX_VALUE else it } }
            .distinctBy { it.packageName }
    }

    /**
     * The package the [kind] button opens: the one picked in settings while it is installed, otherwise the first
     * installed receiver app for it, or null when there is none (the button then offers to get one).
     */
    fun pick(kind: ProjectionKind, chosen: String, installed: List<InstalledApp>): String? {
        if (chosen.isNotBlank() && installed.any { it.packageName == chosen }) return chosen
        return candidates(kind, installed).firstOrNull()?.packageName
    }

    /** True for a receiver app's package: the media card follows these first while they play. */
    fun isProjectionPackage(packageName: String): Boolean = Known.any { it.packageName == packageName }

    /** What to search the app store for when no receiver app is installed. */
    fun storeQuery(kind: ProjectionKind): String = when (kind) {
        ProjectionKind.ANDROID_AUTO -> "Open Headunit"
        ProjectionKind.CARPLAY -> "ZLink"
    }
}
