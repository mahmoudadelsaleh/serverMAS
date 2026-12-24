package com.mas.server

object WebTemplates {

    fun loginPage(title: String, mode: ThemeMode, allowGuest: Boolean, err: String? = null): String {
        val errHtml = if (!err.isNullOrBlank()) """<div class="err">${esc(err)}</div>""" else ""
        val guestHtml = if (allowGuest) {
            """
            <div class="divider">أو</div>
            <a class="btn guest" href="/guest">دخول سريع كزائر (بدون كلمة مرور)</a>
            """
        } else ""

        val (badge, subtitle, heroAccent) = when (mode) {
            ThemeMode.HOTSPOT -> Triple("بوابة الهوت سبوت", "اتصلت بالشبكة المحلية بنجاح — اختر طريقة الدخول لبدء التصفح", "#f59e0b")
            ThemeMode.MAGAZINE -> Triple("المجلة الرقمية", "عدد محلي مباشر من الصور والمقالات والوسائط", "#ec4899")
            ThemeMode.PRO_SITE -> Triple("MAS Broadcast", "منصة بث ومشاركة ملفات فورية عبر الشبكة المحلية", "#38bdf8")
        }

        return """
        <!doctype html>
        <html lang="ar" dir="rtl">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <title>${esc(title)}</title>
          <style>
            *{box-sizing:border-box}
            body{margin:0;min-height:100vh;display:grid;place-items:center;padding:18px;font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;background:radial-gradient(circle at 20% 0%,#162b52,#070c17 65%);color:#eef4ff}
            .box{width:100%;max-width:440px;background:rgba(13,22,42,.92);border:1px solid #263b63;border-radius:22px;padding:26px;box-shadow:0 24px 70px rgba(0,0,0,.5)}
            .badge{display:inline-flex;align-items:center;gap:8px;padding:5px 12px;border-radius:999px;font-size:12px;font-weight:700;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.14);color:$heroAccent}
            .dot{width:8px;height:8px;border-radius:50%;background:$heroAccent;box-shadow:0 0 10px $heroAccent}
            h1{margin:14px 0 6px;font-size:24px}
            p{margin:0 0 18px;color:#9fb2d4;font-size:14px;line-height:1.6}
            label{display:block;font-size:13px;color:#cbd5e1;margin:12px 0 6px}
            input{width:100%;padding:12px 14px;border-radius:12px;border:1px solid #2c436e;background:#070e1c;color:#fff;font-size:14px;outline:none}
            input:focus{border-color:$heroAccent}
            .btn{display:block;width:100%;text-align:center;text-decoration:none;padding:13px;border-radius:12px;border:none;font-weight:800;font-size:15px;cursor:pointer;margin-top:16px;background:linear-gradient(135deg,#0284c7,$heroAccent);color:#06101f}
            .btn.guest{background:#13223d;color:#eef4ff;border:1px solid #314b7a;margin-top:0;font-weight:700}
            .divider{text-align:center;color:#7f95ba;font-size:12px;margin:16px 0 12px;position:relative}
            .err{background:rgba(239,68,68,.16);border:1px solid rgba(239,68,68,.45);color:#fecaca;padding:10px 12px;border-radius:12px;font-size:13px;margin-bottom:12px}
          </style>
        </head>
        <body>
          <div class="box">
            <span class="badge"><span class="dot"></span>$badge</span>
            <h1>${esc(title)}</h1>
            <p>$subtitle</p>
            $errHtml
            <form method="post" action="/login">
              <label>اسم المستخدم</label>
              <input name="username" required autocomplete="username" placeholder="مثال: admin">
              <label>كلمة المرور</label>
              <input name="password" type="password" required autocomplete="current-password" placeholder="••••••••">
              <button class="btn" type="submit">دخول إلى المنصة</button>
            </form>
            $guestHtml
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    fun portalPage(title: String, mode: ThemeMode, user: String, items: List<MediaItem>): String {
        val (themeClass, heroTitle, heroDesc, badgeText) = when (mode) {
            ThemeMode.HOTSPOT -> Quad(
                "t-hotspot",
                "أهلاً بك على شبكة الهوت سبوت",
                "تم تفعيل اتصالك المحلي بنجاح. استعرض الملفات المتاحة أو حمّلها مباشرة من جهاز البث.",
                "HOTSPOT PORTAL"
            )
            ThemeMode.MAGAZINE -> Quad(
                "t-magazine",
                "المجلة اليومية المباشرة",
                "مختارات مرئية ومسموعة ومستندات منشورة لحظيًا من السيرفر.",
                "MAGAZINE EDITION"
            )
            ThemeMode.PRO_SITE -> Quad(
                "t-pro",
                "مرحباً بك في $title",
                "بوابة مشاركة وسائط فورية: فيديو، صور، صوت، نصوص، وملفات مضغوطة بصلاحيات مخصصة.",
                "LIVE BROADCAST"
            )
        }

        val cardsHtml = if (items.isEmpty()) {
            """
            <div class="welcome-empty">
              <div class="icon">📡</div>
              <h3>السيرفر جاهز ويستقبلك</h3>
              <p>لا توجد ملفات مخصصة لحسابك الآن، أو لم يضف صاحب السيرفر محتوى بعد. حدّث الصفحة بعد إضافة الملفات.</p>
              <a class="chip" href="/">تحديث الآن</a>
            </div>
            """.trimIndent()
        } else {
            items.joinToString("\n") { m ->
                val url = "/media/${m.id}"
                val mime = m.mimeType.lowercase()
                val sizeLabel = formatSize(m.sizeBytes)
                val kind = when {
                    mime.startsWith("video/") -> "video"
                    mime.startsWith("image/") -> "image"
                    mime.startsWith("audio/") -> "audio"
                    mime.startsWith("text/") || m.fileName.endsWith(".txt", true) -> "text"
                    else -> "archive"
                }
                val preview = when (kind) {
                    "image" -> """<img src="$url" loading="lazy" alt="${esc(m.title)}">"""
                    "video" -> """<video src="$url" controls preload="metadata" playsinline></video>"""
                    "audio" -> """<div class="audio-wrap"><div class="audio-lbl">🎵 تشغيل صوتي</div><audio src="$url" controls preload="metadata"></audio></div>"""
                    "text" -> """<iframe class="text-frame" src="$url" loading="lazy"></iframe>"""
                    else -> """<div class="archive-box"><span class="big-ico">📦</span><strong>${esc(m.fileName)}</strong></div>"""
                }
                val accessTag = if (m.publicAccess) "عام" else "مخصص"
                """
                <article class="card" data-kind="$kind" data-name="${esc((m.title + " " + m.fileName).lowercase())}">
                  <div class="media">$preview</div>
                  <div class="body">
                    <div class="tags">
                      <span class="tag">$kind</span>
                      <span class="tag muted">$accessTag • $sizeLabel</span>
                    </div>
                    <h3>${esc(m.title)}</h3>
                    <div class="file">${esc(m.fileName)}</div>
                    <div class="actions">
                      <a class="btn open" href="$url" target="_blank">فتح</a>
                      <a class="btn dl" href="$url?dl=1">تحميل</a>
                    </div>
                  </div>
                </article>
                """.trimIndent()
            }
        }

        return """
        <!doctype html>
        <html lang="ar" dir="rtl">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <title>${esc(title)}</title>
          <style>
            *{box-sizing:border-box}
            body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;background:#070c17;color:#eef4ff}
            .topbar{position:sticky;top:0;z-index:20;display:flex;flex-wrap:wrap;gap:10px;align-items:center;justify-content:space-between;padding:12px 18px;background:rgba(7,12,23,.9);backdrop-filter:blur(12px);border-bottom:1px solid #1e3154}
            .brand{display:flex;align-items:center;gap:10px;font-weight:800;font-size:17px;color:#38bdf8}
            .pill{font-size:12px;padding:5px 10px;border-radius:999px;background:#11223f;border:1px solid #294678;color:#cbd5e1}
            .logout{color:#fecaca;text-decoration:none;font-size:12px;padding:6px 11px;border-radius:10px;background:rgba(153,27,27,.35);border:1px solid rgba(248,113,113,.4)}
            .wrap{max-width:1180px;margin:0 auto;padding:18px}
            .hero{border-radius:20px;padding:22px;margin-bottom:18px;border:1px solid #284473;background:linear-gradient(135deg,#0f2342,#0b1529 65%)}
            .t-hotspot .hero{background:linear-gradient(135deg,#3b2308,#141d31 70%);border-color:#925814}
            .t-magazine .hero{background:linear-gradient(135deg,#3b0d2c,#131b30 70%);border-color:#8a2466}
            .hero .kicker{font-size:11px;font-weight:800;letter-spacing:.6px;color:#38bdf8;text-transform:uppercase}
            .hero h1{margin:8px 0 6px;font-size:24px}
            .hero p{margin:0;color:#b8c8e3;font-size:14px;line-height:1.6}
            .toolbar{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:16px;align-items:center}
            .search{flex:1;min-width:200px;padding:10px 14px;border-radius:12px;border:1px solid #28416c;background:#0d172b;color:#fff;font-size:14px}
            .chip{padding:8px 13px;border-radius:999px;border:1px solid #294370;background:#0d172b;color:#cbd5e1;font-size:13px;cursor:pointer;text-decoration:none}
            .chip.on{background:#0284c7;border-color:#38bdf8;color:#fff;font-weight:700}
            .grid{display:grid;gap:16px;grid-template-columns:repeat(auto-fill,minmax(275px,1fr))}
            .t-magazine .grid{grid-template-columns:repeat(auto-fill,minmax(350px,1fr))}
            .t-hotspot .grid{grid-template-columns:1fr;max-width:740px;margin:0 auto}
            .card{background:#0e182d;border:1px solid #22375c;border-radius:18px;overflow:hidden;display:flex;flex-direction:column}
            .media{background:#060b14;min-height:175px;display:grid;place-items:center;overflow:hidden}
            .media img,.media video{width:100%;max-height:260px;object-fit:cover;display:block}
            .audio-wrap{width:100%;padding:18px;text-align:center}
            .audio-lbl{margin-bottom:8px;color:#7dd3fc;font-size:13px}
            audio{width:100%}
            .text-frame{width:100%;height:175px;border:0;background:#0b1324}
            .archive-box{display:flex;flex-direction:column;align-items:center;gap:6px;padding:26px;color:#93c5fd;text-align:center}
            .big-ico{font-size:34px}
            .body{padding:14px;display:flex;flex-direction:column;gap:8px;flex:1}
            .tags{display:flex;flex-wrap:wrap;gap:6px}
            .tag{font-size:11px;padding:3px 9px;border-radius:999px;background:rgba(56,189,248,.14);color:#7dd3fc;font-weight:700}
            .tag.muted{background:#182642;color:#9fb2d4;font-weight:500}
            h3{margin:0;font-size:17px}
            .file{font-size:12px;color:#8fa4c7;word-break:break-all}
            .actions{display:flex;gap:8px;margin-top:auto;padding-top:6px}
            .btn{flex:1;text-align:center;text-decoration:none;padding:9px;border-radius:11px;font-size:13px;font-weight:700}
            .btn.open{background:#0284c7;color:#fff}
            .btn.dl{background:#15803d;color:#fff}
            .welcome-empty{grid-column:1/-1;text-align:center;padding:44px 20px;border:1px dashed #2e4875;border-radius:18px;background:#0d172c}
            .welcome-empty .icon{font-size:38px;margin-bottom:8px}
          </style>
        </head>
        <body class="$themeClass">
          <div class="topbar">
            <div class="brand"><span>📡 ${esc(title)}</span></div>
            <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
              <span class="pill">مرحباً، ${esc(user)}</span>
              <a class="logout" href="/logout">خروج</a>
            </div>
          </div>
          <div class="wrap">
            <section class="hero">
              <div class="kicker">$badgeText</div>
              <h1>$heroTitle</h1>
              <p>$heroDesc</p>
            </section>
            <div class="toolbar">
              <input class="search" id="q" type="search" placeholder="ابحث عن ملف أو فيديو أو مستند...">
              <button class="chip on" data-k="all">الكل (${items.size})</button>
              <button class="chip" data-k="video">فيديو</button>
              <button class="chip" data-k="image">صور</button>
              <button class="chip" data-k="audio">صوت</button>
              <button class="chip" data-k="text">نصوص</button>
              <button class="chip" data-k="archive">مضغوطة</button>
            </div>
            <section class="grid" id="grid">$cardsHtml</section>
          </div>
          <script>
            const q = document.getElementById('q');
            const chips = [...document.querySelectorAll('.chip[data-k]')];
            const cards = [...document.querySelectorAll('.card')];
            let kind = 'all';
            function apply(){
              const s = (q.value || '').trim().toLowerCase();
              cards.forEach(c => {
                const okK = kind === 'all' || c.dataset.kind === kind;
                const okS = !s || (c.dataset.name || '').includes(s);
                c.style.display = (okK && okS) ? '' : 'none';
              });
            }
            q.addEventListener('input', apply);
            chips.forEach(b => b.addEventListener('click', () => {
              kind = b.dataset.k;
              chips.forEach(x => x.classList.toggle('on', x === b));
              apply();
            }));
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "ملف"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", bytes / 1024.0)
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
