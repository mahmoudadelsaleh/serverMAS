package com.mas.server

object WebTemplates {

    fun loginPage(title: String, mode: ThemeMode, allowGuest: Boolean, err: String? = null): String {
        val errHtml = if (!err.isNullOrBlank()) """<div class="err">${esc(err)}</div>""" else ""
        val guestHtml = if (allowGuest) {
            """<div class="or">أو</div><a class="btn guest" href="/guest">دخول سريع كزائر</a>"""
        } else ""
        val cfg = ServerStore.config
        val protoBadges = buildProtoBadges(cfg)

        return """
        <!doctype html>
        <html lang="ar" dir="rtl">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <title>${esc(title)}</title>
          <style>
            *{box-sizing:border-box}
            html,body{margin:0;padding:0;overflow-x:hidden;background:#070c17;color:#eef4ff;font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif}
            .page{min-height:100vh;display:grid;place-items:center;padding:16px;background:radial-gradient(circle at 50% 0%,#162b52,#070c17 65%)}
            .card{width:100%;max-width:460px;background:#0d172c;border:1px solid #263e69;border-radius:20px;padding:24px}
            h1{margin:8px 0 6px;font-size:clamp(20px,4vw,26px)}
            p{margin:0 0 14px;color:#9fb2d4;font-size:14px}
            .protos{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:14px}
            .pbadge{font-size:11px;padding:4px 9px;border-radius:999px;background:#132442;border:1px solid #2e4d82;color:#7dd3fc}
            label{display:block;font-size:13px;color:#cbd5e1;margin:10px 0 5px}
            input{width:100%;padding:12px;border-radius:11px;border:1px solid #2c436e;background:#070e1c;color:#fff;font-size:14px}
            .btn{display:block;width:100%;text-align:center;text-decoration:none;padding:12px;border-radius:11px;border:0;font-weight:800;font-size:15px;cursor:pointer;margin-top:14px;background:#0284c7;color:#fff}
            .btn.guest{background:#152542;border:1px solid #325082}
            .or{text-align:center;color:#7f95ba;font-size:12px;margin:12px 0 6px}
            .err{background:rgba(239,68,68,.16);border:1px solid rgba(239,68,68,.45);color:#fecaca;padding:10px;border-radius:10px;font-size:13px;margin-bottom:10px}
          </style>
        </head>
        <body>
          <div class="page">
            <div class="card">
              <div class="protos">$protoBadges</div>
              <h1>${esc(title)}</h1>
              <p>الوضع: ${mode.labelAr} — الجلسة تبقى محفوظة تلقائيًا.</p>
              $errHtml
              <form method="post" action="/login">
                <label>اسم المستخدم</label>
                <input name="username" required autocomplete="username">
                <label>كلمة المرور</label>
                <input name="password" type="password" required autocomplete="current-password">
                <button class="btn" type="submit">دخول</button>
              </form>
              $guestHtml
            </div>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    fun portalPage(title: String, mode: ThemeMode, user: String, items: List<MediaItem>): String {
        val cfg = ServerStore.config
        val protoBadges = buildProtoBadges(cfg)
        val cards = if (items.isEmpty()) {
            """<div class="empty">لا توجد ملفات متاحة حاليًا.</div>"""
        } else {
            items.joinToString("\n") { m ->
                val url = "/media/${m.id}"
                val mime = m.mimeType.lowercase()
                val preview = when {
                    mime.startsWith("image/") -> """<img src="$url" loading="lazy" alt="${esc(m.title)}">"""
                    mime.startsWith("video/") -> """<video src="$url" controls preload="metadata" playsinline></video>"""
                    mime.startsWith("audio/") -> """<audio src="$url" controls preload="metadata"></audio>"""
                    else -> """<div class="box-ico">📦 ${esc(m.fileName)}</div>"""
                }
                """
                <article class="card" data-name="${esc((m.title + " " + m.fileName).lowercase())}">
                  <div class="media">$preview</div>
                  <div class="body">
                    <h3>${esc(m.title)}</h3>
                    <div class="actions">
                      <a class="btn open" href="$url" target="_blank">فتح</a>
                      <a class="btn dl" href="$url?dl=1">تحميل</a>
                    </div>
                  </div>
                </article>
                """.trimIndent()
            }
        }

        val modeClass = when (mode) {
            ThemeMode.HOTSPOT -> "m-hotspot"
            ThemeMode.MAGAZINE -> "m-magazine"
            ThemeMode.PRO_SITE -> "m-pro"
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
            html,body{margin:0;padding:0;overflow-x:hidden;background:#070c17;color:#eef4ff;font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif}
            header{position:sticky;top:0;z-index:10;display:flex;flex-wrap:wrap;gap:8px;align-items:center;justify-content:space-between;padding:12px 16px;background:rgba(7,12,23,.94);border-bottom:1px solid #1f3357}
            .brand{font-weight:800;color:#38bdf8;font-size:clamp(16px,3vw,20px)}
            .meta{display:flex;flex-wrap:wrap;gap:6px;align-items:center}
            .pill{font-size:12px;padding:4px 9px;border-radius:999px;background:#12223f;border:1px solid #2b4778;color:#cbd5e1}
            .logout{color:#fecaca;text-decoration:none;font-size:12px;padding:5px 10px;border-radius:9px;background:#7f1d1d}
            .wrap{width:100%;max-width:1280px;margin:0 auto;padding:14px}
            .hero{border-radius:16px;padding:18px;border:1px solid #274270;background:linear-gradient(135deg,#0f2342,#0b1529);margin-bottom:14px}
            .m-hotspot .hero{background:linear-gradient(135deg,#3b2308,#141d31)}
            .m-magazine .hero{background:linear-gradient(135deg,#3b0d2c,#131b30)}
            .search{width:100%;padding:11px 13px;border-radius:11px;border:1px solid #2b4573;background:#0d172c;color:#fff;margin-bottom:14px}
            .grid{display:grid;gap:14px;grid-template-columns:repeat(auto-fill,minmax(min(100%,270px),1fr))}
            @media(min-width:960px){.m-magazine .grid{grid-template-columns:repeat(2,minmax(0,1fr))}.m-hotspot .grid{grid-template-columns:minmax(0,1fr);max-width:820px;margin:0 auto}}
            .card{background:#0e182d;border:1px solid #22375c;border-radius:15px;overflow:hidden;display:flex;flex-direction:column;min-width:0}
            .media{background:#060b14;min-height:160px;display:grid;place-items:center}
            .media img,.media video{width:100%;max-height:280px;object-fit:cover;display:block}
            audio{width:100%;padding:12px}
            .box-ico{padding:24px;color:#93c5fd;word-break:break-all;text-align:center}
            .body{padding:12px;display:flex;flex-direction:column;gap:8px;flex:1}
            h3{margin:0;font-size:15px;word-break:break-word}
            .actions{display:flex;gap:8px;margin-top:auto}
            .btn{flex:1;text-align:center;text-decoration:none;padding:8px;border-radius:9px;font-weight:700;font-size:13px}
            .btn.open{background:#0284c7;color:#fff}
            .btn.dl{background:#15803d;color:#fff}
            .empty{grid-column:1/-1;text-align:center;padding:36px;border:1px dashed #2e4875;border-radius:14px;color:#9fb2d4}
          </style>
        </head>
        <body class="$modeClass">
          <header>
            <div class="brand">${esc(title)}</div>
            <div class="meta">
              <span class="pill">${mode.labelAr}</span>
              <span class="pill">${esc(user)}</span>
              <a class="logout" href="/logout">خروج</a>
            </div>
          </header>
          <div class="wrap">
            <section class="hero">
              <div class="protos" style="display:flex;flex-wrap:wrap;gap:6px;margin-bottom:8px">$protoBadges</div>
              <h2 style="margin:0 0 4px;font-size:clamp(18px,3vw,24px)">مرحباً بك في البث المحلي</h2>
              <div style="color:#b8c8e3;font-size:13px">متوافق مع الموبايل والديسكتوب • الجلسة محفوظة</div>
            </section>
            <input class="search" id="q" type="search" placeholder="ابحث في الملفات...">
            <section class="grid" id="grid">$cards</section>
          </div>
          <script>
            const q = document.getElementById('q');
            const cards = [...document.querySelectorAll('.card')];
            q.addEventListener('input', () => {
              const s = (q.value || '').trim().toLowerCase();
              cards.forEach(c => { c.style.display = (!s || (c.dataset.name || '').includes(s)) ? '' : 'none'; });
            });
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    private fun buildProtoBadges(cfg: ServerConfig): String {
        val list = mutableListOf<String>()
        if (cfg.enableHttp) list.add("""<span class="pbadge">HTTP :${cfg.port}</span>""")
        if (cfg.enableFtp) list.add("""<span class="pbadge">FTP :${cfg.ftpPort}</span>""")
        if (cfg.enableRtsp) list.add("""<span class="pbadge">RTSP :${cfg.rtspPort}</span>""")
        return if (list.isEmpty()) """<span class="pbadge">OFF</span>""" else list.joinToString("")
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
