package com.abisheik.den.home

/** How an app row (preview channel) is named everywhere: "<app> · <channel>", just "<app>" when the channel has no
 *  name or repeats the app's name ("Prime Video · Prime Video" -> "Prime Video"). */
object ChannelTitle {
    fun of(appLabel: String, channelName: String): String {
        val name = channelName.trim()
        return if (name.isEmpty() || name.equals(appLabel.trim(), ignoreCase = true)) appLabel else "$appLabel · $name"
    }
}
