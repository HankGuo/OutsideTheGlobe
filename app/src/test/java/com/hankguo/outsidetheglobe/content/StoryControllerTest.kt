package com.hankguo.outsidetheglobe.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryControllerTest {
    @Test
    fun automaticLoopUsesTheSameTimelineAtDifferentRefreshRates() {
        for (hz in listOf(30, 60, 72, 90, 120)) {
            val story = StoryController()
            val entered = mutableListOf<Act>()
            repeat((206 * hz + 9) / 10) {
                story.advanceSmooth(1f / hz) { entered += it }
                if (story.act == Act.REVEAL) assertEquals(1f, story.overflowMix, 0f)
            }
            assertEquals(listOf(Act.IDLE, Act.SHAKE, Act.OVERFLOW, Act.REVEAL, Act.IDLE), entered)
            repeat(2 * hz) { story.advanceSmooth(1f / hz) }
            assertEquals(0f, story.revealMix, 0f)
            assertEquals(0f, story.overflowMix, 0f)
        }
    }

    @Test
    fun droppingUpdatesOnEveryFrameEvenWithAutomaticModeOff() {
        val story = StoryController()
        story.toggleAutoShowcase()
        repeat(132) {
            val last = story.arrival
            story.advanceSmooth(1f / 60)
            assertTrue(story.arrival > last)
        }
        repeat(360) { story.advanceSmooth(1f / 60) }
        assertEquals(1f, story.arrival, 0f)
        assertEquals(Act.IDLE, story.act)
    }

    @Test
    fun manuallyTriggeredShakeStartsAtRestAndOnlyAdvancesOnce() {
        val story = StoryController()
        repeat(200) { story.advanceSmooth(1f / 60) }
        story.advanceManually()
        assertEquals(0f, story.shakeAngle, 0f)
        repeat(6) { story.advanceSmooth(1f / 60) }
        assertTrue(story.shakeAngle > 0f)
        repeat(590) { story.advanceSmooth(1f / 60) }
        assertEquals(0f, story.shakeAngle, 0f)
        assertEquals(Act.OVERFLOW, story.act)
        assertEquals(1f, story.overflowMix, 0f)
    }

    @Test
    fun interruptedGrowthReversesContinuouslyAndCanRestart() {
        val story = StoryController()
        story.advanceManually()
        story.advanceManually()
        repeat(78) { story.advanceSmooth(1f / 60) }
        assertEquals(0.5f, story.overflowMix, 0.001f)
        story.advanceManually()
        story.advanceManually()
        story.advanceSmooth(1f / 60)
        assertTrue(story.overflowMix in 0.48f..0.5f)
        story.advanceManually()
        story.advanceManually()
        story.advanceSmooth(1f / 60)
        assertTrue(story.overflowMix in 0.49f..0.51f)
    }

    @Test
    fun resumingAfterLongPauseDoesNotSkipActsOrConsumeImpulse() {
        val story = StoryController()
        story.advanceSmooth(12f)
        assertEquals(Act.PLACING, story.act)
        story.triggerShakeBurst()
        story.triggerLanternFlare()
        story.advanceSmooth(7f)
        assertEquals(Act.SHAKE, story.act)
        assertEquals(2.35f, story.shakeImpulseSec, 0.0001f)
        assertEquals(1.75f, story.lanternFlareSec, 0.0001f)
    }
}
