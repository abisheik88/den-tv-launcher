package com.abisheik.den.media

/** Continue watching. Reads a content provider: call off the main thread. Never throws; returns empty on errors. */
interface WatchNextSource {
    fun load(): List<ResumeItem>
}

/** App rows. Reads a content provider: call off the main thread. Never throws; returns empty on errors. */
interface ChannelSource {
    /** Every preview channel any app published, browsable or not. */
    fun channels(): List<ChannelInfo>

    /** The channel's programmes, in the order the app published them, at most [limit]. */
    fun programs(channelId: Long, limit: Int = 20): List<ProgramItem>
}
