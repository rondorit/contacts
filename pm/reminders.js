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
 *   taskItems(link), setTaskItems(link, items)  optional: a task's checklist [{t, d}] (link = {lid?, cid?, title}) for voice lists
 *   alertSettings()             optional (the phone): the nag and the sound of the reminders' notifications
 *   tr(s), back()               optional
 * and pushes data with REM.setReminders(list). REM.render(el) draws into el.
 */
(function () {
  "use strict";
  var S = null, root = null, list = [], tab = "mine", showDone = false, noLists = false;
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
  // a reminder by connection (same as a task): "bt|in|name", "bt|out|name", "wifi|in|ssid", "wifi|out|ssid", "wscan|in|ssid", "wscan|out|ssid"
  function trigText(t) {
    var p = String(t || "").split("|"); if (p.length < 3) return "";
    var n = p.slice(2).join("|");
    if (p[0] === "bt") return "🔵 " + (p[1] === "in" ? tr("בחיבור ל") : tr("בניתוק מ")) + n;
    if (p[0] === "wscan") return "📡 " + (p[1] === "in" ? tr("כשבטווח: ") : tr("כשיוצא מטווח: ")) + n;
    return "📶 " + (p[1] === "in" ? tr("בחיבור לווי-פיי ") : tr("בניתוק מווי-פיי ")) + n;
  }
  // a place: on arriving (default) or on leaving it
  function placeLabel(r) { return r.place && r.place.name ? (r.place.dir === "out" ? "🚪 " + tr("ביציאה מ") : "📍 ") + r.place.name : ""; }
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
    if (noLists && tab === "lists") tab = "mine";
    var box = document.createElement("div");
    box.className = "pm";
    root.appendChild(box);
    var me = S.meId || "";
    var mine = list.filter(function (r) { return (!r.for || r.for === me) && (!isList(r) || r.when || r.place); });
    var sent = list.filter(function (r) { return r.for && r.for !== me && r.by === me && !isList(r); });
    var now = Date.now(), late = mine.filter(function (r) { return !r.done && r.when && (r.snooze || r.when) < now; }).length;
    var h = '<div class="pm-bar"><h2>🔔 ' + tr("תזכורות") + "</h2>" + (S.back ? '<button class="pm-btn" data-a="back">' + tr("חזרה") + "</button>" : "")
      + (S.listen ? '<button class="pm-btn" data-a="mic">🎤</button>' : "") + '<button class="pm-btn" data-a="paste" title="' + tr("תזכורת מטקסט שהועתק מוואטסאפ") + '">📋</button>'
      + (S.alertSettings ? '<button class="pm-btn" data-a="alerts" title="' + tr("נודניק וצליל התזכורות") + '">⚙️</button>' : "")
      + '<button class="pm-btn pri" data-a="new">＋ ' + tr("תזכורת") + "</button></div>"
      + '<div class="pm-seg">' + [["mine", "🔔 " + tr("שלי") + (late ? " (" + late + ")" : "")], ["lists", "📝 " + tr("רשימות")], ["hub", "📋 " + tr("הכל באפליקציה")], ["sent", "📤 " + tr("ששלחתי")]]
        .filter(function (t) { return (t[0] !== "sent" || (S.users && (S.users() || []).length)) && (t[0] !== "lists" || !noLists); })
        .map(function (t) { return '<button data-t="' + t[0] + '" class="' + (tab === t[0] ? "on" : "") + '">' + t[1] + "</button>"; }).join("") + "</div>";
    box.innerHTML = h;
    var body = document.createElement("div");
    box.appendChild(body);
    if (tab === "hub") hub(body); else if (tab === "lists") listsView(body); else rems(body, tab === "sent" ? sent : mine, tab === "sent");
    box.onclick = function (e) {
      var t = e.target.closest("[data-a],[data-t]");
      if (!t || body.contains(t)) return;
      if (t.dataset.t) { tab = t.dataset.t; draw(); }
      else if (t.dataset.a === "new") { if (tab === "lists") openList(newList(""), {}, true); else edit(null); }
      else if (t.dataset.a === "mic") voice();
      else if (t.dataset.a === "paste") fromClipboard();
      else if (t.dataset.a === "back") S.back();
      else if (t.dataset.a === "alerts") S.alertSettings();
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
        + (r.snooze ? " · 💤" : "") + (r.repeat ? " · 🔁 " + repName(r.repeat) : "") + (r.place && r.place.name ? " · " + esc(placeLabel(r)) : "") + (r.trig ? " · ⚡ " + esc(trigText(r.trig)) : "")
        + (r.client ? " · 👤 " + esc(r.client) : "")
        + (r.link && r.link.title ? " · 🔗 " + esc(r.link.title) : "")
        + (isList(r) ? " · 📝 " + r.items.filter(function (x) { return !x.d; }).length + " " + tr("פריטים") : "")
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
    var ov = sheet("<h3>" + (kind === "task" ? "✅ " + tr("שיוך למשימה") : kind === "project" ? "📊 " + tr("שיוך לפרויקט") : "🎫 " + tr("שיוך לקריאה")) + '</h3><input id="lq" placeholder="🔍 ' + tr("חיפוש") + '"><div class="pm-list" id="ll" style="max-height:55vh;overflow:auto"></div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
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
      if (it) { var x = shown[+it.dataset.i]; close(ov); cb({ kind: kind, id: x.id || "", lid: x.lid || "", cid: x.cid || "", title: x.title, client: x.client || "" }); }
    };
  }

  function byId(id) { for (var i = 0; i < list.length; i++) if (list[i].id === id) return list[i]; return null; }

  function actions(r) {
    if (!r) return;
    if (isList(r)) { viewList(r); return; }
    var h = "<h3>🔔 " + esc(r.text) + '</h3><div class="pm-sub">' + (r.when ? "⏰ " + fmt(r.snooze || r.when) : tr("ללא זמן")) + (r.repeat ? " · 🔁 " + repName(r.repeat) : "")
      + (r.trig ? " · ⚡ " + esc(trigText(r.trig)) : "")
      + (r.place && r.place.name ? " · " + esc(placeLabel(r)) + (r.place.address ? '<br><span style="opacity:.8">' + esc(r.place.address) + "</span>" : "") : "")
      + (r.client ? "<br>👤 " + esc(r.client) : "")
      + (r.phone ? (r.client && !r.who ? " · " : "<br>") + '<a href="tel:' + esc(String(r.phone).replace(/[^\d+]/g, "")) + '">📞 ' + (r.who ? esc(r.who) + " · " : "") + esc(r.phone) + "</a>" + srcTag(r.src) : "")
      + (r.notes ? "<br>" + esc(r.notes) : "") + "</div>"
      // 📝 the topics of the call: ticked off while talking; one more can be added on the spot
      + ((r.topics || []).length || r.act || r.who ? '<div style="margin:10px 0 0"><div class="pm-sub">📝 ' + tr("נושאים לשיחה") + "</div>"
        + (r.topics || []).map(function (x, i) { return '<label style="display:flex;gap:10px;align-items:center;padding:7px 0;font-size:16px"><input type="checkbox" data-tp="' + i + '"' + (x.d ? " checked" : "") + ' style="width:22px;height:22px"><span' + (x.d ? ' style="text-decoration:line-through;opacity:.6"' : "") + ">" + esc(x.t) + "</span></label>"; }).join("")
        + '<div style="display:flex;gap:8px;margin-top:4px"><input id="tpn" placeholder="' + tr("נושא נוסף…") + '" style="flex:1"><button class="pm-btn" data-tpa="1">＋</button>' + (S.listen ? '<button class="pm-btn" data-tpm="1" title="' + tr("להוסיף נושאים בהכתבה") + '">🎤</button>' : "") + "</div></div>" : "")
      + (r.link && r.link.title ? '<div class="pm-bar" style="margin:8px 0 0"><button class="pm-btn" data-lk="1">' + (r.link.kind === "task" ? "✅ " : "🎫 ") + esc(r.link.title) + " ›</button></div>" : "")
      + (r.place && (r.place.lat || r.place.address) ? '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap">' + placeBtns() + "</div>" : "")
      + (r.act && r.phone ? '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap">' + (r.act === "call" ? '<button class="pm-btn pri" data-go="call">📞 ' + tr("התקשר ל-") + esc(r.who || r.client || r.phone) + "</button>"
        : '<button class="pm-btn pri" data-go="wa">💬 ' + tr("שלח וואטסאפ ל-") + esc(r.who || r.client || r.phone) + "</button>") + "</div>"
        + (r.act === "wa" && r.msg ? '<div class="pm-sub">💬 "' + esc(r.msg) + '"</div>' : "") : "")
      + '<div class="pm-acts" style="flex-wrap:wrap">' + (r.done ? "" : '<button class="pm-btn pri" data-x="done">✓ ' + tr("בוצע") + "</button>")
      + (r.done ? "" : '<button class="pm-btn" data-x="10">💤 10 ' + tr("דק'") + '</button><button class="pm-btn" data-x="60">💤 ' + tr("שעה") + '</button><button class="pm-btn" data-x="tm">💤 ' + tr("מחר 9:00") + "</button>")
      + '<button class="pm-btn" data-x="edit">✏️</button><button class="pm-btn dang" data-x="del">🗑</button><button class="pm-btn" data-x="c">' + tr("סגור") + "</button></div>";
    var ov = sheet(h);
    var addTopic = function () { var i = $("#tpn", ov), v = i ? i.value.trim() : ""; if (!v) return; r.topics = (r.topics || []).concat([{ t: v.slice(0, 200), d: false }]); save(r); close(ov); actions(r); };
    if ($("#tpn", ov)) $("#tpn", ov).onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); addTopic(); } };
    ov.onclick = function (e) {
      var tp = e.target.closest("[data-tp]");
      if (tp) { var x = (r.topics || [])[+tp.dataset.tp]; if (x) { x.d = tp.checked; save(r); var sp = tp.parentNode.querySelector("span"); if (sp) sp.style.cssText = x.d ? "text-decoration:line-through;opacity:.6" : ""; } return; }
      if (e.target.closest("[data-tpa]")) { addTopic(); return; }
      if (e.target.closest("[data-tpm]")) {
        S.listen(function (text) { var a = topicsOf(text); if (!a.length) return; r.topics = (r.topics || []).concat(a.map(function (x) { return { t: x, d: false }; })).slice(0, 40); save(r); close(ov); actions(r); });
        return;
      }
      if (e.target.closest("label") || e.target.id === "tpn") return;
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
      r = { id: uid(), text: pre.text || "", notes: pre.notes || "", when: w, heb: pre.heb || "", repeat: "",
        place: pre.place ? { name: pre.place.name, address: pre.place.address || "", lat: pre.place.lat, lng: pre.place.lng, r: 200 } : null, done: false, by: S.meId || "", byName: S.me || "", for: S.meId || "", forName: S.me || "", created: Date.now(),
        // the client is who the reminder is about / for; "who" is the person to call when that is somebody else
        // ("להתקשר לצחי מהורייזן": the reminder is mine, the number is Tzachi's)
        client: pre.client && pre.client.name ? pre.client.name : "",
        phone: pre.call && pre.call.phone ? pre.call.phone : pre.client && pre.client.phone ? pre.client.phone : "",
        who: pre.call && pre.call.name ? pre.call.name : "",
        src: pre.call && pre.call.phone ? (pre.call.src || "contacts") : pre.client && pre.client.phone && pre.client.src ? pre.client.src : "",
        topics: (pre.topics || []).map(function (x) { return { t: String(x), d: false }; }),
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
      + '<div><label>' + tr("בזמן התזכורת") + '</label><select id="ra"><option value="">' + tr("רק להזכיר") + '</option><option value="call"' + (r.act === "call" ? " selected" : "") + ">📞 " + tr("להתקשר") + '</option><option value="wa"' + (r.act === "wa" ? " selected" : "") + ">💬 " + tr("לשלוח וואטסאפ") + "</option></select></div>"
      + '<div class="pm-two"><div><label>📞 ' + tr("למי מתקשרים") + '</label><input id="rw" value="' + esc(r.who || "") + '" placeholder="' + tr("— הלקוח —") + '"></div>'
      + "<div><label>" + tr("טלפון") + '</label><input id="rph" type="tel" value="' + esc(r.phone || "") + '"></div></div>'
      + '<div id="rtw"' + (r.act || r.who || (r.topics || []).length ? "" : ' style="display:none"') + '><label style="display:flex;align-items:center;gap:8px">📝 ' + tr("נושאים לשיחה (שורה לכל נושא)") + (S.listen ? '<button type="button" class="pm-btn" id="rtpv" style="margin-inline-start:auto;padding:4px 12px" title="' + tr("להוסיף נושאים בהכתבה") + '">🎤</button>' : "") + '</label><textarea id="rtp" rows="3" placeholder="' + tr("מה צריך לסגור בשיחה") + '">' + esc((r.topics || []).map(function (x) { return x.t; }).join("\n")) + "</textarea></div>"
      + '<div id="rmw"' + (r.act === "wa" ? "" : ' style="display:none"') + "><label>💬 " + tr("ההודעה") + '</label><textarea id="rm" rows="2">' + esc(r.msg || "") + "</textarea></div>"
      + '<div class="pm-two"><div><label>' + tr("תאריך") + '</label><input id="rd" type="date" value="' + (d ? d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) : "") + '"></div>'
      + "<div><label>" + tr("שעה") + '</label><input id="rh" type="time" value="' + (d ? pad(d.getHours()) + ":" + pad(d.getMinutes()) : "09:00") + '"></div></div>'
      + '<div class="pm-bar" style="margin:6px 0 0;flex-wrap:wrap">' + [["tod", "בעוד שעה"], ["eve", "הערב 18:00"], ["tm", "מחר 9:00"], ["wk", "בעוד שבוע"], ["no", "בלי זמן"]].map(function (q) {
        return '<button class="pm-btn" data-q="' + q[0] + '" style="padding:5px 9px;font-size:13px">' + tr(q[1]) + "</button>"; }).join("") + "</div>"
      + "<label>" + tr("חזרה") + '</label><select id="rr">' + REPEAT.map(function (x) { return '<option value="' + x[0] + '"' + (x[0] === (r.repeat || "") ? " selected" : "") + ">" + tr(x[1]) + "</option>"; }).join("") + "</select>"
      + (mp.length || S.findPlace || r.place ? "<label>📍 " + tr("גם לפי מקום") + '</label><div class="pm-two"><div><select id="rp"></select></div><div><select id="rpd"><option value="in">📍 ' + tr("בהגעה למקום") + '</option><option value="out"' + (r.place && r.place.dir === "out" ? " selected" : "") + ">🚪 " + tr("ביציאה מהמקום") + "</option></select></div></div>"
        + '<div class="pm-two"><div><label>⭕ ' + tr("רדיוס") + '</label><select id="rpr">' + [100, 200, 300, 500, 1000, 2000].concat(r.place && r.place.r && [100, 200, 300, 500, 1000, 2000].indexOf(+r.place.r) < 0 ? [+r.place.r] : []).map(function (m) {
          return '<option value="' + m + '"' + ((r.place && +r.place.r || 200) === m ? " selected" : "") + ">" + (m >= 1000 ? m / 1000 + " " + tr("ק\"מ") : m + " " + tr("מ'")) + "</option>"; }).join("") + "</select></div><div></div></div>"
        + '<div class="pm-sub" id="rpa"></div><div class="pm-bar" id="rpb" style="margin:4px 0 0;flex-wrap:wrap;display:none">' + placeBtns() + "</div>" : "")
      + (S.pickTrig || r.trig ? "<label>⚡ " + tr("גם לפי חיבור – בלוטות' / ווי-פיי") + '</label><div class="pm-bar" style="margin:0;flex-wrap:wrap"><span id="rtg" class="pm-sub" style="flex:1"></span>'
        + (S.pickTrig ? '<button class="pm-btn" data-tg="1">' + tr("בחר…") + "</button>" : "") + '<button class="pm-btn" data-tg="x" id="rtgx">✕</button></div>' : "")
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
        + (S.pickPlace ? '<option value="pick">🗺️ ' + tr("בחירה על מפה / המיקום שלי / כתובת…") + "</option>" : "")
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
    var trig = r.trig || "";
    var drawTrig = function () {
      if (!$("#rtg", ov)) return;
      $("#rtg", ov).textContent = trig ? trigText(trig) : tr("— ללא —") + (S.pickTrig ? "" : " (" + tr("נבחר באפליקציית האנדרואיד") + ")");
      $("#rtgx", ov).style.display = trig ? "" : "none";
    };
    drawTrig();
    var link = r.link || null;
    var drawLink = function () {
      if (!$("#rl", ov)) return;
      $("#rl", ov).textContent = link ? (link.kind === "task" ? "✅ " : "🎫 ") + link.title : tr("— ללא —");
      $("#rlx", ov).style.display = link ? "" : "none";
    };
    drawLink();
    // 🎤 topics by voice: each dictation adds its topics (several at once with a comma / "פסיק" / "וגם")
    if ($("#rtpv", ov)) $("#rtpv", ov).onclick = function (e) {
      e.preventDefault(); e.stopPropagation();
      S.listen(function (text) { var a = topicsOf(text); if (!a.length) return; var b = $("#rtp", ov); if (b) b.value = (b.value.trim() ? b.value.replace(/\s+$/, "") + "\n" : "") + a.join("\n"); });
    };
    $("#ra", ov).onchange = function () { $("#rmw", ov).style.display = this.value === "wa" ? "" : "none"; if (this.value) $("#rtw", ov).style.display = ""; if (this.value === "wa" && !$("#rm", ov).value) $("#rm", ov).value = $("#rt", ov).value; };
    if ($("#rp", ov)) $("#rp", ov).onpointerdown = $("#rp", ov).onfocus = function () { this._prev = this.value; };
    if ($("#rp", ov)) $("#rp", ov).onchange = function () {
      if (this.value === "pick") {
        var self = this;
        S.pickPlace($("#rc", ov).value.trim(), function (x) {
          if (!x || x.lat == null || (!x.lat && !x.lng)) { drawPlaces(r.place ? r.place.name : ""); return; }
          opts = opts.filter(function (p) { return p.fixed || p.name !== x.name; });
          opts.push({ name: x.name || tr("נקודה במפה"), address: x.address || "", lat: x.lat, lng: x.lng });
          drawPlaces(x.name || tr("נקודה במפה"));
          if (x.r) { var rs = $("#rpr", ov); if (![].some.call(rs.options, function (o) { return +o.value === +x.r; })) rs.insertAdjacentHTML("beforeend", '<option value="' + x.r + '">' + x.r + " " + tr("מ'") + "</option>"); rs.value = String(x.r); }
        });
        // the list goes back to the place it showed, so that "בחירה על מפה…" can be chosen again after a cancelled choice
        self.value = self._prev != null && self._prev !== "pick" && self._prev !== "find" ? self._prev : "";
        return;
      }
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
      var tg = e.target.closest("[data-tg]");
      if (tg) {
        if (tg.dataset.tg === "x") { trig = ""; drawTrig(); return; }
        S.pickTrig($("#rc", ov).value.trim(), $("#rph", ov).value.trim(), function (t) { if (t != null) { trig = t; drawTrig(); } });
        return;
      }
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
      var ph = $("#rph", ov).value.trim();
      var wv = $("#rw", ov).value.trim();
      if (ph !== (r.phone || "") || cv !== (r.client || "") || wv !== (r.who || "")) r.src = ph ? "hand" : "";   // typed by hand: not from the card / contacts
      r.client = cv;
      r.phone = ph;
      r.who = wv;
      // the topics of the call: one per line; a topic already ticked stays ticked
      var was = {}; (r.topics || []).forEach(function (x) { if (x.d) was[x.t] = 1; });
      r.topics = $("#rtp", ov).value.split("\n").map(function (x) { return x.trim(); }).filter(Boolean).slice(0, 40).map(function (x) { return { t: x.slice(0, 200), d: !!was[x] }; });
      r.act = $("#ra", ov).value; r.msg = $("#rm", ov).value.trim();
      r.link = link;
      if (r.act && !r.phone) { alert(tr("להתקשר / לשלוח וואטסאפ – צריך מספר טלפון")); $("#rph", ov).focus(); return; }
      if (!r.heb && window.CAL && CAL.jewish) { var jh = CAL.jewish(t); if (jh) r.heb = jh.label; }
      var dv = $("#rd", ov).value;
      if (dv) { var a = dv.split("-"), hh = ($("#rh", ov).value || "09:00").split(":"); r.when = new Date(+a[0], +a[1] - 1, +a[2], +hh[0] || 0, +hh[1] || 0).getTime(); }
      else r.when = 0;
      r.snooze = 0;
      if ($("#rp", ov)) { var pi = $("#rp", ov).value, po = opts[+pi]; r.place = pi === "" || pi === "find" || !po ? null : { name: po.name, address: po.address || "", lat: po.lat, lng: po.lng, r: +($("#rpr", ov) && $("#rpr", ov).value) || 200, dir: $("#rpd", ov).value === "out" ? "out" : "in" }; }
      r.trig = trig;
      if ($("#rf", ov) && $("#rf", ov).value) { var o = $("#rf", ov).selectedOptions[0]; r.for = o.value; r.forName = o.dataset.n; }
      if (!r.when && !r.place && !r.trig) { if (!confirm(tr("בלי זמן ובלי מקום – התזכורת רק תופיע ברשימה. לשמור?"))) return; }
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
      if (voiceList(text.trim())) return;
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
      // "להתקשר לצחי מהורייזן": the person to call is not the client - the reminder stays the user's own (the default client),
      // and the number to call is that person's. One of the client cards is the client himself, as before.
      if (c.callOpts && c.callOpts.length) {
        pick(c.callOpts, function (h) { if (h && h.card) fromVoice(t, h); else fromVoice(t, c.name ? c : dflt(), h || null); });
        return;
      }
      if (c.call && c.call.name) { fromVoice(t, c.name ? c : dflt(), c.call); return; }
      if (c.name && !c.dflt) fromVoice(strip(c.rest || t), c);
      else fromVoice(t, c.name ? c : null);
    });
  }

  // ------------------------------------------------------------------ a reminder from WhatsApp messages (copied / shared)
  /** The clipboard (WhatsApp: long-press the messages → Copy) → fromChat. */
  function fromClipboard() {
    var go = function (t) { if (t && String(t).trim()) fromChat(t); else note(tr("הלוח ריק – העתק קודם הודעה מוואטסאפ (לחיצה ארוכה ← העתק)")); };
    if (S.clip) { S.clip(go); return; }
    if (navigator.clipboard && navigator.clipboard.readText) { navigator.clipboard.readText().then(go, askPaste); return; }
    askPaste();
  }
  function askPaste() {
    var ov = sheet("<h3>📋 " + tr("הדבק טקסט") + '</h3><textarea id="pt" rows="6" placeholder="' + tr("הדבק כאן את ההודעה מוואטסאפ") + '"></textarea>'
      + '<div class="pm-acts"><button class="pm-btn pri" data-ok="1">' + tr("המשך") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-ok]")) { var t = $("#pt", ov).value; close(ov); if (t.trim()) fromChat(t); }
    };
  }
  function note(t) {
    var ov = sheet('<div class="pm-sub" style="font-size:15px">' + esc(t) + '</div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>");
    ov.onclick = function (e) { if (e.target === ov || e.target.closest("[data-c]")) close(ov); };
  }
  /** WhatsApp text → the reminder: the AI finds what to do and when (else the last message is read on the phone); the text stays in the notes. */
  function fromChat(text) {
    text = String(text || "").trim();
    var shown = text.length > 400 ? text.slice(0, 400) + "…" : text;
    var ov = sheet("<h3>📋 " + tr("תזכורת מהטקסט") + '</h3><div class="pm-sub" style="font-size:15px;white-space:pre-wrap;max-height:30vh;overflow:auto">«' + esc(shown) + '»</div><div class="pm-sub" id="rst" style="margin-top:10px">🤖 ' + tr("מנתח…") + "</div>"
      + '<div class="pm-acts"><button class="pm-btn" data-now="1">⚡ ' + tr("המשך בלי AI") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    var done = false, timer = null, orig = "📋 " + tr("מוואטסאפ:") + "\n" + text;
    var finish = function (pre) {
      if (done) return;
      done = true; if (timer) clearTimeout(timer);
      close(ov); pre.notes = orig; edit(null, pre);
      if (pre.repeat) setTimeout(function () { var x = document.querySelector("#rr"); if (x) x.value = pre.repeat; }, 30);
    };
    var local = function () {
      var lines = text.split("\n").filter(function (l) { return l.trim(); });
      var last = (lines[lines.length - 1] || text).replace(/^\[?\d{1,2}[./]\d{1,2}[./]\d{2,4},?\s*\d{1,2}:\d{2}(?::\d{2})?\]?\s*(?:-\s*)?[^:]{1,40}:\s*/, "").slice(0, 160);
      var when = 0, rest = last;
      if (S.when) { var w = S.when(last); if (w && w.when) { when = w.when; rest = w.rest || last; } }
      finish({ text: rest, when: when });
    };
    ov.onclick = function (e) {
      if (done) return;
      if (e.target.closest("[data-now]")) { local(); return; }
      if (e.target === ov || e.target.closest("[data-c]")) { done = true; if (timer) clearTimeout(timer); close(ov); }
    };
    if (!S.aiRemind) { local(); return; }
    timer = setTimeout(function () { if (done) return; var st = $("#rst", ov); if (st) st.textContent = tr("ה-AI לא ענה בזמן – מנתח בטלפון"); setTimeout(local, 400); }, 15000);
    var d = new Date(), now = d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) + " " + pad(d.getHours()) + ":" + pad(d.getMinutes());
    var ask = text.length > 980 ? "…" + text.slice(-979) : text;   // a long chat: its latest messages
    S.aiRemind({ text: ask, now: now, lang: S.lang || "he" }, function (r) {
      if (done) return;
      if (!r || r.error || !r.text) { var st = $("#rst", ov); if (st) st.textContent = tr("ה-AI לא זמין – מנתח בטלפון"); setTimeout(local, 400); return; }
      var pre = { text: r.text, when: 0, repeat: r.repeat || "" };
      if (r.date) {
        var dt = String(r.date).split("-"), tm = String(r.time || "09:00").split(":");
        var w = new Date(+dt[0], +dt[1] - 1, +dt[2], +tm[0] || 0, +tm[1] || 0).getTime();
        if (!isNaN(w)) pre.when = w;
      }
      if (r.client) {
        var c = null; try { c = S.client ? S.client(r.client) : null; } catch (e) { }
        // several matches (a client card and a phone contact, two clients…): ask which one, never guess
        if (c && c.opts && c.opts.length) {
          done = true; if (timer) clearTimeout(timer); close(ov);
          pick(c.opts, function (h) { done = false; pre.client = h || { name: r.client, phone: "" }; finish(pre); });
          return;
        }
        pre.client = c && c.name && !c.opts && !c.dflt ? c : { name: r.client, phone: "" };
      }
      finish(pre);
    });
  }

  /** Topics said in one breath -> one topic each: split at a comma (also the said word "פסיק"), "וגם", a new line. */
  function topicsOf(text) {
    return String(text || "").split(/\s*(?:[,،;\n]|\sפסיק(?=\s|$)|\sוגם\s|\sנושא (?:הבא|נוסף)\s)\s*/).map(function (x) { return x.trim(); }).filter(Boolean).map(function (x) { return x.slice(0, 200); });
  }
  function fromVoice(t, cl, call) {
    // "להתקשר לצחי מחר בעשר, נושאים: הצעת מחיר, מועד התקנה" -> the topics of the call are taken out of the reminder's text
    var topics = [], tm = /^(.*?)[\s,.]+(?:ה?נושאים(?:\s+לשיחה)?|בנושאים)\s*[:\-]?\s+(.+)$/.exec(String(t));
    if (tm && tm[1].trim()) { t = tm[1].trim(); topics = topicsOf(tm[2]); }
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
    var ac = call && call.phone ? action(t, call.name) : cl && cl.phone && !cl.dflt ? action(t, cl.name) : null;
    // "…לקריאה 12", "קריאה מספר 57", "למשימה להחליף טונר", "לגבי הקריאה של משה" -> linked
    var vl = voiceLink(rest, cl && !cl.dflt ? cl.name : "");
    if (vl) rest = vl.rest || rest;
    edit(null, { text: rest.charAt(0).toUpperCase() + rest.slice(1), when: when, heb: heb, place: pl ? pl.place : null, client: cl, call: call || null, topics: topics, findPlace: said ? said.q : "",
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

  /** Where the reminder's phone came from: 📇 the client card, 📱 the phone's contacts, ✏️ typed by hand. */
  function srcTag(src) {
    return src === "card" ? ' <span class="pm-sub">· 📇 ' + tr("מכרטיס הלקוח") + "</span>"
      : src === "contacts" ? ' <span class="pm-sub">· 📱 ' + tr("מאנשי הקשר בטלפון") + "</span>"
      : src === "hand" ? ' <span class="pm-sub">· ✏️ ' + tr("הוזן ידנית") + "</span>" : "";
  }

  /** Several people match the name: which one? ("none of them" -> null) */
  function pick(opts, then) {
    var ov = sheet("<h3>👤 " + tr("למי הכוונה?") + '</h3><div class="pm-list">' + opts.map(function (o, i) {
      return '<div class="r" data-i="' + i + '"><div class="n"><b>' + esc(o.name) + '</b><div class="pm-sub">' + esc(o.phone || "") + srcTag(o.src) + "</div></div></div>";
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

  // ------------------------------------------------------------------ lists: a shopping list, any named list, a task's checklist – by voice too
  // A list is a reminder with items [{t, d}] (it can still carry a time / place: "כשאגיע לסופר").
  // Voice: "צור רשימת קניות חלב, ביצים ולחם" · "תוסיף סוללות לרשימת הקניות" · "תמחק חלב מרשימת הקניות"
  //        "תוסיף למשימה החלפת שרת לגבות ולהתקין" (the task's checklist) · "תמחק את רשימת הקניות" · "תראה את רשימת הקניות"
  function isList(r) { return !!(r && Object.prototype.toString.call(r.items) === "[object Array]"); }
  function wnorm(w) {
    return String(w || "").toLowerCase().replace(/[.,!?:;"״׳'()]+/g, "")
      .replace(/^ו(?!ו)(?=[א-ת]{2,})/, "").replace(/^ה(?=[א-ת]{2,})/, "").replace(/^the$/, "");
  }
  function lkey(s) {
    return String(s || "").split(/\s+/).map(wnorm).filter(function (w) { return w && !/^(?:רשימת|רשימה|list|of)$/i.test(w); }).join(" ");
  }
  function listName(r) { return r.list != null && r.list !== "" ? r.list : String(r.text || "").replace(/^\s*רשימ(?:ת|ה)\s*/, ""); }
  function listTitle(name) { name = String(name || "").trim(); return name ? tr("רשימת") + " " + name : tr("רשימה"); }
  function openLists() { var me = S.meId || ""; return list.filter(function (r) { return isList(r) && !r.done && (!r.for || r.for === me || r.by === me); }); }
  function newList(name) {
    return { id: uid(), text: listTitle(name), list: String(name || "").trim(), items: [], notes: "", when: 0, heb: "", repeat: "", place: null, done: false,
      by: S.meId || "", byName: S.me || "", for: S.meId || "", forName: S.me || "", created: Date.now(), client: "", phone: "", act: "", msg: "", link: null };
  }

  /** "חלב, ביצים ולחם" / "חלב ביצים ולחם" / "נייר טואלט וסבון כלים" -> the items. */
  function splitItems(text) {
    var t = String(text || "").replace(/[.!?]+$/, "").replace(/\s+(?:בבקשה|please|גם)\s*$/i, "").trim();
    if (!t) return [];
    var AND = /\s+(?:וגם|and|и|ו-)\s+|\s+ו-(?=\S)|\s+(?=ו\d)|\s+(?=ו(?!ו)(?!(?:חצי|רבע)(?:\s|$))[א-ת]{2,})/i;
    var parts = [];
    var COMMA = /\s*(?:(?<!\d)[,،;]|[,،;](?!\d))\s*/;   // "1,5 ליטר" stays one number
    if (COMMA.test(t)) t.split(COMMA).forEach(function (p) { p.split(AND).forEach(function (x) { parts.push(x); }); });
    else {
      parts = t.split(AND);
      // "חלב ביצים ולחם": the items before the last were said without commas – one word each
      // ("2 ליטר חלב ביצים ולחם": a quantity and its unit stay with the next word)
      if (parts.length > 1 && parts.slice(1).every(function (p) { return qtyOf(p).t.split(/\s+/).length === 1; }) && parts[0].trim().split(/\s+/).length > 1)
        parts = qtyGroups(parts[0].trim().split(/\s+/)).concat(parts.slice(1));
    }
    return parts.map(function (p) {
      return p.trim().replace(/^(?:את|גם|also|the|my|some|a|an)\s+/i, "").replace(/^ו(?!ו)(?=[א-ת]{2,})/, "").replace(/^ו-/, "").replace(/^ו(?=\d)/, "").replace(/[.,!?:]+$/, "").trim();
    }).filter(function (p) { return p && !/^(?:את|גם|ו|and)$/i.test(p); });
  }

  // ------------------------------------------------------------------ quantity / unit / weight: "2 ליטר חלב", "חצי קילו גבינה", "עגבניות קילו וחצי"
  var NUMW = { "אחד": 1, "אחת": 1, "שני": 2, "שתי": 2, "שניים": 2, "שתיים": 2, "שלוש": 3, "שלושה": 3, "ארבע": 4, "ארבעה": 4, "חמש": 5, "חמישה": 5,
    "שש": 6, "שישה": 6, "שבע": 7, "שבעה": 7, "שמונה": 8, "תשע": 9, "תשעה": 9, "עשר": 10, "עשרה": 10, "חצי": 0.5, "רבע": 0.25,
    "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10, "half": 0.5,
    "один": 1, "одна": 1, "два": 2, "две": 2, "три": 3, "четыре": 4, "пять": 5, "половина": 0.5, "пол": 0.5 };
  // [said, shown for 1, shown for more]
  var UNITS = [
    [/^(?:קילו|קילוגרם|קילוגרמים|ק"ג|ק״ג|קג|kg|kgs|kilo|kilos|кг|кило)$/i, "ק״ג", "ק״ג"],
    [/^(?:גרם|גרמים|גר|גר'|גר׳|g|gr|gram|grams|г|гр|грамм|граммов)$/i, "גרם", "גרם"],
    [/^(?:ליטר|ליטרים|ל'|ל׳|l|liter|liters|litre|litres|л|литр|литра|литров)$/i, "ליטר", "ליטר"],
    [/^(?:מ"ל|מ״ל|מל|ml|мл)$/i, "מ״ל", "מ״ל"],
    [/^(?:יחידה|יחידות|יח'|יח׳|יח|pcs|pc|pieces|piece|шт|штук|штуки)$/i, "יח׳", "יח׳"],
    [/^(?:חבילה|חבילות|pack|packs|пачка|пачки|пачек)$/i, "חבילה", "חבילות"],
    [/^(?:בקבוק|בקבוקים|bottle|bottles|бутылка|бутылки)$/i, "בקבוק", "בקבוקים"],
    [/^(?:קרטון|קרטונים|carton|cartons)$/i, "קרטון", "קרטונים"],
    [/^(?:שקית|שקיות|bag|bags)$/i, "שקית", "שקיות"],
    [/^(?:קופסה|קופסא|קופסאות|קופסות|box|boxes|can|cans|банка|банки)$/i, "קופסה", "קופסאות"],
    [/^(?:פחית|פחיות)$/i, "פחית", "פחיות"],
    [/^(?:מגש|מגשים|tray|trays)$/i, "מגש", "מגשים"],
    [/^(?:ארגז|ארגזים|crate|crates)$/i, "ארגז", "ארגזים"],
    [/^(?:שישייה|שישיה|שישיות|six-pack)$/i, "שישייה", "שישיות"],
    [/^(?:צרור|צרורות|bunch|bunches)$/i, "צרור", "צרורות"],
    [/^(?:זוג|זוגות|pair|pairs)$/i, "זוג", "זוגות"],
    [/^(?:גליל|גלילים|roll|rolls)$/i, "גליל", "גלילים"],
    [/^(?:מטר|מטרים|מ'|m|meter|meters|metre|metres|метр|метра|метров)$/i, "מטר", "מטר"]];
  var UNIT_LIST = ["", "יח׳", "ק״ג", "גרם", "ליטר", "מ״ל", "חבילה", "בקבוק", "קרטון", "שקית", "קופסה", "פחית", "מגש", "ארגז", "שישייה", "צרור", "זוג", "גליל", "מטר"];

  function numOf(w) {
    w = String(w || "").replace(/^ו(?=[א-ת])/, "");
    if (/^\d+(?:[.,]\d+)?$/.test(w)) return parseFloat(w.replace(",", "."));
    if (/^\d+\/\d+$/.test(w)) { var f = w.split("/"); return +f[1] ? f[0] / f[1] : null; }
    if (/^[x×]\d+$/i.test(w)) return +w.slice(1);
    var k = w.toLowerCase();
    return Object.prototype.hasOwnProperty.call(NUMW, k) ? NUMW[k] : null;
  }
  function unitOf(w) {
    w = String(w || "").replace(/[.,]+$/, "");
    for (var i = 0; i < UNITS.length; i++) if (UNITS[i][0].test(w)) return UNITS[i];
    return null;
  }
  function fmtNum(n) {
    var i = Math.floor(n), f = Math.round((n - i) * 100) / 100;
    var fr = f === 0.5 ? "½" : f === 0.25 ? "¼" : f === 0.75 ? "¾" : "";
    if (fr) return (i ? i : "") + fr;
    return String(Math.round(n * 100) / 100);
  }
  function fmtQty(n, u) {
    if (!u) return fmtNum(n);
    var shown = n === 1 || n < 1 ? u[1] : u[2];
    return fmtNum(n) + " " + shown;
  }
  /** Reads a quantity at the start ("2 ליטר חלב", "קילו עגבניות", "שלושה לחמים") or the end ("עגבניות 2 קילו", "חלב x3"). */
  function qtyAt(w) {
    var n = numOf(w[0]), u = null, k = 0;
    if (n != null) { k = 1; u = unitOf(w[1]); if (u) k = 2; }
    else { u = unitOf(w[0]); if (u) { n = 1; k = 1; } }
    if (!k) return null;
    if (w[k] && /^ו?(?:חצי|רבע)$/.test(w[k]) && u) { n += numOf(w[k]); k++; }          // "קילו וחצי"
    if (w[k] && /^(?:של|of|את)$/i.test(w[k])) k++;                                     // "קילו של עגבניות"
    return { n: n, u: u, k: k };
  }
  function qtyOf(text) {
    var t = String(text || "").trim(), w = t.split(/\s+/).filter(Boolean);
    if (w.length < 2) return { t: t, q: "" };
    var a = qtyAt(w);
    if (a && a.k < w.length && (a.u || a.n !== 1 || numOf(w[0]) != null)) return { t: w.slice(a.k).join(" "), q: fmtQty(a.n, a.u) };
    // at the end: "...2 קילו", "...קילו וחצי", "...x3"
    for (var s = Math.max(1, w.length - 3); s < w.length; s++) {
      var b = qtyAt(w.slice(s));
      if (b && s + b.k === w.length && (b.u || numOf(w[s]) != null)) return { t: w.slice(0, s).join(" "), q: fmtQty(b.n, b.u) };
    }
    return { t: t, q: "" };
  }
  /** "2 ליטר חלב ביצים" said without commas -> ["2 ליטר חלב", "ביצים"]. */
  function qtyGroups(words) {
    var out = [];
    for (var i = 0; i < words.length;) {
      var a = qtyAt(words.slice(i));
      var k = a && i + a.k < words.length ? a.k + 1 : 1;
      out.push(words.slice(i, i + k).join(" "));
      i += k;
    }
    return out;
  }
  /** "2 ליטר" -> {n: 2, u: "ליטר"} for the editor. */
  function qtySplit(q) {
    var m = /^\s*(\d*)([½¼¾]?)(?:\.(\d+))?\s*(.*)$/.exec(String(q || ""));
    if (!m || (!m[1] && !m[2])) return { n: "", u: "" };
    var n = (m[1] ? +m[1] : 0) + ({ "½": 0.5, "¼": 0.25, "¾": 0.75 }[m[2]] || 0) + (m[3] ? +("0." + m[3]) : 0);
    var u = unitOf(m[4].trim());
    return { n: n, u: u ? u[1] : m[4].trim() };
  }

  /** The item a spoken word means: same words first, then one containing the other. */
  function findItem(items, q) {
    var k = lkey(q);
    if (!k) return -1;
    for (var i = 0; i < items.length; i++) if (lkey(items[i].t) === k) return i;
    for (i = 0; i < items.length; i++) { var x = lkey(items[i].t); if (x.indexOf(k) >= 0 || k.indexOf(x) >= 0) return i; }
    return -1;
  }

  var V_NEW = /^(?:תיצור|תיצרי|תצור|צור|צרי|ליצור|לייצר|תייצר|תפתח|תפתחי|פתח|פתחי|לפתוח|תכין|הכן|להכין|תעשה|create|make|start|new|open|создай|создать|сделай|открой|начни|заведи)$/i;
  var V_ADD = /^(?:תוסיף|תוסיפי|הוסף|הוסיפי|להוסיף|תכניס|הכנס|להכניס|תרשום|תרשמי|רשום|לרשום|תשים|שים|לשים|add|put|добавь|добавить|запиши|внеси|положи)$/i;
  var V_DEL = /^(?:תמחק|תמחקי|מחק|מחקי|למחוק|תוריד|הורד|להוריד|תסיר|הסר|להסיר|תוציא|הוצא|להוציא|remove|delete|erase|удали|удалить|убери|убрать|вычеркни)$/i;
  var V_SHOW = /^(?:תראה|תראי|הראה|הראי|תציג|תציגי|הצג|הציגי|להציג|תקריא|תקריאי|show|read|покажи|показать|прочитай)$/i;
  var LIST_W = /^(?:ל|מ|אל|ב|של|ו)?(?:ה)?(?:רשימת|רשימה|list|список|списка|списке|списку|списком)$/i;
  var LISTS_W = /^(?:ל|מ|אל|ב|של|ו)?(?:ה)?(?:רשימות|lists|списки|списков)$/i;   // "תפתח את הרשימות" -> the lists tab
  var ME_W = /^(?:לי|לנו|me|us|мне|нам)$/i;
  var TASK_W = /^(?:ל|מ|אל|ב|של)?(?:ה)?(?:משימה|משימת|task|задача|задачу|задачи|задаче)$/i;
  var LINKW = /^(?:של|for|of|to|משימות|מטלות|tasks|to-?do|todo|для|к|задач)$/i;
  var PREP = /^(?:to|from|on|in|into|onto|в|во|из|на|с|со|ל|מ)$/i;
  var NAME_END = /^(?:עם|ובה|ובתוכה|שבה|with|containing)$/i;

  /** A list command said in a voice reminder -> {op, items, list | name | task | taskQuery} or null. */
  function listCmd(said) {
    if (/^\s*(?:תזכיר|תזכירי|להזכיר|remind|напомни)/i.test(said)) return null;   // "תזכיר לי להוסיף…" is a reminder
    var w = String(said).replace(/[.!?]+$/, "").trim().split(/\s+/).filter(Boolean);
    if (!w.length) return null;
    var vi = -1, op = "", i, j;
    for (i = 0; i < Math.min(3, w.length); i++) {
      var x = w[i].replace(/[,:]+$/, "");
      op = V_NEW.test(x) ? "new" : V_ADD.test(x) ? "add" : V_DEL.test(x) ? "del" : V_SHOW.test(x) ? "show" : "";
      if (op) { vi = i; break; }
    }
    var li = -1, ti = -1;
    // "תפתח לי את הרשימות" / "הרשימות שלי": all the lists (only when no list / task is named after it)
    for (j = vi + 1; j < w.length; j++) if (LISTS_W.test(w[j].replace(/[,:]+$/, ""))) {
      if ((vi >= 0 || j === 0) && !matchList(w.slice(j + 1)) && w.slice(j + 1).every(function (z) { return ME_W.test(z) || /^(?:שלי|שלנו|כל|all|my|the|open|פתוחות)$/i.test(z); })) return { op: "all" };
      break;
    }
    for (j = vi + 1; j < w.length; j++) {
      var y = w[j].replace(/[,:]+$/, "");
      if (li < 0 && LIST_W.test(y)) li = j;
      if (ti < 0 && TASK_W.test(y)) ti = j;
    }
    if (vi < 0) { if (li === 0) { op = "new"; vi = -1; } else return null; }   // "רשימת קניות חלב ביצים"
    // a task's checklist: "למשימה X", "לרשימה של המשימה X", "לרשימת המשימה X"
    var useTask = ti >= 0 && (op === "add" || op === "del" || li >= 0) && (li < 0 || (ti > li && w.slice(li + 1, ti).every(function (z) { return LINKW.test(z); })));
    if (!useTask && li < 0) return null;
    var mi = useTask ? ti : li, start = useTask && li >= 0 && li < ti ? li : mi;
    var before = w.slice(vi + 1, start).filter(function (z) { return !/^(?:את|the)$/i.test(z) && !ME_W.test(z); });
    var after = w.slice(mi + 1);
    if (!useTask && /^list$/i.test(w[li])) {   // "add milk to the shopping list": the name is before "list"
      var pi = -1;
      for (j = li - 1; j > vi; j--) if (PREP.test(w[j])) { pi = j; break; }
      var pre0 = pi >= 0 ? w.slice(pi + 1, li) : w.slice(vi + 1, li);
      before = pi >= 0 ? w.slice(vi + 1, pi) : [];
      after = pre0.filter(function (z) { return !/^(?:the|my|a|an|our)$/i.test(z); }).concat(after);
    }
    while (before.length && PREP.test(before[before.length - 1])) before = before.slice(0, -1);   // "добавь молоко в список"
    if (useTask) {
      var mt = matchTask(after);
      return { op: op === "new" || op === "show" ? "add" : op, task: mt ? mt.task : null, taskQuery: after.join(" "),
        items: splitItems((before.length ? before : mt ? mt.rest : []).join(" ")) };
    }
    // the list's name: an existing list said, or the new name ("בשם …", "של …", one word)
    var named = false;
    while (after.length && /^(?:חדשה|חדש|new|בשם|שנקראת|שתיקרא|שנקרא|called|named|של|for|of)$/i.test(after[0])) { if (!/^(?:חדשה|חדש|new)$/i.test(after[0])) named = true; after = after.slice(1); }
    var ml = matchList(after);
    // "צור רשימת קניות לשבת": a new name that starts like an existing list
    if (ml && op === "new" && !before.length && ml.rest.length && ml.rest.every(function (z) { return /^ל[א-ת]{3,}$/.test(z); })) ml = null;
    if (ml) return { op: op, list: ml.r, name: ml.name, items: splitItems((before.length ? before : ml.rest).join(" ")) };
    var name = [], rest = [];
    var cut = -1;
    for (j = 0; j < after.length; j++) { if (NAME_END.test(after[j])) { cut = j; break; } if (/:$/.test(after[j])) { cut = j + 1; break; } }
    if (cut >= 0) { name = after.slice(0, cut); rest = after.slice(cut).filter(function (z, k) { return !(k === 0 && NAME_END.test(z)); }); }
    else if (before.length || named || op === "show") name = after;
    else {
      var n = 1;
      while (n < after.length && /^(?:ל[א-ת]{3,}|של|for|для)$/i.test(after[n])) n++;
      if (n > 1 && after.length - n === 1 && !/[,،;]/.test(after.join(" "))) n = after.length;   // "…לפרויקט מצר"
      name = after.slice(0, n); rest = after.slice(n);
    }
    name = name.join(" ").replace(/:$/, "").trim();
    // "תוסיף חלב לרשימה" with one open list -> that list
    if (!name) { var ls = openLists(); if (ls.length === 1 && op !== "new") return { op: op, list: ls[0], name: listName(ls[0]), items: splitItems((before.length ? before : rest).join(" ")) }; }
    return { op: op, list: null, name: name, items: splitItems((before.length ? before : rest).join(" ")), any: !name };
  }

  function matchList(a) {
    var ls = openLists();
    if (!ls.length || !a.length) return null;
    for (var k = Math.min(4, a.length); k >= 1; k--) {
      var key = lkey(a.slice(0, k).join(" "));
      if (!key) continue;
      var hit = ls.filter(function (r) { return lkey(listName(r)) === key; })[0];
      if (hit) return { r: hit, name: listName(hit), rest: a.slice(k) };
    }
    return null;
  }

  /** The open task named by the words that follow "משימה" (the longest run that fits a title); the rest are items. */
  function matchTask(a) {
    var all = []; try { all = S.links ? S.links("task") || [] : []; } catch (e) { }
    for (var k = Math.min(8, a.length); k >= 1; k--) {
      var ws = a.slice(0, k).map(wnorm).filter(function (x) { return x.length > 1; });
      if (!ws.length) continue;
      var c = all.filter(function (x) {
        var tl = " " + String(x.title || "").split(/\s+/).map(wnorm).join(" ") + " ";
        return ws.every(function (q) { return tl.indexOf(" " + q) >= 0; });
      }).sort(function (p, q) { return String(p.title).length - String(q.title).length; });
      if (c.length) return { task: c[0], rest: a.slice(k) };
    }
    return null;
  }

  /** Run a voice list command (true = it was one). */
  function voiceList(said) {
    var rm = /(?:^|\s)(?:מתכון|מתכונים|recipe)\s+(?:ל|של\s+|for\s+)?(.+)$/i.exec(String(said || ""));
    if (rm && !/^\s*(?:תזכיר|תזכירי|להזכיר|remind)/i.test(said)) { tab = "lists"; if (root) draw(); recipeSearch(rm[1]); return true; }
    var c = listCmd(said);
    if (!c) return false;
    if (c.op === "all") { tab = "lists"; if (root) draw(); if (!openLists().length && !list.some(isList)) openList(newList(""), {}, true); return true; }
    if (c.task !== undefined) {
      var go = function (t) {
        if (!t) return;
        var link = { kind: "task", lid: t.lid || "", cid: t.cid || "", title: t.title, client: t.client || "" };
        if (!S.taskItems) { alert(tr("רשימה בתוך משימה – פותחים את המשימה ומוסיפים שם.")); return; }
        taskList(link, c.op === "del" ? { del: c.items } : { add: c.items });
      };
      if (c.task) go(c.task); else pickLink("task", go);
      return true;
    }
    var pre = c.op === "del" ? { del: c.items } : { add: c.items };
    if (c.list) {
      if (c.op === "del" && !c.items.length) {
        if (confirm(tr("למחוק את") + " " + c.list.text + "?")) { S.remove(c.list.id); list = list.filter(function (y) { return y.id !== c.list.id; }); draw(); }
        return true;
      }
      openList(c.list, pre);
      return true;
    }
    if (c.any && openLists().length) { pickList(function (r) { openList(r || newList(""), pre); }); return true; }
    if (c.op === "del") { alert("⚠️ " + tr("לא נמצאה רשימה בשם") + " \"" + c.name + "\""); return true; }
    openList(newList(c.name), pre, true);
    return true;
  }

  // ------------------------------------------------------------------ a list attached to a project / task / ticket
  var LINK_ICON = { project: "📊", task: "✅", ticket: "🎫" };
  /** Same project / task / ticket (by any of its ids: cloud doc, phone id, project id). */
  function sameLink(a, b) {
    if (!a || !b || a.kind !== b.kind) return false;
    var ka = [a.id, a.lid, a.cid].filter(Boolean), kb = [b.id, b.lid, b.cid].filter(Boolean);
    return ka.some(function (x) { return kb.indexOf(x) >= 0; });
  }
  function listsFor(link) { return list.filter(function (r) { return isList(r) && !r.deleted && sameLink(r.link, link); }); }
  function linkChip(l) { return l && l.title ? (LINK_ICON[l.kind] || "🔗") + " " + esc(l.title) : ""; }
  /** From a project / task / ticket screen: its lists (choose) or a new one already attached. */
  function listFor(link) {
    var ls = listsFor(link).filter(function (r) { return !r.done; });
    var fresh = function () { var r = newList(""); r.link = link; if (link.client) r.client = link.client; openList(r, {}, true); };
    if (!ls.length) { fresh(); return; }
    var ov = sheet("<h3>📝 " + tr("רשימות של") + " " + esc(link.title || "") + '</h3><div class="pm-list">' + ls.map(function (r, i) {
      return '<div class="r" data-i="' + i + '"><div class="n"><b>' + esc(r.text) + '</b><div class="pm-sub">☑️ ' + r.items.filter(function (x) { return x.d; }).length + "/" + r.items.length + "</div></div></div>";
    }).join("") + '</div><div class="pm-acts"><button class="pm-btn pri" data-i="-1">＋ ' + tr("רשימה חדשה") + "</button></div>");
    ov.onclick = function (e) {
      var x = e.target.closest("[data-i]");
      if (!x) { if (e.target === ov) close(ov); return; }
      close(ov);
      if (+x.dataset.i >= 0) openList(ls[+x.dataset.i]); else fresh();
    };
  }
  /** Choose what to attach the list to. */
  function chooseLink(cb) {
    var kinds = [["project", "📊 " + tr("פרויקט")], ["task", "✅ " + tr("משימה")], ["ticket", "🎫 " + tr("קריאת שירות")]];
    var ov = sheet("<h3>🔗 " + tr("לצרף את הרשימה ל…") + '</h3><div class="pm-list">' + kinds.map(function (k) {
      return '<div class="r" data-k="' + k[0] + '"><div class="n"><b>' + k[1] + "</b></div></div>"; }).join("")
      + '</div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var k = e.target.closest("[data-k]");
      if (k) { close(ov); pickLink(k.dataset.k, cb); }
    };
  }

  function pickList(then) {
    var ls = openLists();
    var ov = sheet("<h3>📝 " + tr("לאיזו רשימה?") + '</h3><div class="pm-list">' + ls.map(function (r, i) {
      return '<div class="r" data-i="' + i + '"><div class="n"><b>' + esc(r.text) + '</b><div class="pm-sub">' + r.items.length + " " + tr("פריטים") + "</div></div></div>";
    }).join("") + '</div><div class="pm-acts"><button class="pm-btn" data-i="-1">＋ ' + tr("רשימה חדשה") + "</button></div>");
    ov.onclick = function (e) {
      var x = e.target.closest("[data-i]");
      if (!x) { if (e.target === ov) close(ov); return; }
      close(ov);
      then(+x.dataset.i >= 0 ? ls[+x.dataset.i] : null);
    };
  }

  /** A list (a reminder with items): open / edit; pre = {add:[], del:[]} from voice, shown before saving. */
  function openList(r, pre, isNew) {
    var exists = !!byId(r.id);
    listSheet({ icon: "📝", title: exists ? r.text : "＋ " + tr("רשימה חדשה"), name: listName(r), named: true, items: r.items || [], pre: pre || {},
      remindable: true, r: r, link: r.link || null, linkable: !!S.links, recipes: r.recipes || [],
      onSave: function (items, name, link) {
        r.items = items; r.list = name; r.text = listTitle(name);
        if (link !== undefined) { r.link = link; if (link && link.client && !r.client) r.client = link.client; }
        if (!byId(r.id)) list.push(r);
        save(r); draw();
      },
      onDelete: exists ? function () { S.remove(r.id); list = list.filter(function (y) { return y.id !== r.id; }); draw(); } : null });
  }

  /** Opening a saved list: a compact read view (small text, tap an item to tick it); "✏️ add and edit" opens the full editor. */
  function viewList(r) {
    var its = function () { return r.items || []; };
    var ov = sheet('<h3 style="font-size:17px;margin-bottom:4px">📝 ' + esc(r.text) + "</h3>"
      + '<div class="pm-sub" id="vls" style="font-size:12px"></div>'
      + (r.link && r.link.title ? '<div class="pm-sub" style="font-size:12px">' + linkChip(r.link) + "</div>" : "")
      + '<div id="vli" style="max-height:60vh;overflow:auto;margin-top:6px"></div>'
      + '<div class="pm-acts"><button class="pm-btn pri" data-v="edit">✏️ ' + tr("הוספה ועריכה") + '</button><button class="pm-btn" data-v="share">📤 ' + tr("שתף") + '</button><button class="pm-btn" data-v="c">' + tr("סגור") + "</button></div>");
    var paint = function () {
      var a = its(), left = a.filter(function (x) { return !x.d; }).length;
      $("#vls", ov).textContent = "☑️ " + (a.length - left) + "/" + a.length + (r.when ? " · ⏰ " + fmt(r.snooze || r.when) : "") + (r.place && r.place.name ? " · " + placeLabel(r) : "");
      $("#vli", ov).innerHTML = a.length ? a.map(function (x, i) {
        return '<div data-vt="' + i + '" style="display:flex;align-items:center;gap:10px;padding:7px 4px;border-bottom:1px solid var(--pm-l);cursor:pointer;font-size:14px;line-height:1.35">'
          + '<span style="flex:0 0 18px;height:18px;border-radius:50%;border:2px solid ' + (x.d ? "var(--pm-a);background:var(--pm-a)" : "var(--pm-m)") + ';display:inline-flex;align-items:center;justify-content:center;font-size:11px;color:#0D1117">' + (x.d ? "✓" : "") + "</span>"
          + '<span style="flex:1;min-width:0' + (x.d ? ";text-decoration:line-through;color:var(--pm-m)" : "") + '">' + esc(x.t) + "</span>"
          + (x.q ? '<span style="font-size:12px;color:var(--pm-m);white-space:nowrap">' + esc(x.q) + "</span>" : "") + "</div>";
      }).join("") : '<div class="pm-empty" style="padding:14px;font-size:14px">' + tr("הרשימה ריקה") + "</div>";
    };
    paint();
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var t = e.target.closest("[data-vt]");
      if (t) { var it = its()[+t.dataset.vt]; if (it) { it.d = !it.d; save(r); paint(); draw(); } return; }
      var b = e.target.closest("[data-v]");
      if (!b) return;
      var a = b.dataset.v;
      if (a === "c") close(ov);
      else if (a === "edit") { close(ov); openList(r); }
      else if (a === "share") {
        var txt = r.text + "\n" + its().map(function (x) { return (x.d ? "☑ " : "☐ ") + x.t + (x.q ? " – " + x.q : ""); }).join("\n");
        if (S.share) S.share(txt); else if (navigator.share) navigator.share({ text: txt }).catch(function () { }); else window.open("https://wa.me/?text=" + encodeURIComponent(txt), "_blank");
      }
    };
  }

  /** A task's checklist (Android: the task's "to-do" items; web: the task's items). */
  function taskList(link, pre) {
    var items = null;
    try { items = S.taskItems(link); } catch (e) { }
    if (!items) { alert("⚠️ " + tr("המשימה לא נמצאה")); return; }
    listSheet({ icon: "✅", title: link.title, items: items, pre: pre || {},
      onSave: function (its) { try { S.setTaskItems(link, its); } catch (e) { } },
      open: S.openLink ? function () { S.openLink(link); } : null });
  }

  /** One item: its name, amount (− / +) and unit / weight. */
  function qtyEdit(it, done) {
    var cur = qtySplit(it.q);
    var units = UNIT_LIST.slice();
    if (cur.u && units.indexOf(cur.u) < 0) units.push(cur.u);
    var ov = sheet("<h3>📝 " + esc(it.t) + "</h3>"
      + "<label>" + tr("פריט") + '</label><input id="qt" value="' + esc(it.t) + '">'
      + "<label>" + tr("כמות") + '</label><div class="pm-bar" style="margin:0"><button class="pm-btn" data-q="-" style="min-width:44px">−</button>'
      + '<input id="qn" type="text" inputmode="decimal" value="' + esc(cur.n === "" ? "" : String(cur.n)) + '" placeholder="—" style="flex:1;min-width:0;text-align:center">'
      + '<button class="pm-btn" data-q="+" style="min-width:44px">＋</button></div>'
      + "<label>" + tr("יחידה / משקל") + '</label><select id="qu">' + units.map(function (u) { return '<option value="' + esc(u) + '"' + (u === cur.u ? " selected" : "") + ">" + (u ? esc(tr(u)) : "—") + "</option>"; }).join("") + "</select>"
      + '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap">' + ["½ ק״ג", "1 ק״ג", "2 ק״ג", "100 גרם", "250 גרם", "500 גרם", "1 ליטר", "2 יח׳", "6 יח׳"].map(function (x) {
        return '<button class="pm-btn" data-qq="' + esc(x) + '" style="padding:4px 9px;font-size:13px">' + esc(x) + "</button>"; }).join("") + "</div>"
      + '<div class="pm-acts"><button class="pm-btn pri" data-q="ok">' + tr("אישור") + '</button><button class="pm-btn" data-q="clr">' + tr("בלי כמות") + '</button><button class="pm-btn" data-q="c">' + tr("ביטול") + "</button></div>");
    var num = function () { var v = parseFloat(String($("#qn", ov).value).replace(",", ".")); return isNaN(v) ? 0 : v; };
    var step = function () { var u = $("#qu", ov).value; return u === "גרם" || u === "מ״ל" ? 100 : u === "ק״ג" || u === "ליטר" ? 0.5 : 1; };
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var qq = e.target.closest("[data-qq]");
      if (qq) { var sp = qtySplit(qq.dataset.qq); $("#qn", ov).value = sp.n; $("#qu", ov).value = sp.u; return; }
      var b = e.target.closest("[data-q]");
      if (!b) return;
      var a = b.dataset.q;
      if (a === "+") $("#qn", ov).value = Math.round((num() + step()) * 100) / 100;
      else if (a === "-") $("#qn", ov).value = Math.max(0, Math.round((num() - step()) * 100) / 100) || "";
      else if (a === "c") close(ov);
      else if (a === "clr") { delete it.q; close(ov); done(); }
      else if (a === "ok") {
        var t = $("#qt", ov).value.trim(); if (t) it.t = t;
        var n = num(), u = $("#qu", ov).value, uu = unitOf(u);
        if (n > 0) it.q = uu ? fmtQty(n, uu) : fmtNum(n) + (u ? " " + u : "");
        else if (u) it.q = fmtQty(1, uu || [null, u, u]);
        else delete it.q;
        close(ov); done();
      }
    };
  }

  function listSheet(cfg) {
    var items = (cfg.items || []).map(function (x) { var o = { t: String(x.t || ""), d: !!x.d }; if (x.q) o.q = String(x.q); return o; });
    var missing = [];
    var addAll = function (arr) {
      arr.forEach(function (raw) {
        var p = qtyOf(raw), t = p.t;
        var i = findItem(items, t);
        if (i >= 0 && lkey(items[i].t) === lkey(t)) { items[i].d = false; items[i].x = false; items[i].n = true; if (p.q) items[i].q = p.q; }   // already there (maybe ticked): back on the list
        else { var o = { t: t, d: false, n: true }; if (p.q) o.q = p.q; items.push(o); }
      });
    };
    (cfg.pre.del || []).forEach(function (q) { var i = findItem(items, qtyOf(q).t); if (i >= 0) items[i].x = true; else missing.push(q); });
    addAll(cfg.pre.add || []);
    var ov = sheet("<h3>" + cfg.icon + " " + esc(cfg.title) + "</h3>"
      + (cfg.named ? "<label>" + tr("שם הרשימה") + '</label><input id="lnm" value="' + esc(cfg.name || "") + '" placeholder="' + tr("למשל: קניות") + '">' : "")
      + (cfg.linkable ? '<div class="pm-bar" style="margin:6px 0 0;flex-wrap:wrap" id="llk"></div>' : "")
      + '<div class="pm-sub" id="lmsg"' + (missing.length ? ' style="color:var(--pm-r)"' : "") + ">" + (missing.length ? "⚠️ " + tr("לא נמצא ברשימה: ") + esc(missing.join(", ")) : "") + "</div>"
      + '<div class="pm-list" id="lit" style="max-height:48vh;overflow:auto"></div>'
      + '<div class="pm-bar" style="margin:6px 0 0"><input id="lad" placeholder="' + tr("פריט חדש, למשל: 2 ליטר חלב, קילו עגבניות") + '" style="flex:1;min-width:0">'
      + '<button class="pm-btn pri" data-l="add">＋</button>' + (S.listen ? '<button class="pm-btn" data-l="mic">🎤</button>' : "") + "</div>"
      + ((cfg.recipes || []).length ? '<div class="pm-bar" style="margin:6px 0 0;flex-wrap:wrap">' + cfg.recipes.map(function (x, i) {
          return '<button class="pm-btn" data-l="rcp" data-rci="' + i + '" style="padding:5px 9px;font-size:13px">📖 ' + esc(x.n) + "</button>"; }).join("") + "</div>" : "")
      + '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap"><button class="pm-btn" data-l="clr" style="padding:5px 9px;font-size:13px">🧹 ' + tr("הסר שסומנו") + "</button>"
      + '<button class="pm-btn" data-l="share" style="padding:5px 9px;font-size:13px">📤 ' + tr("שתף") + "</button>"
      + (cfg.remindable ? '<button class="pm-btn" data-l="rem" style="padding:5px 9px;font-size:13px">⏰ ' + tr("זמן / מקום") + "</button>" : "")
      + (cfg.open ? '<button class="pm-btn" data-l="open" style="padding:5px 9px;font-size:13px">✅ ' + tr("פתח משימה") + "</button>" : "")
      + (cfg.onDelete ? '<button class="pm-btn dang" data-l="del" style="padding:5px 9px;font-size:13px">🗑</button>' : "") + "</div>"
      + '<div class="pm-sub" style="font-size:11px;margin-top:6px">💾 ' + tr("כל שינוי נשמר מיד") + "</div>"
      + '<div class="pm-acts"><button class="pm-btn pri" data-l="save">✓ ' + tr("סיום") + '</button><button class="pm-btn" data-l="c">' + tr("סגור") + "</button></div>");
    var drawItems = function () {
      $("#lit", ov).innerHTML = items.length ? items.map(function (x, i) {
        return '<div class="r" style="cursor:default' + (x.n ? ";border-color:var(--pm-a)" : "") + '"><div class="pm-chk' + (x.d ? " on" : "") + '" data-k="' + i + '" style="cursor:pointer">' + (x.d ? "✓" : "") + "</div>"
          + '<div class="n" data-e="' + i + '" style="cursor:pointer"><b style="white-space:normal' + (x.d || x.x ? ";text-decoration:line-through;color:var(--pm-m)" : "") + '">' + esc(x.t) + "</b>"
          + (x.q ? ' <span style="display:inline-block;margin-inline-start:6px;padding:1px 8px;border-radius:10px;background:var(--pm-s2,rgba(127,127,127,.18));font-size:13px;white-space:nowrap">' + esc(x.q) + "</span>" : ' <span class="pm-sub" style="display:inline;opacity:.55">＋ ' + tr("כמות") + "</span>")
          + (x.n ? '<div class="pm-sub" style="color:var(--pm-a)">＋ ' + tr("חדש") + "</div>" : x.x ? '<div class="pm-sub" style="color:var(--pm-r)">🗑 ' + tr("נמחק – ↩ להחזרה") + "</div>" : "") + "</div>"
          + '<button class="pm-btn" data-x="' + i + '" style="padding:4px 9px">' + (x.x ? "↩" : "✕") + "</button></div>";
      }).join("") : '<div class="pm-empty" style="padding:16px">' + tr("הרשימה ריקה – מוסיפים למטה, או בקול.") + "</div>";
    };
    drawItems();
    var link = cfg.link || null;
    var drawLink = function () {
      var el = $("#llk", ov);
      if (!el) return;
      el.innerHTML = link && link.title
        ? '<button class="pm-btn" data-l="lko" style="padding:5px 9px;font-size:13px;flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">🔗 ' + linkChip(link) + " ›</button>"
          + '<button class="pm-btn" data-l="lkc" style="padding:5px 9px;font-size:13px">✏️</button><button class="pm-btn" data-l="lkx" style="padding:5px 9px;font-size:13px">✕</button>'
        : '<button class="pm-btn" data-l="lkc" style="padding:5px 9px;font-size:13px">🔗 ' + tr("צרף לפרויקט / משימה / קריאה") + "</button>";
    };
    drawLink();
    var addTyped = function () {
      var v = $("#lad", ov).value.trim();
      if (!v) return;
      addAll(splitItems(v).length ? splitItems(v) : [v]);
      $("#lad", ov).value = ""; drawItems(); auto(); $("#lad", ov).focus();
    };
    $("#lad", ov).onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); addTyped(); } };
    var clean = function () { return items.filter(function (x) { return !x.x; }).map(function (x) { var o = { t: x.t, d: !!x.d }; if (x.q) o.q = x.q; return o; }); };
    var name = function () { return cfg.named ? $("#lnm", ov).value.trim() : ""; };
    var commit = function () { cfg.onSave(clean(), name(), cfg.linkable ? link : undefined); };
    // every change is saved at once: closing the list never loses an item
    var auto = function () { if (cfg.named && !name() && !clean().length) return; commit(); };
    if (cfg.named) { var nt = null; $("#lnm", ov).oninput = function () { clearTimeout(nt); nt = setTimeout(auto, 600); }; }
    ov.onclick = function (e) {
      if (e.target === ov) { auto(); close(ov); return; }
      var k = e.target.closest("[data-k]");
      if (k) { var it = items[+k.dataset.k]; it.d = !it.d; drawItems(); auto(); return; }
      var en = e.target.closest("[data-e]");
      if (en) { qtyEdit(items[+en.dataset.e], function () { drawItems(); auto(); }); return; }
      var xb = e.target.closest("[data-x]");
      if (xb) { var y = items[+xb.dataset.x]; if (y.n) items.splice(+xb.dataset.x, 1); else y.x = !y.x; drawItems(); auto(); return; }
      var b = e.target.closest("[data-l]");
      if (!b) return;
      var a = b.dataset.l;
      if (a === "c") { auto(); close(ov); }
      else if (a === "add") addTyped();
      else if (a === "rcp") recipeView(cfg.recipes[+b.dataset.rci]);
      else if (a === "lkc") chooseLink(function (l) { link = l; drawLink(); auto(); });
      else if (a === "lkx") { link = null; drawLink(); auto(); }
      else if (a === "lko") { if (S.openLink) { commit(); close(ov); S.openLink(link); } }
      else if (a === "mic") S.listen(function (t) {
        if (!t) return;
        // "תמחק חלב" inside the list removes; anything else is added
        var m = /^\s*(\S+)\s+(.+)$/.exec(t);
        if (m && V_DEL.test(m[1])) splitItems(m[2]).forEach(function (q) { var i = findItem(items, qtyOf(q).t); if (i >= 0) items[i].x = true; });
        else addAll(splitItems(m && V_ADD.test(m[1]) ? m[2] : t));
        drawItems(); auto();
      });
      else if (a === "clr") { items.forEach(function (x) { if (x.d) x.x = true; }); drawItems(); auto(); }
      else if (a === "share") {
        var txt = (cfg.named ? listTitle(name()) : cfg.title) + "\n" + clean().map(function (x) { return (x.d ? "☑ " : "☐ ") + x.t + (x.q ? " – " + x.q : ""); }).join("\n");
        if (S.share) S.share(txt); else if (navigator.share) navigator.share({ text: txt }).catch(function () { }); else window.open("https://wa.me/?text=" + encodeURIComponent(txt), "_blank");
      }
      else if (a === "open") { commit(); close(ov); cfg.open(); }
      else if (a === "rem") { commit(); close(ov); edit(cfg.r); }
      else if (a === "del") { if (confirm(tr("למחוק את הרשימה?"))) { close(ov); cfg.onDelete(); } }
      else if (a === "save") {
        if (cfg.named && !name() && !clean().length) { $("#lnm", ov).focus(); return; }
        commit(); close(ov);
      }
    };
  }

  var lq = "";   // the lists tab search (lists, and recipes for a shopping list)
  function listsView(body) {
    var me = S.meId || "";
    var ls = list.filter(function (r) { return isList(r) && (!r.for || r.for === me || r.by === me); });
    var row = function (r) {
      var its = r.items || [], left = its.filter(function (x) { return !x.d; });
      return '<div class="pm-list"><div class="r" data-l="' + esc(r.id) + '"><div class="pm-chk" style="border:0;font-size:20px">' + (r.recipes && r.recipes.length ? "🍲" : "📝") + '</div><div class="n"><b' + (r.done ? ' style="text-decoration:line-through;color:var(--pm-m)"' : "") + ">" + esc(r.text) + '</b><div class="pm-sub">'
        + "☑️ " + (its.length - left.length) + "/" + its.length + (left.length ? " · " + esc(left.slice(0, 4).map(function (x) { return x.t + (x.q ? " " + x.q : ""); }).join(", ")) + (left.length > 4 ? "…" : "") : "")
        + (r.when ? " · ⏰ " + fmt(r.snooze || r.when) : "") + (r.place && r.place.name ? " · " + esc(placeLabel(r)) : "") + (r.trig ? " · ⚡ " + esc(trigText(r.trig)) : "") + (r.link && r.link.title ? " · " + linkChip(r.link) : "") + "</div></div></div></div>";
    };
    var h = '<div class="pm-bar" style="margin:6px 0"><span class="pm-sub" style="flex:1">' + tr("קניות, ציוד, כל רשימה – וגם רשימה בתוך משימה.") + '</span><button class="pm-btn pri" data-nl="1">＋ ' + tr("רשימה") + "</button></div>"
      + '<div class="pm-bar" style="margin:6px 0"><input id="rsq" value="' + esc(lq) + '" placeholder="🔍 ' + tr("חיפוש ברשימות או מתכון (למשל: מרק עוף)") + '" style="flex:1;min-width:0;background:var(--pm-s2);color:var(--pm-t);border:1px solid var(--pm-l);border-radius:9px;padding:9px 10px;font-size:15px;font-family:inherit" enterkeyhint="search">'
      + '<button class="pm-btn" data-rc="1">🍲 ' + tr("מתכון") + "</button></div>"
      + '<div id="rsh"></div><div id="rsl"></div>';
    body.innerHTML = h;
    var paint = function () {
      var q = lq.trim().toLowerCase();
      var hit = function (r) { return !q || (r.text + " " + (r.items || []).map(function (x) { return x.t; }).join(" ")).toLowerCase().indexOf(q) >= 0; };
      var open = ls.filter(function (r) { return !r.done && hit(r); }).sort(function (a, b) { return (b.updated || 0) - (a.updated || 0); });
      var doneL = ls.filter(function (r) { return r.done && hit(r); });
      var o = "";
      if (!open.length && !q) o += '<div class="pm-empty">📝<br>' + tr("אין רשימות עדיין.") + "<br>" + tr("אפשר בקול: \"צור רשימת קניות חלב, ביצים ולחם\", \"תוסיף סוללות לרשימת הקניות\", \"מתכון למרק עוף\".") + "</div>";
      o += open.map(row).join("");
      if (doneL.length) o += '<div class="pm-sub" style="margin:12px 2px 4px"><a href="#" data-sd="1">' + (showDone || q ? tr("הסתר שבוצעו") : tr("הצג שבוצעו") + " (" + doneL.length + ")") + "</a></div>" + (showDone || q ? doneL.map(row).join("") : "");
      $("#rsl", body).innerHTML = o;
      // recipes for what was typed: shown above the lists
      var rs = q.length >= 2 ? findRecipes(q) : [], full = rs.filter(function (x) { return x.full; });
      var show = (full.length ? full : rs).slice(0, 3);
      $("#rsh", body).innerHTML = show.length || (q && !open.length && !doneL.length)
        ? '<div class="pm-sub" style="margin:4px 2px">🍲 ' + tr("מתכונים") + "</div>" + show.map(function (x) {
            return '<div class="pm-list"><div class="r" data-rp="' + RECIPES_L().indexOf(x.rec) + '"><div class="pm-chk" style="border:0;font-size:20px">🍲</div><div class="n"><b>' + esc(x.rec.n) + '</b><div class="pm-sub">'
              + esc([x.rec.s, x.rec.m, x.rec.i.length + " " + tr("מצרכים")].filter(Boolean).join(" · ")) + "</div></div></div></div>";
          }).join("") + '<div class="pm-bar" style="margin:2px 0 8px"><button class="pm-btn" data-rc="1" style="padding:5px 9px;font-size:13px">🔍 ' + tr("עוד מתכונים ל") + "\"" + esc(lq.trim()) + "\"</button></div>"
        : "";
    };
    paint();
    var inp = $("#rsq", body);
    inp.oninput = function () { lq = inp.value; paint(); };
    inp.onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); if (lq.trim()) recipeSearch(lq); } };
    body.onclick = function (e) {
      if (e.target.closest("[data-sd]")) { e.preventDefault(); showDone = !showDone; paint(); return; }
      if (e.target.closest("[data-nl]")) { openList(newList(""), {}, true); return; }
      if (e.target.closest("[data-rc]")) { if (lq.trim()) recipeSearch(lq); else { inp.focus(); inp.placeholder = "🍲 " + tr("כתוב איזה מתכון לחפש, למשל: מרק עוף"); } return; }
      var rp = e.target.closest("[data-rp]");
      if (rp) { var rec = RECIPES_L()[+rp.dataset.rp]; if (rec) recipeSheet(rec); return; }
      var x = e.target.closest("[data-l]");
      if (x) { var r = byId(x.dataset.l); if (r) { if (r.done) { r.done = false; save(r); } viewList(r); } }
    };
  }

  // ------------------------------------------------------------------ recipes: find one, see it, and make the shopping list
  function RECIPES_L() { return window.RECIPES || []; }
  var R_STOP = /^(?:מתכון|מתכונים|למתכון|את|של|איך|מכינים|להכין|מכין|תמצא|תמצאי|מצא|תחפש|תחפשי|חפש|לחפש|לי|תן|תני|בבקשה|טוב|טעים|הכי|recipe|recipes|for|a|an|the|how|to|make)$/i;
  function rnorm(s) { return String(s || "").toLowerCase().replace(/[׳'"״`.,!?:;()\-–]+/g, " ").replace(/\s+/g, " ").trim(); }
  function recipeWords(q) {
    return rnorm(q).split(" ").filter(function (w) { return w && !R_STOP.test(w); });
  }
  /** Built-in recipes for a query: [{rec, full}] - full = every word found. */
  function findRecipes(q) {
    var ws = recipeWords(q);
    if (!ws.length) return [];
    var out = [];
    RECIPES_L().forEach(function (rec) {
      var hay = " " + rnorm(rec.n + " " + (rec.k || []).join(" ")) + " ";
      var sc = 0;
      ws.forEach(function (w) {
        var bare = w.length > 3 ? w.replace(/^(?:ל|ב|מ|ש|ה|ו|כ)/, "") : w;
        if (hay.indexOf(" " + w) >= 0 || hay.indexOf(" " + bare) >= 0) sc++;
      });
      if (sc) out.push({ rec: rec, sc: sc, full: sc === ws.length, exact: rnorm(rec.n) === ws.join(" ") });
    });
    return out.sort(function (a, b) { return (b.exact - a.exact) || (b.sc - a.sc) || (a.rec.n.length - b.rec.n.length); });
  }

  /** "מרק עוף": one exact recipe opens it; otherwise a choice + AI / web search. */
  function recipeSearch(q) {
    q = String(q || "").trim();
    var rs = findRecipes(q), full = rs.filter(function (x) { return x.full; });
    if (full.length === 1 || (full.length && full[0].exact)) { recipeSheet(full[0].rec); return; }
    var words = recipeWords(q).join(" ") || q;
    var lst = function (arr) {
      return arr.map(function (x) {
        return '<div class="r" data-rp="' + RECIPES_L().indexOf(x.rec) + '"><div class="pm-chk" style="border:0;font-size:20px">🍲</div><div class="n"><b>' + esc(x.rec.n) + '</b><div class="pm-sub">' + esc([x.rec.s, x.rec.m].filter(Boolean).join(" · ")) + "</div></div></div>";
      }).join("");
    };
    var part = rs.filter(function (x) { return !x.full; }).slice(0, 6);
    var ov = sheet("<h3>🍲 " + tr("מתכון:") + " " + esc(words) + "</h3>"
      + (full.length ? '<div class="pm-list">' + lst(full) + "</div>" : '<div class="pm-sub">' + tr("אין מתכון כזה בספר המתכונים של האפליקציה.") + "</div>")
      + (part.length ? '<div class="pm-sub" style="margin:10px 2px 4px">' + tr("אולי:") + '</div><div class="pm-list">' + lst(part) + "</div>" : "")
      + '<div id="rai" class="pm-sub" style="margin:8px 2px"></div>'
      + '<div class="pm-acts" style="flex-wrap:wrap">' + (S.aiRecipe ? '<button class="pm-btn pri" data-ra="ai">🤖 ' + tr("מתכון עם AI") + "</button>" : "")
      + '<button class="pm-btn" data-ra="web">🌐 ' + tr("חיפוש באינטרנט") + '</button><button class="pm-btn" data-ra="c">' + tr("סגור") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var rp = e.target.closest("[data-rp]");
      if (rp) { var rec = RECIPES_L()[+rp.dataset.rp]; if (rec) { close(ov); recipeSheet(rec); } return; }
      var b = e.target.closest("[data-ra]");
      if (!b) return;
      if (b.dataset.ra === "c") close(ov);
      else if (b.dataset.ra === "web") {
        var u = "https://www.google.com/search?q=" + encodeURIComponent("מתכון " + words);
        if (S.openUrl) S.openUrl(u); else window.open(u, "_blank");
      } else if (b.dataset.ra === "ai") {
        if (b.disabled) return;
        b.disabled = true; b.textContent = "🤖 " + tr("מכין מתכון… (עד חצי דקה)");
        S.aiRecipe(words, function (rec) {
          b.disabled = false; b.textContent = "🤖 " + tr("מתכון עם AI");
          if (!rec || rec.error || !rec.i || !rec.i.length) {
            var er = rec && rec.error;
            $("#rai", ov).innerHTML = "⚠️ " + esc(er === "off" ? tr("חיפוש AI זמין רק עם צוות בענן ומודול AI פעיל.") : er === "daily_limit" ? tr("הגעתם לתקרת חיפושי ה-AI היומית.")
              : er === "not_configured" ? tr("ה-AI עוד לא הוגדר בשרת.") : tr("לא הצלחתי למצוא מתכון.") + (er ? " (" + er + ")" : ""));
            return;
          }
          rec.ai = true;
          close(ov);
          recipeSheet(rec);
        });
      }
    };
  }

  /** The recipe of a shopping list (read only, over the list). */
  function recipeView(rec) {
    if (!rec) return;
    var ov = sheet("<h3>📖 " + esc(rec.n) + "</h3>" + '<div class="pm-sub">' + esc([rec.s && "🍽 " + rec.s, rec.m && "⏱ " + rec.m].filter(Boolean).join("  ·  ")) + "</div>"
      + '<div class="pm-sub" style="margin:10px 2px 4px">🛒 ' + tr("מצרכים") + '</div><ul style="margin:0;padding-inline-start:22px;line-height:1.55">'
      + (rec.i || []).map(function (x) { return "<li>" + esc(x[0]) + (x[1] ? " – " + esc(x[1]) : "") + "</li>"; }).join("") + "</ul>"
      + '<div class="pm-sub" style="margin:10px 2px 4px">👩‍🍳 ' + tr("אופן ההכנה") + '</div><ol style="margin:0;padding-inline-start:22px;line-height:1.55">'
      + (rec.st || []).map(function (x) { return "<li style=\"margin-bottom:6px\">" + esc(x) + "</li>"; }).join("") + "</ol>"
      + '<div class="pm-acts"><button class="pm-btn" data-v="share">📤 ' + tr("שתף") + '</button><button class="pm-btn" data-v="c">' + tr("סגור") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var b = e.target.closest("[data-v]");
      if (!b) return;
      if (b.dataset.v === "c") close(ov);
      else { var t = recipeText(rec); if (S.share) S.share(t); else if (navigator.share) navigator.share({ text: t }).catch(function () { }); else window.open("https://wa.me/?text=" + encodeURIComponent(t), "_blank"); }
    };
  }

  function recipeText(rec) {
    return "🍲 " + rec.n + (rec.s || rec.m ? "\n" + [rec.s, rec.m].filter(Boolean).join(" · ") : "")
      + "\n\n" + tr("מצרכים:") + "\n" + rec.i.map(function (x) { return "• " + x[0] + (x[1] ? " – " + x[1] : ""); }).join("\n")
      + "\n\n" + tr("אופן ההכנה:") + "\n" + (rec.st || []).map(function (x, i) { return (i + 1) + ". " + x; }).join("\n");
  }

  /** The recipe: ingredients to tick (what is usually at home is not ticked), the steps, and the shopping list. */
  function recipeSheet(rec) {
    var pick = rec.i.map(function (x) { return !x[2]; });
    var ov = sheet("<h3>🍲 " + esc(rec.n) + "</h3>"
      + '<div class="pm-sub">' + esc([rec.s && "🍽 " + rec.s, rec.m && "⏱ " + rec.m].filter(Boolean).join("  ·  ")) + (rec.ai ? '<br><span style="color:var(--pm-o,var(--orange))">⚠️ ' + tr("מתכון שנוצר ב-AI – כדאי לעבור עליו.") + "</span>" : "") + "</div>"
      + '<div class="pm-sub" style="margin:10px 2px 4px">🛒 ' + tr("מצרכים – מה שמסומן ייכנס לרשימת הקניות") + '</div><div class="pm-list" id="rci"></div>'
      + '<div class="pm-bar" style="margin:4px 0;flex-wrap:wrap"><button class="pm-btn" data-rk="all" style="padding:4px 9px;font-size:13px">☑ ' + tr("סמן הכל") + '</button><button class="pm-btn" data-rk="none" style="padding:4px 9px;font-size:13px">☐ ' + tr("נקה") + "</button></div>"
      + '<div class="pm-sub" style="margin:10px 2px 4px">👩‍🍳 ' + tr("אופן ההכנה") + "</div>"
      + '<ol style="margin:0;padding-inline-start:22px;line-height:1.55">' + (rec.st || []).map(function (x) { return "<li style=\"margin-bottom:6px\">" + esc(x) + "</li>"; }).join("") + "</ol>"
      + '<div class="pm-acts" style="flex-wrap:wrap"><button class="pm-btn pri" data-rk="new">🛒 ' + tr("צור רשימת קניות") + "</button>"
      + (openLists().length ? '<button class="pm-btn" data-rk="add">➕ ' + tr("לרשימה קיימת") + "</button>" : "")
      + '<button class="pm-btn" data-rk="share">📤 ' + tr("שתף") + '</button><button class="pm-btn" data-rk="c">' + tr("סגור") + "</button></div>");
    var drawI = function () {
      $("#rci", ov).innerHTML = rec.i.map(function (x, i) {
        return '<div class="r" data-ri="' + i + '" style="cursor:pointer"><div class="pm-chk' + (pick[i] ? " on" : "") + '">' + (pick[i] ? "✓" : "") + '</div><div class="n"><b style="white-space:normal' + (pick[i] ? "" : ";color:var(--pm-m)") + '">' + esc(x[0]) + "</b>"
          + (x[1] ? ' <span style="display:inline-block;margin-inline-start:6px;padding:1px 8px;border-radius:10px;background:var(--pm-s2,rgba(127,127,127,.18));font-size:13px;white-space:nowrap">' + esc(x[1]) + "</span>" : "")
          + (x[2] ? '<div class="pm-sub">' + tr("בדרך כלל יש בבית") + "</div>" : "") + "</div></div>";
      }).join("");
    };
    drawI();
    var chosen = function () {
      var out = [];
      rec.i.forEach(function (x, i) { if (pick[i]) { var o = { t: x[0], d: false }; if (x[1]) o.q = x[1]; out.push(o); } });
      return out;
    };
    var keep = function () { return { n: rec.n, s: rec.s || "", m: rec.m || "", i: rec.i, st: rec.st || [], ai: !!rec.ai }; };
    var into = function (r) {
      chosen().forEach(function (o) {
        var i = findItem(r.items, o.t);
        if (i >= 0 && lkey(r.items[i].t) === lkey(o.t)) { r.items[i].d = false; if (o.q && !r.items[i].q) r.items[i].q = o.q; }
        else r.items.push(o);
      });
      r.recipes = (r.recipes || []).filter(function (x) { return x.n !== rec.n; }).concat([keep()]);
      if (!byId(r.id)) list.push(r);
      save(r); draw();
      openList(r);
    };
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var it = e.target.closest("[data-ri]");
      if (it) { pick[+it.dataset.ri] = !pick[+it.dataset.ri]; drawI(); return; }
      var b = e.target.closest("[data-rk]");
      if (!b) return;
      var a = b.dataset.rk;
      if (a === "c") close(ov);
      else if (a === "all" || a === "none") { pick = pick.map(function () { return a === "all"; }); drawI(); }
      else if (a === "share") { var t = recipeText(rec); if (S.share) S.share(t); else if (navigator.share) navigator.share({ text: t }).catch(function () { }); else window.open("https://wa.me/?text=" + encodeURIComponent(t), "_blank"); }
      else if (a === "new") {
        if (!chosen().length) { alert(tr("לא סומן אף מצרך")); return; }
        close(ov);
        var r = newList(tr("קניות") + " – " + rec.n);
        into(r);
      }
      else if (a === "add") {
        if (!chosen().length) { alert(tr("לא סומן אף מצרך")); return; }
        close(ov);
        pickList(function (r) { into(r || newList(tr("קניות") + " – " + rec.n)); });
      }
    };
  }

  window.REM = {
    init: function (store) { S = store; if (window.PM) PM.css(); },
    setReminders: function (l) { list = (l || []).filter(function (r) { return r && r.id && !r.deleted; }); if (root && root.isConnected && !document.querySelector(".pm-ov")) draw(); },
    render: function (el) { root = el; draw(); },
    detach: function () { root = null; },
    newReminder: function (pre) { edit(null, pre); },
    /** A new empty list (from the hub). */
    newList: function () { if (!noLists) openList(newList(""), {}, true); },
    /** "מרק עוף": the recipe (built-in book, else AI / web) and its shopping list. */
    recipe: function (q) { tab = "lists"; lq = String(q || ""); if (root) draw(); recipeSearch(q); },
    findRecipes: function (q) { return findRecipes(q).map(function (x) { return { n: x.rec.n, full: x.full }; }); },
    voice: function () { if (S.listen) voice(); },
    /** Text shared from WhatsApp → a new reminder (AI finds what and when). */
    fromChat: function (t) { fromChat(t); },
    /** Lists by voice / text without the screen's mic (tests, other screens): true = it was a list command. */
    listCommand: function (text) { return noLists ? false : voiceList(String(text || "").trim()); },
    /** The lists module is closed (plan / permissions): no lists tab, no new list, no list commands. */
    noLists: function (off) { noLists = !!off; if (root && root.isConnected) draw(); },
    parseList: function (text) { return listCmd(String(text || "").trim()); },
    splitItems: splitItems,
    qtyOf: qtyOf,
    /** Lists attached to a project / task / ticket: [{id, text, done, left, total}]. */
    listsFor: function (link) { return listsFor(link).map(function (r) { return { id: r.id, text: r.text, done: !!r.done, total: r.items.length, left: r.items.filter(function (x) { return !x.d; }).length }; }); },
    /** From a project / task / ticket screen: its lists, or a new one attached to it. */
    listFor: function (link) { listFor(link); },
    /** Open one reminder / list by id. */
    openId: function (id) { var r = byId(id); if (r) { if (isList(r)) viewList(r); else actions(r); } },
    /** A new reminder for a ticket / task (from its screen): {text, link, client, phone}. */
    newFor: function (pre) { edit(null, { text: pre.text || "", link: pre.link || null, place: pre.place || null, client: pre.client ? { name: pre.client, phone: pre.phone || "" } : null }); },
    next: next,
    back: function () { var o = document.querySelectorAll(".pm-ov"); if (o.length) { close(o[o.length - 1]); return true; } return false; }
  };
})();
