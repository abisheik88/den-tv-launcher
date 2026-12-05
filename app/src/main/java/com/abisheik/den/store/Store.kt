package com.abisheik.den.store

import java.io.File

/**
 * Den's settings file. Small reads and writes: call them off the main thread. A corrupt file is set aside as
 * store.json.bad and the defaults are used.
 */
class Store(private val dir: File) {
    private val file = File(dir, "store.json")
    private val lock = Any()

    fun load(): StoreData = synchronized(lock) {
        if (!file.exists()) return StoreData()
        try {
            StoreCodec.decode(file.readText())
        } catch (e: Exception) {
            file.renameTo(File(dir, "store.json.bad"))
            StoreData()
        }
    }

    fun save(data: StoreData) = synchronized(lock) {
        val tmp = File(dir, "store.json.tmp")
        tmp.writeText(StoreCodec.encode(data))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    /** Read, change, write, as one step. */
    fun update(change: (StoreData) -> StoreData): StoreData = synchronized(lock) {
        val next = change(load())
        save(next)
        next
    }
}
