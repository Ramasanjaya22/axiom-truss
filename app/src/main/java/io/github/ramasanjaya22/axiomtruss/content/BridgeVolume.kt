package io.github.ramasanjaya22.axiomtruss.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HUD = "hud"
private const val LOAD_BAR = "load-bar"
private const val FAIL_LABELS = 3

private fun failLabel(i: Int) = "fail-$i"

private fun Entity.moveTo(position: Vector3) {
    components[TransformComponent::class.java]?.setPosition(position)
}

@Composable
fun BridgeVolume() {
    var state by remember { mutableStateOf(BridgeState()) }
    var severMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scene = remember { BridgeScene() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shown = state

    SpatialView(
        modifier =
            Modifier.pointerInput(Unit) {
                detectSpatialTapGesture(context, TargetEntity.any()) { tap ->
                    val id = tap.targetEntity?.let(::memberIdOf)
                    if (severMode && id != null) state = state.sever(id)
                }
            },
        initial = { content, attachments ->
            scene.build(state)
            scene.show(state)
            content.addEntity(scene.root)
            attachments.entity(HUD)?.let {
                it.moveTo(Vector3(0f, 0.22f, 0f))
                content.addEntity(it)
            }
            attachments.entity(LOAD_BAR)?.let {
                it.moveTo(Vector3(0f, -0.28f, 0.24f))
                content.addEntity(it)
            }
            repeat(FAIL_LABELS) { i ->
                attachments.entity(failLabel(i))?.let {
                    it.enabled = false
                    content.addEntity(it)
                }
            }
        },
        update = { _, attachments ->
            scene.show(shown)
            repeat(FAIL_LABELS) { i ->
                val label = attachments.entity(failLabel(i)) ?: return@repeat
                val member = shown.report.failed.getOrNull(i)?.let { id -> shown.truss.members.first { it.id == id } }
                label.enabled = member != null
                if (member != null) {
                    val middle = toVolume((shown.truss.node(member.a).pos + shown.truss.node(member.b).pos) * 0.5)
                    label.moveTo(Vector3(middle.x.toFloat(), middle.y.toFloat() + 0.02f, middle.z.toFloat() + 0.02f))
                }
            }
        },
        attachments = {
            AttachmentPanel(id = HUD) {
                Hud(
                    state = state,
                    busy = busy,
                    onReinforce = {
                        val asked = state
                        busy = true
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) { askProxy(asked) }
                            state = state.receive(outcome, asked)
                            busy = false
                        }
                    },
                    onReset = { state = BridgeState() },
                )
            }
            AttachmentPanel(id = LOAD_BAR) {
                LoadBar(
                    loadKn = (state.loadNewton / 1000).toFloat(),
                    severMode = severMode,
                    onLoad = { state = state.copy(loadNewton = it * 1000.0, message = "") },
                    onSeverMode = { severMode = it },
                )
            }
            repeat(FAIL_LABELS) { i ->
                AttachmentPanel(id = failLabel(i)) {
                    state.report.failed.getOrNull(i)?.let { FailLabel(it) }
                }
            }
        },
    )
}
