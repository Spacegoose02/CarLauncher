package com.spacegoose.carlauncher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spacegoose.carlauncher.vehicle.obd.DtcDescriptions
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.Explanation
import com.spacegoose.carlauncher.vehicle.obd.ObdStatus
import com.spacegoose.carlauncher.vehicle.obd.TroubleCode
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport
import java.util.Date

/**
 * Engine trouble codes: whether the check engine light is on, each code with what it means, and a clear button
 * (behind a confirmation, and only with the car stopped). On a wide screen the summary sits on the left and the
 * codes on the right; in split-screen they stack.
 */
@Composable
fun TroubleCodesScreen(
    report: TroubleCodeReport,
    status: ObdStatus,
    carMoving: Boolean,
    onScan: () -> Unit,
    onClear: () -> Unit,
    /** Null when the screen sits inside the car screen, which has its own close button. */
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    explain: CodeExplain? = null,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier
            .fillMaxSize()
            // Swallow taps so nothing behind the screen reacts.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(20.dp)) {
            val wide = maxWidth > 700.dp && maxWidth > maxHeight
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(0.36f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Summary(report, status, onScan, onClose)
                        Spacer(Modifier.weight(1f))
                        ClearButton(report, status, carMoving) { confirmClear = true }
                    }
                    CodeList(report, status, explain, Modifier.weight(0.64f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Summary(report, status, onScan, onClose)
                    CodeList(report, status, explain, Modifier.weight(1f).fillMaxWidth())
                    ClearButton(report, status, carMoving) { confirmClear = true }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear engine codes?") },
            text = {
                Text(
                    "This turns off the check engine light and erases the codes and the snapshot the car saved " +
                        "when they were set. It also resets the emissions readiness checks, so an inspection may " +
                        "fail until you've driven for a few days. If the fault is still there, the light comes back.\n\n" +
                        "Do this with the engine off and the ignition on."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
                ) { Text("Clear codes") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) {
                    Text("Cancel")
                }
            },
        )
    }
}

/** Title, the check engine light, when the codes were read, and the scan and close buttons. */
@Composable
private fun ColumnScope.Summary(report: TroubleCodeReport, status: ObdStatus, onScan: () -> Unit, onClose: (() -> Unit)?) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Engine codes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        FilledTonalIconButton(onClick = onScan, enabled = status == ObdStatus.CONNECTED && !report.scanning,
            modifier = Modifier.size(TouchTarget)) {
            Icon(Icons.Filled.Refresh, "Read the codes again")
        }
        if (onClose != null) {
            Spacer(Modifier.width(12.dp))
            FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget)) {
                Icon(Icons.Filled.Close, "Close")
            }
        }
    }
    val monitor = report.monitor
    val (light, lightColor) = when {
        monitor == null -> "Check engine light: unknown" to MaterialTheme.colorScheme.onSurfaceVariant
        monitor.milOn -> "Check engine light is ON" to Amber
        else -> "Check engine light is off" to OkGreen
    }
    Surface(shape = RoundedCornerShape(16.dp), color = lightColor.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("🔧", fontSize = 26.sp)
            Spacer(Modifier.width(12.dp))
            Text(light, style = MaterialTheme.typography.titleLarge, color = lightColor, fontWeight = FontWeight.SemiBold)
        }
    }
    val line = when {
        status != ObdStatus.CONNECTED -> status.message +
            if (report.scannedAt > 0) ". Showing the last codes read." else ""
        report.clearing -> "Clearing codes..."
        report.scanning -> "Reading codes..."
        report.scannedAt > 0 -> "Read at " + DateFormat.getTimeFormat(context).format(Date(report.scannedAt))
        else -> "Waiting for the car to answer"
    }
    Text(line, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    report.lastClear?.let {
        Text(it.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The codes, most serious list first; or why there aren't any. */
@Composable
private fun CodeList(report: TroubleCodeReport, status: ObdStatus, explain: CodeExplain?, modifier: Modifier) {
    if (report.codes.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            val (text, color) = when {
                report.scannedAt == 0L && (report.scanning || status == ObdStatus.CONNECTED) -> null to Color.Unspecified
                report.scannedAt == 0L -> "Connect to the car to read its codes." to MaterialTheme.colorScheme.onSurfaceVariant
                report.checkEngine ->
                    "The check engine light is on but the engine computer sent no codes. The fault may be in a module " +
                        "this adapter can't read; a shop scanner can." to Amber
                else -> "✓  No trouble codes" to OkGreen
            }
            if (text == null) {
                CircularProgressIndicator()
            } else {
                Text(text, style = MaterialTheme.typography.headlineSmall, color = color, modifier = Modifier.padding(16.dp))
            }
        }
        return
    }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
        items(report.codes, key = { it.code }) { CodeRow(it, explain) }
    }
}

/** Explaining codes with Claude: what has been explained so far, and asking for one. Null when no key is set. */
class CodeExplain(
    val explanations: Map<String, Explanation>,
    val onExplain: (TroubleCode) -> Unit,
    val onRetry: (TroubleCode) -> Unit,
)

@Composable
private fun CodeRow(code: TroubleCode, explain: CodeExplain?) {
    val info = code.info
    Surface(shape = RoundedCornerShape(18.dp), color = glassSurface(), border = glassEdge(), modifier = Modifier.fillMaxWidth()) {
      Column {
        Row(
            Modifier.heightIn(min = TouchTarget).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(118.dp)) {
                Text(code.code, fontSize = 30.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    color = if (info.urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Text(code.kinds.sortedBy { it.ordinal }.joinToString(" · ") { it.label },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (DtcKind.STORED in code.kinds) Amber else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(info.summary, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (info.title != null) {
                    Text(info.system, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (info.urgent) {
                    Text(DtcDescriptions.URGENT_ADVICE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            if (explain != null && explain.explanations[code.code] == null) {
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = { explain.onExplain(code) }, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) {
                    Text("Explain")
                }
            }
        }
        when (val e = explain?.explanations?.get(code.code)) {
            null -> Unit
            Explanation.Loading -> Row(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Asking Claude...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is Explanation.Done -> Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                Text(e.text, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Explained by Claude. It can be wrong, so check with a mechanic before a repair.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            is Explanation.Failed -> Row(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(e.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = { explain?.onRetry?.invoke(code) }) { Text("Try again") }
            }
        }
      }
    }
}

/** Clear codes, which asks first. Off while driving, and while there is nothing to clear or no car to ask. */
@Composable
private fun ClearButton(report: TroubleCodeReport, status: ObdStatus, carMoving: Boolean, onClick: () -> Unit) {
    val connected = status == ObdStatus.CONNECTED
    val something = report.codes.isNotEmpty() || report.checkEngine
    OutlinedButton(
        onClick = onClick,
        enabled = connected && !carMoving && something && !report.clearing,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTarget),
    ) {
        Text(
            when {
                carMoving -> "Stop the car to clear codes"
                report.clearing -> "Clearing..."
                else -> "Clear codes"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

private val Amber = Color(0xFFFFB020)
private val OkGreen = Color(0xFF4CAF50)
