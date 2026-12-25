package com.sagar.pagetranslator

import android.view.KeyEvent

/**
 * The temple touchpad reaches an app as key events, not touches:
 *  - tap: ENTER; double tap: BACK; long press: belongs to the system assistant.
 *  - swipe: TWO keys within 500 ms (forward = RIGHT then DOWN, back = LEFT then UP);
 *    some firmware sends only the second key.
 * One swipe must count once, so the first key waits for its partner. If none comes, the owner
 * calls [flush] after [PAIR_WINDOW_MS].
 */
class SwipeDetector(private val onSwipe: (Int) -> Unit) {
    private var pending = 0
    val waiting get() = pending != 0

    /** Returns true when the key is part of a swipe. */
    fun onKeyDown(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> first(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> first(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> second(1)
            KeyEvent.KEYCODE_DPAD_UP -> second(-1)
            else -> return false
        }
        return true
    }

    fun flush() {
        val direction = pending
        pending = 0
        if (direction != 0) onSwipe(direction)
    }

    private fun first(direction: Int) {
        flush()
        pending = direction
    }

    private fun second(direction: Int) {
        if (pending == direction) pending = 0 else flush()
        onSwipe(direction)
    }

    companion object {
        const val PAIR_WINDOW_MS = 500L
        val TAP_KEYS = setOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        )
    }
}
