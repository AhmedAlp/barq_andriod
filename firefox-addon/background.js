// Remembers the video, music and stream files each tab loads, so the Barq button can offer them.
// For each one it also keeps what the site checks before it serves the file: the player frame that asked
// for it (sent as Referer and Origin), the browser's user agent and the cookies. Barq sends the same,
// so a stream that only plays inside its embedded player still downloads.
const found = new Map(); // tabId -> [{url, kind, referer, origin, cookie, ua}]
const sent = new Map(); // requestId -> {referer, origin, cookie}
const MEDIA = /\.(mp4|m4v|webm|mkv|mov|3gp|mp3|m4a|aac|ogg|opus|flac|wav|m3u8|mpd)(\?|$)/i;
const DROP = /^(host|connection|content-length|accept-encoding|range|if-.*|te|priority|upgrade-insecure-requests|keep-alive|proxy-.*|cookie|referer|origin|user-agent)$/i;
const SKIP = /googlevideo\.com|\/seg[-_]?\d|\/frag|\/chunk|range=|preview|thumb|sprite/i;

function kindOf(url, type) {
  const m = url.match(MEDIA);
  const ext = m ? m[1].toLowerCase() : "";
  if (ext === "m3u8" || ext === "mpd" || /mpegurl|dash\+xml/i.test(type || "")) return "stream";
  if (/^(mp3|m4a|aac|ogg|opus|flac|wav)$/.test(ext) || /^audio\//i.test(type || "")) return "audio";
  if (ext || /^video\//i.test(type || "")) return "video";
  return null;
}

function originOf(u) {
  try { return new URL(u).origin; } catch (e) { return ""; }
}

function remember(d, type) {
  const { tabId, url } = d;
  if (tabId < 0 || SKIP.test(url)) return;
  const kind = kindOf(url, type);
  if (!kind) return;
  const list = found.get(tabId) || [];
  const key = url.split("?")[0];
  const h = sent.get(d.requestId) || {};
  const frame = d.documentUrl || d.originUrl || "";
  const entry = {
    url,
    kind,
    // With the real headers known, send only what the browser sent: a made-up referer can itself get a 403.
    referer: h.exact ? h.referer : frame,
    origin: h.exact ? h.origin : originOf(frame),
    cookie: h.cookie || "",
    ua: navigator.userAgent,
    headers: h.headers || null,
    exact: !!h.exact,
    frameId: d.frameId || 0,
  };
  const old = list.find((x) => x.url.split("?")[0] === key);
  if (old) { if ((!old.exact && entry.exact) || (!old.cookie && entry.cookie)) Object.assign(old, entry); return; }
  if (kind === "stream" && list.some((x) => x.kind === "stream")) return; // the first playlist is the master
  list.push(entry);
  if (list.length > 60) list.shift();
  found.set(tabId, list);
  browser.tabs.sendMessage(tabId, { type: "barq-found", count: list.length }).catch(() => {});
}

browser.webRequest.onBeforeRequest.addListener(
  (d) => {
    if (d.type === "main_frame") found.delete(d.tabId);
  },
  { urls: ["<all_urls>"] }
);

// The headers Firefox really sends with each media request.
browser.webRequest.onSendHeaders.addListener(
  (d) => {
    if (d.tabId < 0 || d.type === "main_frame" || d.type === "sub_frame") return;
    if (!MEDIA.test(d.url) && d.type !== "media" && d.type !== "xmlhttprequest") return;
    const get = (n) => ((d.requestHeaders || []).find((x) => x.name.toLowerCase() === n) || {}).value || "";
    // Every header the player really sent, so Barq can send the very same request. Servers that hand out
    // short-lived stream links (403 otherwise) compare more than the referer: accept, sec-fetch-*, custom x- headers.
    const all = {};
    for (const x of d.requestHeaders || []) {
      if (!DROP.test(x.name) && x.value != null) all[x.name] = x.value;
    }
    sent.set(d.requestId, { referer: get("referer"), origin: get("origin"), cookie: get("cookie"), headers: all, exact: true });
    if (sent.size > 400) sent.delete(sent.keys().next().value);
    if (MEDIA.test(d.url)) remember(d, "");
  },
  { urls: ["<all_urls>"] },
  ["requestHeaders"]
);

browser.webRequest.onHeadersReceived.addListener(
  (d) => {
    const ct = (d.responseHeaders || []).find((h) => h.name.toLowerCase() === "content-type");
    if (ct && /^(video|audio)\/|mpegurl|dash\+xml/i.test(ct.value)) remember(d, ct.value);
    sent.delete(d.requestId);
  },
  { urls: ["<all_urls>"], types: ["media", "xmlhttprequest", "other"] },
  ["responseHeaders"]
);

browser.tabs.onRemoved.addListener((id) => found.delete(id));

browser.runtime.onMessage.addListener((msg, sender) => {
  if (msg.type === "barq-list") {
    const tabId = msg.tabId ?? (sender.tab && sender.tab.id);
    return Promise.resolve(found.get(tabId) || []);
  }
});

// Builds the link that hands a found file to Barq. direct=1 starts the download at once.
function barqLink(x, page, title) {
  const q = new URLSearchParams({ url: x.url, title: (title || "").slice(0, 200), page });
  const ref = x.exact ? x.referer : (x.referer || page);
  if (ref) q.set("referer", ref);
  if (x.exact) q.set("exact", "1");
  if (x.headers && Object.keys(x.headers).length) q.set("headers", JSON.stringify(x.headers));
  if (x.kind) { q.set("kind", x.kind); q.set("direct", "1"); }
  if (x.origin) q.set("origin", x.origin);
  if (x.ua) q.set("ua", x.ua);
  if (x.cookie) q.set("cookie", x.cookie);
  return "barq://download?" + q.toString();
}
browser.runtime.onMessage.addListener((msg) => {
  if (msg.type === "barq-link") return Promise.resolve(barqLink(msg.item, msg.page, msg.title));
});

// "Save in Firefox": the frame that played the stream downloads it itself (see grab.js), then it is saved here.
const jobs = new Map(); // job -> {tabId, title}
let jobSeq = 0;
const tell = (tabId, msg) => browser.tabs.sendMessage(tabId, msg, { frameId: 0 }).catch(() => {});
const fileName = (t) => (t || "video").replace(/[\\/:*?"<>|\u0000-\u001f]+/g, " ").replace(/\s+/g, " ").trim().slice(0, 120) || "video";

browser.runtime.onMessage.addListener((msg, sender) => {
  if (msg.type === "barq-grab-start") {
    const tabId = msg.tabId ?? sender.tab.id;
    const job = ++jobSeq;
    jobs.set(job, { tabId, title: msg.title });
    const it = msg.item;
    tell(tabId, { type: "barq-status", pct: 0 });
    browser.tabs.sendMessage(tabId, { type: "barq-grab", job, url: it.url, kind: it.kind }, { frameId: it.frameId || 0 })
      .catch(() => browser.tabs.sendMessage(tabId, { type: "barq-grab", job, url: it.url, kind: it.kind }, { frameId: 0 }))
      .catch((e) => tell(tabId, { type: "barq-status", error: String(e.message || e) }));
    return Promise.resolve(job);
  }
  const j = jobs.get(msg.job);
  if (!j) return;
  if (msg.type === "barq-progress") {
    tell(j.tabId, { type: "barq-status", pct: msg.pct, error: msg.error });
    if (msg.error) jobs.delete(msg.job);
  } else if (msg.type === "barq-save") {
    jobs.delete(msg.job);
    const url = URL.createObjectURL(msg.blob);
    browser.downloads.download({ url, filename: fileName(j.title) + "." + msg.ext })
      .then(() => tell(j.tabId, { type: "barq-status", done: true }))
      .catch((e) => tell(j.tabId, { type: "barq-status", error: String(e.message || e) }))
      .finally(() => setTimeout(() => URL.revokeObjectURL(url), 10 * 60 * 1000));
  }
});
