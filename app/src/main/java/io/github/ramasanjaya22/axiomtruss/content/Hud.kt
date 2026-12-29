package io.github.ramasanjaya22.axiomtruss.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text
import java.util.Locale

private val PANEL = Color(0xF214161A)
private val TEXT = Color(0xFFE6E8EB)
private val ALERT = Color(0xFFF0451F)
private val OK = Color(0xFF9BD18B)

private fun Modifier.panel() = background(PANEL, RoundedCornerShape(20.dp)).padding(20.dp)

@Composable
fun Hud(state: BridgeState, busy: Boolean, onReinforce: () -> Unit, onReset: () -> Unit) {
    val report = state.report
    val safe = !report.collapsed && report.safetyFactor >= 1.5
    Column(Modifier.width(420.dp).panel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Load ${(state.loadNewton / 1000).toInt()} kN", color = TEXT, fontSize = 20.sp)
        Text(
            text =
                if (report.collapsed) "COLLAPSED"
                else "Safety factor %.2f".format(Locale.ROOT, report.safetyFactor),
            color = if (safe) OK else ALERT,
            fontSize = 28.sp,
        )
        val failed = report.failed
        Text(
            text = if (failed.isEmpty()) "No member over capacity" else "Over capacity: ${failed.joinToString()}",
            color = if (failed.isEmpty()) TEXT else ALERT,
            fontSize = 16.sp,
        )
        if (state.message.isNotEmpty()) Text(state.message, color = TEXT, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onReinforce, enabled = !busy) {
                Text(if (busy) "Asking..." else "Reinforce")
            }
            Button(onClick = onReset) { Text("Reset") }
        }
    }
}

@Composable
fun LoadBar(
    loadKn: Float,
    severMode: Boolean,
    onLoad: (Float) -> Unit,
    onSeverMode: (Boolean) -> Unit,
) {
    Row(
        Modifier.width(640.dp).panel(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Load", color = TEXT)
        Slider(value = loadKn, onValueChange = onLoad, valueRange = 50f..800f, modifier = Modifier.width(360.dp))
        Button(onClick = { onSeverMode(!severMode) }) {
            Text(if (severMode) "Sever: ON" else "Sever: off", color = if (severMode) ALERT else TEXT)
        }
    }
}

@Composable
fun FailLabel(memberId: Int) {
    Text("#$memberId", Modifier.background(ALERT, RoundedCornerShape(8.dp)).padding(8.dp), color = Color.White)
}
