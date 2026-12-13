package com.ahmedalp.barq.ui

import java.text.NumberFormat
import java.util.Locale

/** Sizes, speeds and times, with the digits of the current language. */
object Fmt {
    private fun num(v: Double, digits: Int): String {
        val nf = NumberFormat.getNumberInstance(Locale.getDefault())
        nf.maximumFractionDigits = digits
        nf.minimumFractionDigits = 0
        return nf.format(v)
    }

    fun size(b: Long): String {
        if (b < 0) return "?"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024; i++
        }
        return "${num(v, if (i >= 2) 1 else 0)} ${units[i]}"
    }

    fun speed(bps: Double): String = if (bps <= 0) "" else "${size(bps.toLong())}/s"

    fun progress(done: Long, total: Long): String = if (total > 0) "${size(done)} / ${size(total)}" else size(done)

    fun duration(sec: Long): String {
        val s = sec.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val ss = s % 60
        return if (h > 0) String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, ss)
        else String.format(Locale.getDefault(), "%d:%02d", m, ss)
    }
}
