package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.system.QuickState

/**
 * Quick controls, dropped down over the dashboard: volume and brightness sliders big enough to drag with a
 * thumb, and tiles for Wi-Fi, Bluetooth and the hotspot.
 */
@Composable
fun QuickControlsPanel(
    state: QuickState,
    onVolume: (Float) -> Unit,
    onBrightness: (Float) -> Unit,
    onAllowSystemBrightness: () -> Unit,
    onWifi: () -> Unit,
    onBluetooth: () -> Unit,
    onHotspot: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            Modifier
                .padding(16.dp)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quick controls", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget)) {
                        Icon(Icons.Filled.Close, "Close", Modifier.size(TouchTarget * 0.45f))
                    }
                }
                SliderRow(Icons.AutoMirrored.Filled.VolumeUp, "Volume", state.volume, onVolume)
                SliderRow(Icons.Filled.BrightnessMedium, "Brightness", state.brightness, onBrightness)
                if (!state.systemBrightness) {
                    TextButton(onClick = onAllowSystemBrightness) {
                        Text("Brightness only dims the launcher. Allow it to change the whole screen")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(
                        if (state.wifiOn) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                        "Wi-Fi",
                        when {
                            state.wifiConnected -> "Connected"
                            state.wifiOn -> "On"
                            else -> "Off"
                        },
                        state.wifiOn,
                        onWifi,
                        Modifier.weight(1f),
                    )
                    Tile(
                        if (state.bluetoothOn) Icons.Filled.Bluetooth else Icons.Filled.BluetoothDisabled,
                        "Bluetooth",
                        if (state.bluetoothOn) "On" else "Off",
                        state.bluetoothOn,
                        onBluetooth,
                        Modifier.weight(1f),
                    )
                    Tile(Icons.Filled.WifiTethering, "Hotspot", "Settings", false, onHotspot, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SliderRow(icon: ImageVector, label: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = TouchTarget), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Slider(value = value, onValueChange = onChange, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text("${Math.round(value * 100)}%", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(56.dp))
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, status: String, on: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        modifier.heightIn(min = TouchTarget * 1.3f).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(30.dp), tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
