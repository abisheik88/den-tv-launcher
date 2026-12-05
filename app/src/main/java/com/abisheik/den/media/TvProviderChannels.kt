package com.abisheik.den.media

import android.content.Context
import android.media.tv.TvContract

/** Preview channels and programmes from the TV provider. Owned by the "TV provider data" task. */
class TvProviderChannels(private val context: Context) : ChannelSource {
    override fun channels(): List<ChannelInfo> =
        queryProvider(context, TvContract.Channels.CONTENT_URI, ProviderMapping.CHANNEL_PROJECTION, "channels") {
            ProviderMapping.channelsFrom(it)
        }.also { list -> logCounts("channels", list.groupingBy { it.packageName }.eachCount()) }

    override fun programs(channelId: Long, limit: Int): List<ProgramItem> {
        if (limit <= 0) return emptyList()
        return queryProvider(
            context,
            TvContract.buildPreviewProgramsUriForChannel(channelId),
            ProviderMapping.PROGRAM_PROJECTION,
            "preview_program",
        ) { ProviderMapping.programsFrom(it, limit) }
    }
}
