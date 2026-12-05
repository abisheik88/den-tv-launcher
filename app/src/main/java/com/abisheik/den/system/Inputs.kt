package com.abisheik.den.system

import android.content.Context

/** One row of the Inputs panel: an HDMI port, a CEC device behind one, or Live TV ([id] null). */
data class InputSource(val id: String?, val label: String, val liveTv: Boolean)

/** HDMI / CEC / Live TV listing and switching. Owned by the "System panels" task. */
class Inputs(private val context: Context) {
    fun list(): List<InputSource> = emptyList()
    fun open(source: InputSource) {}
}
