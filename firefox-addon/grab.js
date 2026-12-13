// "Save in Firefox": downloads a caught video from inside the very frame whose player loaded it.
// content.fetch() sends each request as that page would (same cookies, referer, origin, connection), so
// servers that refuse every outside app (403) still serve it. HLS streams are joined into one file.
(() => {
  if (window.__barqGrab) return;
  window.__barqGrab = true;
  const pageFetch = (typeof content !== "undefined" && content.fetch) ? content.fetch.bind(content) : fetch;

  const abs = (u, base) => new URL(u, base).href;
  const attr = (line, name) => {
    const m = line.match(new RegExp("(?:^|[:,])" + name + "=(\"[^\"]*\"|[^,]*)"));
    return m ? m[1].replace(/^"|"$/g, "") : null;
  };

  async function get(url, as) {
    let last;
    for (let i = 0; i < 4; i++) {
      try {
        const r = await pageFetch(url, { credentials: "include" });
        if (!r.ok) throw new Error("HTTP " + r.status);
        return as === "text" ? await r.text() : await r.arrayBuffer();
      } catch (e) {
        last = e;
        await new Promise((s) => setTimeout(s, 700 * (i + 1)));
      }
    }
    throw last;
  }

  // Master playlist -> the best variant; media playlist -> its segments, key and init section.
  async function playlist(url) {
    let text = await get(url, "text");
    if (/#EXT-X-STREAM-INF/.test(text)) {
      const lines = text.split(/\r?\n/);
      let best = null;
      for (let i = 0; i < lines.length; i++) {
        if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue;
        const bw = parseInt(attr(lines[i], "BANDWIDTH") || "0", 10);
        let j = i + 1;
        while (j < lines.length && (!lines[j].trim() || lines[j].startsWith("#"))) j++;
        if (j < lines.length && (!best || bw > best.bw)) best = { bw, url: abs(lines[j].trim(), url), audio: attr(lines[i], "AUDIO") };
      }
      if (!best) throw new Error("empty playlist");
      if (best.audio && new RegExp('#EXT-X-MEDIA:[^\\n]*TYPE=AUDIO[^\\n]*GROUP-ID="' + best.audio + '"[^\\n]*URI=').test(text)) {
        throw new Error("this stream keeps sound in a separate file; use Barq instead");
      }
      url = best.url;
      text = await get(url, "text");
    }
    const segs = [];
    let key = null, map = null, seq = 0, n = 0;
    for (const raw of text.split(/\r?\n/)) {
      const line = raw.trim();
      if (!line) continue;
      if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) seq = parseInt(line.split(":")[1], 10) || 0;
      else if (line.startsWith("#EXT-X-KEY:")) {
        const method = attr(line, "METHOD");
        if (method === "NONE") key = null;
        else if (method === "AES-128") key = { uri: abs(attr(line, "URI"), url), iv: attr(line, "IV") };
        else throw new Error("protected stream (" + method + ")");
      } else if (line.startsWith("#EXT-X-MAP:")) map = abs(attr(line, "URI"), url);
      else if (!line.startsWith("#")) { segs.push({ url: abs(line, url), key, seq: seq + n }); n++; }
    }
    if (!segs.length) throw new Error("no video parts in the playlist");
    return { segs, map };
  }

  const keys = new Map();
  async function decrypt(buf, key, seq) {
    if (!key) return buf;
    if (!keys.has(key.uri)) {
      const raw = await get(key.uri);
      keys.set(key.uri, await crypto.subtle.importKey("raw", raw, "AES-CBC", false, ["decrypt"]));
    }
    let iv = new Uint8Array(16);
    if (key.iv) {
      const hex = key.iv.replace(/^0x/i, "").padStart(32, "0");
      for (let i = 0; i < 16; i++) iv[i] = parseInt(hex.substr(i * 2, 2), 16);
    } else new DataView(iv.buffer).setUint32(12, seq);
    return crypto.subtle.decrypt({ name: "AES-CBC", iv }, keys.get(key.uri), buf);
  }

  async function grabStream(url, progress) {
    const { segs, map } = await playlist(url);
    const parts = new Array(segs.length);
    let done = 0, next = 0;
    async function worker() {
      while (next < segs.length) {
        const i = next++;
        parts[i] = new Blob([await decrypt(await get(segs[i].url), segs[i].key, segs[i].seq)]);
        done++;
        progress(Math.floor((done * 100) / segs.length));
      }
    }
    await Promise.all(Array.from({ length: 6 }, worker));
    const head = map ? [new Blob([await get(map)])] : [];
    const mp4 = !!map;
    return { blob: new Blob(head.concat(parts), { type: mp4 ? "video/mp4" : "video/mp2t" }), ext: mp4 ? "mp4" : "ts" };
  }

  async function grabFile(url, progress) {
    const r = await pageFetch(url, { credentials: "include" });
    if (!r.ok) throw new Error("HTTP " + r.status);
    const total = parseInt(r.headers.get("content-length") || "0", 10);
    const reader = r.body.getReader();
    const chunks = [];
    let got = 0;
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      chunks.push(new Blob([value]));
      got += value.length;
      if (total) progress(Math.floor((got * 100) / total));
    }
    const ext = (url.split("?")[0].match(/\.([a-z0-9]{2,4})$/i) || [, "mp4"])[1].toLowerCase();
    return { blob: new Blob(chunks, { type: r.headers.get("content-type") || "video/mp4" }), ext };
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg.type !== "barq-grab") return;
    const progress = (pct) => browser.runtime.sendMessage({ type: "barq-progress", job: msg.job, pct }).catch(() => {});
    const isStream = msg.kind === "stream" || /\.m3u8(\?|$)/i.test(msg.url);
    (isStream ? grabStream(msg.url, progress) : grabFile(msg.url, progress))
      .then(({ blob, ext }) => browser.runtime.sendMessage({ type: "barq-save", job: msg.job, blob, ext }))
      .catch((e) => browser.runtime.sendMessage({ type: "barq-progress", job: msg.job, error: String(e.message || e) }));
    return Promise.resolve(true);
  });
})();
