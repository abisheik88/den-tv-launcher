package com.abisheik.den.media

import android.content.Context

/** Preview channels and programmes from the TV provider. Owned by the "TV provider data" task. */
class TvProviderChannels(private val context: Context) : ChannelSource {
    override fun channels(): List<ChannelInfo> = emptyList()
    override fun programs(channelId: Long, limit: Int): List<ProgramItem> = emptyList()
}
