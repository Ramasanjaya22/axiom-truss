package io.github.ramasanjaya22.axiomtruss.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import io.github.ramasanjaya22.axiomtruss.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
