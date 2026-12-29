using System;

namespace MasServer
{
    /// <summary>The page the server serves: Arabic, right to left, dark, and it can upload.</summary>
    public static class Web
    {
        public static string Message(string text)
        {
            return "<!doctype html><html dir='rtl'><head><meta charset='utf-8'>" +
                "<style>body{margin:0;min-height:100vh;background:#05070d;color:#eef4ff;font-family:Segoe UI,Tahoma;" +
                "display:grid;place-items:center;font-size:16px}</style></head><body><div>" + text + "</div></body></html>";
        }

        public static string Page(string title)
        {
            string safe = (title ?? "MAS Server").Replace("<", "").Replace(">", "");
            return Template.Replace("__TITLE__", safe);
        }

        private const string Template = @"<!doctype html>
<html lang='ar' dir='rtl'>
<head>
<meta charset='utf-8'>
<meta name='viewport' content='width=device-width,initial-scale=1'>
<title>__TITLE__</title>
<style>
*{box-sizing:border-box}
body{margin:0;min-height:100vh;color:#eef4ff;font-family:Segoe UI,Tahoma,sans-serif;font-size:14px;
 background:radial-gradient(900px 500px at 90% -10%,rgba(124,58,237,.22),transparent 60%),linear-gradient(180deg,#05070d,#070c16 45%,#05070d)}
header{display:flex;align-items:center;gap:12px;padding:14px 20px;border-bottom:1px solid #16233a;background:rgba(7,11,20,.92)}
.logo{width:36px;height:36px;border-radius:11px;background:linear-gradient(145deg,#38bdf8,#7c3aed);display:grid;place-items:center;font-weight:700;color:#06101f}
.brand{font-size:16px;font-weight:700}
.spacer{flex:1}
.chip{border:1px solid #26405f;background:rgba(13,23,40,.85);border-radius:999px;padding:6px 12px;font-size:12px;color:#c3d2e8}
.chip.live{color:#6ee7b7;border-color:#1c5c46}
main{max-width:1180px;margin:0 auto;padding:20px}
.hero{border:1px solid #1e2a3f;border-radius:20px;padding:22px;background:linear-gradient(180deg,rgba(30,41,59,.55),rgba(9,14,26,.85));margin-bottom:16px}
.hero h1{margin:0 0 8px;font-size:26px}
.hero p{margin:0;color:#9fb4d4;font-size:13px}
.tools{display:flex;gap:10px;margin-bottom:14px}
.search{flex:1;display:flex;align-items:center;gap:8px;border:1px solid #26405f;background:rgba(13,23,40,.9);border-radius:14px;padding:10px 14px}
.search input{flex:1;border:0;background:transparent;color:#eef4ff;font-family:inherit;font-size:14px;outline:none}
.writebar{display:none;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:14px;padding:10px 12px;border-radius:14px;
 border:1px solid #26405f;background:linear-gradient(180deg,rgba(15,118,110,.18),rgba(13,23,40,.9))}
.writebar.on{display:flex}
.wbtn{border:0;border-radius:11px;padding:9px 14px;font-family:inherit;font-size:12.5px;font-weight:600;color:#fff;background:#0f766e;cursor:pointer}
.wbtn.alt{background:#1e40af}
.wbtn.ghost{background:rgba(255,255,255,.06);border:1px solid #2a4566;color:#c3d2e8}
.wlabel{font-size:11.5px;color:#9fb4d4}
.wnote{display:none;margin-bottom:14px;padding:11px 14px;border-radius:12px;border:1px solid #4a3b1f;
 background:rgba(120,53,15,.22);color:#fcd9a8;font-size:12px;line-height:1.7}
.wnote.on{display:block}
.wnote b{color:#ffe4bd}
.upbox{display:none;flex-direction:column;gap:8px;margin-bottom:14px}
.upbox.on{display:flex}
.uprow{display:flex;align-items:center;gap:10px;padding:9px 12px;border-radius:12px;border:1px solid #24395a;background:rgba(13,23,40,.92)}
.upname{flex:1;min-width:0;font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.upbar{width:140px;height:6px;border-radius:99px;background:#12203a;overflow:hidden}
.upbar i{display:block;height:100%;width:0;background:linear-gradient(90deg,#0ea5e9,#2563eb)}
.upstate{font-size:11px;color:#8ea6c8;width:150px;text-align:left}
.upstate.fail{color:#fca5a5}
.upstate.done{color:#6ee7b7}
.mini{border:1px solid #2a4566;background:rgba(255,255,255,.05);color:#c3d2e8;border-radius:9px;padding:6px 9px;font-size:11px;font-family:inherit;cursor:pointer}
.mini.danger{color:#fca5a5;border-color:#5b2330}
.crumbs{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:14px}
.crumb{border:1px solid #26405f;background:rgba(13,23,40,.85);color:#c3d2e8;border-radius:999px;padding:7px 13px;font-size:12px;text-decoration:none}
.crumb.on{background:linear-gradient(135deg,#0ea5e9,#2563eb);color:#fff;border-color:transparent}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(240px,1fr));gap:12px}
.card{border:1px solid #1e2a3f;border-radius:16px;background:rgba(11,18,32,.95);padding:14px;display:flex;flex-direction:column;gap:8px}
.card .kind{font-size:10.5px;color:#7dd3fc}
.card h3{margin:0;font-size:14px;line-height:1.5;word-break:break-word}
.card .meta{font-size:11px;color:#8ea6c8}
.actions{display:flex;flex-wrap:wrap;gap:6px;margin-top:auto}
.act{border:0;border-radius:10px;padding:8px 12px;font-family:inherit;font-size:12px;color:#fff;background:#1e40af;cursor:pointer;text-decoration:none;display:inline-block}
.act.play{background:#0f766e}
.act.dl{background:#334155}
.overlay{position:fixed;inset:0;display:none;place-items:center;background:rgba(3,6,12,.92);z-index:50;padding:20px}
.overlay.on{display:grid}
.overlay .box{max-width:96vw;max-height:92vh}
.overlay video,.overlay img{max-width:92vw;max-height:80vh;border-radius:12px;background:#000}
.overlay .bar{display:flex;gap:8px;justify-content:center;margin-top:10px}
.empty{border:1px dashed #26405f;border-radius:16px;padding:26px;text-align:center;color:#8ea6c8}
footer{padding:22px;text-align:center;color:#5f7395;font-size:11.5px}
</style>
</head>
<body>
<header>
  <div class='logo'>M</div>
  <div class='brand'>__TITLE__</div>
  <div class='spacer'></div>
  <span class='chip live' id='who'>زائر</span>
  <span class='chip' id='loginChip' style='cursor:pointer;display:none'>دخول</span>
</header>
<main>
  <section class='hero'>
    <h1>__TITLE__</h1>
    <p id='sub'>ملفاتك جاهزة للعرض والتحميل من أي جهاز على نفس الشبكة.</p>
  </section>

  <div class='tools'>
    <div class='search'>
      <span>🔍</span>
      <input id='q' type='text' placeholder='ابحث باسم الملف أو القسم...'>
      <button class='mini' id='clear' type='button'>مسح</button>
    </div>
  </div>

  <div class='writebar' id='writebar'>
    <button class='wbtn' id='upFiles' type='button'>رفع ملفات</button>
    <button class='wbtn alt' id='upFolder' type='button'>رفع مجلد</button>
    <button class='wbtn ghost' id='mkDir' type='button'>مجلد جديد</button>
    <span class='wlabel'>أو اسحب الملفات والمجلدات هنا</span>
  </div>
  <div class='wnote' id='wnote'></div>
  <div class='upbox' id='upbox'></div>
  <div class='crumbs' id='crumbs'></div>
  <div id='content'></div>
</main>
<footer>__TITLE__ · بيتشغل من الكمبيوتر على الشبكة المحلية · المطور: محمود عادل</footer>

<div class='overlay' id='overlay'>
  <div class='box' id='ovBox'></div>
</div>

<script>
(function(){
  var state = { mode: 'site', shareId: '', path: '', writable: false, canWrite: false, items: [], q: '' };
  var q = { items: [], running: 0, max: 2 };
  var dirs = {};
  var pickers = null;

  function el(id){ return document.getElementById(id); }
  function esc(s){ return String(s == null ? '' : s).replace(/[&<>""']/g, function(c){
    return ({ '&':'&amp;','<':'&lt;','>':'&gt;','""':'&quot;',""'"":'&#39;' })[c]; }); }
  function query(name){ var m = new RegExp('[?&]' + name + '=([^&]*)').exec(location.search); return m ? decodeURIComponent(m[1]) : ''; }

  function api(path, body){
    var opt = { method: body ? 'POST' : 'GET', cache: 'no-store' };
    if (body){ opt.headers = { 'Content-Type': 'application/json' }; opt.body = JSON.stringify(body); }
    return fetch(path, opt).then(function(r){
      return r.json().catch(function(){ return {}; }).then(function(j){ return { ok: r.ok, code: r.status, body: j || {} }; });
    }).catch(function(){ return { ok: false, code: -1, body: {} }; });
  }

  function fsQuery(token){
    var out = '?s=' + encodeURIComponent(state.shareId);
    if (token) out += '&p=' + encodeURIComponent(token);
    return out;
  }

  function reason(err){
    var kind = err && err.body && err.body.error;
    if (kind === 'space') return 'مساحة القرص قربت تخلص';
    if (kind === 'readonly') return 'المجلد للقراءة بس';
    if (kind === 'token') return 'محتاج تسجيل دخول';
    if (err && err.code === 403) return 'مش مسموح';
    return 'فشل الرفع';
  }

  function load(){
    var target = state.mode === 'browse'
      ? 'api/browse?s=' + encodeURIComponent(state.shareId) + (state.path ? '&p=' + encodeURIComponent(state.path) : '')
      : 'api/site';
    fetch(target, { cache: 'no-store' }).then(function(r){ return r.json(); }).then(function(data){
      state.items = data.items || [];
      state.writable = data.writable === true;
      state.canWrite = data.canWrite === true;
      if (data.title) el('who').textContent = data.user || 'زائر';
      if (state.mode === 'browse'){
        el('sub').textContent = data.shareTitle || '';
        renderCrumbs(data);
      } else {
        el('sub').textContent = 'ملفاتك جاهزة للعرض والتحميل من أي جهاز على نفس الشبكة.';
        el('crumbs').innerHTML = '';
      }
      el('writebar').className = 'writebar' + (state.canWrite ? ' on' : '');
      renderNote();
      render();
    }).catch(function(){});
  }

  function renderNote(){
    var note = el('wnote');
    if (!note) return;
    if (state.mode !== 'browse' || state.canWrite){ note.className = 'wnote'; note.innerHTML = ''; return; }
    note.className = 'wnote on';
    if (state.writable){
      note.innerHTML = '<b>الكتابة محتاجة تسجيل دخول.</b> اضغط دخول فوق واكتب كلمة السر، وبعدها أدوات الرفع هتظهر.';
    } else {
      note.innerHTML = '<b>المجلد ده للقراءة بس.</b> عشان تفتح الكتابة: من برنامج السيرفر على الكمبيوتر، اختار المجلد ودوس «قراءة / كتابة»، وبعدها اعمل تحديث للصفحة.';
    }
  }

  function renderCrumbs(data){
    var parts = state.path ? state.path.split('/') : [];
    var html = '<a class=""crumb' + (parts.length === 0 ? ' on' : '') + '"" href=""f?s=' + encodeURIComponent(state.shareId) + '"">' + esc(data.shareTitle || 'المجلد') + '</a>';
    var acc = '';
    for (var i = 0; i < parts.length; i++){
      acc = acc ? acc + '/' + parts[i] : parts[i];
      html += '<a class=""crumb' + (i === parts.length - 1 ? ' on' : '') + '"" href=""f?s=' + encodeURIComponent(state.shareId) + '&p=' + encodeURIComponent(acc) + '"">' + esc(parts[i]) + '</a>';
    }
    el('crumbs').innerHTML = html;
  }

  function matches(item){
    if (!state.q) return true;
    var text = (item.title + ' ' + (item.category || '')).toLowerCase();
    return text.indexOf(state.q.toLowerCase()) >= 0;
  }

  function render(){
    var visible = state.items.filter(matches);
    if (!visible.length){
      el('content').innerHTML = '<div class=""empty"">مفيش ملفات هنا.</div>';
      return;
    }
    var html = '<div class=""grid"">';
    for (var i = 0; i < visible.length; i++){
      var it = visible[i];
      var open = it.kind === 'folder'
        ? '<a class=""act"" href=""f?s=' + encodeURIComponent(state.shareId || it.id) + '&p=' + encodeURIComponent(state.shareId ? it.id : '') + '"">فتح</a>'
        : (it.kind === 'video' || it.kind === 'image' || it.kind === 'audio'
            ? '<button class=""act play"" data-play=""' + i + '"">' + (it.kind === 'video' ? 'تشغيل' : it.kind === 'audio' ? 'سماع' : 'عرض') + '</button>'
            : '<a class=""act play"" target=""_blank"" href=""' + it.url + '"">فتح</a>');
      var download = it.kind === 'folder' ? '' : '<a class=""act dl"" href=""' + (it.download || it.url) + '"">تحميل</a>';
      var extra = '';
      if (state.canWrite && state.mode === 'browse'){
        extra = '<button class=""mini"" data-rn=""' + i + '"">تسمية</button>' +
                '<button class=""mini danger"" data-rm=""' + i + '"">حذف</button>';
      }
      html += '<article class=""card""><div class=""kind"">' + esc(it.kindLabel) + '</div>' +
        '<h3>' + esc(it.title) + '</h3>' +
        '<div class=""meta"">' + esc(it.size || '') + (it.date ? ' · ' + esc(it.date) : '') + '</div>' +
        '<div class=""actions"">' + open + download + extra + '</div></article>';
    }
    html += '</div>';
    el('content').innerHTML = html;
    bind(visible);
  }

  function bind(visible){
    var plays = el('content').querySelectorAll('[data-play]');
    for (var i = 0; i < plays.length; i++){
      plays[i].onclick = function(){
        var item = visible[Number(this.getAttribute('data-play'))];
        openViewer(item);
      };
    }
    var renames = el('content').querySelectorAll('[data-rn]');
    for (var r = 0; r < renames.length; r++){
      renames[r].onclick = function(){
        var item = visible[Number(this.getAttribute('data-rn'))];
        var next = prompt('الاسم الجديد', item.title);
        if (!next || next === item.title) return;
        api('api/fs/rename' + fsQuery(state.path), { name: next }).then(function(res){
          if (!res.ok){ alert(reason(res)); return; }
          load();
        });
      };
    }
    var removes = el('content').querySelectorAll('[data-rm]');
    for (var d = 0; d < removes.length; d++){
      removes[d].onclick = function(){
        var item = visible[Number(this.getAttribute('data-rm'))];
        if (!confirm('حذف ' + item.title + '؟')) return;
        api('api/fs/delete' + fsQuery(state.path ? state.path + '/' + item.title : item.title), {}).then(function(res){
          if (!res.ok){ alert(reason(res)); return; }
          load();
        });
      };
    }
  }

  function openViewer(item){
    var box = el('ovBox');
    var url = item.url + (item.url.indexOf('?') >= 0 ? '&' : '?') + 'token=' + encodeURIComponent(query('token'));
    var media = item.kind === 'audio'
      ? '<audio controls autoplay style=""width:70vw"" src=""' + url + '""></audio>'
      : '<video controls autoplay src=""' + url + '""></video>';
    box.innerHTML = media + '<div class=""bar""><a class=""act dl"" href=""' + (item.download || item.url) + '"">تحميل</a>' +
      '<button class=""act"" id=""ovClose"">إغلاق</button></div>';
    el('overlay').className = 'overlay on';
    el('ovClose').onclick = closeViewer;
  }

  function closeViewer(){
    el('overlay').className = 'overlay';
    el('ovBox').innerHTML = '';
  }

  /* ------------------------------ uploads ------------------------------ */

  function renderUp(){
    var box = el('upbox');
    box.className = 'upbox' + (q.items.length ? ' on' : '');
    var html = '';
    for (var i = 0; i < q.items.length; i++){
      var item = q.items[i];
      var pct = item.size > 0 ? Math.min(100, Math.round(item.sent * 100 / item.size)) : 0;
      var label = item.state === 'done' ? 'تم' : item.state === 'fail' ? (item.error || 'فشل')
        : item.state === 'up' ? pct + '%' : item.state === 'prep' ? 'بيتجهّز' : 'في الانتظار';
      var cls = item.state === 'done' ? 'done' : item.state === 'fail' ? 'fail' : '';
      html += '<div class=""uprow""><span class=""upname"">' + esc(item.label) + '</span>' +
        '<span class=""upbar""><i style=""width:' + pct + '%""></i></span>' +
        '<span class=""upstate ' + cls + '"">' + esc(label) + '</span></div>';
    }
    box.innerHTML = html;
  }

  function sendChunk(item, blob, index, token){
    return new Promise(function(resolve, reject){
      var xhr = new XMLHttpRequest();
      xhr.open('POST', 'api/fs/upload/chunk' + fsQuery(token) + '&uid=' + encodeURIComponent(item.uid) + '&i=' + index);
      xhr.setRequestHeader('Content-Type', 'application/octet-stream');
      xhr.upload.onprogress = function(e){ if (e.lengthComputable){ item.sent = item.base + e.loaded; renderUp(); } };
      xhr.onload = function(){ if (xhr.status >= 200 && xhr.status < 300) resolve(); else reject({ code: xhr.status, body: {} }); };
      xhr.onerror = function(){ reject({ code: -1, body: {} }); };
      xhr.send(blob);
    });
  }

  function retry(fn, tries){
    return fn().catch(function(err){
      if (tries <= 1) throw err;
      return new Promise(function(done){ setTimeout(done, 800); }).then(function(){ return retry(fn, tries - 1); });
    });
  }

  function ensureFolder(rel){
    if (!rel) return Promise.resolve(state.path);
    var parts = rel.split('/').filter(function(p){ return p.length > 0; });
    var acc = state.path;
    var chain = Promise.resolve(state.path);
    parts.forEach(function(part){
      acc = acc ? acc + '/' + part : part;
      chain = chain.then(function(token){
        if (dirs[acc]) return dirs[acc];
        return api('api/fs/mkdir' + fsQuery(token), { name: part }).then(function(res){
          if (!res.ok) throw { code: res.code, body: res.body };
          dirs[acc] = acc;
          return acc;
        });
      });
    });
    return chain;
  }

  function uploadItem(item){
    item.state = 'prep';
    renderUp();
    return ensureFolder(item.rel).then(function(token){
      item.token = token;
      return api('api/fs/upload/init' + fsQuery(token), { name: item.name, size: item.size }).then(function(init){
        if (!init.ok) throw { code: init.code, body: init.body };
        item.uid = init.body.uid;
        var chunkSize = init.body.chunkSize || 1048576;
        var total = Math.max(1, Math.ceil(item.size / chunkSize));
        return api('api/fs/upload/status?uid=' + encodeURIComponent(item.uid)).then(function(st){
          var have = {};
          (st.body.chunks || []).forEach(function(i){ have[i] = true; });
          item.state = 'up';
          renderUp();
          var chain = Promise.resolve();
          for (var i = 0; i < total; i++){
            (function(index){
              chain = chain.then(function(){
                var from = index * chunkSize;
                var to = Math.min(item.size, from + chunkSize);
                item.base = from;
                if (have[index]){ item.sent = to; renderUp(); return; }
                return retry(function(){ return sendChunk(item, item.file.slice(from, to), index, token); }, 3);
              });
            })(i);
          }
          return chain;
        });
      }).then(function(){
        return api('api/fs/upload/finish' + fsQuery(item.token), { uid: item.uid }).then(function(fin){
          if (!fin.ok) throw { code: fin.code, body: fin.body };
          item.state = 'done';
          item.sent = item.size;
        });
      });
    }).then(function(){
      renderUp();
      load();
    }).catch(function(err){
      item.state = 'fail';
      item.error = reason(err);
      renderUp();
    });
  }

  function pump(){
    while (q.running < q.max){
      var next = null;
      for (var i = 0; i < q.items.length; i++){ if (q.items[i].state === 'wait'){ next = q.items[i]; break; } }
      if (!next) return;
      next.state = 'prep';
      q.running++;
      uploadItem(next).then(function(){ q.running--; pump(); });
    }
  }

  function enqueue(list){
    list.forEach(function(entry){
      if (!entry || !entry.file) return;
      q.items.push({ file: entry.file, name: entry.file.name, label: (entry.rel ? entry.rel + '/' : '') + entry.file.name,
        rel: entry.rel || '', size: entry.file.size, sent: 0, state: 'wait', error: '' });
    });
    renderUp();
    pump();
  }

  function walk(entry, path, out){
    return new Promise(function(done){
      if (!entry) return done();
      if (entry.isFile){ entry.file(function(f){ out.push({ file: f, rel: path }); done(); }, function(){ done(); }); return; }
      if (!entry.isDirectory) return done();
      var reader = entry.createReader();
      var all = [];
      var readBatch = function(){
        reader.readEntries(function(entries){
          if (!entries.length){
            var chain = Promise.resolve();
            all.forEach(function(child){ chain = chain.then(function(){ return walk(child, path + entry.name + '/', out); }); });
            chain.then(function(){ done(); });
            return;
          }
          all = all.concat(Array.prototype.slice.call(entries));
          readBatch();
        }, function(){ done(); });
      };
      readBatch();
    });
  }

  function setupWrite(){
    if (pickers) return;
    var files = document.createElement('input');
    files.type = 'file'; files.multiple = true; files.style.display = 'none';
    document.body.appendChild(files);
    files.onchange = function(){
      var list = [];
      for (var i = 0; i < files.files.length; i++) list.push({ file: files.files[i], rel: '' });
      enqueue(list); files.value = '';
    };
    var folder = document.createElement('input');
    folder.type = 'file'; folder.multiple = true; folder.webkitdirectory = true; folder.style.display = 'none';
    document.body.appendChild(folder);
    folder.onchange = function(){
      var list = [];
      for (var i = 0; i < folder.files.length; i++){
        var f = folder.files[i];
        var parts = (f.webkitRelativePath || '').split('/');
        parts.pop();
        list.push({ file: f, rel: parts.join('/') });
      }
      enqueue(list); folder.value = '';
    };
    pickers = { files: files, folder: folder };

    el('upFiles').onclick = function(){ if (state.canWrite) files.click(); };
    el('upFolder').onclick = function(){ if (state.canWrite) folder.click(); };
    el('mkDir').onclick = function(){
      if (!state.canWrite) return;
      var name = prompt('اسم المجلد الجديد');
      if (!name) return;
      api('api/fs/mkdir' + fsQuery(state.path), { name: name }).then(function(res){
        if (!res.ok){ alert(reason(res)); return; }
        load();
      });
    };

    var depth = 0;
    document.addEventListener('dragenter', function(e){
      if (!state.canWrite) return;
      e.preventDefault(); depth++;
      document.body.style.outline = '3px dashed #38bdf8';
    });
    document.addEventListener('dragover', function(e){ if (state.canWrite) e.preventDefault(); });
    document.addEventListener('dragleave', function(){ depth = Math.max(0, depth - 1); if (!depth) document.body.style.outline = 'none'; });
    document.addEventListener('drop', function(e){
      if (!state.canWrite) return;
      e.preventDefault(); depth = 0; document.body.style.outline = 'none';
      var items = e.dataTransfer ? e.dataTransfer.items : null;
      if (!items) return;
      var out = [];
      var chain = Promise.resolve();
      for (var i = 0; i < items.length; i++){
        (function(entry){
          if (!entry) return;
          chain = chain.then(function(){ return walk(entry, '', out); });
        })(items[i].webkitGetAsEntry ? items[i].webkitGetAsEntry() : null);
      }
      chain.then(function(){ enqueue(out); });
    });

    el('q').oninput = function(){ state.q = this.value.trim(); render(); };
    el('clear').onclick = function(){ el('q').value = ''; state.q = ''; render(); };
    el('overlay').onclick = function(e){ if (e.target === el('overlay')) closeViewer(); };
  }

  function boot(){
    var share = query('s');
    state.mode = share ? 'browse' : 'site';
    state.shareId = share;
    state.path = query('p');
    setupWrite();
    load();
    setInterval(function(){ if (!q.running) load(); }, 5000);
  }

  boot();
})();
</script>
</body>
</html>";
    }
}
