/* On IT – reminders: personal quick reminders (time / place / repeat, by voice too), sending one to a team member,
 * and a hub of everything that is due across the app (ticket follow-ups, tasks, meetings…).
 * Shared by the Android app (WebView) and the team web app. Needs projects.js first (styles: PM.css()).
 * The host gives a store:
 *   save(r) / remove(id)        keep / sync one reminder (r.for = the user it is for)
 *   meId, me                    current user
 *   users()                     [{id, name}] team members (empty without the team cloud)
 *   hub()                       [{kind: "ticket"|"task"|"meeting"|"loan"|"maint", id, title, when, sub}] due items elsewhere in the app
 *   open(item)                  open a hub item
 *   myPlaces()                  optional: fixed places [{name, address, lat, lng}]
 *   links(kind), openLink(l)   optional: open tickets ("ticket") / tasks ("task") to link [{lid?, cid?, title, client}]; open a linked one
 *   share(text), openUrl(url)  optional: the phone's share sheet / open a link outside (else navigator.share / window.open)
 *   findPlace(q, cb)            optional: a place by name / kind near me ("סופר", "שופרסל רעננה") -> cb({name, address, lat, lng} | null)
 *   listen(cb), when(text)      optional: voice + date parsing; CAL.jewish is used when there is no when()
 *   client(text), dfltClient()  optional: the client said first in a voice reminder -> {name, phone, rest} | {opts:[{name, phone}], rest};
 *                               nobody / the default client -> {name, phone, dflt:true}
 *   tr(s), back()               optional
 * and pushes data with REM.setReminders(list). REM.render(el) draws into el.
 */
(function () {
  "use strict";
  var S = null, root = null, list = [], tab = "mine", showDone = false;
  var MIN = 60000, DAY = 86400000;
  var REPEAT = [["", "ללא חזרה"], ["daily", "כל יום"], ["weekdays", "ימי חול (א׳–ה׳)"], ["weekly", "כל שבוע"], ["monthly", "כל חודש"], ["yearly", "כל שנה"]];

  function tr(s) { return S && S.tr ? S.tr(s) : s; }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function $(sel, el) { return (el || document).querySelector(sel); }
  function pad(n) { return ("0" + n).slice(-2); }
  function uid() { return "r" + Date.now().toString(36) + Math.random().toString(36).slice(2, 6); }
  function dayStart(ms) { var d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); }
  function fmt(ms) {
    if (!ms) return "";
    var d = new Date(ms), t = dayStart(Date.now()), ds = dayStart(ms);
    var day = ds === t ? tr("היום") : ds === t + DAY ? tr("מחר") : ds === t - DAY ? tr("אתמול") : d.getDate() + "/" + (d.getMonth() + 1) + (d.getFullYear() !== new Date().getFullYear() ? "/" + d.getFullYear() : "");
    return day + " " + pad(d.getHours()) + ":" + pad(d.getMinutes());
  }
  function repName(r) { for (var i = 0; i < REPEAT.length; i++) if (REPEAT[i][0] === r) return tr(REPEAT[i][1]); return ""; }
  function sheet(html) {
    var ov = document.createElement("div");
    ov.className = "pm-ov pm";
    ov.innerHTML = '<div class="pm-sh">' + html + "</div>";
    document.body.appendChild(ov);
    return ov;
  }
  function close(ov) { if (ov && ov.parentNode) ov.parentNode.removeChild(ov); }

  /** The next time of a repeating reminder after "from". */
  function next(r, from) {
    var d = new Date(r.when || from), now = from || Date.now();
    if (r.repeat === "yearly" && r.heb && window.CAL && CAL.jewish) {   // a Hebrew holiday moves with the Hebrew calendar
      var j = CAL.jewish(r.heb, Math.max(now, r.when || 0) + DAY);
      if (j) { var n = new Date(j.when); n.setHours(d.getHours(), d.getMinutes(), 0, 0); return n.getTime(); }
    }
    var guard = 0;
    while (d.getTime() <= now && guard++ < 1000) {
      if (r.repeat === "daily") d.setDate(d.getDate() + 1);
      else if (r.repeat === "weekdays") { do { d.setDate(d.getDate() + 1); } while (d.getDay() === 5 || d.getDay() === 6); }
      else if (r.repeat === "weekly") d.setDate(d.getDate() + 7);
      else if (r.repeat === "monthly") d.setMonth(d.getMonth() + 1);
      else if (r.repeat === "yearly") d.setFullYear(d.getFullYear() + 1);
      else break;
    }
    return d.getTime();
  }

  function save(r) { r.updated = Date.now(); S.save(JSON.parse(JSON.stringify(r))); }

  /** Done: a repeating reminder moves to its next time, else it is marked done. */
  function done(r) {
    if (r.repeat && r.when) { r.when = next(r, Math.max(Date.now(), r.when)); r.snooze = 0; }
    else { r.done = true; r.doneAt = Date.now(); }
    save(r); draw();
  }

  // ------------------------------------------------------------------ views
  function draw() {
    if (!root) return;
    root.innerHTML = "";
    var box = document.createElement("div");
    box.className = "pm";
    root.appendChild(box);
    var me = S.meId || "";
    var mine = list.filter(function (r) { return !r.for || r.for === me; });
    var sent = list.filter(function (r) { return r.for && r.for !== me && r.by === me; });
    var now = Date.now(), late = mine.filter(function (r) { return !r.done && r.when && (r.snooze || r.when) < now; }).length;
    var h = '<div class="pm-bar"><h2>🔔 ' + tr("תזכורות") + "</h2>" + (S.back ? '<button class="pm-btn" data-a="back">' + tr("חזרה") + "</button>" : "")
      + (S.listen ? '<button class="pm-btn" data-a="mic">🎤</button>' : "") + '<button class="pm-btn pri" data-a="new">＋ ' + tr("תזכורת") + "</button></div>"
      + '<div class="pm-seg">' + [["mine", "🔔 " + tr("שלי") + (late ? " (" + late + ")" : "")], ["hub", "📋 " + tr("הכל באפליקציה")], ["sent", "📤 " + tr("ששלחתי")]]
        .filter(function (t) { return t[0] !== "sent" || (S.users && (S.users() || []).length); })
        .map(function (t) { return '<button data-t="' + t[0] + '" class="' + (tab === t[0] ? "on" : "") + '">' + t[1] + "</button>"; }).join("") + "</div>";
    box.innerHTML = h;
    var body = document.createElement("div");
    box.appendChild(body);
    if (tab === "hub") hub(body); else rems(body, tab === "sent" ? sent : mine, tab === "sent");
    box.onclick = function (e) {
      var t = e.target.closest("[data-a],[data-t]");
      if (!t || body.contains(t)) return;
      if (t.dataset.t) { tab = t.dataset.t; draw(); }
      else if (t.dataset.a === "new") edit(null);
      else if (t.dataset.a === "mic") voice();
      else if (t.dataset.a === "back") S.back();
    };
  }

  function rems(body, l, sentView) {
    var now = Date.now();
    var open = l.filter(function (r) { return !r.done; }).sort(function (a, b) { return ((a.snooze || a.when) || 9e15) - ((b.snooze || b.when) || 9e15); });
    var doneL = l.filter(function (r) { return r.done; }).sort(function (a, b) { return (b.doneAt || 0) - (a.doneAt || 0); }).slice(0, 30);
    var h = "";
    if (!open.length) h += '<div class="pm-empty">🔔<br>' + (sentView ? tr("לא שלחת תזכורות לצוות.") : tr("אין תזכורות פתוחות.")) + "<br>" + tr("אפשר בקול: \"תזכיר לי מחר בשמונה להחליף טונר\".") + "</div>";
    var row = function (r) {
      var t = r.snooze || r.when, isLate = !r.done && t && t < now;
      return '<div class="pm-list"><div class="r" data-r="' + esc(r.id) + '">'
        + '<div class="pm-chk' + (r.done ? " on" : "") + '" data-d="' + esc(r.id) + '">' + (r.done ? "✓" : "") + "</div>"
        + '<div class="n"><b' + (r.done ? ' style="text-decoration:line-through;color:var(--pm-m)"' : "") + ">" + esc(r.text) + '</b><div class="pm-sub">'
        + (t ? (isLate ? '<span class="pm-late">⏰ ' + fmt(t) + "</span>" : "⏰ " + fmt(t)) : "")
        + (r.snooze ? " · 💤" : "") + (r.repeat ? " · 🔁 " + repName(r.repeat) : "") + (r.place && r.place.name ? " · 📍 " + esc(r.place.name) : "")
        + (r.client ? " · 👤 " + esc(r.client) : "")
        + (r.link && r.link.title ? " · 🔗 " + esc(r.link.title) : "")
        + (sentView ? " · 👤 " + esc(r.forName || "") : r.by && r.by !== S.meId ? " · " + tr("מ") + esc(r.byName || "") : "") + "</div></div></div></div>";
    };
    h += open.map(row).join("");
    if (doneL.length) h += '<div class="pm-sub" style="margin:12px 2px 4px"><a href="#" data-sd="1">' + (showDone ? tr("הסתר שבוצעו") : tr("הצג שבוצעו") + " (" + doneL.length + ")") + "</a></div>" + (showDone ? doneL.map(row).join("") : "");
    body.innerHTML = h;
    body.onclick = function (e) {
      if (e.target.closest("[data-sd]")) { e.preventDefault(); showDone = !showDone; draw(); return; }
      var d = e.target.closest("[data-d]");
      if (d) { var r = byId(d.dataset.d); if (r) { if (r.done) { r.done = false; save(r); draw(); } else done(r); } return; }
      var x = e.target.closest("[data-r]");
      if (x) actions(byId(x.dataset.r));
    };
  }

  function hub(body) {
    var items = [];
    try { items = S.hub() || []; } catch (e) { }
    var now = Date.now(), me = S.meId || "";
    list.forEach(function (r) { if (!r.done && (r.snooze || r.when) && (!r.for || r.for === me)) items.push({ kind: "rem", id: r.id, title: r.text, when: r.snooze || r.when, sub: r.repeat ? "🔁 " + repName(r.repeat) : "" }); });
    items = items.filter(function (x) { return x.when; }).sort(function (a, b) { return a.when - b.when; });
    var ICON = { rem: "🔔", ticket: "🎫", task: "✅", meeting: "📅", loan: "📦", maint: "🔧" };
    var late = items.filter(function (x) { return x.when < now; }), soon = items.filter(function (x) { return x.when >= now; });
    var groups = [[tr("באיחור"), late], [tr("היום"), soon.filter(function (x) { return dayStart(x.when) === dayStart(now); })],
      [tr("מחר"), soon.filter(function (x) { return dayStart(x.when) === dayStart(now) + DAY; })],
      [tr("השבוע"), soon.filter(function (x) { return dayStart(x.when) > dayStart(now) + DAY && x.when < dayStart(now) + 7 * DAY; })],
      [tr("בהמשך"), soon.filter(function (x) { return x.when >= dayStart(now) + 7 * DAY; }).slice(0, 40)]];
    var h = "";
    groups.forEach(function (g) {
      if (!g[1].length) return;
      h += '<div class="pm-sub" style="margin:12px 2px 2px;font-weight:700;color:' + (g[1] === late ? "var(--pm-r)" : "var(--pm-t)") + '">' + g[0] + " (" + g[1].length + ")</div>";
      h += g[1].map(function (x) {
        return '<div class="pm-list"><div class="r" data-h="' + esc(x.kind + "|" + x.id) + '"><div class="pm-chk" style="border:0;font-size:20px">' + (ICON[x.kind] || "•") + '</div><div class="n"><b>' + esc(x.title) + '</b><div class="pm-sub">' + fmt(x.when) + (x.sub ? " · " + esc(x.sub) : "") + "</div></div></div></div>";
      }).join("");
    });
    if (!h) h = '<div class="pm-empty">📋<br>' + tr("אין מועדים פתוחים – הכל מטופל.") + "</div>";
    body.innerHTML = '<div class="pm-sub">' + tr("כל מה שמחכה לך: תזכורות, מעקבי קריאות, משימות, פגישות והחזרות ציוד.") + "</div>" + h;
    body.onclick = function (e) {
      var x = e.target.closest("[data-h]");
      if (!x) return;
      var p = x.dataset.h.split("|");
      if (p[0] === "rem") actions(byId(p[1]));
      else S.open({ kind: p[0], id: p[1] });
    };
  }

  // ------------------------------------------------------------------ a place: see it on the map / share it
  function mapUrl(p) {
    return "https://www.google.com/maps/search/?api=1&query=" + (p.lat || p.lng ? p.lat + "," + p.lng : encodeURIComponent(p.address || p.name || ""));
  }
  function placeText(p, what) {
    var n = String(p.name || "").replace(/^[^A-Za-z\u0590-\u05FF\u0400-\u04FF0-9]+/, "").trim();
    return (what ? what + "\n" : "") + "📍 " + n + (p.address && p.address !== n ? "\n" + p.address : "") + "\n" + mapUrl(p);
  }
  function seePlace(p) { if (S.openUrl) S.openUrl(mapUrl(p)); else window.open(mapUrl(p), "_blank"); }
  function sharePlace(p, what) {
    var t = placeText(p, what);
    if (S.share) { S.share(t); return; }
    if (navigator.share) { navigator.share({ text: t }).catch(function () { }); return; }
    window.open("https://wa.me/?text=" + encodeURIComponent(t), "_blank");
  }
  var PLACE_BTNS = '<button class="pm-btn" data-pl="see" style="padding:5px 9px;font-size:13px">🗺️ ' + "%SEE%" + '</button><button class="pm-btn" data-pl="share" style="padding:5px 9px;font-size:13px">📤 ' + "%SHARE%" + "</button>";
  function placeBtns() { return PLACE_BTNS.replace("%SEE%", tr("ראה מיקום")).replace("%SHARE%", tr("שתף מיקום")); }

  /** A ticket / task named in the spoken text -> {link, rest}. */
  function voiceLink(text, client) {
    if (!S.links) return null;
    var T0 = String(text), m, all;
    var mk = function (kind, x) { return { kind: kind, lid: x.lid || "", cid: x.cid || "", title: x.title, client: x.client || "" }; };
    var cut = function (re) { return T0.replace(re, " ").replace(/\s+/g, " ").trim(); };
    // a ticket by its number
    var reT = /(?:^|\s)(?:ל|של |עבור |ב)?(?:ה)?(?:קריאה|קריאת שירות|ticket)\s*(?:מספר|מס'|no\.?|#)?\s*#?(\d{1,6})(?=\s|$|[.,])/i;
    if ((m = reT.exec(T0))) {
      try { all = S.links("ticket") || []; } catch (x) { all = []; }
      var n = m[1];
      var hit = all.filter(function (x) { return String(x.lid) === n || new RegExp("^#" + n + "\\b").test(x.title); })[0];
      if (hit) return { link: mk("ticket", hit), rest: cut(reT) };
    }
    // "הקריאה של משה" / "לגבי הקריאה" with a known client -> his latest open ticket
    if (/(?:^|\s)(?:ל|של |לגבי |בקשר ל|עבור )?(?:ה)?קריאה(?:\s+של\s+\S+)?(?=\s|$)/.test(T0) && client) {
      try { all = S.links("ticket") || []; } catch (x) { all = []; }
      var mine = all.filter(function (x) { return String(x.client || "").trim().toLowerCase() === client.trim().toLowerCase(); });
      if (mine.length) return { link: mk("ticket", mine[mine.length - 1]), rest: T0 };
    }
    // a task by its subject: "למשימה להחליף טונר" / "של המשימה …"
    var reK = /(?:^|\s)(?:ל|של |עבור |לגבי |ב)?(?:ה)?משימה\s+(.{3,60})$/;
    if ((m = reK.exec(T0))) {
      try { all = S.links("task") || []; } catch (x) { all = []; }
      var words = m[1].toLowerCase().split(/\s+/).filter(function (w) { return w.length > 1; });
      var best = null, bs = 0;
      all.forEach(function (x) {
        var tl = String(x.title).toLowerCase(), sc = 0;
        words.forEach(function (w) { if (tl.indexOf(w) >= 0 || tl.indexOf(w.replace(/^[להבמו]/, "")) >= 0) sc++; });
        if (sc > bs) { bs = sc; best = x; }
      });
      if (best && bs >= Math.max(1, Math.ceil(words.length / 2))) return { link: mk("task", best), rest: cut(reK).replace(/\s+(?:את|על|ב)$/, "") };
    }
    return null;
  }

  /** Choose a ticket / task to link (search by number, subject or client). */
  function pickLink(kind, cb) {
    var all = []; try { all = S.links(kind) || []; } catch (x) { }
    var ov = sheet("<h3>" + (kind === "task" ? "✅ " + tr("שיוך למשימה") : "🎫 " + tr("שיוך לקריאה")) + '</h3><input id="lq" placeholder="🔍 ' + tr("חיפוש") + '"><div class="pm-list" id="ll" style="max-height:55vh;overflow:auto"></div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    var shown = [];
    var draw = function () {
      var q = $("#lq", ov).value.trim().toLowerCase();
      shown = all.filter(function (x) { return !q || (x.title + " " + (x.client || "")).toLowerCase().indexOf(q) >= 0; }).slice(0, 150);
      $("#ll", ov).innerHTML = shown.length ? shown.map(function (x, i) { return '<div class="r" data-i="' + i + '"><div class="n"><b>' + esc(x.title) + '</b><div class="pm-sub">' + esc(x.client || "") + "</div></div></div>"; }).join("")
        : '<div class="pm-empty">' + tr("אין פתוחות") + "</div>";
    };
    $("#lq", ov).oninput = draw;
    draw();
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var it = e.target.closest("[data-i]");
      if (it) { var x = shown[+it.dataset.i]; close(ov); cb({ kind: kind, lid: x.lid || "", cid: x.cid || "", title: x.title, client: x.client || "" }); }
    };
  }

  function byId(id) { for (var i = 0; i < list.length; i++) if (list[i].id === id) return list[i]; return null; }

  function actions(r) {
    if (!r) return;
    var h = "<h3>🔔 " + esc(r.text) + '</h3><div class="pm-sub">' + (r.when ? "⏰ " + fmt(r.snooze || r.when) : tr("ללא זמן")) + (r.repeat ? " · 🔁 " + repName(r.repeat) : "")
      + (r.place && r.place.name ? " · 📍 " + esc(r.place.name) + (r.place.address ? '<br><span style="opacity:.8">' + esc(r.place.address) + "</span>" : "") : "")
      + (r.client ? "<br>👤 " + esc(r.client) + (r.phone ? ' · <a href="tel:' + esc(String(r.phone).replace(/[^\d+]/g, "")) + '">📞 ' + esc(r.phone) + "</a>" : "") : "")
      + (r.notes ? "<br>" + esc(r.notes) : "") + "</div>"
      + (r.link && r.link.title ? '<div class="pm-bar" style="margin:8px 0 0"><button class="pm-btn" data-lk="1">' + (r.link.kind === "task" ? "✅ " : "🎫 ") + esc(r.link.title) + " ›</button></div>" : "")
      + (r.place && (r.place.lat || r.place.address) ? '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap">' + placeBtns() + "</div>" : "")
      + (r.act && r.phone ? '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap">' + (r.act === "call" ? '<button class="pm-btn pri" data-go="call">📞 ' + tr("התקשר ל-") + esc(r.client || r.phone) + "</button>"
        : '<button class="pm-btn pri" data-go="wa">💬 ' + tr("שלח וואטסאפ ל-") + esc(r.client || r.phone) + "</button>") + "</div>"
        + (r.act === "wa" && r.msg ? '<div class="pm-sub">💬 "' + esc(r.msg) + '"</div>' : "") : "")
      + '<div class="pm-acts" style="flex-wrap:wrap">' + (r.done ? "" : '<button class="pm-btn pri" data-x="done">✓ ' + tr("בוצע") + "</button>")
      + (r.done ? "" : '<button class="pm-btn" data-x="10">💤 10 ' + tr("דק'") + '</button><button class="pm-btn" data-x="60">💤 ' + tr("שעה") + '</button><button class="pm-btn" data-x="tm">💤 ' + tr("מחר 9:00") + "</button>")
      + '<button class="pm-btn" data-x="edit">✏️</button><button class="pm-btn dang" data-x="del">🗑</button><button class="pm-btn" data-x="c">' + tr("סגור") + "</button></div>";
    var ov = sheet(h);
    ov.onclick = function (e) {
      if (e.target.closest("[data-lk]")) { if (S.openLink) S.openLink(r.link); return; }
      var pb = e.target.closest("[data-pl]");
      if (pb) { if (pb.dataset.pl === "see") seePlace(r.place); else sharePlace(r.place, "🔔 " + r.text); return; }
      var gb = e.target.closest("[data-go]");
      if (gb) {
        var num = String(r.phone).replace(/[^\d+]/g, ""), u = gb.dataset.go === "call" ? "tel:" + num
          : "https://wa.me/" + num.replace(/^\+/, "").replace(/^0/, "972") + "?text=" + encodeURIComponent(r.msg || r.text);
        if (S.openUrl) S.openUrl(u); else window.open(u, "_blank");
        done(r); close(ov); return;
      }
      var b = e.target.closest("[data-x]");
      if (e.target === ov || (b && b.dataset.x === "c")) { close(ov); return; }
      if (!b) return;
      var x = b.dataset.x;
      if (x === "done") done(r);
      else if (x === "10" || x === "60") { r.snooze = Date.now() + (+x) * MIN; save(r); draw(); }
      else if (x === "tm") { var d = new Date(); d.setDate(d.getDate() + 1); d.setHours(9, 0, 0, 0); r.snooze = d.getTime(); save(r); draw(); }
      else if (x === "edit") { close(ov); edit(r); return; }
      else if (x === "del") { if (!confirm(tr("למחוק את התזכורת?"))) return; S.remove(r.id); list = list.filter(function (y) { return y.id !== r.id; }); draw(); }
      close(ov);
    };
  }

  function edit(r, pre) {
    var isNew = !r;
    pre = pre || {};
    if (isNew) {
      var w = pre.when || 0;
      r = { id: uid(), text: pre.text || "", notes: "", when: w, heb: pre.heb || "", repeat: "",
        place: pre.place ? { name: pre.place.name, address: pre.place.address || "", lat: pre.place.lat, lng: pre.place.lng, r: 200 } : null, done: false, by: S.meId || "", byName: S.me || "", for: S.meId || "", forName: S.me || "", created: Date.now(),
        client: pre.client && pre.client.name ? pre.client.name : "", phone: pre.client && pre.client.phone ? pre.client.phone : "",
        act: pre.act || "", msg: pre.msg || "", link: pre.link || null };
    }
    var d = r.when ? new Date(r.when) : null;
    var us = []; try { us = S.users ? S.users() || [] : []; } catch (e) { }
    var mp = []; try { mp = S.myPlaces ? S.myPlaces() || [] : []; } catch (e) { }
    var h = "<h3>" + (isNew ? "＋ " + tr("תזכורת חדשה") : "✏️ " + tr("עריכת תזכורת")) + "</h3>"
      + "<label>" + tr("להזכיר…") + '</label><input id="rt" value="' + esc(r.text) + '" placeholder="' + tr("למשל: להחליף טונר במשרד") + '">'
      + (S.links ? "<label>🔗 " + tr("שיוך לקריאה / משימה") + '</label><div class="pm-bar" style="margin:0;flex-wrap:wrap"><span id="rl" class="pm-sub" style="flex:1"></span>'
        + '<button class="pm-btn" data-lnk="ticket">🎫 ' + tr("קריאה") + '</button><button class="pm-btn" data-lnk="task">✅ ' + tr("משימה") + '</button><button class="pm-btn" data-lnk="x" id="rlx">✕</button></div>' : "")
      + "<label>👤 " + tr("לקוח") + '</label><input id="rc" value="' + esc(r.client || "") + '" placeholder="' + tr("— ללא —") + '">'
      + '<div class="pm-two"><div><label>' + tr("בזמן התזכורת") + '</label><select id="ra"><option value="">' + tr("רק להזכיר") + '</option><option value="call"' + (r.act === "call" ? " selected" : "") + ">📞 " + tr("להתקשר") + '</option><option value="wa"' + (r.act === "wa" ? " selected" : "") + ">💬 " + tr("לשלוח וואטסאפ") + "</option></select></div>"
      + "<div><label>📞 " + tr("טלפון") + '</label><input id="rph" type="tel" value="' + esc(r.phone || "") + '"></div></div>'
      + '<div id="rmw"' + (r.act === "wa" ? "" : ' style="display:none"') + "><label>💬 " + tr("ההודעה") + '</label><textarea id="rm" rows="2">' + esc(r.msg || "") + "</textarea></div>"
      + '<div class="pm-two"><div><label>' + tr("תאריך") + '</label><input id="rd" type="date" value="' + (d ? d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) : "") + '"></div>'
      + "<div><label>" + tr("שעה") + '</label><input id="rh" type="time" value="' + (d ? pad(d.getHours()) + ":" + pad(d.getMinutes()) : "09:00") + '"></div></div>'
      + '<div class="pm-bar" style="margin:6px 0 0;flex-wrap:wrap">' + [["tod", "בעוד שעה"], ["eve", "הערב 18:00"], ["tm", "מחר 9:00"], ["wk", "בעוד שבוע"], ["no", "בלי זמן"]].map(function (q) {
        return '<button class="pm-btn" data-q="' + q[0] + '" style="padding:5px 9px;font-size:13px">' + tr(q[1]) + "</button>"; }).join("") + "</div>"
      + "<label>" + tr("חזרה") + '</label><select id="rr">' + REPEAT.map(function (x) { return '<option value="' + x[0] + '"' + (x[0] === (r.repeat || "") ? " selected" : "") + ">" + tr(x[1]) + "</option>"; }).join("") + "</select>"
      + (mp.length || S.findPlace || r.place ? "<label>" + tr("גם בהגעה למקום") + '</label><select id="rp"></select><div class="pm-sub" id="rpa"></div><div class="pm-bar" id="rpb" style="margin:4px 0 0;flex-wrap:wrap;display:none">' + placeBtns() + "</div>" : "")
      + (us.length && isNew ? "<label>" + tr("למי") + '</label><select id="rf"><option value="">🙋 ' + tr("לעצמי") + "</option>" + us.filter(function (u) { return u.id !== S.meId; }).map(function (u) {
        return '<option value="' + esc(u.id) + '" data-n="' + esc(u.name) + '">👤 ' + esc(u.name) + "</option>"; }).join("") + "</select>" : "")
      + "<label>" + tr("הערות") + '</label><textarea id="rn" rows="2">' + esc(r.notes || "") + "</textarea>"
      + '<div class="pm-acts"><button class="pm-btn pri" data-s="1">' + tr("שמור") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>";
    var ov = sheet(h);
    // the place list: the fixed places, a place found by name (voice / search), and "search…"
    var opts = mp.map(function (p) { return { name: p.name, address: p.address || "", lat: p.lat, lng: p.lng, fixed: true }; });
    if (r.place && r.place.name && !opts.some(function (p) { return p.name === r.place.name; })) opts.push({ name: r.place.name, address: r.place.address || "", lat: r.place.lat, lng: r.place.lng });
    var drawPlaces = function (sel) {
      var el = $("#rp", ov); if (!el) return;
      el.innerHTML = '<option value="">' + tr("— ללא —") + "</option>" + opts.map(function (p, i) {
        return '<option value="' + i + '"' + (sel === p.name ? " selected" : "") + ">" + (p.fixed ? "⭐ " : "📍 ") + esc(p.name) + "</option>"; }).join("")
        + (S.findPlace ? '<option value="find">🔍 ' + tr("חיפוש מקום…") + "</option>" : "");
      var cur = opts.filter(function (p) { return p.name === sel; })[0];
      $("#rpa", ov).textContent = cur && cur.address && cur.address !== cur.name ? cur.address : "";
      $("#rpb", ov).style.display = cur && (cur.lat || cur.address) ? "" : "none";
    };
    var curPlace = function () { var el = $("#rp", ov); return el ? opts[+el.value] : null; };
    var find = function (q) {
      $("#rpa", ov).textContent = "⏳ " + tr("מחפש: ") + q + "…";
      S.findPlace(q, function (x) {
        if (!x || x.lat == null) { $("#rpa", ov).textContent = "⚠️ " + tr("לא נמצא: ") + q; drawPlaces(r.place ? r.place.name : ""); return; }
        opts = opts.filter(function (p) { return p.fixed || p.name !== x.name; });
        opts.push({ name: x.name, address: x.address || "", lat: x.lat, lng: x.lng });
        drawPlaces(x.name);
      });
    };
    drawPlaces(r.place ? r.place.name : "");
    var link = r.link || null;
    var drawLink = function () {
      if (!$("#rl", ov)) return;
      $("#rl", ov).textContent = link ? (link.kind === "task" ? "✅ " : "🎫 ") + link.title : tr("— ללא —");
      $("#rlx", ov).style.display = link ? "" : "none";
    };
    drawLink();
    $("#ra", ov).onchange = function () { $("#rmw", ov).style.display = this.value === "wa" ? "" : "none"; if (this.value === "wa" && !$("#rm", ov).value) $("#rm", ov).value = $("#rt", ov).value; };
    if ($("#rp", ov)) $("#rp", ov).onchange = function () {
      if (this.value === "find") { var q = prompt(tr("איזה מקום? (שם או סוג – למשל \"סופר\", \"שופרסל רעננה\")"), ""); if (q && q.trim()) find(q.trim()); else drawPlaces(r.place ? r.place.name : ""); return; }
      var c = opts[+this.value]; $("#rpa", ov).textContent = c && c.address && c.address !== c.name ? c.address : "";
      $("#rpb", ov).style.display = this.value !== "" && c && (c.lat || c.address) ? "" : "none";
    };
    if (pre.findPlace && S.findPlace) find(pre.findPlace);
    if (isNew) setTimeout(function () { $("#rt", ov).focus(); }, 50);
    var setDT = function (ms) {
      if (!ms) { $("#rd", ov).value = ""; return; }
      var x = new Date(ms); $("#rd", ov).value = x.getFullYear() + "-" + pad(x.getMonth() + 1) + "-" + pad(x.getDate()); $("#rh", ov).value = pad(x.getHours()) + ":" + pad(x.getMinutes());
    };
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var lb = e.target.closest("[data-lnk]");
      if (lb) {
        if (lb.dataset.lnk === "x") { link = null; drawLink(); return; }
        pickLink(lb.dataset.lnk, function (l) {
          link = l; drawLink();
          // the client of the ticket / task, when the reminder has none
          if (l.client && !$("#rc", ov).value.trim()) $("#rc", ov).value = l.client;
        });
        return;
      }
      var pb = e.target.closest("[data-pl]");
      if (pb) { var cp = curPlace(); if (cp) { if (pb.dataset.pl === "see") seePlace(cp); else sharePlace(cp, $("#rt", ov).value.trim() ? "🔔 " + $("#rt", ov).value.trim() : ""); } return; }
      var q = e.target.closest("[data-q]");
      if (q) {
        var n = new Date(), k = q.dataset.q;
        if (k === "tod") setDT(Date.now() + 60 * MIN);
        else if (k === "eve") { n.setHours(18, 0, 0, 0); setDT(n.getTime() > Date.now() ? n.getTime() : n.getTime() + DAY); }
        else if (k === "tm") { n.setDate(n.getDate() + 1); n.setHours(9, 0, 0, 0); setDT(n.getTime()); }
        else if (k === "wk") { n.setDate(n.getDate() + 7); n.setHours(9, 0, 0, 0); setDT(n.getTime()); }
        else setDT(0);
        return;
      }
      if (!e.target.closest("[data-s]")) return;
      var t = $("#rt", ov).value.trim();
      if (!t) { $("#rt", ov).focus(); return; }
      r.text = t; r.notes = $("#rn", ov).value.trim(); r.repeat = $("#rr", ov).value;
      var cv = $("#rc", ov).value.trim();
      r.client = cv;
      r.phone = $("#rph", ov).value.trim();
      r.act = $("#ra", ov).value; r.msg = $("#rm", ov).value.trim();
      r.link = link;
      if (r.act && !r.phone) { alert(tr("להתקשר / לשלוח וואטסאפ – צריך מספר טלפון")); $("#rph", ov).focus(); return; }
      if (!r.heb && window.CAL && CAL.jewish) { var jh = CAL.jewish(t); if (jh) r.heb = jh.label; }
      var dv = $("#rd", ov).value;
      if (dv) { var a = dv.split("-"), hh = ($("#rh", ov).value || "09:00").split(":"); r.when = new Date(+a[0], +a[1] - 1, +a[2], +hh[0] || 0, +hh[1] || 0).getTime(); }
      else r.when = 0;
      r.snooze = 0;
      if ($("#rp", ov)) { var pi = $("#rp", ov).value, po = opts[+pi]; r.place = pi === "" || pi === "find" || !po ? null : { name: po.name, address: po.address || "", lat: po.lat, lng: po.lng, r: 200 }; }
      if ($("#rf", ov) && $("#rf", ov).value) { var o = $("#rf", ov).selectedOptions[0]; r.for = o.value; r.forName = o.dataset.n; }
      if (!r.when && !r.place) { if (!confirm(tr("בלי זמן ובלי מקום – התזכורת רק תופיע ברשימה. לשמור?"))) return; }
      if (isNew) list.push(r);
      save(r); close(ov);
      if (r.for && r.for !== S.meId) tab = "sent";
      draw();
    };
  }

  // ------------------------------------------------------------------ voice: "תזכיר לי מחר בשמונה להחליף טונר"
  function voice() {
    S.listen(function (text) {
      if (!text) return;
      var strip = function (x) { return String(x).replace(/^\s*(תזכיר(?:י)?\s+לי|תזכורת|להזכיר\s+לי|remind me( to)?)\s*/i, ""); };
      var t = strip(text);
      if (!S.client) { fromVoice(t, null); return; }
      // the client said first ("משה כהן להחליף טונר") -> the client list and the phone's contacts; nobody -> the default client
      var c = {}; try { c = S.client(t) || {}; } catch (e) { }
      var dflt = function () { var d = null; try { d = S.dfltClient ? S.dfltClient() : null; } catch (e) { } return d && d.name ? d : null; };
      if (c.opts && c.opts.length) {
        pick(c.opts, function (h) { if (h) fromVoice(strip(c.rest || t), h); else fromVoice(t, dflt()); });
        return;
      }
      if (c.name && !c.dflt) fromVoice(strip(c.rest || t), c);
      else fromVoice(t, c.name ? c : null);
    });
  }

  function fromVoice(t, cl) {
    var when = 0, rest = t, heb = "";
    if (S.when) { var w = S.when(t); if (w && w.when) { when = w.when; rest = w.rest || t; heb = w.holiday || ""; } }
    if (window.CAL && CAL.jewish) { var j = CAL.jewish(t); if (j) { if (!when) when = j.when; heb = heb || j.label; } }
    var rep = /כל יום|every day/.test(t) ? "daily" : /כל שבוע|every week/.test(t) ? "weekly" : /כל חודש|every month/.test(t) ? "monthly" : /כל שנה|every year/.test(t) ? "yearly" : "";
    rest = rest.replace(/כל (יום|שבוע|חודש|שנה)/, "").replace(/\s+/g, " ").trim();
    // "כשאגיע הביתה / בעבודה / למשרד" -> that fixed place
    var mp = []; try { mp = S.myPlaces ? S.myPlaces() || [] : []; } catch (e) { }
    var pl = window.CAL && CAL.placeIn ? CAL.placeIn(rest, mp) : null;
    if (pl) rest = pl.rest;
    // "כשאגיע לסופר / לשופרסל ברעננה / למשרד של משה" -> search that place near me
    var said = !pl ? arrival(rest) : null;
    // "לאסוף חבילה מהדואר", "להביא מחשב למשרד של משה", "לקנות חלב בסופר" -> that place too (the text stays as said)
    if (!pl && !said) { var vp = verbPlace(rest); if (vp) said = { q: vp, rest: rest }; }
    if (said) rest = said.rest.replace(/^\s*(תזכיר(?:י)?\s+לי|להזכיר\s+לי|remind me( to)?)\s*/i, "");
    var ac = cl && cl.phone && !cl.dflt ? action(t, cl.name) : null;
    // "…לקריאה 12", "קריאה מספר 57", "למשימה להחליף טונר", "לגבי הקריאה של משה" -> linked
    var vl = voiceLink(rest, cl && !cl.dflt ? cl.name : "");
    if (vl) rest = vl.rest || rest;
    edit(null, { text: rest.charAt(0).toUpperCase() + rest.slice(1), when: when, heb: heb, place: pl ? pl.place : null, client: cl, findPlace: said ? said.q : "",
      act: ac ? ac.act : "", msg: ac ? ac.msg : "", link: vl ? vl.link : null });
    if (rep) setTimeout(function () { var s = document.querySelector("#rr"); if (s) s.value = rep; }, 30);
  }

  /** "להתקשר למשה" -> call; "לשלוח וואטסאפ למשה שאני מאחר" -> WhatsApp with "אני מאחר". */
  function action(text, name) {
    var t = " " + String(text) + " ";
    var wa = /(וו?אטסא?פ|ווטסאפ|whats\s?app|לכתוב\s+ל|לשלוח\s+הודעה|הודעה\s+ל|לסמס|sms|text\s)/i.test(t);
    var call = /(להתקשר|לחייג|לטלפן|להרים\s+טלפון|\bcall\b|\bphone\b)/i.test(t);
    if (!wa && !call) return null;
    if (!wa) return { act: "call", msg: "" };
    // the message: what comes after the name ("…למשה כהן שאני מאחר בעשר דקות")
    var msg = "", words = String(name || "").trim().split(/\s+/), last = words[words.length - 1] || "";
    var i = last ? t.lastIndexOf(last) : -1;
    if (i >= 0) msg = t.slice(i + last.length);
    msg = msg.replace(/^\s*(?:ב?וו?אטסא?פ|on whatsapp)\s*/i, "").replace(/^\s*(?:ולהגיד|ולכתוב|לגבי|ש|:|that|to say)\s*/i, "").replace(/^ש(?=[\u05D0-\u05EA])/, "").trim();
    return { act: "wa", msg: msg };
  }

  /** "כשאגיע ל…" / "when I get to …": the place said (a name or a kind) and the text without it. */
  var ARRIVE = /(^|\s)(?:כש(?:אני\s+)?(?:אגיע|מגיע|אהיה|אכנס|אעבור|אצא|אסע)|כשנגיע|בהגעה|בכניסה|when\s+(?:i\s+)?(?:get|arrive|am|reach)(?:\s+(?:to|at|in))?)\s+(?:(?:אל|ליד|עד|באזור)\s+)?(.+)$/i;
  var STOP = /^(?:תזכיר|תזכירי|להזכיר|תזכורת|את|ש|ואז|אז|remind|to|and|please)$/i;
  function arrival(text) {
    var m = ARRIVE.exec(" " + text);
    if (!m) return null;
    var words = m[2].split(/\s+/), out = [];
    for (var i = 0; i < words.length && out.length < 5; i++) {
      var w = words[i];
      if (STOP.test(w)) break;
      if (i > 0 && /^ל[\u05D0-\u05EA]{3,}$/.test(w)) break;   // the next verb: "לקנות", "להחליף"
      if (i > 0 && /^(?:to|buy|get|call|take)$/i.test(w)) break;
      out.push(w);
    }
    if (!out.length) return null;
    var q = out.join(" ").replace(/^[לבה](?=[\u05D0-\u05EA]{2,})/, "").replace(/^ה(?=[\u05D0-\u05EA]{2,})/, "").replace(/^the\s+/i, "").replace(/[.,!?]+$/, "").trim();
    if (q.length < 2) return null;
    var start = m.index + m[1].length - 1, used = m[0].length - m[1].length - (m[2].length - words.slice(0, out.length).join(" ").length);
    var full = " " + text, rest = (full.slice(0, Math.max(0, start + 1)) + " " + full.slice(start + 1 + used)).replace(/\s+/g, " ").trim();
    return { q: q, rest: rest };
  }

  /** A verb and then a place: "לאסוף X מהדואר", "לקחת מהמחסן", "לתת/להביא X למשרד של משה", "לקנות חלב בסופר" -> "דואר" / "מחסן" / … */
  var VERBS = /^(?:לאסוף|לקחת|לתת|להביא|להחזיר|למסור|לשלוח|להעביר|להוריד|להעלות|לקנות|לשלם|לבקר|לפגוש|להתקין|לתקן|לבדוק|להחליף|לסדר|לנקות|להזמין|לאסוף|לפנות|לפרוק|לטעון|לשים|להשאיר|לגשת|לעבור|לקפוץ|pick|take|give|bring|return|deliver|send|buy|get|drop|visit|fix|install|check)$/i;
  var NOT_PLACE = /^(?:לי|לו|לה|לנו|להם|להן|לך|לכם|ממני|ממנו|ממנה|מהם|ממך|בו|בה|בהם|בזה|לזה|מזה|לפני|אחרי|בעוד|בשעה|ביום|בבוקר|בצהריים|בערב|בלילה|בסוף|בתחילת|מחר|מחרתיים|היום|לעוד|למחר|ליום|לשבוע|לחודש|בזמן|במקום|ביחד|בבקשה|לגבי|לפי|כמה|מה|מי|me|him|her|them|it|tomorrow|today|tonight|at|on|by)$/i;
  var PREP_EN = /^(?:from|to|at|in|near)$/i;
  function verbPlace(text) {
    var w = String(text).split(/\s+/).map(function (x) { return x.replace(/[.,!?]+$/, ""); });
    for (var i = 0; i < w.length; i++) {
      if (!VERBS.test(w[i])) continue;
      // candidates after the verb: strong = "מה/לה/בה…", "אל/אצל/ליד", from/to/at; weak = one-letter prefix after the object
      var best = null;
      for (var j = i + 1; j < w.length && j <= i + 6; j++) {
        var x = w[j], base = "", at = j, strong = false;
        if (NOT_PLACE.test(x) || (j > i + 1 && VERBS.test(x))) { if (VERBS.test(x)) break; continue; }
        if (PREP_EN.test(x) && j + 1 < w.length) { at = j + 1; base = w[at]; if (/^the$/i.test(base) && at + 1 < w.length) base = w[++at]; strong = true; }
        else if (/^(?:אל|אצל|ליד|עד)$/.test(x) && j + 1 < w.length) { at = j + 1; base = w[at].replace(/^ה(?=[\u05D0-\u05EA]{2,})/, ""); strong = true; }
        else if (/^(?:מה|לה|בה)[\u05D0-\u05EA]{2,}$/.test(x)) { base = x.slice(2); strong = true; }
        else if (j > i + 1 && /^[מלב][\u05D0-\u05EA]{2,}$/.test(x)) base = x.slice(1);
        if (!base || base.length < 2) continue;
        var c = { at: at, base: base };
        if (strong) { best = c; break; }
        if (!best) best = c;
      }
      if (!best) continue;
      var out = [best.base];
      for (var k = best.at + 1; k < w.length && out.length < 4; k++) {
        var y = w[k];
        if (VERBS.test(y) || NOT_PLACE.test(y) || /^(?:את|ו|ש|כש|ואז|אז|and|to|then)$/i.test(y) || /^\d/.test(y)) break;
        if (/^ל[\u05D0-\u05EA]{3,}$/.test(y)) break;
        out.push(y);
      }
      return out.join(" ");
    }
    return "";
  }

  /** Several people match the name: which one? ("none of them" -> null) */
  function pick(opts, then) {
    var ov = sheet("<h3>👤 " + tr("למי הכוונה?") + '</h3><div class="pm-list">' + opts.map(function (o, i) {
      return '<div class="r" data-i="' + i + '"><div class="n"><b>' + esc(o.name) + '</b><div class="pm-sub">' + esc(o.phone || "") + "</div></div></div>";
    }).join("") + '</div><div class="pm-acts"><button class="pm-btn" data-i="-1">✖ ' + tr("אף אחד מהם") + "</button></div>");
    var fired = false;
    ov.onclick = function (e) {
      var x = e.target.closest("[data-i]");
      if (!x && e.target !== ov) return;
      if (fired) return;
      fired = true;
      close(ov);
      var i = x ? +x.dataset.i : -1;
      then(i >= 0 ? opts[i] : null);
    };
  }

  window.REM = {
    init: function (store) { S = store; if (window.PM) PM.css(); },
    setReminders: function (l) { list = (l || []).filter(function (r) { return r && r.id && !r.deleted; }); if (root && root.isConnected && !document.querySelector(".pm-ov")) draw(); },
    render: function (el) { root = el; draw(); },
    detach: function () { root = null; },
    newReminder: function (pre) { edit(null, pre); },
    voice: function () { if (S.listen) voice(); },
    /** A new reminder for a ticket / task (from its screen): {text, link, client, phone}. */
    newFor: function (pre) { edit(null, { text: pre.text || "", link: pre.link || null, client: pre.client ? { name: pre.client, phone: pre.phone || "" } : null }); },
    next: next,
    back: function () { var o = document.querySelectorAll(".pm-ov"); if (o.length) { close(o[o.length - 1]); return true; } return false; }
  };
})();
