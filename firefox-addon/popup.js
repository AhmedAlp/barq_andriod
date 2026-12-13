// The add-on's entry in Firefox's menu: same choices as the page button, plus showing the button again.
(async () => {
  const [tab] = await browser.tabs.query({ active: true, currentWindow: true });
  const list = document.getElementById("list");
  const t = (en, ar, tr) => (navigator.language || "en").startsWith("ar") ? ar : (navigator.language || "").startsWith("tr") ? tr : en;
  const go = (url) => {
    const q = new URLSearchParams({ url, referer: tab.url, title: (tab.title || "").slice(0, 200) });
    browser.tabs.update(tab.id, { url: "barq://download?" + q.toString() });
    window.close();
  };
  const row = (title, sub, url) => {
    const r = document.createElement("div");
    r.className = "row";
    const b = document.createElement("b"); b.textContent = title;
    const s = document.createElement("small"); s.textContent = sub;
    r.append(b, s);
    r.onclick = () => go(url);
    list.append(r);
  };
  row(t("Download this page's video", "تنزيل فيديو هذه الصفحة", "Bu sayfanın videosunu indir"), tab.title || tab.url, tab.url);
  const found = await browser.runtime.sendMessage({ type: "barq-list", tabId: tab.id });
  found.slice().reverse().forEach((x) => row(x.kind, decodeURIComponent(x.url.split("?")[0].split("/").pop() || x.url).slice(0, 80), x.url));
  const host = new URL(tab.url).hostname;
  const { hidden } = await browser.storage.local.get("hidden");
  if ((hidden || []).includes(host)) {
    const on = document.createElement("div");
    on.className = "on";
    on.textContent = t("Show the button on this site again", "إظهار الزر في هذا الموقع مجددًا", "Düğmeyi bu sitede yeniden göster");
    on.onclick = async () => { await browser.storage.local.set({ hidden: hidden.filter((h) => h !== host) }); browser.tabs.reload(tab.id); window.close(); };
    list.append(on);
  }
})();
