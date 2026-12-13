// Remembers the video, music and stream files each tab loads, so the Barq button can offer them.
const found = new Map(); // tabId -> [{url, kind}]
const MEDIA = /\.(mp4|m4v|webm|mkv|mov|3gp|mp3|m4a|aac|ogg|opus|flac|wav|m3u8|mpd)(\?|$)/i;
const SKIP = /googlevideo\.com|\/seg[-_]?\d|\/frag|\/chunk|range=|preview|thumb|sprite/i;

function kindOf(url, type) {
  const m = url.match(MEDIA);
  const ext = m ? m[1].toLowerCase() : "";
  if (ext === "m3u8" || ext === "mpd" || /mpegurl|dash\+xml/i.test(type || "")) return "stream";
  if (/^(mp3|m4a|aac|ogg|opus|flac|wav)$/.test(ext) || /^audio\//i.test(type || "")) return "audio";
  if (ext || /^video\//i.test(type || "")) return "video";
  return null;
}

function remember(tabId, url, type) {
  if (tabId < 0 || SKIP.test(url)) return;
  const kind = kindOf(url, type);
  if (!kind) return;
  const list = found.get(tabId) || [];
  const key = url.split("?")[0];
  if (list.some((x) => x.url.split("?")[0] === key)) return;
  if (kind === "stream" && list.some((x) => x.kind === "stream")) return; // the first playlist is the master
  list.push({ url, kind });
  if (list.length > 60) list.shift();
  found.set(tabId, list);
  browser.tabs.sendMessage(tabId, { type: "barq-found", count: list.length }).catch(() => {});
}

browser.webRequest.onBeforeRequest.addListener(
  (d) => {
    if (d.type === "main_frame") found.delete(d.tabId);
    else remember(d.tabId, d.url, "");
  },
  { urls: ["<all_urls>"] }
);

browser.webRequest.onHeadersReceived.addListener(
  (d) => {
    const ct = (d.responseHeaders || []).find((h) => h.name.toLowerCase() === "content-type");
    if (ct && /^(video|audio)\/|mpegurl|dash\+xml/i.test(ct.value)) remember(d.tabId, d.url, ct.value);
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
