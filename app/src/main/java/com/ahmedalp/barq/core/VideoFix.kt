package com.ahmedalp.barq.core

import android.content.Context
import android.util.Log
import app.barq.engine.Naming
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * The video seeking fix from the desktop app: a video whose index sits at the end (or that has
 * none) freezes or keeps loading when you skip ahead. Such files are remuxed with ffmpeg
 * (streams copied, no quality loss) with the index moved to the front.
 */
object VideoFix {
    enum class Need { NONE, FASTSTART, REMUX_MP4, ADD_CUES }

    fun check(file: File): Need = try {
        when (Naming.extension(file.name)) {
            "mp4", "m4v", "mov", "m4a" -> mp4Need(file)
            "ts", "flv" -> Need.REMUX_MP4
            "mkv", "webm" -> if (hasCues(file)) Need.NONE else Need.ADD_CUES
            else -> Need.NONE
        }
    } catch (e: Exception) {
        Need.NONE
    }

    /** Top-level boxes: moov after mdat, or fragmented (moof) = needs fixing. */
    private fun mp4Need(file: File): Need {
        RandomAccessFile(file, "r").use { f ->
            var pos = 0L
            val len = f.length()
            var sawMdat = false
            val hdr = ByteArray(16)
            var boxes = 0
            while (pos + 8 <= len && boxes < 10_000) {
                f.seek(pos)
                f.readFully(hdr, 0, 8)
                var size = ((hdr[0].toLong() and 0xff) shl 24) or ((hdr[1].toLong() and 0xff) shl 16) or
                    ((hdr[2].toLong() and 0xff) shl 8) or (hdr[3].toLong() and 0xff)
                val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
                if (size == 1L) {
                    f.readFully(hdr, 8, 8)
                    size = 0
                    for (i in 8 until 16) size = (size shl 8) or (hdr[i].toLong() and 0xff)
                } else if (size == 0L) size = len - pos
                when (type) {
                    "moov" -> return if (sawMdat) Need.FASTSTART else Need.NONE
                    "moof" -> return Need.FASTSTART
                    "mdat" -> sawMdat = true
                }
                if (size < 8) return Need.NONE
                pos += size
                boxes++
            }
            return Need.NONE
        }
    }

    private fun hasCues(file: File): Boolean {
        val id = byteArrayOf(0x1C, 0x53, 0xBB.toByte(), 0x6B)
        RandomAccessFile(file, "r").use { f ->
            val len = f.length()
            fun scan(from: Long, n: Int): Boolean {
                val size = minOf(n.toLong(), len - from).toInt()
                if (size <= 0) return false
                val b = ByteArray(size)
                f.seek(from); f.readFully(b)
                for (i in 0..size - 4) if (b[i] == id[0] && b[i + 1] == id[1] && b[i + 2] == id[2] && b[i + 3] == id[3]) {
                    // A SeekHead entry pointing at Cues also counts only if Cues really exist: check the tail too.
                    return true
                }
                return false
            }
            return scan(maxOf(0, len - 8L * 1024 * 1024), 8 * 1024 * 1024) || (len < 16L * 1024 * 1024 && scan(0, len.toInt()))
        }
    }

    /** Fix [file] if needed. Returns the (possibly renamed) file. */
    fun fix(context: Context, file: File, force: Boolean = false): File {
        var need = check(file)
        if (need == Need.NONE && !force) return file
        if (need == Need.NONE) need = if (Naming.extension(file.name) in setOf("mkv", "webm")) Need.ADD_CUES else Need.FASTSTART
        val ext = if (need == Need.REMUX_MP4) "mp4" else Naming.extension(file.name)
        val stem = file.name.substringBeforeLast('.')
        val tmp = File(file.parentFile, ".$stem.barqfix.$ext")
        tmp.delete()
        val args = mutableListOf("-y", "-hide_banner", "-loglevel", "error", "-i", file.absolutePath, "-map", "0", "-c", "copy")
        if (ext in setOf("mp4", "m4v", "mov", "m4a")) {
            args += listOf("-movflags", "+faststart")
            if (need == Need.REMUX_MP4) args += listOf("-bsf:a", "aac_adtstoasc")
        }
        args += tmp.absolutePath
        val ok = Ffmpeg.run(context, args)
        if (!ok || !tmp.exists() || tmp.length() < file.length() * 0.9) {
            tmp.delete()
            Log.w("Barq", "Video fix skipped for ${file.name}")
            return file
        }
        val target = if (ext == Naming.extension(file.name)) file else Naming.unique(File(file.parentFile, "$stem.$ext"))
        file.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true); tmp.delete()
        }
        return target
    }
}

/** Runs the ffmpeg that ships with the video library. */
object Ffmpeg {
    fun run(context: Context, args: List<String>, timeoutMin: Long = 60): Boolean {
        val bin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!bin.exists()) return false
        val base = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val pb = ProcessBuilder(listOf(bin.absolutePath) + args).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = listOf("ffmpeg", "python").joinToString(":") { File(base, "$it/usr/lib").absolutePath }
        return try {
            val p = pb.start()
            val out = StringBuilder()
            val t = Thread { p.inputStream.bufferedReader().forEachLine { if (out.length < 8000) out.appendLine(it) } }
            t.start()
            val finished = p.waitFor(timeoutMin, TimeUnit.MINUTES)
            if (!finished) {
                p.destroy(); return false
            }
            t.join(2000)
            if (p.exitValue() != 0) Log.w("Barq", "ffmpeg: $out")
            p.exitValue() == 0
        } catch (e: Exception) {
            Log.w("Barq", "ffmpeg failed", e)
            false
        }
    }
}
