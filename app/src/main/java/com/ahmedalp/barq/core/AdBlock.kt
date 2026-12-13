package com.ahmedalp.barq.core

import android.content.Context
import android.util.Log
import okhttp3.Request
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Ad blocker for the Barq browser: ~87,000 ad, tracker and malware sites (StevenBlack's list,
 * shipped inside the app and refreshed once a week) plus pop-up networks that film sites use.
 */
object AdBlock {
    private const val LIST_URL = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    @Volatile private var hosts: Set<String> = EXTRA
    @Volatile var loaded = false
        private set

    /** Pop-up and redirect networks common on video and film sites, on top of the list. */
    private val EXTRA: Set<String>
        get() = setOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "popads.net",
            "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com", "juicyads.com", "trafficjunky.net",
            "onclickads.net", "adcash.com", "hilltopads.net", "a-ads.com", "mgid.com", "taboola.com", "outbrain.com",
            "revcontent.com", "clickadu.com", "pushcrew.com", "admaven.com", "ad-maven.com", "highperformanceformat.com",
            "profitablegatecpm.com", "effectivegatecpm.com", "realsrv.com", "a-mo.net", "adnxs.com", "rubiconproject.com",
            "pubmatic.com", "criteo.com", "zeroredirect1.com", "zeroredirect2.com", "onclickperformance.com",
            "acint.net", "betteradsystem.com", "bebi.com", "dolohen.com", "galaksion.com", "ad.plus", "monetag.com",
            "pemsrv.com", "tsyndicate.com", "trafficstars.com", "clickaine.com", "dtscout.com", "pushame.com",
            "notifpush.com", "push-sdk.com", "richinfo.co", "adskeeper.com", "lijit.com", "whos.amung.us",
            "ak.sail-horizon.com", "displayvertising.com", "toprevenuegate.com", "highrevenuenetwork.com",
            "highcpmgate.com", "cpmgatenetwork.com", "profitablecpmrate.com", "profitablecpmgate.com",
        )

    fun load(context: Context) {
        if (loaded) return
        try {
            val updated = File(context.filesDir, "adhosts.txt")
            val text = if (updated.exists() && updated.length() > 100_000) updated.readText()
            else GZIPInputStream(context.assets.open("adhosts.txt.gz")).bufferedReader().readText()
            hosts = parse(text) + EXTRA
            loaded = true
        } catch (e: Exception) {
            Log.w("Barq", "Ad list didn't load", e)
        }
    }

    private fun parse(text: String): HashSet<String> {
        val out = HashSet<String>(120_000)
        text.lineSequence().forEach { line ->
            val l = line.trim()
            if (l.isEmpty() || l.startsWith("#")) return@forEach
            val parts = l.split(Regex("\\s+"))
            val h = if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1")) parts[1] else if (parts.size == 1) parts[0] else return@forEach
            if (h != "0.0.0.0" && h != "localhost" && h.contains('.')) out.add(h.lowercase())
        }
        return out
    }

    /** True for the host or any of its parent domains being on the list. */
    fun isBlocked(host: String?): Boolean {
        var h = host?.lowercase()?.removePrefix("www.") ?: return false
        val set = hosts
        while (true) {
            if (h in set || "www.$h" in set) return true
            val dot = h.indexOf('.')
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false
            h = h.substring(dot + 1)
        }
    }

    /** Weekly refresh of the list (runs in the background). */
    fun refresh(context: Context) {
        val f = File(context.filesDir, "adhosts.txt")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 24 * 3600_000L) return
        try {
            Http.client.newCall(Request.Builder().url(LIST_URL).build()).execute().use { r ->
                if (!r.isSuccessful) return
                val text = r.body?.string() ?: return
                val parsed = parse(text)
                if (parsed.size < 20_000) return
                val tmp = File(context.filesDir, "adhosts.tmp")
                tmp.writeText(parsed.joinToString("\n"))
                tmp.renameTo(f)
                hosts = parsed + EXTRA
                loaded = true
            }
        } catch (e: Exception) {
            Log.w("Barq", "Ad list update failed", e)
        }
    }

    /** Hides common ad boxes that are served from the site itself. */
    const val HIDE_CSS = "[id^='google_ads'],[id^='div-gpt-ad'],ins.adsbygoogle,iframe[src*='doubleclick'],iframe[src*='ads.']," +
        "[class*='ad-container'],[class*='adsbox'],[class*='ad-banner'],[id*='ad-banner'],.ad-slot,.advertisement," +
        "[class*='popunder'],[id*='popunder'],a[href*='/aff_c?'],div[style*='z-index: 2147483647'][style*='position: fixed']" +
        "{display:none!important;visibility:hidden!important}"

    /** Pages that cover the player with an invisible full-page link to an ad: remove those layers. */
    val CLEAN_JS = """
        (function(){
          if (window.__barqClean) return; window.__barqClean = true;
          var s = document.createElement('style'); s.textContent = "$HIDE_CSS"; (document.head||document.documentElement).appendChild(s);
          function sweep(){
            document.querySelectorAll('body > a, body > div').forEach(function(e){
              var st = getComputedStyle(e), r = e.getBoundingClientRect();
              if ((st.position === 'fixed' || st.position === 'absolute') && r.width >= innerWidth * 0.9 && r.height >= innerHeight * 0.9
                  && parseFloat(st.opacity) < 0.1 && !e.querySelector('video')) e.remove();
            });
          }
          sweep(); setInterval(sweep, 1500);
        })();
    """.trimIndent()
}
