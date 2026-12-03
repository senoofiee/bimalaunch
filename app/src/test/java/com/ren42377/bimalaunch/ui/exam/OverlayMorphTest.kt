package com.ren42377.bimalaunch.ui.exam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMorphTest {
    @Test
    fun panelEntriesIncludeAutoAndExcludeCopyPanel() {
        assertEquals(
            listOf(Panel.Bubble, Panel.Menu, Panel.Chat, Panel.Google, Panel.ChatGpt, Panel.Auto),
            Panel.entries
        )
        assertFalse("Copy" in Panel.entries.map { it.name })
    }

    @Test
    fun tuckedIdleBubbleAlphaDropsToHalf() {
        assertEquals(1f, bubbleAlphaForIdle(idle = false), 0f)
        assertEquals(0.5f, bubbleAlphaForIdle(idle = true), 0f)
        assertEquals(0.5f, BUBBLE_IDLE_ALPHA, 0f)
    }

    @Test
    fun lerpKeepsStationaryEdgesExactAcrossSubpixelSteps() {
        val start = ScreenBounds(900f, 1620f, 1080f, 1800f)
        val end = ScreenBounds(900f, 1308f, 1080f, 1800f)

        for (step in 0..100) {
            val t = step / 100f
            val current = start.lerpTo(end, t)
            assertEquals(900f, current.left, 0f)
            assertEquals(1080f, current.right, 0f)
            assertEquals(1800f, current.bottom, 0f)
        }
    }

    @Test
    fun panelMorphSequencesOutgoingAndIncomingWithoutOverlapAtFullOpacity() {
        val menu = ScreenBounds(900f, 500f, 1080f, 992f)
        val chat = ScreenBounds(60f, 300f, 1020f, 1800f)
        val morph = StageMorph(
            transitionId = 1L,
            fromPanel = Panel.Menu,
            toPanel = Panel.Chat,
            start = menu,
            end = chat,
            startRadiusDp = 20f,
            endRadiusDp = 24f,
            startAlpha = 1f,
            endAlpha = 1f,
            animate = true
        )
        assertFalse(morph.isSamePanel)

        val atStart = morph.evaluate(0f, fadeSplit = 0.4f) { it }
        assertEquals(menu, atStart.bounds)
        assertEquals(1f, atStart.cardAlpha, 0f)
        assertEquals(1f, atStart.outgoingAlpha, 0.0001f)
        assertEquals(0f, atStart.incomingAlpha, 0.0001f)

        val midFadeOut = morph.evaluate(0.2f, fadeSplit = 0.4f) { it }
        assertEquals(1f, midFadeOut.cardAlpha, 0f)
        assertEquals(0.5f, midFadeOut.outgoingAlpha, 0.0001f)
        assertEquals(0f, midFadeOut.incomingAlpha, 0.0001f)

        val atSplit = morph.evaluate(0.4f, fadeSplit = 0.4f) { it }
        assertEquals(0f, atSplit.outgoingAlpha, 0.0001f)
        assertEquals(0f, atSplit.incomingAlpha, 0.0001f)

        val midFadeIn = morph.evaluate(0.7f, fadeSplit = 0.4f) { it }
        assertEquals(1f, midFadeIn.cardAlpha, 0f)
        assertEquals(0f, midFadeIn.outgoingAlpha, 0.0001f)
        assertEquals(0.5f, midFadeIn.incomingAlpha, 0.0001f)

        val atEnd = morph.evaluate(1f, fadeSplit = 0.4f) { it }
        assertEquals(chat, atEnd.bounds)
        assertEquals(24f, atEnd.radiusDp, 0.0001f)
        assertEquals(1f, atEnd.cardAlpha, 0f)
        assertEquals(0f, atEnd.outgoingAlpha, 0.0001f)
        assertEquals(1f, atEnd.incomingAlpha, 0.0001f)
    }

    @Test
    fun holdMorphFreezesStartFrameAndSamePanelKeepsFullIconVisibility() {
        val untucked = IntBounds(900, 500, 1080, 680).toScreenBounds()
        val tucked = IntBounds(1035, 500, 1215, 680).toScreenBounds()

        val hold = StageMorph(
            transitionId = 2L,
            fromPanel = Panel.Menu,
            toPanel = Panel.Chat,
            start = untucked,
            end = tucked,
            startRadiusDp = 20f,
            endRadiusDp = 24f,
            startAlpha = 1f,
            endAlpha = 1f,
            animate = false
        )
        val held = hold.evaluate(0.9f, fadeSplit = 0.4f) { it }
        assertEquals(untucked, held.bounds)
        assertEquals(20f, held.radiusDp, 0.0001f)
        assertEquals(1f, held.outgoingAlpha, 0.0001f)
        assertEquals(0f, held.incomingAlpha, 0.0001f)

        var finished = false
        val tuckMorph = StageMorph(
            transitionId = 3L,
            fromPanel = Panel.Bubble,
            toPanel = Panel.Bubble,
            start = untucked,
            end = tucked,
            startRadiusDp = 16f,
            endRadiusDp = 12f,
            startAlpha = 1f,
            endAlpha = BUBBLE_IDLE_ALPHA,
            animate = true
        ) { finished = true }
        assertTrue(tuckMorph.isSamePanel)

        val half = tuckMorph.evaluate(0.5f, fadeSplit = 0.4f) { it }
        assertEquals(14f, half.radiusDp, 0.0001f)
        assertEquals(0.75f, half.cardAlpha, 0.0001f)
        assertEquals(1f, half.outgoingAlpha, 0.0001f)
        assertEquals(1f, half.incomingAlpha, 0.0001f)

        val settled = tuckMorph.evaluate(1f, fadeSplit = 0.4f) { it }
        assertEquals(0.5f, settled.cardAlpha, 0.0001f)

        tuckMorph.finish()
        assertTrue(finished)
    }

    @Test
    fun computeStageBoundsReturnsTightUnionIncludingOffscreenTuck() {
        val menu = IntBounds(576, 560, 696, 888)
        val chat = IntBounds(0, 230, 720, 1370)
        assertEquals(IntBounds(0, 230, 720, 1370), computeStageBounds(menu, chat))

        val bubble = IntBounds(24, 560, 144, 680)
        val tuckedLeft = IntBounds(-90, 560, 30, 680)
        assertEquals(IntBounds(-90, 560, 144, 680), computeStageBounds(bubble, tuckedLeft))
    }

    @Test
    fun dismissZoneUsesHysteresisAroundBottomCenterTarget() {
        assertFalse(
            isInsideDismissZone(
                bubbleCenterX = 540f,
                bubbleCenterY = 2000f,
                targetCenterX = 540f,
                targetCenterY = 2200f,
                enterRadiusPx = 120f,
                exitRadiusPx = 160f,
                currentlyInside = false
            )
        )
        assertTrue(
            isInsideDismissZone(
                bubbleCenterX = 540f,
                bubbleCenterY = 2110f,
                targetCenterX = 540f,
                targetCenterY = 2200f,
                enterRadiusPx = 120f,
                exitRadiusPx = 160f,
                currentlyInside = false
            )
        )
        // At distance 140 (> enter 120, <= exit 160): stays inside when already hovered.
        assertTrue(
            isInsideDismissZone(
                bubbleCenterX = 540f,
                bubbleCenterY = 2060f,
                targetCenterX = 540f,
                targetCenterY = 2200f,
                enterRadiusPx = 120f,
                exitRadiusPx = 160f,
                currentlyInside = true
            )
        )
        assertFalse(
            isInsideDismissZone(
                bubbleCenterX = 540f,
                bubbleCenterY = 2020f,
                targetCenterX = 540f,
                targetCenterY = 2200f,
                enterRadiusPx = 120f,
                exitRadiusPx = 160f,
                currentlyInside = true
            )
        )
    }

    @Test
    fun menuToAutoMorphTransitionsBoundsAndAlphasCleanly() {
        val menu = ScreenBounds(900f, 500f, 1080f, 992f)
        val auto = ScreenBounds(300f, 300f, 1044f, 1428f)
        val morph = StageMorph(
            transitionId = 10L,
            fromPanel = Panel.Menu,
            toPanel = Panel.Auto,
            start = menu,
            end = auto,
            startRadiusDp = 20f,
            endRadiusDp = 24f,
            startAlpha = 1f,
            endAlpha = 1f,
            animate = true
        )
        assertFalse(morph.isSamePanel)
        val end = morph.evaluate(1f, fadeSplit = 0.4f) { it }
        assertEquals(auto, end.bounds)
        assertEquals(24f, end.radiusDp, 0.0001f)
        assertEquals(1f, end.cardAlpha, 0f)
        assertEquals(0f, end.outgoingAlpha, 0.0001f)
        assertEquals(1f, end.incomingAlpha, 0.0001f)
    }
}
