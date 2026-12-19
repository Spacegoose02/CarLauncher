package com.spacegoose.carlauncher.vehicle.obd

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.coroutines.delay

/** An open connection to an ELM327 adapter, whatever carries it. */
interface ObdLink {
    fun write(bytes: ByteArray)

    /** Whatever arrives within about [waitMs] (0 or more bytes), without blocking much longer. Throws when the link is gone. */
    suspend fun read(buffer: ByteArray, waitMs: Long): Int

    fun close()
}

/** The adapter can't be used until the person does something; [status] says what. */
class ObdNeedsUserException(val status: ObdStatus) : IOException(status.message)

/** Classic Bluetooth serial (SPP). */
internal class BluetoothLink private constructor(private val socket: BluetoothSocket) : ObdLink {
    private val input = socket.inputStream
    private val output = socket.outputStream

    override fun write(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override suspend fun read(buffer: ByteArray, waitMs: Long): Int {
        // available() rather than a blocking read, so a silent adapter can't hang the loop.
        if (input.available() > 0) {
            val n = input.read(buffer)
            if (n < 0) throw IOException("closed")
            return n
        }
        delay(waitMs)
        return 0
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        @SuppressLint("MissingPermission")
        fun open(adapter: BluetoothAdapter, address: String): BluetoothLink {
            val device = adapter.getRemoteDevice(address)
            try {
                adapter.cancelDiscovery() // discovery slows the connection down a lot
            } catch (e: SecurityException) {
                // Android 12+ wants BLUETOOTH_SCAN for this; carry on without it
            }
            val secure = device.createRfcommSocketToServiceRecord(SPP)
            val socket = try {
                secure.connect()
                secure
            } catch (e: IOException) {
                runCatching { secure.close() }
                // Many cheap adapters only accept an insecure connection.
                device.createInsecureRfcommSocketToServiceRecord(SPP).also { it.connect() }
            }
            return BluetoothLink(socket)
        }
    }
}

/**
 * A Wi-Fi adapter over TCP. The adapter's network has no internet, so Android would rather send traffic over mobile
 * data; the socket is made on the Wi-Fi network itself so it reaches the adapter anyway.
 */
internal class WifiLink private constructor(private val socket: Socket) : ObdLink {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override fun write(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override suspend fun read(buffer: ByteArray, waitMs: Long): Int {
        if (input.available() > 0) {
            val n = input.read(buffer)
            if (n < 0) throw IOException("closed")
            return n
        }
        // A short blocking read notices a closed connection, which available() never reports.
        socket.soTimeout = waitMs.toInt().coerceAtLeast(1)
        return try {
            val n = input.read(buffer)
            if (n < 0) throw IOException("closed")
            n
        } catch (e: SocketTimeoutException) {
            0
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5_000

        fun open(context: Context, host: String, port: Int): WifiLink {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val wifi = cm?.allNetworks?.firstOrNull { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } ?: throw ObdNeedsUserException(ObdStatus.WIFI_NOT_JOINED)
            val socket = wifi.socketFactory.createSocket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
            return WifiLink(socket)
        }
    }
}

/** A USB cable adapter, through usb-serial-for-android's drivers for the usual chips. */
internal class UsbLink private constructor(private val port: UsbSerialPort) : ObdLink {
    override fun write(bytes: ByteArray) = port.write(bytes, WRITE_TIMEOUT_MS)

    override suspend fun read(buffer: ByteArray, waitMs: Long): Int {
        val n = port.read(buffer, waitMs.toInt().coerceAtLeast(1))
        if (n == 0) delay(1) // a chance to be cancelled
        return n
    }

    override fun close() {
        runCatching { port.close() }
    }

    companion object {
        private const val WRITE_TIMEOUT_MS = 1_000
        /** What ELM327 USB cables ship at. */
        private const val BAUD_RATE = 38_400
        const val ACTION_USB_PERMISSION = "com.spacegoose.carlauncher.USB_PERMISSION"

        /** The first plugged-in USB serial device, or null. */
        fun findDriver(context: Context): UsbSerialDriver? {
            val manager = context.getSystemService(UsbManager::class.java) ?: return null
            return UsbSerialProber.getDefaultProber().findAllDrivers(manager).firstOrNull()
        }

        fun hasPermission(context: Context, driver: UsbSerialDriver): Boolean =
            context.getSystemService(UsbManager::class.java)?.hasPermission(driver.device) == true

        /** Shows Android's "allow access to this USB device" prompt. */
        fun requestPermission(context: Context) {
            val driver = findDriver(context) ?: return
            val manager = context.getSystemService(UsbManager::class.java) ?: return
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val intent = PendingIntent.getBroadcast(
                context, 0, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), flags,
            )
            manager.requestPermission(driver.device, intent)
        }

        /** Opens the adapter, or throws [ObdNeedsUserException] when it isn't plugged in or allowed yet. */
        fun open(context: Context): UsbLink {
            val manager = context.getSystemService(UsbManager::class.java) ?: throw ObdNeedsUserException(ObdStatus.USB_NOT_FOUND)
            val driver = findDriver(context) ?: throw ObdNeedsUserException(ObdStatus.USB_NOT_FOUND)
            if (!manager.hasPermission(driver.device)) throw ObdNeedsUserException(ObdStatus.USB_NEEDS_PERMISSION)
            val connection = manager.openDevice(driver.device) ?: throw ObdNeedsUserException(ObdStatus.USB_NEEDS_PERMISSION)
            val port = driver.ports.firstOrNull() ?: run {
                connection.close()
                throw ObdNeedsUserException(ObdStatus.USB_NOT_FOUND)
            }
            try {
                port.open(connection)
                port.setParameters(BAUD_RATE, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                runCatching {
                    port.setDTR(true)
                    port.setRTS(true)
                }
            } catch (e: IOException) {
                runCatching { port.close() }
                throw e
            }
            return UsbLink(port)
        }
    }
}
