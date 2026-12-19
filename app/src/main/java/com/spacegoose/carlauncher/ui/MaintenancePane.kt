package com.spacegoose.carlauncher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.maintenance.DueLevel
import com.spacegoose.carlauncher.vehicle.maintenance.DueStatus
import com.spacegoose.carlauncher.vehicle.maintenance.Maintenance
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceItem
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceState
import java.util.Date
import java.util.Locale
import java.util.UUID

/** What the maintenance screen can change. */
class MaintenanceActions(
    val markDone: (String) -> Unit,
    val save: (MaintenanceItem) -> Unit,
    val remove: (String) -> Unit,
    val setOdometer: (Double) -> Unit,
)

/**
 * The maintenance schedule: the odometer it counts from, then each item with how close it is to due, a button to
 * record it done today, and a tap to edit it (interval, when it was last done) or remove it.
 */
@Composable
fun MaintenancePane(state: MaintenanceState, unit: SpeedUnit, actions: MaintenanceActions, modifier: Modifier = Modifier) {
    val imperial = unit == SpeedUnit.MPH
    val now = System.currentTimeMillis()
    val statuses = remember(state, now / 60_000) { Maintenance.statuses(state, now) }
    var editing by remember { mutableStateOf<MaintenanceItem?>(null) }
    var odometerOpen by remember { mutableStateOf(false) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Odometer", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    distance(state.odometerKm, imperial) + if (state.odometerSet) "" else "  (counted by the launcher)",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            FilledTonalButton(onClick = { odometerOpen = true }, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) {
                Text(if (state.odometerSet) "Correct" else "Enter odometer")
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = { editing = MaintenanceItem(id = "", name = "", everyKm = null, everyDays = null) },
                modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
            ) { Text("Add") }
        }
        if (!state.odometerSet) {
            Text(
                "Enter the odometer from your dashboard so distances match the car. Cars that report it over OBD-II fill it in by themselves.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            items(statuses, key = { it.item.id }) { s ->
                ItemRow(s, imperial, onDone = { actions.markDone(s.item.id) }, onEdit = { editing = s.item })
            }
        }
    }

    editing?.let { item ->
        EditItemDialog(
            item = item,
            odometerKm = state.odometerKm,
            imperial = imperial,
            onSave = {
                actions.save(it)
                editing = null
            },
            onRemove = if (item.id.isEmpty()) null else ({
                actions.remove(item.id)
                editing = null
            }),
            onDismiss = { editing = null },
        )
    }
    if (odometerOpen) {
        NumberDialog(
            title = "Odometer",
            label = if (imperial) "Miles on the dashboard" else "Kilometres on the dashboard",
            initial = if (state.odometerSet) Math.round(toUnit(state.odometerKm, imperial)).toString() else "",
            onSave = { v ->
                actions.setOdometer(fromUnit(v, imperial))
                odometerOpen = false
            },
            onDismiss = { odometerOpen = false },
        )
    }
}

@Composable
private fun ItemRow(s: DueStatus, imperial: Boolean, onDone: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val color = levelColor(s)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = glassSurface(),
        border = glassEdge(),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit),
    ) {
        Row(Modifier.heightIn(min = TouchTarget).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.item.emoji, fontSize = 28.sp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.item.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val label = when (s.level) {
                    DueLevel.DUE -> "Due · "
                    DueLevel.SOON -> "Soon · "
                    DueLevel.OK -> ""
                }
                Text(
                    label + Maintenance.describe(s, imperial),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (s.level == DueLevel.OK) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (s.level == DueLevel.OK) MaterialTheme.colorScheme.onSurfaceVariant else color,
                )
                val last = s.item.doneAtMillis?.let { "Last done " + DateFormat.getMediumDateFormat(context).format(Date(it)) }
                Text(
                    listOfNotNull(every(s.item, imperial), last).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (s.recorded) {
                    Spacer(Modifier.padding(top = 6.dp))
                    LinearProgressIndicator(
                        progress = { s.progress.coerceIn(0f, 1f) },
                        color = color,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            OutlinedButton(onClick = onDone, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("Done today") }
        }
    }
}

@Composable
internal fun levelColor(s: DueStatus): Color = when (s.level) {
    DueLevel.DUE -> MaterialTheme.colorScheme.error
    DueLevel.SOON -> Color(0xFFFFB020)
    DueLevel.OK -> MaterialTheme.colorScheme.primary
}

/** Adds or edits one item: name, how often by distance and by months, and when it was last done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditItemDialog(
    item: MaintenanceItem,
    odometerKm: Double,
    imperial: Boolean,
    onSave: (MaintenanceItem) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(item.name) }
    var everyDistance by remember { mutableStateOf(item.everyKm?.let { Math.round(toUnit(it, imperial)).toString() } ?: "") }
    var everyMonths by remember { mutableStateOf(item.everyDays?.let { Math.round(it / 30.4).toString() } ?: "") }
    var doneAt by remember { mutableStateOf(item.doneAtMillis) }
    var doneOdometer by remember { mutableStateOf(item.doneAtKm?.let { Math.round(toUnit(it, imperial)).toString() } ?: "") }
    var picking by remember { mutableStateOf(false) }
    val unitName = if (imperial) "miles" else "km"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item.id.isEmpty()) "Add maintenance" else item.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    everyDistance, { everyDistance = it.filter(Char::isDigit) },
                    label = { Text("Every ($unitName, blank for none)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    everyMonths, { everyMonths = it.filter(Char::isDigit) },
                    label = { Text("Every (months, blank for none)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.padding(top = 8.dp))
                Text("Last done", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        doneAt?.let { DateFormat.getMediumDateFormat(context).format(Date(it)) } ?: "Not recorded",
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { picking = true }) { Text("Pick date") }
                }
                OutlinedTextField(
                    doneOdometer, { doneOdometer = it.filter(Char::isDigit) },
                    label = { Text("Odometer then ($unitName)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    doneAt = System.currentTimeMillis()
                    doneOdometer = Math.round(toUnit(odometerKm, imperial)).toString()
                }) { Text("Set to today") }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        item.copy(
                            id = item.id.ifEmpty { UUID.randomUUID().toString() },
                            name = name.trim(),
                            emoji = if (item.id.isEmpty()) "🔧" else item.emoji,
                            everyKm = everyDistance.toDoubleOrNull()?.takeIf { it > 0 }?.let { fromUnit(it, imperial) },
                            everyDays = everyMonths.toIntOrNull()?.takeIf { it > 0 }?.let { Math.round(it * 30.4).toInt() },
                            doneAtMillis = doneAt,
                            doneAtKm = doneOdometer.toDoubleOrNull()?.let { fromUnit(it, imperial) },
                        )
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onRemove != null) {
                    TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )

    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = doneAt ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    doneAt = picker.selectedDateMillis ?: doneAt
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(picker) }
    }
}

@Composable
internal fun NumberDialog(title: String, label: String, initial: String, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(label) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.toDoubleOrNull() != null, onClick = { text.toDoubleOrNull()?.let(onSave) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun every(item: MaintenanceItem, imperial: Boolean): String? {
    val parts = listOfNotNull(
        item.everyKm?.let { distance(it, imperial) },
        item.everyDays?.let { d -> if (d % 365 == 0) "${d / 365} yr" else "${Math.round(d / 30.4)} mo" },
    )
    return if (parts.isEmpty()) null else "Every " + parts.joinToString(" or ")
}

internal fun toUnit(km: Double, imperial: Boolean) = if (imperial) km / Maintenance.KM_PER_MILE else km
internal fun fromUnit(v: Double, imperial: Boolean) = if (imperial) v * Maintenance.KM_PER_MILE else v

internal fun distance(km: Double, imperial: Boolean): String =
    String.format(Locale.getDefault(), "%,d %s", Math.round(toUnit(km, imperial)), if (imperial) "mi" else "km")
