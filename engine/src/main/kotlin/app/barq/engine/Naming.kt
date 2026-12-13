package app.barq.engine

import java.io.File
import java.net.URI
import java.net.URLDecoder

object Naming {
    private val INVALID = Regex("[<>:\"/\\\\|?*\\x00-\\x1f]")

    val CATEGORIES: Map<String, Set<String>> = linkedMapOf(
        "Video" to setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "wmv", "flv", "ts", "3gp", "mpg", "mpeg"),
        "Music" to setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma"),
        "Documents" to setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv", "rtf"),
        "Compressed" to setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso"),
        "Programs" to setOf("apk", "xapk", "apks", "exe", "msi"),
        "Images" to setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic"),
    )

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase().take(8)

    fun category(name: String): String {
        val ext = extension(name)
        return CATEGORIES.entries.firstOrNull { ext in it.value }?.key ?: "Other"
    }

    fun sanitize(name: String, fallback: String = "download"): String {
        var n = INVALID.replace(name, "_").trim(' ', '.')
        if (n.isEmpty()) n = fallback
        if (n.toByteArray().size > 200) {
            val ext = extension(n)
            val stem = if (ext.isNotEmpty()) n.dropLast(ext.length + 1) else n
            var cut = stem
            while (cut.toByteArray().size > 190 - ext.length) cut = cut.dropLast(1)
            n = if (ext.isNotEmpty()) "$cut.$ext" else cut
        }
        return n
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (e: Exception) {
        s
    }

    /** File name from Content-Disposition (filename*=UTF-8''… or filename="…"), else from the URL path. */
    fun fromResponse(url: String, contentDisposition: String?, contentType: String? = null): String {
        if (!contentDisposition.isNullOrBlank()) {
            val star = Regex("filename\\*\\s*=\\s*([^']*)'[^']*'([^;]+)", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (star != null) return sanitize(decode(star.groupValues[2].trim().trim('"')))
            val plain = Regex("filename\\s*=\\s*(\"([^\"]*)\"|([^;]+))", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (plain != null) {
                val v = plain.groupValues[2].ifEmpty { plain.groupValues[3] }.trim()
                if (v.isNotEmpty()) return sanitize(decode(v))
            }
        }
        val path = try {
            URI(url).rawPath ?: ""
        } catch (e: Exception) {
            url.substringBefore('?')
        }
        var name = sanitize(decode(path.trimEnd('/').substringAfterLast('/')))
        if (extension(name).isEmpty()) {
            val ext = extFromType(contentType)
            if (ext != null) name = "$name.$ext"
        }
        return name
    }

    fun extFromType(type: String?): String? = when (type?.substringBefore(';')?.trim()?.lowercase()) {
        "video/mp4" -> "mp4"; "video/webm" -> "webm"; "video/x-matroska" -> "mkv"
        "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"; "audio/ogg" -> "ogg"
        "application/pdf" -> "pdf"; "application/zip" -> "zip"
        "application/vnd.android.package-archive" -> "apk"
        "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/gif" -> "gif"; "image/webp" -> "webp"
        "text/plain" -> "txt"
        else -> null
    }

    /** file.zip -> file (1).zip if it, or its partial download, already exists. */
    fun unique(file: File): File {
        fun taken(f: File) = f.exists() || File(f.path + ".part").exists()
        if (!taken(file)) return file
        val ext = extension(file.name)
        val stem = if (ext.isNotEmpty()) file.name.dropLast(ext.length + 1) else file.name
        var i = 1
        while (true) {
            val c = File(file.parentFile, if (ext.isNotEmpty()) "$stem ($i).$ext" else "$stem ($i)")
            if (!taken(c)) return c
            i++
        }
    }
}
