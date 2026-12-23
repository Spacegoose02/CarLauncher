package com.spacegoose.carlauncher.vehicle.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ObdStatus(val message: String) {
    NOT_SET_UP("Pick your OBD-II adapter in settings"),
    NEEDS_PERMISSION("Car data needs Bluetooth permission"),
    BLUETOOTH_OFF("Bluetooth is off"),
    WIFI_NOT_JOINED("Join the adapter's Wi-Fi network"),
    USB_NOT_FOUND("Plug in the USB adapter"),
    USB_NEEDS_PERMISSION("Allow the launcher to use the USB adapter"),
    CONNECTING("Connecting to the adapter..."),
    NO_CAR("Adapter found, waiting for the car"),
    CONNECTED("Connected"),
    FAILED("Can't reach the adapter, retrying"),
}

data class PairedDevice(val name: String, val address: String)

/**
 * Reads live engine data from an ELM327 OBD-II adapter over Bluetooth (classic, SPP), Wi-Fi or USB (see
 * [ObdEndpoint]). It keeps reconnecting while started, because the adapter usually only powers up with the ignition.
 */
class Elm327Source(context: Context) {
    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? = appContext.getSystemService(BluetoothManager::class.java)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _reading = MutableStateFlow(ObdReading())
    val reading: StateFlow<ObdReading> = _reading.asStateFlow()
    private val _status = MutableStateFlow(ObdStatus.NOT_SET_UP)
    val status: StateFlow<ObdStatus> = _status.asStateFlow()
    private val _troubleCodes = MutableStateFlow(TroubleCodeReport())
    /** Trouble codes from the last scan, and the check engine light. Kept after the connection drops. */
    val troubleCodes: StateFlow<TroubleCodeReport> = _troubleCodes.asStateFlow()
    private val _history = MutableStateFlow(ObdHistory())
    /** The last few minutes of readings, for the live graphs. */
    val history: StateFlow<ObdHistory> = _history.asStateFlow()

    // Asked for from the UI; the polling loop does them between rounds, so commands never overlap.
    private val scanRequested = AtomicBoolean(false)
    private val clearRequested = AtomicBoolean(false)

    private var job: Job? = null
    private var address: String = ""
    @Volatile private var link: ObdLink? = null

    val hasAdapter: Boolean get() = adapter != null

    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Paired Bluetooth devices, for picking the adapter. Likely adapters ("OBD", "ELM", "Vgate", ...) first. */
    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<PairedDevice> {
        if (adapter == null || !hasPermission()) return emptyList()
        return try {
            adapter.bondedDevices.orEmpty()
                .map { PairedDevice(it.name ?: it.address, it.address) }
                .sortedWith(compareBy({ !looksLikeObd(it.name) }, { it.name.lowercase() }))
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** Starts (or switches) the connection to [address] (an [ObdEndpoint] as saved); a blank address stops it. */
    fun start(address: String) {
        if (address == this.address && job?.isActive == true) return
        stop()
        if (address != this.address) {
            _troubleCodes.value = TroubleCodeReport() // another car's codes
            _history.value = ObdHistory()
        }
        this.address = address
        val endpoint = ObdEndpoint.parse(address)
        if (endpoint == null) {
            _status.value = ObdStatus.NOT_SET_UP
            return
        }
        job = scope.launch { connectLoop(endpoint) }
    }

    /** Asks Android for access to the plugged-in USB adapter; the connection picks it up on its next try. */
    fun requestUsbPermission() = UsbLink.requestPermission(appContext)

    /** A USB serial adapter is plugged in, for settings. */
    fun usbAdapterPresent(): Boolean = UsbLink.findDriver(appContext) != null

    /** Reads the trouble codes again as soon as the car is answering. */
    fun scanCodes() {
        scanRequested.set(true)
        _troubleCodes.update { it.copy(scanning = true, lastClear = null) }
    }

    /** Clears the codes (mode 04), then reads them again. The UI asks first: this also resets the readiness monitors. */
    fun clearCodes() {
        if (_status.value != ObdStatus.CONNECTED) {
            _troubleCodes.update { it.copy(lastClear = ClearResult.NO_ANSWER) }
            return
        }
        clearRequested.set(true)
        _troubleCodes.update { it.copy(clearing = true, lastClear = null) }
    }

    fun stop() {
        job?.cancel()
        job = null
        closeLink()
        // Nothing is being read any more, so the last values mustn't pass for live ones.
        _reading.value = ObdReading()
    }

    private suspend fun CoroutineScope.connectLoop(endpoint: ObdEndpoint) {
        var backoff = MIN_RETRY_MS
        while (isActive) {
            var retryIn = backoff
            val blocked = when {
                endpoint !is ObdEndpoint.Bluetooth -> null
                !hasPermission() -> ObdStatus.NEEDS_PERMISSION
                adapter == null || !adapter.isEnabled -> ObdStatus.BLUETOOTH_OFF
                else -> null
            }
            if (blocked != null) {
                _status.value = blocked
            } else {
                _status.value = ObdStatus.CONNECTING
                try {
                    val l = open(endpoint)
                    link = l
                    backoff = MIN_RETRY_MS
                    talk(l)
                } catch (e: ObdNeedsUserException) {
                    _status.value = e.status
                    // Waiting on the person (plug in, allow, join the network): check again soon.
                    retryIn = MIN_RETRY_MS
                } catch (e: IOException) {
                    _status.value = ObdStatus.FAILED
                } catch (e: SecurityException) {
                    _status.value = ObdStatus.NEEDS_PERMISSION
                } catch (e: IllegalArgumentException) {
                    _status.value = ObdStatus.FAILED // a malformed saved address
                } finally {
                    closeLink()
                }
            }
            _reading.value = ObdReading()
            if (clearRequested.getAndSet(false)) _troubleCodes.update { it.copy(clearing = false, lastClear = ClearResult.NO_ANSWER) }
            _troubleCodes.update { it.copy(scanning = scanRequested.get()) }
            delay(retryIn)
            if (retryIn == backoff) backoff = (backoff * 2).coerceAtMost(MAX_RETRY_MS)
        }
    }

    private fun open(endpoint: ObdEndpoint): ObdLink = when (endpoint) {
        is ObdEndpoint.Bluetooth -> BluetoothLink.open(adapter ?: throw IOException("no Bluetooth"), endpoint.address)
        is ObdEndpoint.Wifi -> WifiLink.open(appContext, endpoint.host, endpoint.port)
        ObdEndpoint.Usb -> UsbLink.open(appContext)
    }

    /** Sets the adapter up, then polls the car until the connection drops. */
    private suspend fun CoroutineScope.talk(s: ObdLink) {
        ObdProtocol.SETUP.forEach { command(s, it, if (it == "ATZ") RESET_TIMEOUT_MS else TIMEOUT_MS) }
        var reading = ObdReading()
        var round = 0
        var missed = 0
        var can: Boolean? = null
        var askedProtocol = false
        var nextMonitorAt = 0L
        var nextScanAt = 0L
        var nextOdometerAt = 0L
        var odometerSupported = true
        while (isActive) {
            // Rpm and speed every round; the slow-changing values in turn, one per round.
            val pids = listOf(ObdPid.RPM, ObdPid.SPEED) + SLOW[round % SLOW.size]
            var answered = false
            for (pid in pids) {
                val response = command(s, pid.command, TIMEOUT_MS)
                if (ObdProtocol.isNoConnection(response)) break
                val next = ObdProtocol.apply(reading, pid, response)
                if (next != reading || ObdProtocol.dataBytes(response, pid) != null) answered = true
                reading = next
            }
            if (round % SLOW.size == 0) {
                ObdProtocol.parseVoltage(command(s, ObdProtocol.VOLTAGE, TIMEOUT_MS))?.let { reading = reading.copy(batteryVolts = it) }
            }
            val now0 = System.currentTimeMillis()
            if (answered && odometerSupported && now0 >= nextOdometerAt) {
                // Only newer cars report their odometer; after a NO DATA it isn't asked again this connection.
                nextOdometerAt = now0 + ODOMETER_EVERY_MS
                val response = command(s, ObdPid.ODOMETER.command, TIMEOUT_MS)
                val next = ObdProtocol.apply(reading, ObdPid.ODOMETER, response)
                if (next.odometerKm == null) odometerSupported = false
                reading = next
            }
            missed = if (answered) 0 else missed + 1
            reading = ObdProtocol.afterSilence(reading, missed)
            if (!isActive) return // stopped meanwhile: leave the reading cleared
            _reading.value = reading
            if (answered) _history.update { it.add(reading, now0) }
            _status.value = if (answered) ObdStatus.CONNECTED else ObdStatus.NO_CAR
            if (answered) {
                if (!askedProtocol) {
                    // The adapter only settles on a protocol once the car has answered.
                    askedProtocol = true
                    can = TroubleCodeProtocol.isCanProtocol(command(s, TroubleCodeProtocol.DESCRIBE_PROTOCOL, TIMEOUT_MS))
                }
                if (clearRequested.getAndSet(false)) {
                    val result = TroubleCodeProtocol.parseClear(command(s, TroubleCodeProtocol.CLEAR, CODES_TIMEOUT_MS))
                    _troubleCodes.update { it.copy(clearing = false, lastClear = result) }
                    nextMonitorAt = 0L
                    nextScanAt = 0L
                }
                val now = System.currentTimeMillis()
                if (now >= nextMonitorAt) {
                    nextMonitorAt = now + MONITOR_EVERY_MS
                    TroubleCodeProtocol.parseMonitorStatus(command(s, TroubleCodeProtocol.MONITOR_STATUS, TIMEOUT_MS))?.let { m ->
                        // The light came on or the count changed: read the codes now rather than at the next scan.
                        if (m != _troubleCodes.value.monitor) nextScanAt = 0L
                        _troubleCodes.update { it.copy(monitor = m) }
                    }
                }
                if (scanRequested.getAndSet(false) || now >= nextScanAt) {
                    nextScanAt = now + SCAN_EVERY_MS
                    _troubleCodes.update { it.copy(scanning = true) }
                    val found = DtcKind.entries.associateWith { kind ->
                        TroubleCodeProtocol.parseCodes(command(s, kind.mode, CODES_TIMEOUT_MS), kind, can)
                    }
                    _troubleCodes.update {
                        it.copy(codes = TroubleCodeProtocol.merge(found), scannedAt = System.currentTimeMillis(), scanning = false)
                    }
                }
            }
            round++
            delay(if (answered) POLL_MS else NO_CAR_RETRY_MS)
        }
    }

    /** Sends one command and reads up to the ELM327's ">" prompt. */
    private suspend fun command(s: ObdLink, cmd: String, timeoutMs: Long): String {
        s.write("$cmd\r".toByteArray(Charsets.US_ASCII))
        val text = StringBuilder()
        val buffer = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val n = s.read(buffer, READ_POLL_MS)
            if (n > 0) {
                text.append(String(buffer, 0, n, Charsets.US_ASCII))
                if ('>' in text) return text.toString()
            }
        }
        return text.toString()
    }

    private fun closeLink() {
        link?.close()
        link = null
    }

    companion object {
        private val SLOW = listOf(ObdPid.COOLANT, ObdPid.FUEL, ObdPid.INTAKE, ObdPid.LOAD, ObdPid.THROTTLE)
        private const val ODOMETER_EVERY_MS = 60_000L
        private const val TIMEOUT_MS = 2_500L
        private const val RESET_TIMEOUT_MS = 5_000L
        /** Several control modules can answer a code request, some of them slowly. */
        private const val CODES_TIMEOUT_MS = 6_000L
        private const val MONITOR_EVERY_MS = 30_000L
        private const val SCAN_EVERY_MS = 5 * 60_000L
        private const val READ_POLL_MS = 15L
        private const val POLL_MS = 250L
        private const val NO_CAR_RETRY_MS = 5_000L
        private const val MIN_RETRY_MS = 5_000L
        private const val MAX_RETRY_MS = 60_000L

        fun looksLikeObd(name: String): Boolean =
            listOf("obd", "elm", "vgate", "vlink", "veepeak", "obdlink", "konnwei", "carista", "icar")
                .any { name.contains(it, ignoreCase = true) }
    }
}
