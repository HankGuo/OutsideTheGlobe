package com.hankguo.outsidetheglobe.content

import androidx.compose.runtime.Composable

/**
 * 兼容别名：V1.0 的自动循环演示已由 [GlobeExperience]（V2.0 可交互产品）取代。
 * 保留此转发仅为避免旧入口引用失效；实际应用入口是 Main.kt → GlobeExperience()。
 */
@Deprecated("Use GlobeExperience()", ReplaceWith("GlobeExperience()"))
@Composable
fun HomeVolume() = GlobeExperience()
