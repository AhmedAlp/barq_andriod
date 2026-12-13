// The add-on's entry in Firefox's menu: same choices as the page button, plus showing the button again.
(async () => {
  const [tab] = await browser.tabs.query({ active: true, currentWindow: true });
  const list = document.getElementById("list");
  const t = (en, ar, tr) => (navigator.language || "en").startsWith("ar") ? ar : (navigator.language || "").startsWith("tr") ? tr : en;
  const go = async (item) => {
    const url = await browser.runtime.sendMessage({ type: "barq-link", item, page: tab.url, title: tab.title });
    browser.tabs.update(tab.id, { url });
    window.close();
  };
  const row = (title, sub, item) => {
    const r = document.createElement("div");
    r.className = "row";
    const b = document.createElement("b"); b.textContent = title;
    const s = document.createElement("small"); s.textContent = sub;
    r.append(b, s);
    r.onclick = () => go(item);
    list.append(r);
  };
  const found = await browser.runtime.sendMessage({ type: "barq-list", tabId: tab.id });
  const best = found.find((x) => x.kind === "stream") || found[found.length - 1];
  if (best) row(t("Download this video", "تنزيل هذا الفيديو", "Bu videoyu indir"), tab.title || best.url, best);
  if (best) {
    const r = document.createElement("div");
    r.className = "row";
    const b = document.createElement("b"); b.textContent = t("Save in Firefox (if Barq gets an error)", "الحفظ عبر فايرفوكس (إذا ظهر خطأ في برق)", "Firefox ile kaydet (Barq hata verirse)");
    const s = document.createElement("small"); s.textContent = t("Progress shows on the page's Barq button", "يظهر التقدّم على زر برق في الصفحة", "İlerleme sayfadaki Barq düğmesinde görünür");
    r.append(b, s);
    r.onclick = async () => { await browser.runtime.sendMessage({ type: "barq-grab-start", item: best, title: tab.title, tabId: tab.id }); window.close(); };
    list.append(r);
  }
  found.slice().reverse().filter((x) => x !== best).forEach((x) => row(x.kind, decodeURIComponent(x.url.split("?")[0].split("/").pop() || x.url).slice(0, 80), x));
  row(t("Look for the video on this page", "البحث عن الفيديو في هذه الصفحة", "Bu sayfada videoyu ara"), tab.title || tab.url, { url: tab.url });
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
