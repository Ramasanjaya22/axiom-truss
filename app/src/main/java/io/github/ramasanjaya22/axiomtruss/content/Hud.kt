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
import io.github.ramasanjaya22.axiomtruss.render.AMBER
import io.github.ramasanjaya22.axiomtruss.render.Rgb
import io.github.ramasanjaya22.axiomtruss.render.VERMILION
import java.util.Locale

private val PANEL = Color(0xF214161A)
private val TEXT = Color(0xFFE6E8EB)
private val DIM = Color(0xFF8C9199)

private fun Rgb.color() = Color(r, g, b)

private val WARN = AMBER.color()
private val ALERT = VERMILION.color()

private const val LISTED = 8

private fun shortList(ids: List<Int>) =
    ids.take(LISTED).joinToString { "#$it" } +
        if (ids.size > LISTED) " and ${ids.size - LISTED} more" else ""

private fun Modifier.panel() = background(PANEL, RoundedCornerShape(20.dp)).padding(20.dp)

@Composable
fun Hud(
    state: BridgeState,
    severMode: Boolean,
    busy: Boolean,
    onReinforce: () -> Unit,
    onReset: () -> Unit,
) {
    val report = state.report
    val factor = "%.2f".format(Locale.ROOT, report.safetyFactor)
    val (headline, colour) =
        when (state.status) {
            Status.STABLE -> "Stable: safety factor $factor" to TEXT
            Status.AT_RISK -> "At risk: safety factor $factor" to WARN
            Status.OVERLOADED -> "Overloaded: safety factor $factor" to ALERT
            Status.COLLAPSED -> "COLLAPSED" to ALERT
        }
    val failed = report.failed
    Column(Modifier.width(420.dp).panel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.hint(severMode, busy), color = if (busy) WARN else TEXT, fontSize = 16.sp)
        Text("Load ${(state.loadNewton / 1000).toInt()} kN", color = DIM, fontSize = 16.sp)
        Text(headline, color = colour, fontSize = 26.sp)
        Text(
            text =
                when {
                    report.collapsed -> "The bridge is a mechanism and cannot carry the load."
                    failed.isEmpty() -> "No member over capacity"
                    else -> "Over capacity: ${shortList(failed)}"
                },
            color = if (report.collapsed || failed.isNotEmpty()) ALERT else DIM,
            fontSize = 16.sp,
        )
        val cuts = state.openCuts
        if (cuts.isNotEmpty()) Text("Cut: ${shortList(cuts.map { it.id })}", color = DIM, fontSize = 16.sp)
        if (state.message.isNotEmpty()) {
            val prefix =
                when (state.tone) {
                    Tone.INFO -> ""
                    Tone.SUCCESS -> "SUCCESS. "
                    Tone.FAILURE -> "FAILED. "
                }
            Text(prefix + state.message, color = if (state.tone == Tone.FAILURE) ALERT else TEXT, fontSize = 14.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onReinforce, enabled = !busy && state.needsReinforcement) {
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

/** Marks the gap a severed member left. */
@Composable
fun CutLabel(memberId: Int) {
    Text("cut #$memberId", Modifier.background(PANEL, RoundedCornerShape(8.dp)).padding(8.dp), color = WARN)
}
