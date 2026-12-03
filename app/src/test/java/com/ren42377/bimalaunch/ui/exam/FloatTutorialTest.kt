package com.ren42377.bimalaunch.ui.exam

import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.ui.strings.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatTutorialTest {

    @Test
    fun tutorialQueueSkipsAutoWhenNotConnectedAndSkipsPinningInSafeMode() {
        val noAutoSafeOff = buildFloatTutorialQueue(autoEnabled = false, safeMode = false)
        assertEquals(
            listOf(
                FloatMenuItemId.CHAT,
                FloatMenuItemId.GOOGLE,
                FloatMenuItemId.CHATGPT,
                FloatMenuItemId.COPY,
                FloatMenuItemId.PINNING,
                FloatMenuItemId.EXIT,
                FloatMenuItemId.CLOSE_FLOAT
            ),
            noAutoSafeOff
        )
        assertFalse(FloatMenuItemId.AUTO in noAutoSafeOff)

        val autoWithSafeOn = buildFloatTutorialQueue(autoEnabled = true, safeMode = true)
        assertEquals(
            listOf(
                FloatMenuItemId.CHAT,
                FloatMenuItemId.GOOGLE,
                FloatMenuItemId.CHATGPT,
                FloatMenuItemId.AUTO,
                FloatMenuItemId.COPY,
                FloatMenuItemId.EXIT,
                FloatMenuItemId.CLOSE_FLOAT
            ),
            autoWithSafeOn
        )
        assertTrue(FloatMenuItemId.AUTO in autoWithSafeOn)
        assertFalse(FloatMenuItemId.PINNING in autoWithSafeOn)
    }

    @Test
    fun tutorialQueueIncludesAllItemsEndingWithCloseFloatWhenFullyEnabled() {
        val full = buildFloatTutorialQueue(autoEnabled = true, safeMode = false)
        assertEquals(
            listOf(
                FloatMenuItemId.CHAT,
                FloatMenuItemId.GOOGLE,
                FloatMenuItemId.CHATGPT,
                FloatMenuItemId.AUTO,
                FloatMenuItemId.COPY,
                FloatMenuItemId.PINNING,
                FloatMenuItemId.EXIT,
                FloatMenuItemId.CLOSE_FLOAT
            ),
            full
        )
        assertEquals(FloatMenuItemId.CLOSE_FLOAT, full.last())
    }

    @Test
    fun tutorialDescriptionsAreNonBlankAcrossAllItemsAndLanguages() {
        for (lang in AppLanguage.entries) {
            val strings = AppStrings.forLanguage(lang)
            for (item in FloatMenuItemId.entries) {
                assertTrue(menuItemDescription(item, strings).isNotBlank())
                assertTrue(openedToolDescription(item, strings).isNotBlank())
            }
        }
    }
}
