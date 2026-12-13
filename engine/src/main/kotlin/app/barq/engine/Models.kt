package app.barq.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** A byte range [start, end] (inclusive) and how much of it is done. end = -1: unknown length. */
@Serializable
data class Segment(val start: Long, var end: Long, var done: Long = 0) {
    val length: Long get() = if (end < 0) -1 else end - start + 1
    val position: Long get() = start + done
    val finished: Boolean get() = end >= 0 && done >= length
}

/** Everything needed to resume a download after pause, crash or reboot. */
@Serializable
data class DownloadState(
    val url: String,
    var dest: String = "",
    var totalSize: Long = -1,
    var acceptsRanges: Boolean = false,
    var etag: String? = null,
    var lastModified: String? = null,
    var contentType: String? = null,
    var segments: MutableList<Segment> = mutableListOf(),
) {
    val partFile: File get() = File("$dest.part")
    val downloaded: Long get() = synchronized(segments) { segments.sumOf { it.done } }

    fun copyForSave(): DownloadState = synchronized(segments) {
        copy(segments = segments.map { it.copy() }.toMutableList())
    }

    fun save(file: File) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JSON.encodeToString(copyForSave()))
        if (!tmp.renameTo(file)) {
            file.delete(); tmp.renameTo(file)
        }
    }

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun load(file: File): DownloadState? = try {
            JSON.decodeFromString<DownloadState>(file.readText())
        } catch (e: Exception) {
            null
        }
    }
}

data class Progress(val downloaded: Long, val total: Long, val speed: Double, val connections: Int) {
    val percent: Double get() = if (total > 0) 100.0 * downloaded / total else 0.0
    val etaSeconds: Long? get() = if (total <= 0 || speed <= 0) null else ((total - downloaded) / speed).toLong()
}

open class DownloadException(message: String, cause: Throwable? = null) : Exception(message, cause)
class FileChangedException : DownloadException("The file on the server changed since the download began")
class HttpStatusException(val code: Int) : DownloadException("HTTP $code")
