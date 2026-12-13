// The floating lightning button on every page.
(() => {
  if (window.top !== window || document.getElementById("barq-dl-host")) return;
  const site = location.hostname;

  const BOLT = '<svg viewBox="0 0 256 256" width="26" height="26"><path fill="#fff" d="M150 30 L78 132 H122 L106 176 H86 L128 226 L170 176 H150 L180 104 H136 Z"/></svg>';
  const t = (en, ar, tr) => (navigator.language || "en").startsWith("ar") ? ar : (navigator.language || "").startsWith("tr") ? tr : en;

  // item: {url, kind, referer, origin, cookie, ua}. With a kind, Barq downloads it straight away.
  async function send(item) {
    const href = await browser.runtime.sendMessage({ type: "barq-link", item, page: location.href, title: document.title });
    const a = document.createElement("a");
    a.href = href;
    a.style.display = "none";
    document.body.appendChild(a);
    a.click();
    a.remove();
  }

  browser.storage.local.get("hidden").then(({ hidden }) => {
    if ((hidden || []).includes(site)) return;
    build();
  });

  function build() {
    const host = document.createElement("div");
    host.id = "barq-dl-host";
    host.style.cssText = "all:initial;position:fixed;z-index:2147483647;right:16px;bottom:80px;";
    const root = host.attachShadow({ mode: "closed" });
    root.innerHTML = `
      <style>
        .btn{width:52px;height:52px;border-radius:50%;border:none;background:linear-gradient(135deg,#4f8cff,#7c4dff);
          box-shadow:0 4px 14px rgba(0,0,0,.35);display:flex;align-items:center;justify-content:center;position:relative;opacity:.92}
        .badge{position:absolute;top:-4px;right:-4px;min-width:18px;height:18px;border-radius:9px;background:#ff5d6c;color:#fff;
          font:600 11px system-ui,sans-serif;display:none;align-items:center;justify-content:center;padding:0 4px}
        .panel{position:absolute;right:0;bottom:62px;width:min(86vw,340px);max-height:60vh;overflow:auto;background:#1b1e25;color:#e6e8ee;
          border-radius:16px;box-shadow:0 8px 30px rgba(0,0,0,.45);font:14px system-ui,sans-serif;display:none;padding:6px 0}
        .row{padding:11px 16px;display:block;border-bottom:1px solid #2c313c;cursor:pointer;word-break:break-all}
        .row b{display:block;font-weight:600;margin-bottom:2px;word-break:normal}
        .row small{color:#8b93a5}
        .muted{padding:10px 16px;color:#8b93a5;font-size:12px}
        .hide{padding:10px 16px;color:#8b93a5;font-size:12px;text-decoration:underline;cursor:pointer}
      </style>
      <div class="panel"></div>
      <button class="btn" aria-label="Barq">${BOLT}<span class="badge"></span></button>`;
    const btn = root.querySelector(".btn");
    const badge = root.querySelector(".badge");
    const panel = root.querySelector(".panel");
    let busy = false;

    function row(title, sub, onClick) {
      const r = document.createElement("div");
      r.className = "row";
      const b = document.createElement("b");
      b.textContent = title;
      const s = document.createElement("small");
      s.textContent = sub;
      r.append(b, s);
      r.addEventListener("click", (e) => { e.stopPropagation(); panel.style.display = "none"; onClick(); });
      return r;
    }

    async function open() {
      panel.textContent = "";
      const list = await browser.runtime.sendMessage({ type: "barq-list" });
      const all = [...list];
      Array.from(document.querySelectorAll("video[src],audio[src],video source[src]"))
        .map((v) => v.src).filter((u) => u && /^https?:/.test(u))
        .forEach((u) => { if (!all.some((x) => x.url === u)) all.push({ url: u, kind: "video", referer: location.href }); });
      const pageRow = () => row(t("Look for the video on this page", "البحث عن الفيديو في هذه الصفحة", "Bu sayfada videoyu ara"), document.title || location.href, () => send({ url: location.href }));
      if (!all.length) {
        panel.append(pageRow());
        const m = document.createElement("div");
        m.className = "muted";
        m.textContent = t("Play the video, then tap the button again to see its file.", "شغّل الفيديو ثم اضغط الزر مرة أخرى لرؤية ملفه.", "Videoyu oynat, sonra dosyasını görmek için düğmeye tekrar dokun.");
        panel.append(m);
      } else {
        // The stream the player loaded is almost always the one wanted: offer it first, in one tap.
        const best = all.find((x) => x.kind === "stream") || all[all.length - 1];
        const top = row(t("Download this video", "تنزيل هذا الفيديو", "Bu videoyu indir"), document.title || best.url, () => send(best));
        top.style.background = "#24324d";
        panel.append(top);
        // For sites that refuse outside apps (an error like "403 Forbidden" in Barq): Firefox fetches it itself.
        panel.append(row(t("Save in Firefox (if Barq gets an error)", "الحفظ عبر فايرفوكس (إذا ظهر خطأ في برق)", "Firefox ile kaydet (Barq hata verirse)"),
          t("Downloads here while the page stays open", "يُنزَّل هنا ما دامت الصفحة مفتوحة", "Sayfa açık kaldıkça burada iner"),
          () => browser.runtime.sendMessage({ type: "barq-grab-start", item: best, title: document.title })));
        all.slice().reverse().filter((x) => x !== best).forEach((x) => {
          const label = x.kind === "stream" ? t("Video stream", "بث فيديو", "Video akışı") : x.kind === "audio" ? t("Audio file", "ملف صوتي", "Ses dosyası") : t("Video file", "ملف فيديو", "Video dosyası");
          const name = decodeURIComponent((x.url.split("?")[0].split("/").pop() || x.url)).slice(0, 80);
          panel.append(row(label, name, () => send(x)));
        });
        panel.append(pageRow());
      }
      const hide = document.createElement("div");
      hide.className = "hide";
      hide.textContent = t("Hide the button on ", "إخفاء الزر في ", "Düğmeyi gizle: ") + site;
      hide.addEventListener("click", async () => {
        const { hidden } = await browser.storage.local.get("hidden");
        await browser.storage.local.set({ hidden: [...(hidden || []), site] });
        host.remove();
      });
      panel.append(hide);
      panel.style.display = "block";
    }

    btn.addEventListener("click", (e) => {
      e.stopPropagation();
      if (panel.style.display === "block") panel.style.display = "none"; else open();
    });
    document.addEventListener("click", () => { panel.style.display = "none"; });
    browser.runtime.onMessage.addListener((msg) => {
      if (msg.type === "barq-found" && !busy) { badge.textContent = msg.count; badge.style.display = "flex"; }
      if (msg.type === "barq-status") {
        badge.style.display = "flex";
        if (msg.error) { busy = false; badge.textContent = "!"; alert(t("Barq couldn't save the video: ", "تعذّر على برق حفظ الفيديو: ", "Barq videoyu kaydedemedi: ") + msg.error); }
        else if (msg.done) { busy = false; badge.textContent = "✓"; }
        else { busy = true; badge.textContent = (msg.pct || 0) + "%"; }
      }
    });
    (document.body || document.documentElement).appendChild(host);
  }
})();
