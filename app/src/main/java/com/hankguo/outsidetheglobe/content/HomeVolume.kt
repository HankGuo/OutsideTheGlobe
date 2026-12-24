package com.hankguo.outsidetheglobe.content

import androidx.compose.runtime.Composable

/**
 * 兼容旧入口；实际游戏入口是 Main.kt → GlobeExperience()。
 */
@Deprecated("Use GlobeExperience()", ReplaceWith("GlobeExperience()"))
@Composable
fun HomeVolume() = GlobeExperience()
