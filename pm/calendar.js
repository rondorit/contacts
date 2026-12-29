/* On IT – calendar of meetings, with a "find a place nearby" (OpenStreetMap, free) and an AI recommendation.
 * Shared by the Android app (WebView) and the team web app. Needs projects.js loaded first (styles: PM.css()).
 * The host gives a store:
 *   save(m) / remove(id)         keep / sync one meeting
 *   clients() / users()          names for pickers (users: [{id, name}])
 *   links(kind)                  "ticket" | "task" | "project" -> [{kind, id, lid?, cid?, title, client?}] for linking
 *   openLink(link)               open the linked ticket / task / project
 *   lang                         the user's language ("he" / "en" / "ru") – names and AI answers in it
 *   overpass(query, cb)          optional: run an OpenStreetMap query (native on the phone) – cb(json | null)
 *   me, meId                     current user
 *   seeAll                       optional: true = a manager (sees the whole team's meetings, with a "mine / team" switch);
 *                                false = a technician – only meetings he made or takes part in (plus his own device calendars)
 *   tr(s)                        translation (optional)
 *   locate(cb)                   cb(lat, lng) or cb(null) – the device location
 *   geocode(addr, cb)            cb(lat, lng) or cb(null)
 *   reverse(lat, lng, cb)        optional: cb(address | "") – for places that came without an address
 *   pickGoogle(cb)               optional: a place chosen in Google Maps (phone: Share -> On IT) – cb({name, address, lat, lng})
 *   myPlaces()                   optional: the user's fixed places [{name, address, lat, lng}] (home, work…)
 *   manageMyPlaces(cb)           optional: native editor (phone); cb() when done – else saveMyPlaces(list) + the editor here
 *   mapLink(text, cb)            optional: a pasted Google Maps link -> cb({name, address, lat, lng} | {error})
 *   places(req, cb)              optional: Google Maps places through the server – cb({places:[...]} | {error}); falls back to OpenStreetMap
 *   aiVenue(req, cb)             optional: cb({picks:[{name, why}]} | {error})
 *   aiAuto()                     optional: true = start the AI recommendation by itself
 *   listen(cb)                   optional: speech to text – cb(text | null)
 *   aiMeeting(req, cb)           optional: AI turns the spoken text into a meeting – cb({title, date, time, duration, place, client, link} | {error})
 *   when(text)                   optional: local date/time parsing – {when: ms, rest}
 *   back()                       optional: leave the module
 *   people(q)                    optional: clients / phone contacts matching q -> [{name, phone, src}] (WhatsApp invitations)
 *   phoneOf(name)                optional: the phone of a client by name, or ""
 *   wa(phone, text)              optional: open WhatsApp with the text (else wa.me in a new tab)
 *   eta(req, cb)                 optional: driving time with traffic through the server – req {lat, lng, tlat, tlng, to} -> cb({sec, m, src} | {error})
 * A meeting may carry inv: [{name, phone, st: ""|"sent"|"yes"|"no", at, said, ans}] – WhatsApp invitations and the answers
 * (the phone app marks "yes" / "no" from the person's WhatsApp reply).
 * and pushes data with CAL.setMeetings(list). CAL.render(el) draws into el.
 */
(function () {
  "use strict";
  var S = null, root = null, meetings = [], allMeetings = [], scope = "all", ext = [], view = "agenda", month = null, dayPick = null, showPast = false;
  var MIN = 60000, DAYMS = 86400000;
  var TYPES = [
    ["cafe", "☕ בית קפה", "amenity", "cafe", "קפה,בית קפה,קפוצ'ינו,cafe,coffee"],
    ["restaurant", "🍽️ מסעדה", "amenity", "restaurant|fast_food", "מסעדה,ארוחה,ארוחת,צהריים,ערב,לאכול,אוכל,restaurant,lunch,dinner"],
    ["bar", "🍺 בר / פאב", "amenity", "bar|pub", "בר,פאב,בירה,drinks"],
    ["hotel", "🏨 מלון / לובי", "tourism", "hotel", "מלון,לובי,hotel"],
    ["cowork", "💼 חלל עבודה / חדר ישיבות", "amenity", "coworking_space|conference_centre", "חלל עבודה,קו-וורקינג,cowork,חדר ישיבות,חדר פגישות"],
    ["parking", "🅿️ חניון", "amenity", "parking", "חניה,חניון,parking"],
    ["fuel", "⛽ תחנת דלק", "amenity", "fuel", "דלק,תדלוק,fuel"],
    ["bakery", "🥐 מאפייה", "shop", "bakery|pastry", "מאפייה,מאפה,לחם,bakery"],
    ["icecream", "🍦 גלידריה", "amenity", "ice_cream", "גלידה,גלידריה,ice cream"],
    ["pizza", "🍕 פיצה", "amenity", "restaurant|fast_food", "פיצה,פיצריה,pizza", '["cuisine"~"pizza"]', "פיצריה"],
    ["kosher", "✡️ מסעדה כשרה", "amenity", "restaurant|fast_food|cafe", "כשר,כשרה,kosher", '["diet:kosher"~"yes|only"]', "מסעדה כשרה"],
    ["computers", "💻 מחשבים ואלקטרוניקה", "shop", "computer|electronics|mobile_phone", "חנות מחשבים,אלקטרוניקה,סלולר,computer shop", "", "חנות מחשבים"],
    ["hardware", "🔩 חומרי בניין / כלי עבודה", "shop", "hardware|doityourself|trade", "חומרי בניין,כלי עבודה,ברגים,hardware", "", "חנות כלי עבודה"],
    ["supermarket", "🛒 סופרמרקט", "shop", "supermarket|convenience", "סופר,סופרמרקט,מכולת,supermarket"],
    ["pharmacy", "💊 בית מרקחת", "amenity", "pharmacy", "בית מרקחת,פארם,תרופות,pharmacy"],
    ["clinic", "🏥 מרפאה / בית חולים", "amenity", "clinic|hospital|doctors", "מרפאה,בית חולים,רופא,קופת חולים,clinic,hospital"],
    ["bank", "🏦 בנק", "amenity", "bank", "בנק,bank"],
    ["atm", "🏧 כספומט", "amenity", "atm", "כספומט,atm"],
    ["post", "📮 דואר", "amenity", "post_office", "דואר,סניף דואר,post office"],
    ["townhall", "🏛️ עירייה / מועצה", "amenity", "townhall", "עירייה,מועצה,townhall,municipality"],
    ["school", "🏫 בית ספר", "amenity", "school|college", "בית ספר,תיכון,school"],
    ["park", "🌳 פארק", "leisure", "park|garden", "פארק,גן,park"],
    ["station", "🚉 תחנת רכבת", "railway", "station|halt", "רכבת,תחנת רכבת,train station"],
    ["charging", "🔌 עמדת טעינה לרכב", "amenity", "charging_station", "טעינה,עמדת טעינה,charging"],
    ["synagogue", "🕍 בית כנסת", "amenity", "place_of_worship", "בית כנסת,synagogue", '["religion"="jewish"]', "בית כנסת"],
    ["free", "✍️ אחר – חיפוש חופשי…", "", "", ""]
  ];
  // the words the place search sends to Google for a type (the label without its icon, unless given)
  function gQuery(t, free) { return t[0] === "free" ? free : t[6] || String(t[1]).replace(/^\S+\s/, "").replace(/…$/, ""); }
  // the OpenStreetMap filter for a type; free text = a name search
  function oFilter(t, free) {
    if (t[0] === "free") return '["name"~"' + String(free || "").replace(/["\\\[\]{}()|^$*+?.~;]/g, " ").replace(/\s+/g, " ").trim().slice(0, 40) + '",i]';
    return '["' + t[2] + '"~"^(' + t[3] + ')$"]' + (t[5] || "");
  }
  var RADII = [500, 1000, 3000, 10000, 20000];

  function tr(s) { return S && S.tr ? S.tr(s) : s; }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function uid() { return "m" + Date.now().toString(36) + Math.random().toString(36).slice(2, 6); }
  function $(sel, el) { return (el || document).querySelector(sel); }
  function pad(n) { return ("0" + n).slice(-2); }
  function dayStart(ms) { var d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); }
  function hm(ms) { var d = new Date(ms); return pad(d.getHours()) + ":" + pad(d.getMinutes()); }
  var DN = function () { return tr("ראשון,שני,שלישי,רביעי,חמישי,שישי,שבת").split(","); };
  var MN = function () { return tr("ינואר,פברואר,מרץ,אפריל,מאי,יוני,יולי,אוגוסט,ספטמבר,אוקטובר,נובמבר,דצמבר").split(","); };
  function dayLabel(ms) {
    var t = dayStart(Date.now()), d = dayStart(ms), dt = new Date(ms);
    var rel = d === t ? tr("היום") : d === t + DAYMS ? tr("מחר") : d === t - DAYMS ? tr("אתמול") : "";
    return (rel ? rel + " · " : "") + tr("יום ") + DN()[dt.getDay()] + ", " + dt.getDate() + "/" + (dt.getMonth() + 1);
  }
  function typeOf(text) {
    var t = String(text || "").toLowerCase(), best = "", n = 0;
    TYPES.forEach(function (x) { var h = 0; if (!x[4]) return; x[4].split(",").forEach(function (w) { if (w && t.indexOf(w) >= 0) h++; }); if (h > n) { n = h; best = x[0]; } });
    return best;
  }
  function typeName(k) { for (var i = 0; i < TYPES.length; i++) if (TYPES[i][0] === k) return tr(TYPES[i][1]); return k; }
  // OpenStreetMap places: through the app when it can (no browser limits), else a few public servers in turn.
  var MIRRORS = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"];
  function overpass(q) {
    if (S.overpass) return new Promise(function (ok, bad) { S.overpass(q, function (j) { if (j) ok(j); else bad(new Error("overpass")); }); });
    var i = 0;
    var next = function () {
      if (i >= MIRRORS.length) return Promise.reject(new Error("overpass"));
      var u = MIRRORS[i++];
      return fetch(u + "?data=" + encodeURIComponent(q)).then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); }).catch(next);
    };
    return next();
  }
  function dist(a, b, c, d) {
    var R = 6371000, r = Math.PI / 180, x = (d - b) * r * Math.cos((a + c) / 2 * r), y = (c - a) * r;
    return Math.sqrt(x * x + y * y) * R;
  }
  function km(m) { return m < 1000 ? Math.round(m / 10) * 10 + tr(" מ'") : (m / 1000).toFixed(1) + tr(" ק\"מ"); }

  // ------------------------------------------------------------------ views
  function draw() {
    if (!root) return;
    root.innerHTML = "";
    var box = document.createElement("div");
    box.className = "pm";
    root.appendChild(box);
    var h = '<div class="pm-bar"><h2>📅 ' + tr("יומן פגישות") + "</h2>" + (S.back ? '<button class="pm-btn" data-a="back">' + tr("חזרה") + "</button>" : "")
      + (S.listen ? '<button class="pm-btn" data-a="mic" title="' + tr("פגישה מהירה בקול") + '">🎤</button>' : "")
      + (S.calendars ? '<button class="pm-btn" data-a="cals" title="' + tr("יומנים מחוברים") + '">🗂️</button>' : "")
      + '<button class="pm-btn" data-a="paste" title="' + tr("פגישה מטקסט שהועתק מוואטסאפ") + '">📋</button>'
      + '<button class="pm-btn pri" data-a="new">＋ ' + tr("פגישה") + "</button></div>"
      + (S.meId && canSeeAll() ? '<div class="pm-seg">' + [["mine", "👤 " + tr("שלי")], ["all", "👥 " + tr("כל הצוות")]].map(function (v) {
        return '<button data-scope="' + v[0] + '" class="' + (scope === v[0] ? "on" : "") + '">' + v[1] + "</button>"; }).join("") + "</div>" : "")
      + '<div class="pm-seg">' + [["today", "📍 " + tr("היום")], ["agenda", "📋 " + tr("קרובות")], ["month", "🗓️ " + tr("חודש")]].map(function (v) {
        return '<button data-v="' + v[0] + '" class="' + (view === v[0] ? "on" : "") + '">' + v[1] + "</button>"; }).join("") + "</div>";
    box.innerHTML = h;
    var body = document.createElement("div");
    box.appendChild(body);
    if (view === "month") monthView(body);
    else if (view === "today") { var td = dayStart(Date.now()), hd = document.createElement("div"); hd.className = "pm-sub"; hd.style.cssText = "font-weight:700;color:var(--pm-t);margin:2px 2px 4px"; hd.textContent = dayLabel(td); body.appendChild(hd); var tl = document.createElement("div"); body.appendChild(tl); agenda(tl, td); }
    else agenda(body, null);
    box.onclick = function (e) {
      var t = e.target.closest("[data-a],[data-v],[data-scope]");
      if (!t || body.contains(t)) return;
      if (t.dataset.scope) { scope = t.dataset.scope; try { localStorage.setItem("cal_scope", scope); } catch (er) { } applyScope(); draw(); }
      else if (t.dataset.v) { view = t.dataset.v; dayPick = null; draw(); }
      else if (t.dataset.a === "new") edit(null, dayPick);
      else if (t.dataset.a === "mic") voice();
      else if (t.dataset.a === "paste") fromClipboard();
      else if (t.dataset.a === "cals") S.calendars();
      else if (t.dataset.a === "back") S.back();
    };
  }

  /** Which calendar the meeting came from: an invitation (Gmail / Outlook · account), a teammate's, or On IT. */
  function srcOf(m) {
    if (m.ext) return "🔗 " + m.from;
    if (m.from) return "📨 " + m.from;
    if (m.by && S.meId && m.by !== S.meId) return "👥 On IT · " + (m.byName || tr("צוות"));
    return "📅 On IT";
  }
  function srcChip(m) {
    return '<span style="display:inline-block;font-size:11px;color:var(--blue,#5FA8FF);border:1px solid var(--line,#2C3739);border-radius:10px;padding:1px 8px;margin:3px 0">' + esc(srcOf(m)) + "</span>";
  }
  function card(m) {
    var now = Date.now(), live = m.start <= now && m.end >= now;
    return '<div class="pm-card" data-m="' + esc(m.id) + '" style="border-right-color:' + (live ? "var(--pm-a)" : m.end < now ? "var(--pm-m)" : "var(--pm-b)") + '">'
      + recChip(m)
      + '<div class="t">' + hm(m.start) + "–" + hm(m.end) + " · " + esc(m.title || tr("פגישה")) + "</div>"
      + srcChip(m)
      + '<div class="pm-sub">' + (m.place ? "📍 " + esc(m.place) + (m.address && m.address !== m.place ? ", " + esc(m.address) : "") + "<br>" : m.address ? "📍 " + esc(m.address) + "<br>" : "")
      + (m.link ? linkIcon(m.link) + " " + esc(m.link.title) + "<br>" : "")
      + (m.client ? "👤 " + esc(m.client) + " · " : "") + ((m.who || []).length ? "👥 " + esc((m.who || []).map(function (w) { return w.name; }).join(", ")) : "")
      + (m.guests ? (m.who && m.who.length ? ", " : "👥 ") + esc(m.guests) : "") + invSum(m) + "</div></div>";
  }

  /** 🎙️ on each meeting in the list: record now / stop / (📄) the transcript is ready. */
  function recChip(m) {
    if (m.ext || !S.rec || !S.recState) return "";
    var st = ""; try { st = S.recState(m.id) || ""; } catch (e) { }
    var ic = st === "rec" ? "⏹" : st === "busy" ? "⏳" : st === "fail" ? "🔁" : "🎙️";
    return '<button class="pm-btn" data-rq="' + esc(m.id) + '" title="' + esc(tr("הקלטה ותמלול")) + '" style="float:left;min-width:0;padding:4px 10px;margin:0 0 0 4px;font-size:18px'
      + (st === "rec" ? ";background:var(--pm-r,#c0392b);color:#fff" : "") + '">' + ic + "</button>"
      + ((m.rec || []).length || m.transcript ? '<span style="float:left;font-size:16px;margin:4px">📄</span>' : "");
  }
  function recTap(id) {
    var st = ""; try { st = S.recState(id) || ""; } catch (e) { }
    if (st === "busy") return;
    S.rec(st === "rec" ? "stop" : st === "fail" ? "retry" : "start", id);
    setTimeout(draw, 1500);
  }

  // ------------------------------------------------------------------ WhatsApp invitations
  var INV_ICON = { "": "▫️", sent: "⏳", yes: "✅", no: "❌" };
  function invList(m) { return (m.inv || []).filter(function (p) { return p && p.phone; }); }
  function invSum(m) {
    var l = invList(m).filter(function (p) { return p.st; });
    if (!l.length) return "";
    var y = l.filter(function (p) { return p.st === "yes"; }).length, n = l.filter(function (p) { return p.st === "no"; }).length;
    return " · 📲 ✅" + y + "/" + l.length + (n ? " ❌" + n : "");
  }
  function waNum(ph) {
    var d = String(ph || "").replace(/[^\d+]/g, "");
    if (d.charAt(0) === "+") return d.slice(1);
    if (d.slice(0, 2) === "00") return d.slice(2);
    if (d.charAt(0) === "0") return "972" + d.slice(1);
    return d;
  }
  /** Israeli numbers the usual way: 054-344-3332 / 04-820-2265; others as given. */
  function prettyPh(ph) {
    var raw = String(ph || "").trim(), d = raw.replace(/\D/g, "");
    if (d.slice(0, 2) === "00") d = d.slice(2);
    if ((raw.charAt(0) === "+" || String(ph).replace(/\D/g, "").slice(0, 2) === "00") && d.slice(0, 3) !== "972") return raw;
    if (d.slice(0, 3) === "972") d = d.slice(3);
    if (d.charAt(0) === "0") d = d.slice(1);
    if (d.length === 9 && /^[57]/.test(d)) return "0" + d.slice(0, 2) + "-" + d.slice(2, 5) + "-" + d.slice(5);
    if (d.length === 8 && /^[23489]/.test(d)) return "0" + d.charAt(0) + "-" + d.slice(1, 4) + "-" + d.slice(4);
    return raw;
  }
  /** "" = a mobile number; else a warning: a landline has no WhatsApp, an odd number may be wrong. */
  function phWarn(ph) {
    var p = prettyPh(ph);
    if (/^05\d-/.test(p)) return "";
    if (/^0\d-|^07\d-/.test(p)) return "⚠️ " + tr("קווי – בלי וואטסאפ");
    if (String(ph || "").trim().charAt(0) === "+" ) return "";
    return "⚠️ " + tr("מספר לא תקין");
  }
  function invText(m, p) {
    var where = [m.place, m.address && m.address !== m.place ? m.address : ""].filter(Boolean).join(", ");
    return tr("שלום") + " " + p.name + ",\n"
      + tr("נקבעה פגישה") + ": " + (m.title || tr("פגישה")) + "\n"
      + "📅 " + dayLabel(m.start) + " " + tr("בשעה") + " " + hm(m.start) + "–" + hm(m.end) + "\n"
      + (where ? "📍 " + where + "\n" + (m.lat || m.address ? "🧭 " + navUrl(m) + "\n" : "") : "")
      + "\n" + tr("נא לאשר בתשובה להודעה זו") + ": ✅ " + tr("מאשר") + " / ❌ " + tr("לא מתאים")
      + (S.me ? "\n" + S.me : "");
  }
  function sendInv(m, p) {
    var text = invText(m, p);
    if (S.wa) S.wa(p.phone, text);
    else window.open("https://wa.me/" + waNum(p.phone) + "?text=" + encodeURIComponent(text), "_blank");
    if (p.st !== "yes" && p.st !== "no") p.st = "sent";
    p.at = Date.now();
  }
  function saveM(m) {
    m.updated = Date.now();
    for (var i = 0; i < meetings.length; i++) if (meetings[i].id === m.id) meetings[i] = m;
    S.save(JSON.parse(JSON.stringify(m)));
  }
  /** The invitations of a meeting: send each one in WhatsApp, see and set the answers. */
  function invites(m) {
    var ov = sheet("");
    var paint = function () {
      var l = invList(m);
      ov.querySelector(".pm-sh").innerHTML = "<h3>📲 " + tr("הזמנות בוואטסאפ") + '</h3><div class="pm-sub">' + esc(m.title || "") + " · " + dayLabel(m.start) + " " + hm(m.start) + "</div>"
        + (l.length ? '<div class="pm-list">' + l.map(function (p, i) {
          return '<div class="r"><div class="pm-chk" style="border:0;font-size:20px">' + INV_ICON[p.st || ""] + '</div><div class="n"><b>' + esc(p.name) + '</b><div class="pm-sub">' + esc(prettyPh(p.phone)) + (phWarn(p.phone) ? ' <span style="color:var(--pm-r)">' + phWarn(p.phone) + "</span>" : "")
            + (p.said ? " · 💬 " + esc(p.said) : p.st === "sent" ? " · " + tr("ממתין לתשובה") : "") + "</div></div>"
            + '<button class="pm-btn' + (p.st ? "" : " pri") + '" data-send="' + i + '">📲 ' + (p.st ? tr("שוב") : tr("שלח")) + "</button>"
            + '<button class="pm-btn" data-yes="' + i + '" title="' + tr("אישר") + '">✅</button><button class="pm-btn" data-no="' + i + '" title="' + tr("לא מתאים") + '">❌</button></div>';
        }).join("") + "</div>" : '<div class="pm-empty">' + tr("אין אנשי קשר עם טלפון. הוסף בעריכת הפגישה.") + "</div>")
        + '<div class="pm-sub" style="margin-top:8px">' + tr("כל לחיצה פותחת את הוואטסאפ עם ההודעה מוכנה – לוחצים שליחה וחוזרים לכאן. תשובה כמו \"מאשר\" או 👍 מסומנת כאן לבד.") + "</div>"
        + '<div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    };
    paint();
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); draw(); return; }
      var b = e.target.closest("[data-send],[data-yes],[data-no]");
      if (!b) return;
      var l = invList(m), p;
      if (b.dataset.send != null) { p = l[+b.dataset.send]; if (p) sendInv(m, p); }
      else if (b.dataset.yes != null) { p = l[+b.dataset.yes]; if (p) { p.st = p.st === "yes" ? "sent" : "yes"; p.ans = Date.now(); p.said = p.st === "yes" ? tr("סומן ידנית") : ""; } }
      else { p = l[+b.dataset.no]; if (p) { p.st = p.st === "no" ? "sent" : "no"; p.ans = Date.now(); p.said = p.st === "no" ? tr("סומן ידנית") : ""; } }
      saveM(m); paint();
    };
  }
  /** The time or the place changed (the invitations go out again). */
  function changed(a, b) { return a.start !== b.start || a.end !== b.end || (a.place || "") !== (b.place || "") || (a.address || "") !== (b.address || ""); }
  /** Choose a person to invite: search the clients and phone contacts, or type a name and number. */
  function pickPerson(cb) {
    var ov = sheet("<h3>👤 " + tr("הוסף משתתף להזמנה") + "</h3>"
      + (S.people ? '<input id="pq" placeholder="' + tr("חיפוש: שם או טלפון") + '"><div id="pl" class="pm-list" style="max-height:40vh;overflow:auto"></div>' : "")
      + '<div class="pm-sub" style="margin-top:8px">' + tr("או ידנית") + ':</div><div class="pm-two"><div><input id="pn" placeholder="' + tr("שם") + '"></div><div><input id="pp" type="tel" placeholder="' + tr("טלפון") + '"></div></div>'
      + '<div class="pm-acts"><button class="pm-btn pri" data-add="1">＋ ' + tr("הוסף") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    var found = [];
    var q = $("#pq", ov);
    if (q) {
      setTimeout(function () { q.focus(); }, 50);
      q.oninput = function () {
        try { found = q.value.trim().length >= 2 ? S.people(q.value.trim()) || [] : []; } catch (e) { found = []; }
        $("#pl", ov).innerHTML = found.map(function (p, i) {
          return '<div class="r" data-p="' + i + '"><div class="n"><b>' + (p.src === "client" ? "👤 " : "📇 ") + esc(p.name) + '</b><div class="pm-sub">' + esc(prettyPh(p.phone)) + (p.label ? " · " + esc(p.label) : "") + (phWarn(p.phone) ? ' <span style="color:var(--pm-r)">' + phWarn(p.phone) + "</span>" : "") + "</div></div></div>";
        }).join("");
      };
    }
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var r = e.target.closest("[data-p]");
      if (r) { var p = found[+r.dataset.p]; close(ov); cb({ name: p.name, phone: prettyPh(p.phone) }); return; }
      if (e.target.closest("[data-add]")) {
        var n = $("#pn", ov).value.trim(), ph = $("#pp", ov).value.trim();
        if (!ph) { $("#pp", ov).focus(); return; }
        close(ov); cb({ name: n || ph, phone: prettyPh(ph) });
      }
    };
  }

  function agenda(body, onlyDay) {
    var now = Date.now(), from = onlyDay != null ? onlyDay : (showPast ? 0 : dayStart(now)), to = onlyDay != null ? onlyDay + DAYMS : Infinity;
    var l = items().filter(function (m) { return m.end >= from && m.start < to; }).sort(function (a, b) { return a.start - b.start; });
    var h = "";
    if (onlyDay == null) h += '<div class="pm-sub" style="margin:2px 0 6px"><a href="#" data-p="1">' + (showPast ? tr("הסתר פגישות שעברו") : tr("הצג גם פגישות שעברו")) + "</a></div>";
    if (!l.length) h += '<div class="pm-empty">📅<br>' + (onlyDay != null ? tr("אין פגישות ביום הזה.") : tr("אין פגישות קרובות.")) + "<br>" + tr("פגישה עם מקום כמו בית קפה או מסעדה – האפליקציה תציע מקומות בסביבה.") + "</div>";
    var last = -1;
    l.forEach(function (m) {
      var d = dayStart(m.start);
      if (d !== last && onlyDay == null) { h += '<div class="pm-sub" style="margin:12px 2px 2px;font-weight:700;color:var(--pm-t)">' + dayLabel(m.start) + "</div>"; last = d; }
      h += card(m);
    });
    body.innerHTML = h;
    body.onclick = function (e) {
      if (e.target.closest("[data-p]")) { e.preventDefault(); showPast = !showPast; draw(); return; }
      var rq = e.target.closest("[data-rq]");
      if (rq) { e.stopPropagation(); recTap(rq.dataset.rq); return; }
      var c = e.target.closest("[data-m]");
      if (c) tap(c.dataset.m);
    };
  }

  function monthView(body) {
    var base = month || new Date(new Date().getFullYear(), new Date().getMonth(), 1).getTime();
    month = base;
    var d0 = new Date(base), y = d0.getFullYear(), mo = d0.getMonth();
    var first = new Date(y, mo, 1).getDay(), days = new Date(y, mo + 1, 0).getDate(), today = dayStart(Date.now());
    var h = '<div class="pm-bar"><button class="pm-btn" data-mm="-1">→</button><h2 style="text-align:center">' + MN()[mo] + " " + y + '</h2><button class="pm-btn" data-mm="1">←</button></div>'
      + '<div style="display:grid;grid-template-columns:repeat(7,1fr);gap:3px;text-align:center">'
      + DN().map(function (n) { return '<div class="pm-sub" style="font-size:12px">' + n.slice(0, 2) + "</div>"; }).join("");
    for (var i = 0; i < first; i++) h += "<div></div>";
    for (var dd = 1; dd <= days; dd++) {
      var ds = new Date(y, mo, dd).getTime(), n = items().filter(function (m) { return dayStart(m.start) === ds; }).length;
      h += '<div data-d="' + ds + '" style="cursor:pointer;padding:7px 0;border-radius:9px;border:1px solid ' + (ds === dayPick ? "var(--pm-a)" : "var(--pm-l)") + ";background:" + (ds === today ? "var(--pm-s2)" : "var(--pm-s)") + '">'
        + '<div style="font-weight:' + (ds === today ? 800 : 500) + '">' + dd + '</div><div style="height:8px;color:var(--pm-b);font-size:10px;line-height:8px">' + (n ? "●".repeat(Math.min(n, 3)) : "") + "</div></div>";
    }
    h += '</div><div id="cday" style="margin-top:10px"></div>';
    body.innerHTML = h;
    if (dayPick != null) { var cd = $("#cday", body); cd.innerHTML = '<div class="pm-sub" style="font-weight:700;color:var(--pm-t)">' + dayLabel(dayPick) + "</div>"; var inner = document.createElement("div"); cd.appendChild(inner); agenda(inner, dayPick); }
    body.onclick = function (e) {
      var mm = e.target.closest("[data-mm]"), d = e.target.closest("[data-d]"), c = e.target.closest("[data-m]"), rq = e.target.closest("[data-rq]");
      if (rq) recTap(rq.dataset.rq);
      else if (mm) { var x = new Date(month); month = new Date(x.getFullYear(), x.getMonth() + (+mm.dataset.mm), 1).getTime(); dayPick = null; draw(); }
      else if (d) { dayPick = +d.dataset.d; draw(); }
      else if (c) tap(c.dataset.m);
    };
  }

  /** The fixed places: the phone's own editor, or this one (web). */
  function manageMine(done) {
    if (S.manageMyPlaces) { S.manageMyPlaces(done); return; }
    if (!S.saveMyPlaces) return;
    var ov = sheet(""), sh = $(".pm-sh", ov);
    var draw = function () {
      var l = S.myPlaces() || [];
      sh.innerHTML = "<h3>⭐ " + tr("מקומות קבועים") + "</h3>" + (l.length ? l.map(function (p, i) {
        return '<div class="pm-card" style="cursor:default"><div style="display:flex;gap:8px;align-items:center"><div style="flex:1"><b>' + esc(p.name) + '</b><div class="pm-sub">' + esc(p.address || (p.lat.toFixed(5) + ", " + p.lng.toFixed(5))) + '</div></div><button class="pm-btn dang" data-del="' + i + '">✕</button></div></div>'; }).join("")
        : '<div class="pm-sub">' + tr("עוד אין מקומות קבועים.") + "</div>")
        + "<label>" + tr("שם") + '</label><select id="nn">' + ["🏠 בית", "💼 עבודה", "🏢 משרד", "📦 מחסן", "📍 אחר"].map(function (x) { return "<option>" + tr(x) + "</option>"; }).join("") + "</select>"
        + '<input id="no" placeholder="' + tr("שם אחר (לא חובה)") + '" style="margin-top:6px">'
        + "<label>" + tr("איפה?") + '</label><input id="nw" placeholder="' + tr("כתובת, או קישור מ-Google Maps") + '">'
        + '<div class="pm-sub" id="ns" style="margin-top:4px"></div>'
        + '<div class="pm-acts" style="flex-wrap:wrap"><button class="pm-btn pri" data-add="1">＋ ' + tr("הוסף") + '</button><button class="pm-btn" data-here="1">📍 ' + tr("המיקום שלי") + '</button><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    };
    var add = function (lat, lng, address) {
      var l = (S.myPlaces() || []).slice(), nm = $("#no", ov).value.trim() ? "📍 " + $("#no", ov).value.trim() : $("#nn", ov).value;
      l = l.filter(function (x) { return x.name !== nm; });
      l.push({ name: nm, address: address || "", lat: lat, lng: lng });
      S.saveMyPlaces(l); draw(); if (done) done();
    };
    draw();
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var dl = e.target.closest("[data-del]");
      if (dl) { var l = (S.myPlaces() || []).slice(); l.splice(+dl.dataset.del, 1); S.saveMyPlaces(l); draw(); if (done) done(); return; }
      if (e.target.closest("[data-here]")) {
        $("#ns", ov).textContent = tr("מאתר…");
        S.locate(function (a, b) {
          if (a == null) { $("#ns", ov).textContent = tr("אין מיקום – אשר הרשאת מיקום או בחר כתובת"); return; }
          if (S.reverse) S.reverse(a, b, function (ad) { add(a, b, ad); }); else add(a, b, "");
        });
        return;
      }
      if (e.target.closest("[data-add]")) {
        var t = $("#nw", ov).value.trim();
        if (!t) { $("#ns", ov).textContent = tr("כתוב כתובת או הדבק קישור"); return; }
        $("#ns", ov).textContent = tr("מאתר…");
        if (/https?:\/\//.test(t) && S.mapLink) S.mapLink(t, function (r) { if (!r || r.error) $("#ns", ov).textContent = tr("לא הצלחתי לקרוא מיקום מהקישור"); else add(r.lat, r.lng, r.address || r.name); });
        else S.geocode(t, function (a, b) { if (a == null) $("#ns", ov).textContent = tr("הכתובת לא נמצאה"); else add(a, b, t); });
      }
    };
  }

  /** Web: open Google Maps, copy the place's link, paste it here. */
  function pasteMaps(cb) {
    var h = "<h3>🧭 " + tr("מקום מ-Google Maps") + '</h3><div class="pm-sub" style="line-height:1.8">1. <a href="https://www.google.com/maps" target="_blank" rel="noopener">' + tr("פתח את Google Maps") + "</a><br>2. "
      + tr("בחר את המקום ← שיתוף ← העתקת קישור") + "<br>3. " + tr("הדבק כאן:") + '</div><input id="gml" placeholder="https://maps.app.goo.gl/…" style="margin-top:8px" dir="ltr">'
      + '<div class="pm-sub" id="gms" style="margin-top:6px"></div><div class="pm-acts"><button class="pm-btn pri" data-ok="1">' + tr("הוסף") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>";
    var ov = sheet(h);
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (!e.target.closest("[data-ok]")) return;
      var t = $("#gml", ov).value.trim();
      if (!t) return;
      $("#gms", ov).textContent = tr("קורא את המיקום…");
      S.mapLink(t, function (r) {
        if (!r || r.error) { $("#gms", ov).textContent = tr("לא הצלחתי לקרוא מיקום מהקישור"); return; }
        close(ov); cb(r);
      });
    };
  }

  function linkIcon(l) { return l.kind === "ticket" ? "🎫" : l.kind === "task" ? "✅" : "📐"; }

  /** Pick a ticket / task / project to link the meeting to. */
  function linkPicker(cb) {
    var kind = "ticket";
    var h = "<h3>🔗 " + tr("קישור הפגישה") + '</h3><div class="pm-seg">' + [["ticket", "🎫 " + tr("קריאות")], ["task", "✅ " + tr("משימות")], ["project", "📐 " + tr("פרויקטים")]].map(function (k) {
      return '<button data-k="' + k[0] + '" class="' + (k[0] === kind ? "on" : "") + '">' + k[1] + "</button>"; }).join("")
      + '</div><input id="lq" placeholder="' + tr("חיפוש…") + '" style="margin:6px 0"><div id="ll"></div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    var ov = sheet(h), all = [];
    var fill = function () {
      var q = $("#lq", ov).value.trim().toLowerCase();
      var l = all.filter(function (x) { return !q || (x.title + " " + (x.client || "")).toLowerCase().indexOf(q) >= 0; }).slice(0, 60);
      $("#ll", ov).innerHTML = l.length ? l.map(function (x) { return '<div class="pm-card" data-i="' + all.indexOf(x) + '"><b>' + linkIcon(x) + " " + esc(x.title) + '</b>' + (x.client ? '<div class="pm-sub">👤 ' + esc(x.client) + "</div>" : "") + "</div>"; }).join("")
        : '<div class="pm-empty">' + tr("אין פריטים") + "</div>";
    };
    var load = function () { try { all = (S.links(kind) || []).map(function (x) { x.kind = kind; return x; }); } catch (e) { all = []; } fill(); };
    load();
    $("#lq", ov).oninput = fill;
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var k = e.target.closest("[data-k]");
      if (k) { kind = k.dataset.k; ov.querySelectorAll("[data-k]").forEach(function (b) { b.classList.toggle("on", b === k); }); load(); return; }
      var it = e.target.closest("[data-i]");
      if (it) { cb(all[+it.dataset.i]); close(ov); }
    };
  }

  // ------------------------------------------------------------------ Jewish holidays -> the next date (same table as JewishDates.java)
  var JD = [
    ["ערב ראש השנה", "Tishri", 1, -1, 9, ""], ["ראש השנה", "Tishri", 1, 0, 9, ""],
    ["ערב (?:יום )?כיפור|ערב יום הכיפורים", "Tishri", 10, -1, 9, ""], ["יום הכיפורים|(?:יום )?כיפור", "Tishri", 10, 0, 9, ""],
    ["ערב סוכות", "Tishri", 15, -1, 9, ""], ["הושענא רבה", "Tishri", 21, 0, 9, ""], ["שמחת תורה|שמיני עצרת", "Tishri", 22, 0, 9, ""], ["סוכות", "Tishri", 15, 0, 9, ""],
    ["חנוכה", "Kislev", 25, 0, 9, ""], ["טו בשבט", "Shevat", 15, 0, 9, ""],
    ["תענית אסתר", "Adar", 13, 0, 9, "esther"], ["שושן פורים", "Adar", 15, 0, 9, ""], ["פורים", "Adar", 14, 0, 9, ""],
    ["ליל הסדר|סדר פסח|ערב פסח", "Nisan", 14, 0, 19, ""], ["שביעי של פסח", "Nisan", 21, 0, 9, ""], ["פסח", "Nisan", 15, 0, 9, ""],
    ["יום השואה", "Nisan", 27, 0, 9, "shoah"], ["יום הזיכרון|יום הזכרון", "Iyar", 5, -1, 9, "atzmaut"], ["יום העצמאות", "Iyar", 5, 0, 9, "atzmaut"],
    ["לג בעומר", "Iyar", 18, 0, 9, ""], ["יום ירושלים", "Iyar", 28, 0, 9, ""], ["ערב שבועות", "Sivan", 6, -1, 9, ""], ["שבועות", "Sivan", 6, 0, 9, ""],
    ["יז בתמוז", "Tamuz", 17, 0, 9, "fast"], ["תשעה באב|ט באב", "Av", 9, 0, 9, "fast"], ["טו באב", "Av", 15, 0, 9, ""]];
  var ORD = ["ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שביעי", "שמיני"];
  var hebFmt = null;
  function hebOf(d) {
    if (!hebFmt) hebFmt = new Intl.DateTimeFormat("en-u-ca-hebrew", { day: "numeric", month: "long" });
    var p = hebFmt.formatToParts(d), r = {};
    p.forEach(function (x) { if (x.type === "day") r.d = +x.value; if (x.type === "month") r.m = x.value; });
    return r;
  }
  function hebDate(month, day, add, rule, from) {
    var t = from ? new Date(from) : new Date(); t.setHours(0, 0, 0, 0);
    for (var i = -40; i < 420; i++) {   // the base day may be before today when it moves / adds
      var d = new Date(t.getFullYear(), t.getMonth(), t.getDate() + i), h = hebOf(d);
      if (h.d !== day || !(h.m === month || (month === "Adar" && h.m === "Adar II"))) continue;
      var dow = d.getDay(), sh = 0;
      if (rule === "atzmaut") sh = dow === 5 ? -1 : dow === 6 ? -2 : dow === 1 ? 1 : 0;
      else if (rule === "shoah") sh = dow === 5 ? -1 : dow === 0 ? 1 : 0;
      else if (rule === "fast") sh = dow === 6 ? 1 : 0;
      else if (rule === "esther") sh = dow === 6 ? -2 : 0;
      var r = new Date(d.getFullYear(), d.getMonth(), d.getDate() + sh + add);
      if (r.getTime() >= t.getTime()) return r;
    }
    return null;
  }
  /** {when (ms, default hour), label, iso} for the first holiday named in the text, else null. */
  function jewish(text, from) {
    var s = " " + String(text || "").replace(/["״'׳`]/g, "") + " ";
    try {
      var c = s.match(/נר\s+(\S+)(?:\s+של)?\s+חנוכה/);
      if (c) {
        var n = ORD.indexOf(c[1].replace(/^ה/, "")) + 1 || parseInt(c[1], 10) || 0;
        if (n >= 1 && n <= 8) { var d0 = hebDate("Kislev", 24, n - 1, "", from); if (d0) return out(d0, 17, "נר " + ORD[n - 1] + " של חנוכה"); }
      }
      for (var i = 0; i < JD.length; i++) {
        var m = s.match(new RegExp("\\s(?:[בלוה]|ב-|ל-)?(?:" + JD[i][0] + ")\\s"));
        if (m) { var d1 = hebDate(JD[i][1], JD[i][2], JD[i][3], JD[i][5], from); if (d1) return out(d1, JD[i][4], m[0].trim()); }
      }
    } catch (e) { }
    return null;
    function out(d, hour, label) {
      d.setHours(hour, 0, 0, 0);
      return { when: d.getTime(), label: label, iso: d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) };
    }
  }

  // ------------------------------------------------------------------ a fixed place said in the text: "הביתה", "בבית", "אל הבית", "לעבודה", "כשאגיע למשרד"…
  var COMPOUND = "ספר|חולים|כנסת|קפה|מרקחת|משפט|דין|מלון|חרושת|עלמין|אבות|ספורט|הארחה";
  function placeIn(text, places) {
    var s = " " + String(text || "") + " ";
    var l = (places || []).map(function (p) { return { p: p, base: String(p.name).replace(/^[^A-Za-z\u0590-\u05FF\u0400-\u04FF]+/, "").trim() }; })
      .filter(function (x) { return x.base.length > 1; }).sort(function (a, b) { return b.base.length - a.base.length; });
    for (var i = 0; i < l.length; i++) {
      var b = l[i].base.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      var re = new RegExp("\\s(?:כש(?:אגיע|אני מגיע|אני אגיע|אהיה|אצא)\\s+|when (?:i )?(?:get|arrive|am)\\s+)?(?:(?:אל|עד|ליד|at|to|in|near)\\s+)?(?:the\\s+)?(?:[בלמ]|כש|ש)?ה?" + b + "(?:ה)?(?!\\s+(?:" + COMPOUND + "))(?=\\s)", "i");
      var m = s.match(re);
      if (m) return { place: l[i].p, rest: (s.slice(0, m.index) + " " + s.slice(m.index + m[0].length)).replace(/\s+/g, " ").trim() };
    }
    return null;
  }

  // ------------------------------------------------------------------ quick meeting by voice (+ AI)
  function voice() {
    S.listen(function (text) { if (text) fromText(text, false); });
  }

  /** A meeting from free text – spoken, or pasted / shared from WhatsApp (pasted: the text is kept in the notes). */
  /** "Time to leave" margin: how many minutes before the meeting to arrive (-1 = the default of the phone). */
  function leaveDef() { var v = S.leaveMargin ? +S.leaveMargin() : 10; return isNaN(v) ? 10 : v; }
  function arriveRow(m) {
    var cur = typeof m.arrive === "number" ? m.arrive : -1, def = leaveDef();
    return "<label>🚗 " + tr("להגיע לפני הפגישה (התראת זמן יציאה)") + '</label><div class="pm-bar" style="margin:0"><select id="mv" style="flex:1">'
      + [-1, 0, 5, 10, 15, 20, 30, 45, 60].map(function (x) {
        var t = x < 0 ? tr("כרגיל") + " (" + (def ? def + tr(" דק'") : tr("בזמן")) + ")" : x === 0 ? tr("בדיוק בזמן") : x + tr(" דק' לפני");
        return '<option value="' + x + '"' + (x === cur ? " selected" : "") + ">" + t + "</option>"; }).join("")
      + "</select>" + (S.setLeaveMargin ? '<button class="pm-btn" data-mvd="1" title="' + tr("קבע כברירת מחדל לכל הפגישות והתזכורות") + '">⭐ ' + tr("ברירת מחדל") + "</button>" : "") + "</div>";
  }
  function fromText(text, pasted, at) {
    {
      var shown = text.length > 400 ? text.slice(0, 400) + "…" : text;
      var ov = sheet("<h3>" + (pasted ? "📋 " + tr("פגישה מהטקסט") : "🎤 " + tr("פגישה מהירה")) + '</h3><div class="pm-sub" style="font-size:15px;white-space:pre-wrap;max-height:30vh;overflow:auto">«' + esc(shown) + '»</div><div class="pm-sub" id="vst" style="margin-top:10px">🤖 ' + tr("מנתח…") + "</div>"
        + '<div class="pm-acts"><button class="pm-btn" data-now="1">⚡ ' + tr("המשך בלי AI") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
      var done = false, timer = null;
      var items = [];
      try {
        (S.links("ticket") || []).forEach(function (x) { x.kind = "ticket"; items.push(x); });
        (S.links("task") || []).forEach(function (x) { x.kind = "task"; items.push(x); });
      } catch (e) { }
      var mine = []; try { mine = S.myPlaces ? S.myPlaces() || [] : []; } catch (e) { }
      var said = placeIn(text, mine);
      var finish = function (pre) {
        if (done) return;
        done = true;
        if (timer) clearTimeout(timer);
        if (said && !pre.lat) { pre.place = said.place.name.replace(/^\S+\s/, ""); pre.address = said.place.address || ""; pre.lat = said.place.lat; pre.lng = said.place.lng; }
        // a location opened from WhatsApp: its place and the chat's contact win over what the text says
        if (at) {
          if (at.lat || at.address || at.place) { pre.place = at.place || ""; pre.address = at.address || ""; pre.lat = at.lat || 0; pre.lng = at.lng || 0; }
          if (at.client) { pre.client = at.client; if (!pre.title || /^(📍|\S*מיקום|location)/i.test(pre.title)) pre.title = tr("פגישה: ") + at.client; }
        }
        if (pasted) pre.notes = (pre.notes ? pre.notes + "\n\n" : "") + "📋 " + tr("הטקסט המקורי:") + "\n" + text;
        close(ov); CAL.newMeeting(pre);
      };
      var local = function () {
        var first = pasted ? String(text).split("\n").filter(function (l) { return l.trim(); }).slice(-1)[0] || text : text;
        first = first.replace(/^\[?\d{1,2}[./]\d{1,2}[./]\d{2,4},?\s*\d{1,2}:\d{2}(?::\d{2})?\]?\s*(?:-\s*)?[^:]{1,40}:\s*/, "").slice(0, 120);
        var pre = { title: first };
        if (S.when) { var w = S.when(first); if (w && w.when) { pre.start = w.when; pre.title = w.rest || first; } }
        if (at && S.when && !pre.start) {   // a WhatsApp chat ("יום ה' 29/12 13:06 דני: …"): the latest line with a day / time
          var ls = String(text).split("\n").reverse();
          for (var i = 0; i < ls.length && !pre.start; i++) {
            var l = ls[i].replace(/^יום \S+ \d{1,2}\/\d{1,2} \d{1,2}:\d{2} [^:]{1,40}:\s*/, "");
            var lw = S.when(l); if (lw && lw.when) pre.start = lw.when;
          }
        }
        else { var jw = jewish(text); if (jw) pre.start = jw.when; }
        var m = text.match(/(?:קריאה|ticket|#)\s*(?:מס(?:פר)?['׳.]?\s*)?#?(\d{1,6})/i);
        if (m) items.forEach(function (x) { if (x.kind === "ticket" && String(x.lid || "") === m[1]) pre.link = x; });
        if (!pre.link) pre.link = best(text, items);
        if (pre.link && pre.link.client) pre.client = pre.link.client;
        finish(pre);
      };
      ov.onclick = function (e) {
        if (done) return;
        if (e.target.closest("[data-now]")) { local(); return; }
        if (e.target === ov || e.target.closest("[data-c]")) { done = true; if (timer) clearTimeout(timer); close(ov); }
      };
      if (!S.aiMeeting) { local(); return; }
      // no answer from the AI in time (no network, the server is slow): parse on the phone
      timer = setTimeout(function () {
        if (done) return;
        var st = $("#vst", ov); if (st) st.textContent = tr("ה-AI לא ענה בזמן – מנתח בטלפון");
        setTimeout(local, 400);
      }, 15000);
      var d = new Date(), now = d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) + " " + hm(d.getTime()) + " (" + DN()[d.getDay()] + ")";
      var list = items.slice(0, 80).map(function (x, i) { return i + "|" + (x.kind === "ticket" ? "T" : "K") + "|" + String(x.title).slice(0, 70) + (x.client ? "|" + String(x.client).slice(0, 40) : ""); }).join("\n");
      // a Jewish holiday in the text: give the AI its exact date
      var hol = S.when ? (function () { var w = S.when(text); return w && w.holiday ? { label: w.holiday, iso: w.iso } : null; })() : jewish(text);
      var ask = hol ? text + "\n[" + hol.label + " = " + hol.iso + "]" : text;   // (not "said": that is the place found above)
      if (ask.length > 980) ask = "…" + ask.slice(-979);   // a long chat: its latest messages (the server takes up to 1000 characters)
      S.aiMeeting({ text: ask, now: now, items: list, lang: S.lang || "he" }, function (r) {
        if (done) return;
        if (!r || r.error) { $("#vst", ov).textContent = tr("ה-AI לא זמין – מנתח בטלפון"); setTimeout(local, 400); return; }
        var pre = { title: r.title || String(text).slice(0, 120), place: r.place || "", client: r.client || "", notes: r.notes || "" };
        if (r.date) {
          var dt = String(r.date).split("-"), tm = String(r.time || "10:00").split(":");
          var st = new Date(+dt[0], +dt[1] - 1, +dt[2], +tm[0] || 0, +tm[1] || 0).getTime();
          if (!isNaN(st)) pre.start = st;
        }
        if (r.duration) pre.dur = +r.duration;
        var li = parseInt(r.link, 10);
        if (!isNaN(li) && li >= 0 && items[li]) { pre.link = items[li]; if (!pre.client && items[li].client) pre.client = items[li].client; }
        finish(pre);
      });
    }
  }

  /** Text from WhatsApp (pasted / shared): a new meeting, or added to the notes of an existing one. */
  function pasteText(text) {
    text = String(text || "").trim();
    if (!text) return;
    var now = Date.now();
    var list = meetings.filter(function (m) { return m.end >= now - 14 * 864e5; }).sort(function (a, b) { return Math.abs(a.start - now) - Math.abs(b.start - now); }).slice(0, 25)
      .sort(function (a, b) { return a.start - b.start; });
    var ov = sheet("<h3>📋 " + tr("טקסט לפגישה") + '</h3><div class="pm-sub" style="white-space:pre-wrap;max-height:22vh;overflow:auto;font-size:14px">' + esc(text.length > 500 ? text.slice(0, 500) + "…" : text) + "</div>"
      + '<div class="pm-acts" style="flex-wrap:wrap"><button class="pm-btn pri" data-new="1">📅 ' + tr("פגישה חדשה מהטקסט") + "</button></div>"
      + "<label>" + tr("או הוסף להערות של פגישה קיימת:") + "</label>"
      + (list.length ? list.map(function (m) {
        return '<div class="pm-card" data-add="' + esc(m.id) + '" style="cursor:pointer"><b>' + esc(m.title || tr("פגישה")) + '</b><div class="pm-sub">' + dayLabel(m.start) + " · " + hm(m.start) + (m.client ? " · " + esc(m.client) : "") + "</div></div>";
      }).join("") : '<div class="pm-sub">' + tr("אין פגישות קרובות") + "</div>")
      + '<div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-new]")) { close(ov); fromText(text, true); return; }
      var a = e.target.closest("[data-add]");
      if (a) { close(ov); addTo(byId(a.dataset.add), text); }
    };
  }
  function addTo(m, text) {
    if (!m) return;
    var d = new Date(), stamp = pad(d.getDate()) + "/" + pad(d.getMonth() + 1) + " " + hm(d.getTime());
    m.notes = (m.notes ? m.notes + "\n\n" : "") + "📋 " + stamp + " " + tr("מוואטסאפ:") + "\n" + text;
    m.updated = Date.now();
    S.save(JSON.parse(JSON.stringify(m)));
    if (S.toast) S.toast(tr("נוסף לפגישה: ") + (m.title || ""));
    show(m);
  }
  /** The clipboard (WhatsApp: long-press a message → copy) → pasteText. */
  function fromClipboard() {
    var go = function (t) { if (t && String(t).trim()) pasteText(t); else alertMsg(tr("הלוח ריק – העתק קודם הודעה מוואטסאפ (לחיצה ארוכה ← העתק)")); };
    if (S.clip) { S.clip(go); return; }
    if (navigator.clipboard && navigator.clipboard.readText) { navigator.clipboard.readText().then(go, function () { askPaste(); }); return; }
    askPaste();
  }
  function askPaste() {
    var ov = sheet("<h3>📋 " + tr("הדבק טקסט") + '</h3><textarea id="pt" rows="6" placeholder="' + tr("הדבק כאן את ההודעה מוואטסאפ") + '"></textarea>'
      + '<div class="pm-acts"><button class="pm-btn pri" data-ok="1">' + tr("המשך") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-ok]")) { var t = $("#pt", ov).value; close(ov); pasteText(t); }
    };
  }
  function alertMsg(t) {
    var ov = sheet('<div class="pm-sub" style="font-size:15px">' + esc(t) + '</div><div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>");
    ov.onclick = function (e) { if (e.target === ov || e.target.closest("[data-c]")) close(ov); };
  }

  /** The open ticket / task whose title shares the most words with the text (at least two), else null. */
  function best(text, items) {
    var words = String(text).toLowerCase().split(/[\s,.;:!?"'()\-]+/).filter(function (w) { return w.length > 2; });
    var top = null, n = 1;
    items.forEach(function (x) {
      var t = (x.title + " " + (x.client || "")).toLowerCase(), h = 0;
      words.forEach(function (w) { if (t.indexOf(w) >= 0) h++; });
      if (h > n) { n = h; top = x; }
    });
    return top;
  }

  function byId(id) { var l = items(); for (var i = 0; i < l.length; i++) if (l[i].id === id) return l[i]; return null; }
  /** On IT's meetings and the events of the other connected calendars (shown, changed in their own calendar). */
  /** Mine: I made it, I take part in it, or it has no team owner (made on this device before the cloud). */
  function isMine(m) {
    if (!S || !S.meId || !m.by || m.by === S.meId) return true;
    return (m.who || []).some(function (w) { return w && w.id === S.meId; });
  }
  function canSeeAll() { return !S || !S.meId || S.seeAll === undefined || !!(typeof S.seeAll === "function" ? S.seeAll() : S.seeAll); }
  function applyScope() {
    var all = canSeeAll() && scope === "all";
    meetings = all ? allMeetings.slice() : allMeetings.filter(isMine);
  }
  function items() { return ext.length ? meetings.concat(ext) : meetings; }
  function tap(id) {
    var m = byId(id);
    if (!m) return;
    if (m.ext) { extSheet(m); return; }
    show(m);
  }
  /** An event of another calendar: open it there, or make it an On IT meeting (call transcripts, recording, notes, AI summary). */
  function extSheet(m) {
    var ov = sheet("<h3>" + esc(m.title || tr("אירוע")) + "</h3>"
      + '<div class="pm-sub">🕒 ' + dayLabel(m.start) + " · " + hm(m.start) + "–" + hm(m.end) + (m.place ? "<br>📍 " + esc(m.place) : "") + "<br>" + srcChip(m) + "</div>"
      + '<div class="pm-sub" style="margin:8px 0">' + tr("כדי לצרף תמלול שיחה, להקליט או לרשום סיכום – הופכים את האירוע לפגישת On IT. האירוע המקורי נשאר ביומן שלו.") + "</div>"
      + (S.callRecs ? '<button class="pm-btn pri" data-xa="calls" style="width:100%;margin:4px 0">📞 ' + tr("צרף תמלול שיחה") + "</button>" : "")
      + '<button class="pm-btn" data-xa="conv" style="width:100%;margin:4px 0">📅 ' + tr("הפוך לפגישת On IT") + "</button>"
      + (S.openExt ? '<button class="pm-btn" data-xa="open" style="width:100%;margin:4px 0">🔗 ' + tr("פתח ביומן המקורי") + "</button>" : "")
      + '<button class="pm-btn" data-xa="close" style="width:100%;margin:4px 0">' + tr("סגור") + "</button>");
    ov.onclick = function (e) {
      if (e.target === ov) { close(ov); return; }
      var b = e.target.closest("[data-xa]");
      if (!b) return;
      var a = b.dataset.xa;
      if (a === "close") { close(ov); return; }
      if (a === "open") { close(ov); S.openExt(JSON.stringify(m.raw)); return; }
      var x = m.raw || {}, mt = { id: "e" + String(x.id || Date.now()).replace(/[^A-Za-z0-9_]/g, ""), title: m.title || "", start: m.start, end: m.end,
        place: m.place || "", address: "", client: "", notes: "", from: m.from, calEv: x.ev || 0, extCopy: true, updated: Date.now() };
      var ex = byId(mt.id);
      if (!ex || ex.ext) { S.save(mt); meetings.push(mt); allMeetings.push(mt); ext = ext.filter(function (y) { return y.id !== m.id; }); }
      close(ov);
      draw();
      if (a === "calls") S.callRecs(JSON.stringify({ id: mt.id, title: mt.title, client: "" }));
      else show(byId(mt.id) || mt);
    };
  }

  function sheet(html) {
    var ov = document.createElement("div");
    ov.className = "pm-ov pm";
    ov.innerHTML = '<div class="pm-sh">' + html + "</div>";
    document.body.appendChild(ov);
    return ov;
  }
  function close(ov) { if (ov && ov.parentNode) ov.parentNode.removeChild(ov); }

  function gmapUrl(m) {
    return "https://www.google.com/maps/search/?api=1&query=" + (m.lat || m.lng ? m.lat + "," + m.lng : encodeURIComponent(m.address || m.place || ""));
  }
  function sharePlace(m) {
    var t = "📅 " + (m.title || "") + " · " + dayLabel(m.start) + " " + hm(m.start) + "\n📍 " + (m.place || "") + (m.address && m.address !== m.place ? "\n" + m.address : "")
      + "\n🗺️ " + gmapUrl(m) + "\n🧭 Waze: " + navUrl(m);
    if (S.share) { S.share(t); return; }
    if (navigator.share) { navigator.share({ text: t }).catch(function () { }); return; }
    window.open("https://wa.me/?text=" + encodeURIComponent(t), "_blank");
  }
  function navUrl(m) {
    if (m.lat && m.lng) return "https://waze.com/ul?ll=" + m.lat + "," + m.lng + "&navigate=yes";
    return "https://waze.com/ul?q=" + encodeURIComponent(m.address || m.place) + "&navigate=yes";
  }

  // ------------------------------------------------------------------ "I left for the meeting": arrival time to the participants
  function distKm(a, b, c, d) {
    var R = 6371, x = (c - a) * Math.PI / 180, y = (d - b) * Math.PI / 180;
    var h = Math.sin(x / 2) * Math.sin(x / 2) + Math.cos(a * Math.PI / 180) * Math.cos(c * Math.PI / 180) * Math.sin(y / 2) * Math.sin(y / 2);
    return 2 * R * Math.asin(Math.sqrt(h));
  }
  /** Who gets the arrival time: the invited people and the client (by phone). */
  function leaveList(m) {
    var l = invList(m).map(function (p) { return { name: p.name, phone: p.phone }; });
    var cp = m.client && S.phoneOf ? S.phoneOf(m.client) || "" : "";
    var d = function (x) { return String(x || "").replace(/\D/g, "").slice(-9); };
    if (cp && !l.some(function (p) { return d(p.phone) === d(cp); })) l.unshift({ name: m.client, phone: cp });
    return l;
  }
  function leaveText(m, p, r) {
    var first = String(p.name || "").split(/\s+/)[0];
    var late = r.arrive - m.start;
    return tr("שלום") + " " + first + ",\n"
      + tr("יצאתי לפגישה") + (m.title ? " (" + m.title + ")" : "") + ".\n"
      + "🚗 " + tr("זמן הגעה משוער") + ": " + hm(r.arrive) + " (" + tr("עוד כ-") + Math.max(1, Math.round(r.sec / 60)) + tr(" דק'") + ")"
      + (late > 3 * MIN ? "\n" + tr("מתנצל, אאחר בכ-") + Math.round(late / MIN) + tr(" דק'") + "." : "")
      + (S.me ? "\n" + S.me : "");
  }
  function leave(m) {
    if (!m) return;
    var ov = sheet("<h3>🚗 " + tr("יצאתי לפגישה") + '</h3><div class="pm-sub">' + esc(m.title || "") + " · " + hm(m.start) + "</div><p>⏳ " + tr("מחשב זמן הגעה…") + "</p>");
    var res = null, extra = [], sent = {};
    var paint = function (err) {
      var l = leaveList(m).concat(extra);
      l.forEach(function (p) { p.sent = !!sent[p.phone]; });
      var h = "<h3>🚗 " + tr("יצאתי לפגישה") + '</h3><div class="pm-sub">' + esc(m.title || "") + " · " + dayLabel(m.start) + " " + hm(m.start)
        + (m.place || m.address ? " · 📍 " + esc(m.place || m.address) : "") + "</div>";
      if (err) h += '<p style="color:var(--pm-r)">' + esc(err) + "</p>";
      if (res) {
        var late = res.arrive - m.start;
        h += '<div style="font-size:28px;font-weight:700;margin:10px 0 2px">' + hm(res.arrive) + "</div>"
          + '<div class="pm-sub">' + tr("עוד כ-") + Math.max(1, Math.round(res.sec / 60)) + tr(" דק'") + (res.m ? " · " + (res.m / 1000).toFixed(1) + tr(" ק\"מ") : "")
          + " · " + (res.src === "google" ? tr("לפי Google עם תנועה בזמן אמת") : res.src === "osrm" ? tr("לפי מסלול, בלי תנועה – הערכה") : tr("הערכה גסה לפי מרחק")) + "</div>"
          + (late > 3 * MIN ? '<div style="color:var(--pm-r);margin-top:4px">⏰ ' + tr("איחור של כ-") + Math.round(late / MIN) + tr(" דק'") + "</div>"
            : '<div style="color:var(--pm-g,#3c9);margin-top:4px">✅ ' + tr("בזמן") + "</div>");
        h += '<div class="pm-list" style="margin-top:10px">' + (l.length ? l.map(function (p, i) {
          return '<div class="r"><div class="n"><b>' + esc(p.name) + '</b><div class="pm-sub">' + esc(prettyPh(p.phone)) + (p.sent ? " · ✓ " + tr("נשלח") : "") + "</div></div>"
            + '<button class="pm-btn' + (p.sent ? "" : " pri") + '" data-s="' + i + '">📲 ' + (p.sent ? tr("שוב") : tr("שלח")) + "</button></div>";
        }).join("") : '<div class="pm-empty">' + tr("אין למי לשלוח – הוסף איש קשר") + "</div>") + "</div>"
          + '<button class="pm-btn" data-add="1" style="margin-top:6px">＋ ' + tr("איש קשר") + "</button>";
      }
      h += '<div class="pm-sub" style="margin-top:8px">' + tr("שעת הגעה חיה מ-Waze: בזמן הניווט ← \"שתף נסיעה\" – הנמען רואה את המיקום והשעה מתעדכנים.") + "</div>"
        + '<div class="pm-acts" style="flex-wrap:wrap">' + (m.place || m.address ? '<a class="pm-btn" href="' + esc(navUrl(m)) + '" target="_blank" rel="noopener" style="text-decoration:none;text-align:center">🧭 Waze</a>' : "")
        + '<button class="pm-btn" data-r="1">🔄 ' + tr("חשב שוב") + '</button><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
      ov.querySelector(".pm-sh").innerHTML = h;
      ov.__l = l;
    };
    var calc = function () {
      res = null;
      ov.querySelector(".pm-sh").innerHTML = "<h3>🚗 " + tr("יצאתי לפגישה") + "</h3><p>⏳ " + tr("מחשב זמן הגעה…") + "</p>";
      var withTarget = function (tl, tg) {
        if (tl == null) { paint(tr("לא נמצא מיקום הפגישה")); return; }
        S.locate(function (la, lo) {
          if (la == null) { paint(tr("לא נמצא המיקום שלך – ודא שה-GPS פועל")); return; }
          var guess = function () {
            var d = distKm(la, lo, tl, tg) * 1.35;
            res = { sec: Math.round(d / 45 * 3600) + 120, m: Math.round(d * 1000), src: "est" };
            res.arrive = Date.now() + res.sec * 1000; paint();
          };
          if (!S.eta) { guess(); return; }
          S.eta({ lat: la, lng: lo, tlat: tl, tlng: tg, to: m.address || m.place || "" }, function (x) {
            if (!x || x.error || !x.sec) { guess(); return; }
            res = { sec: x.sec, m: x.m || 0, src: x.src || "google" };
            res.arrive = Date.now() + res.sec * 1000; paint();
          });
        });
      };
      if (m.lat && m.lng) withTarget(m.lat, m.lng);
      else if (m.address || m.place) S.geocode(m.address || m.place, function (a, b) { withTarget(a, b); });
      else paint(tr("לפגישה אין מקום או כתובת"));
    };
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-r]")) { calc(); return; }
      if (e.target.closest("[data-add]")) { pickPerson(function (p) { if (p && p.phone) { extra.push(p); paint(); } }); return; }
      var b = e.target.closest("[data-s]");
      if (b && res) {
        var p = ov.__l[+b.dataset.s]; if (!p) return;
        var text = leaveText(m, p, res);
        if (S.wa) S.wa(p.phone, text); else window.open("https://wa.me/" + waNum(p.phone) + "?text=" + encodeURIComponent(text), "_blank");
        sent[p.phone] = true;
        paint();
      }
    };
    calc();
  }

  function show(m) {
    if (!m) return;
    var h = "<h3>📅 " + esc(m.title || tr("פגישה")) + "</h3>"
      + (S.rec ? '<div class="pm-acts" style="flex-wrap:wrap;margin:0 0 8px">' + recBtn(m)
        + ((m.rec || []).length || m.transcript ? '<button class="pm-btn" data-tr="1">📄 ' + tr("תמלול") + "</button>" : "")
        + (m.transcript ? '<button class="pm-btn" data-sha="1">📤 ' + tr("שתף תמלול + ניתוח AI") + "</button>" : "") + "</div>" + recErr(m) : "")
      + '<div class="pm-sub" style="font-size:15px;line-height:1.8">🕒 ' + dayLabel(m.start) + " · " + hm(m.start) + "–" + hm(m.end) + "<br>"
      + "🗂️ " + tr("יומן: ") + esc(srcOf(m).replace(/^\S+\s/, "")) + "<br>"
      + (m.place || m.address ? "📍 " + esc(m.place || "") + (m.address && m.address !== m.place ? (m.place ? ", " : "") + esc(m.address) : "") + "<br>" : "")
      + (m.client ? "👤 " + esc(m.client) + "<br>" : "")
      + ((m.who || []).length || m.guests ? "👥 " + esc((m.who || []).map(function (w) { return w.name; }).concat(m.guests ? [m.guests] : []).join(", ")) + "<br>" : "")
      + (invList(m).length ? "📲 " + invList(m).map(function (p) { return INV_ICON[p.st || ""] + " " + esc(p.name); }).join(" · ") + "<br>" : "")
      + (m.link ? linkIcon(m.link) + ' <a href="#" data-tk="1">' + esc(m.link.title) + "</a><br>" : "")
      + (m.notes ? '<div style="max-height:40vh;overflow:auto">📝 ' + esc(m.notes).replace(/\n/g, "<br>") + "</div>" : "") + "</div>"
      + '<div class="pm-acts" style="flex-wrap:wrap">' + (m.place || m.address ? '<a class="pm-btn" href="' + esc(navUrl(m)) + '" target="_blank" rel="noopener" style="text-decoration:none;text-align:center">🧭 ' + tr("ניווט") + "</a>"
        + '<a class="pm-btn" href="' + esc(gmapUrl(m)) + '" target="_blank" rel="noopener" style="text-decoration:none;text-align:center">🗺️ ' + tr("ראה מיקום") + "</a>"
        + '<button class="pm-btn" data-shp="1">📤 ' + tr("שתף מיקום") + "</button>" : "")
      + (m.phone ? '<a class="pm-btn" href="tel:' + esc(m.phone) + '" style="text-decoration:none;text-align:center">📞 ' + tr("חייג למקום") + "</a>" : "")
      + (m.place || m.address || m.lat ? '<button class="pm-btn" data-lv="1">🚗 ' + tr("יצאתי – שעת הגעה") + "</button>" : "")
      + '<button class="pm-btn" data-inv="1">📲 ' + tr("הזמנות בוואטסאפ") + "</button>"
      + (!S.rec && m.transcript ? '<button class="pm-btn" data-tr="1">📄 ' + tr("תמלול") + '</button><button class="pm-btn" data-sha="1">📤 ' + tr("שתף תמלול + ניתוח AI") + "</button>" : "")
      + (S.callRecs ? '<button class="pm-btn" data-cr="1">📞 ' + tr("צרף תמלול שיחה") + "</button>" : "")
      + '<button class="pm-btn pri" data-e="1">✏️ ' + tr("עריכה") + '</button><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    var ov = sheet(h);
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) close(ov);
      else if (e.target.closest("[data-inv]")) { close(ov); if (invList(m).length) invites(m); else edit(m); }
      else if (e.target.closest("[data-lv]")) { close(ov); leave(m); }
      else if (e.target.closest("[data-shp]")) { sharePlace(m); }
      else if (e.target.closest("[data-e]")) { close(ov); edit(m); }
      else if (e.target.closest("[data-tk]")) { e.preventDefault(); close(ov); S.openLink(m.link); }
      else if (e.target.closest("[data-rec]")) { var a = e.target.closest("[data-rec]").dataset.rec; if (a === "busy") return; close(ov); S.rec(a, m.id); }
      else if (e.target.closest("[data-cr]")) S.callRecs(JSON.stringify({ id: m.id, title: m.title || "", client: m.client || "" }));
      else if (e.target.closest("[data-tr]")) { if (S.openTranscript) S.openTranscript(m.id); else transcript(m); }
      else if (e.target.closest("[data-sha]")) { shareFull(m); }
    };
  }

  /** Recording the meeting (phone only): start / end / retry, by the recording's state. */
  function recBtn(m) {
    if (!S.rec || !S.recState) return "";
    var st = ""; try { st = S.recState(m.id) || ""; } catch (e) { }
    return st === "rec" ? '<button class="pm-btn dang" data-rec="stop">⏹ ' + tr("סיום הפגישה והתמלול") + "</button>"
      : st === "busy" ? '<button class="pm-btn" data-rec="busy" disabled>⏳ ' + tr("מתמלל…") + "</button>"
      : st === "fail" ? '<button class="pm-btn" data-rec="retry">🔁 ' + tr("נסה שוב לתמלל") + "</button>"
      : '<button class="pm-btn" data-rec="start">🎙️ ' + tr("הפגישה החלה – הקלט ותמלל") + "</button>";
  }

  function recErr(m) {
    var er = ""; try { er = S.recErr ? S.recErr(m.id) || "" : ""; } catch (e) { }
    return er ? '<div class="pm-sub" style="color:var(--pm-r,#e74c3c);margin:0 0 8px">⚠️ ' + tr("התמלול נכשל:") + " " + esc(er) + "</div>" : "";
  }

  /** The transcript (web: from the meeting itself). */
  function transcript(m) {
    var ov = sheet("<h3>📄 " + tr("תמלול") + " · " + esc(m.title || "") + '</h3><div class="pm-sub" style="white-space:pre-wrap;max-height:60vh;overflow:auto;font-size:14px;line-height:1.6">' + esc(m.transcript || "") + "</div>"
      + '<div class="pm-acts" style="flex-wrap:wrap"><button class="pm-btn pri" data-sha="1">📤 ' + tr("שתף תמלול + ניתוח AI") + '</button><button class="pm-btn" data-s="1">📤 ' + tr("שתף תמלול בלבד") + '</button><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>");
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) close(ov);
      else if (e.target.closest("[data-sha]")) { shareFull(m); }
      else if (e.target.closest("[data-s]")) { var t = "📄 " + (m.title || "") + "\n\n" + (m.transcript || ""); if (S.share) S.share(t); else if (navigator.share) navigator.share({ text: t }).catch(function () { }); }
    };
  }

  /** The AI analysis of a recorded meeting: the saved summary (m.aiSum), else the meeting's notes (where it was filled in). */
  function aiAnalysis(m) {
    var a = m.aiSum, out = [];
    var list = function (head, arr, fn) {
      arr = (arr || []).filter(Boolean);
      if (arr.length) out.push(head + "\n" + arr.map(function (x) { return "• " + fn(x); }).join("\n"));
    };
    if (a && typeof a === "object") {
      if (a.summary) out.push("🤖 " + tr("סיכום הפגישה:") + "\n" + a.summary);
      list("📝 " + tr("נקודות עיקריות:"), a.notes, function (x) { return x; });
      list("✅ " + tr("החלטות:"), a.decisions, function (x) { return x; });
      list("📌 " + tr("משימות להמשך:"), a.tasks, function (x) { return (x.what || "") + (x.who ? " – " + x.who : "") + (x.due ? " (" + x.due + ")" : ""); });
      return out.join("\n\n");
    }
    return String(m.notes || "").trim();
  }

  /** The whole meeting to send on: details, the AI analysis and the full transcript. */
  function fullText(m) {
    var who = (m.who || []).map(function (w) { return w.name; }).concat(m.guests ? [m.guests] : []).join(", ");
    var an = aiAnalysis(m);
    return "📅 " + (m.title || tr("פגישה")) + "\n🕒 " + dayLabel(m.start) + " · " + hm(m.start) + "–" + hm(m.end)
      + (m.place || m.address ? "\n📍 " + (m.place || m.address) : "") + (m.client ? "\n👤 " + m.client : "") + (who ? "\n👥 " + who : "")
      + "\n\n━━━━━━━━━━\n🤖 " + tr("ניתוח AI") + "\n━━━━━━━━━━\n" + (an || tr("(אין ניתוח AI לפגישה הזאת)"))
      + "\n\n━━━━━━━━━━\n📄 " + tr("תמלול מלא") + "\n━━━━━━━━━━\n" + (m.transcript || "");
  }

  function shareFull(m) {
    var t = fullText(m), name = "meeting-" + new Date(m.start || Date.now()).toISOString().slice(0, 10) + ".txt";
    var short = "📅 " + (m.title || "") + "\n\n" + (aiAnalysis(m) || "").slice(0, 3000);
    if (S.shareFile) { S.shareFile(name, t, short); return; }   // phone: as a file (the whole transcript), with the analysis as text
    try {
      var f = new File([t], name, { type: "text/plain" });
      if (navigator.canShare && navigator.canShare({ files: [f] })) { navigator.share({ files: [f], title: m.title || "", text: short }).catch(function () { }); return; }
    } catch (e) { }
    if (S.share) { S.share(t); return; }
    if (navigator.share) { navigator.share({ text: t }).catch(function () { }); return; }
    var u = URL.createObjectURL(new Blob([t], { type: "text/plain;charset=utf-8" })), lk = document.createElement("a");
    lk.href = u; lk.download = name; document.body.appendChild(lk); lk.click(); lk.remove();
    setTimeout(function () { URL.revokeObjectURL(u); }, 5000);
  }

  function edit(m, day) {
    var isNew = !m;
    if (isNew) {
      var base = day != null ? day + 10 * 60 * MIN : Math.ceil((Date.now() + 30 * MIN) / (30 * MIN)) * 30 * MIN;
      m = { id: uid(), title: "", start: base, end: base + 60 * MIN, place: "", address: "", lat: 0, lng: 0, phone: "", client: "", who: [], guests: "", notes: "", remind: 30 };
    }
    var m0 = { start: m.start, end: m.end, place: m.place, address: m.address };
    var cl = [], us = [];
    try { cl = S.clients() || []; } catch (e) { }
    try { us = S.users() || []; } catch (e) { }
    var d = new Date(m.start), date = d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate());
    var durMin = Math.round((m.end - m.start) / MIN);
    var DURS = [15, 30, 45, 60, 90, 120, 180, 240];
    if (DURS.indexOf(durMin) < 0) DURS.push(durMin);
    var mine = (m.who || []).map(function (w) { return w.id; });
    var h = "<h3>" + (isNew ? "＋ " + tr("פגישה חדשה") : "✏️ " + tr("עריכת פגישה")) + "</h3>"
      + "<label>" + tr("נושא") + '</label><input id="mt" value="' + esc(m.title) + '" placeholder="' + tr("למשל: קפה עם הספק / פגישת סיכום בפרויקט") + '">'
      + '<div class="pm-two"><div><label>' + tr("תאריך") + '</label><input id="md" type="date" value="' + date + '"></div>'
      + "<div><label>" + tr("שעה") + '</label><input id="mh" type="time" value="' + hm(m.start) + '"></div></div>'
      + '<div class="pm-two"><div><label>' + tr("משך") + '</label><select id="mu">' + DURS.sort(function (a, b) { return a - b; }).map(function (x) {
        return '<option value="' + x + '"' + (x === durMin ? " selected" : "") + ">" + (x < 60 ? x + tr(" דק'") : (x / 60) + tr(" שעות")) + "</option>"; }).join("") + "</select></div>"
      + "<div><label>" + tr("תזכורת") + '</label><select id="mr">' + [[0, "ללא"], [10, "10 דק' לפני"], [30, "30 דק' לפני"], [60, "שעה לפני"], [1440, "יום לפני"]].map(function (x) {
        return '<option value="' + x[0] + '"' + (x[0] === (m.remind || 0) ? " selected" : "") + ">" + tr(x[1]) + "</option>"; }).join("") + "</select></div></div>"
      + "<label>" + tr("מקום") + '</label><input id="mp" value="' + esc(m.place) + '" placeholder="' + tr("שם המקום") + '">'
      + '<input id="ma" value="' + esc(m.address) + '" placeholder="' + tr("כתובת") + '" style="margin-top:6px">'
      + '<div class="pm-bar" style="margin:6px 0 0"><button class="pm-btn" data-f="1" style="flex:1">🔍 ' + tr("מצא מקום בסביבה") + "</button>"
      + (S.pickGoogle || S.mapLink ? '<button class="pm-btn" data-gm="1" style="flex:1">🧭 ' + tr("בחר מ-Google Maps") + "</button>" : "") + "</div>"
      + (S.myPlaces ? '<div class="pm-bar" id="mpl" style="margin:6px 0 0;flex-wrap:wrap"></div>' : "")
      + arriveRow(m)
      + "<label>" + tr("קשור ל") + '</label><div id="mlk" class="pm-bar" style="margin:0"></div>'
      + "<label>" + tr("לקוח") + '</label><input id="mc" list="calcl" value="' + esc(m.client) + '" placeholder="' + tr("לא חובה") + '"><datalist id="calcl">' + cl.slice(0, 3000).map(function (c) { return '<option value="' + esc(c) + '">'; }).join("") + "</datalist>"
      + (us.length ? "<label>" + tr("משתתפים מהצוות") + '</label><div class="pm-deps">' + us.map(function (u) {
        return '<label><input type="checkbox" value="' + esc(u.id) + '" data-n="' + esc(u.name) + '"' + (mine.indexOf(u.id) >= 0 ? " checked" : "") + "> " + esc(u.name) + "</label>"; }).join("") + "</div>" : "")
      + "<label>" + tr("משתתפים נוספים") + '</label><input id="mg" value="' + esc(m.guests) + '" placeholder="' + tr("שמות, טלפונים") + '">'
      + "<label>📲 " + tr("הזמנה ואישור בוואטסאפ") + '</label><div id="minv"></div><button class="pm-btn" data-ia="1" style="width:100%;margin-top:4px">＋ ' + tr("איש קשר להזמנה") + "</button>"
      + "<label>" + tr("הערות") + '</label><textarea id="mn" rows="3">' + esc(m.notes) + "</textarea>"
      + '<div class="pm-acts"><button class="pm-btn pri" data-s="1">' + tr("שמור") + '</button><button class="pm-btn" data-c="1">' + tr("ביטול") + "</button>"
      + (isNew ? "" : '<button class="pm-btn dang" data-del="1">🗑</button>') + "</div>";
    var ov = sheet(h);
    if (isNew) setTimeout(function () { $("#mt", ov).focus(); }, 50);
    var picked = { lat: m.lat, lng: m.lng, phone: m.phone }, link = m.link || null;
    var inv = (m.inv || []).map(function (p) { return JSON.parse(JSON.stringify(p)); });
    var drawInv = function () {
      $("#minv", ov).innerHTML = inv.map(function (p, i) {
        return '<div class="pm-bar" style="margin:4px 0 0"><span style="flex:1">' + INV_ICON[p.st || ""] + " " + esc(p.name) + ' <span class="pm-sub">' + esc(prettyPh(p.phone)) + (phWarn(p.phone) ? " " + phWarn(p.phone) : "") + "</span></span>"
          + '<button class="pm-btn dang" data-ix="' + i + '">✕</button></div>';
      }).join("");
    };
    var addInv = function (p) {
      if (!p || !p.phone) return;
      var k = waNum(p.phone);
      if (inv.some(function (x) { return waNum(x.phone) === k; })) return;
      inv.push({ name: p.name, phone: p.phone, st: "", at: 0, said: "", ans: 0 });
      drawInv();
    };
    drawInv();
    // the meeting's client goes on the list by itself (it can be removed)
    var clientToInv = function () {
      var c = $("#mc", ov).value.trim();
      if (!c || !S.phoneOf || inv.some(function (x) { return x.name === c; })) return;
      var ph = ""; try { ph = S.phoneOf(c) || ""; } catch (e) { }
      if (ph) addInv({ name: c, phone: ph });
    };
    $("#mc", ov).addEventListener("change", clientToInv);
    if (isNew) setTimeout(clientToInv, 0);
    var drawLink = function () {
      $("#mlk", ov).innerHTML = link ? '<span style="flex:1">' + linkIcon(link) + " " + esc(link.title) + '</span><button class="pm-btn dang" data-ul="1">✕</button>'
        : '<button class="pm-btn" data-lk="1" style="flex:1">🔗 ' + tr("קשר לקריאה / משימה / פרויקט") + "</button>";
    };
    drawLink();
    var drawMine = function () {
      var box = $("#mpl", ov);
      if (!box) return;
      var l = []; try { l = S.myPlaces() || []; } catch (e) { }
      box.innerHTML = l.map(function (p, i) { return '<button class="pm-btn" data-my="' + i + '">⭐ ' + esc(p.name) + "</button>"; }).join("")
        + '<button class="pm-btn" data-mym="1">' + (l.length ? "⚙️" : "⭐ " + tr("מקומות קבועים (בית, עבודה…)")) + "</button>";
    };
    drawMine();
    ov.__setLink = function (x) { link = x; drawLink(); };
    ov.__setPoint = function (la, lo, ad) { picked = { lat: la, lng: lo, phone: "" }; m.address = ad; };
    var read = function () {
      var t = $("#mh", ov).value.split(":"), dt = $("#md", ov).value.split("-");
      var st = new Date(+dt[0], +dt[1] - 1, +dt[2], +t[0] || 0, +t[1] || 0).getTime();
      m.title = $("#mt", ov).value.trim(); m.start = st; m.end = st + (+$("#mu", ov).value) * MIN;
      m.remind = +$("#mr", ov).value; if ($("#mv", ov)) { var av = +$("#mv", ov).value; if (av >= 0) m.arrive = av; else delete m.arrive; } m.client = $("#mc", ov).value.trim(); m.guests = $("#mg", ov).value.trim(); m.notes = $("#mn", ov).value.trim();
      var np = $("#mp", ov).value.trim(), na = $("#ma", ov).value.trim();
      if (na !== m.address) { picked.lat = 0; picked.lng = 0; }
      m.place = np; m.address = na; m.lat = picked.lat || 0; m.lng = picked.lng || 0; m.phone = picked.phone || "";
      if (link) m.link = { kind: link.kind, id: link.id || "", lid: link.lid || "", cid: link.cid || "", title: link.title }; else delete m.link;
      m.who = [];
      ov.querySelectorAll(".pm-deps input:checked").forEach(function (c) { m.who.push({ id: c.value, name: c.dataset.n }); });
      m.inv = inv;
    };
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      if (e.target.closest("[data-del]")) {
        if (confirm(tr("למחוק את הפגישה?"))) { S.remove(m.id); meetings = meetings.filter(function (x) { return x.id !== m.id; }); allMeetings = allMeetings.filter(function (x) { return x.id !== m.id; }); close(ov); draw(); }
        return;
      }
      if (e.target.closest("[data-ul]")) { link = null; drawLink(); return; }
      if (e.target.closest("[data-ia]")) { pickPerson(addInv); return; }
      var ix = e.target.closest("[data-ix]");
      if (ix) { inv.splice(+ix.dataset.ix, 1); drawInv(); return; }
      if (e.target.closest("[data-lk]")) {
        linkPicker(function (x) {
          link = x; drawLink();
          if (!$("#mc", ov).value && x.client) $("#mc", ov).value = x.client;
          if (!$("#mt", ov).value) $("#mt", ov).value = tr("פגישה: ") + x.title;
        });
        return;
      }
      var my = e.target.closest("[data-my]");
      if (my) {
        var p = (S.myPlaces() || [])[+my.dataset.my];
        if (p) { $("#mp", ov).value = p.name.replace(/^\S+\s/, ""); $("#ma", ov).value = p.address || ""; picked = { lat: p.lat, lng: p.lng, phone: "" }; m.address = p.address || ""; }
        return;
      }
      if (e.target.closest("[data-mym]")) { manageMine(drawMine); return; }
      if (e.target.closest("[data-mvd]")) {   // the chosen margin becomes the default of the phone
        var mv = $("#mv", ov), v = +mv.value;
        if (v < 0) v = leaveDef();
        S.setLeaveMargin(v);
        mv.options[0].textContent = tr("כרגיל") + " (" + (v ? v + tr(" דק'") : tr("בזמן")) + ")";
        mv.value = "-1";
        if (S.toast) S.toast(tr("ברירת המחדל: להגיע ") + (v ? v + tr(" דק' לפני") : tr("בדיוק בזמן")));
        return;
      }
      if (e.target.closest("[data-gm]")) {
        read();
        var put = function (v) {
          if (!v || v.error) return;
          var set = function () {
            $("#mp", ov).value = v.name || $("#mp", ov).value || v.address || ""; $("#ma", ov).value = v.address || ""; picked = { lat: v.lat, lng: v.lng, phone: "" };
            m.address = v.address || "";
          };
          if (!v.address && S.reverse) S.reverse(v.lat, v.lng, function (a) { v.address = a || ""; set(); }); else set();
        };
        if (S.pickGoogle) S.pickGoogle(put); else pasteMaps(put);
        return;
      }
      if (e.target.closest("[data-f]")) {
        read();
        finder(m, function (v) {
          $("#mp", ov).value = v.name; $("#ma", ov).value = v.address || ""; picked = { lat: v.lat, lng: v.lng, phone: v.phone || "" };
          m.address = v.address || "";
        }, false);
        return;
      }
      if (!e.target.closest("[data-s]")) return;
      read();
      if (!m.title) { $("#mt", ov).focus(); return; }
      m.updated = Date.now(); m.by = m.by || S.meId || ""; m.byName = m.byName || S.me || "";
      if (isNew) { meetings.push(m); allMeetings.push(m); }
      S.save(JSON.parse(JSON.stringify(m)));
      close(ov); draw();
      // invitations not sent yet (or the time / place changed): send them in WhatsApp
      if (invList(m).some(function (p) { return !p.st; }) || (!isNew && changed(m0, m) && invList(m).some(function (p) { return p.st; }))) {
        if (!isNew && changed(m0, m)) invList(m).forEach(function (p) { if (p.st) { p.st = ""; p.said = ""; } });
        invites(m);
        return;
      }
      // a meeting at a café / restaurant... without a chosen place: offer places nearby right away
      if (isNew && !m.lat && !m.address && typeOf(m.title + " " + m.notes + " " + m.place)) {
        finder(m, function (v) {
          m.place = v.name; m.address = v.address || ""; m.lat = v.lat; m.lng = v.lng; m.phone = v.phone || ""; m.updated = Date.now();
          S.save(JSON.parse(JSON.stringify(m))); draw();
        }, true);
      }
    };
  }

  // ------------------------------------------------------------------ find a place nearby (OpenStreetMap) + AI recommendation
  function finder(m, onPick, auto) {
    var type = typeOf(m.title + " " + m.notes + " " + m.place) || "cafe", radius = 1000, center = null, centerName = "", list = [], picks = {};
    // default: around the meeting's own place (when it has one), else the client's address, else here
    var hasMeet = !!(m.lat && m.lng);
    if (hasMeet) { center = [m.lat, m.lng]; centerName = m.place || m.address || tr("מיקום הפגישה"); }
    var h = "<h3>🔍 " + tr("מקום לפגישה") + "</h3>"
      + (auto ? '<div class="pm-sub" style="color:var(--pm-o);font-weight:700;margin-bottom:6px">💡 ' + tr("נראה שהפגישה ב") + typeName(type) + tr(" – הנה מקומות בסביבה.") + "</div>" : "")
      + "<label>" + tr("סוג מקום") + '</label><select id="ft">' + TYPES.map(function (x) { return '<option value="' + x[0] + '"' + (x[0] === type ? " selected" : "") + ">" + tr(x[1]) + "</option>"; }).join("") + "</select>"
      + '<input id="fq" placeholder="' + tr("מה מחפשים? (למשל: קופי בר, חומוס, צלם)") + '" style="margin-top:6px;display:none">'
      + "<label>" + tr("סביב") + '</label><select id="fc">'
      + (hasMeet ? '<option value="meet" selected>📅 ' + tr("מיקום הפגישה") + ": " + esc(m.place || m.address || "") + "</option>" : "")
      + (m.address && !hasMeet ? '<option value="addr" selected>📅 ' + tr("מיקום הפגישה") + ": " + esc(m.address) + "</option>" : "")
      + (m.client ? '<option value="client"' + (!hasMeet && !m.address ? " selected" : "") + ">👤 " + tr("הכתובת של ") + esc(m.client) + "</option>" : "")
      + '<option value="me"' + (!hasMeet && !m.address && !m.client ? " selected" : "") + ">📍 " + tr("המיקום שלי") + "</option>"
      + (S.myPlaces ? (S.myPlaces() || []).map(function (p, i) { return '<option value="my' + i + '">⭐ ' + esc(p.name) + "</option>"; }).join("") : "")
      + '<option value="typed">✍️ ' + tr("כתובת אחרת…") + "</option></select>"
      + '<input id="fa" placeholder="' + tr("עיר / רחוב") + '" style="margin-top:6px;display:none">'
      + "<label>" + tr("רדיוס") + '</label><div class="pm-seg" id="fr">' + RADII.map(function (r) { return '<button data-r="' + r + '" class="' + (r === radius ? "on" : "") + '">' + km(r) + "</button>"; }).join("") + "</div>"
      + '<div class="pm-acts" style="margin-top:8px"><button class="pm-btn pri" data-go="1">🔍 ' + tr("חפש") + "</button>"
      + (S.aiVenue ? '<button class="pm-btn" data-ai="1">🤖 ' + tr("המלצת AI") + "</button>" : "") + "</div>"
      + '<div id="fai"></div><div id="fl" style="margin-top:6px"></div>'
      + '<div class="pm-sub" style="margin-top:10px">' + tr("מקומות מ-Google Maps (כשהוגדר מפתח) או מ-OpenStreetMap. שעות ופרטים – כדאי לבדוק לפני.") + "</div>"
      + '<div class="pm-acts"><button class="pm-btn" data-c="1">' + tr("סגור") + "</button></div>";
    var ov = sheet(h);
    var fl = $("#fl", ov), fai = $("#fai", ov);
    $("#fc", ov).onchange = function () { $("#fa", ov).style.display = this.value === "typed" ? "" : "none"; center = null; };
    var setCenter = function (cb) {
      var how = $("#fc", ov).value;
      if (how.indexOf("my") === 0) { var mp = (S.myPlaces() || [])[+how.slice(2)]; if (mp) { center = [mp.lat, mp.lng]; centerName = mp.name; return cb(); } }
      if (how === "meet" && hasMeet) { center = [m.lat, m.lng]; centerName = m.place || m.address || tr("מיקום הפגישה"); return cb(); }
      if (center && how !== "typed") return cb();
      fl.innerHTML = '<div class="pm-sub">' + tr("מאתר…") + "</div>";
      var done = function (lat, lng, name) {
        if (lat == null) { fl.innerHTML = '<div class="pm-empty">' + (how === "me" ? tr("אין מיקום – אשר הרשאת מיקום או בחר כתובת") : tr("הכתובת לא נמצאה")) + "</div>"; return; }
        center = [lat, lng]; centerName = name; cb();
      };
      if (how === "me") S.locate(function (a, b) { done(a, b, tr("המיקום שלי")); });
      else {
        var addr = how === "client" ? m.client : how === "addr" ? m.address : $("#fa", ov).value.trim();
        if (!addr) { fl.innerHTML = '<div class="pm-sub">' + tr("כתוב כתובת") + "</div>"; return; }
        S.geocode(addr, function (a, b) { done(a, b, addr); });
      }
    };
    var widened = false;
    var draw2 = function () {
      if (!list.length) {
        var nx = RADII.filter(function (r) { return r > radius; })[0];
        if (nx && !widened) {   // nothing close: widen once by itself
          widened = true; radius = nx;
          ov.querySelectorAll("#fr button").forEach(function (x) { x.classList.toggle("on", +x.dataset.r === radius); });
          fl.innerHTML = '<div class="pm-sub">' + tr("לא נמצא קרוב – מרחיב ל-") + km(radius) + "…</div>";
          search();
          return;
        }
        fl.innerHTML = '<div class="pm-empty">' + tr("לא נמצאו מקומות ברדיוס הזה – נסה רדיוס גדול יותר או סוג מקום אחר.") + '<br><span class="pm-sub">' + tr("סביב: ") + esc(centerName)
          + (center ? " (" + center[0].toFixed(4) + ", " + center[1].toFixed(4) + ")" : "") + "</span></div>";
        return;
      }
      widened = false;
      var l = list.slice().sort(function (a, b) { return (picks[b.name] ? 1 : 0) - (picks[a.name] ? 1 : 0) || a.d - b.d; });
      fl.innerHTML = '<div class="pm-sub">' + list.length + tr(" מקומות ב-") + km(radius) + tr(" סביב ") + esc(centerName) + " · " + (src === "osm" ? "OpenStreetMap" : srcName || "OpenStreetMap") + "</div>" + l.slice(0, 40).map(function (v) {
        var i = list.indexOf(v);
        return '<div class="pm-card" style="cursor:default;' + (picks[v.name] ? "border-right-color:var(--pm-o)" : "") + '"><div class="t">' + (picks[v.name] ? "⭐ " : "") + esc(v.name) + ' <span class="pm-sub">· ' + km(v.d) + "</span></div>"
          + '<div class="pm-sub">' + (v.rating ? "⭐ " + v.rating + (v.votes ? " (" + v.votes + ")" : "") + (v.open === true ? " · 🟢 " + tr("פתוח עכשיו") : v.open === false ? " · 🔴 " + tr("סגור עכשיו") : "") + "<br>" : "")
          + (v.address ? "📍 " + esc(v.address) + "<br>" : "") + (v.cuisine ? "🍴 " + esc(v.cuisine) + " · " : "") + (v.hours ? "🕒 " + esc(v.hours) : "")
          + (picks[v.name] ? '<br><b style="color:var(--pm-o)">🤖 ' + esc(picks[v.name]) + "</b>" : "") + "</div>"
          + '<div class="pm-bar" style="margin:8px 0 0;flex-wrap:wrap"><button class="pm-btn pri" data-pick="' + i + '">✓ ' + tr("בחר") + "</button>"
          + '<a class="pm-btn" href="https://waze.com/ul?ll=' + v.lat + "," + v.lng + '&navigate=yes" target="_blank" rel="noopener" style="text-decoration:none">🧭</a>'
          + (v.phone ? '<a class="pm-btn" href="tel:' + esc(v.phone) + '" style="text-decoration:none">📞</a>' : "")
          + (v.site ? '<a class="pm-btn" href="' + esc(/^https?:/.test(v.site) ? v.site : "https://" + v.site) + '" target="_blank" rel="noopener" style="text-decoration:none">🌐</a>' : "") + "</div></div>";
      }).join("");
    };
    var src = "", srcName = "";
    var freeText = function () { var f = $("#fq", ov); return f ? f.value.trim() : ""; };
    var search = function (then) {
      setCenter(function () {
        fl.innerHTML = '<div class="pm-sub">' + tr("מחפש מקומות…") + "</div>";
        if (S.places && src !== "osm") {
          var tt = TYPES.filter(function (x) { return x[0] === type; })[0];
          if (type === "free" && !freeText()) { fl.innerHTML = '<div class="pm-sub">' + tr("כתוב מה מחפשים") + "</div>"; return; }
          S.places({ text: (m.title + " " + m.notes).trim().slice(0, 300), type: type, lat: center[0], lng: center[1], radius: radius, lang: S.lang || "he",
            q: gQuery(tt, freeText()), osm: oFilter(tt, freeText()) }, function (r) {
            if (!r || r.error) { src = "osm"; osm(then); return; }   // the server failed -> OpenStreetMap from here
            srcName = r.source === "osm" ? "OpenStreetMap" : "Google Maps";
            list = (r.places || []).map(function (v) { v.d = dist(center[0], center[1], v.lat, v.lng); return v; }).filter(function (v) { return v.d <= radius * 1.15; });
            picks = {};
            draw2();
            if (then) then();
          });
          return;
        }
        osm(then);
      });
    };
    var osm = function (then) {
      (function () {
        var t = TYPES.filter(function (x) { return x[0] === type; })[0];
        if (type === "free" && !freeText()) { fl.innerHTML = '<div class="pm-sub">' + tr("כתוב מה מחפשים") + "</div>"; return; }
        var q = "[out:json][timeout:20];nwr" + oFilter(t, freeText()) + '["name"](around:' + radius + "," + center[0] + "," + center[1] + ");out center 120;";
        overpass(q)
          .then(function (j) {
            list = (j.elements || []).map(function (e) {
              var g = e.tags || {}, la = e.lat || (e.center && e.center.lat), lo = e.lon || (e.center && e.center.lon);
              var addr = [g["addr:street"] ? g["addr:street"] + (g["addr:housenumber"] ? " " + g["addr:housenumber"] : "") : "", g["addr:city"] || ""].filter(Boolean).join(", ");
              return { name: g["name:" + (S.lang || "he")] || g.name, lat: la, lng: lo, d: dist(center[0], center[1], la, lo), address: addr, phone: g.phone || g["contact:phone"] || "",
                site: g.website || g["contact:website"] || "", hours: g.opening_hours || "", cuisine: g.cuisine ? g.cuisine.replace(/;/g, ", ") : "", kosher: g["diet:kosher"] || "" };
            }).filter(function (v) { return v.name && v.lat; });
            picks = {};
            draw2();
            if (then) then();
          })
          .catch(function () { fl.innerHTML = '<div class="pm-empty">' + tr("החיפוש במפה נכשל – בדוק חיבור ונסה שוב") + "</div>"; });
      })();
    };
    var ai = function () {
      if (!list.length) { search(ai); return; }
      var b = $("[data-ai]", ov);
      if (b) { b.disabled = true; b.textContent = "🤖 " + tr("ממליץ… (עד דקה)"); }
      var cands = list.slice().sort(function (a, b) { return a.d - b.d; }).slice(0, 25).map(function (v) {
        return { n: v.name, d: Math.round(v.d), a: v.address, c: v.cuisine, h: v.hours, k: v.kosher, w: v.site, r: v.rating || undefined, v: v.votes || undefined };
      });
      S.aiVenue({ text: (m.title + " " + m.notes).trim(), type: typeName(type), area: centerName, cands: JSON.stringify(cands), lang: S.lang || "he" }, function (r) {
        if (b) { b.disabled = false; b.textContent = "🤖 " + tr("המלצת AI"); }
        if (!r || r.error) { fai.innerHTML = '<div class="pm-sub" style="margin-top:6px">' + (r && r.error === "daily_limit" ? tr("הגעתם לתקרת החיפושים היומית") : r && r.error === "not_configured" ? tr("המלצת ה-AI עוד לא הוגדרה (חסר מפתח API)") : tr("ההמלצה נכשלה")) + "</div>"; return; }
        picks = {};
        (r.picks || []).forEach(function (p) { picks[p.name] = p.why; });
        fai.innerHTML = (r.picks || []).length ? '<div class="pm-sub" style="margin-top:8px;color:var(--pm-o)">🤖 ' + tr("המלצות ה-AI מסומנות ⭐ ומופיעות ראשונות.") + "</div>" : '<div class="pm-sub">' + tr("אין המלצה מיוחדת – כל המקומות ברשימה.") + "</div>";
        draw2();
      });
    };
    ov.onclick = function (e) {
      if (e.target === ov || e.target.closest("[data-c]")) { close(ov); return; }
      var r = e.target.closest("[data-r]");
      if (r) { radius = +r.dataset.r; widened = true; ov.querySelectorAll("#fr button").forEach(function (x) { x.classList.toggle("on", x === r); }); if (center) search(); return; }
      if (e.target.closest("[data-go]")) { type = $("#ft", ov).value; if ($("#fc", ov).value === "typed") center = null; src = ""; widened = false; search(); return; }
      if (e.target.closest("[data-ai]")) { type = $("#ft", ov).value; ai(); return; }
      var p = e.target.closest("[data-pick]");
      if (p) {
        var v = list[+p.dataset.pick];
        if (v.address || !S.reverse) { onPick(v); close(ov); return; }
        p.disabled = true; p.textContent = tr("מאתר כתובת…");
        S.reverse(v.lat, v.lng, function (a) {   // map places often have no address: look it up from the coordinates
          v.address = a || "";
          onPick(v); close(ov);
        });
      }
    };
    $("#ft", ov).onchange = function () {
      type = this.value;
      $("#fq", ov).style.display = type === "free" ? "" : "none";
      if (type === "free") { $("#fq", ov).focus(); return; }
      if (center) search();
    };
    $("#fq", ov).onkeydown = function (e) { if (e.key === "Enter") { src = ""; widened = false; search(); } };
    if (auto) search(S.aiVenue && S.aiAuto && S.aiAuto() ? ai : null);
  }

  // ------------------------------------------------------------------ public
  window.CAL = {
    init: function (store) {
      S = store; if (window.PM) PM.css();
      try { scope = localStorage.getItem("cal_scope") === "mine" ? "mine" : "all"; } catch (e) { scope = "all"; }
    },
    setMeetings: function (list) {
      allMeetings = (list || []).filter(function (m) { return m && m.id && !m.deleted; });
      applyScope();
      if (root && root.isConnected && !document.querySelector(".pm-ov")) draw();
    },
    /** Events of the other calendars: [{id, start, end, title, loc, src, ...}]. */
    setExternal: function (list) {
      ext = (list || []).map(function (x) { return { id: "x" + x.id, ext: true, start: x.start, end: x.end, title: x.title, place: x.loc, from: x.src, raw: x }; });
      if (root && root.isConnected && !document.querySelector(".pm-ov")) draw();
    },
    render: function (el) { root = el; draw(); },
    /** Only today's meetings (the "today's meetings" tile on the field home screen). */
    today: function () { view = "today"; dayPick = null; if (root) draw(); },
    detach: function () { root = null; },
    /** A new meeting from a ticket / task / project: pre = {title, client, notes, link}. */
    newMeeting: function (pre) {
      pre = pre || {};
      var base = Math.ceil((Date.now() + 30 * MIN) / (30 * MIN)) * 30 * MIN;
      edit(null);
      setTimeout(function () {
        var ov = document.querySelectorAll(".pm-ov"), o = ov[ov.length - 1];
        if (!o) return;
        if (pre.title) $("#mt", o).value = pre.title;
        if (pre.client) $("#mc", o).value = pre.client;
        if (pre.notes) $("#mn", o).value = pre.notes;
        if (pre.place) $("#mp", o).value = pre.place;
        if (pre.address) $("#ma", o).value = pre.address;
        if (pre.lat && o.__setPoint) o.__setPoint(pre.lat, pre.lng, pre.address || "");
        if (pre.start) {
          var d = new Date(pre.start);
          $("#md", o).value = d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate());
          $("#mh", o).value = hm(pre.start);
        }
        if (pre.dur) {
          var sel = $("#mu", o), v = String(pre.dur);
          if (![].some.call(sel.options, function (x) { return x.value === v; })) { var op = document.createElement("option"); op.value = v; op.textContent = v + tr(" דק'"); sel.appendChild(op); }
          sel.value = v;
        }
        if (pre.link && o.__setLink) o.__setLink(pre.link);
      }, 30);
    },
    voice: function () { if (S.listen) voice(); },
    /** Text shared from WhatsApp: choose a new meeting or an existing one; fromText: straight to a new meeting. */
    pasteText: function (t) { pasteText(t); },
    fromText: function (t) { fromText(String(t || ""), true); },
    /** A location opened from a WhatsApp chat: at = {place, address, lat, lng, client}; the AI reads the chat for the day and time. */
    fromChat: function (t, at) { t = String(t || ""); if (t.trim()) fromText(t, true, at || {}); else CAL.newMeeting(at || {}); },
    /** "I left": the arrival time to the participants (from the notification before the meeting). */
    /** Opens one meeting (from a ticket's / client's linked list). */
    open: function (id) { for (var i = 0; i < meetings.length; i++) if (meetings[i].id === id) { show(meetings[i]); return true; } return false; },
    leave: function (id) { for (var i = 0; i < meetings.length; i++) if (meetings[i].id === id) { leave(meetings[i]); return true; } return false; },
    back: function () { var o = document.querySelectorAll(".pm-ov"); if (o.length) { close(o[o.length - 1]); return true; } return false; },
    typeOf: typeOf,
    jewish: jewish,
    /** The host's functions (links / openLink are shared with the reminders). */
    host: function () { return S; },
    placeIn: placeIn
  };
})();
