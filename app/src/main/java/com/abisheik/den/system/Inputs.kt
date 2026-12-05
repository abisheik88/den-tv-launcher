package com.abisheik.den.system

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.util.Log
import com.abisheik.den.R

/** One row of the Inputs panel: an HDMI port, a CEC device behind one, or Live TV ([id] null). */
data class InputSource(val id: String?, val label: String, val liveTv: Boolean)

/** HDMI / CEC / Live TV listing and switching. Owned by the "System panels" task. */
class Inputs(private val context: Context) {

    /** The TV's passthrough inputs, then Live TV. Binder and PackageManager work: call it off the main thread. */
    fun list(): List<InputSource> {
        val raw = try {
            val manager = context.getSystemService(TvInputManager::class.java)
            manager?.tvInputList.orEmpty()
                .filter { it.isPassthroughInput }
                .map { RawInput(it.id, label(it), it.parentId, it.isHidden(context)) }
        } catch (e: RuntimeException) {
            Log.d(TAG, "input list failed: ${e.javaClass.simpleName}")
            emptyList()
        }
        val sources = InputLabels.arrange(raw).mapTo(ArrayList()) { InputSource(it.id, it.label, liveTv = false) }
        if (hasLiveTv()) sources += InputSource(null, context.getString(R.string.sys_live_tv), liveTv = true)
        Log.d(TAG, "inputs: ${raw.size} passthrough, ${sources.size} rows")
        return sources
    }

    /** Switches to [source]: Live TV opens the Live TV app; a port or CEC device is tuned through it. */
    fun open(source: InputSource) {
        if (source.liveTv || source.id == null) {
            Shortcuts.start(context, liveTvIntent())
            return
        }
        val uri = TvContract.buildChannelUriForPassthroughInput(source.id)
        fun view() = Intent(Intent.ACTION_VIEW).setDataAndType(uri, CHANNEL_TYPE)
        if (!Shortcuts.tryStart(context, view().setPackage(LIVE_TV_PACKAGE))) Shortcuts.start(context, view())
    }

    private fun label(info: TvInputInfo): String =
        info.loadCustomLabel(context)?.toString()?.takeIf { it.isNotBlank() } ?: info.loadLabel(context).toString()

    private fun hasLiveTv(): Boolean = try {
        context.packageManager.getLeanbackLaunchIntentForPackage(LIVE_TV_PACKAGE) != null
    } catch (e: RuntimeException) {
        false
    }

    /** Resolved by the system at start time, so the click itself does no PackageManager work. */
    private fun liveTvIntent() =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setPackage(LIVE_TV_PACKAGE)

    companion object {
        const val LIVE_TV_PACKAGE = "com.mediatek.tv.oneworld.tvcenter"
        private const val CHANNEL_TYPE = "vnd.android.cursor.item/channel"
        private const val TAG = "DenInputs"
    }
}
