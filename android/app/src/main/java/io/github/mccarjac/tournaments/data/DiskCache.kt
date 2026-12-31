package io.github.mccarjac.tournaments.data

import io.github.mccarjac.tournaments.api.AppJson
import java.io.File
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/** A value from the server and when it was fetched (epoch milliseconds). */
@Serializable
data class Fetched<T>(val value: T, val at: Long)

/** One JSON file per value. The cache is a convenience, so I/O failures only mean a miss. */
class DiskCache(private val dir: File) {
    private var closed = false

    @Synchronized
    fun <T> read(name: String, serializer: KSerializer<T>): Fetched<T>? = try {
        File(dir, "$name.json").takeIf { it.exists() }
            ?.let { AppJson.decodeFromString(Fetched.serializer(serializer), it.readText()) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    @Synchronized
    fun <T> write(name: String, value: Fetched<T>, serializer: KSerializer<T>) {
        if (closed) return
        try {
            dir.mkdirs()
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(AppJson.encodeToString(Fetched.serializer(serializer), value))
            tmp.renameTo(File(dir, "$name.json"))
        } catch (_: IOException) {
            // Out of space, for example.
        }
    }

    @Synchronized
    fun remove(name: String) {
        File(dir, "$name.json").delete()
    }

    @Synchronized
    fun names(): List<String> = dir.list().orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }

    /** Deletes everything and ignores later writes from requests that were still running. */
    @Synchronized
    fun close() {
        closed = true
        dir.deleteRecursively()
    }
}
