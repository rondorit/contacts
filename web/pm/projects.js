/* On IT – project management with a Gantt chart.
 * One file shared by the Android app (WebView, assets) and the team web app (web/index.html).
 * The host gives a store:
 *   save(p)                 keep / sync one project (the whole object)
 *   remove(id)              delete a project
 *   clients()               client names for the picker
 *   tickets(client)         [{lid?, cid?, title, status}] tickets that can be linked
 *   openTicket(link)        open a linked ticket
 *   users()                 team member names (owners)
 *   me                      current user name
 *   tr(s)                   translation (optional; Hebrew is the source)
 *   market(text, cb)        optional: supplier / purchasing search; cb(supplier, kind) after a contact
 *   suggest(text, cb)       optional: pops the search by itself when the text shows a purchase / outsourcing need
 * and pushes data with PM.setProjects(list). PM.render(el) draws into el.
 */
(function () {
  "use strict";
  var S = null, root = null, projects = [], cur = null, filter = "active", tab = "gantt", zoom = "w", dragging = false;
  var DAY = 86400000, ROW = 36, NAMEW = 138;
  var PX = { d: 34, w: 12, m: 4 };

  function tr(s) { return S && S.tr ? S.tr(s) : s; }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function uid(p) { return p + Date.now().toString(36) + Math.random().toString(36).slice(2, 6); }
  function d2n(s) { if (!s) return NaN; var a = s.split("-"); return Date.UTC(+a[0], +a[1] - 1, +a[2]) / DAY; }
  function n2d(n) { var d = new Date(n * DAY); return d.getUTCFullYear() + "-" + ("0" + (d.getUTCMonth() + 1)).slice(-2) + "-" + ("0" + d.getUTCDate()).slice(-2); }
  function today() { var d = new Date(); return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / DAY; }
  function short(n) { var d = new Date(n * DAY); return d.getUTCDate() + "/" + (d.getUTCMonth() + 1); }
  function money(v) { v = +v || 0; return "₪" + Math.round(v).toLocaleString("he-IL"); }
  function $(sel, el) { return (el || document).querySelector(sel); }

  var CSS = "\
.pm{--pm-bg:var(--bg,#0D1117);--pm-s:var(--surface,#161B22);--pm-s2:var(--surface2,#1C2128);--pm-l:var(--line,#30363D);--pm-t:var(--text,#E6EDF3);--pm-m:var(--muted,#8B949E);--pm-a:var(--mint,#3FB68B);--pm-b:var(--blue,#58A6FF);--pm-o:var(--orange,#D29922);--pm-r:var(--red,#FF6B6B);--pm-p:var(--purple,#BC8CFF);color:var(--pm-t);direction:rtl}\
.pm *{box-sizing:border-box}\
.pm-bar{display:flex;align-items:center;gap:8px;margin:4px 0 10px}\
.pm-bar h2{flex:1;margin:0;font-size:19px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}\
.pm-btn{border:1px solid var(--pm-l);background:var(--pm-s2);color:var(--pm-t);border-radius:9px;padding:7px 11px;font-size:14px;cursor:pointer;white-space:nowrap;font-family:inherit;display:inline-flex;align-items:center;justify-content:center;gap:4px;min-height:40px;box-sizing:border-box;vertical-align:middle;overflow:hidden;text-overflow:ellipsis;line-height:1.2}\
.pm-btn.pri{background:var(--pm-a);border-color:var(--pm-a);color:#0D1117;font-weight:700}\
.pm-btn.dang{color:var(--pm-r)}\
.pm-seg{display:flex;background:var(--pm-s);border:1px solid var(--pm-l);border-radius:10px;padding:3px;gap:3px;margin:6px 0;overflow-x:auto}\
.pm-seg button{flex:1;border:0;background:none;color:var(--pm-m);padding:7px 8px;border-radius:7px;font-size:14px;cursor:pointer;white-space:nowrap;font-family:inherit}\
.pm-seg button.on{background:var(--pm-s2);color:var(--pm-t);font-weight:700;box-shadow:inset 0 0 0 1px var(--pm-l)}\
.pm-card{background:var(--pm-s);border:1px solid var(--pm-l);border-radius:12px;padding:11px 13px;margin:7px 0;cursor:pointer;border-right:4px solid var(--pm-b)}\
.pm-card .t{font-weight:700;font-size:16px}.pm-sub{color:var(--pm-m);font-size:13px;line-height:1.55}\
.pm-prog{height:6px;background:var(--pm-s2);border-radius:4px;overflow:hidden;margin-top:7px}.pm-prog i{display:block;height:100%;background:var(--pm-a)}\
.pm-late{color:var(--pm-r);font-weight:700}\
.pm-stats{display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin:4px 0 6px}\
.pm-stat{background:var(--pm-s);border:1px solid var(--pm-l);border-radius:10px;padding:7px 8px}.pm-stat b{display:block;font-size:16px}.pm-stat span{color:var(--pm-m);font-size:11.5px}\
.pm-g{position:relative;overflow:auto;border:1px solid var(--pm-l);border-radius:12px;background:var(--pm-s);max-height:72vh;-webkit-overflow-scrolling:touch}\
.pm-gi{position:relative;overflow-x:clip}\
.pm-hd{position:sticky;top:0;z-index:4;background:var(--pm-s2);height:40px;border-bottom:1px solid var(--pm-l)}\
.pm-hd .c{position:absolute;top:0;height:40px;border-right:1px solid var(--pm-l);font-size:11px;color:var(--pm-m);padding:3px 4px;white-space:nowrap;overflow:hidden}\
.pm-hd .c.mo{height:20px;color:var(--pm-t);font-weight:700}.pm-hd .c.dy{top:20px;height:20px;text-align:center;padding:2px 0}\
.pm-hd .corner{position:sticky;right:0;z-index:5;width:var(--pm-nw," + NAMEW + "px);height:40px;background:var(--pm-s2);border-left:1px solid var(--pm-l);float:right;padding:10px 8px;font-size:12px;color:var(--pm-m)}\
.pm-row{position:relative;height:" + ROW + "px;border-bottom:1px solid rgba(127,127,127,.12)}\
.pm-row.ph{background:rgba(88,166,255,.05)}\
.pm-nm{position:sticky;right:0;z-index:3;width:var(--pm-nw," + NAMEW + "px);height:" + ROW + "px;background:var(--pm-s);border-left:1px solid var(--pm-l);padding:0 8px;display:flex;align-items:center;font-size:13px;cursor:pointer;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}\
.pm-row.ph .pm-nm{font-weight:700;background:#17202b}.pm-nm.ch{padding-right:18px;color:var(--pm-t)}\
.pm-bar2{position:absolute;top:8px;height:20px;border-radius:6px;background:var(--pm-b);touch-action:none;cursor:grab;overflow:hidden;z-index:2;box-shadow:0 1px 2px rgba(0,0,0,.4)}\
.pm-bar2 .pg{position:absolute;top:0;right:0;bottom:0;background:rgba(255,255,255,.28)}\
.pm-bar2 .lb{position:absolute;inset:0;font-size:11px;line-height:20px;padding:0 6px;color:#0D1117;font-weight:700;white-space:nowrap;overflow:hidden}\
.pm-bar2 .hd{position:absolute;left:0;top:0;bottom:0;width:12px;cursor:ew-resize;background:rgba(0,0,0,.18)}\
.pm-bar2.ph{background:var(--pm-p);height:12px;top:12px;border-radius:3px}\
.pm-bar2.late{background:var(--pm-r)}.pm-bar2.done{background:var(--pm-a)}\
.pm-ms{position:absolute;top:10px;width:16px;height:16px;background:var(--pm-o);transform:rotate(45deg);z-index:2;touch-action:none;cursor:grab;border-radius:2px}\
.pm-today{position:absolute;top:0;bottom:0;width:2px;background:var(--pm-r);opacity:.7;z-index:1;pointer-events:none}\
.pm-we{position:absolute;top:40px;bottom:0;background:rgba(127,127,127,.06);pointer-events:none}\
.pm-svg{position:absolute;top:0;left:0;pointer-events:none;z-index:1}\
.pm-tip{position:fixed;z-index:60;background:#000c;color:#fff;padding:5px 9px;border-radius:7px;font-size:13px;pointer-events:none;display:none}\
.pm-list .r{display:flex;align-items:center;gap:8px;background:var(--pm-s);border:1px solid var(--pm-l);border-radius:10px;padding:8px 10px;margin:5px 0;cursor:pointer}\
.pm-list .r.ch{margin-right:16px}.pm-list .r .n{flex:1;min-width:0}.pm-list .r .n b{display:block;font-size:14.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}\
.pm-chk{width:26px;height:26px;border-radius:50%;border:2px solid var(--pm-m);flex:none;display:flex;align-items:center;justify-content:center;font-size:15px}\
.pm-chk.on{background:var(--pm-a);border-color:var(--pm-a);color:#0D1117}\
.pm-tbl{width:100%;border-collapse:collapse;font-size:13.5px}.pm-tbl td,.pm-tbl th{padding:7px 6px;border-bottom:1px solid var(--pm-l);text-align:right}.pm-tbl th{color:var(--pm-m);font-weight:600}.pm-tbl td.num,.pm-tbl th.num{text-align:left;direction:ltr}\
.pm-ov{position:fixed;inset:0;background:rgba(0,0,0,.55);z-index:50;display:flex;align-items:flex-end;justify-content:center}\
.pm-sh{background:var(--pm-bg);border:1px solid var(--pm-l);border-radius:16px 16px 0 0;width:100%;max-width:620px;max-height:92vh;overflow-y:auto;padding:12px 16px 26px;direction:rtl;color:var(--pm-t)}\
.pm-sh h3{margin:4px 0 8px;font-size:18px}\
.pm-sh label{display:block;color:var(--pm-m);font-size:13px;margin:10px 0 4px;font-weight:600}\
.pm-sh input,.pm-sh select,.pm-sh textarea{width:100%;background:var(--pm-s2);color:var(--pm-t);border:1px solid var(--pm-l);border-radius:9px;padding:9px 10px;font-size:15px;font-family:inherit}\
.pm-two{display:grid;grid-template-columns:1fr 1fr;gap:8px}\
.pm-deps{max-height:150px;overflow-y:auto;background:var(--pm-s);border:1px solid var(--pm-l);border-radius:9px;padding:4px 8px}\
.pm-deps label{display:flex;gap:8px;align-items:center;color:var(--pm-t);font-weight:400;margin:6px 0}.pm-deps input{width:auto}\
.pm-acts{display:flex;gap:8px;margin-top:16px;align-items:stretch}.pm-acts .pm-btn{flex:1 1 0;min-width:0;padding:10px 8px;min-height:46px;white-space:normal;text-align:center}.pm-acts[style*='wrap'] .pm-btn{flex:1 1 calc(33.333% - 8px);max-width:calc(50% - 4px)}\
.pm-empty{text-align:center;color:var(--pm-m);padding:34px 10px}\
";

  // ------------------------------------------------------------------ data helpers
  function items(p) { return p.items || (p.items = []); }
  function byId(p, id) { var a = items(p); for (var i = 0; i < a.length; i++) if (a[i].id === id) return a[i]; return null; }
  function kids(p, id) { return items(p).filter(function (x) { return x.parent === id; }); }
  function dur(it) { return Math.max(1, d2n(it.end) - d2n(it.start) + 1); }

  /** Phases take their dates and progress from their items. */
  function rollup(p) {
    items(p).forEach(function (ph) {
      if (ph.type !== "phase") return;
      var k = kids(p, ph.id);
      if (!k.length) return;
      var s = Infinity, e = -Infinity, w = 0, d = 0;
      k.forEach(function (x) { s = Math.min(s, d2n(x.start)); e = Math.max(e, d2n(x.end)); var dd = x.type === "milestone" ? 1 : dur(x); w += dd * (+x.progress || 0); d += dd; });
      ph.start = n2d(s); ph.end = n2d(e); ph.progress = d ? Math.round(w / d) : 0;
    });
  }

  function progress(p) {
    var w = 0, d = 0;
    items(p).forEach(function (x) { if (x.type === "phase" && kids(p, x.id).length) return; var dd = x.type === "milestone" ? 1 : dur(x); w += dd * (+x.progress || 0); d += dd; });
    return d ? Math.round(w / d) : 0;
  }

  function span(p) {
    var s = Infinity, e = -Infinity;
    items(p).forEach(function (x) { s = Math.min(s, d2n(x.start)); e = Math.max(e, d2n(x.end)); });
    if (s === Infinity) { s = d2n(p.start) || today(); e = s; }
    return [s, e];
  }

  function money2(p) {
    var plan = 0, act = 0;
    items(p).forEach(function (x) { plan += +x.cost || 0; act += +x.actual || 0; });
    return { plan: plan, act: act, budget: +p.budget || 0 };
  }

  function isLate(it) { return (+it.progress || 0) < 100 && d2n(it.end) < today(); }

  /** Finish-to-start: an item starts the day after all its predecessors end (pushes later only). */
  function schedule(p) {
    for (var pass = 0; pass < 50; pass++) {
      var moved = false;
      rollup(p);
      items(p).forEach(function (it) {
        if (!it.deps || !it.deps.length) return;
        var min = -Infinity;
        it.deps.forEach(function (d) { var q = byId(p, d); if (q) min = Math.max(min, d2n(q.end) + 1); });
        if (min === -Infinity || d2n(it.start) >= min) return;
        var sh = min - d2n(it.start);
        shift(p, it, sh);
        moved = true;
      });
      if (!moved) break;
    }
    rollup(p);
  }

  function shift(p, it, days) {
    if (it.type === "phase" && kids(p, it.id).length) kids(p, it.id).forEach(function (k) { shift(p, k, days); });
    it.start = n2d(d2n(it.start) + days); it.end = n2d(d2n(it.end) + days);
  }

  /** Would "a depends on b" close a loop? */
  function reaches(p, from, target, seen) {
    if (from === target) return true;
    seen = seen || {};
    if (seen[from]) return false; seen[from] = 1;
    var it = byId(p, from);
    return !!(it && (it.deps || []).some(function (d) { return reaches(p, d, target, seen); }));
  }

  function save(p) { p.updated = Date.now(); p.updatedBy = S.me || ""; schedule(p); S.save(JSON.parse(JSON.stringify(p))); }

  /** Rows in order: each phase followed by its items, then loose items. */
  function rows(p) {
    var out = [], a = items(p);
    var sorted = a.slice().sort(function (x, y) { return (d2n(x.start) - d2n(y.start)) || ((x.order || 0) - (y.order || 0)); });
    sorted.forEach(function (x) {
      if (x.parent && byId(p, x.parent)) return;
      out.push({ it: x, child: false });
      if (x.type === "phase") sorted.forEach(function (k) { if (k.parent === x.id) out.push({ it: k, child: true }); });
    });
    return out;
  }

  // ------------------------------------------------------------------ views
  function draw() {
    if (!root || dragging) return;
    var p = cur && projects.filter(function (x) { return x.id === cur; })[0];
    if (cur && !p) cur = null;
    var keepX = 0, g0 = $(".pm-g", root);
    if (g0) keepX = g0.scrollLeft;
    root.innerHTML = "";
    var box = document.createElement("div");
    box.className = "pm";
    root.appendChild(box);
    if (p) project(box, p, keepX); else list(box);
  }

  function list(box) {
    var ps = projects.filter(function (p) { return filter === "all" || (filter === "done" ? p.status === "done" : p.status !== "done"); })
      .sort(function (a, b) { return (b.updated || 0) - (a.updated || 0); });
    var h = '<div class="pm-bar"><h2>📐 ' + tr("פרויקטים") + '</h2>' + (S.back ? '<button class="pm-btn" data-a="back">' + tr("חזרה") + '</button>' : "")
      + '<button class="pm-btn pri" data-a="new">＋ ' + tr("פרויקט חדש") + '</button></div>'
      + '<div class="pm-seg">' + [["active", "פעילים"], ["done", "הסתיימו"], ["all", "הכל"]].map(function (f) {
        return '<button data-f="' + f[0] + '" class="' + (filter === f[0] ? "on" : "") + '">' + tr(f[1]) + "</button>"; }).join("") + "</div>";
    if (!ps.length) h += '<div class="pm-empty">📐<br>' + tr("אין פרויקטים עדיין.") + "<br>" + tr("פרויקט = שלבים, משימות עם תאריכים ותלויות, אבני דרך ותקציב – עם גאנט שאפשר לגרור.") + "</div>";
    ps.forEach(function (p) {
      rollup(p);
      var sp = span(p), pr = progress(p), m = money2(p);
      var late = items(p).some(function (x) { return x.type !== "phase" && isLate(x); });
      var col = p.status === "done" ? "var(--pm-a)" : p.status === "hold" ? "var(--pm-m)" : late ? "var(--pm-r)" : "var(--pm-b)";
      h += '<div class="pm-card" data-p="' + esc(p.id) + '" style="border-right-color:' + col + '"><div class="t">' + esc(p.name || tr("ללא שם")) + "</div>"
        + '<div class="pm-sub">' + (p.client ? "👤 " + esc(p.client) + " · " : "") + "📅 " + short(sp[0]) + " – " + short(sp[1])
        + " · " + items(p).length + " " + tr("פריטים") + (late ? ' · <span class="pm-late">' + tr("באיחור") + "</span>" : "")
        + (p.status === "hold" ? " · ⏸ " + tr("מושהה") : "") + (m.budget ? " · 💰 " + money(m.act) + " / " + money(m.budget) : "") + "</div>"
        + '<div class="pm-prog"><i style="width:' + pr + '%"></i></div></div>';
    });
    box.innerHTML = h;
    box.onclick = function (e) {
      var t = e.target.closest("[data-a],[data-f],[data-p]");
      if (!t) return;
      if (t.dataset.f) { filter = t.dataset.f; draw(); }
      else if (t.dataset.p) { cur = t.dataset.p; tab = "gantt"; draw(); }
      else if (t.dataset.a === "new") editProject(null);
      else if (t.dataset.a === "back") S.back();
    };
  }

  /** The lists attached to the project (shopping / equipment…), when the host keeps lists. */
  function listsRow(p) {
    if (!S.lists || !S.listFor) return "";
    var ls = []; try { ls = (S.lists(p) || []).filter(function (l) { return !l.done; }); } catch (e) { }
    return '<div class="pm-bar" style="flex-wrap:wrap;margin:0 0 6px">' + ls.map(function (l) {
      return '<button class="pm-btn" data-a="olist" data-id="' + esc(l.id) + '" style="padding:5px 9px;font-size:13px">📝 ' + esc(l.text) + " · " + (l.total - l.left) + "/" + l.total + "</button>";
    }).join("") + '<button class="pm-btn" data-a="lists" style="padding:5px 9px;font-size:13px">📝 ' + (ls.length ? "＋" : tr("רשימה לפרויקט")) + "</button></div>";
  }

  function project(box, p, keepX) {
    rollup(p);
    var sp = span(p), pr = progress(p), m = money2(p);
    var late = items(p).filter(function (x) { return x.type !== "phase" && isLate(x); }).length;
    var h = '<div class="pm-bar"><button class="pm-btn" data-a="list">→</button><h2>' + esc(p.name || tr("ללא שם")) + "</h2>"
      + (S.meeting ? '<button class="pm-btn" data-a="meet" title="' + tr("קבע פגישה") + '">📅</button>' : "")
      + (S.market ? '<button class="pm-btn" data-a="mk" title="' + tr("איש מקצוע / רכש") + '">🔍</button>' : "")
      + '<button class="pm-btn" data-a="edit">✏️</button></div>'
      + '<div class="pm-sub" style="margin:-4px 0 6px">' + (p.client ? "👤 " + esc(p.client) + " · " : "") + "📅 " + short(sp[0]) + " – " + short(sp[1]) + (p.notes ? " · " + esc(p.notes).slice(0, 80) : "") + "</div>"
      + '<div class="pm-stats"><div class="pm-stat"><b>' + pr + '%</b><span>' + tr("ביצוע") + '</span></div>'
      + '<div class="pm-stat"><b' + (late ? ' class="pm-late"' : "") + ">" + late + "</b><span>" + tr("באיחור") + "</span></div>"
      + '<div class="pm-stat"><b>' + (sp[1] - sp[0] + 1) + "</b><span>" + tr("ימים") + "</span></div>"
      + '<div class="pm-stat"><b' + (m.budget && m.act > m.budget ? ' class="pm-late"' : "") + ">" + (m.budget ? Math.round(m.act * 100 / m.budget) + "%" : money(m.act)) + "</b><span>" + (m.budget ? tr("מהתקציב") : tr("הוצאה")) + "</span></div></div>"
      + listsRow(p)
      + '<div class="pm-seg">' + [["gantt", "📊 " + tr("גאנט")], ["items", "📋 " + tr("משימות")], ["budget", "💰 " + tr("תקציב")], ["tickets", "🎫 " + tr("קריאות") + ((p.tickets || []).length ? " (" + p.tickets.length + ")" : "")]].map(function (t) {
        return '<button data-t="' + t[0] + '" class="' + (tab === t[0] ? "on" : "") + '">' + t[1] + "</button>"; }).join("") + "</div>";
    if (tab === "gantt" || tab === "items") h += '<div class="pm-bar" style="flex-wrap:wrap"><button class="pm-btn pri" data-add="task">＋ ' + tr("משימה") + '</button><button class="pm-btn" data-add="phase">＋ ' + tr("שלב") + '</button><button class="pm-btn" data-add="milestone">◆ ' + tr("אבן דרך") + "</button>"
      + (tab === "gantt" ? '<span style="flex:1"></span><div class="pm-seg" style="margin:0;flex:none">' + [["d", "יום"], ["w", "שבוע"], ["m", "חודש"]].map(function (z) {
        return '<button data-z="' + z[0] + '" class="' + (zoom === z[0] ? "on" : "") + '">' + tr(z[1]) + "</button>"; }).join("") + "</div>" : "") + "</div>";
    box.innerHTML = h;
    var body = document.createElement("div");
    box.appendChild(body);
    if (tab === "gantt") gantt(body, p, keepX);
    else if (tab === "items") itemList(body, p);
    else if (tab === "budget") budget(body, p);
    else tickets(body, p);
    box.onclick = function (e) {
      var t = e.target.closest("[data-a],[data-t],[data-z],[data-add]");
      if (!t || box.contains(t) === false || body.contains(t)) return;
      if (t.dataset.t) { tab = t.dataset.t; draw(); }
      else if (t.dataset.z) { zoom = t.dataset.z; draw(); }
      else if (t.dataset.add) editItem(p, null, t.dataset.add);
      else if (t.dataset.a === "list") { cur = null; draw(); }
      else if (t.dataset.a === "edit") editProject(p);
      else if (t.dataset.a === "meet") S.meeting(p);
      else if (t.dataset.a === "lists") S.listFor(p);
      else if (t.dataset.a === "olist") S.openList(t.dataset.id);
      else if (t.dataset.a === "mk") S.market((p.name || "") + " " + (p.notes || ""), contactNote(p));
    };
  }

  // ------------------------------------------------------------------ Gantt (time runs right to left)
  function gantt(body, p, keepX) {
    var rs = rows(p);
    if (!rs.length) { body.innerHTML = '<div class="pm-empty">' + tr("הוסף שלבים ומשימות – הם יופיעו כאן על ציר הזמן.") + "</div>"; return; }
    var px = PX[zoom], sp = span(p), t0 = today();
    var from = Math.min(sp[0], t0) - (zoom === "d" ? 3 : zoom === "w" ? 7 : 20);
    var to = Math.max(sp[1], t0) + (zoom === "d" ? 10 : zoom === "w" ? 28 : 75);
    // a wide screen (computer): a wider column of names, and the time axis goes on to the edge of the frame - no empty area beside it
    var avail = body.clientWidth || 0, NW = avail >= 1000 ? 300 : avail >= 640 ? 210 : NAMEW;
    var fill = Math.ceil((avail - 2 - NW) / px);
    if (to - from + 1 < fill) to = from + fill - 1;
    var days = to - from + 1, W = NW + days * px, H = 40 + rs.length * ROW;
    var X = function (n) { return NW + (n - from) * px; };   // distance from the right edge
    var h = '<div class="pm-gi" style="width:' + W + "px;height:" + H + 'px">';
    // header: months, then days / weeks
    h += '<div class="pm-hd" style="width:' + W + 'px"><div class="corner">' + tr("פריט") + "</div>";
    var MN = tr("ינו׳,פבר׳,מרץ,אפר׳,מאי,יוני,יולי,אוג׳,ספט׳,אוק׳,נוב׳,דצמ׳").split(",");
    for (var n = from; n <= to; n++) {
      var d = new Date(n * DAY);
      if (d.getUTCDate() === 1 || n === from) {
        var last = Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 1, 1) / DAY;
        var w = (Math.min(last, to + 1) - n) * px;
        h += '<div class="c mo" style="right:' + X(n) + "px;width:" + w + 'px">' + (w > 34 ? MN[d.getUTCMonth()] + (w > 70 ? " " + d.getUTCFullYear() : "") : "") + "</div>";
      }
      if (zoom === "d") h += '<div class="c dy" style="right:' + X(n) + "px;width:" + px + 'px">' + d.getUTCDate() + "</div>";
      else if (zoom === "w" && d.getUTCDay() === 0) h += '<div class="c dy" style="right:' + X(n) + "px;width:" + 7 * px + 'px">' + short(n) + "</div>";
      if (zoom !== "m" && (d.getUTCDay() === 5 || d.getUTCDay() === 6)) h += '<div class="pm-we" style="right:' + X(n) + "px;width:" + px + "px;height:" + (H - 40) + 'px"></div>';
    }
    h += "</div>";
    h += '<div class="pm-today" style="right:' + (X(t0) + px / 2) + 'px"></div>';
    rs.forEach(function (r, i) {
      var it = r.it, ph = it.type === "phase", ms = it.type === "milestone", s = d2n(it.start), e = d2n(it.end);
      h += '<div class="pm-row' + (ph ? " ph" : "") + '" style="width:' + W + 'px"><div class="pm-nm' + (r.child ? " ch" : "") + '" data-e="' + esc(it.id) + '" title="' + esc(it.name || "") + '">'
        + (ms ? "◆ " : ph ? "▾ " : "") + esc(it.name || "—") + "</div>";
      if (ms) h += '<div class="pm-ms" data-b="' + esc(it.id) + '" style="right:' + (X(s) + px / 2 - 8) + 'px" title="' + esc(it.name) + '"></div>';
      else {
        var cls = ph ? "ph" : (+it.progress >= 100 ? "done" : isLate(it) ? "late" : "");
        h += '<div class="pm-bar2 ' + cls + '" data-b="' + esc(it.id) + '" style="right:' + X(s) + "px;width:" + Math.max(px, (e - s + 1) * px) + 'px">'
          + (ph ? "" : '<div class="pg" style="width:' + (+it.progress || 0) + '%"></div><div class="lb">' + ((e - s + 1) * px > 46 ? esc(it.owner || (it.progress ? it.progress + "%" : "")) : "") + "</div>")
          + (ph && kids(p, it.id).length ? "" : '<div class="hd" data-h="1"></div>') + "</div>";
      }
      h += "</div>";
    });
    // dependency arrows (SVG uses left coordinates)
    var idx = {}; rs.forEach(function (r, i) { idx[r.it.id] = i; });
    var paths = "";
    rs.forEach(function (r, i) {
      (r.it.deps || []).forEach(function (d) {
        if (idx[d] === undefined) return;
        var q = byId(p, d), y1 = 40 + idx[d] * ROW + ROW / 2, y2 = 40 + i * ROW + ROW / 2;
        var x1 = W - X(d2n(q.end) + 1), x2 = W - X(d2n(r.it.start));
        var xm = Math.min(x1, x2 + 8) - 6;
        paths += '<path d="M' + x1 + " " + y1 + " H" + xm + " V" + y2 + " H" + (x2 + 1) + '" fill="none" stroke="#8B949E" stroke-width="1.4" marker-end="url(#pmA)"/>';
      });
    });
    h += '<svg class="pm-svg" width="' + W + '" height="' + H + '"><defs><marker id="pmA" markerWidth="7" markerHeight="7" refX="6" refY="3.5" orient="auto"><path d="M0,0 L7,3.5 L0,7 z" fill="#8B949E"/></marker></defs>' + paths + "</svg>";
    h += "</div>";
    body.innerHTML = '<div class="pm-g" style="--pm-nw:' + NW + 'px">' + h + '</div><div class="pm-sub" style="margin-top:6px">' + tr("גרור פס כדי להזיז · גרור את הקצה כדי לשנות משך · הקשה לעריכה") + '</div><div class="pm-tip"></div>';
    var g = $(".pm-g", body), tip = $(".pm-tip", body);
    // scroll: keep the place after a redraw, else show today
    if (keepX) g.scrollLeft = keepX;
    else requestAnimationFrame(function () {
      var target = X(Math.max(from, t0 - (zoom === "d" ? 2 : 7)));
      g.scrollLeft = (g.scrollLeft <= 0 ? -1 : 1) * Math.max(0, target - NW);   // RTL scroll differs between browsers
    });
    g.addEventListener("click", function (e) { var t = e.target.closest("[data-e]"); if (t) editItem(p, byId(p, t.dataset.e)); });
    g.addEventListener("pointerdown", function (e) {
      var b = e.target.closest("[data-b]");
      if (!b) return;
      var it = byId(p, b.dataset.b);
      if (!it) return;
      var resize = !!e.target.dataset.h, x0 = e.clientX, s0 = d2n(it.start), e0 = d2n(it.end), moved = false, dd = 0;
      b.setPointerCapture(e.pointerId);
      dragging = true;
      var mv = function (ev) {
        var dx = x0 - ev.clientX;                     // left = later
        if (!moved && Math.abs(dx) < 5) return;
        moved = true;
        dd = Math.round(dx / px);
        if (resize) {
          var ne = Math.max(s0, e0 + dd);
          b.style.width = Math.max(px, (ne - s0 + 1) * px) + "px";
          tip.textContent = short(s0) + " – " + short(ne) + " (" + (ne - s0 + 1) + " " + tr("ימים") + ")";
        } else {
          b.style.right = (X(s0 + dd) + (it.type === "milestone" ? px / 2 - 8 : 0)) + "px";
          tip.textContent = short(s0 + dd) + (it.type === "milestone" ? "" : " – " + short(e0 + dd));
        }
        tip.style.display = "block"; tip.style.left = (ev.clientX + 12) + "px"; tip.style.top = (ev.clientY - 36) + "px";
      };
      var up = function () {
        b.removeEventListener("pointermove", mv); b.removeEventListener("pointerup", up); b.removeEventListener("pointercancel", up);
        tip.style.display = "none";
        dragging = false;
        if (!moved) { editItem(p, it); return; }
        if (dd) {
          if (resize) it.end = n2d(Math.max(s0, e0 + dd));
          else shift(p, it, dd);
          save(p);
        }
        draw();
      };
      b.addEventListener("pointermove", mv); b.addEventListener("pointerup", up); b.addEventListener("pointercancel", up);
      e.preventDefault();
    });
  }

  // ------------------------------------------------------------------ list / budget / tickets
  function itemList(body, p) {
    var rs = rows(p);
    if (!rs.length) { body.innerHTML = '<div class="pm-empty">' + tr("אין פריטים עדיין.") + "</div>"; return; }
    var h = '<div class="pm-list">';
    rs.forEach(function (r) {
      var it = r.it, ph = it.type === "phase", ms = it.type === "milestone", done = +it.progress >= 100;
      var deps = (it.deps || []).map(function (d) { var q = byId(p, d); return q ? q.name : ""; }).filter(Boolean);
      h += '<div class="r' + (r.child ? " ch" : "") + '" data-e="' + esc(it.id) + '">'
        + (ph ? '<div class="pm-chk" style="border-color:var(--pm-p);color:var(--pm-p)">▾</div>' : '<div class="pm-chk' + (done ? " on" : "") + '" data-c="' + esc(it.id) + '">' + (done ? "✓" : ms ? "◆" : "") + "</div>")
        + '<div class="n"><b>' + esc(it.name || "—") + '</b><div class="pm-sub">' + (ms ? "◆ " + short(d2n(it.start)) : short(d2n(it.start)) + " – " + short(d2n(it.end)) + " · " + dur(it) + " " + tr("ימים"))
        + (it.owner ? " · 👤 " + esc(it.owner) : "") + (!ms ? " · " + (+it.progress || 0) + "%" : "") + (isLate(it) && !ph ? ' · <span class="pm-late">' + tr("באיחור") + "</span>" : "")
        + (deps.length ? " · ⛓ " + esc(deps.join(", ")) : "") + "</div></div></div>";
    });
    body.innerHTML = h + "</div>";
    body.onclick = function (e) {
      var c = e.target.closest("[data-c]");
      if (c) { var it = byId(p, c.dataset.c); it.progress = +it.progress >= 100 ? 0 : 100; save(p); draw(); return; }
      var t = e.target.closest("[data-e]");
      if (t) editItem(p, byId(p, t.dataset.e));
    };
  }

  function budget(body, p) {
    var m = money2(p), left = m.budget - m.act;
    var h = '<div class="pm-stats" style="grid-template-columns:repeat(3,1fr)"><div class="pm-stat"><b>' + money(m.budget) + "</b><span>" + tr("תקציב") + "</span></div>"
      + '<div class="pm-stat"><b>' + money(m.plan) + "</b><span>" + tr("מתוכנן") + "</span></div>"
      + '<div class="pm-stat"><b' + (m.budget && m.act > m.budget ? ' class="pm-late"' : "") + ">" + money(m.act) + "</b><span>" + tr("בפועל") + "</span></div></div>";
    if (m.budget) h += '<div class="pm-prog" style="height:10px"><i style="width:' + Math.min(100, m.act * 100 / m.budget) + "%;background:" + (m.act > m.budget ? "var(--pm-r)" : m.act > m.budget * 0.85 ? "var(--pm-o)" : "var(--pm-a)") + '"></i></div>'
      + '<div class="pm-sub" style="margin:4px 0 10px">' + (left >= 0 ? tr("נותר: ") + money(left) : '<span class="pm-late">' + tr("חריגה: ") + money(-left) + "</span>")
      + (m.plan > m.budget ? ' · <span class="pm-late">' + tr("המתוכנן גבוה מהתקציב") + "</span>" : "") + "</div>";
    else h += '<div class="pm-sub" style="margin:6px 0 10px">' + tr("לא הוגדר תקציב – ✏️ בראש המסך.") + "</div>";
    var rs = rows(p).filter(function (r) { return r.it.type !== "phase" || +r.it.cost || +r.it.actual; });
    h += '<table class="pm-tbl"><tr><th>' + tr("פריט") + '</th><th class="num">' + tr("מתוכנן") + '</th><th class="num">' + tr("בפועל") + "</th></tr>";
    rs.forEach(function (r) {
      var it = r.it, over = (+it.actual || 0) > (+it.cost || 0) && +it.cost;
      h += '<tr data-e="' + esc(it.id) + '" style="cursor:pointer"><td>' + (r.child ? "· " : "") + esc(it.name) + '</td><td class="num">' + (it.cost ? money(it.cost) : "—") + '</td><td class="num' + (over ? " pm-late" : "") + '">' + (it.actual ? money(it.actual) : "—") + "</td></tr>";
    });
    h += '<tr><th>' + tr("סה״כ") + '</th><th class="num">' + money(m.plan) + '</th><th class="num">' + money(m.act) + "</th></tr></table>";
    var qs = p.quotes || [], VI = { ok: "✅", high: "🔺", low: "🔻", mixed: "⚖️" };
    if (qs.length) {
      h += '<div class="pm-sub" style="margin:14px 0 6px;font-weight:700">🔍 ' + tr("הצעות מחיר שנבדקו") + " (" + qs.length + ")</div>";
      qs.slice().reverse().forEach(function (q) {
        var i = qs.indexOf(q);
        h += '<div class="pm-card" data-q="' + i + '" style="cursor:pointer"><b>' + (VI[q.overall] || "🔍") + " " + esc(q.supplier || q.file || "") + "</b>"
          + (q.total ? " · " + money(q.total) : "") + '<div class="pm-sub">' + esc(new Date(q.at || 0).toLocaleDateString("he-IL")) + (q.summary ? " · " + esc(q.summary).slice(0, 120) : "") + "</div></div>";
      });
    }
    body.innerHTML = h;
    body.onclick = function (e) {
      var q = e.target.closest("[data-q]");
      if (q) {
        var i = +q.dataset.q, x = qs[i];
        var ov = sheet("<h3>🔍 " + esc(x.supplier || x.file || "") + '</h3><div style="white-space:pre-wrap;font-size:14px;line-height:1.5">' + esc(x.text || x.summary || "") + "</div>"
          + '<div class="pm-bar" style="margin-top:12px">' + (x.total ? '<button class="pm-btn" data-qa="item">＋ ' + tr("כפריט בתקציב") + "</button>" : "")
          + '<button class="pm-btn dang" data-qa="del">🗑 ' + tr("הסר מהפרויקט") + '</button><span style="flex:1"></span><button class="pm-btn" data-qa="x">' + tr("סגור") + "</button></div>");
        ov.onclick = function (ev) {
          var b = ev.target.closest("[data-qa]"); if (!b) { if (ev.target === ov) ov.remove(); return; }
          if (b.dataset.qa === "del") { if (!confirm(tr("להסיר את הבדיקה מהפרויקט?"))) return; qs.splice(i, 1); p.quotes = qs; save(p); }
          else if (b.dataset.qa === "item") { p.items = p.items || []; p.items.push({ id: uid("i"), type: "task", name: tr("הצעת מחיר: ") + (x.supplier || x.file || ""), start: n2d(today()), end: n2d(today()), progress: 0, deps: [], owner: "", cost: String(Math.round(x.total)), actual: "", notes: x.summary || "" }); save(p); }
          ov.remove(); draw();
        };
        return;
      }
      var t = e.target.closest("[data-e]"); if (t) editItem(p, byId(p, t.dataset.e));
    };
  }

  function tickets(body, p) {
    var ts = p.tickets || [];
    var h = '<div class="pm-bar"><span class="pm-sub" style="flex:1">' + (p.client ? tr("קריאות שירות של ") + esc(p.client) : tr("קריאות שירות מקושרות")) + '</span><button class="pm-btn pri" data-a="link">🔗 ' + tr("קשר קריאה") + "</button></div>";
    if (!ts.length) h += '<div class="pm-empty">' + tr("לא קושרו קריאות לפרויקט.") + "</div>";
    var live = {};
    try { (S.tickets("") || []).forEach(function (t) { live[(t.lid || "") + "|" + (t.cid || "")] = t; }); } catch (e) { }
    ts.forEach(function (t, i) {
      var l = live[(t.lid || "") + "|" + (t.cid || "")], st = l ? l.status : "";
      h += '<div class="pm-card" style="border-right-color:' + (st === "Closed" ? "var(--pm-a)" : "var(--pm-b)") + '"><div style="display:flex;gap:8px;align-items:center"><div style="flex:1" data-o="' + i + '"><b>🎫 ' + esc(l ? l.title : t.title) + "</b>"
        + '<div class="pm-sub">' + (st ? esc(statusName(st)) : "") + (l && l.client ? " · " + esc(l.client) : "") + "</div></div>"
        + '<button class="pm-btn dang" data-x="' + i + '">✕</button></div></div>';
    });
    body.innerHTML = h;
    body.onclick = function (e) {
      var o = e.target.closest("[data-o]"), x = e.target.closest("[data-x]"), a = e.target.closest("[data-a]");
      if (o) S.openTicket(ts[+o.dataset.o]);
      else if (x) { if (confirm(tr("להסיר את הקישור לקריאה?"))) { ts.splice(+x.dataset.x, 1); p.tickets = ts; save(p); draw(); } }
      else if (a) linkTicket(p);
    };
  }

  function contactNote(p) {
    return function (sup, kind) {
      p.notes = ((p.notes || "") + "\n🧰 " + (kind === "quote" ? tr("בקשת הצעת מחיר מ") : tr("פנייה ל")) + sup.biz + " (" + sup.phone + ")").trim();
      save(p); draw();
    };
  }

  function statusName(s) {
    return tr({ "Open": "פתוחה", "In progress": "בטיפול", "Waiting for client": "ממתין ללקוח", "Waiting for outsourcing": "ממתין למיקור חוץ", "Closed": "סגורה" }[s] || s);
  }

  function linkTicket(p) {
    var all = S.tickets(p.client || "") || [];
    var have = {}; (p.tickets || []).forEach(function (t) { have[(t.lid || "") + "|" + (t.cid || "")] = 1; });
    all = all.filter(function (t) { return !have[(t.lid || "") + "|" + (t.cid || "")]; });
    var h = "<h3>🔗 " + tr("קשר קריאת שירות") + "</h3>" + (p.client ? '<div class="pm-sub">' + tr("הקריאות של ") + esc(p.client) + "</div>" : "")
      + '<input id="pmq" placeholder="' + tr("חיפוש…") + '" style="margin:8px 0"><div id="pml"></div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    var ov = sheet(h);
    var fill = function () {
      var q = $("#pmq", ov).value.trim().toLowerCase();
      var l = all.filter(function (t) { return !q || (t.title + " " + (t.client || "")).toLowerCase().indexOf(q) >= 0; }).slice(0, 60);
      $("#pml", ov).innerHTML = l.length ? l.map(function (t, i) {
        return '<div class="pm-card" data-k="' + all.indexOf(t) + '"><b>' + esc(t.title) + '</b><div class="pm-sub">' + esc(statusName(t.status)) + (t.client ? " · " + esc(t.client) : "") + "</div></div>"; }).join("")
        : '<div class="pm-empty">' + tr("אין קריאות לקישור") + "</div>";
    };
    fill();
    $("#pmq", ov).oninput = fill;
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var k = e.target.closest("[data-k]");
      if (!k) return;
      var t = all[+k.dataset.k];
      (p.tickets = p.tickets || []).push({ lid: t.lid || "", cid: t.cid || "", title: t.title });
      save(p); close(ov); draw();
    };
  }

  // ------------------------------------------------------------------ editors
  function sheet(html) {
    var ov = document.createElement("div");
    ov.className = "pm-ov pm";
    ov.innerHTML = '<div class="pm-sh">' + html + "</div>";
    document.body.appendChild(ov);
    return ov;
  }
  function close(ov) { if (ov && ov.parentNode) ov.parentNode.removeChild(ov); }

  function editProject(p) {
    var isNew = !p;
    p = p || { id: uid("p"), name: "", client: "", status: "active", budget: "", notes: "", start: n2d(today()), items: [], tickets: [], created: Date.now() };
    var cl = []; try { cl = S.clients() || []; } catch (e) { }
    var h = "<h3>" + (isNew ? "📐 " + tr("פרויקט חדש") : "✏️ " + tr("עריכת פרויקט")) + "</h3>"
      + "<label>" + tr("שם הפרויקט") + '</label><input id="pn" value="' + esc(p.name) + '" placeholder="' + tr("למשל: החלפת מתגים בבניין ההנהלה") + '">'
      + "<label>" + tr("לקוח") + '</label><input id="pc" list="pmcl" value="' + esc(p.client) + '" placeholder="' + tr("לא חובה") + '"><datalist id="pmcl">' + cl.slice(0, 3000).map(function (c) { return '<option value="' + esc(c) + '">'; }).join("") + "</datalist>"
      + '<div class="pm-two"><div><label>' + tr("תאריך התחלה") + '</label><input id="ps" type="date" value="' + esc(p.start || n2d(today())) + '"></div>'
      + "<div><label>" + tr("תקציב (₪)") + '</label><input id="pb" type="number" inputmode="decimal" value="' + esc(p.budget) + '"></div></div>'
      + "<label>" + tr("סטטוס") + '</label><select id="pt">' + [["active", "פעיל"], ["hold", "מושהה"], ["done", "הסתיים"]].map(function (s) { return '<option value="' + s[0] + '"' + (p.status === s[0] ? " selected" : "") + ">" + tr(s[1]) + "</option>"; }).join("") + "</select>"
      + "<label>" + tr("הערות") + '</label><textarea id="pno" rows="3">' + esc(p.notes) + "</textarea>"
      + (isNew ? '<label style="display:flex;gap:8px;align-items:center;color:var(--pm-t);font-weight:400"><input id="ptpl" type="checkbox" style="width:auto" checked> ' + tr("להתחיל עם שלבים לדוגמה (תכנון, ביצוע, מסירה)") + "</label>" : "")
      + '<div class="pm-acts"><button class="pm-btn pri" data-s="1">' + tr("שמור") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button>"
      + (isNew ? "" : '<button class="pm-btn dang" data-d="1">🗑</button>') + "</div>";
    var ov = sheet(h);
    setTimeout(function () { if (isNew) $("#pn", ov).focus(); }, 50);
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-d]")) {
        if (confirm(tr("למחוק את הפרויקט וכל הפריטים שלו?"))) { S.remove(p.id); projects = projects.filter(function (x) { return x.id !== p.id; }); cur = null; close(ov); draw(); }
        return;
      }
      if (!e.target.closest("[data-s]")) return;
      var name = $("#pn", ov).value.trim();
      if (!name) { $("#pn", ov).focus(); return; }
      var oldStart = d2n(p.start);
      p.name = name; p.client = $("#pc", ov).value.trim(); p.start = $("#ps", ov).value || n2d(today());
      p.budget = $("#pb", ov).value; p.status = $("#pt", ov).value; p.notes = $("#pno", ov).value.trim();
      if (!isNew && oldStart && d2n(p.start) !== oldStart && items(p).length && confirm(tr("להזיז את כל הפריטים בהתאם לתאריך ההתחלה החדש?"))) {
        var dd = d2n(p.start) - oldStart;
        items(p).forEach(function (x) { if (x.type === "phase" && kids(p, x.id).length) return; x.start = n2d(d2n(x.start) + dd); x.end = n2d(d2n(x.end) + dd); });
      }
      if (isNew && $("#ptpl", ov).checked) {
        var s = d2n(p.start), a = { id: uid("i"), type: "phase", name: tr("תכנון"), start: n2d(s), end: n2d(s + 6), progress: 0 },
          b = { id: uid("i"), type: "phase", name: tr("ביצוע"), start: n2d(s + 7), end: n2d(s + 20), progress: 0 },
          c = { id: uid("i"), type: "phase", name: tr("מסירה"), start: n2d(s + 21), end: n2d(s + 25), progress: 0 };
        var a1 = { id: uid("i"), type: "task", parent: a.id, name: tr("סקר ודרישות"), start: n2d(s), end: n2d(s + 3), progress: 0 };
        var a2 = { id: uid("i"), type: "task", parent: a.id, name: tr("הצעת מחיר ואישור"), start: n2d(s + 4), end: n2d(s + 6), progress: 0, deps: [a1.id] };
        var b1 = { id: uid("i"), type: "task", parent: b.id, name: tr("רכש וציוד"), start: n2d(s + 7), end: n2d(s + 12), progress: 0, deps: [a2.id] };
        var b2 = { id: uid("i"), type: "task", parent: b.id, name: tr("התקנה"), start: n2d(s + 13), end: n2d(s + 20), progress: 0, deps: [b1.id] };
        var c1 = { id: uid("i"), type: "task", parent: c.id, name: tr("בדיקות והדרכה"), start: n2d(s + 21), end: n2d(s + 24), progress: 0, deps: [b2.id] };
        var c2 = { id: uid("i"), type: "milestone", parent: c.id, name: tr("מסירה ללקוח"), start: n2d(s + 25), end: n2d(s + 25), progress: 0, deps: [c1.id] };
        p.items = [a, a1, a2, b, b1, b2, c, c1, c2];
      }
      if (isNew) projects.push(p);
      save(p); close(ov); cur = p.id; draw();
      if (isNew && S.suggest) S.suggest(p.name + " " + p.notes, contactNote(p));
    };
  }

  function editItem(p, it, type) {
    var isNew = !it;
    if (isNew) {
      var last = items(p).filter(function (x) { return x.type !== "phase"; }).reduce(function (m, x) { return Math.max(m, d2n(x.end)); }, -Infinity);
      var s = last === -Infinity ? Math.max(d2n(p.start) || today(), today()) : last + 1;
      it = { id: uid("i"), type: type || "task", name: "", start: n2d(s), end: n2d(type === "milestone" ? s : s + (type === "phase" ? 13 : 2)), progress: 0, deps: [], owner: "", cost: "", actual: "", notes: "" };
      var lastPh = items(p).filter(function (x) { return x.type === "phase"; }).pop();
      if (lastPh && type !== "phase") it.parent = lastPh.id;
    }
    var ph = it.type === "phase", ms = it.type === "milestone", auto = ph && kids(p, it.id).length;
    var phases = items(p).filter(function (x) { return x.type === "phase" && x.id !== it.id; });
    var others = items(p).filter(function (x) { return x.id !== it.id && x.parent !== it.id; });
    var us = []; try { us = S.users() || []; } catch (e) { }
    var title = ms ? "◆ " + tr("אבן דרך") : ph ? "▾ " + tr("שלב") : "✓ " + tr("משימה");
    var h = "<h3>" + (isNew ? "＋ " : "✏️ ") + title + "</h3>"
      + "<label>" + tr("שם") + '</label><input id="in" value="' + esc(it.name) + '">'
      + (ph ? "" : "<label>" + tr("שלב") + '</label><select id="ip"><option value="">' + tr("— ללא —") + "</option>" + phases.map(function (x) { return '<option value="' + esc(x.id) + '"' + (it.parent === x.id ? " selected" : "") + ">" + esc(x.name) + "</option>"; }).join("") + "</select>")
      + (auto ? '<div class="pm-sub" style="margin-top:10px">📅 ' + short(d2n(it.start)) + " – " + short(d2n(it.end)) + " · " + tr("התאריכים וההתקדמות של שלב נקבעים לפי הפריטים שבו.") + "</div>"
        : ms ? "<label>" + tr("תאריך") + '</label><input id="is" type="date" value="' + esc(it.start) + '">'
        : '<div class="pm-two"><div><label>' + tr("התחלה") + '</label><input id="is" type="date" value="' + esc(it.start) + '"></div><div><label>' + tr("סיום") + '</label><input id="ie" type="date" value="' + esc(it.end) + '"></div></div>'
          + "<label>" + tr("משך (ימים)") + '</label><input id="id" type="number" min="1" inputmode="numeric" value="' + dur(it) + '">')
      + (ph ? "" : (ms ? "" : "<label>" + tr("ביצוע") + ' <span id="ipv">' + (+it.progress || 0) + '%</span></label><input id="ipr" type="range" min="0" max="100" step="10" value="' + (+it.progress || 0) + '" style="padding:0">')
        + "<label>" + tr("אחראי") + '</label><input id="io" list="pmus" value="' + esc(it.owner) + '"><datalist id="pmus">' + us.map(function (u) { return '<option value="' + esc(u) + '">'; }).join("") + "</datalist>")
      + "<label>" + tr("תלוי ב… (מתחיל אחרי שהם מסתיימים)") + '</label><div class="pm-deps">' + (others.length ? others.map(function (x) {
        return '<label><input type="checkbox" value="' + esc(x.id) + '"' + ((it.deps || []).indexOf(x.id) >= 0 ? " checked" : "") + "> " + (x.type === "milestone" ? "◆ " : x.type === "phase" ? "▾ " : "") + esc(x.name) + ' <span class="pm-sub">' + short(d2n(x.end)) + "</span></label>"; }).join("") : '<div class="pm-sub" style="padding:6px">' + tr("אין פריטים אחרים") + "</div>") + "</div>"
      + '<div class="pm-two"><div><label>' + tr("עלות מתוכננת (₪)") + '</label><input id="ic" type="number" inputmode="decimal" value="' + esc(it.cost) + '"></div>'
      + "<div><label>" + tr("עלות בפועל (₪)") + '</label><input id="ia" type="number" inputmode="decimal" value="' + esc(it.actual) + '"></div></div>'
      + "<label>" + tr("הערות") + '</label><textarea id="ino" rows="2">' + esc(it.notes) + "</textarea>"
      + (ms ? '<label style="display:flex;gap:8px;align-items:center;color:var(--pm-t);font-weight:400"><input id="imd" type="checkbox" style="width:auto"' + (+it.progress >= 100 ? " checked" : "") + "> " + tr("הושגה") + "</label>" : "")
      + '<div class="pm-acts"><button class="pm-btn pri" data-s="1">' + tr("שמור") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button>"
      + (isNew ? "" : '<button class="pm-btn dang" data-d="1">🗑</button>') + "</div>";
    var ov = sheet(h);
    if (isNew) setTimeout(function () { $("#in", ov).focus(); }, 50);
    var is = $("#is", ov), ie = $("#ie", ov), idur = $("#id", ov), ipr = $("#ipr", ov);
    if (ipr) ipr.oninput = function () { $("#ipv", ov).textContent = ipr.value + "%"; };
    if (idur) {
      idur.oninput = function () { var n = Math.max(1, +idur.value || 1); if (is.value) ie.value = n2d(d2n(is.value) + n - 1); };
      ie.onchange = function () { if (is.value && ie.value) { if (d2n(ie.value) < d2n(is.value)) ie.value = is.value; idur.value = d2n(ie.value) - d2n(is.value) + 1; } };
      is.onchange = function () { if (is.value) ie.value = n2d(d2n(is.value) + Math.max(1, +idur.value || 1) - 1); };
    }
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-d]")) {
        if (!confirm(tr("למחוק את הפריט?"))) return;
        p.items = items(p).filter(function (x) { return x.id !== it.id; });
        items(p).forEach(function (x) { if (x.parent === it.id) delete x.parent; if (x.deps) x.deps = x.deps.filter(function (d) { return d !== it.id; }); });
        save(p); close(ov); draw();
        return;
      }
      if (!e.target.closest("[data-s]")) return;
      var name = $("#in", ov).value.trim();
      if (!name) { $("#in", ov).focus(); return; }
      it.name = name;
      if ($("#ip", ov)) { if ($("#ip", ov).value) it.parent = $("#ip", ov).value; else delete it.parent; }
      if (is && is.value) {
        it.start = is.value;
        it.end = ms ? is.value : (ie.value && d2n(ie.value) >= d2n(is.value) ? ie.value : is.value);
      }
      if (ipr) it.progress = +ipr.value;
      if (ms) it.progress = $("#imd", ov).checked ? 100 : 0;
      if ($("#io", ov)) it.owner = $("#io", ov).value.trim();
      it.cost = $("#ic", ov).value; it.actual = $("#ia", ov).value; it.notes = $("#ino", ov).value.trim();
      var deps = [];
      ov.querySelectorAll(".pm-deps input:checked").forEach(function (c) { if (!reaches(p, c.value, it.id)) deps.push(c.value); });
      it.deps = deps;
      if (isNew) { it.order = items(p).length; items(p).push(it); }
      save(p); close(ov); draw();
      if (isNew && S.suggest) S.suggest(it.name + " " + (it.notes || ""), function (sup, kind) {
        it.notes = ((it.notes || "") + "\n🧰 " + (kind === "quote" ? tr("בקשת הצעת מחיר מ") : tr("פנייה ל")) + sup.biz + " (" + sup.phone + ")").trim();
        save(p); draw();
      });
    };
  }

  // ------------------------------------------------------------------ public
  window.PM = {
    init: function (store) {
      S = store;
      window.PM.css();
    },
    /** The module's styles (also used by the calendar module). */
    css: function () {
      if (!document.getElementById("pm-css")) { var st = document.createElement("style"); st.id = "pm-css"; st.textContent = CSS; document.head.appendChild(st); }
    },
    setProjects: function (list) {
      projects = (list || []).filter(function (p) { return p && p.id && !p.deleted; });
      if (root && root.isConnected) draw();
    },
    render: function (el) { root = el; draw(); },
    detach: function () { root = null; },
    open: function (id) { cur = id; tab = "gantt"; draw(); },
    inProject: function () { return !!cur; },
    back: function () { if (document.querySelector(".pm-ov")) { var o = document.querySelectorAll(".pm-ov"); close(o[o.length - 1]); return true; } if (cur) { cur = null; draw(); return true; } return false; }
  };
})();
