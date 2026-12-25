package com.sagar.pagetranslator

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_ENTER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SwipeDetectorTest {
    private val seen = mutableListOf<Int>()
    private val detector = SwipeDetector { seen += it }

    @Test fun keyPairIsOneSwipe() {
        listOf(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_UP).forEach(detector::onKeyDown)
        detector.flush()
        assertEquals(listOf(1, -1), seen)
    }

    @Test fun loneKeysStillCount() {
        detector.onKeyDown(KEYCODE_DPAD_RIGHT)
        assertEquals(emptyList<Int>(), seen)
        detector.flush()
        detector.onKeyDown(KEYCODE_DPAD_UP)
        assertEquals(listOf(1, -1), seen)
    }

    @Test fun mismatchedKeysAreTwoSwipes() {
        listOf(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_UP).forEach(detector::onKeyDown)
        assertEquals(listOf(1, -1), seen)
    }

    @Test fun tapIsNotASwipe() = assertFalse(detector.onKeyDown(KEYCODE_ENTER))
}
