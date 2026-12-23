package com.spacegoose.carlauncher.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.vehicle.obd.ObdEndpoint
import com.spacegoose.carlauncher.vehicle.obd.PairedDevice

/** What the car settings need from the dashboard beyond the settings themselves. */
class CarSettingsHooks(
    val onSetEndpoint: (ObdEndpoint?) -> Unit = {},
    val onRequestUsbPermission: () -> Unit = {},
    val usbAdapterPresent: () -> Boolean = { false },
    val onPickCarPhoto: (Uri, Boolean) -> Unit = { _, _ -> },
    val onClearCarPhoto: () -> Unit = {},
    val hasCarPhoto: Boolean = false,
    val onOpenMaintenance: () -> Unit = {},
)

private enum class Connection(val label: String) { BLUETOOTH("Bluetooth"), WIFI("Wi-Fi"), USB("USB cable") }

/**
 * Settings for the car: how to reach the OBD-II adapter (Bluetooth, Wi-Fi or USB), spoken alerts, the tank size,
 * the car's name and photo for the My car card, and the optional Claude key for the voice assistant and explaining trouble codes.
 */
@Composable
internal fun CarSettingsSection(
    settings: LauncherSettings,
    onChange: ((LauncherSettings) -> LauncherSettings) -> Unit,
    resumes: Int,
    pairedObdDevices: () -> List<PairedDevice>,
    onSetObdAdapter: (PairedDevice?) -> Unit,
    onOpenTroubleCodes: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    hooks: CarSettingsHooks,
) {
    val context = LocalContext.current
    val endpoint = ObdEndpoint.parse(settings.obdAdapterAddress)
    var connection by remember(endpoint == null) {
        mutableStateOf(
            when (endpoint) {
                is ObdEndpoint.Wifi -> Connection.WIFI
                ObdEndpoint.Usb -> Connection.USB
                else -> Connection.BLUETOOTH
            }
        )
    }

    Section("Car data (OBD-II)")
    Hint("Rpm, coolant, fuel, battery, live graphs and engine trouble codes from an ELM327 adapter: Bluetooth, Wi-Fi or a USB cable.")
    Choice("Adapter connects by", Connection.entries, connection, { it.label }) { c ->
        connection = c
        when (c) {
            // Bluetooth needs a device picked below; switching away from another kind clears it until then.
            Connection.BLUETOOTH -> if (endpoint !is ObdEndpoint.Bluetooth) hooks.onSetEndpoint(null)
            Connection.WIFI -> if (endpoint !is ObdEndpoint.Wifi) {
                hooks.onSetEndpoint(ObdEndpoint.Wifi(ObdEndpoint.DEFAULT_WIFI_HOST, ObdEndpoint.DEFAULT_WIFI_PORT))
            }
            Connection.USB -> hooks.onSetEndpoint(ObdEndpoint.Usb)
        }
    }
    when (connection) {
        Connection.BLUETOOTH -> {
            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) {
                Action("Allow Bluetooth to find the adapter", onRequestBluetoothPermission)
            } else {
                val devices = remember(resumes) { pairedObdDevices() }
                val current = devices.firstOrNull { it.address == settings.obdAdapterAddress }
                    ?: (endpoint as? ObdEndpoint.Bluetooth)?.let { PairedDevice(settings.obdAdapterName.ifEmpty { it.address }, it.address) }
                val options = listOf<PairedDevice?>(null) + (devices + listOfNotNull(current)).distinctBy { it.address }
                Choice("Adapter", options, current, { it?.name ?: "None" }) { v -> onSetObdAdapter(v) }
                if (devices.isEmpty()) Hint("No paired Bluetooth devices found. Pair the adapter in Bluetooth settings first.")
            }
            Action("Open Bluetooth settings") {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Connection.WIFI -> {
            val wifi = endpoint as? ObdEndpoint.Wifi
            Hint(
                "Join the adapter's Wi-Fi network (often called WiFi_OBDII or V-LINK) in Android's Wi-Fi settings. " +
                    "Most adapters are at 192.168.0.10, port 35000."
            )
            SavedField("Adapter address (host:port)", wifi?.let { "${it.host}:${it.port}" } ?: "", KeyboardType.Uri) { text ->
                ObdEndpoint.wifiFromInput(text)?.let(hooks.onSetEndpoint)
            }
            Action("Open Wi-Fi settings") {
                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Connection.USB -> {
            val present = remember(resumes) { hooks.usbAdapterPresent() }
            Hint(
                if (present) "A USB adapter is plugged in. Android asks once whether the launcher may use it."
                else "Plug the adapter into the head unit's USB port. FTDI, CH340, CP210x and PL2303 cables work."
            )
            if (present) Action("Allow the launcher to use the USB adapter", hooks.onRequestUsbPermission)
        }
    }
    if (endpoint != null) {
        Action("Show engine trouble codes", onOpenTroubleCodes)
        Toggle("Speak car alerts", settings.obdSpokenAlerts) { v -> onChange { it.copy(obdSpokenAlerts = v) } }
        Hint("Says when the engine overheats, the battery isn't charging or is running low, fuel is low, or the check engine light comes on.")
    }
    Stepper(
        label = "Fuel tank size",
        value = if (settings.fuelTankLitres == 0) "Not set" else "${settings.fuelTankLitres} L",
        onSmaller = { onChange { it.copy(fuelTankLitres = (it.fuelTankLitres - 5).coerceAtLeast(0)) } },
        onBigger = { onChange { it.copy(fuelTankLitres = (it.fuelTankLitres + 5).coerceAtMost(150)) } },
    )
    Hint("With the tank size and an adapter that reports the fuel level, the Trip card shows fuel economy.")

    Section("My car")
    SavedField("Year, make and model (e.g. 2019 Mazda 3)", settings.carName, KeyboardType.Text) { v ->
        onChange { it.copy(carName = v) }
    }
    var removeBackground by remember { mutableStateOf(true) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) hooks.onPickCarPhoto(uri, removeBackground)
    }
    Toggle("Remove the photo's background", removeBackground) { removeBackground = it }
    Row {
        Action(if (hooks.hasCarPhoto) "Change the car photo" else "Pick a photo of your car") {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (hooks.hasCarPhoto) {
            Text("  ")
            Action("Remove photo", hooks.onClearCarPhoto)
        }
    }
    Hint("A side-on photo works best. The background is cut out on this device; nothing is uploaded.")
    Action("Maintenance schedule", hooks.onOpenMaintenance)

    Section("Claude")
    Hint(
        "Optional. With your own Claude API key (from console.anthropic.com), you can talk to Claude with the mic button, and " +
            "the engine codes screen gets an Explain button. Both are billed to your key, which stays on this device."
    )
    KeyField(settings.aiApiKey) { v -> onChange { it.copy(aiApiKey = v) } }
    if (settings.aiApiKey.isNotBlank()) {
        Toggle("The mic button talks to Claude", settings.claudeVoice) { v -> onChange { it.copy(claudeVoice = v) } }
        Hint(
            "Ask for directions, music, calls or apps, or about the car. It asks before it calls, replies to a message, clears " +
                "codes or records maintenance. Turned off, the mic opens this device's own assistant."
        )
        Hint(
            "What you say is sent to Claude with the car's name, readings, codes, mileage and maintenance, the song, directions, " +
                "weather, scores and who messages are from, plus any places, contacts or apps found for you. Your GPS position, " +
                "what messages say and the rest of your contacts aren't, though the weather's place name shows the area. Explaining a code sends only the code, its description, the " +
                "light's state and the car's name."
        )
    }
}

/** A secret, shown as dots, saved on Done or Save. */
@Composable
private fun KeyField(saved: String, onSave: (String) -> Unit) {
    var text by remember(saved) { mutableStateOf(saved) }
    val focus = LocalFocusManager.current
    val save = {
        focus.clearFocus()
        onSave(text.trim())
    }
    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Claude API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        Row {
            if (text.trim() != saved) Action("Save") { save() }
            if (saved.isNotEmpty()) {
                Text("  ")
                Action("Remove key") {
                    text = ""
                    onSave("")
                }
            }
        }
    }
}
