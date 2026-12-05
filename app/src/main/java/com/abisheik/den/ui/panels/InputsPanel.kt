package com.abisheik.den.ui.panels

import android.app.Activity
import com.abisheik.den.R
import com.abisheik.den.system.Inputs
import com.abisheik.den.ui.SidePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Inputs pill's panel. Owned by the "System panels" task. */
class InputsPanel(private val activity: Activity) {
    private val inputs = Inputs(activity.applicationContext)

    /** Lists the inputs off the main thread, then shows the panel. */
    fun show() {
        if (PanelGate.busy) return
        PanelGate.busy = true
        MainScope().launch {
            try {
                val sources = withContext(Dispatchers.IO) { inputs.list() }
                if (activity.isFinishing || activity.isDestroyed) return@launch
                val panel = SidePanel(activity, activity.getString(R.string.sys_inputs_title))
                if (sources.isEmpty()) panel.note(activity.getString(R.string.sys_no_inputs))
                for (source in sources) {
                    val icon = if (source.liveTv) R.drawable.sys_ic_tv else R.drawable.den_ic_input
                    panel.row(source.label, icon) { inputs.open(source) }
                }
                panel.show()
            } finally {
                PanelGate.busy = false
            }
        }
    }
}

/** Main-thread guard so a second OK press while a panel is still loading doesn't open it twice. */
internal object PanelGate {
    var busy = false
}
