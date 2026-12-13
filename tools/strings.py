#!/usr/bin/env python3
"""Source of every UI text in English, Arabic and Turkish.

Edit this file, then run `python3 tools/strings.py` to rewrite
app/src/main/res/values*/strings.xml. Every key must have all three languages,
otherwise the script stops (like the desktop app's tests/test_i18n.py).
"""
import os
import sys

S = {
    "app_name": ("Barq", "برق", "Barq"),
    "share_label": ("Download with Barq", "التنزيل باستخدام برق", "Barq ile indir"),
    "tile_label": ("Download copied link", "تنزيل الرابط المنسوخ", "Kopyalanan bağlantıyı indir"),
    "widget_desc": ("What's downloading, and a button for the copied link", "ما يجري تنزيله، وزر لتنزيل الرابط المنسوخ", "İnenler ve kopyalanan bağlantı için bir düğme"),
    "widget_idle": ("Nothing downloading", "لا يوجد تنزيل الآن", "Şu an inen bir şey yok"),
    "widget_paste": ("Download copied link", "تنزيل الرابط المنسوخ", "Kopyalanan bağlantıyı indir"),
    "ch_progress": ("Download progress", "تقدّم التنزيل", "İndirme ilerlemesi"),
    "ch_done": ("Finished downloads", "التنزيلات المكتملة", "Biten indirmeler"),
    "ch_follow": ("Auto-follow", "المتابعة التلقائية", "Otomatik takip"),
    "about": ("Barq for Android · Barq means lightning", "برق لأندرويد", "Android için Barq · Barq, şimşek demek"),
    "add_follow": ("Follow a channel, feed or page", "متابعة قناة أو موجز أو صفحة", "Kanal, akış veya sayfa takip et"),
    "added": ("Added", "أُضيف", "Eklendi"),
    "at_once_n": ("Downloads at once: %1$d", "عدد التنزيلات معًا: %1$d", "Aynı anda indirme: %1$d"),
    "audio_m4a": ("Audio (M4A)", "صوت (M4A)", "Ses (M4A)"),
    "audio_mp3": ("Audio (MP3)", "صوت (MP3)", "Ses (MP3)"),
    "audio_only": ("Audio only", "الصوت فقط", "Yalnızca ses"),
    "auto_app_update": ("Check for Barq updates", "التحقق من تحديثات برق", "Barq güncellemelerini denetle"),
    "auto_follow": ("Auto-follow", "المتابعة التلقائية", "Otomatik takip"),
    "auto_ytdlp": ("Keep video support up to date", "إبقاء دعم الفيديو محدّثًا", "Video desteğini güncel tut"),
    "back": ("Back", "رجوع", "Geri"),
    "background_title": ("Let Barq run in the background", "السماح لبرق بالعمل في الخلفية", "Barq arka planda çalışabilsin"),
    "background_desc": ("Tap to allow, so auto-follow can start downloads while the app is closed", "اضغط للسماح، كي تبدأ المتابعة التلقائية التنزيلات والتطبيق مغلق", "Dokun ve izin ver; otomatik takip, uygulama kapalıyken de indirmeye başlayabilsin"),
    "background_ok": ("Allowed", "مسموح", "İzin verildi"),
    "best": ("Best", "الأفضل", "En iyi"),
    "cancel": ("Cancel", "إلغاء", "İptal"),
    "cat_compressed": ("Compressed", "مضغوطة", "Sıkıştırılmış"),
    "cat_documents": ("Documents", "مستندات", "Belgeler"),
    "cat_images": ("Images", "صور", "Resimler"),
    "cat_music": ("Music", "موسيقى", "Müzik"),
    "cat_other": ("Other", "أخرى", "Diğer"),
    "cat_programs": ("Apps", "تطبيقات", "Uygulamalar"),
    "cat_video": ("Video", "فيديو", "Video"),
    "charging_only": ("Only while charging", "أثناء الشحن فقط", "Yalnızca şarj olurken"),
    "charging_only_desc": ("Downloads wait until the phone is plugged in", "تنتظر التنزيلات حتى يُوصَل الهاتف بالشاحن", "İndirmeler telefon şarja takılana kadar bekler"),
    "check_app_update": ("Check for update", "التحقق من وجود تحديث", "Güncellemeyi denetle"),
    "check_every": ("Check every", "التحقق كل", "Denetleme sıklığı"),
    "check_now": ("Check now", "تحقق الآن", "Şimdi denetle"),
    "checking_link": ("Checking the link…", "جارٍ فحص الرابط…", "Bağlantı kontrol ediliyor…"),
    "clear_history": ("Clear history", "مسح السجل", "Geçmişi temizle"),
    "clip_title": ("Download the copied link?", "تنزيل الرابط المنسوخ؟", "Kopyalanan bağlantı indirilsin mi?"),
    "clipboard_offer": ("Offer to download links I copy", "اعرض تنزيل الروابط التي أنسخها", "Kopyaladığım bağlantıları indirmeyi öner"),
    "connections": ("Connections", "الاتصالات", "Bağlantılar"),
    "connections_n": ("Connections per download: %1$d", "الاتصالات لكل تنزيل: %1$d", "İndirme başına bağlantı: %1$d"),
    "copied": ("Link copied", "نُسخ الرابط", "Bağlantı kopyalandı"),
    "copy_link": ("Copy link", "نسخ الرابط", "Bağlantıyı kopyala"),
    "default_quality": ("Default quality", "الجودة الافتراضية", "Varsayılan kalite"),
    "delete": ("Delete", "حذف", "Sil"),
    "delete_files_too": ("Also delete the files", "حذف الملفات أيضًا", "Dosyaları da sil"),
    "dismiss": ("Dismiss", "تجاهل", "Kapat"),
    "download": ("Download", "تنزيل", "İndir"),
    "download_again": ("Download again", "نزّل مرة أخرى", "Tekrar indir"),
    "download_done": ("Download finished", "اكتمل التنزيل", "İndirme bitti"),
    "download_failed": ("Download failed", "فشل التنزيل", "İndirme başarısız"),
    "downloading_update": ("Downloading… %1$d%%", "جارٍ التنزيل… %1$d%%", "İndiriliyor… %%%1$d"),
    "duplicate_warning": ("You already downloaded this link (%1$s).", "سبق أن نزّلت هذا الرابط (%1$s).", "Bu bağlantıyı zaten indirdin (%1$s)."),
    "earlier": ("Earlier", "أقدم", "Daha önce"),
    "empty_filter": ("Nothing here", "لا شيء هنا", "Burada bir şey yok"),
    "empty_hint": ("Tap + to paste a link, or share a link to Barq from any app: files, YouTube and other video sites.", "اضغط + للصق رابط، أو شارك رابطًا مع برق من أي تطبيق: ملفات، يوتيوب ومواقع الفيديو الأخرى.", "Bağlantı yapıştırmak için + simgesine dokun ya da herhangi bir uygulamadan Barq ile paylaş: dosyalar, YouTube ve diğer video siteleri."),
    "empty_title": ("No downloads yet", "لا توجد تنزيلات بعد", "Henüz indirme yok"),
    "every_n_hours": ("every %1$d h", "كل %1$d س", "%1$d saatte bir"),
    "f_active": ("Unfinished", "غير المكتملة", "Bitmeyenler"),
    "f_all": ("All", "الكل", "Tümü"),
    "f_done": ("Completed", "المكتملة", "Tamamlananlar"),
    "f_failed": ("Failed", "الفاشلة", "Başarısız"),
    "fewer_options": ("Fewer options", "خيارات أقل", "Daha az seçenek"),
    "file_missing": ("The file is gone", "الملف غير موجود", "Dosya bulunamadı"),
    "finished": ("Finished", "انتهى", "Bitti"),
    "first_check_note": ("The first check only remembers what's already there. New items download after that.", "الفحص الأول يتذكر الموجود فقط، والعناصر الجديدة تُنزَّل بعده.", "İlk denetim yalnızca mevcut olanları hatırlar. Yeni öğeler ondan sonra iner."),
    "fix_video": ("Fix seeking", "إصلاح التقديم", "Atlamayı düzelt"),
    "fix_videos": ("Fix videos that freeze when skipping", "إصلاح الفيديوهات التي تتجمد عند التقديم", "Atlarken donan videoları düzelt"),
    "fix_videos_desc": ("Moves the video index to the front with ffmpeg, no quality loss", "ينقل فهرس الفيديو إلى البداية بـ ffmpeg دون فقدان الجودة", "Video dizinini ffmpeg ile başa taşır, kalite kaybı olmaz"),
    "fixing_video": ("Fixing the video for smooth seeking…", "جارٍ إصلاح الفيديو ليعمل التقديم بسلاسة…", "Video, akıcı atlama için düzeltiliyor…"),
    "follow": ("Follow", "متابعة", "Takip et"),
    "follow_empty_hint": ("Follow a YouTube channel or playlist, a podcast or RSS feed, or watch any web page (for example a series page). New items download by themselves.", "تابع قناة أو قائمة تشغيل على يوتيوب، أو بودكاست أو موجز RSS، أو راقب أي صفحة ويب (مثل صفحة مسلسل). العناصر الجديدة تُنزَّل تلقائيًا.", "Bir YouTube kanalını veya oynatma listesini, podcast'i ya da RSS akışını takip et veya herhangi bir web sayfasını izle (ör. bir dizi sayfası). Yeniler kendiliğinden iner."),
    "follow_empty_title": ("Nothing followed yet", "لا توجد متابعات بعد", "Henüz takip edilen yok"),
    "follow_url": ("Channel, feed or page link", "رابط القناة أو الموجز أو الصفحة", "Kanal, akış veya sayfa bağlantısı"),
    "group_by_day": ("Group the list by day", "تجميع القائمة حسب اليوم", "Listeyi güne göre grupla"),
    "history": ("History", "السجل", "Geçmiş"),
    "install": ("Install", "تثبيت", "Yükle"),
    "kind": ("Type", "النوع", "Tür"),
    "kind_channel": ("Channel / playlist", "قناة / قائمة تشغيل", "Kanal / liste"),
    "kind_feed": ("Feed / podcast", "موجز / بودكاست", "Akış / podcast"),
    "kind_file": ("File", "ملف", "Dosya"),
    "kind_page": ("Any web page", "أي صفحة ويب", "Herhangi bir sayfa"),
    "kind_video": ("Video site", "موقع فيديو", "Video sitesi"),
    "lang_system": ("Phone language", "لغة الهاتف", "Telefonun dili"),
    "language": ("Language", "اللغة", "Dil"),
    "last_check": ("checked %1$s", "آخر فحص %1$s", "son denetim %1$s"),
    "later": ("Later", "لاحقًا", "Sonra"),
    "left": ("%1$s left", "متبقٍ %1$s", "%1$s kaldı"),
    "link": ("Link", "الرابط", "Bağlantı"),
    "link_failed": ("Couldn't open the link: %1$s", "تعذّر فتح الرابط: %1$s", "Bağlantı açılamadı: %1$s"),
    "link_filter": ("Link filter (optional)", "مرشّح الروابط (اختياري)", "Bağlantı filtresi (isteğe bağlı)"),
    "link_filter_hint": ("episode, s02, -trailer", "حلقة, episode, -trailer", "bölüm, s02, -fragman"),
    "link_hint": ("File, video page, YouTube, playlist…", "ملف، صفحة فيديو، يوتيوب، قائمة تشغيل…", "Dosya, video sayfası, YouTube, liste…"),
    "more_options": ("More options", "خيارات أكثر", "Daha fazla seçenek"),
    "n_hours_short": ("%1$d h", "%1$d س", "%1$d sa"),
    "never": ("never", "أبدًا", "hiç"),
    "new_download": ("New download", "تنزيل جديد", "Yeni indirme"),
    "no_video_on_page": ("This is a web page and no video was found on it. You can watch it for new links instead.", "هذه صفحة ويب ولم يُعثر فيها على فيديو. يمكنك مراقبتها لاكتشاف الروابط الجديدة.", "Bu bir web sayfası ve üzerinde video bulunamadı. Bunun yerine yeni bağlantılar için izleyebilirsin."),
    "not_resumable": ("can't resume", "لا يمكن الاستئناف", "devam ettirilemez"),
    "notify_done": ("Notify when a download finishes", "إشعار عند انتهاء التنزيل", "İndirme bitince bildir"),
    "open": ("Open", "فتح", "Aç"),
    "paste": ("Paste", "لصق", "Yapıştır"),
    "pause": ("Pause", "إيقاف مؤقت", "Duraklat"),
    "pause_all": ("Pause all", "إيقاف الكل", "Tümünü duraklat"),
    "quality": ("QUALITY", "الجودة", "KALİTE"),
    "resumable": ("resumable", "قابل للاستئناف", "devam ettirilebilir"),
    "resume": ("Resume", "استئناف", "Devam et"),
    "retry": ("Retry", "إعادة المحاولة", "Yeniden dene"),
    "s_downloads": ("Downloads", "التنزيلات", "İndirmeler"),
    "s_general": ("General", "عام", "Genel"),
    "s_phone": ("Phone", "الهاتف", "Telefon"),
    "s_updates": ("Updates", "التحديثات", "Güncellemeler"),
    "s_video": ("Video sites", "مواقع الفيديو", "Video siteleri"),
    "save_as": ("Save as", "حفظ باسم", "Farklı kaydet"),
    "saved_in": ("Saved in", "محفوظ في", "Kaydedildiği yer"),
    "search": ("Search", "بحث", "Ara"),
    "search_hint": ("Search downloads", "ابحث في التنزيلات", "İndirmelerde ara"),
    "search_history": ("Search history", "ابحث في السجل", "Geçmişte ara"),
    "select_all": ("Select all", "تحديد الكل", "Tümünü seç"),
    "settings": ("Settings", "الإعدادات", "Ayarlar"),
    "share": ("Share", "مشاركة", "Paylaş"),
    "show": ("Show", "عرض", "Göster"),
    "show_in_gallery": ("Show videos and pictures in the gallery", "إظهار الفيديوهات والصور في المعرض", "Videoları ve resimleri galeride göster"),
    "size": ("Size", "الحجم", "Boyut"),
    "size_unknown": ("size unknown", "الحجم غير معروف", "boyut bilinmiyor"),
    "sort_by_type": ("Sort into folders by type", "الترتيب في مجلدات حسب النوع", "Türe göre klasörlere ayır"),
    "speed": ("Speed", "السرعة", "Hız"),
    "speed_limit_n": ("Speed limit: %1$s", "حد السرعة: %1$s", "Hız sınırı: %1$s"),
    "speed_limit_none": ("Speed limit: none", "حد السرعة: بلا حد", "Hız sınırı: yok"),
    "speed_now": ("Speed now", "السرعة الآن", "Şu anki hız"),
    "st_paused": ("Paused", "متوقف مؤقتًا", "Duraklatıldı"),
    "st_queued": ("Waiting in the queue", "في قائمة الانتظار", "Kuyrukta bekliyor"),
    "st_waiting": ("Waiting for Wi-Fi or charger", "بانتظار الواي فاي أو الشاحن", "Wi-Fi veya şarj bekleniyor"),
    "start_first": ("Start first", "ابدأه أولًا", "Önce başlat"),
    "stat_active": ("Active", "نشطة", "Etkin"),
    "stat_today": ("Today", "اليوم", "Bugün"),
    "tap_to_start": ("Tap to start the downloads", "اضغط لبدء التنزيلات", "İndirmeleri başlatmak için dokun"),
    "tap_to_start_title": ("Downloads are waiting", "التنزيلات بالانتظار", "İndirmeler bekliyor"),
    "test": ("Test", "اختبار", "Dene"),
    "testing": ("Testing…", "جارٍ الاختبار…", "Deneniyor…"),
    "theme": ("Theme", "المظهر", "Tema"),
    "theme_dark": ("Dark", "داكن", "Koyu"),
    "theme_light": ("Light", "فاتح", "Açık"),
    "theme_system": ("Same as phone", "مثل الهاتف", "Telefonla aynı"),
    "today": ("Today", "اليوم", "Bugün"),
    "up_to_date": ("Already up to date", "محدّث بالفعل", "Zaten güncel"),
    "update_available": ("Barq %1$s is available", "يتوفر برق %1$s", "Barq %1$s çıktı"),
    "update_failed": ("Couldn't check for updates", "تعذّر التحقق من التحديثات", "Güncellemeler denetlenemedi"),
    "update_ytdlp": ("Update video support", "تحديث دعم الفيديو", "Video desteğini güncelle"),
    "updating": ("Updating…", "جارٍ التحديث…", "Güncelleniyor…"),
    "version_n": ("Version %1$s", "الإصدار %1$s", "Sürüm %1$s"),
    "video_failed": ("Couldn't read this video", "تعذّرت قراءة هذا الفيديو", "Bu video okunamadı"),
    "waiting_charging": ("Waiting for the charger", "بانتظار الشاحن", "Şarj aleti bekleniyor"),
    "waiting_offline": ("Waiting for internet", "بانتظار الاتصال بالإنترنت", "İnternet bekleniyor"),
    "waiting_wifi": ("Waiting for Wi-Fi", "بانتظار الواي فاي", "Wi-Fi bekleniyor"),
    "watch_page_help": ("Barq checks the page and downloads every new link. Leave the filter empty to watch the page's main list.", "يفحص برق الصفحة وينزّل كل رابط جديد. اترك المرشّح فارغًا لمراقبة القائمة الرئيسية في الصفحة.", "Barq sayfayı denetler ve her yeni bağlantıyı indirir. Sayfanın ana listesini izlemek için filtreyi boş bırak."),
    "watch_this_page": ("Watch this page for new links", "مراقبة هذه الصفحة للروابط الجديدة", "Bu sayfayı yeni bağlantılar için izle"),
    "website": ("Website", "الموقع", "Site"),
    "wifi_only": ("Wi-Fi only", "عبر الواي فاي فقط", "Yalnızca Wi-Fi"),
    "wifi_only_desc": ("Downloads pause on mobile data and continue on Wi-Fi", "تتوقف التنزيلات على بيانات الجوال وتكمل على الواي فاي", "İndirmeler mobil veride durur, Wi-Fi'da devam eder"),
    "yesterday": ("Yesterday", "أمس", "Dün"),
    "ytdlp_updated": ("Video support updated", "حُدّث دعم الفيديو", "Video desteği güncellendi"),
    "ytdlp_version": ("yt-dlp %1$s", "yt-dlp %1$s", "yt-dlp %1$s"),
    "downloading_x": ("Downloading %1$s", "جارٍ تنزيل %1$s", "%1$s indiriliyor"),
    "browser_hint": ("Search or type a link", "ابحث أو اكتب رابطًا", "Ara veya bağlantı yaz"),
    "browser_short": ("Browser", "المتصفح", "Tarayıcı"),
    "browser_open": ("Open the Barq browser", "افتح متصفح برق", "Barq tarayıcısını aç"),
    "browser_title": ("Barq browser", "متصفح برق", "Barq tarayıcısı"),
    "browser_desc": ("Browse any site. When a page plays a video or music, tap the lightning button to download it. Sites you sign in to here also work for downloads and auto-follow.", "تصفّح أي موقع. عندما تشغّل صفحة فيديو أو موسيقى، اضغط زر البرق لتنزيلها. المواقع التي تسجّل الدخول إليها هنا تعمل أيضًا مع التنزيلات والمتابعة التلقائية.", "Herhangi bir siteyi gez. Sayfa video ya da müzik oynattığında indirmek için şimşek düğmesine dokun. Burada oturum açtığın siteler indirmelerde ve otomatik takipte de çalışır."),
    "reload": ("Reload", "إعادة التحميل", "Yenile"),
    "go_back": ("Back", "للخلف", "Geri"),
    "go_forward": ("Forward", "للأمام", "İleri"),
    "watching_page": ("Barq is watching this page for new links", "يراقب برق هذه الصفحة للروابط الجديدة", "Barq bu sayfayı yeni bağlantılar için izliyor"),
    "this_image": ("Image", "صورة", "Resim"),
    "this_link": ("Link", "رابط", "Bağlantı"),
    "on_this_page": ("Download from this page", "التنزيل من هذه الصفحة", "Bu sayfadan indir"),
    "page_video": ("This page's video (choose quality)", "فيديو هذه الصفحة (اختر الجودة)", "Bu sayfanın videosu (kalite seç)"),
    "found_stream": ("Video stream", "بث فيديو", "Video akışı"),
    "found_audio": ("Audio file", "ملف صوتي", "Ses dosyası"),
    "found_video": ("Video file", "ملف فيديو", "Video dosyası"),
    "found_none": ("Nothing playing yet. Start the video on the page, then tap the button again.", "لا شيء قيد التشغيل بعد. شغّل الفيديو في الصفحة ثم اضغط الزر مرة أخرى.", "Henüz oynayan bir şey yok. Sayfadaki videoyu başlat, sonra düğmeye tekrar dokun."),
}

# Plurals: English one/other, Arabic zero/one/two/few/many/other, Turkish one/other.
P = {
    "n_found": (("%1$d found on the page", "%1$d found on the page"),
                ("لم يُعثر على شيء", "عُثر على عنصر واحد", "عُثر على عنصرين", "عُثر على %1$d عناصر", "عُثر على %1$d عنصرًا", "عُثر على %1$d عنصر"),
                ("Sayfada %1$d öğe bulundu", "Sayfada %1$d öğe bulundu")),
    "delete_n": (("Delete %1$d download?", "Delete %1$d downloads?"),
                 ("حذف %1$d تنزيلات؟", "حذف التنزيل؟", "حذف التنزيلين؟", "حذف %1$d تنزيلات؟", "حذف %1$d تنزيلًا؟", "حذف %1$d تنزيل؟"),
                 ("%1$d indirme silinsin mi?", "%1$d indirme silinsin mi?")),
    "n_downloaded": (("%1$d downloaded", "%1$d downloaded"),
                     ("لم يُنزَّل شيء", "نُزّل واحد", "نُزّل اثنان", "نُزّل %1$d", "نُزّل %1$d", "نُزّل %1$d"),
                     ("%1$d indirildi", "%1$d indirildi")),
    "n_downloading": (("%1$d downloading", "%1$d downloading"),
                      ("لا تنزيلات", "تنزيل واحد جارٍ", "تنزيلان جاريان", "%1$d تنزيلات جارية", "%1$d تنزيلًا جاريًا", "%1$d تنزيل جارٍ"),
                      ("%1$d iniyor", "%1$d iniyor")),
    "n_new_found": (("%1$d new item found", "%1$d new items found"),
                    ("لا جديد", "عُثر على عنصر جديد", "عُثر على عنصرين جديدين", "عُثر على %1$d عناصر جديدة", "عُثر على %1$d عنصرًا جديدًا", "عُثر على %1$d عنصر جديد"),
                    ("%1$d yeni öğe bulundu", "%1$d yeni öğe bulundu")),
    "n_queued": (("%1$d waiting", "%1$d waiting"),
                 ("لا شيء بالانتظار", "واحد بالانتظار", "اثنان بالانتظار", "%1$d بالانتظار", "%1$d بالانتظار", "%1$d بالانتظار"),
                 ("%1$d bekliyor", "%1$d bekliyor")),
    "n_selected": (("%1$d selected", "%1$d selected"),
                   ("لا شيء محدد", "واحد محدد", "اثنان محددان", "%1$d محددة", "%1$d محددًا", "%1$d محدد"),
                   ("%1$d seçili", "%1$d seçili")),
    "playlist_n": (("Download all %1$d videos", "Download all %1$d videos"),
                   ("لا فيديوهات", "تنزيل الفيديو", "تنزيل الفيديوهين", "تنزيل الفيديوهات الـ%1$d", "تنزيل الفيديوهات الـ%1$d", "تنزيل الفيديوهات الـ%1$d"),
                   ("%1$d videonun hepsini indir", "%1$d videonun hepsini indir")),
    "test_found": (("%1$d link to watch on “%2$s”", "%1$d links to watch on “%2$s”"),
                   ("لا روابط في «%2$s»", "رابط واحد للمراقبة في «%2$s»", "رابطان للمراقبة في «%2$s»", "%1$d روابط للمراقبة في «%2$s»", "%1$d رابطًا للمراقبة في «%2$s»", "%1$d رابط للمراقبة في «%2$s»"),
                   ("“%2$s” sayfasında izlenecek %1$d bağlantı", "“%2$s” sayfasında izlenecek %1$d bağlantı")),
}

AR_Q = ("zero", "one", "two", "few", "many", "other")


def esc(t: str) -> str:
    t = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    t = t.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"')
    if t.startswith("@") or t.startswith("?"):
        t = "\\" + t
    return t


def write(lang_index: int, folder: str) -> None:
    out = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Generated by tools/strings.py: edit that file, not this one. -->", "<resources>"]
    for k, v in S.items():
        if len(v) != 3 or not all(v):
            sys.exit(f"missing translation for {k}")
        out.append(f'    <string name="{k}">{esc(v[lang_index])}</string>')
    for k, v in P.items():
        forms = v[lang_index]
        qs = AR_Q if lang_index == 1 else ("one", "other")
        if len(forms) != len(qs):
            sys.exit(f"plural {k}: expected {len(qs)} forms")
        out.append(f'    <plurals name="{k}">')
        for q, f in zip(qs, forms):
            out.append(f'        <item quantity="{q}">{esc(f)}</item>')
        out.append("    </plurals>")
    out.append("</resources>")
    path = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", folder, "strings.xml")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


if __name__ == "__main__":
    write(0, "values")
    write(1, "values-ar")
    write(2, "values-tr")
    print(f"{len(S)} strings, {len(P)} plurals in 3 languages")
