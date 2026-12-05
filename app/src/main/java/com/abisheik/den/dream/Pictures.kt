package com.abisheik.den.dream

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.random.Random

/** Which files are pictures, and how to decode them at screen size. */
object Pictures {
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    fun isPicture(name: String): Boolean =
        !name.startsWith(".") && name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** Blocking: call off the main thread. */
    fun list(dir: File?): List<File> =
        dir?.listFiles()?.filter { it.isFile && isPicture(it.name) }.orEmpty()

    /** Largest power of two that still leaves the picture at least [reqW]x[reqH] (it is cropped to fill). */
    fun sampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || reqW <= 0 || reqH <= 0) return 1
        var s = 1
        while (srcW / (s * 2) >= reqW && srcH / (s * 2) >= reqH) s *= 2
        return s
    }

    /**
     * After sampling, the extra down-scale that makes the picture just cover [reqW]x[reqH], as BitmapFactory's
     * (inDensity, inTargetDensity). Null when none is needed. Never scales up.
     */
    fun coverScale(sampledW: Int, sampledH: Int, reqW: Int, reqH: Int): Pair<Int, Int>? {
        if (sampledW <= 0 || sampledH <= 0 || reqW <= 0 || reqH <= 0) return null
        val scale = max(reqW.toDouble() / sampledW, reqH.toDouble() / sampledH)
        val target = ceil(sampledW * scale).toInt()
        return if (scale >= 1.0 || target >= sampledW) null else sampledW to target
    }

    /** Decodes [file] as RGB_565, just big enough to cover [reqW]x[reqH]. Blocking: call off the main thread. */
    fun decode(file: File, reqW: Int, reqH: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            val sample = sampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
                inScaled = false
                coverScale(bounds.outWidth / sample, bounds.outHeight / sample, reqW, reqH)?.let { (d, t) ->
                    inScaled = true
                    inDensity = d
                    inTargetDensity = t
                }
            }
            BitmapFactory.decodeFile(file.path, opts)
        }
    } catch (e: OutOfMemoryError) {
        null
    } catch (e: RuntimeException) {
        null
    }
}

/** Endless shuffled order: every item once per round, never the same item twice in a row across rounds. */
class Slideshow<T>(items: List<T>, private val random: Random = Random.Default) {
    private val items = items.toList()
    private var order: MutableList<T> = mutableListOf()
    private var index = 0
    private var last: T? = null

    val size: Int get() = items.size

    fun next(): T? {
        if (items.isEmpty()) return null
        if (index >= order.size) {
            order = items.shuffled(random).toMutableList()
            if (order.size > 1 && order[0] == last) {
                val end = order.size - 1
                order[0] = order[end].also { order[end] = order[0] }
            }
            index = 0
        }
        return order[index++].also { last = it }
    }
}
