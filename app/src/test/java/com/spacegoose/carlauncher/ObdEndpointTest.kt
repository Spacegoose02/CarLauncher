package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.vehicle.obd.ObdEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObdEndpointTest {
    @Test fun aBareAddressIsBluetoothAsBefore() {
        assertEquals(ObdEndpoint.Bluetooth("00:1D:A5:68:98:8B"), ObdEndpoint.parse("00:1D:A5:68:98:8B"))
    }

    @Test fun blankIsNotSetUp() {
        assertNull(ObdEndpoint.parse(""))
        assertNull(ObdEndpoint.parse("  "))
    }

    @Test fun wifiAndUsbRoundTrip() {
        val wifi = ObdEndpoint.Wifi("192.168.0.10", 35000)
        assertEquals(wifi, ObdEndpoint.parse(wifi.encode()))
        assertEquals(ObdEndpoint.Usb, ObdEndpoint.parse(ObdEndpoint.Usb.encode()))
    }

    @Test fun typedWifiAddresses() {
        assertEquals(ObdEndpoint.Wifi("192.168.0.10", 35000), ObdEndpoint.wifiFromInput("192.168.0.10"))
        assertEquals(ObdEndpoint.Wifi("192.168.4.1", 23), ObdEndpoint.wifiFromInput(" 192.168.4.1:23 "))
        assertNull(ObdEndpoint.wifiFromInput("192.168.0.10:99999"))
        assertNull(ObdEndpoint.wifiFromInput("192.168.0.10:abc"))
        assertNull(ObdEndpoint.wifiFromInput(""))
    }
}
