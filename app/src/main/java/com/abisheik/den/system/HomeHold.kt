package com.abisheik.den.system

import android.view.KeyEvent

/**
 * Spots the remote's Home button held down for [holdMs]. Pure logic: the caller owns the timer, starting it on
 * [Step.START_TIMER], stopping it on [Step.STOP_TIMER] and calling [fired] when it runs out.
 */
class HomeHold(val holdMs: Long = 2000L) {
    enum class Step { NONE, START_TIMER, STOP_TIMER }

    private var holding = false
    private var spent = false

    fun onKey(keyCode: Int, action: Int, repeatCount: Int): Step {
        if (keyCode != KeyEvent.KEYCODE_HOME) {
            // Another button during the hold means the person is doing something else.
            if (holding && action == KeyEvent.ACTION_DOWN) { holding = false; return Step.STOP_TIMER }
            return Step.NONE
        }
        return when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (repeatCount == 0) spent = false
                if (repeatCount == 0 && !holding) { holding = true; Step.START_TIMER } else Step.NONE
            }
            KeyEvent.ACTION_UP -> if (holding) { holding = false; Step.STOP_TIMER } else Step.NONE
            else -> Step.NONE
        }.let { if (spent) Step.NONE else it }
    }

    /** The timer ran out: the hold has done its job until Home is pressed again. */
    fun fired() {
        holding = false
        spent = true
    }
}

/** Pairs a key's release with a press seen on this screen, so a release left over from another app is ignored. */
class KeyPress(private val keyCode: Int) {
    private var pressed = false

    /** True on the release that completes a press seen here. */
    fun onKey(keyCode: Int, action: Int, repeatCount: Int, canceled: Boolean): Boolean {
        if (keyCode != this.keyCode) return false
        return when (action) {
            KeyEvent.ACTION_DOWN -> { if (repeatCount == 0) pressed = true; false }
            KeyEvent.ACTION_UP -> (pressed && !canceled).also { pressed = false }
            else -> false
        }
    }

    fun reset() { pressed = false }
}
