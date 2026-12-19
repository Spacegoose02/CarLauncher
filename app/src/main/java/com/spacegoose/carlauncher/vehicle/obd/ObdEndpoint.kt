package com.spacegoose.carlauncher.vehicle.obd

/**
 * How to reach the ELM327 adapter. Saved as one string in the `obdAdapterAddress` setting, so everything that only
 * cares whether an adapter is set up keeps working: a bare Bluetooth address (the original format), "wifi:host:port"
 * or "usb".
 */
sealed class ObdEndpoint {
    /** A paired Bluetooth (classic, SPP) adapter. */
    data class Bluetooth(val address: String) : ObdEndpoint()

    /** A Wi-Fi adapter: the car's own little network, usually 192.168.0.10 port 35000. */
    data class Wifi(val host: String, val port: Int) : ObdEndpoint()

    /** A USB cable adapter (FTDI, CH340, CP210x, PL2303 or CDC chips); the first one plugged in is used. */
    data object Usb : ObdEndpoint()

    fun encode(): String = when (this) {
        is Bluetooth -> address
        is Wifi -> "$WIFI_PREFIX$host:$port"
        Usb -> USB
    }

    /** For settings and the status line. */
    fun describe(): String = when (this) {
        is Bluetooth -> "Bluetooth"
        is Wifi -> "Wi-Fi ($host:$port)"
        Usb -> "USB"
    }

    companion object {
        private const val WIFI_PREFIX = "wifi:"
        private const val USB = "usb"
        const val DEFAULT_WIFI_HOST = "192.168.0.10"
        const val DEFAULT_WIFI_PORT = 35000

        /** The endpoint saved in settings, or null when none is set up (blank) or the text can't be read. */
        fun parse(text: String): ObdEndpoint? {
            val t = text.trim()
            if (t.isEmpty()) return null
            if (t.equals(USB, ignoreCase = true)) return Usb
            if (t.startsWith(WIFI_PREFIX, ignoreCase = true)) {
                val rest = t.substring(WIFI_PREFIX.length)
                val colon = rest.lastIndexOf(':')
                val host = (if (colon < 0) rest else rest.substring(0, colon)).trim()
                val port = if (colon < 0) DEFAULT_WIFI_PORT else rest.substring(colon + 1).trim().toIntOrNull() ?: return null
                if (host.isEmpty() || port !in 1..65535 || host.any { it.isWhitespace() }) return null
                return Wifi(host, port)
            }
            return Bluetooth(t)
        }

        /** "192.168.0.10:35000", "192.168.0.10" or "obd.local:23" typed in settings, as an endpoint; null when unusable. */
        fun wifiFromInput(text: String): Wifi? = parse(WIFI_PREFIX + text.trim()) as? Wifi
    }
}
