package io.github.ramasanjaya22.axiomtruss

import com.pico.spatial.ui.design.PicoTheme
import io.github.ramasanjaya22.axiomtruss.content.BridgeVolume
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme { BridgeVolume() }
        }
    }
