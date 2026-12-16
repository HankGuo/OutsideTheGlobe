package com.hankguo.outsidetheglobe.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.hankguo.outsidetheglobe.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
