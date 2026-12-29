package com.mas.server

import org.json.JSONArray
import org.json.JSONObject

/**
 * The website students open: "Mahmoud Library Sharing". The page is a small app
 * that loads the library from /api/site, renders it grouped by subject, plays
 * video and opens images in place, and polls /api/version so anything the
 * teacher adds or changes shows up without a reload.
 *
 * Everything is drawn with CSS and inline SVG: no fonts, frameworks or images to
 * download, so it opens fast on a hotspot.
 */
object Portal {

    private const val FONT = "system-ui,-apple-system,\"Segoe UI\",Tahoma,sans-serif"

    fun loginPage(cfg: ServerConfig, error: String? = null): String {
        val err = if (error.isNullOrBlank()) "" else "<div class=\"err\">" + esc(error) + "</div>"
        val guest = if (cfg.allowGuest) {
            "<div class=\"or\">أو</div><a class=\"btn ghost\" href=\"/guest\">دخول سريع كزائر</a>"
        } else ""
        return """<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="theme-color" content="#05070d">
<title>${esc(cfg.siteTitle)}</title>
<style>
*{box-sizing:border-box}
html,body{margin:0;padding:0;min-height:100%}
body{background:radial-gradient(900px 500px at 90% -10%,rgba(124,58,237,.28),transparent 60%),radial-gradient(700px 460px at 0% 0%,rgba(56,189,248,.18),transparent 55%),linear-gradient(180deg,#05070d,#070c16 45%,#05070d);color:#eef4ff;font-family:$FONT}
.page{min-height:100vh;display:grid;place-items:center;padding:22px 18px}
.card{width:100%;max-width:420px;background:linear-gradient(180deg,rgba(16,26,46,.92),rgba(10,16,29,.96));border:1px solid #1d2c47;border-radius:22px;padding:26px;box-shadow:0 24px 60px -30px rgba(2,6,16,.9),inset 0 1px 0 rgba(255,255,255,.04)}
.brand{display:flex;align-items:center;gap:12px;margin-bottom:20px}
.logo{width:44px;height:44px;border-radius:13px;background:linear-gradient(145deg,#38bdf8,#7c3aed);display:grid;place-items:center;box-shadow:0 10px 24px -12px rgba(56,189,248,.9)}
h1{margin:0;font-size:17px;line-height:1.35;letter-spacing:.2px;unicode-bidi:plaintext}
p.sub{margin:4px 0 0;color:#93a7c7;font-size:12.5px}
label{display:block;font-size:12.5px;color:#c3d2e8;margin:14px 0 6px}
input{width:100%;padding:13px;border-radius:13px;border:1px solid #243a5e;background:#070d18;color:#fff;font-size:15px;font-family:inherit}
input:focus{outline:2px solid #38bdf8;border-color:#38bdf8}
.btn{display:block;width:100%;text-align:center;text-decoration:none;padding:13px;border-radius:13px;border:0;font-weight:800;font-size:15px;cursor:pointer;margin-top:16px;background:linear-gradient(135deg,#0ea5e9,#2563eb);color:#fff;font-family:inherit;box-shadow:0 12px 26px -14px rgba(14,165,233,.9)}
.btn.ghost{background:rgba(20,32,54,.9);border:1px solid #2b4778;box-shadow:none;margin-top:8px;color:#dbeafe}
.or{text-align:center;color:#6b82a6;font-size:11.5px;margin:14px 0 0}
.err{background:rgba(251,113,133,.12);border:1px solid rgba(251,113,133,.4);color:#ffe4e6;padding:11px;border-radius:12px;font-size:13px;margin-top:14px}
.foot{margin-top:20px;text-align:center;color:#5a6f92;font-size:11px}
</style>
</head>
<body>
<div class="page">
  <div class="card">
    <div class="brand">
      <div class="logo">$PRISM</div>
      <div><h1>${esc(cfg.siteTitle)}</h1><p class="sub">مكتبة ملفاتك على الشبكة</p></div>
    </div>
    $err
    <form method="post" action="/login">
      <label>اسم المستخدم</label>
      <input name="username" required autocomplete="username" autocapitalize="none">
      <label>كلمة المرور</label>
      <input name="password" type="password" required autocomplete="current-password">
      <button class="btn" type="submit">دخول</button>
    </form>
    $guest
    <div class="foot">بيشتغل على شبكة الموبايل المحلية</div>
  </div>
</div>
</body>
</html>"""
    }

    fun messagePage(title: String, message: String, code: String): String = """<!doctype html>
<html lang="ar" dir="rtl">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)}</title>
<style>
html,body{margin:0;min-height:100vh;background:radial-gradient(800px 500px at 80% -10%,rgba(124,58,237,.22),transparent 60%),linear-gradient(180deg,#05070d,#070c16);color:#eef4ff;font-family:$FONT;display:grid;place-items:center;padding:20px}
.box{max-width:400px;text-align:center;background:linear-gradient(180deg,rgba(16,26,46,.92),rgba(10,16,29,.96));border:1px solid #1d2c47;border-radius:22px;padding:30px;box-shadow:0 24px 60px -30px rgba(2,6,16,.9)}
.icon{width:56px;height:56px;border-radius:17px;margin:0 auto 14px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(56,189,248,.18),rgba(124,58,237,.18));border:1px solid #243a5e}
h1{margin:0 0 10px;font-size:19px;color:#e8f2ff}
p{margin:0;color:#9fb2d4;font-size:13.5px;line-height:1.8}
a.btn{display:inline-block;margin-top:20px;text-decoration:none;background:linear-gradient(135deg,#0ea5e9,#2563eb);color:#fff;padding:11px 24px;border-radius:12px;font-weight:700;font-size:14px}
.code{margin-top:14px;font-size:11px;color:#54688a}
</style></head>
<body><div class="box"><div class="icon">$PRISM</div><h1>${esc(title)}</h1><p>${esc(message)}</p>
<a class="btn" href="/">الرئيسية</a><div class="code">${esc(code)}</div></div></body></html>"""

    fun shell(cfg: ServerConfig, user: String, isAdmin: Boolean): String {
        val themeClass = when (cfg.themeMode) {
            ThemeMode.HOTSPOT -> "m-hotspot"
            ThemeMode.MAGAZINE -> "m-magazine"
            ThemeMode.PRO_SITE -> "m-pro"
        }
        val adminChip = if (isAdmin) "<span class=\"chip admin\">" + ICON_SHIELD + "أدمن</span>" else ""
        return """<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#05070d">
<title>${esc(cfg.siteTitle)}</title>
<style>
*{box-sizing:border-box}
html,body{margin:0;padding:0;min-height:100%}
body{
  background:
    radial-gradient(1100px 620px at 88% -12%,rgba(124,58,237,.20),transparent 62%),
    radial-gradient(820px 520px at 4% 2%,rgba(56,189,248,.15),transparent 58%),
    linear-gradient(180deg,#05070d,#070c16 45%,#05070d);
  background-attachment:fixed;
  color:#eef4ff;font-family:$FONT;-webkit-text-size-adjust:100%;
}
a{color:inherit}
svg{display:block}

/* ---------- header ---------- */
header{position:sticky;top:0;z-index:30;background:rgba(5,8,15,.82);backdrop-filter:blur(14px);border-bottom:1px solid rgba(29,44,71,.9)}
.bar{max-width:1220px;margin:0 auto;padding:11px 16px;display:flex;align-items:center;gap:9px;flex-wrap:wrap}
.brand{display:flex;align-items:center;gap:10px;margin-inline-end:auto;min-width:0}
.logo{width:34px;height:34px;border-radius:11px;background:linear-gradient(145deg,#38bdf8,#7c3aed);display:grid;place-items:center;box-shadow:0 10px 22px -12px rgba(56,189,248,.9);flex:0 0 auto}
.logo svg{width:20px;height:20px}
.brandtext{display:flex;flex-direction:column;min-width:0}
.brandtext b{font-size:15px;line-height:1.25;color:#f2f8ff;unicode-bidi:plaintext;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:52vw}
.brandtext span{font-size:10.5px;color:#7c92b4;letter-spacing:.2px}
.chip{display:inline-flex;align-items:center;gap:6px;font-size:11.5px;padding:6px 10px;border-radius:999px;background:rgba(18,30,52,.85);border:1px solid #26405f;color:#c3d2e8;white-space:nowrap}
.chip svg{width:13px;height:13px}
.chip.admin{background:rgba(46,16,101,.55);border-color:#5b21b6;color:#ddd6fe}
.chip.live .dot{width:7px;height:7px;border-radius:50%;background:#22c55e;animation:pulse 2s infinite}
@keyframes pulse{0%{box-shadow:0 0 0 0 rgba(34,197,94,.55)}70%{box-shadow:0 0 0 7px rgba(34,197,94,0)}100%{box-shadow:0 0 0 0 rgba(34,197,94,0)}}
.logout{display:inline-flex;align-items:center;gap:6px;color:#ffd7dc;text-decoration:none;font-size:11.5px;padding:7px 11px;border-radius:10px;background:rgba(127,29,29,.55);border:1px solid #7f1d1d;white-space:nowrap}
.logout svg{width:13px;height:13px}

/* ---------- layout ---------- */
main{max-width:1220px;margin:0 auto;padding:18px 16px 8px}

/* ---------- hero ---------- */
.hero{position:relative;overflow:hidden;border-radius:24px;border:1px solid #24395c;padding:28px 26px;margin-bottom:18px;
  background:linear-gradient(135deg,rgba(16,34,64,.92),rgba(11,17,32,.97) 60%,rgba(14,22,40,.95));
  box-shadow:0 34px 70px -46px rgba(2,6,16,1),inset 0 1px 0 rgba(255,255,255,.05)}
.hero::before{content:"";position:absolute;inset:0;pointer-events:none;border-radius:inherit;
  background-image:linear-gradient(rgba(148,163,184,.075) 1px,transparent 1px),linear-gradient(90deg,rgba(148,163,184,.075) 1px,transparent 1px);
  background-size:30px 30px;
  -webkit-mask-image:radial-gradient(circle at 78% 12%,#000 12%,transparent 72%);
  mask-image:radial-gradient(circle at 78% 12%,#000 12%,transparent 72%)}
.hero::after{content:"";position:absolute;inset-inline-end:-70px;top:-90px;width:340px;height:340px;pointer-events:none;
  background:radial-gradient(circle,rgba(56,189,248,.30),rgba(124,58,237,.16) 45%,transparent 70%);filter:blur(6px)}
.hero .prism{position:absolute;inset-inline-end:26px;top:50%;transform:translateY(-50%);width:150px;opacity:.14;pointer-events:none}
.m-hotspot .hero{background:linear-gradient(135deg,rgba(58,34,8,.92),rgba(16,20,34,.97) 60%,rgba(20,26,42,.95))}
.m-magazine .hero{background:linear-gradient(135deg,rgba(56,10,42,.92),rgba(15,18,34,.97) 60%,rgba(22,22,44,.95))}
.eyebrow{display:inline-flex;align-items:center;gap:7px;font-size:11px;letter-spacing:.4px;color:#9ec9ee;background:rgba(8,16,30,.6);border:1px solid #26405f;padding:5px 11px;border-radius:999px;margin-bottom:12px}
.eyebrow .dot{width:6px;height:6px;border-radius:50%;background:#38bdf8;box-shadow:0 0 10px #38bdf8}
.hero h1{margin:0 0 8px;font-size:clamp(21px,4.4vw,34px);line-height:1.25;letter-spacing:-.2px;unicode-bidi:plaintext;color:#f4f9ff;max-width:80%}
.hero p{margin:0;color:#a9bcd8;font-size:13px;line-height:1.9;max-width:min(560px,78%)}
.stats{display:flex;gap:8px;flex-wrap:wrap;margin-top:16px;position:relative;z-index:1}
.stat{display:inline-flex;align-items:center;gap:7px;background:rgba(6,12,22,.55);border:1px solid #26405f;border-radius:12px;padding:8px 12px;font-size:11.5px;color:#b9c9e0}
.stat svg{width:14px;height:14px;opacity:.9}
.stat b{color:#eaf6ff;font-size:13.5px;font-weight:800}

/* ---------- toolbar ---------- */
.tools{display:flex;gap:10px;flex-wrap:wrap;align-items:center;margin-bottom:12px}
.searchwrap{position:relative;flex:1 1 280px}
.sbtn{position:absolute;inset-inline-start:8px;top:50%;transform:translateY(-50%);width:32px;height:32px;display:grid;place-items:center;
  border:0;background:transparent;color:#9ec9ee;cursor:pointer;border-radius:9px;padding:0}
.sbtn svg{width:17px;height:17px;opacity:.75}
.sbtn:hover{background:rgba(56,189,248,.10)}
.sclear{position:absolute;inset-inline-end:8px;top:50%;transform:translateY(-50%);width:30px;height:30px;display:none;place-items:center;
  border:0;background:rgba(148,163,184,.14);color:#dbeafe;cursor:pointer;border-radius:9px;padding:0}
.sclear svg{width:13px;height:13px}
.searchwrap.hastext .sclear{display:grid}
.search{width:100%;padding:13px 16px;padding-inline-start:42px;border-radius:14px;border:1px solid #243a5e;background:rgba(9,15,27,.85);color:#fff;font-size:14.5px;font-family:inherit}
.search::placeholder{color:#6b82a6}
.search:focus{outline:2px solid rgba(56,189,248,.7);border-color:#38bdf8}
.chips{display:flex;gap:8px;overflow-x:auto;padding:2px 2px 8px;scrollbar-width:none;mask-image:linear-gradient(to left,#000 calc(100% - 18px),transparent);-webkit-mask-image:linear-gradient(to left,#000 calc(100% - 18px),transparent)}
.chips::-webkit-scrollbar{display:none}
.cat{display:inline-flex;align-items:center;gap:7px;border:1px solid #26405f;background:rgba(13,23,40,.85);color:#c3d2e8;border-radius:999px;padding:9px 14px;font-size:12.5px;cursor:pointer;white-space:nowrap;font-family:inherit;text-decoration:none;transition:background .15s,border-color .15s,color .15s}
.cat svg{width:14px;height:14px;opacity:.8}
.cat:hover{border-color:#35608f;color:#e6f1ff}
.cat.on{background:linear-gradient(135deg,#0ea5e9,#2563eb);border-color:#38bdf8;color:#fff;font-weight:700;box-shadow:0 10px 24px -16px rgba(56,189,248,.9)}
.cat .n{opacity:.75;font-size:11px}

/* ---------- view modes ---------- */
.viewbar{display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-bottom:12px}
.seg{display:inline-flex;background:rgba(13,23,40,.9);border:1px solid #26405f;border-radius:12px;padding:3px;gap:2px}
.seg button{display:inline-flex;align-items:center;gap:5px;border:0;background:transparent;color:#a9bcd8;font-family:inherit;
  font-size:11.5px;font-weight:700;padding:7px 11px;border-radius:9px;cursor:pointer}
.seg button svg{width:13px;height:13px}
.seg button.on{background:linear-gradient(135deg,#0ea5e9,#2563eb);color:#fff}
.seglabel{font-size:11px;color:#7f95ba;margin-inline-start:4px}
.sizegroup{display:inline-flex;align-items:center;gap:6px}

body.s-s .grid{grid-template-columns:repeat(auto-fill,minmax(min(100%,196px),1fr))}
body.s-m .grid{grid-template-columns:repeat(auto-fill,minmax(min(100%,248px),1fr))}
body.s-l .grid{grid-template-columns:repeat(auto-fill,minmax(min(100%,320px),1fr))}
body.s-s .thumb{min-height:104px}
body.s-s .glyph{width:48px;height:48px;border-radius:15px}
body.s-s .glyph svg{width:24px;height:24px}
body.s-m .thumb{min-height:140px}
body.s-l .thumb{min-height:200px}
body.s-l .glyph{width:76px;height:76px;border-radius:22px}
body.s-l .glyph svg{width:36px;height:36px}
body.s-s .playring svg{width:46px;height:46px}

body.v-list .grid,body.v-details .grid{display:flex;flex-direction:column;gap:8px}
body.v-list .card,body.v-details .card{flex-direction:row;align-items:center;border-radius:14px;padding:0}
body.v-list .card:hover,body.v-details .card:hover{transform:none}
body.v-list .thumb,body.v-details .thumb{flex:0 0 54px;width:54px;min-height:54px;margin:8px;border-radius:11px}
body.v-list .thumb img,body.v-details .thumb img{height:54px;max-height:none;border-radius:11px}
body.v-list .audiowrap,body.v-details .audiowrap{padding:0!important;display:grid;place-items:center;width:100%;height:100%}
body.v-list .audiowrap audio,body.v-details .audiowrap audio{display:none}
body.v-list .glyph,body.v-details .glyph{width:34px;height:34px;border-radius:10px}
body.v-list .glyph svg,body.v-details .glyph svg{width:18px;height:18px}
body.v-list .playring svg,body.v-details .playring svg{width:26px;height:26px}
body.v-list .badge,body.v-details .badge{display:none}
body.v-list .body,body.v-details .body{flex-direction:row;align-items:center;gap:12px;padding:8px 4px}
body.v-list .body h3,body.v-details .body h3{flex:1 1 auto;min-width:0;font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
body.v-list .meta,body.v-details .meta{flex:0 0 auto;font-size:10.5px}
body.v-list .actions,body.v-details .actions{flex:0 0 auto;margin:0;padding:0;gap:6px}
body.v-list .actions a,body.v-list .actions button,body.v-details .actions a,body.v-details .actions button{padding:8px 11px;font-size:11px;flex:0 0 auto}
body.v-list .actions span,body.v-details .actions span{display:none}
body.v-details .meta{display:none}
body.v-details .body{display:grid;grid-template-columns:minmax(0,1fr) auto;grid-template-areas:"title actions" "details actions";column-gap:14px;row-gap:4px;align-items:center}
body.v-details .body h3{grid-area:title;white-space:normal;line-height:1.4}
body.v-details .detail-extra{grid-area:details}
body.v-details .actions{grid-area:actions;align-self:center}
.detail-extra{display:none}
body.v-details .detail-extra{display:grid;grid-template-columns:max-content max-content;justify-self:start;gap:2px 10px;font-size:10.5px;color:#7f95ba;flex:0 0 auto;text-align:start}
body.v-details .detail-extra .v{max-width:42ch}
body.v-details .detail-extra .k{color:#7f95ba;white-space:nowrap}
body.v-details .detail-extra .v{color:#c3d2e8;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
@media(max-width:700px){
  body.v-list .body h3,body.v-details .body h3{font-size:12.5px}
  body.v-list .meta,body.v-details .meta{display:none}
body.v-details .body{display:grid;grid-template-columns:minmax(0,1fr) auto;grid-template-areas:"title actions" "details actions";column-gap:14px;row-gap:4px;align-items:center}
body.v-details .body h3{grid-area:title;white-space:normal;line-height:1.4}
body.v-details .detail-extra{grid-area:details}
body.v-details .actions{grid-area:actions;align-self:center}
  body.v-details .detail-extra{min-width:0;font-size:10px}
  body.s-s .grid,body.s-m .grid,body.s-l .grid{grid-template-columns:minmax(0,1fr)}
  .seg button{padding:7px 9px;font-size:11px}
}

/* ---------- sections ---------- */
.sec{display:flex;align-items:center;gap:10px;margin:26px 0 12px}
.sec .tile{width:34px;height:34px;border-radius:11px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(56,189,248,.20),rgba(124,58,237,.20));border:1px solid #26405f;flex:0 0 auto}
.sec .tile svg{width:17px;height:17px}
.sec h2{margin:0;font-size:16px;letter-spacing:-.1px}
.sec .n{margin-inline-start:2px;font-size:11px;color:#8ea6c8;background:rgba(18,30,52,.9);border:1px solid #26405f;border-radius:999px;padding:2px 9px}

/* ---------- cards ---------- */
.grid{display:grid;gap:14px;grid-template-columns:repeat(auto-fill,minmax(min(100%,248px),1fr))}
.m-magazine .grid{grid-template-columns:repeat(auto-fill,minmax(min(100%,300px),1fr))}
.m-hotspot .grid{grid-template-columns:minmax(0,1fr);max-width:780px;margin:0 auto}
.card{display:flex;flex-direction:column;min-width:0;border-radius:18px;overflow:hidden;
  background:linear-gradient(180deg,#0d1728,#0a1220);border:1px solid #1f3352;
  box-shadow:0 18px 34px -30px rgba(2,6,16,1);transition:transform .16s ease,border-color .16s ease,box-shadow .16s ease}
.card:hover{transform:translateY(-3px);border-color:#2f5480;box-shadow:0 26px 44px -30px rgba(2,6,16,1)}
.thumb{position:relative;display:grid;place-items:center;overflow:hidden;min-height:138px;
  background:radial-gradient(circle at 50% 42%,#0e1a2e,#070c16 72%);cursor:pointer}
.thumb img{width:100%;height:100%;object-fit:cover;display:block;max-height:210px}
.thumb audio{width:100%;padding:10px;cursor:default}
.glyph{width:64px;height:64px;border-radius:19px;display:grid;place-items:center;
  background:radial-gradient(circle at 32% 26%,rgba(255,255,255,.10),rgba(255,255,255,.02));
  border:1px solid rgba(255,255,255,.07)}
.glyph svg{width:30px;height:30px}
.glyph.video{color:#38bdf8}.glyph.image{color:#34d399}.glyph.audio{color:#a78bfa}
.glyph.pdf{color:#fb7185}.glyph.archive{color:#fbbf24}.glyph.folder{color:#fbbf24}.glyph.file{color:#93c5fd}
.playring{position:absolute;inset:0;display:grid;place-items:center;
  background:radial-gradient(circle at 50% 45%,rgba(56,189,248,.16),rgba(6,11,20,.55) 70%)}
.playring svg{width:60px;height:60px;filter:drop-shadow(0 8px 20px rgba(2,6,16,.7))}
.badge{position:absolute;top:9px;inset-inline-start:9px;z-index:2;display:inline-flex;align-items:center;gap:5px;
  font-size:10.5px;padding:4px 9px;border-radius:9px;background:rgba(3,8,17,.8);border:1px solid #2b4778;color:#c9d8ec}
.badge svg{width:11px;height:11px}
.body{padding:12px 13px 13px;display:flex;flex-direction:column;gap:7px;flex:1;min-width:0}
.body h3{margin:0;font-size:14.5px;line-height:1.55;word-break:break-word;text-align:start}
.meta{display:flex;gap:8px;flex-wrap:wrap;color:#8ea6c8;font-size:11px}
.meta span{display:inline-flex;align-items:center;gap:4px;white-space:nowrap}
.meta svg{width:11px;height:11px;opacity:.7}
.actions{display:flex;flex-wrap:wrap;gap:8px;margin-top:auto;padding-top:5px}
.actions a,.actions button{flex:1;display:inline-flex;align-items:center;justify-content:center;gap:6px;
  text-align:center;text-decoration:none;padding:10px;border-radius:11px;font-weight:700;font-size:12.5px;
  border:0;font-family:inherit;cursor:pointer;transition:filter .15s,transform .15s}
.actions svg{width:14px;height:14px}
.actions a:hover,.actions button:hover{filter:brightness(1.12)}
.watch{background:linear-gradient(135deg,#0ea5e9,#2563eb);color:#fff;box-shadow:0 10px 22px -16px rgba(56,189,248,.9)}
.dl{background:rgba(22,101,52,.55);color:#dcfce7;border:1px solid #166534 !important}
.empty{display:flex;flex-direction:column;align-items:center;gap:10px;border:1px dashed #2b4778;border-radius:20px;padding:46px 20px;text-align:center;color:#93a7c7;background:rgba(9,15,27,.5)}
.empty svg{width:38px;height:38px;opacity:.6}
.empty b{color:#e8f2ff;font-size:15.5px}
.empty span{font-size:12.5px}
footer{max-width:1220px;margin:26px auto 0;padding:20px 16px 34px;color:#54688a;font-size:11.5px;text-align:center;border-top:1px solid rgba(29,44,71,.7)}
footer b{color:#8ea6c8;font-weight:700;unicode-bidi:plaintext}

/* ---------- viewer ---------- */
.ov{position:fixed;inset:0;z-index:100;display:flex;flex-direction:column;
  background:linear-gradient(180deg,#04070d,#070c16 55%,#04070d)}
.ov[hidden]{display:none}
.ovbar{display:flex;align-items:center;gap:10px;padding:12px 14px;border-bottom:1px solid #16233b;background:rgba(6,11,21,.92)}
.ovtitle{font-size:13.5px;font-weight:700;margin-inline-end:auto;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:52vw;color:#eaf3ff}
.ovbtn{display:inline-flex;align-items:center;gap:6px;background:rgba(18,30,52,.9);border:1px solid #26405f;color:#e2ecff;
  border-radius:11px;padding:9px 13px;font-size:12.5px;cursor:pointer;text-decoration:none;font-family:inherit;font-weight:700}
.ovbtn svg{width:14px;height:14px}
.ovbtn.primary{background:linear-gradient(135deg,#0ea5e9,#2563eb);border-color:#38bdf8;color:#fff;box-shadow:0 12px 26px -18px rgba(56,189,248,.9)}
.ovbody{flex:1;display:flex;flex-direction:column;align-items:center;justify-content:flex-start;
  overflow:hidden;padding:12px;touch-action:none;min-height:0}
.ov.is-video .ovbody{flex:1 1 auto;justify-content:flex-start;overflow-y:auto;touch-action:auto}
.ovbody video{width:100%;max-width:1080px;max-height:calc(100vh - 220px);border-radius:16px;background:#000;
  box-shadow:0 40px 90px -50px #000;outline:none;display:block}
.vplayer{width:100%;max-width:1080px}
.vplayer video{border-radius:16px 16px 0 0}
.vctrl{display:flex;align-items:center;gap:8px;padding:9px 11px;direction:ltr;
  background:linear-gradient(180deg,#0d1728,#0a1220);border:1px solid #1f3352;border-top:0;
  border-radius:0 0 16px 16px}
.vbtn{display:inline-flex;align-items:center;justify-content:center;gap:3px;min-width:36px;height:34px;padding:0 8px;
  background:rgba(18,30,52,.95);border:1px solid #26405f;color:#e2ecff;border-radius:10px;cursor:pointer;font-family:inherit}
.vbtn svg{width:15px;height:15px}
.vbtn span{font-size:11px;font-weight:700}
.vbtn:hover{background:#16233b}
.vseek{flex:1;min-width:60px;height:4px;appearance:none;-webkit-appearance:none;background:#22375c;border-radius:99px;outline:none;direction:ltr}
.vseek::-webkit-slider-thumb{appearance:none;-webkit-appearance:none;width:13px;height:13px;border-radius:50%;
  background:#38bdf8;border:2px solid #06101f;box-shadow:0 0 0 3px rgba(56,189,248,.18);cursor:pointer}
.vseek::-moz-range-thumb{width:13px;height:13px;border-radius:50%;background:#38bdf8;border:2px solid #06101f;cursor:pointer}
.vtime{font-size:11px;color:#9fb2d4;font-variant-numeric:tabular-nums;direction:ltr;min-width:78px;text-align:center}
.related{width:100%;max-width:1080px;margin-top:16px}
.relhead{display:flex;align-items:center;gap:8px;font-size:12px;color:#9fb2d4;margin-bottom:9px}
.relhead svg{width:15px;height:15px}
.relitem{display:flex;align-items:center;gap:10px;width:100%;text-align:start;background:rgba(13,23,40,.9);
  border:1px solid #1f3352;border-radius:13px;padding:9px 11px;margin-bottom:8px;color:#e8f2ff;font-family:inherit;cursor:pointer}
.relitem:hover{border-color:#2f5480;background:rgba(18,30,52,.95)}
.relglyph{width:36px;height:36px;border-radius:11px;display:grid;place-items:center;flex:0 0 auto;
  background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.07)}
.relglyph svg{width:18px;height:18px}
.relglyph.video{color:#38bdf8}.relglyph.image{color:#34d399}.relglyph.audio{color:#a78bfa}
.relglyph.pdf{color:#fb7185}.relglyph.archive{color:#fbbf24}.relglyph.file{color:#93c5fd}
.reltext{display:flex;flex-direction:column;gap:2px;min-width:0;flex:1}
.reltext b{font-size:12.5px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.reltext i{font-style:normal;font-size:10.5px;color:#8ea6c8}
.relgo{color:#38bdf8;flex:0 0 auto}
.relgo svg{width:16px;height:16px}
.skiprow{display:flex;gap:8px;justify-content:center;padding:12px 12px 18px;flex-wrap:wrap}
.zoomwrap{position:relative;width:100%;height:100%;display:grid;place-items:center;overflow:hidden;touch-action:none}
.zoomwrap img{max-width:100%;max-height:calc(100vh - 200px);transform-origin:center center;transition:transform .06s linear;user-select:none;-webkit-user-drag:none;border-radius:12px;box-shadow:0 40px 90px -50px #000}
.zoomhint{position:absolute;bottom:8px;inset-inline:0;text-align:center;color:#5f7395;font-size:11px;pointer-events:none}


/* ---------- write access (browser) ---------- */
.writebar{display:none;flex-wrap:wrap;gap:8px;align-items:center;margin:0 0 12px;padding:10px 12px;border-radius:14px;
  border:1px solid #26405f;background:linear-gradient(180deg,rgba(15,118,110,.18),rgba(13,23,40,.9))}
.writebar.on{display:flex}
.writebar .wbtn{display:inline-flex;align-items:center;gap:6px;border:0;border-radius:11px;padding:9px 13px;font-family:inherit;
  font-size:12.5px;font-weight:600;color:#fff;background:#0f766e;cursor:pointer}
.writebar .wbtn.alt{background:#1e40af}
.writebar .wbtn.ghost{background:rgba(255,255,255,.06);border:1px solid #2a4566;color:#c3d2e8}
.writebar .wbtn:disabled{opacity:.5;cursor:default}
.writebar .wlabel{font-size:11.5px;color:#9fb4d4}
.wnote{display:none;margin:0 0 12px;padding:11px 14px;border-radius:12px;border:1px solid #4a3b1f;
  background:rgba(120,53,15,.22);color:#fcd9a8;font-size:12px;line-height:1.7}
.wnote.on{display:block}
.wnote b{color:#ffe4bd}
.upbox{display:none;flex-direction:column;gap:8px;margin:0 0 12px}
.upbox.on{display:flex}
.uprow{display:flex;align-items:center;gap:10px;padding:9px 12px;border-radius:12px;border:1px solid #24395a;background:rgba(13,23,40,.92)}
.uprow .upname{flex:1 1 auto;min-width:0;font-size:12px;color:#eaf2ff;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.uprow .upstate{font-size:11px;color:#8ea6c8;flex:0 0 auto}
.uprow .upstate.fail{color:#fca5a5}
.uprow .upstate.done{color:#6ee7b7}
.upbar{height:6px;border-radius:99px;background:#12203a;overflow:hidden;flex:0 0 120px}
.upbar i{display:block;height:100%;background:linear-gradient(90deg,#0ea5e9,#2563eb);width:0}
.dropov{position:fixed;inset:0;z-index:60;display:none;place-items:center;background:rgba(5,10,20,.72);backdrop-filter:blur(2px)}
.dropov.on{display:grid}
.dropov .box{border:2px dashed #38bdf8;border-radius:20px;padding:36px 44px;color:#dbeafe;font-size:15px;font-weight:600;text-align:center}
.mini{border:1px solid #2a4566;background:rgba(255,255,255,.05);color:#c3d2e8;border-radius:9px;padding:6px 9px;font-size:10.5px;
  font-family:inherit;cursor:pointer;flex:0 0 auto}
.mini.danger{color:#fca5a5;border-color:#5b2330}
.wacts{display:flex;gap:6px;flex:0 0 auto}

/* ---------- phone first ---------- */
@media(max-width:700px){
  .bar{padding:10px 13px;gap:7px}
  .chip.live{display:none}
  .brand{flex:1 1 100%;margin-inline-end:0}
  .brandtext{flex:0 1 auto;min-width:0;align-items:flex-start;text-align:start}
  .brandtext b{font-size:14px;max-width:none;white-space:normal;line-height:1.25;
    display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
  .brandtext span{font-size:9.5px}
  main{padding:13px 12px 6px}
  .hero{padding:20px 18px;border-radius:20px}
  .hero h1{max-width:100%;font-size:clamp(19px,5.6vw,24px)}
  .hero p{max-width:100%;font-size:12px;line-height:1.8}
  .hero .prism{width:96px;opacity:.10;inset-inline-end:-10px}
  .stats{gap:6px;margin-top:12px}
  .stat{padding:7px 10px;font-size:11px}
  .grid{gap:10px}
  .card{flex-direction:row;border-radius:16px}
  .card:hover{transform:none}
  .thumb{flex:0 0 98px;width:98px;min-height:98px}
  .thumb img{height:98px;max-height:none}
  .glyph{width:44px;height:44px;border-radius:14px}
  .glyph svg{width:22px;height:22px}
  .playring svg{width:40px;height:40px}
  .badge{display:none}
  .body{padding:10px 11px;gap:5px}
  .body h3{font-size:13px;line-height:1.45}
  .meta{font-size:10px;gap:6px}
  .actions{padding-top:6px;gap:6px}
  .actions a,.actions button{padding:8px 9px;font-size:11.5px;border-radius:9px}
  .sec{margin:18px 0 10px}
  .sec h2{font-size:14.5px}
  .ovbar{flex-wrap:wrap;padding:10px 12px;gap:8px}
  .ovtitle{flex:1 1 100%;max-width:none;order:-1;font-size:13px}
  .ovbtn{padding:8px 12px;font-size:12px}
  .ovbody{padding:8px}
  .ovbody video{max-height:calc(100vh - 250px)}
  .vplayer video{border-radius:12px 12px 0 0}
  .vctrl{border-radius:0 0 12px 12px;gap:6px;padding:8px}
  .vbtn{min-width:32px;height:32px;padding:0 6px}
  .vbtn svg{width:14px;height:14px}
  .vtime{min-width:70px;font-size:10.5px}
  .zoomwrap img{max-height:calc(100vh - 230px)}
  .skiprow{padding:10px 10px 16px}
}
</style>
</head>
<body class="$themeClass">
<header>
  <div class="bar">
    <div class="brand">
      <div class="logo">$PRISM</div>
      <div class="brandtext">
        <b id="brand">${esc(cfg.siteTitle)}</b>
        <span>مكتبة ملفاتك على الشبكة</span>
      </div>
    </div>
    <span class="chip live"><span class="dot"></span>مباشر</span>
    $adminChip
    <span class="chip">$ICON_USER${esc(user)}</span>
    <a class="logout" href="/logout">$ICON_EXIT<span>خروج</span></a>
  </div>
</header>
<main>
  <section class="hero">
    <div class="eyebrow"><span class="dot"></span>شغّال على شبكتك المحلية</div>
    <h1 id="heroTitle">${esc(cfg.siteTitle)}</h1>
    <p id="heroSub">ملفاتك جاهزة للعرض والتحميل من أي موبايل على نفس الشبكة، من غير إنترنت.</p>
    <div class="stats" id="stats"></div>
    $PRISM_LARGE
  </section>
  <div class="tools">
    <div class="searchwrap" id="searchwrap">
      <button class="sbtn" id="sbtn" type="button" aria-label="بحث">$ICON_SEARCH</button>
      <input class="search" id="q" type="search" inputmode="search" autocomplete="off"
             placeholder="ابحث باسم الملف أو القسم...">
      <button class="sclear" id="sclear" type="button" aria-label="مسح">$ICON_CLOSE</button>
    </div>
    <div class="viewbar">
      <div class="seg" id="viewseg">
        <button type="button" data-view="grid">$ICON_GRID<span>شبكة</span></button>
        <button type="button" data-view="list">$ICON_LIST<span>قائمة</span></button>
        <button type="button" data-view="details">$ICON_DETAILS<span>تفاصيل</span></button>
      </div>
      <div class="sizegroup">
        <span class="seglabel">حجم العرض</span>
        <div class="seg" id="sizeseg">
          <button type="button" data-size="s">ص</button>
          <button type="button" data-size="m">م</button>
          <button type="button" data-size="l">ك</button>
        </div>
      </div>
    </div>
  </div>
  <div class="chips" id="chips"></div>
  <div class="writebar" id="writebar">
    <button class="wbtn" id="upFiles" type="button">رفع ملفات</button>
    <button class="wbtn alt" id="upFolder" type="button">رفع مجلد</button>
    <button class="wbtn ghost" id="mkDir" type="button">مجلد جديد</button>
    <span class="wlabel">أو اسحب الملفات والمجلدات هنا</span>
  </div>
  <div class="wnote" id="wnote"></div>
  <div class="upbox" id="upbox"></div>
  <div id="content"></div>
</main>
<footer><b>${esc(cfg.siteTitle)}</b> · بيتشغل من الموبايل على الشبكة المحلية · المطور: محمود عادل</footer>

<div class="dropov" id="dropov"><div class="box">سيب الملفات هنا للرفع</div></div>
<div class="ov" id="ov" hidden>
  <div class="ovbar">
    <span class="ovtitle" id="ovTitle"></span>
    <a class="ovbtn primary" id="ovDl" href="#" download>$ICON_DOWNLOAD<span>تحميل</span></a>
    <button class="ovbtn" id="ovClose" type="button">$ICON_CLOSE<span>إغلاق</span></button>
  </div>
  <div class="ovbody" id="ovBody"></div>
  <div class="skiprow" id="ovExtra"></div>
</div>
<script>
(function(){
  "use strict";
  var S = 'fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"';
  var SVG = {
    video: '<svg viewBox="0 0 24 24" ' + S + '><rect x="2.6" y="5.4" width="18.8" height="13.2" rx="3.2"/><path d="M10.4 9.7l4.8 2.3-4.8 2.3z" fill="currentColor" stroke="none"/></svg>',
    image: '<svg viewBox="0 0 24 24" ' + S + '><rect x="3" y="4.5" width="18" height="15" rx="3"/><circle cx="8.6" cy="9.6" r="1.6"/><path d="M3.6 17.4l4.8-4.6 3.4 3.2 3-2.8 4.6 4.4"/></svg>',
    audio: '<svg viewBox="0 0 24 24" ' + S + '><path d="M9 17.6V6.4l10-2v11.2"/><circle cx="6.6" cy="17.8" r="2.4"/><circle cx="16.6" cy="15.8" r="2.4"/></svg>',
    pdf: '<svg viewBox="0 0 24 24" ' + S + '><path d="M6.4 2.8h7.4l4.2 4.2v14.2H6.4z"/><path d="M13.8 2.8v4.4h4.2"/><path d="M9.4 13.2h5.2M9.4 16.6h3.4"/></svg>',
    archive: '<svg viewBox="0 0 24 24" ' + S + '><rect x="3.4" y="4" width="17.2" height="4.8" rx="1.6"/><path d="M5.2 8.8v10.4h13.6V8.8"/><path d="M10.4 12.8h3.2"/></svg>',
    folder: '<svg viewBox="0 0 24 24" ' + S + '><path d="M3 7.4A2.4 2.4 0 0 1 5.4 5h3.9l2.1 2.2h7.2A2.4 2.4 0 0 1 21 9.6v8A2.4 2.4 0 0 1 18.6 20H5.4A2.4 2.4 0 0 1 3 17.6z"/></svg>',
    file: '<svg viewBox="0 0 24 24" ' + S + '><path d="M6.4 2.8h7.4l4.2 4.2v14.2H6.4z"/><path d="M13.8 2.8v4.4h4.2"/></svg>',
    play: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="11" fill="rgba(3,8,17,.55)" stroke="#38bdf8" stroke-width="1.5"/><path d="M9.6 7.6l6.9 4.4-6.9 4.4z" fill="#38bdf8"/></svg>',
    clock: '<svg viewBox="0 0 24 24" ' + S + '><circle cx="12" cy="12" r="8.6"/><path d="M12 7.4V12l3 1.8"/></svg>',
    size: '<svg viewBox="0 0 24 24" ' + S + '><path d="M4.4 7.6c0-1.6 3.4-2.8 7.6-2.8s7.6 1.2 7.6 2.8-3.4 2.8-7.6 2.8-7.6-1.2-7.6-2.8z"/><path d="M4.4 7.6v8.8c0 1.6 3.4 2.8 7.6 2.8s7.6-1.2 7.6-2.8V7.6"/><path d="M4.4 12c0 1.6 3.4 2.8 7.6 2.8s7.6-1.2 7.6-2.8"/></svg>',
    grid: '<svg viewBox="0 0 24 24" ' + S + '><rect x="3.4" y="3.4" width="7.2" height="7.2" rx="2"/><rect x="13.4" y="3.4" width="7.2" height="7.2" rx="2"/><rect x="3.4" y="13.4" width="7.2" height="7.2" rx="2"/><rect x="13.4" y="13.4" width="7.2" height="7.2" rx="2"/></svg>',
    tag: '<svg viewBox="0 0 24 24" ' + S + '><path d="M11.2 3.4H20v8.8l-8.6 8.6-8.8-8.8z"/><circle cx="16.4" cy="7.2" r="1.4"/></svg>',
    layers: '<svg viewBox="0 0 24 24" ' + S + '><path d="M12 3.2l8.4 4.4-8.4 4.4L3.6 7.6z"/><path d="M4.4 12.4l7.6 4 7.6-4"/><path d="M4.4 16.6l7.6 4 7.6-4"/></svg>',
    download: '<svg viewBox="0 0 24 24" ' + S + '><path d="M12 3.6v10.8"/><path d="M7.8 10.6L12 14.8l4.2-4.2"/><path d="M4.6 18.4h14.8"/></svg>',
    back: '<svg viewBox="0 0 24 24" ' + S + '><path d="M11 6.4L5.4 12 11 17.6"/><path d="M5.6 12h9.8a4 4 0 0 1 0 8"/></svg>',
    fwd: '<svg viewBox="0 0 24 24" ' + S + '><path d="M13 6.4L18.6 12 13 17.6"/><path d="M18.4 12H8.6a4 4 0 0 0 0 8"/></svg>',
    plus: '<svg viewBox="0 0 24 24" ' + S + '><path d="M12 5.4v13.2M5.4 12h13.2"/></svg>',
    minus: '<svg viewBox="0 0 24 24" ' + S + '><path d="M5.4 12h13.2"/></svg>',
    reset: '<svg viewBox="0 0 24 24" ' + S + '><path d="M4.6 12a7.4 7.4 0 1 0 2.4-5.4"/><path d="M4.2 4.6v4.4h4.4"/></svg>',
    play_small: '<svg viewBox="0 0 24 24"><path d="M8 5.2l11 6.8-11 6.8z" fill="currentColor"/></svg>',
    pause: '<svg viewBox="0 0 24 24"><rect x="6.6" y="5.2" width="3.6" height="13.6" rx="1.2" fill="currentColor"/><rect x="13.8" y="5.2" width="3.6" height="13.6" rx="1.2" fill="currentColor"/></svg>',
    expand: '<svg viewBox="0 0 24 24" ' + S + '><path d="M9 4.4H4.4V9"/><path d="M15 4.4h4.6V9"/><path d="M15 19.6h4.6V15"/><path d="M9 19.6H4.4V15"/></svg>'
  };
  var mode = (location.pathname === "/f" || location.pathname.indexOf("/f/") === 0) ? "browse" : "site";
  var state = { items: [], cats: [], version: -1, q: "", cat: "", view: "grid", size: "s", shareId: "", writable: false, canWrite: false };

  function readPref(key, fallback){
    try { var v = localStorage.getItem("mas." + key); return v || fallback; } catch(e) { return fallback; }
  }
  function savePref(key, value){
    try { localStorage.setItem("mas." + key, value); } catch(e) {}
  }
  function applyLayout(){
    document.body.classList.remove("v-grid", "v-list", "v-details");
    document.body.classList.add("v-" + state.view);
    document.body.classList.remove("s-s", "s-m", "s-l");
    document.body.classList.add("s-" + state.size);
    Array.prototype.forEach.call(document.querySelectorAll("#viewseg button"), function(b){
      b.classList.toggle("on", b.getAttribute("data-view") === state.view);
    });
    Array.prototype.forEach.call(document.querySelectorAll("#sizeseg button"), function(b){
      b.classList.toggle("on", b.getAttribute("data-size") === state.size);
    });
  }

  function el(id){ return document.getElementById(id); }
  function esc(s){ return String(s == null ? "" : s).replace(/[&<>"']/g, function(c){ return ({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"})[c]; }); }

  function glyph(kind){
    var k = SVG[kind] ? kind : "file";
    return '<span class="glyph ' + k + '">' + SVG[k] + '</span>';
  }

  function thumbHtml(it){
    if (it.kind === "image") return '<img loading="lazy" src="' + it.url + '" alt="' + esc(it.title) + '">';
    if (it.kind === "video") return glyph("video") + '<div class="playring">' + SVG.play + '</div>';
    if (it.kind === "audio") return '<div class="audiowrap" style="width:100%;padding:8px">' + glyph("audio") + '<audio preload="none" controls src="' + it.url + '"></audio></div>';
    return glyph(it.kind);
  }

  function writeActions(it){
    if (!canWrite()) return '';
    var name = esc(it.title || "");
    return '<span class="wacts">' +
      '<button class="mini" type="button" data-rn="' + it.id + '" data-name="' + name + '">تسمية</button>' +
      '<button class="mini danger" type="button" data-rm="' + it.id + '" data-name="' + name + '">حذف</button>' +
      '</span>';
  }

  function actionHtml(it){
    if (it.kind === "folder") {
      return '<a class="watch" href="' + it.url + '">' + SVG.folder + '<span>فتح المجلد</span></a>';
    }
    if (it.kind === "video" || it.kind === "image") {
      return '<button class="watch" type="button" data-open="' + it.id + '">' + SVG.play + '<span>' + (it.kind === "video" ? "تشغيل" : "عرض") + '</span></button>' +
             '<a class="dl" href="' + it.download + '">' + SVG.download + '<span>تحميل</span></a>';
    }
    return '<a class="watch" href="' + it.url + '" target="_blank" rel="noopener">' + SVG.file + '<span>فتح</span></a>' +
           '<a class="dl" href="' + it.download + '">' + SVG.download + '<span>تحميل</span></a>';
  }

  function cardHtml(it){
    var badge = it.kind === "folder" ? "" : '<span class="badge">' + (SVG[it.kind] || SVG.file) + esc(it.kindLabel) + '</span>';
    var meta = it.kind === "folder"
      ? '<div class="meta"><span>' + SVG.folder + 'مجلد</span></div>'
      : '<div class="meta"><span>' + SVG.size + esc(it.size) + '</span><span>' + SVG.clock + esc(it.date) + '</span></div>';
    var details = '<div class="detail-extra">' +
      (it.kind === "folder" ? '' : '<span class="k">النوع</span><span class="v">' + esc(it.kindLabel) + '</span>') +
      '<span class="k">التاريخ</span><span class="v">' + esc(it.date) + '</span>' +
      (it.kind === "folder" ? '' : '<span class="k">الحجم</span><span class="v">' + esc(it.size) + '</span>') +
      (it.orig ? '<span class="k">اسم الملف الأصلي</span><span class="v" dir="ltr" style="text-align:left">' + esc(it.orig) + '</span>' : '') +
      '</div>';
    return '<article class="card">' +
      '<div class="thumb" data-open="' + it.id + '">' + thumbHtml(it) + badge + '</div>' +
      '<div class="body"><h3>' + esc(it.title) + '</h3>' + meta + details +
      '<div class="actions">' + actionHtml(it) + writeActions(it) + '</div></div></article>';
  }

  function matches(it){
    if (state.cat && it.category !== state.cat) return false;
    if (!state.q) return true;
    var q = state.q.toLowerCase();
    return (it.title + " " + it.category).toLowerCase().indexOf(q) >= 0;
  }

  function bindCards(){
    Array.prototype.forEach.call(document.querySelectorAll("[data-open]"), function(node){
      node.addEventListener("click", function(ev){
        if (ev.target.closest && ev.target.closest("audio")) return;
        if (ev.target.closest && ev.target.closest("[data-rn],[data-rm]")) return;
        var id = node.getAttribute("data-open");
        var item = null;
        for (var i = 0; i < state.items.length; i++) if (state.items[i].id === id) item = state.items[i];
        if (item) openViewer(item);
      });
    });
  }

  function render(){
    var visible = state.items.filter(matches);
    var html = "";
    if (!state.items.length){
      html = '<div class="empty">' + SVG.layers + '<b>مفيش ملفات لسه</b><span>افتح التطبيق على الموبايل وأضف أول ملف أو شارك مجلد.</span></div>';
    } else if (!visible.length){
      html = '<div class="empty">' + SVG.grid + '<b>مفيش نتائج</b><span>جرّب كلمة تانية أو اختار قسم تاني.</span></div>';
    } else if (state.cat || mode === "browse"){
      html = '<div class="grid">' + visible.map(cardHtml).join("") + '</div>';
    } else {
      var order = [], groups = {};
      visible.forEach(function(it){
        if (!groups[it.category]) { groups[it.category] = []; order.push(it.category); }
        groups[it.category].push(it);
      });
      order.forEach(function(name){
        html += '<div class="sec"><span class="tile">' + SVG.layers + '</span><h2>' + esc(name) + '</h2><span class="n">' + groups[name].length + '</span></div>';
        html += '<div class="grid">' + groups[name].map(cardHtml).join("") + '</div>';
      });
    }
    el("content").innerHTML = html;
    bindCards();
  }

  function renderChips(){
    var html = '<button class="cat' + (state.cat ? "" : " on") + '" data-cat="">' + SVG.grid + 'الكل<span class="n">' + state.items.length + '</span></button>';
    state.cats.forEach(function(c){
      html += '<button class="cat' + (state.cat === c.name ? " on" : "") + '" data-cat="' + esc(c.name) + '">' + SVG.tag + esc(c.name) + '<span class="n">' + c.count + '</span></button>';
    });
    el("chips").innerHTML = html;
    Array.prototype.forEach.call(el("chips").querySelectorAll(".cat"), function(b){
      b.addEventListener("click", function(){ state.cat = b.getAttribute("data-cat") || ""; renderChips(); render(); });
    });
  }

  function renderCrumbs(data){
    var crumbs = data.crumbs || [];
    el("chips").innerHTML = crumbs.map(function(c, i){
      return '<a class="cat' + (i === crumbs.length - 1 ? " on" : "") + '" href="' + c.url + '">' + SVG.folder + esc(c.name) + '</a>';
    }).join("");
  }

  function renderStats(data){
    if (mode === "browse"){
      var folders = state.items.filter(function(i){ return i.kind === "folder"; }).length;
      el("stats").innerHTML =
        '<span class="stat">' + SVG.file + '<b>' + (state.items.length - folders) + '</b> ملف</span>' +
        '<span class="stat">' + SVG.folder + '<b>' + folders + '</b> مجلد</span>' +
        '<span class="stat">' + SVG.layers + esc(data.shareTitle || "") + '</span>';
      return;
    }
    el("stats").innerHTML =
      '<span class="stat">' + SVG.file + '<b>' + state.items.length + '</b> ملف</span>' +
      '<span class="stat">' + SVG.tag + '<b>' + state.cats.length + '</b> قسم</span>' +
      '<span class="stat">' + SVG.size + esc(data.totalSize) + '</span>' +
      '<span class="stat">' + SVG.layers + esc(data.themeLabel) + '</span>';
  }

  function apply(data){
    state.items = data.items || [];
    state.cats = data.categories || [];
    state.version = data.version;
    if (mode === "browse"){
      state.shareId = data.shareId || "";
      state.writable = data.writable === true;
      state.canWrite = data.canWrite === true;
    } else {
      state.shareId = "";
      state.writable = false;
      state.canWrite = false;
    }
    renderWriteBar();
    if (data.title){ el("brand").textContent = data.title; el("heroTitle").textContent = data.title; }
    renderStats(data);
    if (mode === "browse"){
      renderCrumbs(data);
      var trail = (data.crumbs || []).map(function(c){ return c.name; }).join(" › ");
      if (trail) el("heroSub").textContent = trail;
    } else {
      renderChips();
    }
    render();
  }

  function load(){
    var target = mode === "browse" ? ("api/browse" + location.search) : "api/site";
    return fetch(target, {cache: "no-store"}).then(function(r){
      if (!r.ok) throw new Error("bad");
      return r.json();
    }).then(apply).catch(function(){});
  }

  function tick(){
    fetch("api/version", {cache: "no-store"}).then(function(r){ return r.json(); }).then(function(d){
      if (d.version !== state.version) load();
    }).catch(function(){});
  }

  /* ------------------------------ viewer ------------------------------ */
  var ov = el("ov"), ovBody = el("ovBody"), ovTitle = el("ovTitle"), ovDl = el("ovDl"), ovExtra = el("ovExtra");
  var zoom = { s: 1, x: 0, y: 0, img: null, dragging: false, sx: 0, sy: 0, ox: 0, oy: 0 };
  var pinch = { active: false, d0: 0, s0: 1 };

  function closeViewer(){
    var v = ovBody.querySelector("video");
    if (v) { try { v.pause(); } catch(e) {} }
    ovBody.innerHTML = "";
    ovExtra.innerHTML = "";
    ov.classList.remove("is-video");
    ov.classList.remove("is-image");
    ov.hidden = true;
    document.body.style.overflow = "";
    zoom = { s: 1, x: 0, y: 0, img: null, dragging: false, sx: 0, sy: 0, ox: 0, oy: 0 };
  }

  function applyZoom(){
    if (!zoom.img) return;
    zoom.img.style.transform = "translate(" + zoom.x + "px," + zoom.y + "px) scale(" + zoom.s + ")";
  }

  function openImage(item){
    ov.classList.add("is-image");
    ov.classList.remove("is-video");
    ovTitle.textContent = item.title;
    ovDl.href = item.download;
    ovBody.innerHTML = '<div class="zoomwrap" id="zw"><img id="zi" src="' + item.url + '" alt="' + esc(item.title) + '"><div class="zoomhint">اضغط مرتين للتكبير · اسحب للتنقل</div></div>';
    ovExtra.innerHTML =
      '<button class="ovbtn" type="button" id="zin">' + SVG.plus + '<span>تكبير</span></button>' +
      '<button class="ovbtn" type="button" id="zout">' + SVG.minus + '<span>تصغير</span></button>' +
      '<button class="ovbtn" type="button" id="zreset">' + SVG.reset + '<span>الحجم الأصلي</span></button>';
    zoom.img = el("zi");
    zoom.s = 1; zoom.x = 0; zoom.y = 0; applyZoom();
    ov.hidden = false;
    document.body.style.overflow = "hidden";

    el("zin").addEventListener("click", function(){ zoom.s = Math.min(6, zoom.s * 1.35); applyZoom(); });
    el("zout").addEventListener("click", function(){ zoom.s = Math.max(1, zoom.s / 1.35); if (zoom.s === 1){ zoom.x = 0; zoom.y = 0; } applyZoom(); });
    el("zreset").addEventListener("click", function(){ zoom.s = 1; zoom.x = 0; zoom.y = 0; applyZoom(); });

    var wrap = el("zw");
    wrap.addEventListener("wheel", function(e){
      e.preventDefault();
      zoom.s = Math.max(1, Math.min(6, zoom.s * (e.deltaY < 0 ? 1.12 : 0.89)));
      if (zoom.s === 1){ zoom.x = 0; zoom.y = 0; }
      applyZoom();
    }, { passive: false });
    wrap.addEventListener("dblclick", function(){
      if (zoom.s > 1.05){ zoom.s = 1; zoom.x = 0; zoom.y = 0; } else { zoom.s = 2.5; }
      applyZoom();
    });
    wrap.addEventListener("pointerdown", function(e){
      if (zoom.s <= 1) return;
      zoom.dragging = true; zoom.sx = e.clientX; zoom.sy = e.clientY;
      zoom.ox = zoom.x; zoom.oy = zoom.y;
      try { wrap.setPointerCapture(e.pointerId); } catch(err) {}
    });
    wrap.addEventListener("pointermove", function(e){
      if (!zoom.dragging) return;
      zoom.x = zoom.ox + (e.clientX - zoom.sx);
      zoom.y = zoom.oy + (e.clientY - zoom.sy);
      applyZoom();
    });
    wrap.addEventListener("pointerup", function(){ zoom.dragging = false; });
    wrap.addEventListener("pointercancel", function(){ zoom.dragging = false; });
    wrap.addEventListener("touchstart", function(e){
      if (e.touches.length === 2){
        pinch.active = true;
        pinch.d0 = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
        pinch.s0 = zoom.s;
      }
    }, { passive: true });
    wrap.addEventListener("touchmove", function(e){
      if (pinch.active && e.touches.length === 2 && pinch.d0 > 0){
        var d = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
        zoom.s = Math.max(1, Math.min(6, pinch.s0 * (d / pinch.d0)));
        applyZoom();
      }
    }, { passive: true });
    wrap.addEventListener("touchend", function(e){ if (e.touches.length < 2) pinch.active = false; });
  }

  function fmtTime(sec){
    if (!isFinite(sec) || sec < 0) sec = 0;
    var m = Math.floor(sec / 60), rest = Math.floor(sec % 60);
    return m + ":" + (rest < 10 ? "0" : "") + rest;
  }

  function relatedHtml(current){
    var others = state.items.filter(function(i){
      return i.kind !== "folder" && i.id !== current.id && i.category === current.category;
    }).slice(0, 6);
    if (!others.length) return "";
    return '<div class="related">' +
      '<div class="relhead">' + SVG.layers + 'باقي ملفات ' + esc(current.category) + '</div>' +
      others.map(function(i){
        return '<button class="relitem" type="button" data-rel="' + i.id + '">' +
          '<span class="relglyph ' + (SVG[i.kind] ? i.kind : "file") + '">' + (SVG[i.kind] || SVG.file) + '</span>' +
          '<span class="reltext"><b>' + esc(i.title) + '</b><i>' + esc(i.kindLabel) + ' · ' + esc(i.size) + '</i></span>' +
          '<span class="relgo">' + SVG.play_small + '</span></button>';
      }).join("") +
      '</div>';
  }

  function openVideo(item){
    ovTitle.textContent = item.title;
    ovDl.href = item.download;
    ov.classList.add("is-video");
    ov.classList.remove("is-image");
    ovBody.innerHTML =
      '<div class="vplayer">' +
        '<video id="v" playsinline preload="metadata" src="' + item.url + '"></video>' +
        '<div class="vctrl">' +
          '<button class="vbtn" id="pp" type="button">' + SVG.pause + '</button>' +
          '<button class="vbtn" id="back10" type="button">' + SVG.back + '<span>١٠</span></button>' +
          '<button class="vbtn" id="fwd10" type="button">' + SVG.fwd + '<span>١٠</span></button>' +
          '<input class="vseek" id="seek" type="range" min="0" max="1000" value="0" step="1">' +
          '<span class="vtime" id="time">0:00 / 0:00</span>' +
          '<button class="vbtn" id="fs" type="button">' + SVG.expand + '</button>' +
        '</div>' +
      '</div>' + relatedHtml(item);
    ovExtra.innerHTML = "";
    ov.hidden = false;
    document.body.style.overflow = "hidden";

    var v = el("v"), pp = el("pp"), seek = el("seek"), time = el("time");
    function paintPlay(){
      pp.innerHTML = v.paused ? SVG.play_small : SVG.pause;
    }
    pp.addEventListener("click", function(){
      if (v.paused) { v.play().catch(function(){}); } else { v.pause(); }
    });
    v.addEventListener("play", paintPlay);
    v.addEventListener("pause", paintPlay);
    v.addEventListener("loadedmetadata", function(){ time.textContent = "0:00 / " + fmtTime(v.duration); });
    v.addEventListener("timeupdate", function(){
      if (v.duration > 0) seek.value = String(Math.round((v.currentTime / v.duration) * 1000));
      time.textContent = fmtTime(v.currentTime) + " / " + fmtTime(v.duration);
    });
    seek.addEventListener("input", function(){
      if (v.duration > 0) v.currentTime = (Number(seek.value) / 1000) * v.duration;
    });
    el("back10").addEventListener("click", function(){ v.currentTime = Math.max(0, v.currentTime - 10); });
    el("fwd10").addEventListener("click", function(){ v.currentTime = Math.min(v.duration || 1e9, v.currentTime + 10); });
    el("fs").addEventListener("click", function(){
      var box = ovBody.querySelector(".vplayer");
      if (document.fullscreenElement) { document.exitFullscreen(); }
      else if (box && box.requestFullscreen) { box.requestFullscreen(); }
    });
    v.addEventListener("click", function(){ if (v.paused) v.play().catch(function(){}); else v.pause(); });
    v.addEventListener("error", function(){
      ovBody.innerHTML = '<div class="empty">' + SVG.video + '<b>المتصفح مش قادر يشغّل الصيغة دي</b><span>نزّل الملف وشغّله على الموبايل.</span></div>';
    });
    Array.prototype.forEach.call(ovBody.querySelectorAll("[data-rel]"), function(node){
      node.addEventListener("click", function(){
        var id = node.getAttribute("data-rel");
        for (var i = 0; i < state.items.length; i++){
          if (state.items[i].id === id) { openViewer(state.items[i]); return; }
        }
      });
    });
    v.play().catch(function(){});
    paintPlay();
  }

  function openViewer(item){
    if (item.kind === "video") openVideo(item);
    else if (item.kind === "image") openImage(item);
    else window.open(item.url, "_blank");
  }

  el("ovClose").addEventListener("click", closeViewer);
  document.addEventListener("keydown", function(e){ if (e.key === "Escape" && !ov.hidden) closeViewer(); });

  var qField = el("q"), wrap = el("searchwrap");
  qField.addEventListener("input", function(){
    state.q = qField.value.trim();
    wrap.classList.toggle("hastext", qField.value.length > 0);
    render();
  });
  qField.addEventListener("keydown", function(e){
    if (e.key === "Escape"){ qField.value = ""; state.q = ""; wrap.classList.remove("hastext"); qField.blur(); render(); }
  });
  el("sbtn").addEventListener("click", function(){ qField.focus(); });
  el("sclear").addEventListener("click", function(){
    qField.value = ""; state.q = ""; wrap.classList.remove("hastext"); qField.blur(); render();
  });


  /* ------------------------------ write access ------------------------------ */
  var wq = { items: [], running: 0, max: 2 };
  var dirTokens = {};
  var pickers = null;

  function canWrite(){ return mode === "browse" && state.canWrite === true; }
  function currentToken(){
    var m = new URLSearchParams(location.search);
    return m.get("t") || "";
  }
  function fsQuery(token){
    var out = "?s=" + encodeURIComponent(state.shareId || "");
    var t = token === undefined ? currentToken() : token;
    if (t) out += "&t=" + encodeURIComponent(t);
    return out;
  }
  function api(path, body){
    var opt = {method: body ? "POST" : "GET", cache: "no-store"};
    if (body){ opt.headers = {"Content-Type": "application/json"}; opt.body = JSON.stringify(body); }
    return fetch(path, opt).then(function(r){
      return r.json().catch(function(){ return {}; }).then(function(j){ return {ok: r.ok, code: r.status, body: j || {}}; });
    }).catch(function(){ return {ok: false, code: -1, body: {}}; });
  }
  function reasonFor(err){
    var code = err && err.code;
    var kind = err && err.body && err.body.error;
    if (code === 507 || kind === "space") return "مساحة الخادم قربت تخلص";
    if (kind === "nogrant") return "المجلد مش متفعّل للكتابة على الجهاز";
    if (kind === "readonly") return "المجلد للقراءة بس";
    if (kind === "token") return "محتاج تسجيل دخول";
    if (code === 403) return "مش مسموح";
    return "فشل الرفع";
  }

  function renderWriteBar(){
    var bar = el("writebar"), box = el("upbox"), note = el("wnote");
    if (!bar || !box) return;
    bar.classList.toggle("on", canWrite());
    box.classList.toggle("on", canWrite() && wq.items.length > 0);
    if (!note) return;
    if (mode !== "browse" || canWrite()){ note.classList.remove("on"); note.innerHTML = ""; return; }
    note.classList.add("on");
    if (state.writable){
      note.innerHTML = "<b>الكتابة مقفولة لحد ما تسجّل الدخول.</b> اضغط «دخول» فوق واكتب كلمة السر، وبعدها أدوات الرفع هتظهر هنا.";
    } else {
      note.innerHTML = "<b>المجلد ده للقراءة بس.</b> عشان تفتح الكتابة: من تطبيق الخادم افتح المجلد، وشغّل «الكتابة للعملاء»، وبعدها اعمل تحديث للصفحة.";
    }
  }

  function renderUp(){
    var box = el("upbox");
    if (!box) return;
    box.classList.toggle("on", canWrite() && wq.items.length > 0);
    box.innerHTML = wq.items.map(function(item, i){
      var pct = item.size > 0 ? Math.min(100, Math.round((item.sent / item.size) * 100)) : 0;
      var label = item.state === "done" ? "تم" : item.state === "fail" ? (item.error || "فشل")
        : item.state === "up" ? pct + "%" : item.state === "prep" ? "بيتجهّز" : "في الانتظار";
      var cls = item.state === "done" ? "done" : item.state === "fail" ? "fail" : "";
      var retry = item.state === "fail" ? '<button class="mini" data-retry="' + i + '">إعادة</button>' : '';
      return '<div class="uprow"><span class="upname">' + esc(item.label) + '</span>' +
        '<span class="upbar"><i style="width:' + pct + '%"></i></span>' +
        '<span class="upstate ' + cls + '">' + esc(label) + '</span>' + retry + '</div>';
    }).join("");
    Array.prototype.forEach.call(box.querySelectorAll("[data-retry]"), function(b){
      b.addEventListener("click", function(){
        var item = wq.items[Number(b.getAttribute("data-retry"))];
        if (!item) return;
        item.state = "wait"; item.sent = 0; item.error = "";
        renderUp(); pump();
      });
    });
  }

  function withRetry(fn, tries){
    return fn().catch(function(err){
      if (tries <= 1) throw err;
      return new Promise(function(done){ setTimeout(done, 800); }).then(function(){ return withRetry(fn, tries - 1); });
    });
  }

  function sendChunk(item, blob, index, token){
    return new Promise(function(resolve, reject){
      var xhr = new XMLHttpRequest();
      xhr.open("POST", "api/fs/upload/chunk" + fsQuery(token) + "&uid=" + encodeURIComponent(item.uid) + "&i=" + index);
      xhr.setRequestHeader("Content-Type", "application/octet-stream");
      xhr.upload.onprogress = function(e){
        if (e.lengthComputable){ item.sent = item.base + e.loaded; renderUp(); }
      };
      xhr.onload = function(){
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else reject({code: xhr.status, body: {}});
      };
      xhr.onerror = function(){ reject({code: -1, body: {}}); };
      xhr.send(blob);
    });
  }

  function ensureFolder(rel){
    if (!rel) return Promise.resolve(currentToken());
    var parts = rel.split("/").filter(function(p){ return p.length > 0; });
    var acc = "";
    var chain = Promise.resolve(currentToken());
    parts.forEach(function(part){
      acc = acc ? acc + "/" + part : part;
      chain = chain.then(function(token){
        if (dirTokens[acc]) return dirTokens[acc];
        return api("api/fs/mkdir" + fsQuery(token), {name: part}).then(function(res){
          if (!res.ok) throw {code: res.code, body: res.body};
          dirTokens[acc] = res.body.t || "";
          return dirTokens[acc];
        });
      });
    });
    return chain;
  }

  function uploadItem(item){
    item.state = "prep";
    renderUp();
    return ensureFolder(item.rel).then(function(token){
      item.token = token;
      return api("api/fs/upload/init" + fsQuery(token), {name: item.name, size: item.size}).then(function(init){
        if (!init.ok) throw {code: init.code, body: init.body};
        item.uid = init.body.uid;
        var chunkSize = init.body.chunkSize || 1048576;
        var total = Math.max(1, Math.ceil(item.size / chunkSize));
        return api("api/fs/upload/status?uid=" + encodeURIComponent(item.uid)).then(function(st){
          var have = {};
          (st.body.chunks || []).forEach(function(index){ have[index] = true; });
          item.state = "up";
          renderUp();
          var chain = Promise.resolve();
          for (var index = 0; index < total; index++){
            (function(i){
              chain = chain.then(function(){
                var from = i * chunkSize;
                var to = Math.min(item.size, from + chunkSize);
                item.base = from;
                if (have[i]){ item.sent = to; renderUp(); return; }
                var blob = item.file.slice(from, to);
                return withRetry(function(){ return sendChunk(item, blob, i, token); }, 3);
              });
            })(index);
          }
          return chain;
        });
      }).then(function(){
        return api("api/fs/upload/finish" + fsQuery(item.token), {uid: item.uid}).then(function(fin){
          if (!fin.ok) throw {code: fin.code, body: fin.body};
          item.state = "done";
          item.finalName = fin.body.name || item.name;
          item.sent = item.size;
        });
      });
    }).then(function(){
      renderUp();
      load();
    }).catch(function(err){
      item.state = "fail";
      item.error = reasonFor(err);
      renderUp();
    });
  }

  function pump(){
    while (wq.running < wq.max){
      var next = null;
      for (var i = 0; i < wq.items.length; i++){
        if (wq.items[i].state === "wait"){ next = wq.items[i]; break; }
      }
      if (!next) return;
      next.state = "prep";
      wq.running++;
      uploadItem(next).then(function(){ wq.running--; pump(); });
    }
  }

  function enqueue(files){
    files.forEach(function(entry){
      if (!entry || !entry.file) return;
      var rel = entry.rel || "";
      wq.items.push({
        file: entry.file,
        name: entry.file.name,
        label: (rel ? rel : "") + entry.file.name,
        rel: rel,
        size: entry.file.size,
        sent: 0,
        state: "wait",
        error: ""
      });
    });
    renderUp();
    pump();
  }

  function walkEntry(entry, path, out){
    return new Promise(function(done){
      if (!entry) return done();
      if (entry.isFile){
        entry.file(function(file){ out.push({file: file, rel: path}); done(); }, function(){ done(); });
        return;
      }
      if (!entry.isDirectory) return done();
      var reader = entry.createReader();
      var collected = [];
      var readBatch = function(){
        reader.readEntries(function(entries){
          if (!entries.length){
            var chain = Promise.resolve();
            collected.forEach(function(child){ chain = chain.then(function(){ return walkEntry(child, path + entry.name + "/", out); }); });
            chain.then(function(){ done(); });
            return;
          }
          collected = collected.concat(Array.prototype.slice.call(entries));
          readBatch();
        }, function(){ done(); });
      };
      readBatch();
    });
  }

  function setupWrite(){
    if (pickers) return;
    var fileInput = document.createElement("input");
    fileInput.type = "file";
    fileInput.multiple = true;
    fileInput.style.display = "none";
    document.body.appendChild(fileInput);
    fileInput.addEventListener("change", function(){
      var list = [];
      Array.prototype.forEach.call(fileInput.files || [], function(f){ list.push({file: f, rel: ""}); });
      enqueue(list);
      fileInput.value = "";
    });

    var dirInput = document.createElement("input");
    dirInput.type = "file";
    dirInput.multiple = true;
    dirInput.webkitdirectory = true;
    dirInput.style.display = "none";
    document.body.appendChild(dirInput);
    dirInput.addEventListener("change", function(){
      var list = [];
      Array.prototype.forEach.call(dirInput.files || [], function(f){
        var rel = f.webkitRelativePath || "";
        var parts = rel.split("/");
        parts.pop();
        list.push({file: f, rel: parts.join("/")});
      });
      enqueue(list);
      dirInput.value = "";
    });

    pickers = {file: fileInput, dir: dirInput};
    el("upFiles").addEventListener("click", function(){ if (canWrite()) fileInput.click(); });
    el("upFolder").addEventListener("click", function(){ if (canWrite()) dirInput.click(); });
    el("mkDir").addEventListener("click", function(){
      if (!canWrite()) return;
      var name = window.prompt("اسم المجلد الجديد");
      if (!name) return;
      api("api/fs/mkdir" + fsQuery(), {name: name}).then(function(res){
        if (!res.ok){ window.alert(reasonFor({code: res.code, body: res.body})); return; }
        load();
      });
    });

    var dragDepth = 0;
    var overlay = el("dropov");
    document.addEventListener("dragenter", function(e){
      if (!canWrite()) return;
      e.preventDefault();
      dragDepth++;
      overlay.classList.add("on");
    });
    document.addEventListener("dragover", function(e){ if (canWrite()) e.preventDefault(); });
    document.addEventListener("dragleave", function(e){
      if (!canWrite()) return;
      dragDepth = Math.max(0, dragDepth - 1);
      if (dragDepth === 0) overlay.classList.remove("on");
    });
    document.addEventListener("drop", function(e){
      if (!canWrite()) return;
      e.preventDefault();
      dragDepth = 0;
      overlay.classList.remove("on");
      var items = e.dataTransfer ? e.dataTransfer.items : null;
      if (!items || !items.length) return;
      var collected = [];
      var chain = Promise.resolve();
      Array.prototype.forEach.call(items, function(item){
        var entry = item.webkitGetAsEntry ? item.webkitGetAsEntry() : null;
        if (!entry) return;
        chain = chain.then(function(){ return walkEntry(entry, "", collected); });
      });
      chain.then(function(){ enqueue(collected); });
    });

    document.addEventListener("click", function(e){
      var rename = e.target.closest ? e.target.closest("[data-rn]") : null;
      if (rename && canWrite()){
        e.preventDefault();
        e.stopPropagation();
        var token = rename.getAttribute("data-rn");
        var current = rename.getAttribute("data-name") || "";
        var next = window.prompt("الاسم الجديد", current);
        if (!next || next === current) return;
        api("api/fs/rename" + fsQuery() + "&t=" + encodeURIComponent(token), {name: next}).then(function(res){
          if (!res.ok){ window.alert(reasonFor({code: res.code, body: res.body})); return; }
          load();
        });
        return;
      }
      var remove = e.target.closest ? e.target.closest("[data-rm]") : null;
      if (remove && canWrite()){
        e.preventDefault();
        e.stopPropagation();
        var target = remove.getAttribute("data-rm");
        var label = remove.getAttribute("data-name") || "";
        if (!window.confirm("حذف " + label + "؟")) return;
        api("api/fs/delete" + fsQuery() + "&t=" + encodeURIComponent(target), {}).then(function(res){
          if (!res.ok){ window.alert(reasonFor({code: res.code, body: res.body})); return; }
          load();
        });
      }
    });
  }

  state.view = readPref("view", "grid");
  state.size = readPref("size", "s");
  if (["grid", "list", "details"].indexOf(state.view) < 0) state.view = "grid";
  if (["s", "m", "l"].indexOf(state.size) < 0) state.size = "s";
  applyLayout();
  Array.prototype.forEach.call(document.querySelectorAll("#viewseg button"), function(b){
    b.addEventListener("click", function(){
      state.view = b.getAttribute("data-view");
      savePref("view", state.view);
      applyLayout();
    });
  });
  Array.prototype.forEach.call(document.querySelectorAll("#sizeseg button"), function(b){
    b.addEventListener("click", function(){
      state.size = b.getAttribute("data-size");
      savePref("size", state.size);
      applyLayout();
    });
  });
  setupWrite();
  load();
  setInterval(tick, 3000);
  document.addEventListener("visibilitychange", function(){ if (!document.hidden) tick(); });
})();
</script>
</body>
</html>"""
    }

    fun siteJson(cfg: ServerConfig, user: String, isAdmin: Boolean, items: List<MediaItem>): String {
        val counts = LinkedHashMap<String, Int>()
        items.forEach { item ->
            val name = Fmt.sectionOf(item)
            counts[name] = (counts[name] ?: 0) + 1
        }
        val categories = LinkedHashMap<String, Int>()
        Store.sections().forEach { name -> if (counts.containsKey(name)) categories[name] = counts.getValue(name) }
        counts.filterKeys { !categories.containsKey(it) }.forEach { (name, count) -> categories[name] = count }
        var totalSize = 0L
        items.forEach { if (it.sizeBytes > 0) totalSize += it.sizeBytes }
        val root = JSONObject()
        root.put("title", cfg.siteTitle)
        root.put("theme", cfg.themeMode.name)
        root.put("themeLabel", cfg.themeMode.labelAr)
        root.put("user", user)
        root.put("isAdmin", isAdmin)
        root.put("version", Store.version.get())
        root.put("totalSize", Fmt.size(totalSize))
        val cats = JSONArray()
        categories.forEach { entry ->
            cats.put(JSONObject().put("name", entry.key).put("count", entry.value))
        }
        root.put("categories", cats)
        val array = JSONArray()
        items.forEach { item ->
            val folder = item.isFolder
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("category", Fmt.sectionOf(item))
                    .put("kind", if (folder) "folder" else Fmt.kindKey(item.mimeType, item.fileName))
                    .put("kindLabel", if (folder) "مجلد" else Fmt.kindLabel(item.mimeType, item.fileName))
                    .put("size", if (folder) "" else Fmt.size(item.sizeBytes))
                    .put("sizeBytes", if (folder) 0L else item.sizeBytes)
                    .put("date", Fmt.date(item.addedAt))
                    .put("url", if (folder) "/f?s=" + item.id else "/media/" + item.id)
                    .put("download", if (folder) "" else "/media/" + item.id + "?dl=1")
                    .put("mime", if (folder) "inode/directory" else Fmt.mimeFor(item.mimeType, item.fileName))
                    .put("orig", if (isAdmin && !folder) item.fileName else "")
                    .put("writable", folder && item.writable)
            )
        }
        root.put("items", array)
        return root.toString()
    }

    data class Crumb(val name: String, val url: String)

    /** One entry inside a shared folder, reduced to its approved name and an opaque token. */
    data class BrowseItem(
        val name: String,
        val token: String,
        val isDir: Boolean,
        val mime: String,
        val size: Long,
        val modified: Long
    )

    fun browseJson(
        cfg: ServerConfig,
        user: String,
        isAdmin: Boolean,
        share: MediaItem,
        shareTitle: String,
        crumbs: List<Crumb>,
        entries: List<BrowseItem>,
        canWrite: Boolean
    ): String {
        val root = JSONObject()
        root.put("title", cfg.siteTitle)
        root.put("shareTitle", shareTitle)
        root.put("user", user)
        root.put("isAdmin", isAdmin)
        root.put("version", Store.version.get())
        root.put("themeLabel", cfg.themeMode.labelAr)
        root.put("shareId", share.id)
        root.put("writable", share.writable)
        root.put("canWrite", canWrite)
        root.put("folderToken", "")
        val crumbArray = JSONArray()
        crumbs.forEach { crumb ->
            crumbArray.put(JSONObject().put("name", crumb.name).put("url", crumb.url))
        }
        root.put("crumbs", crumbArray)
        val array = JSONArray()
        entries.forEach { entry ->
            val browseUrl = "/f?s=" + share.id + "&t=" + entry.token
            val serveUrl = "/d?s=" + share.id + "&t=" + entry.token
            array.put(
                JSONObject()
                    .put("id", entry.token)
                    .put("title", entry.name)
                    .put("category", Fmt.sectionOf(share))
                    .put("kind", if (entry.isDir) "folder" else Fmt.kindKey(entry.mime, entry.name))
                    .put("kindLabel", if (entry.isDir) "مجلد" else Fmt.kindLabel(entry.mime, entry.name))
                    .put("size", if (entry.isDir) "" else Fmt.size(entry.size))
                    .put("sizeBytes", if (entry.isDir) 0L else entry.size)
                    .put("date", Fmt.date(entry.modified))
                    .put("url", if (entry.isDir) browseUrl else serveUrl)
                    .put("download", if (entry.isDir) "" else serveUrl + "&dl=1")
                    .put("mime", if (entry.isDir) "inode/directory" else Fmt.mimeFor(entry.mime, entry.name))
                    .put("orig", if (isAdmin && !entry.isDir) entry.name else "")
            )
        }
        root.put("items", array)
        return root.toString()
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    // Inline icons: no icon font or image requests, they inherit the text colour.
    private const val PRISM = "<svg viewBox=\"0 0 24 24\" fill=\"none\"><path d=\"M12 3.6L21 20.2H3z\" fill=\"#06101f\" fill-opacity=\".85\"/><path d=\"M7.6 17.2h8.8\" stroke=\"#e6f7ff\" stroke-width=\"1.6\" stroke-linecap=\"round\"/></svg>"
    private const val PRISM_LARGE = "<svg class=\"prism\" viewBox=\"0 0 24 24\" fill=\"none\"><path d=\"M12 2.6L22 21H2z\" stroke=\"#7dd3fc\" stroke-width=\".7\" stroke-linejoin=\"round\"/><path d=\"M7.2 17.4h9.6\" stroke=\"#a78bfa\" stroke-width=\".8\" stroke-linecap=\"round\"/></svg>"
    private const val ICON_USER = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linecap=\"round\"><circle cx=\"12\" cy=\"8.4\" r=\"3.6\"/><path d=\"M4.8 20c.8-3.6 3.8-5.6 7.2-5.6s6.4 2 7.2 5.6\"/></svg>"
    private const val ICON_EXIT = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linecap=\"round\"><path d=\"M14 4.6H6.4A1.8 1.8 0 0 0 4.6 6.4v11.2A1.8 1.8 0 0 0 6.4 19.4H14\"/><path d=\"M15.6 8.4L19.6 12l-4 3.6\"/><path d=\"M9.6 12h10\"/></svg>"
    private const val ICON_SHIELD = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linejoin=\"round\"><path d=\"M12 3.4l7 2.6v5.6c0 4-3 7-7 8.8-4-1.8-7-4.8-7-8.8V6z\"/><path d=\"M9 12.2l2.2 2.2 3.8-4\"/></svg>"
    private const val ICON_SEARCH = "<svg class=\"sicon\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"#9ec9ee\" stroke-width=\"1.9\" stroke-linecap=\"round\"><circle cx=\"10.8\" cy=\"10.8\" r=\"6.6\"/><path d=\"M15.6 15.6L20.4 20.4\"/></svg>"
    private const val ICON_DOWNLOAD = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.8\" stroke-linecap=\"round\"><path d=\"M12 3.8v10.6\"/><path d=\"M7.8 10.6L12 14.8l4.2-4.2\"/><path d=\"M4.8 18.6h14.4\"/></svg>"
    private const val ICON_GRID = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\"><rect x=\"3.4\" y=\"3.4\" width=\"7.2\" height=\"7.2\" rx=\"2\"/><rect x=\"13.4\" y=\"3.4\" width=\"7.2\" height=\"7.2\" rx=\"2\"/><rect x=\"3.4\" y=\"13.4\" width=\"7.2\" height=\"7.2\" rx=\"2\"/><rect x=\"13.4\" y=\"13.4\" width=\"7.2\" height=\"7.2\" rx=\"2\"/></svg>"
    private const val ICON_LIST = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linecap=\"round\"><path d=\"M4 6.4h16M4 12h16M4 17.6h16\"/></svg>"
    private const val ICON_DETAILS = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linecap=\"round\"><rect x=\"3.6\" y=\"4.4\" width=\"16.8\" height=\"15.2\" rx=\"2.6\"/><path d=\"M7.4 9h9.2M7.4 12.4h9.2M7.4 15.8h5.4\"/></svg>"
    private const val ICON_CLOSE = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.9\" stroke-linecap=\"round\"><path d=\"M6.4 6.4l11.2 11.2M17.6 6.4L6.4 17.6\"/></svg>"
}
