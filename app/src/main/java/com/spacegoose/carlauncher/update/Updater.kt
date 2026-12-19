package com.spacegoose.carlauncher.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import com.spacegoose.carlauncher.extras.ExtrasSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where the update is up to, for settings and the dashboard's "update available" note. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val fraction: Float) : UpdateState
    data class Verifying(val release: Release) : UpdateState
    /** Checked and handed to Android's installer, which asks the person to confirm. */
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/** Comparing signing certificates (as SHA-256 hex). Pure, so it can be unit tested. */
object Signers {
    /**
     * The new APK may replace this app only if it's signed by the same key. With key rotation (Android 9+) the
     * new APK's history may hold the current key instead of it signing directly, which Android accepts too.
     */
    fun sameDeveloper(installed: Set<String>, apk: Set<String>): Boolean =
        installed.isNotEmpty() && apk.isNotEmpty() && installed.any { it in apk }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/**
 * Updates from GitHub Releases: checks the latest release, downloads its APK, checks it really is a newer build
 * of this app signed with the same key (and matches GitHub's checksum), then hands it to Android's installer.
 */
class Updater(
    context: Context,
    private val settings: ExtrasSettingsRepository,
    private val scope: CoroutineScope,
) {
    private val app = context.applicationContext
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    val installedVersion: String by lazy {
        runCatching { packageInfo(0).versionName }.getOrNull() ?: "?"
    }

    /** Once a day at most, when updates are on: looks quietly, and only an available update shows. */
    fun checkIfDue() {
        if (job?.isActive == true) return
        job = scope.launch {
            val s = settings.current()
            val now = System.currentTimeMillis()
            if (!s.checkForUpdates || now - s.lastUpdateCheck < CHECK_EVERY_MS) return@launch
            lookUp(quiet = true)
        }
    }

    /** Looks for a new release now. */
    fun checkNow() {
        if (busy()) return
        job = scope.launch { lookUp(quiet = false) }
    }

    private suspend fun lookUp(quiet: Boolean) {
        if (!quiet) _state.value = UpdateState.Checking
        try {
            val text = withContext(Dispatchers.IO) { get(Releases.LATEST_URL) }
            settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis()) }
            val release = text?.let(Releases::parseLatest)
            _state.value = when {
                release == null -> if (quiet) UpdateState.Idle else UpdateState.Failed("No release has been published yet.")
                Releases.isNewer(release.version, installedVersion) -> UpdateState.Available(release)
                else -> if (quiet) UpdateState.Idle else UpdateState.UpToDate(installedVersion)
            }
        } catch (e: Exception) {
            _state.value = if (quiet) UpdateState.Idle else UpdateState.Failed("Couldn't reach GitHub: ${describe(e)}")
        }
    }

    /** Whether the dashboard should offer [release] (not one the person said "later" to). */
    suspend fun shouldOffer(release: Release): Boolean = settings.current().skippedVersion != release.version

    fun later(release: Release) {
        scope.launch { settings.update { it.copy(skippedVersion = release.version) } }
    }

    /** True when Android lets this app install updates; otherwise [openInstallPermission] first. */
    fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        app.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openReleasePage(release: Release) {
        runCatching {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Downloads, checks and installs [release]. */
    fun install(release: Release) {
        if (busy()) return
        val apk = release.apk ?: run {
            _state.value = UpdateState.Failed("That release has no APK attached.", release)
            return
        }
        job = scope.launch {
            try {
                val file = download(release, apk)
                _state.value = UpdateState.Verifying(release)
                withContext(Dispatchers.IO) { verify(file, apk) }
                withContext(Dispatchers.IO) { handToInstaller(file) }
                _state.value = UpdateState.Installing(release)
            } catch (e: VerifyException) {
                _state.value = UpdateState.Failed(e.message ?: "The download didn't check out.", release)
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("The update failed: ${describe(e)}", release)
            }
        }
    }

    /** Android's installer finished (see [InstallResultReceiver]): only failures come back, since success restarts the app. */
    internal fun onInstallResult(status: Int, message: String?) {
        val release = (state.value as? UpdateState.Installing)?.release
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> _state.value = UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = release?.let { UpdateState.Available(it) } ?: UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _state.value = UpdateState.Failed(
                    "Android wouldn't install it over this copy. If you installed a build from elsewhere, uninstall " +
                        "Car Launcher, install the new APK, then restore your settings.", release,
                )
            else -> _state.value = UpdateState.Failed("Android couldn't install it${message?.let { ": $it" }.orEmpty()}", release)
        }
    }

    private fun busy() = when (_state.value) {
        is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Verifying -> true
        else -> false
    }

    private suspend fun download(release: Release, apk: ApkAsset): File = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "update.apk")
        val conn = URL(apk.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = true
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val total = apk.size.takeIf { it > 0 } ?: conn.contentLengthLong
            if (total > MAX_APK_BYTES) throw VerifyException("That download is far bigger than the app. It wasn't installed.")
            var done = 0L
            var lastShown = -1
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (isActive) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done > MAX_APK_BYTES) throw VerifyException("That download is far bigger than the app. It wasn't installed.")
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != lastShown) {
                            lastShown = pct
                            _state.value = UpdateState.Downloading(release, if (total > 0) done.toFloat() / total else 0f)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        file
    }

    /** Throws [VerifyException] unless [file] is a newer build of this app, signed with this app's key. */
    private fun verify(file: File, apk: ApkAsset) {
        if (apk.size > 0 && file.length() != apk.size) {
            throw VerifyException("The download was cut short. Try again.")
        }
        apk.sha256?.let { expected ->
            val actual = file.inputStream().use { input ->
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }
            if (actual != expected) throw VerifyException("The download doesn't match GitHub's checksum. It wasn't installed.")
        }
        val archive = archiveInfo(file) ?: throw VerifyException("The download isn't a readable app. It wasn't installed.")
        if (archive.packageName != app.packageName) {
            throw VerifyException("The download is a different app (${archive.packageName}). It wasn't installed.")
        }
        val installed = packageInfo(signingFlags())
        if (PackageInfoCompat.getLongVersionCode(archive) < PackageInfoCompat.getLongVersionCode(installed)) {
            throw VerifyException(
                "The download is an older build than the one installed, so Android won't take it. " +
                    "Uninstall first if you really want it."
            )
        }
        val mine = signerHashes(installed)
        val theirs = signerHashes(archive)
        if (theirs.isEmpty()) throw VerifyException("Couldn't read who signed the download. It wasn't installed.")
        if (!Signers.sameDeveloper(mine, theirs)) {
            throw VerifyException(
                "The download is signed with a different key from this copy, so it wasn't installed. This happens " +
                    "after switching between builds from different places. Back up your settings, uninstall, " +
                    "install the new APK, then restore."
            )
        }
    }

    private fun handToInstaller(file: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(app, InstallResultReceiver::class.java).setPackage(app.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(app, id, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun packageInfo(flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= 33) app.packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else app.packageManager.getPackageInfo(app.packageName, flags)

    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? {
        val pm = app.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(signingFlags().toLong()))
        } else pm.getPackageArchiveInfo(file.path, signingFlags())
        // Some Android versions only fill in the signatures with GET_SIGNATURES.
        if (info != null && signerHashes(info).isEmpty() && Build.VERSION.SDK_INT >= 28) {
            return pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) ?: info
        }
        return info
    }

    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun signerHashes(info: PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            val si = info.signingInfo!!
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory ?: si.apkContentsSigners
        } else info.signatures
        return certs.orEmpty().map { Signers.sha256Hex(it.toByteArray()) }.toSet()
    }

    private fun get(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "CarLauncher-updater")
            val code = conn.responseCode
            if (code == 404) return null
            if (code == 403 || code == 429) throw IllegalStateException("GitHub asked to wait a while (rate limit).")
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "no connection."
        is java.net.SocketTimeoutException -> "it took too long to answer."
        else -> e.message ?: e.javaClass.simpleName
    }

    private class VerifyException(message: String) : Exception(message)

    private companion object {
        const val CHECK_EVERY_MS = 20 * 60 * 60 * 1000L
        const val TIMEOUT_MS = 20_000
        /** The APK is a few MB; anything this big isn't it. */
        const val MAX_APK_BYTES = 200L * 1024 * 1024
    }
}
