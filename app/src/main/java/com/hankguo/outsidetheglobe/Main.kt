package com.hankguo.outsidetheglobe

import com.hankguo.outsidetheglobe.content.GlobeExperience
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

/**
 * Full Space / DefaultStage：作品要落在真实房间里，而不是漂浮在一个 volumetric 窗口里。
 * 容器元数据见 AndroidManifest.xml 的 pico.spatial.stage.*。
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                GlobeExperience()
            }
        }
    }
