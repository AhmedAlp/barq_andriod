package com.ahmedalp.barq.data

import kotlinx.serialization.Serializable

@Serializable
enum class Kind { FILE, VIDEO }

@Serializable
enum class Status { QUEUED, RUNNING, PAUSED, WAITING, PROCESSING, DONE, FAILED }

/** One download in the list. */
@Serializable
data class Item(
    val id: String,
    val url: String,
    val kind: Kind = Kind.FILE,
    val title: String = "",
    val fileName: String = "",
    val path: String = "",
    val status: Status = Status.QUEUED,
    val total: Long = -1,
    val done: Long = 0,
    val error: String? = null,
    val created: Long = System.currentTimeMillis(),
    val finished: Long = 0,
    val order: Long = created,
    val connections: Int = 0,
    val headers: Map<String, String> = emptyMap(),
    /** yt-dlp: quality height (0 = best) */
    val height: Int = 0,
    /** yt-dlp: "", "mp3" or "m4a" */
    val audio: String = "",
    val thumbnail: String? = null,
    val site: String = "",
    val followId: String? = null,
    val pageUrl: String? = null,
) {
    val name: String get() = fileName.ifBlank { title.ifBlank { url } }
    val active: Boolean get() = status == Status.RUNNING || status == Status.QUEUED || status == Status.WAITING || status == Status.PROCESSING
    val percent: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/** Live numbers that change every half second (kept out of the saved list). */
data class Live(val speed: Double = 0.0, val eta: Long? = null, val connections: Int = 0, val note: String = "")

@Serializable
data class HistoryEntry(val url: String, val title: String, val path: String, val at: Long)

@Serializable
enum class FollowKind { CHANNEL, FEED, PAGE }

/** Auto-follow: a channel, playlist, feed or any web page that is checked for new links. */
@Serializable
data class Follow(
    val id: String,
    val url: String,
    val kind: FollowKind,
    val name: String = "",
    val filter: String = "",
    val audio: Boolean = false,
    val height: Int = 0,
    val everyHours: Int = 6,
    val enabled: Boolean = true,
    val lastCheck: Long = 0,
    val lastError: String? = null,
    val newCount: Int = 0,
    val seen: List<String> = emptyList(),
    val primed: Boolean = false,
    val render: Boolean = false,
)
