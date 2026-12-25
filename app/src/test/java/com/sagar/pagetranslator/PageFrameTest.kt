package com.sagar.pagetranslator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFrameTest {
    @Test fun frameStaysInsidePictureInBothOrientations() {
        for ((w, h) in listOf(3024 to 4032, 4032 to 3024)) {
            val page = PageFrame.inside(w, h)
            assertTrue(page.left > 0 && page.top > 0 && page.left + page.width < w && page.top + page.height < h)
            assertEquals(0.72, page.width.toDouble() / page.height, 0.01)
        }
    }

    @Test fun viewfinderAndCropShowTheSamePart() {
        val photo = PageFrame.inside(4032, 3024)
        val shown = PageFrame.fitted(448, 570, 1280, 960)
        val onScreen = PageFrame.inside(shown.width, shown.height)
        assertEquals(photo.left / 4032.0, onScreen.left / shown.width.toDouble(), 0.01)
        assertEquals(photo.height / 3024.0, onScreen.height / shown.height.toDouble(), 0.01)
    }
}
