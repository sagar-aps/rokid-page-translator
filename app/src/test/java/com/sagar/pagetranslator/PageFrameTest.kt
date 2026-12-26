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

    @Test fun zoomShrinksTheCropAroundTheCentre() {
        val whole = PageFrame.inside(3024, 4032)
        val zoomed = PageFrame.inside(3024, 4032, zoom = 2f)
        assertEquals(whole.width / 2.0, zoomed.width.toDouble(), 1.0)
        assertEquals(3024 / 2.0, zoomed.left + zoomed.width / 2.0, 1.0)
        assertEquals(4032 / 2.0, zoomed.top + zoomed.height / 2.0, 1.0)
    }

    @Test fun findsTheFrameInTheStoredPhoto() {
        val upright = Box(10, 20, 300, 400) // in an upright photo of 3024 x 4032, stored as 4032 x 3024
        assertEquals(Box(20, 3024 - 10 - 300, 400, 300), PageFrame.beforeRotation(upright, 4032, 3024, 90))
        assertEquals(Box(4032 - 20 - 400, 10, 400, 300), PageFrame.beforeRotation(upright, 4032, 3024, 270))
        assertEquals(Box(3024 - 10 - 300, 4032 - 20 - 400, 300, 400), PageFrame.beforeRotation(upright, 3024, 4032, 180))
        assertEquals(upright, PageFrame.beforeRotation(upright, 3024, 4032, 0))
    }

    @Test fun viewfinderAndCropShowTheSamePart() {
        val photo = PageFrame.inside(4032, 3024)
        val shown = PageFrame.fitted(448, 570, 1280, 960)
        val onScreen = PageFrame.inside(shown.width, shown.height)
        assertEquals(photo.left / 4032.0, onScreen.left / shown.width.toDouble(), 0.01)
        assertEquals(photo.height / 3024.0, onScreen.height / shown.height.toDouble(), 0.01)
    }
}
