// On IT for Windows – loaded by index.html only inside the Windows app (window.onitDesktop):
// a toolbar and a status bar, menu / shortcut commands, desktop notifications on new tickets,
// and the client agent: the Excel / Access file on this PC uploaded to the team cloud (orgs/{org}/clients),
// in the same format and with the same ids as the Android app.
import { doc, getDoc, getDocs, collection, updateDoc, writeBatch, serverTimestamp, onSnapshot, query, where, setDoc, addDoc, deleteDoc, orderBy, limit, startAfter, deleteField }
  from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { getApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import { getFunctions, httpsCallable } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-functions.js";
const callFn = (name, data) => httpsCallable(getFunctions(getApp(), "europe-west1"), name, { timeout: 300000 })(data).then(r => r.data);
/** A Google Drive link (file / folder / sheet) or a bare id -> the id. */
const driveId = s => { const t = String(s || "").trim(); const m = t.match(/\/(?:d|folders)\/([\w-]{20,})/) || t.match(/[?&]id=([\w-]{20,})/) || t.match(/^([\w-]{20,})$/); return m ? m[1] : ""; };

const D = window.onitDesktop;
const DESK_VER = "26.12-8";   // shown in the monitoring screen: which version of the screens is loaded
let H = null, agentState = { status: "off", text: "כבוי" }, ver = "";

export function init(hooks) {
  H = hooks;
  if (!D || document.getElementById("deskBar")) return;
  D.info().then(i => { ver = i.version; status(); }).catch(() => {});
  style();
  toolbar();
  statusBar();
  addrSetup();   // 🏷️ right click on a MAC / IP copies it, left click opens the monitoring on it
  window.onitDeskClient = clientExtra;   // 👤 the client's card: everything about the client (index.html calls it when a card opens)
  D.onCommand(onCommand);
  if (D.linkTake) D.linkTake().then(l => { if (l) onCommand(l); }).catch(() => {});   // the app was started by a link
  // ⚡ the Windows actions in the general search ("סוכן לקוחות" + Enter opens the agent)
  if (H.searchActs) H.searchActs([
    ["🗂️ סוכן לקוחות", "סוכן לקוחות קובץ הלקוחות אקסס access אקסל excel סנכרון מחשב", () => agentDialog()],
    ["📡 טבלת רשת (MAC)", "טבלה רשת מק mac בעלים horizen אקסל excel גיליון", () => agentDialog()],
    ["🗺️ מפות נתבים", "מפה מפות נתב נתבים דיירים", () => agentDialog()],
    ["🛰️ ניטור", "ניטור ציוד מכשירים ניתוק ניתוקים סריקה סריקת רשת", () => monDialog()],
    ["❓ MAC לא מזוהים", "מק mac לא מזוהים דוח", () => macDeltaDialog()],
    ["🖥️ מסך פיקוד", "מסך פיקוד צוות", () => D.openCommand()]
  ]);
  D.agent.onState(s => { agentState = s; status(); });
  D.agent.onRows(rows => upload(rows).then(() => netUpload()).then(() => mapUpload()).catch(e => state("error", "ההעלאה נכשלה: " + (e.code || e.message))));
  if (D.map) D.map.onChange(() => mapUpload().catch(() => {}));
  D.agent.get().then(a => { if (a.state) agentState = a.state; status(); if (a.on) D.agent.now(); }).catch(() => {});
  watchNew();
  monInit();
  setTimeout(status, 2500);
  window.addEventListener("online", status);
  window.addEventListener("offline", status);
  setInterval(status, 30000);
}

// ---------------------------------------------------------------- toolbar and status bar
function style() {
  const s = document.createElement("style");
  s.textContent = `
  #deskBar { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; margin: 6px 0 2px; }
  #deskBar button { background: var(--surface2); color: var(--text); border: 1px solid var(--line); border-radius: 8px; padding: 5px 10px;
    font-size: 13px; cursor: pointer; font-family: inherit; white-space: nowrap; }
  #deskBar button:hover { border-color: var(--mint); }
  #deskBar button.main { background: var(--mint); color: #0D1117; border-color: var(--mint); font-weight: 700; }
  #deskBar .k { opacity: .6; font-size: 11px; margin-inline-start: 4px; }
  #deskBar .sp { flex: 1; }
  /* the history box is a .field, where a <b> is a label on its own line: here it is plain bold text inside the sentence */
  .field.tx b, #monHist .field b { display: inline; color: inherit; font-size: inherit; font-weight: 700; }
  #deskStatus { position: fixed; bottom: 0; left: 0; right: 0; height: 26px; display: flex; gap: 16px; align-items: center; padding: 0 12px;
    background: var(--surface); border-top: 1px solid var(--line); color: var(--muted); font-size: 12px; z-index: 7; }
  #deskStatus b { color: var(--text); font-weight: 600; }
  #deskStatus .ag { cursor: pointer; }
  .fab { bottom: 44px !important; }
  main { padding-bottom: 110px !important; }
  @media (min-width: 1000px) { main { max-width: 1100px; } }`;
  document.head.appendChild(s);
}

function toolbar() {
  const bar = document.createElement("div");
  bar.id = "deskBar";
  bar.innerHTML = `<button class="main" data-c="newTicket">➕ קריאה חדשה<span class="k">Ctrl+N</span></button>
    <button data-c="newTask">✅ משימה<span class="k">Ctrl+Shift+N</span></button>
    <button data-c="search">🔎 חיפוש<span class="k">Ctrl+F</span></button>
    <button data-c="cmd">🖥️ מסך פיקוד<span class="k">Ctrl+Shift+D</span></button>
    <span class="sp"></span>
    <button data-c="plat" id="dkPlat" style="display:none">👑 ניהול הפלטפורמה<span class="k">Ctrl+Shift+P</span></button>
    <button data-c="mon">🛰️ ניטור</button>
    <button data-c="agent">🗂️ סוכן לקוחות</button>
    <button data-c="reload" title="F5">🔄</button>`;
  if (H.agent) bar.innerHTML = `<button class="main" data-c="mon">🛰️ ניטור</button><span class="sp"></span><button data-c="reload" title="F5">🔄</button>`;   // a monitoring agent: nothing else
  const tabs = document.getElementById("tabs");
  tabs.parentNode.insertBefore(bar, tabs);
  // 🧾 the monitoring button only when the monitoring is in the organisation's plan (the plan arrives a moment after sign-in)
  const monBtn = () => { const b = bar.querySelector('[data-c="mon"]'); if (b && !H.agent && H.monOn) b.style.display = H.monOn() ? "" : "none"; };
  monBtn(); [1500, 5000, 15000].forEach(ms => setTimeout(monBtn, ms));
  bar.querySelectorAll("[data-c]").forEach(b => b.onclick = () => {
    const c = b.dataset.c;
    if (c === "mon" && !H.agent && H.monOn && !H.monOn()) { H.toast("🛰️ הניטור לא כלול במסלול של הארגון"); return; }
    if (c === "cmd") D.openCommand();
    else if (c === "plat") D.openPlatform("a.html?tab=count");
    else if (c === "reload") location.reload();
    else if (c === "search") onCommand({ cmd: "tab", arg: "search" });
    else onCommand({ cmd: c });
  });
}

function statusBar() {
  const el = document.createElement("div");
  el.id = "deskStatus";
  document.body.appendChild(el);
  status();
}

function status() {
  const pb = document.getElementById("dkPlat");   // the platform owner (owner of Beki Projects) only
  if (pb && H) pb.style.display = H.isRealOwner() && H.org() === "beki" && D.openPlatform ? "" : "none";
  const el = document.getElementById("deskStatus"); if (!el || !H) return;
  const me = H.me(), dot = { ok: "🟢", busy: "🔄", error: "🔴", wait: "🟠", off: "⚪" }[agentState.status] || "⚪";
  el.innerHTML = `<span>${navigator.onLine ? "🟢 מחובר" : "🔴 אין אינטרנט"}${me ? ": <b>" + H.esc(me.displayName || me.email) + "</b>" : ""}</span>
    <span>🏢 <b>${H.esc(H.orgName() || "")}</b></span>
    <span class="ag" id="dsAgent" title="הגדרות הסוכן">🗂️ סוכן לקוחות: ${dot} <b>${H.esc(agentState.text || "כבוי")}</b>${agentState.at ? " · " + new Date(agentState.at).toLocaleTimeString("he-IL", { hour: "2-digit", minute: "2-digit" }) : ""}</span>
    ${monSummary()}
    <span style="margin-inline-start:auto">On IT ל-Windows ${H.esc(ver)}</span>`;
  const a = document.getElementById("dsAgent"); if (a) a.onclick = agentDialog;
  const mn = document.getElementById("dsMon"); if (mn) mn.onclick = monDialog;
}

function state(s, text) { agentState = { ...agentState, status: s, text, at: Date.now() }; D.agent.state(agentState); status(); }

// ---------------------------------------------------------------- 🏷️ every MAC / IP written anywhere (26.12-3)
// Right click on an address copies it; left click opens the monitoring on it. No screen marks its addresses: the text under
// the pointer is read, so it also covers screens added later. Inside the monitoring list and the disconnections report the
// left click keeps its own meaning (choosing the row / opening the device's history); typing fields are left alone.
const ADDR_RE = /(?:[0-9A-Fa-f]{2}[:\-]){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{4}\.){2}[0-9A-Fa-f]{4}|(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])/g;
/** The addresses written in a text: [{ a, i (where it starts) }] - a MAC with separators, or an IPv4 with every part up to 255. */
export function addrsIn(text) {
  const out = []; let m; ADDR_RE.lastIndex = 0;
  while ((m = ADDR_RE.exec(String(text || "")))) {
    if (/^\d{1,3}(\.\d{1,3}){3}$/.test(m[0]) && m[0].split(".").some(x => +x > 255)) continue;
    out.push({ a: m[0], i: m.index });
  }
  return out;
}
/** The address the pointer is on ("" when it is on none): the very characters under it, not merely the same line or cell. */
function addrAt(e) {
  const t = e.target;
  if (!t || !t.closest || t.closest("input, textarea, select, [contenteditable]")) return "";
  const r = document.caretRangeFromPoint ? document.caretRangeFromPoint(e.clientX, e.clientY) : null;
  const node = r && r.startContainer;
  if (!node || node.nodeType !== 3 || !t.contains(node)) return "";
  for (const x of addrsIn(node.nodeValue)) {
    if (r.startOffset < x.i || r.startOffset > x.i + x.a.length) continue;
    const box = document.createRange(); box.setStart(node, x.i); box.setEnd(node, x.i + x.a.length);
    if ([...box.getClientRects()].some(q => e.clientX >= q.left - 3 && e.clientX <= q.right + 3 && e.clientY >= q.top - 3 && e.clientY <= q.bottom + 3)) return x.a;
  }
  return "";
}
function addrSetup() {
  if (window.__onitAddr) return; window.__onitAddr = true;
  document.addEventListener("contextmenu", e => {
    const a = addrAt(e); if (!a) return;
    e.preventDefault();   // a row's own menu still opens (the monitoring list); the address is copied either way
    navigator.clipboard.writeText(a).then(() => H && H.toast("📋 הועתק: " + a)).catch(() => H && H.toast("ההעתקה נכשלה"));
  }, true);
  document.addEventListener("click", e => {
    if (e.button !== 0 || e.ctrlKey || e.shiftKey || e.metaKey || e.altKey || !H || !D || !D.mon) return;
    const t = e.target;
    if (!t || !t.closest || t.closest("a, button, label, #rpOut, #monHist")) return;
    if (String(window.getSelection ? window.getSelection() : "").trim()) return;   // marking text with the mouse is not a click on it
    const a = addrAt(e); if (!a) return;
    if (H.monOn && !H.agent && !H.monOn()) return;
    // already in the monitoring list: the row's device - its history opens above the list (the row is chosen as usual)
    const tr = t.closest("#monList tr[data-id]");
    if (tr) { const d = monDevs.find(x => x.id === tr.dataset.id); if (d) monHistory(d); return; }
    e.preventDefault(); e.stopPropagation();
    document.querySelectorAll("[data-netbox], #mdCtx").forEach(x => x.remove());
    onCommand({ cmd: "mon", arg: a });
    if (!monDevs.some(d => monFindOk(d, a))) H.toast("אין בניטור מכשיר עם הכתובת " + a);
  }, true);
}

// ---------------------------------------------------------------- 👤 the client's panel (26.12-5 · Windows 1.9.29)
// A client's card on Windows shows everything known about the client: the links, the client's equipment in the monitoring,
// the network-table records, and what the Access file on this PC holds about them (the person's row, subscriptions, the
// network point, the equipment and what is behind it) - read from the file when the card opens, never uploaded.
const ACC_TITLES = { "מנויים": "📺 מנויים", "נקודות_רשת": "🔌 נקודת הרשת", "ציוד_תחקור": "🔬 ציוד שתוחקר", "ציוד_מאחורי": "📶 מכשירים מאחורי הנתב",
  "MAC_בטבלה_ולא_נראו": "⚠️ בטבלת הרשת, ולא נראה ברשת", "MAC_לא_מזוהים": "❓ MAC לא מזוהים", "תושבים": "👥 עוד תושבים באותה נקודת רשת" };
const cliNameKey = x => String(x || "").toLowerCase().replace(/["'`׳״.,()\-_/\\]+/g, " ").split(/\s+/).filter(Boolean).sort().join(" ");
function cliVal(x) {
  const v = String(x.v || "");
  if (x.s) return `<span data-sec="${H.esc(v)}" style="cursor:pointer" title="לחיצה מציגה">•••••• 👁</span>`;
  if (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)) return `<a href="mailto:${H.esc(v)}">${H.esc(v)}</a>`;
  if (/^https?:\/\/\S+$/i.test(v)) return `<a href="${H.esc(v)}" target="_blank" rel="noopener">${H.esc(v)}</a>`;
  return /^[\x20-\x7e]+$/.test(v) ? `<span dir="ltr" style="unicode-bidi:isolate">${H.esc(v)}</span>` : H.esc(v);
}
/** the folded sections of the client's panel: each remembers whether it was left open (for every client) */
function cxWire(root) {
  root.querySelectorAll("details[data-cx]").forEach(d => {
    try { d.open = localStorage.getItem("cx_" + d.dataset.cx) === "1"; } catch (e) { }
    d.ontoggle = () => { try { localStorage.setItem("cx_" + d.dataset.cx, d.open ? "1" : "0"); } catch (e) { } };
  });
}
const cliRow = f => `<div class="field" style="margin:6px 0">${f.map(x => `<b>${H.esc(String(x.h).replace(/_/g, " "))}</b>${cliVal(x)}`).join("<br>")}</div>`;
async function clientExtra(c, body) {
  if (!c || !body || !H) return;
  const old = document.getElementById("cliX"); if (old) old.remove();
  const box = document.createElement("div"); box.id = "cliX"; body.appendChild(box);
  const alive = () => document.getElementById("cliX") === box;
  netListen();
  let rel = null;
  const draw = () => {
    if (!alive()) return;
    const macs = new Set(((rel && rel.macs) || []).map(macK));
    (c.f || []).forEach(x => addrsIn(x.v).forEach(a => { const k = macK(a.a); if (k.length === 12 && /[:\-]/.test(a.a)) macs.add(k); }));
    const ck = cliNameKey(c.n);
    // the network-table records: by the client's MAC addresses, or the client's name as the owner
    const recs = Object.entries(netRecs).filter(([id, r]) => !r.aliasOf && (macs.has(id) || (ck && cliNameKey(r.owner) === ck))).slice(0, 12);
    recs.forEach(([id]) => macs.add(id));
    const devs = monDevs.filter(d => (d.client && cliNameKey(d.client) === ck) || macs.has(macK(d.mac)));
    devs.forEach(d => { const k = macK(d.mac); if (k.length === 12) macs.add(k); });
    const mails = [...new Set((c.f || []).concat((rel && rel.fields) || []).map(x => String(x.v || "")).filter(v => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)))];
    const dot = d => d.on === false ? "⏸️" : d.st === "up" ? "🟢" : d.st === "slow" ? "🟠" : d.st === "down" ? "🔴" : d.st === "away" ? "💤" : "⚪";
    const links = [
      rel && rel.open && D.access && D.access.showRow ? `<button class="btn small" data-xacc>📂 הכרטיס ב-Access</button>` : "",
      ...[...macs].slice(0, 4).map(k => `<button class="btn small ghost" data-xmon="${H.esc(prettyMac(k))}" title="הניטור על המכשיר, עם ההיסטוריה שלו">🛰️ ${H.esc(prettyMac(k))}</button>`),
      ...devs.filter(d => d.check !== "fdb" || d.ipNow).slice(0, 3).map(d => `<button class="btn small ghost" data-xadm="${H.esc(d.id)}" title="כניסה לממשק הניהול של המכשיר">🌐 ${H.esc(d.name || d.host)}</button>`),
      ...mails.slice(0, 2).map(m => `<a class="btn small ghost" href="mailto:${H.esc(m)}">✉️ ${H.esc(m)}</a>`)
    ].filter(Boolean);
    // 26.12-7: everything here is folded (the tickets' history above stays in view); what was opened stays open for the next client
    const fold = (key, title, html) => html ? `<details class="mg" data-cx="${H.esc(key)}" style="margin-top:8px"><summary>${title}</summary>${html}</details>` : "";
    const bad = devs.filter(d => d.on !== false && d.st === "down").length, slow = devs.filter(d => d.on !== false && d.st === "slow").length;
    const accHtml = !rel ? (D.access && D.access.related ? `<div class="sub" style="margin-top:8px">⏳ קורא את קובץ ה-Access…</div>` : `<div class="sub" style="margin-top:8px">כדי לראות כאן גם את המנויים והציוד מקובץ ה-Access צריך לעדכן את On IT ל-Windows לגרסה 1.9.29 ומעלה.</div>`)
      : rel.error ? (rel.error === "nofile" ? "" : `<div class="sub" style="margin-top:8px">קובץ ה-Access לא נקרא: ${H.esc(rel.error)}</div>`)
      : !rel.found ? `<div class="sub" style="margin-top:8px">הלקוח לא נמצא בקובץ ה-Access (${H.esc(rel.file || "")}) – לא לפי השם ולא לפי הטלפון.</div>`
      : fold("acc:" + rel.table, `📋 ${H.esc(String(rel.table).replace(/_/g, " "))} · ${H.esc(rel.file || "")}`, cliRow(rel.fields)) +
        rel.sections.map(sec => fold("acc:" + sec.table + (sec.same ? "*" : ""), `${H.esc(sec.same ? ACC_TITLES["תושבים"] : ACC_TITLES[sec.table] || String(sec.table).replace(/_/g, " "))} (${sec.rows.length + (sec.more || 0)})`,
          (sec.same ? `<div class="field" style="margin:6px 0">${sec.rows.map(r => H.esc(r[0].v)).join(" · ")}</div>` : sec.rows.map(cliRow).join("")) + (sec.more ? `<div class="sub">ועוד ${sec.more}…</div>` : ""))).join("");
    box.innerHTML = fold("links", `🔗 קישורים (${links.length})`, links.length ? `<div class="row" style="flex-wrap:wrap;gap:6px;margin-top:6px">${links.join("")}</div>` : "")
      + fold("mon", `🛰️ ציוד בניטור (${devs.length})${bad ? ` · <span style="color:#f55">🔴 ${bad} לא מגיב</span>` : ""}${slow ? ` · <span style="color:#fb3">🟠 ${slow} איטי</span>` : ""}`, devs.map(d => `<div class="field" style="margin:6px 0">${dot(d)} <b>${H.esc(d.name || d.host)}</b>${d.model ? ` <span class="sub">· ${H.esc(d.model)}</span>` : ""}
          <div class="sub" style="direction:ltr;text-align:right">${H.esc([d.mac, d.check === "fdb" ? d.ipNow : d.host].filter(Boolean).join(" · "))}</div>
          <div class="sub">${d.st === "down" ? `<b style="color:#f55">לא מגיב ${ago(d.since).replace("לפני ", "")}</b>` : d.st === "slow" ? `<b style="color:#fb3">איטי</b>` : d.st === "up" ? "תקין · נבדק " + ago(d.at) : "עוד לא נבדק"}</div></div>`).join(""))
      + fold("net", `📡 טבלת הרשת / מפת הנתבים (${recs.length})`, recs.map(([id, r]) => `<div class="field" data-xnet="${H.esc(id)}" style="margin:6px 0;cursor:pointer" title="כל פרטי הרשת של הרשומה">📡 ${H.esc(netWho(r))}<div class="sub" style="direction:ltr;text-align:right">${H.esc(r.mac || prettyMac(id))}</div></div>`).join(""))
      + accHtml;
    cxWire(body);
    const xa = box.querySelector("[data-xacc]");
    if (xa) xa.onclick = async () => { H.toast("📂 פותח ב-Access…"); const r = await D.access.showRow(rel.open).catch(e => ({ error: String(e.message || e) })); H.toast(r && r.ok ? "📂 Access: כרטיס תושב" : r && r.error === "noforms" ? "בקובץ אין את דפי הניווט – להריץ build-forms.cmd" : r && r.error === "noaccess" ? "Microsoft Access לא מותקן במחשב הזה" : r && r.error === "notfound" ? "הרשומה לא נמצאה בקובץ" : "❌ Access: " + ((r && r.error) || "?")); };
    box.querySelectorAll("[data-xmon]").forEach(b => b.onclick = () => onCommand({ cmd: "mon", arg: b.dataset.xmon }));
    box.querySelectorAll("[data-xadm]").forEach(b => b.onclick = () => adminOpen(monDevs.find(d => d.id === b.dataset.xadm)));
    box.querySelectorAll("[data-xnet]").forEach(b => b.onclick = e => { if (addrAt(e)) return; netShow(netRecs[b.dataset.xnet]); });
    box.querySelectorAll("[data-sec]").forEach(b => b.onclick = () => { b.textContent = b.dataset.sec; b.style.cursor = ""; b.onclick = null; });
  };
  draw();
  if (D.access && D.access.related) {
    rel = await D.access.related({ name: c.n, phone: c.ph || "" }).catch(e => ({ error: String(e.message || e) }));
    draw();
  }
}

// ---------------------------------------------------------------- commands from the menu / tray / command center
function onCommand(c) {
  if (!H || !c) return;
  if (c.cmd === "newTicket") H.newTicket();
  else if (c.cmd === "newTask") { H.goTab("tasks"); H.newTask(); }
  else if (c.cmd === "tab") H.goTab(c.arg);
  else if (c.cmd === "agent") agentDialog();
  else if (c.cmd === "mon") {
    // 🔗 a link from outside (onit://mon?q=<MAC / IP>, e.g. a click in an Access form): the list opens on that device, every filter off
    if (c.arg) { monFind = String(c.arg).slice(0, 40); monStF = ""; monSwF = ""; monFilter = ""; monSiteF = ""; }
    const hd = c.arg ? monByAddr(c.arg) : null;
    if (!hd) monHistDev = "";
    monDialog();
    if (hd) monHistory(hd);   // 📜 26.12-4: the device's monitoring history, open in the monitoring window
  }
  else if (c.cmd === "ticket") openWhenReady(c.arg, 0);
}
function openWhenReady(id, n) {
  if (H.tickets().some(t => t.id === id)) { H.goTab("tickets"); H.openTicket(id); return; }
  if (n < 20) setTimeout(() => openWhenReady(id, n + 1), 300); else H.toast("הקריאה לא זמינה בחשבון הזה");
}

// ---------------------------------------------------------------- desktop notifications on new tickets
function watchNew() {
  let seen = null;
  setInterval(() => {
    const l = H.tickets();
    if (!l.length && !seen) return;
    if (!seen) { seen = new Set(l.map(t => t.id)); return; }
    const me = H.me();
    l.forEach(t => {
      if (seen.has(t.id)) return;
      seen.add(t.id);
      if (t.status === "Closed" || (t.updatedBy && me && t.updatedBy === me.uid)) return;   // my own new ticket
      if (!H.isAdmin() && t.assigneeUid !== (me && me.uid)) return;
      try {
        const n = new Notification(`🆕 קריאה חדשה${t.priority === "Urgent" ? " – דחוף" : ""}`, { body: `${t.source === "whatsapp" ? "🤖 " : ""}${t.title || ""} · ${t.clientName || ""}`, tag: t.id });
        n.onclick = () => { window.focus(); H.goTab("tickets"); H.openTicket(t.id); };
      } catch (e) { }
    });
  }, 4000);
}

// ---------------------------------------------------------------- client agent: the same rows and ids as the Android app
const PHONE_WORDS = ["phone", "tel", "mobile", "cell", "טלפון", "טל.", "טל'", "נייד", "פלאפון", "סלולר", "סלולאר", "פלפון", "נייח"];
const NAME_WORDS = ["name", "שם", "client", "customer", "לקוח", "company", "חברה", "עסק"];
const FULL_NAMES = ["שם מלא", "full name", "fullname", "שם", "name", "שם לקוח", "שם הלקוח", "client name", "customer name"];   // titles that are the whole name, best first
const NAME_PART = /first|last|sur|given|family|middle|user ?name|פרטי|משפחה|שם משתמש/;   // a part of a name, or not a person's name
const SENSITIVE = ["ת\"ז", "ת.ז", "תז", "תעודת זהות", "זהות", "מספר זהות", "id", "passport", "דרכון", "בנק", "חשבון", "אשראי", "כרטיס",
  "סיסמ", "password", "שכר", "משכורת", "הכנסה", "לידה", "גיל", "רפוא", "בריאות"];
const USEFUL = ["כתובת", "address", "עיר", "ישוב", "יישוב", "רחוב", "מיקום", "קואורדינ", "wifi", "wi-fi", "רשת", "ssid", "מייל", "mail", "אימייל",
  "איש קשר", "הערות", "notes", "שכונה", "בית", "מחלקה", "ענף", "תפקיד"];
const sensitive = h => { const l = h.toLowerCase().trim(); return SENSITIVE.some(s => s === "id" ? (l === "id" || l.startsWith("id ") || l.endsWith(" id")) : l.includes(s)); };

function key(raw) {
  let s = String(raw || "").replace(/\D/g, "");
  if (s.startsWith("00")) s = s.slice(2);
  if (s.startsWith("972") && s.length >= 11) s = s.slice(3);
  let i = 0; while (i < s.length - 1 && s[i] === "0") i++;
  s = s.slice(i);
  return s.length > 9 ? s.slice(-9) : s;
}
const phoneParts = cell => String(cell || "").split(/[,;/|\n]+/).map(p => p.trim()).filter(p => key(p).length >= 7);
const looksLikePhone = v => /^[+0-9()\-\s.]{7,}$/.test(v) && key(v).length >= 8;

function detect(headers, rows) {
  let phoneCols = [];
  headers.forEach((h, c) => { const l = h.toLowerCase().trim(); if (l === "טל" || PHONE_WORDS.some(w => l.includes(w))) phoneCols.push(c); });
  if (!phoneCols.length) headers.forEach((h, c) => {
    let filled = 0, phoney = 0;
    rows.forEach(r => { const v = r[c] || ""; if (!v) return; filled++; if (looksLikePhone(v)) phoney++; });
    if (filled > 0 && phoney * 10 >= filled * 6) phoneCols.push(c);
  });
  let nameCol = headers.findIndex((h, c) => !phoneCols.includes(c) && h.trim().toLowerCase() === "sp");
  // the whole name before a part of it: a column titled "שם" / "שם מלא" wins over "First Name" / "שם פרטי" / "Surename" (26.12-2:
  // "First Name" was taken as the client's name because the word "name" was looked for first, and the cards showed first names only)
  const norm = h => String(h || "").toLowerCase().replace(/[_\s]+/g, " ").trim();
  if (nameCol < 0) for (const w of FULL_NAMES) { nameCol = headers.findIndex((h, c) => !phoneCols.includes(c) && norm(h) === w); if (nameCol >= 0) break; }
  if (nameCol < 0) for (const w of NAME_WORDS) { nameCol = headers.findIndex((h, c) => !phoneCols.includes(c) && !NAME_PART.test(norm(h)) && h.toLowerCase().includes(w)); if (nameCol >= 0) break; }
  if (nameCol < 0) for (const w of NAME_WORDS) { nameCol = headers.findIndex((h, c) => !phoneCols.includes(c) && h.toLowerCase().includes(w)); if (nameCol >= 0) break; }
  if (nameCol < 0) nameCol = headers.findIndex((h, c) => !phoneCols.includes(c));
  if (nameCol < 0) nameCol = 0;
  return { phoneCols, nameCol };
}

async function sha1id(s) {
  const b = new Uint8Array(await crypto.subtle.digest("SHA-1", new TextEncoder().encode(s)));
  return "c" + Array.from(b.slice(0, 10)).map(x => x.toString(16).padStart(2, "0")).join("");
}
function hash(s) { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0; return (h >>> 0).toString(16); }

/** The columns that hold MAC addresses: named MAC / מק, or at least a third of the filled cells look like a MAC. */
const MAC_RE = /^(?:[0-9A-Fa-f]{2}[:\-. ]?){5}[0-9A-Fa-f]{2}$/;
export function macColumns(headers, rows) {
  return headers.map((h, i) => i).filter(i => {
    if (/\bmac\b|^מק$|מק אדרס|כתובת מק|mac address/i.test(String(headers[i]).trim())) return true;
    let filled = 0, macs = 0;
    for (const r of rows.slice(0, 500)) { const v = String(r[i] || "").trim(); if (!v) continue; filled++; if (v.split(/[\s,;/]+/).some(x => MAC_RE.test(x))) macs++; }
    return filled >= 3 && macs * 3 >= filled;
  });
}

/** The rows as cloud documents: { id: doc } (only the columns chosen in orgs/{org}.clients.cols, and the MAC columns). */
async function build(headers, rows, want) {
  const { phoneCols, nameCol } = detect(headers, rows);
  // 🏷️ a column of MAC addresses always goes up (the monitoring names devices by it), whatever its name - also after a rename
  const macCols = macColumns(headers, rows);
  const idx = headers.map((h, i) => i).filter(i => want.includes(headers[i]) || i === nameCol || macCols.includes(i));
  const phones = phoneCols.some(c => idx.includes(c));
  let addrCol = idx.find(i => { const h = headers[i].toLowerCase(); return h.includes("כתובת") || h.includes("address") || h.includes("רחוב"); });
  if (addrCol == null) addrCol = idx.find(i => /ישוב|יישוב|עיר/.test(headers[i]));
  const firstPhone = r => { for (const c of phoneCols) { const p = phoneParts(r[c]); if (p.length) return p[0]; } return ""; };
  const out = {}, used = new Set();
  for (const r of rows) {
    const name = String(r[nameCol] || "").trim();
    if (!name) continue;
    const ph = phones ? key(firstPhone(r)) : "";
    let id = await sha1id(name.toLowerCase() + "|" + ph);
    for (let n = 2; used.has(id); n++) id = await sha1id(name.toLowerCase() + "|" + ph + "#" + n);
    used.add(id);
    const f = [];
    let k = name.toLowerCase();
    for (const i of idx) {
      const v = String(r[i] || "").trim();
      if (!v || i === nameCol) continue;
      f.push({ h: headers[i], v });
      k += " " + v.toLowerCase();
      if (phoneCols.includes(i)) phoneParts(v).forEach(p => { k += " " + p.replace(/\D/g, ""); });
    }
    out[id] = { n: name, ph: phones ? firstPhone(r) : "", ad: addrCol != null ? String(r[addrCol] || "").trim() : "", f, k };
  }
  return out;
}

const hashKey = () => "onit-agent-h-" + H.org();
let busy = false;

async function upload(d) {
  if (!H || busy) return;
  if (!H.isRealOwner()) { state("wait", "רק מנהל-העל של הארגון מעלה לקוחות"); return; }
  const o = await getDoc(doc(H.db, "orgs", H.org()));
  const cfg = (o.data() || {}).clients || {};
  if (!cfg.on) { state("wait", "לקוחות בענן כבויים – הפעל בהגדרות הסוכן"); return; }
  if (cfg.src !== "pc") { state("wait", "הטלפון הוא המקור – אפשר להעביר למחשב בהגדרות הסוכן"); return; }
  busy = true;
  try {
    state("busy", "מעלה…");
    const docs = await build(d.headers, d.rows, cfg.cols || []);
    let old = null;
    try { old = JSON.parse(localStorage.getItem(hashKey()) || "null"); } catch (e) { old = null; }
    if (!old) {   // first run on this PC: whatever is in the cloud is compared from scratch
      old = {};
      (await getDocs(collection(H.db, "orgs", H.org(), "clients"))).forEach(x => { old[x.id] = "?"; });
    }
    const now = {}, put = [], gone = [];
    for (const [id, v] of Object.entries(docs)) { const h = hash(JSON.stringify(v)); now[id] = h; if (old[id] !== h) put.push([id, v]); }
    Object.keys(old).forEach(id => { if (!(id in now)) gone.push(id); });
    const ops = put.map(([id, v]) => b => b.set(doc(H.db, "orgs", H.org(), "clients", id), { ...v, upd: serverTimestamp() }))
      .concat(gone.map(id => b => b.delete(doc(H.db, "orgs", H.org(), "clients", id))));
    for (let i = 0; i < ops.length; i += 400) {
      const b = writeBatch(H.db);
      ops.slice(i, i + 400).forEach(f => f(b));
      await b.commit();
    }
    try { localStorage.setItem(hashKey(), JSON.stringify(now)); } catch (e) { }
    state("ok", `${Object.keys(now).length} לקוחות${put.length || gone.length ? ` · ${put.length} עודכנו, ${gone.length} נמחקו` : " · אין שינויים"}`);
  } finally { busy = false; }
}

// ---------------------------------------------------------------- 📡 the network table (e.g. "horizen" in the Access file):
// one row per MAC - owner, house, switch / port, extension, Wi-Fi, passwords. Goes to orgs/{org}/netRecs/{MAC} - managers only
// (rules). The monitoring shows the owner by the MAC, and the record opens from the device.
const NET_OWNER = /שיוך|בעלים|דייר|שם|owner|name/i;
const netSecret = h => /סיסמ|password|pass\b|pwd|(?<!נ)קוד/i.test(String(h || ""));   // "קוד" (a code) - not the one inside נקודה / נקודות ("מזהה_נקודה" was hidden as a secret)
const macK = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macF = k => (k.match(/.{2}/g) || []).join(":");
/** "owner · בית 12 · 🗺️ area 5–8" - who is behind this MAC, for lists and reports. */
// 🌐 the device's web admin: the login from its network-table record (a user column; the admin / router password, not the Wi-Fi one)
const LOGIN_USER = /משתמש|יוזר|user|login|שם כניסה/i, LOGIN_WIFI = /wi-?fi|אלחוט|wpa|ssid|psk/i, LOGIN_ADMIN = /ניהול|admin|נתב|ראוטר|router|ממשק|web|כניסה|גישה/i;
function loginOf(r) {
  const f = (r && r.f) || [];
  const pw = f.filter(x => netSecret(x.h) && String(x.v || "").trim());
  const pass = pw.find(x => LOGIN_ADMIN.test(x.h) && !LOGIN_WIFI.test(x.h)) || pw.find(x => !LOGIN_WIFI.test(x.h));
  const user = f.find(x => LOGIN_USER.test(x.h) && !netSecret(x.h) && !LOGIN_WIFI.test(x.h) && String(x.v || "").trim());
  return { user: user ? String(user.v).trim() : pass ? "admin" : "", userGuess: !user && !!pass, pass: pass ? String(pass.v) : "", passCol: pass ? pass.h : "" };
}
// 🔐 This Windows app reads a Forti over SSH from 1.8.5 (its version from D.info - a bridged function's .length is always 0, so not that)
async function sshOk() {
  try { const v = String(((D.info && await D.info()) || {}).version || ""); if (!v) return true;
    const a = v.split(".").map(Number), b = [1, 8, 5];
    for (let i = 0; i < 3; i++) if ((a[i] || 0) !== b[i]) return (a[i] || 0) > b[i];
    return true; } catch (e) { return true; }
}
// 🔑 The organisation's default passwords for clients' routers / switches (managers only: orgs/{org}/devPass/default).
// Opening a device's web admin tries the network-table password first, then these, in order; when none fits, the
// admin window offers them again plus a free password (On IT for Windows 1.8.6).
let devPass = null;
async function devPassLoad() {
  if (devPass) return devPass;
  try { const sn = await getDoc(doc(H.db, "orgs", H.org(), "devPass", "default")); devPass = ((sn.data() || {}).list || []).filter(x => x && x.p); }
  catch (e) { devPass = []; }
  return devPass;
}
async function devPassDialog() {
  const list = await devPassLoad();
  const row = (x, i) => `<div class="row"><label>סיסמה ${i + 1}</label><input class="dpU" style="direction:ltr;width:110px" placeholder="admin" value="${H.esc(x.u || "")}">
    <input class="dpP" type="password" style="direction:ltr" autocomplete="new-password" value="${H.esc(x.p || "")}"><button class="btn ghost small dpEye" type="button">👁</button></div>`;
  H.sheet("🔑 סיסמאות ברירת מחדל לנתבים", `<div class="field">לכניסה לממשק הניהול של נתבים וסוויצ'ים של לקוחות (🌐). קודם נבדקת הסיסמה מטבלת הרשת, אחר כך אלה – לפי הסדר.
      אם אף אחת לא מתאימה, בחלון הנתב מופיע פס לבחירת סיסמה אחרת או הקלדה. משתמש ריק = מה שבטבלת הרשת, או admin.</div>
    <div id="dpRows">${[0, 1, 2].map(i => row(list[i] || {}, i)).join("")}</div>
    <div class="sub">נשמר בענן של הארגון, למנהלים בלבד (כמו טבלת הרשת).</div>
    <div class="row"><button class="btn" id="dpSave">💾 שמור</button></div>`);
  document.querySelectorAll(".dpEye").forEach(b => b.onclick = () => { const i = b.previousElementSibling; i.type = i.type === "password" ? "text" : "password"; });
  document.getElementById("dpSave").onclick = async () => {
    const us = [...document.querySelectorAll(".dpU")], ps = [...document.querySelectorAll(".dpP")];
    const list2 = ps.map((p, i) => ({ u: us[i].value.trim(), p: p.value })).filter(x => x.p);
    try { await setDoc(doc(H.db, "orgs", H.org(), "devPass", "default"), { list: list2, upd: Date.now(), by: H.me().uid }); devPass = list2; H.toast(`🔑 נשמרו ${list2.length} סיסמאות`); H.closeSheet && H.closeSheet(); }
    catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
  };
}
/** The address of a device's web admin, from its monitored ports. */
function adminUrl(d) {
  const ports = (d.ports && d.ports.length ? d.ports : [d.port || 0]).map(Number);
  const host = String(d.host || "").trim();
  return /^https?:\/\//i.test(host) ? host : ports.includes(443) && !ports.includes(80) ? "https://" + host : ports.find(p => p && p !== 80 && p !== 443 && [8080, 8000, 8008, 8888, 81].includes(p)) ? "http://" + host + ":" + ports.find(p => [8080, 8000, 8008, 8888, 81].includes(p)) : "http://" + host;
}

// ---- 🩺 router diagnosis (On IT for Windows 1.9.0): orgs/{org}/routerDiag/{id}
// state: ask (by a manager, here / the phone) -> ready (the server added the logins: network table + defaults) -> collecting (the agent PC
// removed the logins and runs the tests + reads the status pages, READ ONLY) -> analyzing (data written) -> done (the AI's findings) / err.
const DIAG_ST = { approve: "✋ ממתין לאישור שלך (נפתח מהבוט בוואטסאפ)", declined: "❌ לא אושר", ask: "⏳ ממתין לשרת…", ready: "⏳ ממתין למחשב הסוכן…", collecting: "🔎 מחשב הסוכן נכנס לנתב וקורא את דפי הסטטוס (עד 2 דקות)…", analyzing: "🤖 ה-AI מנתח…", done: "✅ הסתיים", err: "❌ נכשל" };
const LVL = { ok: "🟢", info: "🔵", warn: "🟠", bad: "🔴" };
async function diagAsk(d) {
  if (!d) return;
  // a device followed by its MAC on the switch has no address: an IP from its network-table record (e.g. "חוקית"), else typed
  const IPV4 = /\b(?:\d{1,3}\.){3}\d{1,3}\b/;
  if (!d.host || d.check === "fdb" || !String(d.host).includes(".")) {
    const r = d.mac ? netRecs[macK(d.mac)] : null;
    const fromNet = ((r && r.f) || []).map(x => String(x.v || "").match(IPV4)).find(Boolean);
    // (Electron has no prompt(): a small sheet)
    H.sheet("🩺 אבחון נתב", `<div class="field">${H.esc(d.name || "")} – ${fromNet ? "כתובת ה-IP מטבלת הרשת:" : "אין כתובת IP למכשיר הזה. הקלד את כתובת הנתב (כפי שמחשב הסוכן מגיע אליה):"}</div>
      <div class="row"><input id="dgIp" style="direction:ltr" placeholder="10.0.0.1" value="${H.esc(fromNet ? fromNet[0] : "")}"><button class="btn" id="dgGo">🩺 אבחן</button></div>`);
    document.getElementById("dgGo").onclick = () => {
      const ip = document.getElementById("dgIp").value.trim();
      if (!IPV4.test(ip)) { H.toast("כתובת לא תקינה"); return; }
      diagAsk({ ...d, host: ip, check: "", ports: [80], port: 80 });
    };
    return;
  }
  const pc = String(d.site || "").startsWith("pc:") ? String(d.site).slice(3) : monPc;
  try {
    const ref = await addDoc(collection(H.db, "orgs", H.org(), "routerDiag"), { by: H.me().uid, at: Date.now(), pc, dev: d.id || "", host: String(d.host).trim(),
      url: adminUrl(d), mac: d.mac || "", name: d.name || "", client: d.client || "", clientPhone: d.clientPhone || "", ticket: d.ticket || "", model: d.model || "", state: "ask" });
    diagShow(ref.id);
  } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
}
let diagTop = false;   // 📋 asked as "who is connected behind it": the device list on top
export function diagHtml(v) {
  const r = v.result || {}, n = (v.data || {}).net || {}, m = (v.data || {}).model || {}, a = (v.data || {}).admin || {};
  const p = n.ping || {};
  const facts = [
    m.model || m.maker ? `🏷️ <b>${H.esc([m.maker, m.model].filter(Boolean).join(" "))}</b>${m.fw ? " · קושחה " + H.esc(m.fw) : ""}` : "",
    p.sent ? `📶 ping: ${p.got}/${p.sent} (${p.loss}% אבדו) · ממוצע ${p.avg}ms · ריצוד ${p.jitter}ms` : "",
    n.webMs !== undefined ? `🌐 ממשק ניהול: ${n.webMs >= 0 ? n.webMs + "ms" : "לא עונה"}` : "",
    a.loggedIn ? `🔑 נכנס לנתב · נקראו ${(a.pages || []).length} דפים${a.blocked ? ` · 🔒 נחסמו ${a.blocked} בקשות שינוי` : ""}` : a.err === "login" ? "🔑 <b>אף סיסמה לא התאימה</b> – רק בדיקות רשת" : a.err === "no-pass" ? "🔑 אין סיסמה בטבלת הרשת / בברירות המחדל – רק בדיקות רשת" : "",
  ].filter(Boolean).map(x => `<div>${x}</div>`).join("");
  const list = (arr, f) => (arr || []).map(f).join("");
  return `<div class="field">${H.esc(v.name || v.host)} · <span style="direction:ltr">${H.esc(v.host)}</span>${v.client ? " · 👤 " + H.esc(v.client) : ""}</div>
    <div class="field"><b>${DIAG_ST[v.state] || v.state}</b>${v.err ? " – " + H.esc(v.err) : ""}</div>${diagTop ? diagClientsHtml(a.clients) : ""}${facts ? `<div class="field">${facts}</div>` : ""}
    ${r.summary ? `<div class="field tx" style="font-size:16px">${LVL[r.severity] || "🔵"} <b>${H.esc(r.summary)}</b>${r.cause ? `<div class="sub">הסיבה הסבירה: ${H.esc(r.cause)}</div>` : ""}</div>` : ""}
    ${(r.findings || []).length ? `<div class="field"><b>ממצאים</b>${list(r.findings, f => `<div style="margin-top:6px">${LVL[f.level] || "🔵"} <b>${H.esc(f.title)}</b><div class="sub">${H.esc(f.detail || "")}</div></div>`)}</div>` : ""}
    ${diagTop ? "" : diagClientsHtml(a.clients)}
    ${(r.actions || []).length ? `<div class="field"><b>מה לעשות</b>${list(r.actions, (x, i) => `<div style="margin-top:6px">${i + 1}. <b>${H.esc(x.title)}</b>${x.change ? " <span class='sub'>(שינוי בנתב – לבצע ידנית)</span>" : ""}<div class="sub">${H.esc(x.how || "")}${x.risk ? " · ⚠️ " + H.esc(x.risk) : ""}</div></div>`)}</div>` : ""}`;
}
/** 📋 Who a MAC behind the router is: the network table / router map, a monitored device, else "" (unidentified). */
function diagWho(mac) {
  const k = macK(mac);
  if (netRecs[k]) return netWho(netRecs[k]);
  const d = (monDevs || []).find(x => macK(x.mac) === k);
  return d ? [d.name, d.client].filter(Boolean).join(" · ") : "";
}
/** 📋 The devices connected to the router / switch (read from its device-list pages), each with who it is. */
function diagClientsHtml(list) {
  const l = (list || []).filter(c => !c.self);
  if (!list) return "";
  if (!l.length) return `<div class="field tx">📋 <b>מכשירים מחוברים</b><div class="sub">לא נמצאה רשימת מכשירים בדפי הנתב (אין כניסה לממשק, או שהדגם לא מציג אותה).</div></div>`;
  const rows = l.map(c => ({ ...c, who: diagWho(c.mac) }));
  const unk = rows.filter(c => !c.who).length;
  // 💡 whose router it is: the owner most of the identified devices behind it belong to
  const own = {}; rows.forEach(c => { const w = String(c.who || "").split(" · ")[0].trim(); if (w) own[w] = (own[w] || 0) + 1; });
  const tot = Object.values(own).reduce((a, b) => a + b, 0), top = Object.entries(own).sort((a, b) => b[1] - a[1])[0];
  const hint = top && top[1] * 2 > tot ? `<div style="font-size:15px;margin-top:4px">💡 <b>כנראה הנתב של: ${H.esc(top[0])}</b> <span class="sub">(${top[1]}/${tot} מהמכשירים המזוהים)</span></div>` : "";
  return `<div class="field tx">📋 <b>מכשירים מחוברים (${rows.length})</b>${unk ? ` · <span style="color:var(--warn,#e0a030)">❓ ${unk} לא מזוהים</span>` : ""}${hint}
    <table style="width:100%;border-collapse:collapse;margin-top:6px;font-size:13px"><tr class="sub"><td>שם במכשיר</td><td>IP</td><td>MAC</td><td>פורט</td><td>של מי</td></tr>
    ${rows.map(c => `<tr style="border-top:1px solid var(--line,#444)"><td>${H.esc(c.name || "")}</td><td style="direction:ltr">${H.esc(c.ip || "")}</td>
      <td style="direction:ltr;cursor:copy" data-mac="${H.esc(c.mac)}" title="לחיצה מעתיקה">${H.esc(c.mac)}</td><td>${H.esc(c.port || "")}</td>
      <td>${c.who ? H.esc(c.who) : "❓ לא מזוהה"}</td></tr>`).join("")}</table>
    <div class="row"><button class="btn ghost small" id="dgCsv">📊 ייצוא לאקסל</button></div></div>`;
}
function diagCsv(v) {
  const l = (((v.data || {}).admin || {}).clients || []).filter(c => !c.self);
  const q = x => '"' + String(x == null ? "" : x).replace(/"/g, '""') + '"';
  const txt = "\uFEFF" + [["MAC", "IP", "שם במכשיר", "פורט", "של מי", "נתב", "דף"].map(q).join(",")]
    .concat(l.map(c => [c.mac, c.ip, c.name, c.port, diagWho(c.mac) || "לא מזוהה", (v.name || "") + " " + v.host, c.page].map(q).join(","))).join("\r\n");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob([txt], { type: "text/csv" }));
  a.download = "devices-" + String(v.name || v.host).replace(/[^\w\u0590-\u05FF.-]+/g, "_") + ".csv";
  a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000);
}
/** 🩺📋 "check the router" from the MAC report: a diagnosis by MAC + IP (no monitored device needed) - who is behind it tells whose router it is. */
async function diagMac(pc, mac, ip, name) {
  const site = pc || monPc || "";
  if (!site) { H.toast("אין מחשב סוכן – לבחור סוכן בראש הדוח"); return; }
  if (ipNum(ip) === null) { H.toast("אין כתובת IP לנתב הזה"); return; }
  try {
    const ref = await addDoc(collection(H.db, "orgs", H.org(), "routerDiag"), { by: H.me().uid, at: Date.now(), pc: site, dev: "", host: ip, url: "http://" + ip + "/",
      mac: prettyMac(macK(mac)), name: name || "", client: name || "", clientPhone: "", ticket: "", model: "", src: "macDelta", state: "ask" });
    diagTop = true; diagShow(ref.id);
  } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
}
function diagShow(id) {
  const ref = doc(H.db, "orgs", H.org(), "routerDiag", id);
  let un = null, last = null;
  const draw = v => {
    last = v;
    const done = v.state === "done" || v.state === "err" || v.state === "declined";
    H.sheet("🩺 אבחון נתב", diagHtml(v) + (v.state === "approve" ? `<div class="field">🎫 ${H.esc(v.ticketNote || "")} · הבוט רוצה להריץ אבחון לנתב של הלקוח</div><div class="row"><button class="btn" id="dgYes">✅ לאשר את האבחון</button><button class="btn ghost" id="dgNo">❌ לא לאשר</button></div>` : "") + `<div class="row">${done && v.result && v.result.clientMsg && v.clientPhone ? `<button class="btn" id="dgWa">📲 שלח ללקוח</button>` : ""}${done && v.result && !v.ticketNote ? `<button class="btn ghost" id="dgTk">🎫 צרף לקריאה</button>` : ""}${done ? `<button class="btn ghost" id="dgCopy">📋 העתק</button><button class="btn ghost" id="dgAgain">🔄 שוב</button>` : ""}${v.host ? `<button class="btn ghost" id="dgAdm">🌐 ממשק הניהול</button>` : ""}</div>
      ${v.ticketNote ? `<div class="field">🎫 צורף לקריאה: ${H.esc(v.ticketNote)}</div>` : ""}<div class="sub">🔒 קריאה בלבד: הסוכן לא משנה שום הגדרה בנתב. כל שינוי מומלץ – אתה מבצע אחרי שבדקת.</div>`);
    const $ = x => document.getElementById(x);
    if ($("dgWa")) $("dgWa").onclick = () => { const ph = String(v.clientPhone).replace(/\D/g, "").replace(/^0/, "972"); window.open("https://wa.me/" + ph + "?text=" + encodeURIComponent(v.result.clientMsg), "_blank"); };
    if ($("dgCopy")) $("dgCopy").onclick = () => { const r = v.result || {}; navigator.clipboard.writeText([`🩺 אבחון ${v.name || v.host} (${v.host})`, r.summary, r.cause ? "סיבה: " + r.cause : "", ...(r.findings || []).map(f => "• " + f.title + (f.detail ? " – " + f.detail : "")), "מה לעשות:", ...(r.actions || []).map((a, i) => `${i + 1}. ${a.title}${a.how ? " – " + a.how : ""}`)].filter(Boolean).join("\n")).then(() => H.toast("📋 הועתק")); };
    if ($("dgAgain")) $("dgAgain").onclick = () => { if (un) un(); diagAsk({ ...v, id: v.dev, site: "pc:" + v.pc, ports: null, port: 0, host: v.host }); };
    if ($("dgAdm")) $("dgAdm").onclick = () => adminOpen(monDevs.find(x => x.id === v.dev) || { host: v.host, mac: v.mac, name: v.name });
    if ($("dgTk")) $("dgTk").onclick = () => diagAttach(id, v);
    if ($("dgCsv")) $("dgCsv").onclick = () => diagCsv(v);
    document.querySelectorAll("[data-mac]").forEach(e => e.onclick = () => navigator.clipboard.writeText(e.dataset.mac).then(() => H.toast("📋 הועתק")));
    if ($("dgYes")) $("dgYes").onclick = () => updateDoc(ref, { state: "ask", approvedBy: H.me().uid, approvedAt: Date.now() }).catch(e => H.toast("נכשל: " + (e.code || e.message)));
    if ($("dgNo")) $("dgNo").onclick = () => updateDoc(ref, { state: "declined", declineWhy: "נדחה ב-Windows" }).catch(e => H.toast("נכשל: " + (e.code || e.message)));
    if (done && un) { un(); un = null; }
  };
  un = onSnapshot(ref, sn => { if (sn.exists()) draw({ id, ...sn.data() }); }, e => H.toast("נכשל: " + (e.code || e.message)));
  setTimeout(() => { if (un) { un(); un = null; if (last && last.state !== "done" && last.state !== "err") H.toast("🩺 האבחון לוקח יותר מהרגיל – מחשב הסוכן פעיל?"); } }, 240000);
}
function diagText(v) {
  const r = v.result || {};
  return [`🩺 אבחון ${v.name || v.host} (${v.host})`, r.summary, r.cause ? "סיבה: " + r.cause : "", ...(r.findings || []).map(f => "• " + f.title + (f.detail ? " – " + f.detail : "")),
    "מה לעשות:", ...(r.actions || []).map((a, i) => `${i + 1}. ${a.title}${a.how ? " – " + a.how : ""}`)].filter(Boolean).join("\n");
}
/** 🎫 The report as a follow-up note in an open ticket of the same client (or MAC), or in a new ticket. */
async function diagAttach(id, v) {
  const qs = await getDocs(query(collection(H.db, "orgs", H.org(), "tickets"), orderBy("updated", "desc"), limit(300)));
  const mk = x => String(x || "").toLowerCase().replace(/[^0-9a-f]/g, "");
  const open = qs.docs.filter(t => t.get("status") !== "Closed" && ((v.client && String(t.get("clientName") || "").trim() === v.client.trim()) ||
    (mk(v.mac).length === 12 && mk(t.get("mac")) === mk(v.mac)) || t.id === v.ticket)).slice(0, 15);
  H.sheet("🎫 צרף את האבחון לקריאה", `<div class="field">${H.esc(v.client || v.name || "")}</div>
    ${open.map((t, i) => `<button class="btn ghost" style="width:100%;text-align:right" data-i="${i}">🎫 ${H.esc(t.get("title") || "")} · ${H.esc(t.get("status") || "")}</button>`).join("")}
    <button class="btn" style="width:100%" data-i="new">➕ קריאה חדשה</button>`);
  document.querySelectorAll("[data-i]").forEach(b => b.onclick = async () => {
    const now = Date.now(), uid = H.me().uid, body = diagText(v), r = v.result || {};
    const isNew = b.dataset.i === "new";
    const tref = isNew ? doc(collection(H.db, "orgs", H.org(), "tickets")) : open[+b.dataset.i].ref;
    try {
      await addDoc(collection(tref, "notes"), { text: body, time: now, by: uid, byName: H.me().displayName || H.me().email || "" });
      let title;
      if (isNew) {
        title = ("🩺 " + (r.summary || "אבחון נתב")).slice(0, 60);
        await setDoc(tref, { title, description: body, status: "Open", priority: r.severity === "bad" ? "Urgent" : "Normal", category: "Network",
          clientName: v.client || "", clientPhone: v.clientPhone || "", clientAddress: "", equipment: v.name || "", mac: v.mac || "", provider: "", outStatus: "",
          followupAt: 0, created: now, updated: now, updatedBy: uid, assigneeName: "", assigneeUid: "", source: "monitor" });
      } else { title = open[+b.dataset.i].get("title") || ""; await updateDoc(tref, { updated: now, updatedBy: uid }); }
      await updateDoc(doc(H.db, "orgs", H.org(), "routerDiag", id), { ticket: tref.id, ticketNote: title });
      H.toast("🎫 האבחון צורף לקריאה"); diagShow(id);
    } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
  });
}
/** 🗂️ previous diagnoses of one monitored device, newest first */
async function diagHistory(d) {
  const qs = await getDocs(query(collection(H.db, "orgs", H.org(), "routerDiag"), where("dev", "==", d.id), limit(60)));
  const l = qs.docs.map(x => ({ id: x.id, ...x.data() })).sort((a, b) => (b.at || 0) - (a.at || 0));
  H.sheet("🗂️ אבחונים קודמים · " + H.esc(d.name || d.host || ""), l.length ? l.map(v => `<div class="field" style="cursor:pointer" data-dg="${v.id}">
      <div class="sub">${new Date(v.at || 0).toLocaleString("he-IL")} ${v.result ? LVL[v.result.severity] || "🔵" : v.state === "approve" ? "✋" : v.state === "err" || v.state === "declined" ? "❌" : "⏳"}${v.ticketNote ? " 🎫" : ""}</div>
      <b>${H.esc((v.result && v.result.summary) || v.err || DIAG_ST[v.state] || "")}</b></div>`).join("") : `<div class="field">עוד לא נעשה אבחון למכשיר הזה.</div>`);
  document.querySelectorAll("[data-dg]").forEach(e => e.onclick = () => { diagTop = false; diagShow(e.dataset.dg); });
}
/** The agent's side: a diagnosis asked for this PC, with the logins from the server. */
function diagWatch() {
  if (!monPc) return;
  const busy = new Set();
  onSnapshot(query(collection(H.db, "orgs", H.org(), "routerDiag"), where("pc", "==", monPc), where("state", "==", "ready")), s => s.docChanges().forEach(async ch => {
    if (ch.type === "removed" || busy.has(ch.doc.id)) return;
    busy.add(ch.doc.id);
    const v = ch.doc.data(), ref = ch.doc.ref, logins = Array.isArray(v.logins) ? v.logins : [];
    try {
      if (!D.diag) { await updateDoc(ref, { state: "err", err: "צריך לעדכן את On IT ל-Windows במחשב הזה לגרסה 1.9.0 ומעלה", logins: deleteField() }); return; }
      await updateDoc(ref, { state: "collecting", logins: deleteField(), agentAt: Date.now() });   // the passwords leave the cloud at once
      const r = await D.diag.run({ host: v.host, url: v.url, logins });
      if (!r || r.err) { await updateDoc(ref, { state: "err", err: r && r.err === "busy" ? "מחשב הסוכן באמצע אבחון אחר – נסה שוב בעוד דקה" : "האבחון נכשל: " + ((r && r.err) || "?") }); return; }
      await updateDoc(ref, { state: "analyzing", data: r });
    } catch (e) { updateDoc(ref, { state: "err", err: String(e.message || e).slice(0, 150), logins: deleteField() }).catch(() => { }); }
  }), () => { });
}

/** Opens a device's web admin; in On IT for Windows (1.8.2) in its own window, logged in. */
async function adminOpen(d) {
  if (!d || !d.host) { H.toast("אין כתובת IP למכשיר הזה"); return; }
  const host = String(d.host).trim(), url = adminUrl(d);
  const r = d.mac ? netRecs[macK(d.mac)] : null, lg = loginOf(r);
  if (D.admin && D.admin.open) {
    // the logins to try in order: the network table's, then the organisation's defaults (no duplicates)
    const defs = await devPassLoad(), logins = [];
    const add = (u, p) => { if (p && !logins.some(x => x.p === p && x.u === u)) logins.push({ u, p }); };
    if (lg.pass) add(lg.user, lg.pass);
    defs.forEach(x => add(x.u || (lg.user && !lg.userGuess ? lg.user : "admin"), x.p));
    // Windows 1.9.8: an address out of reach from this PC -> Tailscale is switched on first (and off when the window is closed)
    Promise.resolve(D.admin.open({ url, user: (logins[0] || {}).u || lg.user, pass: (logins[0] || {}).p || "", logins, title: d.name || host })).then(r => {
      if (r && r.err && r.err !== "closed") H.toast("🔐 " + (r.msg || "לא ניתן להגיע ל-" + host));
      else if (r && r.started) H.toast("🔐 Tailscale הופעל לצורך הכניסה, וייכבה כשתסגור את החלון");
    }).catch(() => { });
    if (!lg.pass && logins.length) { H.toast(`🌐 נכנס ל-${host} עם סיסמאות ברירת המחדל (${logins.length})`); return; }
    H.toast(lg.pass ? `🌐 נכנס ל-${host} כ-${lg.user}${lg.userGuess ? " (ברירת מחדל)" : ""} · סיסמה מ"${lg.passCol}"` : r ? "🌐 נפתח – אין סיסמת ניהול בטבלת הרשת לכתובת הזו" : "🌐 נפתח – ה-MAC לא בטבלת הרשת, אין סיסמה למילוי");
    return;
  }
  window.open(url, "_blank");
  if (lg.pass) navigator.clipboard.writeText(lg.pass).then(() => H.toast(`🌐 נפתח · הסיסמה הועתקה (משתמש: ${lg.user}). כניסה אוטומטית – ב-On IT ל-Windows 1.8.2`)).catch(() => {});
}
const netWho = r => !r ? "" : (r.owner || "?") + (r.house ? " · בית " + r.house : "") + (r.share ? " · 🗺️ " + r.share : "");
/** [5,6,7,8] -> "5–8" */
function aptRange(nums) {
  const n = [...new Set(nums.map(Number).filter(x => Number.isFinite(x) && String(x) !== ""))].sort((a, b) => a - b), out = [];
  for (let i = 0; i < n.length; i++) { let j = i; while (j + 1 < n.length && n[j + 1] === n[j] + 1) j++; out.push(i === j ? String(n[i]) : `${n[i]}\u2013${n[j]}`); i = j; }
  return out.join(", ");
}
/** 🗺️ One router's record in orgs/{org}/routerMap (the same shape the phone and the server write). */
function rmapDoc(b, file) {
  if (b.table) {   // 📋 a table sheet (e.g. הורייזן): the row's own columns
    const owner = String(b.owner || "").trim();
    return { mac: macF(macK(b.mac)), owner, names: owner ? [owner] : [], share: "", area: "", house: b.house || "", units: [], f: b.f || [], file: file || "", cell: b.cell || "" };
  }
  const units = (b.units || []).map(u => ({ apt: String(u.apt == null ? "" : u.apt), name: String(u.name || "").trim() }));
  const names = [...new Set(units.map(u => u.name).filter(Boolean))];
  // an Access map (1.9.28) brings the point's own name ready ("בניין 1-4"); a drawn sheet gives the area and the apartments
  const share = typeof b.share === "string" ? b.share : [b.area || "", aptRange(units.map(u => u.apt).filter(x => Number(x) > 0))].filter(Boolean).join(" ");
  // 🔀 an Access map that names the point's switch (1.9.37): the switch and the port travel too - the diagrams draw switch -> port -> router
  const sw = b.sw ? { sw: String(b.sw), swName: String(b.swName || ""), swIp: String(b.swIp || ""), swPlace: String(b.swPlace || ""), port: String(b.port || "") } : {};
  return { mac: macF(macK(b.mac)), owner: names.length ? names.join(", ") : "דירות " + share, names, share, area: b.area || "", units, file: file || "", cell: b.cell || "", ...sw };
}
/** The map's own fields, shown first in the network record. */
const rmapFields = m => [{ h: "🗺️ מפת נתבים", v: ((m.share || "") + " (" + (m.file ? m.file + " · " : "") + (m.cell || "") + ")").trim() }]
  .concat((m.units || []).map(u => ({ h: "דירה " + u.apt, v: u.name || "— פנויה / לא משויכת —" })));
/** Where the maps come from: "pc" (this Windows agent), "phone" or "cloud" (the server, from Google Drive). Default: pc. */
const mapCloudErr = e => /not_shared/.test(e) ? "הקובץ לא שותף עם כתובת השרת (או שהקישור שגוי) – לשתף בהרשאת צפייה" : /drive_api_enabling/.test(e) ? "השרת מפעיל עכשיו את הגישה ל-Drive – לנסות שוב בעוד 2–3 דקות" : e;
const mapSrcOf = c => ((c || {}).mapSrc || "pc");
const netErrText = e => /no_mac/.test(e || "") ? "לא נמצאה עמודת MAC בגיליון" : /no_file/.test(e || "") ? "עוד לא נבחר קובץ" : mapCloudErr(e || "");
let mapBusy = false;
/** 🖥️ This PC is the source: the map files -> orgs/{org}/routerMap (only what changed). */
async function mapUpload(force) {
  if (!H || mapBusy || !H.isRealOwner() || !D.map) return;
  const o = await getDoc(doc(H.db, "orgs", H.org()));
  const c = (o.data() || {}).clients || {};
  if (mapSrcOf(c) !== "pc") return;
  const m = await D.map.read().catch(() => null);
  if (!m || m.off) return;
  if (m.error) { state("error", "מפת הנתבים: " + m.error); return; }
  if (m.errors && m.errors.length) state("error", "מפת הנתבים: " + m.errors.slice(0, 3).map(e => e.file + " – " + e.error).join(" · "));
  mapBusy = true;
  try {
    const docs = {};
    for (const b of m.blocks || []) { const k = macK(b.mac); if (k.length === 12 && !docs[k]) docs[k] = rmapDoc(b, b.file); }
    const w = await rmapWrite(docs, "pc", force);
    if (w.put || w.gone) H.toast(`🗺️ מפות נתבים: ${Object.keys(docs).length} נתבים · ${w.put} עודכנו, ${w.gone} נמחקו`);
  } finally { mapBusy = false; }
}
async function rmapWrite(docs, src, force) {
  const hk = "onit-rmap-h-" + H.org();
  let old = null; try { old = force ? null : JSON.parse(localStorage.getItem(hk) || "null"); } catch (e) { old = null; }
  if (!old) { old = {}; (await getDocs(collection(H.db, "orgs", H.org(), "routerMap"))).forEach(x => { old[x.id] = "?"; }); }
  const now = {}, put = [], gone = [];
  for (const [id, v] of Object.entries(docs)) { const h = hash(JSON.stringify(v)); now[id] = h; if (old[id] !== h) put.push([id, v]); }
  Object.keys(old).forEach(id => { if (!(id in now)) gone.push(id); });
  const ops = put.map(([id, v]) => b => b.set(doc(H.db, "orgs", H.org(), "routerMap", id), { ...v, src, upd: Date.now() }))
    .concat(gone.map(id => b => b.delete(doc(H.db, "orgs", H.org(), "routerMap", id))));
  for (let i = 0; i < ops.length; i += 400) { const b = writeBatch(H.db); ops.slice(i, i + 400).forEach(f => f(b)); await b.commit(); }
  try { localStorage.setItem(hk, JSON.stringify(now)); } catch (e) { }
  return { put: put.length, gone: gone.length };
}
let netBusy = false;
async function netUpload(force) {
  if (!H || netBusy || !H.isRealOwner()) return;
  const o = await getDoc(doc(H.db, "orgs", H.org()));
  const net = ((o.data() || {}).clients || {}).net || {};
  if ((((o.data() || {}).clients || {}).netSrc || "pc") !== "pc") return;   // 📡 the phone / the server writes it
  netBusy = true;
  try {
    if (!net.on || !net.table || !D.agent.table) {
      // 1.7.7 put the map into netRecs: those records move to routerMap, so they are cleared here
      const bad = []; (await getDocs(collection(H.db, "orgs", H.org(), "netRecs"))).forEach(x => { if (x.get("mapCell") !== undefined) bad.push(x.id); });
      for (let i = 0; i < bad.length; i += 400) { const b = writeBatch(H.db); bad.slice(i, i + 400).forEach(id => b.delete(doc(H.db, "orgs", H.org(), "netRecs", id))); await b.commit(); }
      return;
    }
    const nf = D.agent.netChoose ? ((await D.agent.get()) || {}).netFile || "" : "";   // 📡 its own file (1.8.1), or the client file
    const d = await D.agent.table(net.table, nf);
    if (!d || d.error) { state("error", "טבלת הרשת: " + (d ? d.error : "לא נקראה")); return; }
    const mc = macColumns(d.headers, d.rows)[0];
    if (mc == null) { state("error", "טבלת הרשת: לא נמצאה עמודת MAC"); return; }
    let oc = d.headers.indexOf(net.owner); if (oc < 0) oc = d.headers.findIndex(h => NET_OWNER.test(h) && !netSecret(h));
    const hc = d.headers.findIndex(h => /^בית$|מס.? ?בית|house/i.test(String(h).trim()));
    const docs = {};
    for (const r of d.rows) {
      for (const one of String(r[mc] || "").split(/[\s,;/]+/)) {
        const k = macK(one); if (k.length !== 12) continue;
        const f = d.headers.map((h, i) => ({ h, v: String(r[i] || "").trim() })).filter(x => x.v && x.h);
        const owner = oc >= 0 ? String(r[oc] || "").trim() : "", house = hc >= 0 ? String(r[hc] || "").trim() : "";
        docs[k] = { mac: macF(k), owner, house, f, k: [owner, house, macF(k), k].concat(f.filter(x => !netSecret(x.h)).map(x => x.v)).join(" ").toLowerCase() };
      }
    }
    const hk = "onit-net-h-" + H.org();
    let old = null; try { old = force ? null : JSON.parse(localStorage.getItem(hk) || "null"); } catch (e) { old = null; }
    if (!old) { old = {}; (await getDocs(collection(H.db, "orgs", H.org(), "netRecs"))).forEach(x => { old[x.id] = "?"; }); }
    const now = {}, put = [], gone = [];
    for (const [id, v] of Object.entries(docs)) { const h = hash(JSON.stringify(v)); now[id] = h; if (old[id] !== h) put.push([id, v]); }
    Object.keys(old).forEach(id => { if (!(id in now)) gone.push(id); });
    const ops = put.map(([id, v]) => b => b.set(doc(H.db, "orgs", H.org(), "netRecs", id), { ...v, upd: serverTimestamp() }))
      .concat(gone.map(id => b => b.delete(doc(H.db, "orgs", H.org(), "netRecs", id))));
    for (let i = 0; i < ops.length; i += 400) { const b = writeBatch(H.db); ops.slice(i, i + 400).forEach(f => f(b)); await b.commit(); }
    try { localStorage.setItem(hk, JSON.stringify(now)); } catch (e) { }
    if (put.length || gone.length) H.toast(`📡 טבלת הרשת: ${Object.keys(now).length} כתובות MAC · ${put.length} עודכנו, ${gone.length} נמחקו`);
  } finally { netBusy = false; }
}

/** 📡 netRecs here = the network table merged with the router maps: the residents sharing a router are its owner,
 *  the map's fields first and the network table's under them. */
let netRecs = {}, netRaw = {}, mapRecs = {}, netWatch = null, mapWatch = null, macAlias = {}, aliasWatch = null;   // macAlias: seen MAC -> the table's MAC (✔ same router)
function netMerge() {
  const out = { ...netRaw };
  for (const [k, m] of Object.entries(mapRecs)) {
    const t = netRaw[k] || { mac: m.mac || macF(k), owner: "", house: "", f: [] };
    const f = rmapFields(m).concat(m.f && m.f.length ? m.f : (t.f || []));
    out[k] = { ...t, own2: t.owner || "", owner: m.owner || t.owner, house: m.house || t.house || "", share: m.share, area: m.area, units: m.units, names: m.names, f,
      k: [m.owner, t.house, m.share, macF(k), k].concat(f.filter(x => !netSecret(x.h)).map(x => x.v)).join(" ").toLowerCase() };
  }
  // ✔ another MAC of a router, confirmed by a manager: the same record under the seen MAC too
  for (const [a, v] of Object.entries(macAlias)) { const t = macK(v.to); if (out[t] && !out[a]) out[a] = { ...out[t], mac: macF(a), aliasOf: t }; }
  netRecs = out;
  monRefreshDialog();
}
function netListen() {
  if (!H || !H.isAdmin()) return;
  if (!netWatch) netWatch = onSnapshot(collection(H.db, "orgs", H.org(), "netRecs"), s => { netRaw = {}; s.forEach(x => { if (x.get("mapCell") === undefined) netRaw[x.id] = x.data(); }); netMerge(); }, () => { netWatch = null; });
  if (!aliasWatch) aliasWatch = onSnapshot(collection(H.db, "orgs", H.org(), "macAlias"), s => { macAlias = {}; s.forEach(x => { macAlias[x.id] = x.data(); }); netMerge(); }, () => { aliasWatch = null; });
  if (!mapWatch) mapWatch = onSnapshot(collection(H.db, "orgs", H.org(), "routerMap"), s => { mapRecs = {}; s.forEach(x => { mapRecs[x.id] = x.data(); }); netMerge(); }, () => { mapWatch = null; });
}
function netShow(r) {
  if (!r) { H.toast("אין רשומה לכתובת הזו בטבלת הרשת"); return; }
  const box = document.createElement("div");
  box.dataset.netbox = "1";
  box.style.cssText = "position:fixed;inset:0;z-index:9998;background:rgba(0,0,0,.5);display:flex;align-items:center;justify-content:center";
  box.innerHTML = `<div style="background:var(--surface2,#262b30);border:1px solid var(--line,#444);border-radius:12px;padding:16px 18px;min-width:360px;max-width:560px;max-height:80vh;overflow:auto;direction:rtl">
    <div style="display:flex;justify-content:space-between;align-items:center"><b style="font-size:17px">📡 ${H.esc(r.owner || r.mac)}${r.house ? " · בית " + H.esc(r.house) : ""}${r.share ? " · 🗺️ " + H.esc(r.share) : ""}</b><span style="white-space:nowrap">${D && D.access && D.access.show ? `<button class="btn small ghost" data-acc title="פתח את קובץ ה-Access על המכשיר הזה">📂 Access</button> ` : ""}<button class="btn small ghost" data-x>✕</button></span></div>
    <div class="sub" style="direction:ltr;text-align:right;margin-bottom:8px">${H.esc(r.mac)}</div>
    <table style="width:100%;border-collapse:collapse">${(r.f || []).map((x, i) => `<tr style="border-top:1px solid var(--line,#444)"><td class="sub" style="padding:5px 0;white-space:nowrap">${H.esc(x.h)}</td>
      <td style="padding:5px 8px;direction:ltr;text-align:right;cursor:copy" data-cp="${i}" title="לחיצה מעתיקה">${netSecret(x.h) ? "••••••" : H.esc(x.v)}</td>
      <td>${netSecret(x.h) ? `<button class="btn small ghost" data-eye="${i}" title="הצג">👁️</button>` : ""}</td></tr>`).join("")}</table></div>`;
  document.body.appendChild(box);
  const close = () => box.remove();
  box.addEventListener("click", e => { if (e.target === box || e.target.closest("[data-x]")) close(); });
  const ab = box.querySelector("[data-acc]");
  if (ab) ab.onclick = () => accessShow(r.aliasOf ? macF(r.aliasOf) : r.mac);
  box.querySelectorAll("[data-eye]").forEach(b => b.onclick = () => { const td = box.querySelector(`[data-cp="${b.dataset.eye}"]`); const x = r.f[+b.dataset.eye]; td.textContent = td.textContent === "••••••" ? x.v : "••••••"; });
  box.querySelectorAll("[data-cp]").forEach(td => td.onclick = () => navigator.clipboard.writeText(r.f[+td.dataset.cp].v).then(() => H.toast("📋 הועתק")));
  document.addEventListener("keydown", function esc(e) { if (e.key === "Escape") { close(); document.removeEventListener("keydown", esc); } });
}
/** 📂 On IT -> Access (Windows 1.9.28): the Access file opens on the form that shows this MAC (residents of the router, the network point, the investigated device...). */
const ACC_FORMS = { "דף_תושב": "כרטיס תושב", "דף_נקודות_רשת": "נקודות רשת", "דף_ציוד_תחקור": "ציוד שתוחקר", "דף_ציוד_מאחורי": "מכשירים מאחורי ציוד", "דף_MAC_לא_מזוהים": "MAC לא מזוהים" };
async function accessShow(mac) {
  if (!D || !D.access || !D.access.show) { H.toast("צריך לעדכן את On IT ל-Windows לגרסה 1.9.28"); return; }
  H.toast("📂 פותח ב-Access…");
  const r = await D.access.show(mac).catch(e => ({ error: String(e.message || e) }));
  if (r && r.ok) { H.toast(`📂 Access: ${ACC_FORMS[r.form] || r.form}${r.count > 1 ? " · " + r.count + " רשומות" : ""}`); return; }
  const e = (r && r.error) || "?";
  H.toast(e === "nofile" ? "לא נבחר קובץ Access במחשב הזה (🗂️ סוכן הלקוחות: קובץ הלקוחות, טבלת הרשת או מפת הנתבים)"
    : e === "noaccess" ? "Microsoft Access לא מותקן במחשב הזה"
    : e === "notfound" ? `ה-MAC ${r.mac || mac} לא נמצא בטבלאות של קובץ ה-Access`
    : e === "noforms" ? "ה-MAC נמצא, אבל בקובץ אין את דפי הניווט – להריץ build-forms.cmd על הקובץ"
    : e === "bad-mac" ? "אין למכשיר הזה כתובת MAC" : "❌ Access: " + e);
}
/** 📡 Search the network table: MAC (also part of it), owner, house, extension... */
function netSearch(q) {
  H.sheet("📡 טבלת הרשת", `<div class="row"><input id="ntQ" value="${H.esc(q || "")}" placeholder="🔎 MAC / שם / בית / שלוחה…" style="min-width:280px" autocomplete="off"><button class="btn ghost" id="ntBack">← חזרה לניטור</button></div><div id="ntOut"></div>`);
  const $ = id => document.getElementById(id);
  const draw = () => {
    const t = $("ntQ").value.trim().toLowerCase(), k = macK(t);
    const all = Object.entries(netRecs);
    const hits = !t ? [] : all.filter(([id, r]) => (k.length >= 4 && id.includes(k)) || String(r.k || "").includes(t)).slice(0, 100);
    $("ntOut").innerHTML = !all.length ? `<div class="field">טבלת הרשת עוד לא עלתה לענן. במחשב עם קובץ ה-Access: 🗂️ סוכן לקוחות ← 📡 טבלת רשת.</div>`
      : !t ? `<div class="sub">${all.length} כתובות MAC בטבלה. מקלידים MAC, שם או בית.</div>`
      : !hits.length ? `<div class="sub">לא נמצא.</div>`
      : `<table style="width:100%;border-collapse:collapse">${hits.map(([id, r]) => { const dev = monDevs.find(d => macK(d.mac) === id);
          return `<tr data-nr="${id}" style="border-top:1px solid var(--line);cursor:pointer"><td><b>${H.esc(r.owner || "—")}</b>${r.house ? `<div class="sub">בית ${H.esc(r.house)}</div>` : ""}</td>
          <td style="direction:ltr;text-align:right">${H.esc(r.mac)}</td><td class="sub">${dev ? (dev.st === "up" ? "🟢" : dev.st === "down" ? "🔴" : "⚪") + " בניטור · " + H.esc(dev.host) : "לא בניטור"}</td></tr>`; }).join("")}</table>`;
    document.querySelectorAll("[data-nr]").forEach(tr => tr.onclick = () => netShow(netRecs[tr.dataset.nr]));
  };
  $("ntQ").oninput = draw; $("ntBack").onclick = () => monDialog(); draw(); $("ntQ").focus();
}

// ---------------------------------------------------------------- agent settings
let agDraft = null;   // the client file / table chosen in the agent window and not saved yet
async function agentDialog() {
  if (!H) return;
  if (!H.isRealOwner()) {
    H.sheet("🗂️ סוכן לקוחות", `<div class="field">את רשימת הלקוחות בענן מעלה רק מנהל-העל של הארגון (בעל הארגון).</div>`);
    return;
  }
  const a = await D.agent.get();
  const o = await getDoc(doc(H.db, "orgs", H.org()));
  const cfg = (o.data() || {}).clients || {};
  let file = a.file || "", table = a.table || "", tables = [], prev = null;
  // 📄 26.12-6: a file / table that was chosen and not saved yet is kept (also when the window is closed and opened again) and
  // marked, with its own save button - it used to vanish without a word, and the old file "came back"
  if (agDraft && (agDraft.file !== file || agDraft.table !== table)) { file = agDraft.file; table = agDraft.table; tables = agDraft.tables || []; } else agDraft = null;
  const dirty = () => file !== (a.file || "") || table !== (a.table || "");

  const render = () => {
    const heads = prev && prev.headers ? prev.headers : [];
    const det = heads.length ? detect(heads, prev.rows || []) : null;
    const macIdx = heads.length ? macColumns(heads, prev.rows || []) : [];
    const want = cfg.cols && cfg.cols.length ? cfg.cols : heads.filter(h => !sensitive(h) && (USEFUL.some(u => h.toLowerCase().includes(u)) || (det && det.phoneCols.includes(heads.indexOf(h)))));
    H.sheet("🗂️ סוכן לקוחות", `
      <div class="field"><b>מה זה</b>הסוכן קורא את קובץ הלקוחות (Excel / Access) במחשב הזה, ובכל שמירה של הקובץ מעלה לענן רק את השורות שהשתנו –
        כמו "👥 לקוחות בענן" באנדרואיד, אבל מהמחשב, בלי הטלפון. עמודות רגישות (ת"ז, בנק, תאריך לידה…) מסומנות 🔒 ולא עולות אלא אם מסמנים אותן.
        <div class="sub" style="margin-top:6px">מצב: ${H.esc(agentState.text || "כבוי")} · מקור הרשימה בענן: <strong>${cfg.src === "pc" ? "🖥️ המחשב" : "📱 הטלפון"}</strong></div></div>
      <div class="field"><b>📄 קובץ הלקוחות</b><div style="direction:ltr;text-align:right;word-break:break-all">${H.esc(file || "לא נבחר")}</div>
        <div class="row"><button class="btn small ghost" id="agFile">📂 בחר קובץ</button></div>
        ${dirty() ? `<div class="field" style="border:1px solid #fb3;margin:8px 0"><b>⚠️ הבחירה החדשה עוד לא נשמרה</b>הסוכן עדיין עובד עם: <span dir="ltr" style="unicode-bidi:isolate">${H.esc(a.file || "—")}</span>${a.table ? " · " + H.esc(a.table) : ""}.
          בוחרים למטה את הטבלה ואת העמודות, ואז שומרים.
          <div class="row" style="margin-top:6px"><button class="btn small" id="agSave2">💾 שמור את הקובץ החדש</button><button class="btn small ghost" id="agUndo">↩️ בטל – חזור לקובץ השמור</button></div></div>` : ""}
        ${tables.length > 1 || table ? `<label>גיליון / טבלה</label><select id="agTable">${(tables.length ? tables : [table]).map(t => `<option ${t === table ? "selected" : ""}>${H.esc(t)}</option>`).join("")}</select>` : ""}
        ${prev && prev.error ? `<div class="sub late">${H.esc(prev.error)}</div>` : ""}
        ${prev && !prev.error ? `<div class="sub">${prev.count} שורות · עמודת השם: <strong>${H.esc(heads[det.nameCol] || "")}</strong> · טלפון: <strong>${H.esc(det.phoneCols.map(c => heads[c]).join(", ") || "—")}</strong></div>` : ""}</div>
      ${heads.length ? `<div class="field"><b>☁️ אילו עמודות עולות לענן</b>${heads.map((h, i) => `<label class="check" style="margin:0"><input type="checkbox" data-col="${H.esc(h)}"
        ${i === det.nameCol || macIdx.includes(i) ? "checked disabled" : want.includes(h) ? "checked" : ""}> ${sensitive(h) ? "🔒 " : ""}${H.esc(h)}${macIdx.includes(i) ? ' <span class="sub">🏷️ MAC – עולה תמיד (לזיהוי בניטור)</span>' : ""}</label>`).join("")}
        <label>מי רואה את הלקוחות</label><select id="agWho"><option value="all" ${cfg.who !== "admin" ? "selected" : ""}>כל הצוות</option><option value="admin" ${cfg.who === "admin" ? "selected" : ""}>מנהלים בלבד</option></select></div>` : ""}
      <div class="field"><b>📡 טבלת רשת (MAC)</b><div class="sub">שורה לכל כתובת MAC (למשל horizen): בעלים, בית, שלוחה, אלחוטי, סיסמאות… – טבלה באותו קובץ של הלקוחות, או בקובץ נפרד (גיליון Excel, טבלת Access או CSV). עולה לענן <b>למנהלים בלבד</b>. בניטור – השם לפי ה-MAC, והרשומה המלאה נפתחת מהמכשיר.</div>
        <div class="sub"><b>מאיפה נטענת הטבלה</b> (מקור אחד בכל פעם):</div>
        <div class="row">${[["pc", "🖥️ המחשב הזה"], ["phone", "📱 הטלפון"], ["cloud", "☁️ ענן (Google Drive)"]].map(([k, t]) => `<button class="btn small ${netSrc === k ? "" : "ghost"}" data-netsrc="${k}">${netSrc === k ? "✓ " : ""}${t}</button>`).join("")}</div>
        ${netSrc === "phone" ? `<div class="sub">בוחרים את הקובץ באפליקציה בטלפון: 🛰️ ניטור ← 📡 טבלת רשת ← 📂 בחר קובץ (Excel או CSV, גם מ-Google Drive) ← גיליון ועמודת בעלים. הטלפון קורא אותו בכל פתיחה של מסך הניטור וב"רענן".</div>
           ${netPhone.at ? `<div class="sub ${netPhone.err ? "late" : ""}">עודכן מהטלפון: ${new Date(netPhone.at).toLocaleString("he-IL")} · ${netPhone.count || 0} כתובות MAC · ${H.esc(netPhone.file || "")}${netPhone.err ? " · " + H.esc(netErrText(netPhone.err)) : ""}</div>` : `<div class="sub late">הטלפון עוד לא העלה את הטבלה</div>`}` : ""}
        ${netSrc === "cloud" ? `<div class="sub">1. משתפים את הקובץ ב-Google Drive עם הכתובת הזו, בהרשאת <b>צפייה</b>:</div>
           <div class="row" style="align-items:center;gap:6px"><span style="direction:ltr;word-break:break-all;flex:1;font-weight:bold">${H.esc(netCloud.sa || mapCloud.sa || "…")}</span>${netCloud.sa || mapCloud.sa ? `<button class="btn small ghost" id="agNetSaCopy">📋 העתק</button>` : ""}</div>
           <div class="sub">2. מדביקים את הקישור לקובץ (Excel, Google Sheets או CSV):</div>
           ${netDrive.id ? `<div class="row" style="align-items:center;gap:6px"><span style="flex:1">📄 ${H.esc(netDrive.name || netDrive.id)}</span><button class="btn small ghost" id="agNetDrvDel" title="הסר">✕</button></div>` : ""}
           <div class="row"><input id="agNetLink" placeholder="קישור מ-Google Drive" style="flex:1;direction:ltr"><button class="btn small ghost" id="agNetLinkAdd">${netDrive.id ? "🔁 החלף" : "➕ הוסף"}</button></div>
           ${(netCloud.sheets || []).length ? `<label>גיליון</label><select id="agNetCSheet">${netCloud.sheets.map(t => `<option ${t === ((cfg.net && cfg.net.table) || netCloud.sheet) ? "selected" : ""}>${H.esc(t)}</option>`).join("")}</select>` : ""}
           ${(netCloud.headers || []).length ? `<label>עמודת הבעלים (השם שיופיע בניטור)</label><select id="agNetCOwner">${netCloud.headers.map(h => `<option ${h === ((cfg.net && cfg.net.owner) || netCloud.owner) ? "selected" : ""}>${H.esc(h)}</option>`).join("")}</select>` : ""}
           <div class="row"><button class="btn small" id="agNetCloudNow">🔄 ${(netCloud.sheets || []).length ? "שמור ובדוק עכשיו" : "בדוק עכשיו"}</button></div>
           <div class="sub">השרת בודק כל 5 דקות אם הקובץ השתנה, ומעדכן רק מה שהשתנה.</div>
           ${netCloud.at ? `<div class="sub ${netCloud.ok ? "" : "late"}">בדיקה אחרונה: ${new Date(netCloud.at).toLocaleString("he-IL")} · ${H.esc(netCloud.name || "")}${netCloud.ok ? ` · ${netCloud.count || 0} כתובות MAC (גיליון ${H.esc(netCloud.sheet || "")})` : " · " + H.esc(netErrText(netCloud.err))}</div>` : ""}` : ""}
        ${netSrc !== "pc" ? "" : !D.agent.table ? `<div class="sub late">צריך לעדכן את On IT ל-Windows לגרסה 1.7.4: https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe</div>` :
        `<label>קובץ</label>
         ${D.agent.netChoose ? `<div style="direction:ltr;text-align:right;word-break:break-all">${netFile ? H.esc(netFile) : `<span class="sub" style="direction:rtl">אותו קובץ כמו הלקוחות${file ? " (" + H.esc(file.split(/[\\/]/).pop()) + ")" : ""}</span>`}</div>
           ${netErr ? `<div class="sub late">${H.esc(netErr)}</div>` : ""}
           <div class="row"><button class="btn small ghost" id="agNetFile">📂 ${netFile ? "קובץ אחר" : "בחר קובץ אחר (Excel / Access / CSV)"}</button>${netFile ? `<button class="btn small ghost" id="agNetSame">↩️ אותו קובץ כמו הלקוחות</button>` : ""}</div>` :
           `<div class="sub late">לבחירת קובץ נפרד (Excel) לטבלת הרשת צריך לעדכן את On IT ל-Windows לגרסה 1.8.1: https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe</div>`}
         <label>${/\.(accdb|mdb)$/i.test(netFile || file) ? "טבלה" : "גיליון"}</label><select id="agNet"><option value="">— בלי —</option>${netTables.map(t => `<option ${t === (cfg.net && cfg.net.table) ? "selected" : ""}>${H.esc(t)}</option>`).join("")}</select>
         <label>עמודת הבעלים (השם שיופיע בניטור)</label><select id="agNetOwner">${netHeads.map(h => `<option ${h === (cfg.net && cfg.net.owner) ? "selected" : ""}>${H.esc(h)}</option>`).join("")}</select>
         <div class="row"><button class="btn small" id="agNetSave">💾 שמור ועלה עכשיו</button></div>`}</div>
      <div class="field"><b>🗺️ מפות נתבים (מי חולק איזה נתב)</b><div class="sub"><b>קובץ Access</b> (מ-Windows 1.9.28): בוחרים את קובץ ה-Access עצמו – On IT מוצא בו את טבלת נקודות הרשת (עמודת MAC ועמודת מזהה) ואת טבלת התושבים שמצביעה עליה, וכל נקודה עם התושבים שלה היא נתב במפה. אין צורך בגיליון מצויר. <b>או</b> קובצי Excel מצוירים – אפשר כמה, למשל קובץ לכל שכונה: כל תא עם כתובת MAC פותח מסגרת – מתחתיו האזור, ואחריו שורות של שם | מספר דירה, עד שורה ריקה. גיליון שהוא טבלה רגילה (שורת כותרות ועמודת MAC, למשל הורייזן) נקרא כטבלה – כל שורה עם כל העמודות שלה. הדיירים עולים לענן כבעלי הנתב (למנהלים בלבד), ובניטור רואים מי מאחורי כל נתב.</div>
        <div class="sub"><b>מאיפה נטענים הקבצים</b> (מקור אחד בכל פעם):</div>
        <div class="row">${[["pc", "🖥️ המחשב הזה"], ["phone", "📱 הטלפון"], ["cloud", "☁️ ענן (Google Drive)"]].map(([k, t]) => `<button class="btn small ${mapSrc === k ? "" : "ghost"}" data-mapsrc="${k}">${mapSrc === k ? "✓ " : ""}${t}</button>`).join("")}</div>
        ${mapSrc === "pc" ? `${!D.map || !D.map.multi ? `<div class="sub late">צריך לעדכן את On IT ל-Windows לגרסה 1.7.8: https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe</div>` :
        `${mapFiles.length ? mapFiles.map((f, i) => { const pf = ((mapPrev && mapPrev.perFile) || []).find(x => x.file === f); return `<div class="row" style="align-items:center;gap:6px"><span style="direction:ltr;text-align:right;word-break:break-all;flex:1">${H.esc(f)}</span><span class="sub">${pf ? (pf.error ? "❌ לא נקרא" : pf.count + " נתבים") : ""}</span><button class="btn small ghost" data-mapdel="${i}" title="הסר">✕</button></div>`; }).join("") : `<div class="sub">לא נבחר קובץ</div>`}
         ${mapPrev && mapPrev.errors && mapPrev.errors.length ? `<div class="sub late">${mapPrev.errors.map(e => H.esc(e.file + " – " + e.error)).join("<br>")}</div>` : ""}
         ${mapPrev && mapPrev.blocks && mapPrev.blocks.length ? `<div class="sub">סה"כ ${mapPrev.blocks.length} נתבים · ${mapPrev.blocks.reduce((n, b) => n + b.units.filter(u => u.name).length, 0)} דירות משויכות · ${mapPrev.blocks.reduce((n, b) => n + b.units.filter(u => !u.name).length, 0)} ריקות</div>
           <div class="sub" style="max-height:160px;overflow:auto">${mapPrev.blocks.map(b => `<div><span style="direction:ltr;display:inline-block">${H.esc(b.mac)}</span> · ${H.esc(typeof b.share === "string" ? (b.share || b.area || "") : b.area + " " + aptRange(b.units.map(u => u.apt)))} · ${H.esc(b.table ? (b.owner || "—") + (b.house ? " · בית " + b.house : "") : (b.units.filter(u => u.name).map(u => u.name).join(", ") || "—"))}${mapFiles.length > 1 ? ` <span class="sub">(${H.esc(b.file || "")})</span>` : ""}</div>`).join("")}</div>` : ""}
         <div class="row"><button class="btn small ghost" id="agMapFile">➕ הוסף קבצים (Excel / Access)</button>${mapFiles.length ? `<button class="btn small" id="agMapOn">✅ ${mapOn ? "שמור ועלה עכשיו" : "הפעל"}</button>` : ""}${mapOn ? `<button class="btn small ghost" id="agMapOff">⏸️ כבה</button>` : ""}</div>
         ${mapOn && mapDirty ? `<div class="sub late">שינית את רשימת הקבצים – לחץ "שמור ועלה עכשיו"</div>` : ""}`}` : ""}
        ${mapSrc === "phone" ? `<div class="sub">בוחרים את הקבצים באפליקציה בטלפון: 📡 ניטור ← 🗺️ מפות נתבים ← ➕ הוסף קבצים (גם מ-Google Drive). הטלפון קורא אותם בכל פתיחה של מסך הניטור וב"רענן".</div>
           ${mapPhone.at ? `<div class="sub">עודכן מהטלפון: ${new Date(mapPhone.at).toLocaleString("he-IL")} · ${mapPhone.count || 0} נתבים · ${H.esc((mapPhone.files || []).join(", "))}</div>` : `<div class="sub late">הטלפון עוד לא העלה מפות</div>`}` : ""}
        ${mapSrc === "cloud" ? `<div class="sub">1. משתפים את הקבצים (או את התיקייה שלהם) ב-Google Drive עם הכתובת הזו, בהרשאת <b>צפייה</b>:</div>
           <div class="row" style="align-items:center;gap:6px"><span style="direction:ltr;word-break:break-all;flex:1;font-weight:bold">${H.esc(mapCloud.sa || "…")}</span>${mapCloud.sa ? `<button class="btn small ghost" id="agMapSaCopy">📋 העתק</button>` : ""}</div>
           <div class="sub">2. מדביקים כאן את הקישור לכל קובץ או לתיקייה (תיקייה = כל קובצי האקסל שבה):</div>
           ${mapDrive.map((e, i) => `<div class="row" style="align-items:center;gap:6px"><span style="flex:1">${e.kind === "folder" ? "📁" : "📄"} ${H.esc(e.name || e.id)}</span><button class="btn small ghost" data-mapdrv="${i}" title="הסר">✕</button></div>`).join("") || `<div class="sub">עוד לא נוסף קישור</div>`}
           <div class="row"><input id="agMapLink" placeholder="קישור מ-Google Drive" style="flex:1;direction:ltr"><button class="btn small ghost" id="agMapLinkAdd">➕ הוסף</button></div>
           <div class="row"><button class="btn small" id="agMapCloudNow">🔄 בדוק עכשיו</button></div>
           <div class="sub">השרת בודק כל 5 דקות אם קובץ השתנה, ומעדכן רק מה שהשתנה. אפשר להשאיר את הקבצים בפורמט xlsx או Google Sheets.</div>
           ${mapCloud.at ? `<div class="sub ${mapCloud.ok ? "" : "late"}">בדיקה אחרונה: ${new Date(mapCloud.at).toLocaleString("he-IL")} · ${(mapCloud.files || []).map(f => H.esc(f.name + ": " + (f.err ? "❌ " + f.err : f.count + " נתבים"))).join(" · ") || ""}${mapCloud.err ? "<br>" + H.esc(mapCloudErr(mapCloud.err)) : ""}</div>` : ""}` : ""}</div>
      <div class="row">
        <button class="btn" id="agOn" ${heads.length ? "" : "disabled"}>✅ ${a.on ? "שמור" : "הפעל"} – המחשב הוא המקור</button>
        ${a.on ? `<button class="btn ghost" id="agNow">🔄 סנכרן עכשיו</button><button class="btn ghost" id="agOff">⏸️ כבה – הטלפון חוזר להיות המקור</button>` : ""}
      </div>
      <p class="sub">כשהמחשב הוא המקור, הטלפון מפסיק להעלות את הרשימה (אחרת שני המקורות ידרסו זה את זה). הקובץ עצמו לא עולה לשום מקום – רק העמודות שסימנת.
      כדי שהסוכן יעבוד, On IT צריכה לרוץ (גם ברקע – האייקון ליד השעון). מומלץ: קובץ ← "הפעל עם Windows".</p>`);
    const $ = id => document.getElementById(id);
    $("agFile").onclick = async () => {
      const r = await D.agent.choose(); if (!r) return;
      file = r.file; tables = r.tables || []; table = tables[0] || "";
      agDraft = { file, table, tables };
      prev = r.error ? { error: r.error } : await D.agent.preview(file, table);
      render();
    };
    if ($("agSave2")) $("agSave2").onclick = () => { const b = $("agOn"); if (b && !b.disabled) b.click(); else H.toast("אי אפשר לשמור: הטבלה שנבחרה לא נקראה – לבחור טבלה אחרת"); };
    if ($("agUndo")) $("agUndo").onclick = async () => { agDraft = null; file = a.file || ""; table = a.table || ""; tables = file && D.agent.tables ? await D.agent.tables(file).catch(() => []) : []; prev = file ? await D.agent.preview(file, table) : null; render(); };
    document.querySelectorAll("[data-mapsrc]").forEach(b => b.onclick = async () => {
      const v = b.dataset.mapsrc; if (v === mapSrc) return;
      await updateDoc(doc(H.db, "orgs", H.org()), { "clients.mapSrc": v }); mapSrc = v;
      H.toast(v === "pc" ? "🗺️ המקור: המחשב הזה" : v === "phone" ? "🗺️ המקור: הטלפון" : "🗺️ המקור: הענן (Google Drive)");
      if (v === "pc") await mapUpload(true).catch(() => {});
      if (v === "cloud") callFn("routerMapNow", { org: H.org(), saOnly: !mapDrive.length }).then(r => { mapCloud = { ...mapCloud, ...r }; render(); }).catch(e => H.toast("נכשל: " + (e.message || e)));
      render();
    });
    const saveDrive = () => updateDoc(doc(H.db, "orgs", H.org()), { "clients.mapDrive": mapDrive });
    if ($("agMapLinkAdd")) $("agMapLinkAdd").onclick = async () => {
      const raw = $("agMapLink").value, id = driveId(raw);
      if (!id) { H.toast("זה לא נראה כמו קישור מ-Google Drive"); return; }
      if (mapDrive.some(e => e.id === id)) { H.toast("כבר ברשימה"); return; }
      mapDrive.push({ id, kind: /\/folders\//.test(raw) ? "folder" : "file", name: "" }); await saveDrive(); render();
    };
    document.querySelectorAll("[data-mapdrv]").forEach(b => b.onclick = async () => { mapDrive.splice(+b.dataset.mapdrv, 1); await saveDrive(); render(); });
    if ($("agMapSaCopy")) $("agMapSaCopy").onclick = () => { navigator.clipboard.writeText(mapCloud.sa).then(() => H.toast("הועתק")); };
    if ($("agMapCloudNow")) $("agMapCloudNow").onclick = async () => {
      H.toast("🔄 בודק את הקבצים ב-Drive…");
      try {
        const r = await callFn("routerMapNow", { org: H.org() });
        const c = (((await getDoc(doc(H.db, "orgs", H.org()))).data() || {}).clients || {});
        mapCloud = c.mapCloud || mapCloud;
        mapDrive = (c.mapDrive || mapDrive).map(e => { const f = (mapCloud.files || []).find(x => x.id === e.id); return f && !e.name ? { ...e, name: f.name } : e; });
        H.toast(r.error ? "❌ " + mapCloudErr(r.error) : `🗺️ ${r.count || 0} נתבים · ${r.put || 0} עודכנו, ${r.gone || 0} נמחקו`);
      } catch (e) { H.toast("נכשל: " + (e.message || e)); }
      render();
    };
    const mapRefresh = async () => { mapPrev = mapFiles.length ? await D.map.preview(mapFiles) : null; render(); };
    if ($("agMapFile")) $("agMapFile").onclick = async () => { const fs = await D.map.choose(); if (!fs) return; mapFiles = [...new Set(mapFiles.concat(fs))]; mapDirty = true; await mapRefresh(); };
    document.querySelectorAll("[data-mapdel]").forEach(b => b.onclick = async () => { mapFiles.splice(+b.dataset.mapdel, 1); mapDirty = true; await mapRefresh(); });
    if ($("agMapOn")) $("agMapOn").onclick = async () => {
      await D.map.set({ files: mapFiles, on: true }); mapOn = true; mapDirty = false;
      H.toast("🗺️ מפות הנתבים עולות…"); await mapUpload(true).catch(e => H.toast("נכשל: " + (e.code || e.message))); render();
    };
    if ($("agMapOff")) $("agMapOff").onclick = async () => { await D.map.set({ files: mapFiles, on: false }); mapOn = false; mapDirty = false; await rmapWrite({}, "pc", true).catch(() => {}); H.toast("🗺️ מפות הנתבים כבויות"); render(); };
    if ($("agTable")) $("agTable").onchange = async e => { table = e.target.value; agDraft = dirty() ? { file, table, tables } : null; prev = await D.agent.preview(file, table); render(); };
    if ($("agNow")) $("agNow").onclick = () => { D.agent.now(); H.toast("הסנכרון התחיל"); };
    if ($("agOff")) $("agOff").onclick = async () => {
      await D.agent.set({ file, table, on: false });
      try { await updateDoc(doc(H.db, "orgs", H.org()), { "clients.src": "phone" }); } catch (e) { H.toast("נכשל: " + e.code); }
      state("off", "כבוי"); H.toast("הסוכן כובה – הטלפון הוא המקור"); agentDialog();
    };
    if ($("agOn")) $("agOn").onclick = async () => {
      const cols = [...document.querySelectorAll("[data-col]")].filter(x => x.checked).map(x => x.dataset.col);
      const sens = cols.filter(sensitive);
      if (sens.length && !confirm("לסמן עמודות רגישות לענן?\n" + sens.join(", "))) return;
      try {
        // dotted paths: the other settings under clients (📡 net, 🗺️ maps) stay as they are
        await updateDoc(doc(H.db, "orgs", H.org()), { "clients.on": true, "clients.cols": cols, "clients.who": $("agWho").value, "clients.src": "pc", "clients.by": (H.me().email || ""), "clients.updated": serverTimestamp() });
        cfg.on = true; cfg.cols = cols; cfg.who = $("agWho").value; cfg.src = "pc";
        await D.agent.set({ file, table, on: true });
        agDraft = null; a.file = file; a.table = table; a.on = true;
        H.toast("✅ הסוכן פועל – הלקוחות עולים לענן");
        H.goTab("me");
      } catch (e) { H.toast("השמירה נכשלה: " + (e.code || e.message)); }
    };
  };
  if (file) {
    prev = await D.agent.preview(file, table);
    // every table of the file is offered (only the saved one used to be listed: another table meant choosing the file again)
    if (!tables.length) tables = D.agent.tables ? await D.agent.tables(file).catch(() => []) : [];
    if (table && !tables.includes(table)) tables = [table].concat(tables);
  }
  const cc0 = ((await getDoc(doc(H.db, "orgs", H.org()))).data() || {}).clients || {};
  // 📡 the network table's source: this PC / the phone / the server from Google Drive
  let netSrc = cc0.netSrc || "pc", netPhone = cc0.netPhone || {}, netCloud = cc0.netCloud || {}, netDrive = cc0.netDrive || {};
  let mapSrc = mapSrcOf(cc0), mapDrive = Array.isArray(cc0.mapDrive) ? [...cc0.mapDrive] : [], mapCloud = cc0.mapCloud || {}, mapPhone = cc0.mapPhone || {};
  if (mapSrc === "cloud" && !mapCloud.sa) callFn("routerMapNow", { org: H.org(), saOnly: true }).then(r => { mapCloud.sa = r.sa; render(); }).catch(() => {});
  const mapCfg = D.map && D.map.multi ? await D.map.get().catch(() => ({ files: [], on: false })) : { files: [], on: false };
  let mapFiles = [...(mapCfg.files || [])], mapOn = !!mapCfg.on, mapDirty = false, mapPrev = null;
  if (mapFiles.length) mapPrev = await D.map.preview(mapFiles);
  let netTables = [], netHeads = [], netFile = D.agent.netChoose ? a.netFile || "" : "", netErr = "";
  const netPath = () => netFile || file;
  const netTablesOf = async () => !D.agent.tables || !netPath() ? [] : D.agent.tables(netPath()).catch(() => []);
  netTables = await netTablesOf();
  const netHeadsOf = async t => { if (!t || !D.agent.table || !netPath()) return []; const d = await D.agent.preview(netPath(), t); return d && d.headers ? d.headers : []; };
  const netPick = async t => {   // a sheet / table chosen: its headers, and the owner column guessed again if needed
    cfg.net = { ...(cfg.net || {}), table: t }; netHeads = await netHeadsOf(t);
    if (!netHeads.includes(cfg.net.owner)) cfg.net.owner = netHeads.find(h => NET_OWNER.test(h) && !netSecret(h)) || netHeads[0] || "";
  };
  netHeads = await netHeadsOf(cfg.net && cfg.net.table);
  // the 📡 controls are redrawn with the dialog: handled by delegation (once per dialog)
  const onChange = async e => {
    if (!e.target || e.target.id !== "agNet") return;
    await netPick(e.target.value);
    render();
  };
  const onClick = async e => {
    const id = e.target && e.target.id;
    const org = () => doc(H.db, "orgs", H.org());
    const src = e.target && e.target.dataset && e.target.dataset.netsrc;
    if (src) {   // 📡 the source of the network table
      if (src === netSrc) return;
      try {
        await updateDoc(org(), { "clients.netSrc": src }); netSrc = src;
        H.toast(src === "pc" ? "📡 המקור: המחשב הזה" : src === "phone" ? "📡 המקור: הטלפון" : "📡 המקור: הענן (Google Drive)");
        if (src === "pc" && cfg.net && cfg.net.on) await netUpload(true);
        if (src === "cloud") callFn("routerMapNow", { org: H.org(), saOnly: !netDrive.id }).then(r => { if (r.sa) netCloud.sa = r.sa; render(); }).catch(() => {});
      } catch (err) { H.toast("נכשל: " + (err.code || err.message)); }
      render(); return;
    }
    if (id === "agNetSaCopy") { navigator.clipboard.writeText(netCloud.sa || mapCloud.sa).then(() => H.toast("הועתק")); return; }
    if (id === "agNetDrvDel") { netDrive = {}; await updateDoc(org(), { "clients.netDrive": {} }); render(); return; }
    if (id === "agNetLinkAdd") {
      const fid = driveId(document.getElementById("agNetLink").value);
      if (!fid) { H.toast("זה לא נראה כמו קישור לקובץ ב-Google Drive"); return; }
      netDrive = { id: fid, name: "" };
      await updateDoc(org(), { "clients.netDrive": netDrive, "clients.net.table": "", "clients.net.on": true });
      cfg.net = { ...(cfg.net || {}), table: "", on: true };
    }
    if (id === "agNetLinkAdd" || id === "agNetCloudNow") {
      const sh = document.getElementById("agNetCSheet"), ow = document.getElementById("agNetCOwner");
      if (id === "agNetCloudNow" && (sh || ow)) {
        const net = { ...(cfg.net || {}), on: true, table: sh ? sh.value : "", owner: sh && sh.value !== netCloud.sheet ? "" : ow ? ow.value : "" };
        await updateDoc(org(), { "clients.net": net }); cfg.net = net;
      }
      H.toast("🔄 בודק את הקובץ ב-Drive…");
      try {
        const r = await callFn("routerMapNow", { org: H.org(), net: true });
        const c = (((await getDoc(org())).data() || {}).clients || {});
        netCloud = c.netCloud || netCloud; netDrive = c.netDrive || netDrive;
        H.toast(r.error ? "❌ " + netErrText(r.error) : `📡 ${r.count || 0} כתובות MAC · ${r.put || 0} עודכנו, ${r.gone || 0} נמחקו`);
      } catch (err) { H.toast("נכשל: " + (err.message || err)); }
      render(); return;
    }
    if (id === "agNetFile") {   // 📡 the network table from its own file
      const r = await D.agent.netChoose(); if (!r) return;
      netFile = r.file; netErr = r.error ? "הקובץ לא נקרא: " + r.error : ""; netTables = r.tables || [];
      await netPick(netTables.includes(cfg.net && cfg.net.table) ? cfg.net.table : netTables[0] || "");
      if (!netErr) H.toast("📡 בחר גיליון ועמודת בעלים, ואז \"שמור ועלה עכשיו\"");
      render(); return;
    }
    if (id === "agNetSame") { netFile = ""; netErr = ""; netTables = await netTablesOf(); await netPick(netTables.includes(cfg.net && cfg.net.table) ? cfg.net.table : ""); render(); return; }
    if (id !== "agNetSave") return;
    const t = document.getElementById("agNet"), ow = document.getElementById("agNetOwner");
    const net = { on: !!t.value, table: t.value, owner: ow ? ow.value : "", file: netFile ? netFile.split(/[\\/]/).pop() : "" };
    try {
      if (D.agent.netSet) await D.agent.netSet(netFile);
      await updateDoc(doc(H.db, "orgs", H.org()), { "clients.net": net }); cfg.net = net; H.toast(net.on ? "📡 טבלת הרשת עולה…" : "📡 טבלת הרשת כבויה"); if (net.on) await netUpload(true); }
    catch (err) { H.toast("נכשל: " + (err.code || err.message)); }
  };
  if (window.__agNetCh) document.removeEventListener("change", window.__agNetCh);
  if (window.__agNetCl) document.removeEventListener("click", window.__agNetCl);
  window.__agNetCh = onChange; window.__agNetCl = onClick;
  document.addEventListener("change", onChange); document.addEventListener("click", onClick);
  render();
}

// ---------------------------------------------------------------- 🔬 device files: the deep investigation of a device (Windows 1.9.16)
// A device is investigated in depth once - when it is added to the monitoring - and its file is kept by its MAC
// (orgs/{org}/devProfiles/{MAC}; the login that worked is sealed on the server). Afterwards only when asked: here ("investigate
// again"), or by the server once when the device is back after a fault. The request: orgs/{org}/devInv/{id}
// ask -> queued -> take (the agent PC is free) -> ready (the server added the logins) -> collecting -> analyzing -> done / err.
/** a device that names itself like a computer / a phone (DESKTOP-ABC123, Dana-PC, iPhone...) is one - mirrors functions/dev-inv.js */
export const kindByName = n => /^(desktop|laptop|pc|workstation)[-_]|[-_](pc|laptop|desktop)$|^(macbook|imac|ipad|iphone|galaxy|android|redmi|xiaomi|pixel|oneplus)/i.test(String(n || "").trim()) ? "pc" : "";
const INV_ST = { ask: "הבקשה נשלחה…", queued: "ממתין בתור של מחשב הסוכן…", take: "מחשב הסוכן מתחיל…", ready: "מחשב הסוכן מתחיל…", collecting: "מחשב הסוכן מתחקר את המכשיר (עד 3 דקות)…", analyzing: "שומר את התיק…", done: "הסתיים", err: "נכשל" };
const INV_ERR = { timeout: "המכשיר לא ענה בזמן (התחקור נעצר אחרי 8 דקות)", "no-ip": "לא נמצאה כתובת IP למכשיר (לא ב-Forti ולא בטבלת ה-ARP של מחשב הסוכן)", busy: "מחשב הסוכן באמצע תחקור אחר", "bad-args": "פרטי המכשיר לא תקינים (כתובת / MAC)",
  "no-answer": "שום דבר לא עונה בכתובת שהוזנה (לא ping ולא דף ניהול). לא נוסתה סיסמה", "other-mac": "בכתובת שהוזנה עונה מכשיר אחר. לא נוסתה סיסמה" };
/**
 * 🔎 Windows 1.9.34: why no address was found - what the agent PC asked and what each source said (data.find of a failed request).
 * Before it "not on the Forti" was said also when the Forti had not been read at all. -> lines of plain text
 */
const FORTI_ERR = t => /no-pass/i.test(t) ? "אין סיסמה שמורה" : /auth|permission|denied|401|403/i.test(t) ? "המשתמש או הסיסמה לא התקבלו" : /timed? ?out|EHOSTUNREACH|ENETUNREACH|ECONNREFUSED|ENOTFOUND/i.test(t) ? "הוא לא עונה מהמחשב הזה" : t && t !== "?" ? t : "סיבה לא ידועה";
export function findLines(f, pc) {
  if (!f) return [];
  const out = [], fl = Array.isArray(f.forti) ? f.forti : [];
  if (!fl.length) out.push(`⚠️ ה-Forti לא נשאל: במחשב הסוכן ${pc} לא שמורים משתמש וסיסמה שלו`);
  for (const x of fl) out.push(x.err ? `⚠️ הקריאה מה-Forti ${x.host} נכשלה: ${FORTI_ERR(x.err)}`
    : x.port ? `🔌 ה-Forti ${x.host} רואה את ה-MAC (${x.port}), אבל אין לו כתובת IP – מתאים לסוויץ' בלי ניהול`
      : !x.n ? `⚠️ ה-Forti ${x.host} נקרא אבל לא החזיר אף מכשיר – כדאי לבדוק את ההרשאות של המשתמש`
        : `✔️ ה-Forti ${x.host} נקרא (${x.n} מכשירים), וה-MAC הזה לא ביניהם`);
  const nets = (f.nets || []).filter(Boolean).join(", ");
  out.push(f.swept ? `✔️ נסרקו ${f.swept} כתובות ברשת של המחשב${nets ? ` (${nets})` : ""}, והמכשיר לא ענה` : `⚠️ לא נסרקה רשת${nets ? ` (${nets})` : " – המחשב לא מחובר לרשת"}`);
  if (f.hint) out.push(`✔️ נבדקה גם הכתובת האחרונה הידועה, ${f.hint} – לא אומת שהמכשיר הזה שם`);
  return out;
}
const INV_SRC = { manual: "הוזנה ידנית", ssh: "הסיסמה שנשמרה ל-SSH", saved: "הסיסמה שנשמרה בתחקור הקודם", net: "טבלת הרשת", org: "סיסמאות ברירת המחדל של הארגון", factory: "סיסמת היצרן (ברירת מחדל!)" };
const INV_BSRC = { web: "דף הניהול", ssh: "SSH", fdb: "טבלת ה-MAC", arp: "טבלת ה-ARP", lldp: "LLDP", forti: "Forti" };
const INV_DIALECT = { cisco: "Cisco / דומה", hp: "HP / Aruba", mikrotik: "MikroTik", edgeswitch: "Ubiquiti EdgeSwitch", linux: "Linux (EdgeRouter / UniFi / OpenWrt)" };
const invWhen = t => t ? new Date(t).toLocaleString("he-IL", { day: "numeric", month: "numeric", year: "2-digit", hour: "2-digit", minute: "2-digit" }) : "";
/**
 * 🏷️ The devices of an agent PC that no longer reports (this PC under its old name, a PC that was replaced) move to this PC:
 * their site, the investigations that wait for the old name (asked again for this one), and the old agent's record.
 */
async function monMovePc(from, quiet) {
  if (!H.isAdmin() || !monPc || !from || from === monPc) return;
  const olds = monDevs.filter(d => d.site === "pc:" + from);
  if (!quiet && !confirm(`להעביר את ${olds.length} המכשירים של "${from}" למחשב הזה (${monPc})?\n\nמעכשיו המחשב הזה יבדוק אותם, ולכן הוא צריך להיות באותה רשת שלהם. מתאים כש-"${from}" הוא המחשב הזה בשמו הישן, או מחשב שהוחלף.`)) return;
  let n = 0;
  for (const d of olds) { try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), { site: "pc:" + monPc }); d.site = "pc:" + monPc; n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } }
  // investigations still waiting for the old name: closed there and asked again for this PC
  let again = 0;
  try {
    const qs = await getDocs(query(monCol("devInv"), where("pc", "==", from), where("state", "==", "queued")));
    for (const x of qs.docs) {
      await updateDoc(x.ref, { state: "err", err: "המחשב " + from + " הוחלף ב-" + monPc + " – התחקור התבקש מחדש" }).catch(() => { });
      const d = monDevs.find(v => v.id === x.get("dev"));
      if (d && await invAsk(d, true)) again++;
    }
  } catch (e) { console.warn("move pc: requests", e); }
  try { await deleteDoc(doc(H.db, "orgs", H.org(), "monAgents", from)); } catch (e) { console.warn("move pc: agent record", e); }
  try { const kp = "onit-mon-pc-" + H.org() + "-prev"; localStorage.setItem(kp, JSON.stringify(JSON.parse(localStorage.getItem(kp) || "[]").filter(x => x !== from))); } catch (e) { }
  H.toast(`🏷️ ${n} מכשירים עברו מ-${from} ל-${monPc}` + (again ? ` · ${again} תחקורים התבקשו מחדש` : ""));
}
/** 🗑️ The record of an agent PC that is gone (an old name, a PC that was removed) and has no devices: deleted, with what waited for it. */
async function monForgetPc(pc) {
  if (!H.isAdmin() || !pc || pc === monPc) return;
  if (monDevs.some(d => d.site === "pc:" + pc)) { H.toast("למחשב הזה עדיין יש מכשירים – קודם מעבירים אותם"); return; }
  if (!confirm(`למחוק את רשומת מחשב הסוכן "${pc}"?\n\nאין לו מכשירים בניטור. אם המחשב הזה עוד קיים ו-On IT ירוץ בו, הוא יירשם מחדש לבד.`)) return;
  try {
    const qs = await getDocs(query(monCol("devInv"), where("pc", "==", pc), where("state", "==", "queued")));
    for (const x of qs.docs) await updateDoc(x.ref, { state: "err", err: "מחשב הסוכן " + pc + " נמחק" }).catch(() => { });
  } catch (e) { console.warn("forget pc: requests", e); }
  try { await deleteDoc(doc(H.db, "orgs", H.org(), "monAgents", pc)); H.toast("🗑️ הרשומה של " + pc + " נמחקה"); }
  catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
}
/** The agent's side: the investigations asked for this PC, one at a time, in the order they were asked. */
function invWatch() {
  if (!monPc || !D.inv) return;
  const queue = [], seen = new Set();
  let running = false;
  const one = async ref => {
    await updateDoc(ref, { state: "take", agentAt: Date.now() });
    // the server adds the logins now (ready) - they are in the cloud only for these seconds
    const v = await new Promise(res => {
      let un = () => { };
      const t = setTimeout(() => { un(); res(null); }, 150000);
      un = onSnapshot(ref, x => { const y = x.exists() ? x.data() : null; if (!y || y.state !== "take") { clearTimeout(t); un(); res(y); } }, () => { clearTimeout(t); res(null); });
    });
    if (!v || v.state !== "ready") return;
    const logins = Array.isArray(v.logins) ? v.logins : [];
    await updateDoc(ref, { state: "collecting", logins: deleteField(), agentAt: Date.now() });
    try {
      // "busy": another window of On IT on this PC (the command screen...) is in the middle of an investigation of its own - this
      // one waits for it (up to 6 minutes) instead of failing. Windows 1.9.24 queues them by itself.
      let r = null;
      for (let k = 0; k < 18; k++) {
        r = await D.inv.run({ host: v.host, url: v.url, mac: v.mac, byMac: !!v.byMac, kind: v.kind, logins, manual: !!v.manual, okMac: v.okMac || "", hint: v.hint || "", alts: v.alts || [] });
        if (!r || r.err !== "busy") break;
        await new Promise(res => setTimeout(res, 20000));
      }
      // (a missing address keeps its first words - the queue screens here and on the phone tell it apart from a failure by them)
      if (r && r.err === "no-ip" && r.find) await updateDoc(ref, { state: "err", err: `לא נמצאה כתובת IP למכשיר (חיפש: ${monPc})`, data: { find: r.find } });
      else if (!r || r.err) await updateDoc(ref, { state: "err", err: (INV_ERR[r && r.err] || "התחקור נכשל: " + ((r && r.err) || "?")) + (r && r.seenMac ? ` (${r.seenMac})` : "") });
      else await updateDoc(ref, { state: "analyzing", data: r });
    } catch (e) { await updateDoc(ref, { state: "err", err: String(e.message || e).slice(0, 150) }).catch(() => { }); }
  };
  const next = async () => {
    if (running) return;
    const ref = queue.shift();
    if (!ref) return;
    running = true;
    try { await one(ref); } catch (e) { /* this one is left to the server's timeout; the queue goes on */ }
    running = false;
    setTimeout(next, 2000);
  };
  onSnapshot(query(collection(H.db, "orgs", H.org(), "devInv"), where("pc", "==", monPc), where("state", "==", "queued")), s => {
    // (a request the server put back in the queue - the agent PC was restarted in the middle - is taken again: its "tries" moved)
    const keyOf = x => x.id + ":" + (x.get("tries") || 0);
    s.docChanges().filter(ch => ch.type !== "removed" && !seen.has(keyOf(ch.doc))).sort((a, b) => (a.doc.get("at") || 0) - (b.doc.get("at") || 0))
      .forEach(ch => { seen.add(keyOf(ch.doc)); queue.push(ch.doc.ref); });
    next();
  }, () => { });
}
/** what helps the agent PC to find a device by its MAC: the other MACs confirmed as the same router, and where it was last seen */
const invHelp = (k, hint) => ({ alts: Object.keys(macAlias).filter(a => macK((macAlias[a] || {}).to) === k && a !== k).slice(0, 6), hint: String(hint || "").slice(0, 40) });
/** at = { ip, okMac }: an address a manager typed (or a neighbouring MAC he confirmed) - investigated there, not searched for */
const invAt = at => at && at.ip ? { host: at.ip, url: "http://" + at.ip, byMac: false, manual: true, okMac: at.okMac || "" } : {};
/** a manager asks for an investigation of a monitored device (now, whatever was done before) */
async function invAsk(d, quiet, at, hint) {
  if (!d || !H.isAdmin()) return false;
  if (macK(d.mac).length !== 12) { if (!quiet) H.toast("למכשיר עוד אין כתובת MAC – התיק נשמר לפי MAC"); return false; }
  if (!String(d.site || "").startsWith("pc:")) { if (!quiet) H.toast("תחקור נעשה ממחשב סוכן ברשת של המכשיר – המכשיר הזה נבדק מהענן"); return false; }
  const fdb = d.check === "fdb", host = fdb ? "" : String(d.host || "").trim().replace(/^https?:\/\//i, "").replace(/[/:].*$/, "");
  try {
    await addDoc(monCol("devInv"), { by: H.me().uid, reason: "manual", state: "ask", at: Date.now(), pc: String(d.site).slice(3), dev: d.id, host, url: fdb || !host ? "" : adminUrl(d),
      byMac: fdb || d.idBy === "mac", mac: String(d.mac).toUpperCase(), name: String(d.name || "").slice(0, 100), client: String(d.client || "").slice(0, 100), kind: d.kind || "", maker: String(d.dvendor || "").slice(0, 60),
      ...invHelp(macK(d.mac), d.ipNow || d.ip || hint), ...invAt(at) });
    return true;
  } catch (e) { if (!quiet) H.toast("נכשל: " + (e.code || e.message)); return false; }
}
/** a manager asks for an investigation of a device that is NOT monitored (seen behind a switch): by its MAC, from that switch's agent PC */
async function invAskMac(mac, via, at, hint) {
  const k = macK(mac);
  if (!H.isAdmin() || k.length !== 12 || !via || !via.pc) return false;
  try {
    await addDoc(monCol("devInv"), { by: H.me().uid, reason: "manual", state: "ask", at: Date.now(), pc: String(via.pc), dev: "", host: "", url: "", byMac: true,
      mac: k.replace(/(..)(?!$)/g, "$1:"), name: String(via.name || "").slice(0, 100), client: "", kind: "", maker: String(via.maker || "").slice(0, 60),
      ...invHelp(k, hint), ...invAt(at) });
    return true;
  } catch (e) { H.toast("נכשל: " + (e.code || e.message)); return false; }
}
/**
 * The uplink port of a switch: its MAC table lists there the whole network (27/12: a building's switch showed 34 devices "behind
 * it", 31 of them the rest of the kibbutz seen through its fibre port). The port with most of the MACs - at least 4, and more
 * than half of those whose port is known. Only from a MAC table (SNMP / SSH); a router's own list of clients has no uplink in it.
 */
function uplinkOf(p, behind) {
  if (p.kind === "router") return "";
  const n = {}; let all = 0;
  behind.forEach(x => { if (x.port && (x.src === "fdb" || x.src === "ssh")) { n[x.port] = (n[x.port] || 0) + 1; all++; } });
  const top = Object.keys(n).sort((a, b) => n[b] - n[a])[0];
  return top && n[top] >= 4 && n[top] * 2 > all ? top : "";
}
let invUn = [];
const invStop = () => { invUn.forEach(u => { try { u(); } catch (e) { } }); invUn = []; };
function invBody(p, d) {
  const row = (k, v, ltr) => v ? `<tr><td class="sub" style="white-space:nowrap;padding:2px 0 2px 12px;vertical-align:top">${k}</td><td ${ltr ? 'dir="ltr" style="text-align:right;unicode-bidi:plaintext"' : ""}>${v}</td></tr>` : "";
  const e = H.esc, up = p.uptimeSec ? (p.uptimeSec >= 86400 ? Math.floor(p.uptimeSec / 86400) + " ימים " : "") + Math.floor(p.uptimeSec % 86400 / 3600) + " שעות" : "";
  const lg = p.login || {};
  const login = lg.ok ? `✅ נכנס עם המשתמש <b dir="ltr">${e(lg.user)}</b> · מקור הסיסמה: ${e(INV_SRC[lg.src] || lg.src || "")}${lg.src === "factory" ? ` <b style="color:#f80">⚠️ כדאי להחליף אותה</b>` : ""}`
    : lg.err === "no-web" ? "אין למכשיר דף ניהול שעונה (אין פורט רשת פתוח)" : lg.err === "no-pass" ? "אין סיסמה לנסות – אפשר להוסיף בטבלת הרשת או ב\"🔑 סיסמאות נתבים\""
      : String(lg.err || "").startsWith("no-form") ? "לא נמצא טופס כניסה בדף הניהול (הדף לא נטען עד הסוף, או שהכניסה שלו בנויה אחרת) – הסיסמאות לא נוסו" + (/:(\d+)/.test(lg.err) ? ` · ${RegExp.$1} בקשות של הדף נחסמו` : "")
      : `❌ אף סיסמה לא התאימה${lg.tried ? ` (${lg.tried} ניסיונות)` : ""}`;
  const monBy = {}; monDevs.forEach(x => { const k = macK(x.mac); if (k.length === 12) monBy[k] = x; });
  const behind = p.behind || [], upl = uplinkOf(p, behind), adm = H.isAdmin() && !!p.pc;
  const direct = upl ? behind.filter(x => x.port && x.port !== upl) : [], rest = upl ? behind.filter(x => !x.port || x.port === upl) : [];
  const bTable = list => `<table style="width:100%;border-collapse:collapse"><tr class="sub"><td>MAC</td><td>IP</td><td>שם</td><td>יצרן</td><td>פורט</td><td>של מי / בניטור</td><td>מקור</td><td></td></tr>${list.map(x => { const k = macK(x.mac), m = monBy[k], who = netRecs[k] ? netWho(netRecs[k]) : "";
    return `<tr style="border-top:1px solid var(--line,#444)"><td dir="ltr">${e(x.mac)}</td><td dir="ltr">${e(x.ip)}</td><td>${e(x.name)}</td><td class="sub">${x.rnd || /^.[26AE]/.test(k) ? "📱 MAC אקראי (טלפון / מחשב)" : e(x.maker || "")}</td><td dir="ltr">${e(x.port)}${x.vlan ? ` <span class="sub">VLAN ${x.vlan}</span>` : ""}</td>
      <td>${m ? `${m.st === "up" ? "🟢" : m.st === "down" ? "🔴" : "⚪"} ${e(m.name || "")}` : e(who || "")}</td><td class="sub">${e(INV_BSRC[x.src] || x.src || "")}</td>
      <td>${adm ? `<button class="btn small ghost" data-bh="${e(k)}" data-bp="${e(x.port || "")}" data-bm="${e(x.maker || "")}" title="התיק של המכשיר הזה – תחקור לפי ה-MAC">🔬</button>` : ""}</td></tr>`; }).join("")}</table>`;
  return `<table style="border-collapse:collapse;width:100%">
    ${row("יצרן ודגם", e([p.maker, p.model].filter(Boolean).join(" ")))}${row("סוג", e(kindLabel(p.kind)))}${row("קושחה", e(p.fw), 1)}${row("מספר סידורי", e(p.serial), 1)}${row("חומרה", e(p.hw), 1)}
    ${row("MAC", e(p.mac), 1)}${row("כתובת IP", e(p.ip), 1)}${row("השם במכשיר", e(p.sysName))}${row("מיקום (כפי שהוגדר בו)", e(p.sysLocation))}${row("איש קשר (במכשיר)", e(p.sysContact))}
    ${row("תיאור (SNMP)", e(p.sysDescr), 1)}${row("פועל ברצף", up)}${row("פורטים פתוחים", e((p.ports || []).join(", ")), 1)}${row("דף הניהול", e([p.web, p.webServer].filter(Boolean).join(" · ")), 1)}${row("SSH", e(p.ssh), 1)}
    ${row("SNMP", p.snmpComm ? (p.snmpComm === "public" ? `עונה ל-community הרגיל "public" <span class="sub">(כדאי להחליף)</span>` : "עונה (community של הארגון)") : "לא עונה")}
    ${row("כניסה לממשק הניהול", login)}${row("כניסה ב-SSH", !p.sshLogin ? "" : p.sshLogin.ok ? `✅ נכנס עם המשתמש <b dir="ltr">${e(p.sshLogin.user)}</b>${p.sshLogin.dialect ? ` · ${e(INV_DIALECT[p.sshLogin.dialect] || p.sshLogin.dialect)}` : " · ממשק לא מזוהה (לא נקרא מידע)"}${p.sshLogin.macs ? ` · ${p.sshLogin.macs} שורות MAC / ARP` : ""}` : p.sshLogin.err === "ssh-auth" ? "❌ אף סיסמה לא התאימה" : `לא נקרא (${e(p.sshLogin.err || "")})`)}${row("טיב הקו ממחשב הסוכן", p.net ? `${p.net.ms}ms · אובדן ${p.net.loss}%` : "")}
    ${row("דפים שנקראו", e((p.pages || []).join(" · ")))}</table>
    ${(p.facts || []).length ? `<details class="mg"><summary style="padding:6px 0;font-weight:600">📄 פרטים מדפי הניהול (${p.facts.length})</summary><table style="width:100%">${p.facts.map(f => row(e(f.k), e(f.v), 1)).join("")}</table></details>` : ""}
    ${(p.ifaces || []).length ? `<details class="mg"><summary style="padding:6px 0;font-weight:600">🔌 פורטים (${p.ifaces.filter(x => x.up).length} פעילים מתוך ${p.ifaces.length})</summary><table style="width:100%;direction:ltr">${p.ifaces.map(x =>
      `<tr><td>${x.up ? "🟢" : "⚪"} ${e(x.name)}</td><td class="sub">${e(x.alias)}</td><td class="sub">${x.up && x.mbps ? x.mbps + " Mbps" : ""}</td><td class="sub">${e(x.mac)}</td></tr>`).join("")}</table></details>` : ""}
    ${(p.lldp || []).length ? `<details class="mg" open><summary style="padding:6px 0;font-weight:600">🔗 שכנים (LLDP) – מה מחובר לאיזה פורט (${p.lldp.length})</summary><table style="width:100%;direction:ltr">${p.lldp.map(x =>
      `<tr><td>${e(x.port)}</td><td><b>${e(x.name)}</b></td><td class="sub">${e(x.rport)}</td><td class="sub">${e(x.mac || "")}</td></tr>`).join("")}</table></details>` : ""}
    ${upl ? `<details class="mg" open><summary style="padding:6px 0;font-weight:600">🔌 מחובר ישירות לפורטים שלו (${direct.length})</summary>
        ${direct.length ? bTable(direct) : `<div class="sub">שום מכשיר לא נראה כרגע בפורטים שלו (חוץ מפורט העלייה).</div>`}
        <div class="sub">פורט שלא מופיע כאן – אין בו כרגע ציוד דלוק. 🔬 בשורה פותח את התיק של אותו מכשיר ומתחקר אותו לפי ה-MAC.</div></details>
      <details class="mg"><summary style="padding:6px 0;font-weight:600">⬆️ נראה דרך פורט העלייה <span dir="ltr">${e(upl)}</span> (${rest.length}) – שאר הרשת, לא מחובר למכשיר הזה</summary>${bTable(rest)}</details>`
    : `<details class="mg" ${behind.length && behind.length <= 60 ? "open" : ""}><summary style="padding:6px 0;font-weight:600">🧩 הציוד שמאחוריו (${p.behindN || behind.length})</summary>
      ${behind.length ? bTable(behind)
        : `<div class="sub">לא נמצא ציוד מאחוריו (המכשיר לא נתן רשימת מכשירים: צריך כניסה לדף הניהול או SNMP).</div>`}</details>`}
    ${(p.changes || []).length ? `<details class="mg" open><summary style="padding:6px 0;font-weight:600">🕘 מה השתנה בין תחקור לתחקור</summary>${p.changes.map(c => `<div><span class="sub">${invWhen(c.at)}</span> · ${e(c.t)}</div>`).join("")}</details>` : ""}
    <div class="sub" style="margin-top:6px">תוחקר ${p.n || 1} פעמים · לראשונה ${invWhen(p.firstAt)} · לאחרונה ${invWhen(p.at)}${p.pc ? " · ממחשב הסוכן " + e(p.pc) : ""}${d ? "" : " · המכשיר כבר לא בניטור"}</div>`;
}
/** the file of one device: d = the monitored device (or null), mac = its MAC */
function invShow(d, mac, back, via) {
  invStop();
  const k = macK(mac || (d && d.mac)), goBack = back || (() => monDialog());
  if (k.length !== 12) { H.toast("למכשיר עוד אין כתובת MAC – התיק נשמר לפי MAC"); return; }
  if (d && d.check === "behind") H.toast("זה סוויץ' שמוגדר בלי כתובת: תחקור יעבוד רק עם 📍 הזן כתובת IP");
  let prof = null, req = null, profLoaded = false, drawn = false;
  // not monitored: the agent PC it is asked from - the one it was seen through, or the one that investigated it before
  const viaNow = () => d ? null : via && via.pc ? via : prof && prof.pc ? { pc: prof.pc, name: prof.name, maker: prof.maker } : null;
  // an agent PC older than 1.9.16 does not know how to investigate: said here, not a request waiting for a day
  const oldAgent = () => { const ag = d ? monAgents.find(a => "pc:" + a.id === d.site) : null; if (!ag) return "";
    const v = String(ag.ver || "0").split(".").map(Number), w = [1, 9, 16]; for (let i = 0; i < 3; i++) if ((v[i] || 0) !== w[i]) return (v[i] || 0) < w[i] ? String(ag.ver || "ישנה") : ""; return ""; };
  // 🔎 no address: what was asked, and the neighbouring MACs (often the other side of the same router) for a manager to confirm.
  // A MAC that has its own record in the tables is another device and is not offered.
  const nearOf = () => ((((req || {}).data || {}).find || {}).near || []).filter(x => { const a = macK(x.mac), t = netRecs[a]; return a.length === 12 && a !== k && !(t && t.aliasOf !== k) && !monDevs.some(m => macK(m.mac) === a); });
  const whyNot = () => { const f = ((req || {}).data || {}).find; if (!f) return "";
    const near = nearOf();
    return `<div style="margin-top:6px">${findLines(f, req.pc || "").map(t => `<div class="sub">${H.esc(t)}</div>`).join("")}</div>
      ${near.length ? `<div style="margin-top:8px"><b>אולי זה אותו נתב, מהצד השני שלו?</b><div class="sub">לנתב יש בדרך כלל כמה כתובות MAC עוקבות (WAN / LAN / Wi-Fi). מאשרים רק אם זה באמת אותו מכשיר.</div>
        ${near.map((x, i) => `<div class="row" style="align-items:center"><b dir="ltr">${H.esc(x.mac)}</b> <span class="sub" dir="ltr">${H.esc(x.ip)}</span>${H.isAdmin() ? `<button class="btn small" data-near="${i}">✔ זה אותו נתב – תחקר</button>` : ""}</div>`).join("")}</div>` : ""}`; };
  const ask = (at) => { const v = viaNow(), hint = (prof && prof.ip) || ""; return d ? invAsk(d, false, at, hint) : v ? invAskMac(k, v, at, hint) : Promise.resolve(false); };
  const sent = () => H.toast("🔬 התחקור נשלח למחשב הסוכן " + (d ? String(d.site).slice(3) : (viaNow() || {}).pc || ""));
  const draw = () => {
    // the user moved to another screen: the listening ends, nothing is drawn over it
    const sh = document.getElementById("sheet");
    if (drawn && !(sh && sh.classList.contains("open") && sh.querySelector("#ivBack"))) { invStop(); return; }
    if (document.getElementById("ivSave") || document.getElementById("iaGo") || document.getElementById("ivIpGo")) return;   // a form being filled is not redrawn
    drawn = true;
    const busy = req && !["done", "err"].includes(req.state);
    const st = !req ? "" : busy ? `<div class="field" style="border-color:var(--orange)">⏳ ${INV_ST[req.state] || ""}</div>`
      : req.state === "err" && (!prof || (req.at || 0) > (prof.at || 0)) ? `<div class="field" style="border-color:#c33">❌ התחקור האחרון (${invWhen(req.at)}) נכשל: ${H.esc(req.err || "")}${whyNot()}</div>` : "";
    H.sheet("🔬 תיק ציוד – " + ((d && d.name) || (prof && prof.name) || (via && via.name) || mac || ""), `<div class="monWrap">${st}
      ${oldAgent() ? `<div class="field" style="border-color:var(--orange)">⚠️ מחשב הסוכן ${H.esc(String(d.site).slice(3))} בגרסה ${H.esc(oldAgent())} – תחקור ציוד עובד מ-On IT ל-Windows 1.9.16. הוא יתעדכן לבד, או "⬆️ עדכן את הסוכן" במסך הניטור.</div>` : ""}
      ${prof ? invBody(prof, d) : profLoaded ? `<div class="field">המכשיר הזה עוד לא תוחקר.${d && d.inv === "wait" ? " (ממתין שמחשב הסוכן יגלה את ה-MAC שלו)" : ""}<div class="sub">תחקור עומק קורא את כל מה שאפשר על המכשיר – דגם, קושחה, מספר סידורי, פורטים, כניסה לדף הניהול, והציוד שמאחוריו. קריאה בלבד: שום הגדרה לא משתנה במכשיר.</div></div>` : `<div class="field">⏳ טוען…</div>`}
      ${!d && !prof && profLoaded && viaNow() ? `<div class="sub">המכשיר לא בניטור: מחשב הסוכן ${H.esc(viaNow().pc)} יחפש את כתובת ה-IP שלו לפי ה-MAC (ב-Forti ובטבלת ה-ARP שלו) ויתחקר אותו משם.</div>` : ""}
      <div class="row">${(d || viaNow()) && H.isAdmin() ? `<button class="btn" id="ivGo" ${busy ? "disabled" : ""}>🔬 ${prof ? "תחקר שוב עכשיו" : "תחקר עכשיו"}</button>` : ""}
        ${H.isAdmin() ? `<button class="btn ghost" id="ivPw">🔑 הצג שם משתמש וסיסמה</button><button class="btn ghost" id="ivSet">✏️ הזן משתמש וסיסמה</button>${d || viaNow() ? `<button class="btn ghost" id="ivIp" ${busy ? "disabled" : ""}>📍 הזן כתובת IP</button>` : ""}` : ""}
        ${prof && prof.adminUrl && d ? `<button class="btn ghost" id="ivAdm">🌐 דף הניהול</button>` : ""}
        ${prof ? `<button class="btn ghost" id="ivAcc">💾 ל-Access</button>` : ""}<button class="btn ghost" id="ivBack">← חזרה</button></div><div id="ivOut"></div></div>`);
    const $ = id => document.getElementById(id);
    $("ivBack").onclick = () => { invStop(); goBack(); };
    if ($("ivGo")) $("ivGo").onclick = async () => { $("ivGo").disabled = true; if (await ask()) sent(); else if ($("ivGo")) $("ivGo").disabled = false; };
    // 📍 the manager knows the address: investigated there (the agent PC checks first that it is not another device)
    if ($("ivIp")) $("ivIp").onclick = () => {
      $("ivOut").innerHTML = `<div class="field">📍 כתובת ה-IP של המכשיר, כפי שמחשב הסוכן מגיע אליה. הסיסמאות של המכשיר ינוסו בכתובת הזו.
        <div class="row"><input id="ivIpV" placeholder="192.168.1.1" style="direction:ltr" autocomplete="off"><button class="btn" id="ivIpGo">🔬 תחקר בכתובת הזו</button><button class="btn ghost" id="ivIpX">ביטול</button></div></div>`;
      $("ivIpV").focus();
      $("ivIpV").onkeydown = e => { if (e.key === "Enter") $("ivIpGo").click(); };
      $("ivIpX").onclick = () => { $("ivOut").innerHTML = ""; draw(); };
      $("ivIpGo").onclick = async () => {
        const ip = $("ivIpV").value.trim(), n = ip.split(".").map(Number);
        if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(ip) || n.some(x => x > 255) || !n[0] || n[0] === 127 || n[0] > 223) { H.toast("כתובת IP לא תקינה"); return; }
        $("ivIpGo").disabled = true;
        if (await ask({ ip })) { $("ivOut").innerHTML = ""; sent(); draw(); } else if ($("ivIpGo")) $("ivIpGo").disabled = false;
      };
    };
    // ✔ the neighbouring MAC is this router: remembered (when the router is in the network table) and investigated there
    document.querySelectorAll("[data-near]").forEach(b => b.onclick = async () => {
      const x = nearOf()[Number(b.dataset.near)]; if (!x) return;
      const a = macK(x.mac);
      if (!confirm(`לאשר ש-${x.mac} (${x.ip}) הוא אותו מכשיר?\n\nהסיסמאות של המכשיר ינוסו בכתובת הזו, והשיוך יישמר גם לניטור ולדוחות.`)) return;
      b.disabled = true;
      if (netRecs[k] && !netRecs[k].aliasOf && !netRecs[a]) {
        try { await setDoc(doc(H.db, "orgs", H.org(), "macAlias", a), { to: k, who: netWho(netRecs[k]).slice(0, 200), by: H.me().uid, at: Date.now() }); macAlias[a] = { to: k }; netMerge(); }
        catch (e2) { H.toast("השיוך לא נשמר: " + (e2.code || e2.message)); }
      }
      if (await ask({ ip: x.ip, okMac: a })) sent(); else b.disabled = false;
    });
    // 🔬 a device seen behind this one: its own file, investigated from the same agent PC
    document.querySelectorAll("[data-bh]").forEach(b => b.onclick = () => { const bk = b.dataset.bh, md = monDevs.find(x => macK(x.mac) === bk) || null, who = netRecs[bk] ? netWho(netRecs[bk]) : "";
      const here = (d && d.name) || (prof && prof.name) || mac || "";
      invShow(md, bk, () => invShow(d, mac, back, via), { pc: prof.pc, maker: b.dataset.bm, name: who || `מאחורי ${here}${b.dataset.bp ? " · " + b.dataset.bp : ""}` }); });
    if ($("ivAcc")) $("ivAcc").onclick = () => invToAccess([prof]);
    if ($("ivAdm")) $("ivAdm").onclick = () => { const b = document.querySelector(`[data-adm="${CSS.escape(d.id)}"]`); invStop(); if (b) b.click(); else window.open(prof.adminUrl); };
    if ($("ivSet")) $("ivSet").onclick = () => {
      $("ivOut").innerHTML = `<div class="field">✏️ שם המשתמש והסיסמה של המכשיר (דף הניהול / SSH). נשמרים מוצפנים בשרת, ובתחקור הבא הם מנוסים ראשונים.
        <div class="row"><input id="ivU" placeholder="משתמש" style="direction:ltr" autocomplete="off"><input id="ivP" type="password" placeholder="סיסמה" style="direction:ltr" autocomplete="new-password"><button class="btn" id="ivSave">💾 שמור</button></div></div>`;
      $("ivSave").onclick = async () => {
        const u = $("ivU").value.trim(), pw = $("ivP").value;
        if (!u || !pw) { H.toast("צריך משתמש וסיסמה"); return; }
        $("ivSave").disabled = true;
        try {
          const r = await callFn("devSecretSet", { org: H.org(), mac: k, u, p: pw });
          $("ivOut").innerHTML = `<div class="field">${r && r.ok ? "✅ נשמר. \"🔬 תחקר שוב עכשיו\" ינסה אותם ראשונים." : r && r.why === "nokey" ? "מפתח ההצפנה של השרת לא מוגדר – אי אפשר לשמור סיסמאות." : "לא נשמר."}</div>`;
        } catch (e2) { $("ivOut").innerHTML = `<div class="field">נכשל: ${H.esc(e2.message || e2.code || "")}</div>`; }
      };
    };
    if ($("ivPw")) $("ivPw").onclick = async () => {
      $("ivPw").disabled = true;
      try {
        const r = await callFn("devSecretReveal", { org: H.org(), mac: k });
        $("ivOut").innerHTML = r && r.ok ? `<div class="field tx">${r.p ? `🔑 דף הניהול – משתמש: <b dir="ltr" style="user-select:all">${H.esc(r.u)}</b> · סיסמה: <b dir="ltr" style="user-select:all">${H.esc(r.p)}</b>` : ""}
            ${r.sshP ? `${r.p ? "<br>" : ""}🔐 SSH – משתמש: <b dir="ltr" style="user-select:all">${H.esc(r.sshU)}</b> · סיסמה: <b dir="ltr" style="user-select:all">${H.esc(r.sshP)}</b>` : ""}
            <div class="sub">נשמרה ${invWhen(r.at)} · מקור: ${H.esc(INV_SRC[r.src] || r.src || "")} · ההצגה נרשמת. הסיסמה שמורה מוצפנת, ולא נכתבת ל-Access.</div></div>`
          : `<div class="field">${r && r.why === "nokey" ? "מפתח ההצפנה של השרת לא מוגדר – סיסמאות לא נשמרות." : "אין סיסמה שמורה למכשיר הזה."}</div>`;
      } catch (e2) { $("ivOut").innerHTML = `<div class="field">נכשל: ${H.esc(e2.message || e2.code || "")}</div>`; }
      $("ivPw").disabled = false;
    };
  };
  invUn.push(onSnapshot(doc(H.db, "orgs", H.org(), "devProfiles", k), s => { prof = s.exists() ? s.data() : null; profLoaded = true; draw(); }, () => { profLoaded = true; draw(); }));
  invUn.push(onSnapshot(query(monCol("devInv"), where("mac", "==", k.replace(/(..)(?!$)/g, "$1:"))), s => { req = s.docs.map(x => x.data()).sort((a, b) => (b.at || 0) - (a.at || 0))[0] || null; draw(); }, () => { }));
}
/**
 * Every device file + what was not investigated yet + 📡 what the investigation is doing right now (25/12: there was no sign
 * that it works at all): per agent PC - the device being investigated, how many wait, how many ended and failed in the last
 * two days, and why. Live: the files and the requests are listened to while the screen is open.
 */
function invAllDialog() {
  invStop();
  let profs = null, reqs = null, err = "", asked = 0, lastHtml = "";
  const e = H.esc, openWhy = new Set();   // the "why they failed" lists the user opened stay open through the redraws
  const NO_IP = r => String(r.err || "").startsWith("לא נמצאה כתובת IP");
  const draw = () => {
    if (profs === null) { H.sheet("🔬 תיקי ציוד", `<div class="field" id="iaLive">${err ? "נכשל: " + e(err) : "⏳ טוען…"}</div>`); return; }
    const have = new Set(profs.map(p => macK(p.mac))), byMac = {}, now = Date.now();
    monDevs.forEach(d => { const k = macK(d.mac); if (k.length === 12) byMac[k] = d; });
    const live = (reqs || []).filter(r => ["ask", "queued", "take", "ready", "collecting", "analyzing"].includes(r.state));
    const liveMac = new Set(live.map(r => macK(r.mac)));
    // a device that had no address a day ago or less (not connected: nothing to investigate) is not offered again and again
    const noIpMac = new Set((reqs || []).filter(r => r.state === "err" && NO_IP(r) && now - (r.at || 0) < 86400000).map(r => macK(r.mac)));
    const todo = monDevs.filter(d => d.on !== false && String(d.site || "").startsWith("pc:") && macK(d.mac).length === 12 && !have.has(macK(d.mac)) && !liveMac.has(macK(d.mac)) && !noIpMac.has(macK(d.mac)));
    // 📡 the status, per agent PC
    // (a PC that is gone - no record, no devices, nothing waiting - is not shown for the two days its old requests are still kept)
    const pcs = [...new Set((reqs || []).map(r => r.pc || ""))].sort().filter(pc => monAgents.some(a => a.id === pc) || monDevs.some(d => d.site === "pc:" + pc)
      || reqs.some(r => (r.pc || "") === pc && ["ask", "queued", "take", "ready", "collecting", "analyzing"].includes(r.state)));
    const verOld = v => { const a = String(v || "0").split(".").map(Number), w = [1, 9, 16]; for (let i = 0; i < 3; i++) if ((a[i] || 0) !== w[i]) return (a[i] || 0) < w[i]; return false; };
    const status = pcs.map(pc => {
      // a failure counts only while it is the device's LAST word: one that was asked again and ended well is history, not a failure
      // (92 "failed" stayed on the screen after every one of them had been investigated again)
      const mine = reqs.filter(r => (r.pc || "") === pc), last = {};
      mine.forEach(r => { const k = macK(r.mac) || r.id; if (!last[k] || (r.at || 0) > (last[k].at || 0)) last[k] = r; });
      const cur = Object.values(last).filter(r => r.state === "err" && !have.has(macK(r.mac)));
      // "running" = taken in the last 4 minutes (an older one is stuck - the server puts it back in the queue by itself)
      const run = mine.filter(r => ["take", "ready", "collecting"].includes(r.state) && now - (r.agentAt || r.takeAt || r.at || 0) < 4 * 60000), q = mine.filter(r => r.state === "queued" || r.state === "ask"),
        done = mine.filter(r => r.state === "done"), noIp = cur.filter(NO_IP), bad = cur.filter(r => !NO_IP(r)).sort((a, b) => (b.at || 0) - (a.at || 0)),
        ag = monAgents.find(a => a.id === pc), lastDone = done.reduce((m, r) => Math.max(m, r.doneAt || 0), 0);
      const quiet = ag && ag.at ? Math.round((now - ag.at) / 60000) : -1;
      const warn = !ag ? "⚠️ מחשב הסוכן הזה לא מוכר (לא דיווח מעולם) – התחקורים שלו ממתינים עד שיעלה"
        : quiet > 30 ? `⚠️ המחשב לא מדווח כבר ${ago(ag.at).replace("לפני ", "")} (כבוי, On IT סגור, או שהמחשב קיבל שם אחר ב-Windows) – המכשירים שלו לא נבדקים והתור שלו לא יזוז`
        : verOld(ag.ver) ? `⚠️ גרסה ${e(ag.ver || "ישנה")} – תחקור עובד מ-1.9.16; צריך לעדכן את הסוכן, עד אז התור לא זז`
          : quiet > 10 ? `⚠️ המחשב לא דיווח ${quiet} דקות (כבוי / On IT סגור) – התור לא זז עד שיעלה` : "";
      // the queue stands still when something waits and NOTHING happened for 5 minutes (not "was asked 5 minutes ago": a long queue
      // that moves is fine)
      const oldest = Math.max(q.reduce((m, r) => Math.min(m, r.at || now), now), mine.reduce((m, r) => Math.max(m, r.doneAt || 0, r.agentAt || 0, r.takeAt || 0), 0));
      return `<div class="field" style="${warn || (q.length && !run.length && now - oldest > 5 * 60000) ? "border-color:var(--orange)" : run.length ? "border-color:var(--mint)" : ""}"><b>🖥️ ${e(pc || "?")}</b>${ag && ag.ver ? ` <span class="sub">גרסה ${e(ag.ver)}</span>` : ""}
        <div>${run.length ? `⏳ <b>מתחקר עכשיו:</b> ${run.map(r => e(r.name || r.mac || "")).join(", ")} <span class="sub">(${e(INV_ST[run[0].state] || "")})</span>` : q.length ? "⏸️ לא מתחקר כרגע" : "✔️ אין תחקורים בתור"}
          · בתור: <b>${q.length}</b>${q.length ? ` <span class="sub">(כ-${Math.max(1, Math.round(q.length * 2))} דקות)</span>` : ""} · הושלמו ביומיים האחרונים: <b>${done.length}</b>${lastDone ? ` <span class="sub">(האחרון ${ago(lastDone)})</span>` : ""} · <span title="מכשירים שהתחקור האחרון שלהם נכשל ועדיין אין להם תיק. כישלון שתוקן בתחקור חוזר לא נספר.">נכשלו (ועדיין בלי תיק): <b>${bad.length}</b></span>${noIp.length ? ` · <span title="מכשירים שנעקבים לפי MAC ואין להם עכשיו כתובת IP (לא מחוברים, או טלפון עם MAC אקראי): אין מה לתחקר. לא תקלה.">בלי כתובת IP (לא מחוברים): <b>${noIp.length}</b></span>` : ""}</div>
        ${(!ag || quiet > 30) && H.isAdmin() && D.mon && pc && pc !== monPc && monDevs.some(d => d.site === "pc:" + pc) ? `<div class="row"><button class="btn small" data-mvpc="${e(pc)}">🏷️ זה המחשב הזה בשמו הישן / מחשב שהוחלף – העבר את המכשירים שלו ל-${e(monPc)}</button></div>` : ""}
        ${(!ag || quiet > 30) && H.isAdmin() && pc && pc !== monPc && !monDevs.some(d => d.site === "pc:" + pc) ? `<div class="row"><button class="btn small ghost" data-rmpc="${e(pc)}">🗑️ אין לו מכשירים – מחק את רשומת המחשב הזה</button></div>` : ""}
        ${warn ? `<div><b style="color:#f80">${warn}</b></div>` : q.length && !run.length && now - oldest > 5 * 60000 ? `<div><b style="color:#f80">⚠️ התור עומד: יש תחקורים שממתינים ושום דבר לא קרה כבר 5 דקות – כדאי לבדוק ש-On IT פתוח במחשב הסוכן ומעודכן.</b></div>` : ""}
        ${bad.length ? `<details class="mg" data-why="${e(pc)}" ${openWhy.has(pc) ? "open" : ""}><summary class="sub" style="padding:4px 0">למה נכשלו (${bad.length})</summary>${bad.slice(0, 30).map(r => `<div class="sub">${invWhen(r.at)} · <b>${e(r.name || r.mac || "")}</b> – ${e(r.err || "")}</div>`).join("")}</details>` : ""}</div>`;
    }).join("");
    profs.sort((a, b) => String(a.client || "").localeCompare(String(b.client || ""), "he") || String(a.name || "").localeCompare(String(b.name || ""), "he"));
    const shEl = document.getElementById("sheet"), keepTop = shEl ? shEl.scrollTop : 0;
    const html = `<div class="monWrap" id="iaLive">
      <div class="field tx">כל מכשיר מתוחקר לעומק <b>פעם אחת</b>, כשמוסיפים אותו לניטור, והתיק שלו נשמר כאן. אחר כך הוא מתוחקר שוב רק כשהוא חוזר אחרי תקלה, או בלחיצה על "תחקר שוב". התחקור קורא בלבד – שום הגדרה לא משתנה במכשיר.</div>
      <div style="font-weight:600;margin:8px 2px 2px">📡 מה קורה עכשיו <span class="sub">(מתעדכן לבד)</span></div>
      ${reqs === null ? `<div class="field">⏳ טוען…</div>` : status || `<div class="field">עוד לא התבקש אף תחקור (ביומיים האחרונים). תיקים: <b>${profs.length}</b> · מכשירים שעוד לא תוחקרו: <b>${todo.length}</b>.</div>`}
      <div class="row">${todo.length ? `<button class="btn" id="iaTodo">🔬 תחקר את ${todo.length} המכשירים שעוד לא תוחקרו</button>` : ""}${profs.length ? `<button class="btn ghost" id="iaAcc">💾 כתוב את כל התיקים ל-Access</button>` : ""}<button class="btn ghost" id="iaBack">← חזרה</button></div>
      <div class="sub" style="margin:4px 2px">תיקים: <b>${profs.length}</b> · בניטור עם MAC (אצל סוכנים): <b>${monDevs.filter(d => String(d.site || "").startsWith("pc:") && macK(d.mac).length === 12).length}</b></div>
      <table style="width:100%;border-collapse:collapse;margin-top:8px"><tr class="sub"><td>מכשיר</td><td>יצרן ודגם</td><td>קושחה</td><td>מספר סידורי</td><td>IP</td><td>מאחוריו</td><td>כניסה</td><td>תוחקר</td></tr>
      ${profs.map(p => `<tr data-iv="${e(macK(p.mac))}" style="cursor:pointer;border-top:1px solid var(--line,#444)"><td><b>${e((byMac[macK(p.mac)] || {}).name || p.name || p.mac)}</b><div class="sub">${e(p.client || "")}</div></td>
        <td>${e([p.maker, p.model].filter(Boolean).join(" "))}<div class="sub">${e(kindLabel(p.kind))}</div></td><td dir="ltr">${e(p.fw || "")}</td><td dir="ltr">${e(p.serial || "")}</td><td dir="ltr">${e(p.ip || "")}</td>
        <td>${p.behindN || 0}</td><td>${p.login && p.login.ok ? "✅" + (p.login.src === "factory" ? " ⚠️" : "") : "—"}</td><td class="sub">${invWhen(p.at)}</td></tr>`).join("") || `<tr><td class="sub" colspan="8">עוד אין תיקים.</td></tr>`}</table></div>`;
    // nothing changed (only "X minutes ago" would move): the screen is left as it is - no flicker, nothing the user opened closes
    const sig = html.replace(/לפני \d+ (דק'|ש')|עכשיו/g, "");
    if (sig === lastHtml && document.getElementById("iaLive") && document.getElementById("iaBack")) return;
    lastHtml = sig;
    H.sheet("🔬 תיקי ציוד", html);
    if (shEl) shEl.scrollTop = keepTop;
    const $ = id => document.getElementById(id);
    document.querySelectorAll("#iaLive [data-mvpc]").forEach(b => b.onclick = async () => { b.disabled = true; await monMovePc(b.dataset.mvpc); soon(); });
    document.querySelectorAll("#iaLive [data-rmpc]").forEach(b => b.onclick = async () => { b.disabled = true; await monForgetPc(b.dataset.rmpc); soon(); });
    document.querySelectorAll("[data-why]").forEach(d => d.addEventListener("toggle", () => { if (d.open) openWhy.add(d.dataset.why); else openWhy.delete(d.dataset.why); }));
    $("iaBack").onclick = () => { invStop(); monDialog(); };
    document.querySelectorAll("[data-iv]").forEach(tr => tr.onclick = () => { const p = profs.find(x => macK(x.mac) === tr.dataset.iv); invShow(byMac[tr.dataset.iv] || null, p.mac, invAllDialog); });
    if ($("iaAcc")) $("iaAcc").onclick = () => invToAccess(profs);
    if ($("iaTodo")) $("iaTodo").onclick = async () => {
      if (asked && Date.now() - asked < 60000) return;
      if (!confirm(`לתחקר ${todo.length} מכשירים?\n\nמחשבי הסוכן יתחקרו אותם אחד-אחד (כ-2 דקות למכשיר), כולל ניסיון כניסה לדף הניהול של כל אחד – עם הסיסמה מטבלת הרשת, סיסמאות ברירת המחדל של הארגון וסיסמת היצרן (עד 6 ניסיונות למכשיר, ועוד עד 3 ב-SSH).`)) return;
      asked = Date.now(); $("iaTodo").disabled = true;
      let n = 0;
      for (const d of todo) if (await invAsk(d, true)) n++;
      H.toast(`🔬 ${n} תחקורים נכנסו לתור של מחשבי הסוכן`);
    };
  };
  // a redraw at most once in 2 seconds (hundreds of requests change one after another), and never over an open Access dialog
  let t = null, lastDraw = 0;
  // the user moved to another screen (the sheet shows something else, or is closed): the listening ends - nothing is drawn over it
  const here = () => { const sh = document.getElementById("sheet"); return !!(sh && sh.classList.contains("open") && sh.querySelector("#iaLive")); };
  const soon = () => { clearTimeout(t); t = setTimeout(() => { if (!here()) { invStop(); return; } if (document.getElementById("iaGo")) return soon(); lastDraw = Date.now(); draw(); }, Math.max(150, 4000 - (Date.now() - lastDraw))); };
  draw();
  invUn.push(() => clearTimeout(t));
  invUn.push(onSnapshot(monCol("devProfiles"), s => { profs = s.docs.map(x => x.data()); soon(); }, x => { err = x.code || x.message; profs = profs || null; soon(); }));
  invUn.push(onSnapshot(query(monCol("devInv"), where("at", ">", Date.now() - 2 * 86400000)), s => { reqs = s.docs.map(x => ({ id: x.id, ...x.data(), data: undefined, logins: undefined })); soon(); }, () => { reqs = []; soon(); }));
  const tick = setInterval(soon, 60000);   // "X minutes without a report" moves by itself
  invUn.push(() => clearInterval(tick));
}
/**
 * 🔄 The Access tables kept current by themselves (chosen in the writing dialog, per PC): 3 minutes after the last change of
 * the device files - so a round of investigations is written once, at its end - all the files are written again to the same
 * file and tables. A locked file (open in Access) is tried again in 10 minutes. Runs only where it was switched on.
 */
let invAutoOn = false;
function invAutoAccess() {
  if (invAutoOn || !H.isAdmin() || !D.access) return;
  const cfgOf = () => { try { return JSON.parse(localStorage.getItem("invAcc") || "{}"); } catch (e) { return {}; } };
  if (!cfgOf().auto) return;
  invAutoOn = true;
  netListen();
  let t = null, busy = false, first = true, profs = [];
  const sigOf = () => profs.length + ":" + profs.reduce((m, p) => Math.max(m, p.at || 0), 0);
  const run = async () => {
    const c = cfgOf();
    if (!c.auto || !c.file || !profs.length) return;
    if (busy || document.getElementById("iaGo")) { t = setTimeout(run, 60000); return; }   // a writing dialog is open: after it
    busy = true;
    const sig = sigOf();
    let w; try { w = await invAccessWrite(profs, { file: c.file, table: c.invTable || "ציוד_תחקור", table2: c.invTable2 || "ציוד_מאחורי", linkTo: c.invLink || "" }); } catch (e) { w = { ok: false, err: e.message || String(e) }; }
    busy = false;
    try { localStorage.setItem("invAcc", JSON.stringify({ ...cfgOf(), autoAt: Date.now(), autoMsg: w.ok ? "" : String(w.err || "").slice(0, 200), ...(w.ok ? { autoSig: sig } : {}) })); } catch (e) { }
    if (!w.ok) t = setTimeout(run, 10 * 60000);
    else if (sigOf() !== sig) t = setTimeout(run, 3 * 60000);   // files changed while writing
  };
  onSnapshot(monCol("devProfiles"), s => {
    profs = s.docs.map(x => x.data());
    const c = cfgOf();
    if (!c.auto) return;
    if (first) { first = false; if (c.autoSig === sigOf()) return; }   // nothing new since the last automatic write
    clearTimeout(t); t = setTimeout(run, 3 * 60000);
  }, () => { invAutoOn = false; });
}
// 💾 the files as two Access tables: the devices (no password - it stays sealed in On IT) and the devices behind each one
const INV_COLS = [["MAC", "TEXT(17)"], ["שם", "TEXT(255)"], ["לקוח", "TEXT(255)"], ["סוג", "TEXT(50)"], ["יצרן", "TEXT(255)"], ["דגם", "TEXT(255)"], ["קושחה", "TEXT(255)"], ["מספר_סידורי", "TEXT(255)"],
  ["חומרה", "TEXT(255)"], ["IP", "TEXT(100)"], ["שם_במכשיר", "TEXT(255)"], ["מיקום", "TEXT(255)"], ["תיאור", "LONGTEXT"], ["פורטים_פתוחים", "TEXT(255)"], ["דף_ניהול", "TEXT(255)"], ["כתובת_ניהול", "TEXT(255)"],
  ["משתמש_כניסה", "TEXT(100)"], ["כניסה_הצליחה", "YESNO"], ["מקור_הסיסמה", "TEXT(100)"], ["משתמש_SSH", "TEXT(100)"], ["סוג_ממשק_SSH", "TEXT(50)"], ["עונה_SNMP", "YESNO"], ["מספר_פורטים", "TEXT(10)"], ["מספר_מכשירים_מאחוריו", "TEXT(10)"], ["שכנים_LLDP", "LONGTEXT"],
  ["פרטים_מדפי_הניהול", "LONGTEXT"], ["שינויים", "LONGTEXT"], ["מספר_תחקורים", "TEXT(10)"], ["בטבלת_הרשת", "YESNO"], ["של_מי", "TEXT(255)"], ["MAC_מפתח", "TEXT(12)"], ["תוחקר_לראשונה", "DATETIME"], ["תוחקר_לאחרונה", "DATETIME"], ["מחשב_סוכן", "TEXT(100)"], ["בתיקים", "YESNO"], ["עודכן", "DATETIME"]];
const INV_BCOLS = [["מפתח", "TEXT(40)"], ["MAC_של_הציוד", "TEXT(17)"], ["שם_הציוד", "TEXT(255)"], ["MAC", "TEXT(17)"], ["IP", "TEXT(100)"], ["שם", "TEXT(255)"], ["פורט", "TEXT(100)"], ["VLAN", "TEXT(10)"],
  ["מקור", "TEXT(50)"], ["בטבלת_הרשת", "YESNO"], ["של_מי", "TEXT(255)"], ["בניטור", "YESNO"], ["MAC_מפתח", "TEXT(12)"], ["מחובר", "YESNO"], ["עודכן", "DATETIME"]];
/**
 * The writing itself: the two tables, the relationship between them, and the relationship + matches queries with the user's own
 * table. cfg: { file, table, table2, linkTo }. -> { ok, out: [lines], file, err }. Used by the dialog and by the automatic update.
 */
async function invAccessWrite(profs, cfg) {
  // linkTo: the user's own tables to relate ours to (one name, or several: the network table, a MAC report...)
  const { file, table, table2 } = cfg, out = [], links = (Array.isArray(cfg.linkTo) ? cfg.linkTo : cfg.linkTo ? [cfg.linkTo] : []).filter(t => t && t !== table && t !== table2).slice(0, 6);
  let real = file;
  const now = isoLocal(Date.now()), all = profs.length > 1, monMacs = new Set(monDevs.map(d => macK(d.mac)).filter(k => k.length === 12));
  // 📡 the match with the network table (the "הורייזן" sheet / table On IT reads): by the MAC, whatever way it is written there -
  // "בטבלת_הרשת" says there is a match and "של_מי" whose it is; "MAC_מפתח" (12 characters, no separators) joins to any other table
  const rows = profs.map(p => { const lg = p.login || {}; return [p.mac, p.name || "", p.client || "", kindLabel(p.kind).replace(/^\S+\s/, ""), p.maker || "", p.model || "", p.fw || "", p.serial || "", p.hw || "", p.ip || "", p.sysName || "",
    p.sysLocation || "", p.sysDescr || "", (p.ports || []).join(", "), [p.web, p.webServer].filter(Boolean).join(" · "), p.adminUrl || "", lg.ok ? lg.user || "" : "", !!lg.ok, lg.ok ? INV_SRC[lg.src] || lg.src || "" : "", p.sshLogin && p.sshLogin.ok ? p.sshLogin.user || "" : "", p.sshLogin && p.sshLogin.ok ? p.sshLogin.dialect || "" : "",
    !!p.snmpComm, String((p.ifaces || []).length || ""), String(p.behindN || 0), (p.lldp || []).map(x => `${x.port}: ${x.name} ${x.rport}`.trim()).join("\n"), (p.facts || []).map(f => `${f.k}: ${f.v}`).join("\n"),
    (p.changes || []).map(c => `${invWhen(c.at)} ${c.t}`).join("\n"), String(p.n || 1), !!netRecs[macK(p.mac)], netWho(netRecs[macK(p.mac)]), macK(p.mac), isoLocal(p.firstAt), isoLocal(p.at), p.pc || "", true, now]; });
  const rows2 = profs.flatMap(p => (p.behind || []).map(x => [macK(p.mac) + "|" + macK(x.mac), p.mac, p.name || "", x.mac, x.ip || "", x.name || "", x.port || "", x.vlan ? String(x.vlan) : "", INV_BSRC[x.src] || x.src || "",
    !!netRecs[macK(x.mac)], netWho(netRecs[macK(x.mac)]), monMacs.has(macK(x.mac)), macK(x.mac), true, now]));
  try {
    // all the files: a row that is no longer in them is marked; one file: only its own rows are touched
    const r1 = await D.access.write({ file, table, key: "MAC", ...(all ? { flag: "בתיקים" } : {}), mode: "update", cols: INV_COLS.map(([n, t]) => ({ n, t })), rows });
    const why = r => ({ nofile: "הקובץ לא נמצא (צריך קובץ ‎.accdb / .mdb קיים)", noprov: "מנוע Access לא מותקן במחשב הזה (Office / Access Database Engine)", locked: "הקובץ פתוח ונעול ב-Access – סגור אותו ונסה שוב" }[r && r.error] || (r && r.error) || "הכתיבה נכשלה");
    if (!r1 || !r1.ok) throw new Error(why(r1));
    out.push(`✅ ${H.esc(table)}: ${r1.inserted} חדשות${r1.updated ? `, ${r1.updated} עודכנו` : ""}`);
    if (rows2.length) {
      const r2 = await D.access.write({ file, table: table2, key: "מפתח", ...(all ? { flag: "מחובר" } : {}), mode: "update", cols: INV_BCOLS.map(([n, t]) => ({ n, t })), rows: rows2,
        link: { table, col: "MAC_של_הציוד", key: "MAC" } });   // 🔗 Windows 1.9.20: the two tables are related in Access
      if (!r2 || !r2.ok) throw new Error(why(r2));
      out.push(`✅ ${H.esc(table2)}: ${r2.inserted} חדשות${r2.updated ? `, ${r2.updated} עודכנו` : ""}`);
      out.push(r2.link === "made" ? "🔗 נוצר קשר בין שתי הטבלאות (לפי ה-MAC של הציוד): ב-Access, ה-\"+\" ליד כל שורה בטבלת הציוד פותח את המכשירים שמאחוריו."
        : r2.link === "exists" ? "🔗 הטבלאות מקושרות." : r2.link === "err" ? `⚠️ הנתונים נכתבו, אבל הקשר בין הטבלאות לא נוצר: ${H.esc(r2.linkErr || "")}`
          : "ℹ️ כדי שהטבלאות יהיו מקושרות ב-Access צריך On IT ל-Windows 1.9.20 ומעלה במחשב הזה.");
    }
    // 🔗 the relationship to the user's own table + the queries of the matches
    for (const linkTo of (D.access.relate ? links : [])) {
      try {
        const pv = await D.agent.preview(r1.file || file, linkTo);
        const mc = pv && !pv.error ? macColumns(pv.headers, pv.rows)[0] : null;
        if (mc == null) out.push(`⚠️ בטבלה "${H.esc(linkTo)}" לא נמצאה עמודת MAC – לא קושרה.`);
        else {
          const col = pv.headers[mc], qn = n => ("התאמות_" + n + "_" + linkTo).replace(/[\[\]!.`]/g, "_").slice(0, 60);
          // 🔑 Windows 1.9.22: a clean-MAC column (12 characters, no separators) is added to that table and the tables are related
          // by it - whatever way the MAC is typed there. An older Windows app relates by the MAC column as it is.
          const byKey = !!D.access.relateKey, cc = byKey ? "MAC_מפתח" : "MAC";
          const rr = await D.access.relate({ file: r1.file || file, parent: { table: linkTo, col, ...(byKey ? { keyCol: "MAC_מפתח" } : {}) },
            tables: [{ table, col: cc, query: qn("ציוד") }].concat(rows2.length ? [{ table: table2, col: cc, query: qn("מאחורי") }] : []) });
          if (rr && rr.ok) out.push(`🔗 הטבלאות מקושרות ל"${H.esc(linkTo)}" ${byKey ? `לפי העמודה MAC_מפתח – ה-MAC בלי רווחים, מקפים ונקודתיים, שנוספה ל"${H.esc(linkTo)}" מתוך העמודה ${H.esc(col)}${rr.keyed ? ` (${rr.keyed} שורות עודכנו)` : ""}` : `לפי העמודה ${H.esc(col)}`}${rr.made ? "" : " (הקשר כבר היה קיים)"}. ההתאמות: בשאילתות <b>${H.esc(qn("ציוד"))}</b>${rows2.length ? ` ו-<b>${H.esc(qn("מאחורי"))}</b>` : ""} (ב-Access: חלונית הניווט ← שאילתות).${rr.warn ? `<br>⚠️ ${H.esc(rr.warn)}` : ""}`);
          else out.push(`⚠️ הקישור ל"${H.esc(linkTo)}" לא נוצר: ${H.esc(why(rr))}`);
        }
      } catch (e) { out.push(`⚠️ הקישור ל"${H.esc(linkTo)}" לא נוצר: ${H.esc(e.message || String(e))}`); }
    }
    real = r1.file || file;
  } catch (e) { return { ok: false, out, file: real, err: e.message || String(e) }; }
  return { ok: true, out, file: real };
}
function invToAccess(profs) {
  if (!D.access) { H.toast("כתיבה ל-Access נעשית מ-On IT ל-Windows (גרסה 1.7.5 ומעלה)"); return; }
  profs = (profs || []).filter(Boolean);
  if (!profs.length) { H.toast("אין תיקים לכתוב"); return; }
  let last = {}; try { last = JSON.parse(localStorage.getItem("invAcc") || localStorage.getItem("macAcc") || "{}"); } catch (e) { }
  const box = document.createElement("div");
  box.style.cssText = "position:fixed;inset:0;z-index:9998;background:rgba(0,0,0,.5);display:flex;align-items:center;justify-content:center";
  box.innerHTML = `<div style="background:var(--surface2,#262b30);border:1px solid var(--line,#444);border-radius:12px;padding:16px 18px;min-width:420px;max-width:600px;direction:rtl">
    <b style="font-size:17px">💾 ${profs.length} תיקי ציוד לטבלאות ב-Access</b>
    <div class="row" style="margin-top:10px"><label>קובץ</label><select id="iaF"><option value="agent">קובץ הלקוחות של הסוכן</option>${last.file && last.file !== "agent" ? `<option value="${H.esc(last.file)}" selected>${H.esc(last.file)}</option>` : ""}<option value="?">📂 בחר קובץ אחר…</option></select></div>
    <div class="row"><label>טבלת הציוד</label><input id="iaT" value="${H.esc(last.invTable || "ציוד_תחקור")}" style="min-width:200px"></div>
    <div class="row"><label>טבלת "מאחורי הציוד"</label><input id="iaT2" value="${H.esc(last.invTable2 || "ציוד_מאחורי")}" style="min-width:200px"></div>
    <div class="row" style="align-items:flex-start"><label title="טבלאות שלך באותו קובץ שיש בהן עמודת MAC (טבלת הרשת 'הורייזן', הדוח 'MAC_בטבלה_ולא_נראו'...): לכל טבלה שמסמנים נוספת עמודה MAC_מפתח (ה-MAC בלי רווחים, מקפים ונקודתיים), הטבלאות מקושרות לפיה, ונבנות שאילתות של ההתאמות">🔗 להצליב עם הטבלאות שלך</label><div id="iaL" style="display:flex;flex-direction:column;gap:4px"><span class="sub">⏳</span></div></div>
    <div class="sub">הטבלאות נבנות לבד בפעם הראשונה ומתעדכנות לפי MAC; עמודות ושורות שהוספת ב-Access נשארות. בטבלת הציוד: כל פרטי המכשיר ושם המשתמש לכניסה. <b>הסיסמה לא נכתבת ל-Access</b> – היא שמורה מוצפנת ב-On IT ("🔑 הצג שם משתמש וסיסמה" בתיק המכשיר).</div>
    ${profs.length > 1 ? `<div class="row"><label style="display:flex;gap:6px;align-items:center"><input type="checkbox" id="iaAuto" ${last.auto ? "checked" : ""}> 🔄 לעדכן את הטבלאות לבד אחרי תחקורים (מהמחשב הזה, כש-On IT פתוח)</label></div>
      ${last.auto && last.autoAt ? `<div class="sub">עדכון אוטומטי אחרון: ${invWhen(last.autoAt)} ${last.autoMsg ? "❌ " + H.esc(last.autoMsg) : "✅"}</div>` : ""}` : ""}
    <div class="row" style="margin-top:10px"><button class="btn" id="iaGo">💾 כתוב</button><button class="btn ghost" id="iaX">סגור</button></div><div id="iaOut"></div></div>`;
  document.body.appendChild(box);
  const $ = id => document.getElementById(id);
  $("iaX").onclick = () => box.remove();
  if (D.access.agentFile) D.access.agentFile().then(f => { const o = $("iaF") && $("iaF").querySelector('option[value="agent"]'); if (o && f) o.textContent = "קובץ הלקוחות של הסוכן – " + f; }).catch(() => { });
  $("iaF").onchange = async () => { if ($("iaF").value !== "?") return; const f = await D.access.choose(); if (!f) { $("iaF").value = "agent"; return; }
    const o = document.createElement("option"); o.value = f; o.textContent = f; $("iaF").insertBefore(o, $("iaF").lastElementChild); $("iaF").value = f; };
  // 🔗 the user's own tables in the chosen file (Windows 1.9.21): the one named like the network table is offered first
  const loadTables = async () => {
    if (!D.access.relate || !D.agent || !D.agent.tables) { $("iaL").parentElement.style.display = "none"; return; }
    const f = $("iaF").value; if (f === "?") return;
    let ts = []; try { ts = await D.agent.tables(f === "agent" ? "" : f); } catch (e) { }
    const mine = [$("iaT").value.trim(), $("iaT2").value.trim()];
    ts = (ts || []).filter(t => !mine.includes(t) && !/^(MSys|~)/.test(t) && !t.startsWith("🔎 "));   // tables only (Windows 1.9.26 lists the saved queries too)
    // ticked: what was chosen the last time; the first time - the network table ("הורייזן") and the report of the MACs that are in
    // the tables and were not seen (crossed with what the investigations found behind the devices: where each of them really is)
    const want = last.invLink !== undefined ? (Array.isArray(last.invLink) ? last.invLink : last.invLink ? [last.invLink] : []) : ts.filter(t => /horiz|הוריי?ז|^MAC_בטבלה_ולא_נראו$/i.test(t));
    const sure = t => want.includes(t) || (!Array.isArray(last.invLink) && /^MAC_בטבלה_ולא_נראו$/.test(t));
    $("iaL").innerHTML = ts.length ? ts.map(t => `<label style="display:flex;gap:6px;align-items:center"><input type="checkbox" value="${H.esc(t)}" ${sure(t) ? "checked" : ""}> ${H.esc(t)}</label>`).join("") : `<span class="sub">אין בקובץ טבלאות נוספות</span>`;
  };
  loadTables();
  $("iaF").addEventListener("change", () => setTimeout(loadTables, 300));
  $("iaGo").onclick = async () => {
    const file = $("iaF").value, fix = v => v.trim().replace(/[\[\]!.`]/g, "_"), table = fix($("iaT").value), table2 = fix($("iaT2").value);
    if (!table || !table2 || table === table2 || file === "?") { H.toast("בחר קובץ ושני שמות טבלה שונים"); return; }
    $("iaGo").disabled = true; $("iaOut").innerHTML = `<div class="field">⏳ כותב ל-Access…</div>`;
    const linkTo = [...document.querySelectorAll("#iaL input:checked")].map(x => x.value), auto = $("iaAuto") ? $("iaAuto").checked : !!last.auto;   // one file written: the automatic update stays as it was
    const w = await invAccessWrite(profs, { file, table, table2, linkTo });
    if (w.ok) {
      try { localStorage.setItem("invAcc", JSON.stringify({ file, invTable: table, invTable2: table2, invLink: linkTo, auto, autoAt: 0, autoMsg: "" })); } catch (e) { }
      if (auto) invAutoAccess();
      $("iaOut").innerHTML = `<div class="field tx">${w.out.join("<br>")}<br>📁 <b style="direction:ltr;unicode-bidi:embed">${H.esc(w.file)}</b><br><span class="sub">אם Access פתוח על הקובץ – סגור ופתח אותו מחדש.</span>
        ${auto ? `<br>🔄 מעכשיו הטבלאות מתעדכנות לבד מהמחשב הזה, כמה דקות אחרי כל תחקור (כש-On IT פתוח והקובץ לא נעול ב-Access).` : ""}
        ${D.access.open ? `<div class="row"><button class="btn" id="iaOpen">📂 פתח את הקובץ ב-Access</button></div>` : ""}</div>`;
      if ($("iaOpen")) $("iaOpen").onclick = async () => { const e2 = await D.access.open(w.file); if (e2) H.toast("לא נפתח: " + e2); };
    } else $("iaOut").innerHTML = `<div class="field">${w.out.join("<br>")}${w.out.length ? "<br>" : ""}❌ ${H.esc(w.err)}</div>`;
    $("iaGo").disabled = false;
  };
}

// ---------------------------------------------------------------- 🛰️ monitoring: the devices of this PC's network, checked every minute
// orgs/{org}/monDevices: site "pc:<computer name>" → checked here (ping / TCP); "cloud" → checked by the server (public addresses).
// Down after 3 failed checks in a row (≈3 minutes) → the server opens a ticket; back up → a note + a push.
const KINDS = [["router", "📶 נתב"], ["switch", "🔀 מתג"], ["ap", "📡 נקודת גישה"], ["ups", "🔋 UPS"], ["camera", "📷 מצלמה"], ["nvr", "📼 מקליט"],
  ["server", "🗄️ שרת"], ["pc", "🖥️ מחשב"], ["printer", "🖨️ מדפסת"], ["other", "🔌 אחר"]];
const kindLabel = k => (KINDS.find(x => x[0] === k) || KINDS[KINDS.length - 1])[1];
let monPc = "", monDevs = [], monAgents = [], monFails = {}, monStarted = 0;
const monCol = n => collection(H.db, "orgs", H.org(), n);
const mineDev = d => d.on !== false && d.site === "pc:" + monPc && d.check !== "behind";   // "behind": a switch without an address - the server judges it by the devices behind it

function monInit() {
  if (!D.mon || !H.org()) return;
  monStarted = Date.now();
  D.mon.host().then(h => {
    monPc = String(h || "PC");
    const own = H.agentPc && H.agentPc();   // a code agent: the rules give it this PC's devices only
    if (own && own !== monPc) {
      // 🏷️ the computer was renamed in Windows: the server moves the agent and its devices to the new name, then this page reloads
      H.toast("🏷️ שם המחשב השתנה (" + own + " ← " + monPc + ") – מעדכן את הסוכן והמכשירים שלו…");
      callFn("agentRenamed", { pc: monPc }).then(r => { if (r && r.ok && !r.same) { H.toast("✅ הסוכן נקרא עכשיו " + monPc + " · " + (r.moved || 0) + " מכשירים"); setTimeout(() => location.reload(), 2500); } })
        .catch(e => H.toast(/already-exists/.test(String(e.code || e.message)) ? "🛰️ כבר יש בארגון סוכן בשם " + monPc + " – צריך שם מחשב אחר, או לחבר מחדש עם קוד" : "🛰️ שם המחשב השתנה מאז החיבור (" + own + ") – העדכון נכשל, צריך לחבר מחדש עם קוד חדש"));
    }
    onSnapshot(own ? query(monCol("monDevices"), where("site", "==", "pc:" + own)) : monCol("monDevices"), s => {
      monDevs = s.docs.map(d => ({ id: d.id, ...d.data() })).sort((a, b) => (a.st === "down" ? 0 : 1) - (b.st === "down" ? 0 : 1) || String(a.name).localeCompare(String(b.name), "he"));
      monDevs.forEach(d => { if (!(d.id in monFails)) monFails[d.id] = d.st === "down" || d.st === "away" ? 3 : 0; });
      D.mon.set(monDevs.filter(mineDev).map(d => ({ id: d.id, host: d.host, port: d.port || 0, ports: d.ports || null, ping: d.ping,
        ...(d.check === "fdb" ? { mac: d.mac, swHost: d.swHost, swComm: d.swComm } : d.mac ? { mac: d.mac, byMac: d.idBy === "mac" } : {}) })));   // the MAC: the Forti is asked about it when the address answers nothing (Windows 1.9.7)
      status(); monRefreshDialog();
    }, () => { });
    // 🏷️ a manager's own PC (no code) that was renamed in Windows: its devices are offered to move to the new name, once
    if (!own && H.isAdmin && H.isAdmin()) try {
      // 25/12: the offer was made once, 6 seconds after the start - before the list had loaded it found nothing, and the chance was
      // gone: a renamed PC ("DESKTOP-IIU3LET" -> "zpc") left its devices on the old name, checked by nobody. The old names are
      // remembered now and the offer comes back at every start until the devices are moved (or the user says they are not this PC's).
      const k = "onit-mon-pc-" + H.org(), kp = k + "-prev", was = localStorage.getItem(k);
      let prev = []; try { prev = JSON.parse(localStorage.getItem(kp) || "[]"); } catch (e) { prev = []; }
      if (was && was !== monPc && !prev.includes(was)) prev.push(was);
      prev = prev.filter(x => x && x !== monPc).slice(-5);
      localStorage.setItem(k, monPc); localStorage.setItem(kp, JSON.stringify(prev));
      if (prev.length) setTimeout(async () => {
        for (const old of prev) {
          const n = monDevs.filter(d => d.site === "pc:" + old).length;
          if (!n) continue;
          if (confirm(`שם המחשב הזה השתנה: ${old} ← ${monPc}.\n${n} מכשירים עדיין רשומים על השם הישן ולא נבדקים מאז.\n\nלהעביר אותם למחשב הזה (${monPc})?\n(ביטול = הם לא של המחשב הזה, לא לשאול שוב)`)) await monMovePc(old, true);
          else localStorage.setItem(kp, JSON.stringify(prev.filter(x => x !== old)));
        }
      }, 15000);
    } catch (e) { console.warn("mon pc name", e); }
    if (!own) onSnapshot(monCol("monAgents"), s => { monAgents = s.docs.map(d => ({ id: d.id, ...d.data() })); monRefreshDialog(); }, () => { });
    // "check now" from the phone / the web / here: answer at once
    onSnapshot(query(monCol("monReq"), where("at", ">", monStarted)), s => s.docChanges().forEach(ch => {
      if (ch.type !== "added") return;
      const r = ch.doc.data();
      if (r.kind === "scan") { if (r.pc === monPc) runScan(ch.doc.ref, r.targets); return; }
      if (r.kind === "update") {   // ⬆️ "update this agent" from the phone / the web
        if (r.pc !== monPc) return;
        if (!D.update) { updateDoc(ch.doc.ref, { agentAt: Date.now(), agentBy: monPc }).catch(() => { }); return; }
        D.update.now().then(x => updateDoc(ch.doc.ref, { agentAt: Date.now(), agentBy: monPc }).catch(() => { })).catch(() => { });
        return;
      }   // a scan asked from the phone
      const ids = r.dev && r.dev !== "all" ? [r.dev] : null;
      if (ids && !monDevs.some(d => d.id === ids[0] && mineDev(d))) return;
      if (!monDevs.some(mineDev)) return;
      D.mon.now(ids).then(() => updateDoc(ch.doc.ref, { agentAt: Date.now(), agentBy: monPc }).catch(() => { }));
    }), () => { });
    D.mon.onResults(monApply);
    diagWatch();   // 🩺 router diagnoses asked for this PC
    invWatch();    // 🔬 device investigations asked for this PC
    invAutoAccess();   // 🔄 the Access tables of the device files, kept current from this PC when it was asked to
    // 🔌 "read the switch's MAC table" asked for this PC (from any manager's screen): orgs/{org}/monFdb/{pc} { swHost, swComm, ask } -> { at, rows / err }
    let fdbDone = 0;
    if (D.mon.fdb) onSnapshot(doc(H.db, "orgs", H.org(), "monFdb", monPc), async sn => {
      const v = sn.data();
      if (!v || !v.ask || v.ask <= (v.at || 0) || v.ask <= fdbDone || !v.swHost || !v.swComm) return;
      fdbDone = v.ask;
      // 🔐 a Forti over SSH: the password comes once in sshPass and is kept on this PC (encrypted) - then removed from the cloud
      const ssh = String(v.swComm).startsWith("ssh:");
      if (ssh && !(await sshOk())) { setDoc(sn.ref, { at: Date.now(), rows: [], err: "צריך לעדכן את On IT ל-Windows במחשב הזה לגרסה 1.8.5 ומעלה (קריאת Forti ב-SSH)" }, { merge: true }).catch(() => { }); return; }
      const r = await D.mon.fdb(v.swHost, v.swComm, v.sshPass || "");
      setDoc(sn.ref, { at: Date.now(), rows: r.rows || [], err: r.err || "", ...(v.sshPass ? { sshPass: deleteField() } : {}) }, { merge: true }).catch(() => { });
    }, () => { });
    // the agent's version (and its self-update state) goes with the heartbeat: the phone shows it and can ask for an update
    let appVer = "", updSt = {};
    if (D.info) D.info().then(i => { appVer = i.version || ""; updSt = i.upd || {}; }).catch(() => { });
    if (D.update) D.update.onState(st => { updSt = st || {}; beat(); });
    const beat = () => setDoc(doc(H.db, "orgs", H.org(), "monAgents", monPc), { name: monPc, at: Date.now(), n: monDevs.filter(mineDev).length, by: (H.me() || {}).uid || "",
      ver: appVer, scanRanges: !!D.mon.nets, autoUpd: !!D.update && updSt.on !== false, updErr: updSt.err || "", updState: updSt.state || "", latest: updSt.last || "" }, { merge: true }).catch(() => { });
    setTimeout(beat, 5000); setInterval(beat, 120000);
    setTimeout(() => D.mon.now(), 4000);   // a first round right away
  }).catch(() => { });
}

// 🟠 slowness: each device's usual response time (the median of its last good checks) is its baseline; a check counts as slow
// above 4× the baseline and +150ms (or above the device's own limit, slowMs); 3 slow checks in a row → "slow", 3 normal → back to "up".
const monHist = {}, monSlowRun = {}, monFastRun = {};
let monNoExtra = false;   // the database refused the notes beside the status once: this session writes the status alone
const median = a => { const v = [...a].sort((x, y) => x - y); return v.length ? v[Math.floor(v.length / 2)] : 0; };
export function slowCheck(ms, base, slowMs) {
  if (slowMs > 0) return ms > slowMs;
  return base > 0 && ms > Math.max(base * 4, base + 150);
}

/**
 * 🔌 The Forti / switch gave no table (err "SNMP"): what is written about a device that is read from it. Its own state is not known -
 * "unknown", not "down" - except one that was really down before, or away: that stays as it was. "SNMP-new" = never seen yet, so its
 * first real "down" later is not a new fault (the server tells them apart: functions/gates.js isBlind). late = enough rounds in a row.
 */
export function blindOf(d, late) {
  const st = d.st || "unknown";
  if (st === "away" || (st === "down" && d.err !== "SNMP")) return { st, err: d.err || "" };
  if (st === "unknown") return { st, err: d.err === "SNMP" ? "SNMP" : "SNMP-new" };
  return late ? { st: "unknown", err: "SNMP" } : { st, err: "SNMP" };
}
const monBlind = {};
async function monApply(r) {
  for (const x of r.results || []) {
    const d = monDevs.find(v => v.id === x.id); if (!d) continue;
    const blind = !x.ok && x.err === "SNMP";
    if (blind !== !!monBlind[x.id]) monFails[x.id] = 0;   // rounds without an answer from the Forti do not count against the device, nor the other way
    monBlind[x.id] = blind;
    monFails[x.id] = x.ok ? 0 : (monFails[x.id] || 0) + 1;
    const h = monHist[x.id] || (monHist[x.id] = d.base ? Array(5).fill(d.base) : []);
    const base = h.length >= 5 ? median(h) : 0;
    let slow = false;
    if (x.ok) {
      slow = slowCheck(x.ms || 0, base, Number(d.slowMs) || 0);
      if (slow) { monSlowRun[x.id] = (monSlowRun[x.id] || 0) + 1; monFastRun[x.id] = 0; }
      else { monFastRun[x.id] = (monFastRun[x.id] || 0) + 1; monSlowRun[x.id] = 0; h.push(x.ms || 0); if (h.length > 30) h.shift(); }
    }
    let st;
    const bl = blind ? blindOf(d, monFails[x.id] >= (r.manual ? 2 : 3)) : null;
    // 💤 a computer / a phone (kind "pc") that does not answer is switched off or away - not a fault: "away", no ticket, no alert.
    // Every other kind (router, switch, camera, server...) is "down" as always.
    if (bl) st = bl.st;
    else if (!x.ok) st = monFails[x.id] >= (r.manual ? 2 : 3) ? (d.kind === "pc" ? "away" : "down") : (d.st || "unknown");
    else if ((monSlowRun[x.id] || 0) >= 3) st = "slow";
    else if (d.st === "slow" && (monFastRun[x.id] || 0) < 3) st = "slow";   // back to normal only after 3 normal checks
    else st = "up";
    const changed = st !== d.st;
    // 🏷️ the MAC of a device checked by its IP (Windows 1.7.3: from the agent PC's ARP table): fill it when missing,
    // and when another MAC now answers on that address (the device was replaced, or the IP moved to another device) - keep the old one
    // A device identified by its MAC (idBy "mac", 22/12): the MAC is the device - it is filled once and never replaced by whoever answers there.
    const macNew = d.check !== "fdb" && x.mac && macKey(x.mac).length === 12 && macKey(x.mac) !== macKey(d.mac) && (d.idBy !== "mac" || !macKey(d.mac)) ? x.mac : "";
    // the cloud is written only on a change (or a manual check / every 15 min) - not 60 writes an hour per device
    // 🛰️ Windows 1.9.7: part = its own checks that did not answer while it is up (a dropped ping); via "mac" = up by the Forti's word;
    // ip = the Forti sees its MAC at another address of the same network (DHCP moved it) - the device follows it
    const part = x.ok ? String(x.part || "") : "", via = x.ok ? String(x.via || "") : "";
    const ipSeen = d.check !== "fdb" && x.ok && x.ip && x.ip !== d.host && /^\d{1,3}(\.\d{1,3}){3}$/.test(x.ip) ? x.ip : "";
    // the address itself is moved only by a manager's own PC: an agent PC connected with a code may write the status and these
    // notes, never where a device "is" (the admin page and its passwords follow that address). It reports where it answers now (ipNow).
    // 🔌 a device followed by its MAC has no address of its own in the list ("host" is the Forti / the switch): the address the
    // Forti / the agent's ARP table gives for it now is kept as ipNow and shown beside the MAC (Windows 1.9.18). Kept when a round has none.
    const ipFdb = d.check === "fdb" ? (x.ok && /^\d{1,3}(\.\d{1,3}){3}$/.test(String(x.ip || "")) ? x.ip : (d.ipNow || "")) : "";
    const hostNew = ipSeen && H.isAdmin() ? ipSeen : "", ipNow = d.check === "fdb" ? ipFdb : hostNew ? "" : ipSeen;
    // 🏷️ Windows 1.9.14: the device's own name / maker as the Forti knows them (DHCP host name, its device list)
    const dname = String(x.hn || d.dname || "").slice(0, 60), dvendor = String(x.hv || d.dvendor || "").slice(0, 40);
    const whoNew = dname !== (d.dname || "") || dvendor !== (d.dvendor || "");
    const noteNew = part !== (d.part || "") || via !== (d.via || "") || ipNow !== (d.ipNow || "") || whoNew;
    if (!changed && !macNew && !hostNew && !noteNew && !r.manual && d.at && r.at - d.at < 15 * 60000) continue;
    // 1. the status - the fields every agent has always been allowed to write. It must never be lost because of a note beside it.
    const upd = { st, ms: x.ms || 0, at: r.at, checker: monPc, err: bl ? bl.err : x.err || "", base: h.length >= 5 ? median(h) : (d.base || 0) };
    if (macNew) { upd.mac = macNew.toUpperCase(); if (d.mac) { upd.macPrev = d.mac; upd.macAt = r.at; } }
    if (changed) upd.since = r.at;
    // 2. the notes (Windows 1.9.7): what did not answer while it is up, up by the Forti's word, where it answers now
    const extra = { part, via, ipNow };
    if (whoNew) { extra.dname = dname; extra.dvendor = dvendor; }
    // a device still called by its MAC gets the Forti's name (a manager's own PC only - an agent PC never renames a device)
    if (dname && H.isAdmin() && (!d.name || macKey(d.name) === macKey(d.mac))) extra.name = (d.client ? d.client + " - " : "") + dname;
    if (hostNew) { extra.host = hostNew; extra.hostPrev = d.host; extra.hostAt = r.at; }
    const ref = doc(H.db, "orgs", H.org(), "monDevices", x.id);
    let done = false;
    if (!monNoExtra) { try { await updateDoc(ref, { ...upd, ...extra }); Object.assign(d, upd, extra); done = true; } catch (e) { if (e && e.code === "permission-denied") monNoExtra = true; } }
    // the database does not take the notes from this PC (rules not updated yet): the status alone - the notes stay on this screen only
    if (!done) { try { await updateDoc(ref, upd); Object.assign(d, upd, { part, via, ipNow, dname, dvendor }); } catch (e) { } }
  }
  status(); monRefreshDialog();
}

function monSummary() {
  if (!monDevs.length) return "";
  const down = monDevs.filter(d => d.on !== false && d.st === "down").length, up = monDevs.filter(d => d.on !== false && d.st === "up").length,
    slow = monDevs.filter(d => d.on !== false && d.st === "slow").length;
  return `<span class="ag" id="dsMon" title="ניטור">🛰️ ניטור: 🟢 <b>${up}</b>${slow ? ` · 🟠 <b style="color:#fb3">${slow}</b>` : ""}${down ? ` · 🔴 <b style="color:var(--late,#f55)">${down}</b>` : ""}</span>`;
}

// 📲 who is told when a device disconnects / comes back: the managers (push), the client (WhatsApp, by the bot), or both
const NOTIFY = [["me", "🔔 רק אליי (המנהלים)"], ["client", "📲 רק ללקוח (וואטסאפ)"], ["both", "🔔📲 לשנינו"]];
const notifyOf = d => d.notify || (d.tellClient ? "both" : "me");
const notifyLbl = d => (NOTIFY.find(x => x[0] === notifyOf(d)) || NOTIFY[0])[1];
const ago = t => { if (!t) return ""; const m = Math.round((Date.now() - t) / 60000); return m < 1 ? "עכשיו" : m < 60 ? `לפני ${m} דק'` : m < 1440 ? `לפני ${Math.floor(m / 60)} ש'` : new Date(t).toLocaleDateString("he-IL"); };
let monOpen = false;
const monSel = new Set();   // devices ticked in the list (kept while the list refreshes itself)
// The open monitoring screen follows the data, calmly: the checks of a few hundred devices arrive as a stream of small updates,
// and drawing the whole screen again for each one makes it flicker. So: at most one redraw every 5 seconds, none while the mouse
// is busy on the list, and none at all when what would be drawn is what is already on the screen (monDialog).
let monRefT = 0, monRefLast = 0, monBusyAt = 0, monHtml = "";
let monHistDev = "", monHistHtml = "";   // 📜 the device whose history is open above the list, and what is drawn there
/** The monitored device that an address belongs to: its MAC (also a second MAC of the same router), its address or its address now. */
export function monByAddr(a, devs) {
  const t = String(a || "").trim(), list = devs || monDevs;
  if (/^\d{1,3}(\.\d{1,3}){3}$/.test(t)) return list.find(d => (d.check === "fdb" ? [d.ipNow, d.ip] : [d.host, d.ipNow, d.ip]).some(x => String(x || "").trim().split(":")[0] === t)) || null;   // followed by MAC: "host" is the Forti it is read from, not the device
  const k = t.toUpperCase().replace(/[^0-9A-F]/g, "");
  if (k.length !== 12) return null;
  const al = typeof macAlias !== "undefined" && macAlias[k] ? String(macAlias[k].to || "").toUpperCase().replace(/[^0-9A-F]/g, "") : "";
  return list.find(d => { const m = String(d.mac || "").toUpperCase().replace(/[^0-9A-F]/g, ""); return m && (m === k || m === al); }) || null;
}
/** 📜 The device's monitoring history, inside the monitoring window (above the list): the last 30 days - every disconnection and return. */
async function monHistory(d) {
  if (!d) return;
  monHistDev = d.id;
  const head = `<b>📜 היסטוריית הניטור · ${H.esc(d.name || d.host || "")}</b> <span class="sub" style="direction:ltr;unicode-bidi:isolate">${H.esc([d.mac, d.check === "fdb" ? d.ipNow : d.host].filter(Boolean).join(" · "))}</span>`;
  const btns = `<span style="white-space:nowrap"><button class="btn small ghost" data-hrep>📊 דוח מלא / תאריכים אחרים</button> <button class="btn small ghost" data-hx>✕</button></span>`;
  const paint = body => {
    monHistHtml = `<div class="field" style="margin:8px 0;border:1px solid var(--accent,#3b82f6)"><div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap"><span>${head}</span>${btns}</div>${body}</div>`;
    const el = document.getElementById("monHist"); if (el && monHistDev === d.id) { el.innerHTML = monHistHtml; monHistWire(); el.scrollIntoView({ block: "nearest" }); }
  };
  paint(`<div class="sub">⏳ טוען…</div>`);
  const to = Date.now() + 60000, from = to - 30 * 864e5;
  let evs = [];
  try {
    // a code agent may read only its own PC's history: asked by site, this device's kept here
    const mine = H.agentPc && H.agentPc();
    const sn = await getDocs(mine ? query(monCol("monEvents"), where("site", "==", "pc:" + mine), limit(3000)) : query(monCol("monEvents"), where("dev", "==", d.id), limit(2000)));
    evs = sn.docs.map(x => ({ id: x.id, ...x.data() })).filter(x => x.dev === d.id).sort((a, b) => (a.at || 0) - (b.at || 0));
  } catch (e) { if (monHistDev === d.id) paint(`<div class="sub">טעינת ההיסטוריה נכשלה: ${H.esc(e.code || e.message)}</div>`); return; }
  if (monHistDev !== d.id) return;   // another device was asked for meanwhile
  const r = monReport(evs, monDevs, from, to, "", d.id)[0];
  const list = evs.filter(e => e.at >= from).reverse().slice(0, 200);
  const now = d.st === "down" ? `<b style="color:#f55">🔴 לא מגיב ${ago(d.since).replace("לפני ", "")}</b>` : d.st === "slow" ? `<b style="color:#fb3">🟠 איטי</b>` : d.st === "up" ? "🟢 תקין" : "⚪ עוד לא נבדק";
  const why = d.st === "down" && d.err ? errHe(d.err, d) : null;
  paint(`${why && why[1] ? `<div class="sub" style="margin:6px 0">ℹ️ <b>${H.esc(why[0])}</b> – ${H.esc(why[1])}.${d.check === "fdb" && !evs.some(e => e.to === "up") ? " המכשיר הזה עוד לא נראה מחובר אפילו פעם אחת מאז שנוסף – כדאי לבדוק את ה-MAC ב-\"🔌 MAC בסוויץ'\"." : ""}</div>` : ""}<div style="margin:6px 0">עכשיו: ${now} · ב-30 הימים האחרונים: <b>${r ? r.downs : 0}</b> ניתוקים${r && r.downMs ? ` · סה"כ מנותק ${dur(r.downMs)} · הארוך ביותר ${dur(r.longest)}` : ""}${r && r.slows ? ` · 🟠 ${r.slows} פעמים איטי` : ""}</div>
    <div style="max-height:260px;overflow:auto">${list.map(e => `<div>${new Date(e.at).toLocaleString("he-IL", { day: "numeric", month: "numeric", year: "2-digit", hour: "2-digit", minute: "2-digit" })} · ${ST_HE[e.from] || e.from} ⇠ <b>${ST_HE[e.to] || e.to}</b>${e.from === "down" && e.prevSince ? ` · היה מנותק ${dur(e.at - e.prevSince)}` : ""}${e.to === "down" && e.err ? ` <span class="sub" title="${H.esc(errHe(e.err)[1])}">(${H.esc(errHe(e.err)[0])})</span>` : ""}${e.to === "slow" && e.ms ? ` <span class="sub">(${e.ms}ms${e.base ? ", רגיל " + e.base + "ms" : ""})</span>` : ""}</div>`).join("") || `<div class="sub">אין שינויי מצב ב-30 הימים האחרונים – המכשיר לא התנתק.</div>`}</div>`);
}
function monHistWire() {
  const el = document.getElementById("monHist"); if (!el) return;
  const x = el.querySelector("[data-hx]"), rp = el.querySelector("[data-hrep]");
  if (x) x.onclick = () => { monHistDev = ""; monHistHtml = ""; el.innerHTML = ""; };
  if (rp) rp.onclick = () => { const d = monDevs.find(q => q.id === monHistDev); repDialog(d ? { dev: d.id, q: d.mac || d.name || d.host } : null); };
}
document.addEventListener("mousedown", e => { if (e.target.closest && e.target.closest("#monList")) monBusyAt = Date.now(); }, true);
// Is the monitoring screen really in front of the user now? Its list stays in the page after "back" (the sheet is only hidden),
// so the list being there is not enough: a redraw then would open the monitoring screen again over whatever the user moved to.
function monShown() {
  const sh = document.getElementById("sheet");
  const on = !!(monOpen && sh && sh.classList.contains("open") && sh.querySelector("#monList"));
  if (!on) monOpen = false;
  return on;
}
function monRefreshDialog() {
  if (!monShown()) return;
  clearTimeout(monRefT);
  const wait = Math.max(300, 5000 - (Date.now() - monRefLast), 2500 - (Date.now() - monBusyAt));
  monRefT = setTimeout(() => { monRefLast = Date.now(); if (monShown()) monDialog(true); }, wait);
}

export function openMon() { monDialog(); }

/**
 * 📦 Installed from a setup package ("site"): once, after the agent signs in - scan this PC's networks and add what answers
 * to the monitoring, for the package's client (a MAC written in a client's card wins), with the package's check.
 */
export async function siteSetup() {
  let st; try { st = JSON.parse(localStorage.getItem("onit-site-setup") || "null"); } catch (e) { st = null; }
  if (!st || !D.mon || !D.mon.scan) return;
  localStorage.removeItem("onit-site-setup");
  if (st.autostart !== false && D.setup) D.setup.apply({ autostart: true, background: st.background !== false }).catch(() => { });
  if (st.scan === false) { H.toast("📦 המחשב מחובר כסוכן ניטור"); return; }
  for (let i = 0; i < 40 && !monPc; i++) await new Promise(r => setTimeout(r, 250));   // monInit: this PC's name
  await new Promise(r => setTimeout(r, 2500));   // the devices already monitored from this PC (a second install)
  H.toast("📦 סורק את הרשת – כמה דקות…");
  const r = await runScan(null, "");
  if (!r || !r.hosts) return;
  if (st.addFound === false) { H.toast(`📦 הסריקה הסתיימה: ${r.hosts.length} מכשירים – בוחרים מה לנטר ב-🔍`); return; }
  let n = 0;
  for (const h of r.hosts) {
    if (h.known) continue;
    const ports = (h.ports || []).map(Number);
    const p80 = st.check === "80" || (st.check !== "ping" && h.ping === false);
    const t = Date.now(), ow = ownerOf(h);
    try {
      await addDoc(monCol("monDevices"), { name: h.name || (h.ai && [h.ai.brand, h.ai.model].filter(Boolean).join(" ")) || h.vendor || h.ip, kind: h.kind || "other", host: h.ip,
        port: p80 ? 80 : 0, ports: p80 ? [80] : ports.includes(80) && st.check === "both" ? [80] : [], ping: !p80, mac: h.mac || "", vendor: h.vendor || "", model: "",
        client: ow ? ow.name : st.client || "", clientPhone: ow ? ow.phone : st.clientPhone || "", site: "pc:" + monPc, on: true, st: "unknown", since: t, at: 0, ms: 0, ticket: "",
        notify: st.notifyClient ? "both" : "me", tellClient: !!st.notifyClient, by: (H.me() || {}).uid || "", created: t, bySetup: true });
      n++;
    } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
  }
  H.toast(`📦 ההתקנה הושלמה: ${n} מכשירים נוספו לניטור${st.client ? " · " + st.client : ""}`);
  setTimeout(() => D.mon.now(), 1500);
}

function monDialog(refresh) {
  if (!H) return;
  netListen();
  if (!D.mon) { H.sheet("🛰️ ניטור", `<div class="field">צריך לעדכן את On IT ל-Windows לגרסה 1.4 ומעלה כדי שהמחשב יבדוק את הציוד.</div>`); return; }
  monOpen = true;
  const admin = H.isAdmin();
  const ofSite = monDevs.filter(d => !monSiteF || (d.site || "") === monSiteF);   // the clients filter lists the chosen agent's clients only
  const sites = [["pc:" + monPc, "🖥️ המחשב הזה (" + monPc + ")"]].concat(monAgents.filter(a => a.id !== monPc).map(a => ["pc:" + a.id, "🖥️ " + a.id + (a.at && Date.now() - a.at < 15 * 60000 ? "" : " (לא מדווח)")]))
    .concat([["cloud", "☁️ הענן – כתובת ציבורית"]]);
  const row = d => {
    const dot = d.on === false ? "⏸️" : d.st === "up" ? "🟢" : d.st === "slow" ? "🟠" : d.st === "down" ? "🔴" : d.st === "away" ? "💤" : "⚪";
    const where = d.site === "cloud" ? "☁️ ענן" : "🖥️ " + String(d.site || "").replace(/^pc:/, "");
    return `<tr data-id="${H.esc(d.id)}" ${monFindOk(d, monFind) ? "" : 'style="display:none"'}>${admin ? `<td><input type="checkbox" class="monTick" value="${H.esc(d.id)}" ${monSel.has(d.id) ? "checked" : ""} title="סימון להסרה מהניטור"></td>` : ""}<td style="font-size:18px">${dot}</td>
      <td><b ${/^[0-9A-Fa-f:.\-\s]+$/.test(String(d.name || d.host || "")) ? 'dir="ltr" style="unicode-bidi:isolate"' : ""}>${H.esc(d.name || d.host)}</b>${d.dname && !String(d.name || "").includes(d.dname) ? `<div>🏷️ ${H.esc(d.dname)}${d.dvendor ? ` <span class="sub">· ${H.esc(d.dvendor)}</span>` : ""}</div>` : d.dvendor ? `<div class="sub">${H.esc(d.dvendor)}</div>` : ""}<div class="sub">${kindLabel(d.kind)}${d.model ? " · " + H.esc(d.model) : ""}${d.client ? " · 👤 " + H.esc(d.client) + (d.clientPhone ? " 🔗" : "") : ""} · ${notifyLbl(d)}</div>${netRecs[macK(d.mac)] ? `<div class="sub" style="cursor:pointer" data-net="${H.esc(macK(d.mac))}">📡 <b>${H.esc(netRecs[macK(d.mac)].owner || "")}</b>${netRecs[macK(d.mac)].house ? " · בית " + H.esc(netRecs[macK(d.mac)].house) : ""}${netRecs[macK(d.mac)].share ? " · 🗺️ " + H.esc(netRecs[macK(d.mac)].share) : ""} <span class="sub">(פרטים)</span></div>` : d.macNote && (!d.name || d.name === d.host) ? `<div class="sub">🏷️ ${H.esc(d.macNote)}</div>` : ""}</td>
      <td style="direction:ltr;text-align:right">${d.check === "behind" ? `${H.esc(d.mac || "")}<div class="sub" dir="rtl" title="${H.esc(behindNames(d))}">🧩 סוויץ' בלי כתובת: לפי ${(d.behind || []).length} המכשירים שמאחוריו</div>` : d.check === "fdb" ? `${H.esc(d.mac || "")}<div class="sub" title="כתובת ה-IP של המכשיר עכשיו, לפי ה-Forti / טבלת ה-ARP של מחשב הסוכן">📍 ${d.ipNow ? `<b>${H.esc(d.ipNow)}</b>` : "IP: עוד לא ידוע"}</div><div class="sub">🔌 ${H.esc(d.host)}${d.swPort ? " · " + H.esc(d.swPort) : ""}</div>` : `<a href="#" data-adm="${H.esc(d.id)}" title="🌐 כניסה לממשק הניהול (עם הסיסמה מטבלת הרשת)">${H.esc(d.host)}</a><div class="sub">${H.esc(checksOf(d))}${d.idBy === "mac" ? ` · <span title="המכשיר מזוהה לפי ה-MAC שלו: כתובת ה-IP יכולה להשתנות, ומכשיר אחר שעונה בכתובת שלו לא נחשב הוא">🏷️ לפי MAC</span>` : ""}</div><div class="sub" title="כתובת MAC (מטבלת ה-ARP של מחשב הסוכן)">${d.mac ? `🏷️ <a href="#" data-adm="${H.esc(d.id)}" title="🌐 כניסה לממשק הניהול">${H.esc(d.mac)}</a>` : "🏷️ MAC: עוד לא ידוע"}${d.idBy !== "mac" && d.macPrev && d.macAt && Date.now() - d.macAt < 7 * 864e5 ? `<br><b style="color:#fb3">⚠️ MAC התחלף ${ago(d.macAt)} (היה ${H.esc(d.macPrev)})</b>` : ""}</div>`}</td>
      <td class="sub">${d.st === "down" ? "<b style='color:#f55'>לא מגיב " + ago(d.since).replace("לפני ", "") + "</b>" + (d.err ? `<div class="sub" title="${H.esc(errHe(d.err, d)[1])}">${H.esc(errHe(d.err, d)[0])}</div>` : "") : d.st === "slow" ? "<b style='color:#fb3'>איטי · " + d.ms + "ms" + (d.base ? " (רגיל " + d.base + "ms)" : "") + "</b>" : d.st === "up" && d.check === "behind" ? `עובד · ${H.esc(d.part || "")} מהמכשירים שמאחוריו עונים · נבדק ${ago(d.at)}` : d.st === "up" ? (d.ms ? d.ms + "ms · " : "") + "נבדק " + ago(d.at) + (d.via === "mac" ? `<div class="sub" title="לא עונה בכתובת שלו, אבל ה-Forti רואה את ה-MAC שלו מחובר עכשיו">🔌 מחובר לפי ה-Forti (MAC)</div>` : "") + (d.part ? `<div class="sub" title="המכשיר באוויר; הבדיקות האלה לא ענו">⚠️ לא עונה ל: ${H.esc(d.part)}</div>` : "") + (d.hostPrev && d.hostAt && Date.now() - d.hostAt < 7 * 86400000 ? `<div class="sub">🔀 הכתובת עברה מ-${H.esc(d.hostPrev)}</div>` : "") + (d.ipNow && d.ipNow !== d.host ? `<div class="sub" title="ה-MAC של המכשיר נמצא עכשיו בכתובת הזו (DHCP). מנהל יכול לעדכן את הכתובת בעריכת המכשיר">🔀 עונה עכשיו בכתובת ${H.esc(d.ipNow)}</div>` : "") : d.st === "away" ? `<span title="מחשב / טלפון שלא עונה: כבוי או לא ברשת. זו לא תקלה – לא נפתחת קריאה ולא נשלחת התראה. כדי לקבל התראות עליו: לשנות את הסוג שלו (למשל לשרת).">💤 לא מחובר ${ago(d.since).replace("לפני ", "")}</span>`
        : String(d.err || "").startsWith("SNMP") ? `<b>⚪ לא ידוע</b><div class="sub" title="${H.esc(errHe(d.err, d)[1])}">${H.esc(errHe(d.err, d)[0])}</div>`
        : d.check === "behind" ? `<b>⚪ לא ידוע</b><div class="sub">אין מספיק מידע מהמכשירים שמאחוריו (${H.esc(d.part || "0")} עונים)</div>` : "עוד לא נבדק"}</td>
      <td class="sub">${where}</td>
      <td style="white-space:nowrap"><button class="btn small ghost" data-now="${H.esc(d.id)}">🔄</button><button class="btn small ghost" data-rep="${H.esc(d.id)}" title="דוח ניתוקים">📊</button>${H.isAdmin() ? `<button class="btn small ghost" data-inv="${H.esc(d.id)}" title="תיק ציוד – תחקור עומק: דגם, קושחה, מספר סידורי, כניסה, והציוד שמאחוריו">🔬</button>` : ""}${d.ticket ? `<button class="btn small ghost" data-tk="${H.esc(d.ticket)}">🎫</button>` : ""}${admin ? `<button class="btn small ghost" data-ed="${H.esc(d.id)}">✏️</button>` : d.site === "pc:" + monPc ? `<button class="btn small ghost" data-nm="${H.esc(d.id)}" title="שם וסוג">✏️</button>` : ""}</td></tr>`;
  };
  // 🖥️ the list: what needs attention first (not responding, slow), then the rest; the tiles above count each state and filter by it
  // 🔌 the Forti / switch selector: the devices followed by MAC, by the Forti they are read from ("-" = not read from one)
  const swOf = d => d.check === "fdb" ? String(d.swHost || "") : "";
  const sws = [...new Set(ofSite.map(swOf).filter(Boolean))].sort();
  if (monSwF && monSwF !== "-" && !sws.includes(monSwF)) monSwF = "";
  const base = monDevs.filter(d => (!monSiteF || (d.site || "") === monSiteF) && (!monSwF || (monSwF === "-" ? !swOf(d) : swOf(d) === monSwF)) && (!monFilter ? true : monFilter === "-" ? !String(d.client || "").trim() : String(d.client || "").trim() === monFilter));
  const stOf = d => d.on === false ? "off" : d.st === "down" ? "down" : d.st === "slow" ? "slow" : d.st === "up" ? "up" : d.st === "away" ? "away" : "new";
  const ORD = { down: 0, slow: 1, new: 2, up: 3, away: 4, off: 5 }, cnt = st => base.filter(d => stOf(d) === st).length;
  const shown = base.filter(d => !monStF || stOf(d) === monStF).sort((a, b) => ORD[stOf(a)] - ORD[stOf(b)]);
  // ⬆️ an agent PC on a version older than 1.9.7 still marks a device "not responding" when one check fails (a dropped ping):
  // said here, with a button that asks that PC to update itself - otherwise a red device that answers looks like a bug
  const verLt = (v, w) => { const a = String(v || "0").split(".").map(Number), b = w.split(".").map(Number); for (let i = 0; i < 3; i++) if ((a[i] || 0) !== b[i]) return (a[i] || 0) < b[i]; return false; };
  // 🔴 an agent PC with devices that has not reported for 30 minutes (or never): its devices are checked by nobody
  const deadPcs = !monAgents.length ? [] : [...new Set(monDevs.filter(d => d.on !== false && String(d.site || "").startsWith("pc:")).map(d => d.site.slice(3)))]
    .map(pc => ({ pc, ag: monAgents.find(a => a.id === pc), n: monDevs.filter(d => d.site === "pc:" + pc).length })).filter(x => !x.ag || Date.now() - (x.ag.at || 0) > 30 * 60000);
  // 🔌 a Forti / switch that does not answer its agent: said once for it, not only on each of its devices
  const blindBy = {};
  monDevs.filter(d => d.on !== false && d.check === "fdb" && d.st === "unknown" && String(d.err || "").startsWith("SNMP") && String(d.site || "").startsWith("pc:")).forEach(d => { const k = d.site + "|" + d.swHost; (blindBy[k] = blindBy[k] || { site: d.site, sw: String(d.swHost || ""), ids: [] }).ids.push(d.id); });
  const blindSw = Object.values(blindBy);
  const oldAg = monAgents.filter(a => monDevs.some(d => d.site === "pc:" + a.id) && verLt(a.ver, "1.9.7") && !deadPcs.some(x => x.pc === a.id));
  // 🗑️ a record of an agent PC with no devices that has not reported for a day: an old name / a removed PC
  const gonePcs = monAgents.filter(a => a.id !== monPc && Date.now() - (a.at || 0) > 86400000 && !monDevs.some(d => d.site === "pc:" + a.id));
  const oldMac = monAgents.filter(a => !oldAg.includes(a) && verLt(a.ver, "1.9.9") && monDevs.some(d => d.site === "pc:" + a.id && d.idBy === "mac"));
  const tile = (st, ic, lbl, col, n) => `<div class="stat monSt${monStF === st ? " on" : ""}" data-monst="${st}" title="לחיצה מסננת את הרשימה"><div class="n" style="color:${col}">${ic} ${n}</div><div class="sub">${lbl}</div></div>`;
  const html = `<div class="monWrap">
    <div class="stats monStats">${tile("down", "🔴", "לא מגיב", "var(--red)", cnt("down"))}${tile("slow", "🟠", "איטי", "var(--orange)", cnt("slow"))}${tile("up", "🟢", "תקין", "var(--mint)", cnt("up"))}${cnt("new") ? tile("new", "⚪", "לא ידוע", "var(--muted)", cnt("new")) : ""}${cnt("away") ? tile("away", "💤", "לא מחובר (מחשבים)", "var(--muted)", cnt("away")) : ""}${cnt("off") ? tile("off", "⏸️", "מושהה", "var(--muted)", cnt("off")) : ""}${tile("", "🛰️", "כל המכשירים", "var(--text)", base.length)}</div>
    <div class="sub" style="margin:2px 2px 8px">המחשב: <b>${H.esc(monPc)}</b> · בודק ${monDevs.filter(mineDev).length} מכשירים · מסכים ${DESK_VER} · On IT צריך לרוץ (גם ברקע, ליד השעון).</div>
    ${admin && monDups().length ? `<div class="field tx" style="border-color:var(--orange)">⚠️ <b>${monDups().length} כפילויות</b> – אותו MAC נמצא בניטור יותר מפעם אחת אצל אותו סוכן (כל עותק נבדק ופותח קריאה בנפרד).
      <div class="row"><button class="btn small" id="monDedup">🧹 הסר את הכפילויות (נשאר עותק אחד מכל MAC)</button></div></div>` : ""}
    ${blindSw.map(x => `<div class="field tx" style="border-color:var(--orange)">⚠️ <b dir="ltr">${H.esc(x.sw)}</b> לא עונה למחשב הסוכן <b>${H.esc(x.site.slice(3))}</b>: <b>${x.ids.length} המכשירים</b> שנבדקים דרכו במצב "לא ידוע". זה לא אומר שהם מנותקים.
      ${admin ? `<div class="row"><button class="btn small" data-swmv="${H.esc(x.site + "|" + x.sw)}">🔌 העבר אותם ל-Forti אחר…</button></div><div class="sub">מתאים כשהכתובת הזו חיצונית, או שונתה, ול-Forti יש כתובת אחרת שהמחשב הזה מגיע אליה.</div>` : ""}</div>`).join("")}
    ${deadPcs.map(x => `<div class="field tx" style="border-color:#c33">🔴 מחשב הסוכן <b>${H.esc(x.pc)}</b> ${x.ag && x.ag.at ? "לא מדווח כבר " + ago(x.ag.at).replace("לפני ", "") : "לא דיווח מעולם"}: <b>${x.n} המכשירים שלו לא נבדקים</b> (כבוי, On IT סגור, או שהמחשב קיבל שם אחר ב-Windows).
      ${admin && D.mon && x.pc !== monPc ? `<div class="row"><button class="btn small" data-mvpc="${H.esc(x.pc)}">🏷️ העבר את ${x.n} המכשירים למחשב הזה (${H.esc(monPc)})</button></div><div class="sub">מתאים כש-"${H.esc(x.pc)}" הוא המחשב הזה בשמו הישן, או מחשב שהוחלף. המחשב הזה צריך להיות באותה רשת של המכשירים.</div>` : ""}</div>`).join("")}
    ${admin && gonePcs.length ? `<div class="field">🗑️ רשומות של מחשבי סוכן שלא מדווחים יותר מיממה ואין להם מכשירים (שם ישן של מחשב / מחשב שהוסר): ${gonePcs.map(a => `<button class="btn small ghost" data-rmpc="${H.esc(a.id)}" title="מחק את הרשומה">🗑️ ${H.esc(a.id)}</button>`).join(" ")}</div>` : ""}
    ${oldAg.map(a => `<div class="field tx" style="border-color:var(--orange)">⚠️ הסוכן <b>${H.esc(a.id)}</b> בגרסה ${H.esc(a.ver || "ישנה")}: אצלו מכשיר עדיין מסומן "לא מגיב" כשבדיקה אחת נכשלת (למשל פינג חסום), גם אם ממשק הניהול שלו נפתח. מגרסה 1.9.7 מכשיר נחשב תקין כשמשהו עונה (פינג / 80 / 443 / ה-MAC ב-Forti).
      ${admin ? `<div class="row"><button class="btn small" data-agup="${H.esc(a.id)}">⬆️ עדכן את הסוכן ${H.esc(a.id)} עכשיו</button></div>` : ""}</div>`).join("")}
    ${oldMac.map(a => `<div class="field tx" style="border-color:var(--orange)">⚠️ הסוכן <b>${H.esc(a.id)}</b> בגרסה ${H.esc(a.ver || "ישנה")}: זיהוי לפי MAC עובד מגרסה 1.9.9. עד שיתעדכן, המכשירים שלו שמוגדרים "לפי MAC" נבדקים לפי הכתובת בלבד.
      ${admin ? `<div class="row"><button class="btn small" data-agup="${H.esc(a.id)}">⬆️ עדכן את הסוכן ${H.esc(a.id)} עכשיו</button></div>` : ""}</div>`).join("")}
    <details class="mg"><summary style="padding:8px 12px;font-size:14px;font-weight:600">ℹ️ מה זה ואיך זה עובד</summary><div class="field tx">המחשב הזה בודק כל דקה את הציוד ברשת ומעדכן את הצוות. מכשיר נחשב באוויר כשמשהו עונה: הבדיקות שנבחרו לו, ואם אף אחת לא ענתה – גם פינג, פורט 80 ופורט 443, ואז ה-MAC שלו ב-Forti. ציוד שלא מגיב 3 בדיקות ברצף ⇠ נפתחת קריאה דחופה אוטומטית
      והמנהלים מקבלים התראה; כשהוא חוזר ⇠ הערה בקריאה והתראה "חזר לפעול". כתובות ציבוריות אפשר לבדוק גם מהענן.</div></details>
    <div class="row"><button class="btn" id="monAll">🔄 בדוק הכול עכשיו</button><button class="btn ghost" id="monRep">📊 דוח ניתוקים</button>${H.isAdmin() ? `<button class="btn ghost" id="monNet">📡 טבלת רשת</button><button class="btn ghost" id="monPw">🔑 סיסמאות נתבים</button>` : ""}${admin ? `<button class="btn ghost" id="monScan">🔍 סרוק את הרשת</button><button class="btn ghost" id="monFdb">🔌 MAC בסוויץ'</button><button class="btn ghost" id="monDelta">❓ MAC לא מזוהים</button><button class="btn ghost" id="monInv">🔬 תיקי ציוד</button><button class="btn ghost" id="monAdd">➕ הוסף ציוד</button><button class="btn ghost" id="monSelAll">☑️ בחר הכל</button><button class="btn" id="monRm" style="background:#c33;display:none"></button><button class="btn ghost" id="monP80" style="display:none">🔌 פורט 80 במקום ping</button><select id="monNt" style="display:none"><option value="">📲 הודעות למסומנים…</option>${NOTIFY.map(x => `<option value="${x[0]}">${x[1]}</option>`).join("")}</select><button class="btn ghost" id="monRmX" style="display:none">בטל סימון</button>` : ""}</div>
    <div id="monForm"></div>
    <div class="row"><label>👤 לקוח</label><select id="monFil"><option value="">כל הלקוחות (${ofSite.length})</option>${[...new Set(ofSite.map(d => String(d.client || "").trim()).filter(Boolean))].sort((a, b) => a.localeCompare(b, "he"))
      .map(n => `<option value="${H.esc(n)}" ${n === monFilter ? "selected" : ""}>${H.esc(n)} (${ofSite.filter(d => String(d.client || "").trim() === n).length})</option>`).join("")}<option value="-" ${monFilter === "-" ? "selected" : ""}>ציוד בלי לקוח</option></select>
      <label>🖥️ סוכן</label><select id="monSiteF"><option value="">כל הסוכנים (${monDevs.length})</option>${[...new Set(monDevs.map(d => d.site || ""))].sort().map(x => `<option value="${H.esc(x)}" ${x === monSiteF ? "selected" : ""}>${x === "cloud" ? "☁️ ענן" : "🖥️ " + H.esc(x.replace(/^pc:/, "") || "❔")}${x === "pc:" + monPc ? " (המחשב הזה)" : ""} (${monDevs.filter(d => (d.site || "") === x).length})</option>`).join("")}</select>
      ${sws.length ? `<label>🔌 Forti</label><select id="monSwF" title="בחירת Forti / סוויץ': מציג רק את המכשירים שנקראים ממנו"><option value="">🔌 כל ה-Forti (${ofSite.length})</option>${sws.map(h => `<option value="${H.esc(h)}" ${h === monSwF ? "selected" : ""}>🔌 ${H.esc(h)} (${ofSite.filter(d => swOf(d) === h).length})</option>`).join("")}<option value="-" ${monSwF === "-" ? "selected" : ""}>בלי Forti (${ofSite.filter(d => !swOf(d)).length})</option></select>` : ""}
      <input id="monQ" list="monQL" value="${H.esc(monFind)}" placeholder="🔎 חיפוש: MAC (גם 4 תווים אחרונים) / IP / שם / לקוח" style="min-width:220px" autocomplete="off">
      <datalist id="monQL">${[...new Set(monDevs.filter(d => !monSiteF || (d.site || "") === monSiteF).flatMap(d => [d.name || "", d.client || "", (netRecs[macK(d.mac)] || {}).owner || ""]).map(x => String(x).trim()).filter(Boolean))].sort((a, b) => a.localeCompare(b, "he")).map(n => `<option value="${H.esc(n)}">`).join("")}</datalist>${admin ? `<button class="btn ghost" id="monAssign">👤 שיוך ללקוח</button>` : ""}</div>
    <div id="monHist">${monHistDev ? monHistHtml : ""}</div>
    <table id="monList" style="width:100%;border-collapse:collapse;margin-top:8px">${shown.map(row).join("") || `<tr><td class="sub">${base.length ? "אין מכשירים במצב הזה" : "עוד אין ציוד בניטור" + (admin ? " – \"➕ הוסף ציוד\"" : "")}.</td></tr>`}</table><div id="monExtra"></div></div>`;
  if (refresh && !monShown()) return;   // the user left the monitoring screen: nothing is drawn (and nothing pops back)
  if (refresh && document.getElementById("monList")) { const f = document.getElementById("monForm"); if (f && f.innerHTML) return; if (document.activeElement && document.activeElement.id === "monQ") return; }   // keep a form being filled
  // a redraw that would change nothing is skipped (the times "checked X minutes ago" still move it once a minute)
  if (refresh && html === monHtml && document.getElementById("monList")) return;
  monHtml = html;
  const shEl = document.getElementById("sheet"), keepTop = refresh && shEl ? shEl.scrollTop : 0, keepY = refresh ? window.scrollY : 0;
  H.sheet("🛰️ ניטור", html);
  if (refresh) { if (shEl) shEl.scrollTop = keepTop; window.scrollTo(0, keepY); }   // the list stays where the eyes are
  monHistWire();
  const $ = id => document.getElementById(id);
  document.querySelectorAll("[data-mvpc]").forEach(b => b.onclick = async () => { b.disabled = true; await monMovePc(b.dataset.mvpc); monDialog(); });
  document.querySelectorAll("[data-rmpc]").forEach(b => b.onclick = async () => { b.disabled = true; await monForgetPc(b.dataset.rmpc); monDialog(); });
  document.querySelectorAll("[data-agup]").forEach(b => b.onclick = () => addDoc(monCol("monReq"), { by: H.me().uid, at: Date.now(), dev: "update", kind: "update", pc: b.dataset.agup })
    .then(() => H.toast("⬆️ בקשת העדכון נשלחה ל-" + b.dataset.agup + " – הוא יתעדכן ויעלה מחדש תוך כמה דקות")).catch(e => H.toast("נכשל: " + e.code)));
  document.querySelectorAll("[data-monst]").forEach(b => b.onclick = () => { monStF = monStF === b.dataset.monst ? "" : b.dataset.monst; monSel.clear(); monDialog(); });
  const ask = dev => addDoc(monCol("monReq"), { by: H.me().uid, at: Date.now(), dev: dev || "all" }).then(() => H.toast("🔄 בודק…")).catch(e => H.toast("נכשל: " + e.code));
  $("monAll").onclick = () => ask("all");
  $("monRep").onclick = () => repDialog();
  if ($("monNet")) $("monNet").onclick = () => netSearch("");
  document.querySelectorAll("[data-rep]").forEach(b => b.onclick = () => { const d = monDevs.find(x => x.id === b.dataset.rep); repDialog(d ? { dev: d.id, q: d.mac || d.name || d.host } : null); });
  document.querySelectorAll("[data-now]").forEach(b => b.onclick = () => ask(b.dataset.now));
  document.querySelectorAll("[data-tk]").forEach(b => b.onclick = () => { H.goTab("tickets"); H.openTicket(b.dataset.tk); });
  document.querySelectorAll("[data-net]").forEach(b => b.onclick = e => { e.stopPropagation(); netShow(netRecs[b.dataset.net]); });
  document.querySelectorAll("[data-adm]").forEach(b => b.onclick = e => { e.preventDefault(); e.stopPropagation(); adminOpen(monDevs.find(x => x.id === b.dataset.adm)); });
  // 🖱️ the mouse: click a row = select it (Ctrl = add / remove, Shift = a range); right click = a menu with all the actions
  // for the selected devices (a row right-clicked outside the selection becomes the selection).
  let lastRow = null;
  const rowsShown = () => [...document.querySelectorAll("#monList tr[data-id]")].filter(tr => tr.style.display !== "none");
  const paintSel = () => { document.querySelectorAll("#monList tr[data-id]").forEach(tr => { const on = monSel.has(tr.dataset.id); tr.style.background = on ? "rgba(61,220,151,.14)" : ""; const t = tr.querySelector(".monTick"); if (t) t.checked = on; }); rmBtn(); };
  document.querySelectorAll("#monList tr[data-id]").forEach(tr => {
    tr.style.cursor = "default";
    tr.addEventListener("click", e => {
      if (e.target.closest("button, input, select, a")) return;
      const id = tr.dataset.id;
      if (e.shiftKey && lastRow) { const r = rowsShown().map(x => x.dataset.id), a = r.indexOf(lastRow), b = r.indexOf(id); if (a >= 0 && b >= 0) r.slice(Math.min(a, b), Math.max(a, b) + 1).forEach(x => monSel.add(x)); }
      else if (e.ctrlKey || e.metaKey) { if (monSel.has(id)) monSel.delete(id); else monSel.add(id); }
      else { const only = monSel.size === 1 && monSel.has(id); monSel.clear(); if (!only) monSel.add(id); }
      lastRow = id; paintSel();
    });
    tr.addEventListener("dblclick", e => { if (e.target.closest("button, input, select, a")) return; const d = monDevs.find(x => x.id === tr.dataset.id); if (!d) return; if (admin) form(d); else { const b = tr.querySelector("[data-nm]"); if (b) b.click(); } });
    tr.addEventListener("contextmenu", e => {
      e.preventDefault();
      if (!monSel.has(tr.dataset.id)) { monSel.clear(); monSel.add(tr.dataset.id); lastRow = tr.dataset.id; paintSel(); }
      monMenu(e.clientX, e.clientY);
    });
  });
  function monMenu(x, y) {
    const old = document.getElementById("monCtx"); if (old) old.remove();
    const ids = [...monSel], ds = ids.map(id => monDevs.find(d => d.id === id)).filter(Boolean), one = ds.length === 1 ? ds[0] : null, n = ds.length;
    if (!n) return;
    const it = (ic, t, fn, show = true, danger = false) => show ? { ic, t, fn, danger } : null;
    const upAll = async (up, msg) => { let k = 0; for (const d of ds) { try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), typeof up === "function" ? up(d) : up); k++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } } H.toast(`✅ ${k} ${msg}`); monDialog(); };
    const items = [
      { head: one ? (one.name || one.host) : `${n} מכשירים מסומנים` },
      it("✏️", "עריכה", () => { if (admin) form(one); else { const b = document.querySelector(`[data-nm="${one.id}"]`); if (b) b.click(); } }, !!one && (admin || one.site === "pc:" + monPc)),
      it("🔄", n > 1 ? `בדוק עכשיו (${n})` : "בדוק עכשיו", () => ds.forEach(d => ask(d.id))),
      it("📊", "דוח ניתוקים", () => repDialog({ dev: one.id, q: one.mac || one.name || one.host }), !!one),
      it("🎫", "פתח את הקריאה", () => { H.goTab("tickets"); H.openTicket(one.ticket); }, !!(one && one.ticket)),
      it("🌐", "כניסה לממשק הניהול", () => adminOpen(one), !!(one && one.host && one.check !== "fdb")),
      it("🩺", "אבחון נתב (AI)", () => { diagTop = false; diagAsk(one); }, admin && !!one),
      it("📋", "מי מחובר מאחוריו", () => { diagTop = true; diagAsk(one); }, admin && !!one),
      it("🗂️", "אבחונים קודמים", () => diagHistory(one), admin && !!one),
      it("📡", "פרטי רשת (טבלת הרשת)", () => netShow(netRecs[macK(one.mac)]), !!(one && one.mac && netRecs[macK(one.mac)])),
      it("📋", "העתק IP / MAC", () => { const t = ds.map(d => [d.name || "", d.host || "", d.mac || ""].filter(Boolean).join("\t")).join("\n"); navigator.clipboard.writeText(t).then(() => H.toast("📋 הועתק")); }),
      { sep: true },
      it("👤", "שיוך ללקוח…", () => { const b = $("monAssign"); if (b) b.click(); }, admin),
      it("🔔", "הודעות: רק אליי", () => upAll({ notify: "me", tellClient: false }, "מכשירים: רק אליי"), admin),
      it("📲", "הודעות: רק ללקוח", () => upAll({ notify: "client", tellClient: true }, "מכשירים: רק ללקוח"), admin),
      it("🔔📲", "הודעות: לשנינו", () => upAll({ notify: "both", tellClient: true }, "מכשירים: לשנינו"), admin),
      it("🏷️", "שם לפי MAC (מכרטיס הלקוח)", () => upAll({ macNamed: "" }, "מכשירים – מחפש שם לפי MAC… (התשובה מופיעה מתחת לכל מכשיר)"), admin && ds.some(d => d.mac)),
      it("🔌", "פורט 80 במקום ping", () => { const b = $("monP80"); if (b) b.click(); }, admin),
      it("🏷️", "זיהוי לפי MAC (ה-IP יכול להשתנות)", () => upAll({ idBy: "mac" }, "מכשירים מזוהים מעכשיו לפי MAC"), admin && ds.some(d => d.check !== "fdb" && d.idBy !== "mac")),
      it("🌐", "זיהוי לפי כתובת IP", () => upAll({ idBy: "ip" }, "מכשירים מזוהים מעכשיו לפי כתובת IP"), admin && ds.some(d => d.idBy === "mac")),
      it("🔌", `העבר ל-Forti אחר…${n > 1 ? ` (${n})` : ""}`, () => swMoveDialog(ds), admin && ds.every(d => d.check === "fdb") && new Set(ds.map(d => d.site)).size === 1),
      it("🧩", one && one.check === "behind" ? "המכשירים שמאחורי הסוויץ'…" : "סוויץ' בלי כתובת – לפי מה שמאחוריו…", () => behindDialog(one), admin && !!one && one.site !== "cloud"),
      it("⏸️", "השהה בדיקות", () => upAll({ on: false }, "מכשירים הושהו"), admin && ds.some(d => d.on !== false)),
      it("▶️", "הפעל בדיקות", () => upAll({ on: true }, "מכשירים הופעלו"), admin && ds.some(d => d.on === false)),
      { sep: true },
      it("☑️", "בחר הכל", () => { rowsShown().forEach(tr => monSel.add(tr.dataset.id)); paintSel(); }),
      it("⬜", "בטל סימון", () => { monSel.clear(); paintSel(); }),
      it("🗑️", n > 1 ? `הסר מהניטור (${n})` : "הסר מהניטור", () => { const b = $("monRm"); if (b) b.click(); }, admin, true),
    ].filter(Boolean);
    const m = document.createElement("div");
    m.id = "monCtx";
    m.style.cssText = "position:fixed;z-index:9999;min-width:230px;background:var(--surface2,#262b30);border:1px solid var(--line,#444);border-radius:10px;box-shadow:0 8px 24px rgba(0,0,0,.45);padding:4px 0;direction:rtl;font-size:14px;user-select:none";
    items.forEach(i => {
      const r = document.createElement("div");
      if (i.sep) { r.style.cssText = "height:1px;background:var(--line,#444);margin:4px 0"; }
      else if (i.head) { r.textContent = i.head; r.style.cssText = "padding:6px 14px;color:var(--muted,#999);font-size:12px;font-weight:bold;max-width:300px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap"; }
      else {
        r.innerHTML = `<span style="display:inline-block;width:26px">${i.ic}</span>${H.esc(i.t)}`;
        r.style.cssText = "padding:7px 14px;cursor:pointer;white-space:nowrap" + (i.danger ? ";color:#f66" : "");
        r.onmouseenter = () => { r.style.background = "rgba(255,255,255,.08)"; }; r.onmouseleave = () => { r.style.background = ""; };
        r.onclick = () => { m.remove(); i.fn(); };
      }
      m.appendChild(r);
    });
    document.body.appendChild(m);
    const w = m.offsetWidth, h = m.offsetHeight;
    m.style.left = Math.max(4, Math.min(x, innerWidth - w - 4)) + "px"; m.style.top = Math.max(4, Math.min(y, innerHeight - h - 4)) + "px";
    const close = ev => { if (ev.type === "keydown" && ev.key !== "Escape") return; if (ev.type === "mousedown" && m.contains(ev.target)) return; m.remove(); ["mousedown", "keydown", "wheel"].forEach(t => document.removeEventListener(t, close, true)); };
    setTimeout(() => ["mousedown", "keydown", "wheel"].forEach(t => document.addEventListener(t, close, true)), 0);
  }
  // Delete key = remove the selected devices (managers)
  if (admin && !window.__monDelKey) { window.__monDelKey = true; document.addEventListener("keydown", e => {
    if (e.key !== "Delete" || !monOpen || !document.getElementById("monList") || !monSel.size || e.target.closest("input, textarea, select")) return;
    const b = document.getElementById("monRm"); if (b && b.style.display !== "none") b.click(); }); }
  document.querySelectorAll("[data-swmv]").forEach(b => b.onclick = () => { const x = blindSw.find(v => v.site + "|" + v.sw === b.dataset.swmv); if (x) swMoveDialog(monDevs.filter(d => x.ids.includes(d.id))); });
  document.querySelectorAll("[data-ed]").forEach(b => b.onclick = () => form(monDevs.find(d => d.id === b.dataset.ed)));
  // ✏️ an agent PC (connected with a code, not a manager): the name, kind and model of its own devices
  document.querySelectorAll("[data-nm]").forEach(b => b.onclick = () => {
    const d = monDevs.find(x => x.id === b.dataset.nm); if (!d) return;
    $("monForm").innerHTML = `<div class="field"><b>✏️ שם הציוד – ${H.esc(d.host || "")}</b>
      <label>שם</label><input id="mnName" value="${H.esc(d.name || "")}" placeholder="נתב ראשי – משרד">
      <label>סוג</label><select id="mnKind">${KINDS.map(k => `<option value="${k[0]}" ${k[0] === d.kind ? "selected" : ""}>${k[1]}</option>`).join("")}</select>
      <label>דגם</label><input id="mnModel" value="${H.esc(d.model || "")}">
      <div class="sub">במחשב שחובר בקוד אפשר לשנות שם, סוג ודגם. לקוח, בדיקות והסרה – מנהל (או כניסה לחשבון מנהל במחשב הזה).</div>
      <div class="row"><button class="btn" id="mnSave">💾 שמור</button><button class="btn ghost" id="mnX">ביטול</button></div></div>`;
    $("mnX").onclick = () => { $("monForm").innerHTML = ""; };
    $("mnSave").onclick = async () => {
      const up = { name: $("mnName").value.trim().slice(0, 100), kind: $("mnKind").value, model: $("mnModel").value.trim().slice(0, 60) };
      if (H.isAdmin() && up.kind !== (d.kind || "")) up.kindBy = "user";   // chosen by a person: the automatic correction of the kind leaves it alone
      try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), up); Object.assign(d, up); H.toast("✅ נשמר"); $("monForm").innerHTML = ""; monDialog(); }
      catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
    };
    $("mnName").focus();
  });
  if ($("monAdd")) $("monAdd").onclick = () => form(null);
  // ✔ tick devices in the list -> "remove from the monitoring" (several at once)
  for (const id of [...monSel]) if (!monDevs.some(d => d.id === id)) monSel.delete(id);
  const shownDevs = () => [...document.querySelectorAll(".monTick")].filter(x => { const tr = x.closest("tr"); return !tr || tr.style.display !== "none"; }).map(x => x.value);
  const rmBtn = () => { if (!$("monRm")) return; const n = monSel.size; $("monRm").style.display = $("monRmX").style.display = $("monNt").style.display = $("monP80").style.display = n ? "" : "none"; $("monRm").textContent = `🗑️ הסר מהניטור (${n})`;
    const all = shownDevs(); $("monSelAll").textContent = all.length && all.every(id => monSel.has(id)) ? "⬜ בטל בחירת הכל" : `☑️ בחר הכל (${all.length})`; $("monSelAll").style.display = all.length ? "" : "none"; };
  // ☑️ select all the devices shown (the client filter applies) - then remove them, or set who is told, in one go
  if ($("monSelAll")) $("monSelAll").onclick = () => { const all = shownDevs(), on = !all.every(id => monSel.has(id)); all.forEach(id => on ? monSel.add(id) : monSel.delete(id));
    paintSel(); };
  // 🔌 the ticked devices are checked on port 80 instead of ping (many devices don't answer ping); name, client and history are kept
  if ($("monP80")) $("monP80").onclick = async () => {
    const ids = [...monSel].filter(id => { const d = monDevs.find(x => x.id === id); return d && d.check !== "fdb"; });
    if (!ids.length) { H.toast("אין מכשירים מתאימים (מכשיר 'MAC בסוויץ'' לא נבדק בפורט)"); return; }
    let n = 0;
    for (const id of ids) { try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", id), { ports: [80], port: 80, ping: false }); n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } }
    H.toast(`🔌 ${n} מכשירים נבדקים עכשיו בפורט 80`); monSel.clear(); setTimeout(() => D.mon.now(), 1500); monDialog();
  };
  if ($("monNt")) $("monNt").onchange = async () => {
    const v = $("monNt").value; if (!v) return;
    let n = 0;
    for (const id of [...monSel]) { try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", id), { notify: v, tellClient: v !== "me" }); n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } }
    H.toast(`✅ ${n} מכשירים: ${NOTIFY.find(x => x[0] === v)[1]}`); monSel.clear(); monDialog();
  };
  document.querySelectorAll(".monTick").forEach(x => x.onchange = () => { if (x.checked) monSel.add(x.value); else monSel.delete(x.value); paintSel(); });
  paintSel();
  if ($("monDedup")) $("monDedup").onclick = async () => {
    const ds = monDups();
    if (!confirm(`להסיר ${ds.length} עותקים כפולים מהניטור? מכל MAC נשאר העותק הוותיק ביותר (עם ההיסטוריה שלו).`)) return;
    $("monDedup").disabled = true;
    let n = 0;
    try {
      for (let i = 0; i < ds.length; i += 400) {
        const b = writeBatch(H.db);
        ds.slice(i, i + 400).forEach(d => b.delete(doc(H.db, "orgs", H.org(), "monDevices", d.id)));
        await b.commit(); n += Math.min(400, ds.length - i);
      }
    } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
    H.toast(`🧹 ${n} כפילויות הוסרו`); monDialog();
  };
  if ($("monRmX")) $("monRmX").onclick = () => { monSel.clear(); monDialog(); };
  if ($("monRm")) $("monRm").onclick = async () => {
    if (monSel.size > 5 && !confirm(`להסיר ${monSel.size} מכשירים מהניטור? (אפשר להוסיף אותם מחדש בסריקת רשת)`)) return;
    let n = 0;
    for (const id of [...monSel]) { try { await deleteDoc(doc(H.db, "orgs", H.org(), "monDevices", id)); monSel.delete(id); n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } }
    if (n) H.toast(`🗑️ ${n} מכשירים הוסרו מהניטור`);
    monDialog();
  };
  if ($("monScan")) $("monScan").onclick = () => scanDialog();
  if ($("monFdb")) $("monFdb").onclick = () => fdbDialog();
  if ($("monPw")) $("monPw").onclick = () => devPassDialog();
  if ($("monDelta")) $("monDelta").onclick = () => macDeltaDialog();
  if ($("monInv")) $("monInv").onclick = () => invAllDialog();
  document.querySelectorAll("[data-inv]").forEach(b => b.onclick = () => invShow(monDevs.find(x => x.id === b.dataset.inv)));
  $("monFil").onchange = () => { monFilter = $("monFil").value; monDialog(); };
  if ($("monSwF")) $("monSwF").onchange = () => { monSwF = $("monSwF").value; monSel.clear(); monDialog(); };
  $("monSiteF").onchange = () => { monSiteF = $("monSiteF").value; try { localStorage.setItem("monSiteF", monSiteF); } catch (e) { } monSel.clear();
    // the clients list follows the agent: a client with no equipment at the chosen agent is not kept as the filter
    if (monFilter && monFilter !== "-" && !monDevs.some(d => (!monSiteF || (d.site || "") === monSiteF) && String(d.client || "").trim() === monFilter)) monFilter = "";
    monDialog(); };
  monExtraPaint();
  $("monQ").oninput = () => {   // hide the rows that don't match, without redrawing (the typing goes on)
    monFind = $("monQ").value; monExtraPaint();
    document.querySelectorAll("#monList tr[data-id]").forEach(tr => { const d = monDevs.find(x => x.id === tr.dataset.id); tr.style.display = !d || monFindOk(d, monFind) ? "" : "none"; });
    rmBtn();
  };
  if ($("monAssign")) $("monAssign").onclick = () => assignForm();
  // 👤 assign devices to a client: pick the client (from the list - linked to its card), tick its devices
  function assignForm() {
    const start = monFilter && monFilter !== "-" ? monFilter : "";
    const draw = (name, phone) => {
      const ph = phone || clientPhoneOf(name, monDevs.find(d => String(d.client || "").trim() === name.trim()));
      $("monForm").innerHTML = `<div class="field"><b>👤 שיוך ציוד ללקוח</b>
        <label>לקוח</label><input id="asName" list="monCl" autocomplete="off" value="${H.esc(name)}">${clientOpts()}
        <div class="sub">${!name ? "בוחרים לקוח, ואז מסמנים את הציוד שלו." : ph ? "🔗 מקושר לכרטיס הלקוח · " + H.esc(ph) : "⚠️ לא בכרטיסי הלקוחות – השיוך לפי השם בלבד"}</div>
        ${name ? monDevs.filter(d => !monSiteF || (d.site || "") === monSiteF).map(d => `<label class="check"><input type="checkbox" data-as="${H.esc(d.id)}" ${ofClient(d, name, ph) ? "checked" : ""}> ${H.esc(d.name || d.host)} <span class="sub">${H.esc(d.host)}${d.client && !ofClient(d, name, ph) ? " · 👤 " + H.esc(d.client) : ""}</span></label>`).join("") : ""}
        <div class="row"><button class="btn" id="asSave" ${name ? "" : "disabled"}>💾 שמור</button>${name ? `<button class="btn ghost" id="asAll">☑️ סמן הכל</button>` : ""}<button class="btn ghost" id="asX">ביטול</button>${Object.keys(netRecs).length ? `<button class="btn ghost" id="asNet">📡 שיוך לפי טבלת הרשת</button>` : ""}</div></div>`;
      $("asName").onchange = () => { const p = clientPick($("asName").value); draw(p.n, p.ph); };
      $("asX").onclick = () => { $("monForm").innerHTML = ""; };
      if ($("asNet")) $("asNet").onclick = () => netAssign();
      // ☑️ all the devices to this card (e.g. the kibbutz's card), also those assigned to someone else; a second press clears them
      const asLbl = () => { const b = [...document.querySelectorAll("[data-as]")]; if ($("asAll")) $("asAll").textContent = b.length && b.every(x => x.checked) ? "⬜ בטל הכל" : `☑️ סמן הכל (${b.length})`; };
      if ($("asAll")) { $("asAll").onclick = () => { const b = [...document.querySelectorAll("[data-as]")], on = !b.every(x => x.checked); b.forEach(x => { x.checked = on; }); asLbl(); };
        document.querySelectorAll("[data-as]").forEach(x => x.addEventListener("change", asLbl)); asLbl(); }
      $("asSave").onclick = async () => {
        let n = 0;
        for (const b of document.querySelectorAll("[data-as]")) {
          const d = monDevs.find(x => x.id === b.dataset.as); if (!d) continue;
          const was = ofClient(d, name, ph);
          const upd = b.checked && (!was || (d.clientPhone || "") !== ph) ? { client: name.trim(), clientPhone: ph } : !b.checked && was ? { client: "", clientPhone: "" } : null;
          if (!upd) continue;
          Object.assign(upd, { prevClient: d.client || "", prevClientPhone: d.clientPhone || "" });   // "↩️ שחזור שיוך קודם" (in the phone app) brings it back
          try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), upd); Object.assign(d, upd); n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); return; }
        }
        H.toast("✅ עודכנו " + n + " מכשירים"); monFilter = name.trim(); $("monForm").innerHTML = ""; monDialog();
      };
    };
    draw(start);
  }
  // 📡 each device to its owner's client card by the network table ("שיוך" -> the card with that name; only one card may fit)
  function netAssign() {
    const words = x => String(x || "").trim().toLowerCase().split(/[\s\-–,.()"']+/).filter(Boolean).sort().join(" ");
    const cardOf = owner => { const w = words(owner); if (!w) return null; const hits = clientList().filter(c => words(c.n) === w || words(clientFull(c)) === w); return hits.length === 1 ? hits[0] : null; };
    const plan = [], miss = new Set();
    for (const d of monDevs.filter(d => !monSiteF || (d.site || "") === monSiteF)) {
      const r = netRecs[macK(d.mac)]; if (!r || !String(r.owner || "").trim()) continue;
      const c = cardOf(r.owner); if (!c) { miss.add(r.owner.trim()); continue; }
      const name = String(c.n || "").trim(), ph = String(c.ph || "");
      if (!ofClient(d, name, ph)) plan.push({ d, name, ph });
    }
    $("monForm").innerHTML = `<div class="field"><b>📡 שיוך לפי טבלת הרשת</b>
      ${plan.length ? `<div class="sub">כל מכשיר יעבור לכרטיס הלקוח של הבעלים שלו (עמודת שיוך):</div>${plan.map((p, i) => `<label class="check"><input type="checkbox" data-np="${i}" checked> 👤 <b>${H.esc(p.name)}</b>${p.ph ? " 🔗" : ""} <span class="sub">${H.esc(p.d.name || p.d.host)} · ${H.esc(p.d.host)} · עכשיו: ${H.esc(p.d.client || "—")}</span></label>`).join("")}`
        : `<div class="sub">אין מה לשייך: כל המכשירים שיש להם בעלים בטבלה כבר משויכים לכרטיס שלו, או שלא נמצא כרטיס בשם הבעלים.</div>`}
      ${miss.size ? `<div class="sub late">⚠️ לא נמצא כרטיס לקוח (או יותר מאחד) בשם: ${[...miss].map(H.esc).join(" · ")}</div>` : ""}
      <div class="row"><button class="btn" id="npGo" ${plan.length ? "" : "disabled"}>💾 שייך</button><button class="btn ghost" id="npX">ביטול</button></div></div>`;
    $("npX").onclick = () => { $("monForm").innerHTML = ""; };
    $("npGo").onclick = async () => {
      let n = 0;
      for (const b of document.querySelectorAll("[data-np]")) {
        if (!b.checked) continue; const p = plan[+b.dataset.np];
        try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", p.d.id), { client: p.name, clientPhone: p.ph, prevClient: p.d.client || "", prevClientPhone: p.d.clientPhone || "" }); n++; }
        catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
      }
      H.toast(`📡 ${n} מכשירים שויכו לבעלים שלהם`); $("monForm").innerHTML = ""; monDialog();
    };
  }
  function form(d) {
    const v = d || { name: "", kind: "router", host: "", port: 0, client: "", site: "pc:" + monPc, on: true };
    const vPorts = portsOf(v), vPing = pingOf(v);
    $("monForm").innerHTML = `<div class="field"><b>${d ? "✏️ עריכת ציוד" : "➕ ציוד חדש"}</b>
      <label>שם</label><input id="mfName" value="${H.esc(v.name || "")}" placeholder="נתב ראשי – משרד">
      <label>סוג</label><select id="mfKind">${KINDS.map(k => `<option value="${k[0]}" ${k[0] === v.kind ? "selected" : ""}>${k[1]}</option>`).join("")}</select>
      <label>כתובת IP / שם מחשב</label><input id="mfHost" style="direction:ltr" value="${H.esc(v.host || "")}" placeholder="192.168.1.1">
      ${v.check === "fdb" ? `<label>🏷️ MAC (לפיו המכשיר נבדק ב-Forti; מחליפים כאן כשהנתב הוחלף)</label><input id="mfMac" style="direction:ltr" value="${H.esc(v.mac || "")}" placeholder="AA:BB:CC:DD:EE:FF">` : `<label>🏷️ זיהוי המכשיר</label><select id="mfBy"><option value="ip" ${v.idBy === "mac" ? "" : "selected"}>לפי כתובת ה-IP – מי שעונה בכתובת הוא המכשיר (שרת, ציוד עם כתובת קבועה)</option><option value="mac" ${v.idBy === "mac" ? "selected" : ""}>לפי ה-MAC – ה-IP יכול להשתנות; מכשיר אחר בכתובת שלו לא נחשב הוא</option></select>
      <label>MAC (ריק = יתמלא לבד בבדיקה הראשונה)</label><input id="mfMac" style="direction:ltr" value="${H.esc(v.mac || "")}" placeholder="AA:BB:CC:DD:EE:FF">`}
      <label class="check"><input type="checkbox" id="mfPing" ${vPing ? "checked" : ""}> ping</label>
      <label>פורטים למעקב (מופרדים בפסיק; ריק = רק ping)</label><input id="mfPort" style="direction:ltr" value="${vPorts.join(", ")}" placeholder="80, 443, 554">
      <label>התראת איטיות מעל (ms; ריק = אוטומטי לפי הרגיל של המכשיר)</label><input id="mfSlow" type="number" style="direction:ltr" value="${v.slowMs || ""}" placeholder="אוטומטי">
      <label>לקוח / מקום (בחירה מהרשימה מקשרת לכרטיס הלקוח)</label><input id="mfClient" list="monCl" autocomplete="off" value="${H.esc(v.client || (monFilter && monFilter !== "-" ? monFilter : ""))}" placeholder="משרדי הקיבוץ">${clientOpts()}
      <label>📲 הודעה בניתוק / בחזרה</label><select id="mfNt">${NOTIFY.map(x => `<option value="${x[0]}" ${x[0] === notifyOf(v) ? "selected" : ""}>${x[1]}</option>`).join("")}</select>
      <label>נבדק מ</label><select id="mfSite">${sites.map(x => `<option value="${H.esc(x[0])}" ${x[0] === v.site ? "selected" : ""}>${H.esc(x[1])}</option>`).join("")}</select>
      <label class="check"><input type="checkbox" id="mfOn" ${v.on !== false ? "checked" : ""}> פעיל בניטור</label>
      <div class="row"><button class="btn" id="mfSave">💾 שמור</button>${d ? `<button class="btn ghost" id="mfDel">🗑️ מחק</button>` : ""}<button class="btn ghost" id="mfX">ביטול</button></div></div>`;
    $("mfX").onclick = () => { $("monForm").innerHTML = ""; };
    $("mfSave").onclick = async () => {
      const host = $("mfHost").value.trim();
      if (!(!host && v.check === "behind") && !/^[A-Za-z0-9.\-:\[\]]{1,253}$/.test(host)) { H.toast("כתובת לא תקינה"); return; }
      const ports = parsePorts($("mfPort").value);
      const data = { name: $("mfName").value.trim() || host, kind: $("mfKind").value, host, port: ports[0] || 0, ports, ping: $("mfPing").checked || !ports.length, slowMs: Math.max(0, Number($("mfSlow").value) || 0),
        client: clientPick($("mfClient").value).n, clientPhone: clientPick($("mfClient").value).ph || clientPhoneOf(clientPick($("mfClient").value).n, d), site: $("mfSite").value, on: $("mfOn").checked, notify: $("mfNt").value, tellClient: $("mfNt").value !== "me" };
      if (!d || data.kind !== (d.kind || "")) data.kindBy = "user";   // chosen by a person: the automatic correction of the kind leaves it alone
      if ($("mfBy")) data.idBy = $("mfBy").value === "mac" ? "mac" : "ip";
      if ($("mfMac")) {
        const mk = macKey($("mfMac").value);
        if (!mk && v.check === "fdb") { H.toast("המכשיר הזה נבדק לפי ה-MAC – צריך כתובת MAC"); return; }
        if (mk && mk.length !== 12) { H.toast("כתובת MAC לא תקינה (12 ספרות הקס)"); return; }
        if (mk !== macKey(v.mac)) { data.mac = mk ? mk.match(/../g).join(":") : ""; data.macPrev = ""; data.macAt = 0; if (v.check === "fdb") { data.swPort = ""; data.dname = ""; data.dvendor = ""; } }   // typed by a manager: not "a MAC that changed"
      }
      try {
        if (d) await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), data);
        else await addDoc(monCol("monDevices"), { ...data, st: "unknown", since: Date.now(), at: 0, ms: 0, ticket: "", by: H.me().uid, created: Date.now() });
        $("monForm").innerHTML = ""; H.toast("✅ נשמר"); setTimeout(() => D.mon.now(), 1500);
      } catch (e) { H.toast("השמירה נכשלה: " + (e.code || e.message)); }
    };
    if ($("mfDel")) $("mfDel").onclick = async () => {
      if (!confirm("למחוק את " + (d.name || d.host) + " מהניטור?")) return;
      try { await deleteDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id)); $("monForm").innerHTML = ""; } catch (e) { H.toast("נכשל: " + e.code); }
    };
  }
}

const behindNames = d => (d.behind || []).map(id => { const x = monDevs.find(v => v.id === id); return x ? x.name || x.host : ""; }).filter(Boolean).join(", ");
/**
 * 🧩 Which devices are probably behind a switch: the same place in the router maps ("נעורים 21-24"), or an owner / a client written in the
 * switch's own name or owner list. Pure; the manager confirms. -> [id]
 */
export function behindGuess(sw, devs, recs) {
  const k = macKey(sw.mac), r = (recs || {})[k] || {}, norm = t => String(t || "").trim().replace(/\s+/g, " ").toLowerCase(), share = norm(r.share);
  const names = String([r.owner, sw.name, sw.client].filter(Boolean).join(",")).split(/[,·\/]/).map(norm).filter(x => x.length > 3 && !/\d/.test(x));
  return devs.filter(d => d.id !== sw.id && d.check !== "behind" && d.kind !== "pc" && d.site === sw.site).filter(d => {
    const q = (recs || {})[macKey(d.mac)] || {};
    if (share && norm(q.share) === share) return true;
    const mine = [q.owner, d.client, d.name].map(norm).filter(Boolean);
    return names.some(x => mine.some(m => m === x || m.startsWith(x + " ") || m.startsWith(x + ",")));
  }).map(d => d.id);
}
function behindDialog(sw) {
  if (!sw || !H.isAdmin()) return;
  monOpen = false;
  const had = sw.check === "behind", guess = behindGuess(sw, monDevs, netRecs), pick = new Set(had ? sw.behind || [] : guess);
  const list = monDevs.filter(d => d.id !== sw.id && d.check !== "behind" && d.site === sw.site && d.kind !== "pc").sort((a, b) => (pick.has(b.id) ? 1 : 0) - (pick.has(a.id) ? 1 : 0) || String(a.name).localeCompare(String(b.name), "he"));
  H.sheet("🧩 סוויץ' בלי כתובת – " + (sw.name || sw.mac || ""), `<div class="monWrap">
    <div class="field tx">לסוויץ' לא מנוהל אין כתובת IP, ולכן אי אפשר לבדוק אותו ישירות. במקום זה המצב שלו נקבע לפי המכשירים שמחוברים אליו: <b>אחד מהם עונה</b> – הסוויץ' עובד; <b>כולם נפלו</b> (שניים לפחות) – תקלה בסוויץ', עם קריאה אחת לכולם; אחרת – לא ידוע.
      <div class="sub">אם אפשר להיכנס לדף הניהול של המכשיר הזה, יש לו כתובת – עדיף לבדוק אותו לפיה, ולא להשתמש במצב הזה.</div></div>
    ${!had && guess.length ? `<div class="sub">✔️ סומנו ${guess.length} מכשירים לפי מפת הנתבים והשמות. כדאי לעבור עליהם.</div>` : ""}
    <div class="row"><input id="bhQ" placeholder="🔎 שם / לקוח / MAC" autocomplete="off" style="min-width:220px"><span id="bhN" class="sub"></span></div>
    <div style="max-height:48vh;overflow:auto">${list.map(d => { const w = netRecs[macK(d.mac)] ? netWho(netRecs[macK(d.mac)]) : ""; return `<label class="check bhR" data-t="${H.esc([d.name, d.client, d.mac, w].join(" ").toLowerCase())}"><input type="checkbox" value="${H.esc(d.id)}" ${pick.has(d.id) ? "checked" : ""}> ${d.st === "up" || d.st === "slow" ? "🟢" : d.st === "down" ? "🔴" : "⚪"} <b>${H.esc(d.name || d.host)}</b> <span class="sub">${H.esc([w, d.mac].filter(Boolean).join(" · "))}</span></label>`; }).join("") || `<div class="sub">אין מכשירים אחרים אצל הסוכן הזה.</div>`}</div>
    <div class="row"><button class="btn" id="bhGo">💾 שמור</button>${had ? `<button class="btn ghost" id="bhOff">↩️ החזר לבדיקה רגילה</button>` : ""}<button class="btn ghost" id="bhX">← חזרה</button></div></div>`);
  const $ = id => document.getElementById(id), sel = () => [...document.querySelectorAll(".bhR input:checked")].map(x => x.value);
  const cnt = () => { $("bhN").textContent = `${sel().length} מסומנים`; };
  document.querySelectorAll(".bhR input").forEach(x => x.onchange = cnt); cnt();
  $("bhQ").oninput = () => { const t = $("bhQ").value.trim().toLowerCase(); document.querySelectorAll(".bhR").forEach(x => { x.style.display = !t || x.dataset.t.includes(t) ? "" : "none"; }); };
  $("bhX").onclick = () => monDialog();
  const save = async (up, msg) => { try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", sw.id), up); H.toast(msg); monDialog(); } catch (e) { H.toast("נכשל: " + (e.code || e.message)); } };
  $("bhGo").onclick = () => {
    const ids = sel();
    if (ids.length < 2) { H.toast("צריך לסמן לפחות שני מכשירים: מכשיר אחד לא מבדיל בין תקלה שלו לתקלה בסוויץ'"); return; }
    if (ids.length > 48) { H.toast("עד 48 מכשירים"); return; }
    save({ check: "behind", behind: ids, kind: "switch", kindBy: "", on: true, ...(had ? {} : { checkWas: sw.check || "", st: "unknown", since: Date.now(), at: 0, err: "", part: "", via: "", ms: 0 }) }, "✅ הסוויץ' נבדק מעכשיו לפי " + ids.length + " המכשירים שמאחוריו");
  };
  if ($("bhOff")) $("bhOff").onclick = () => save({ check: sw.checkWas || deleteField(), behind: deleteField(), checkWas: deleteField(), st: "unknown", since: Date.now(), at: 0, err: "", part: "" }, "↩️ הסוויץ' חזר לבדיקה רגילה");
}
/**
 * 🔌 Devices followed by their MAC move to another Forti / switch (the same Forti at another address, a new one). The new one is read
 * first: how many of them it really sees is shown before anything is saved.
 */
function swMoveDialog(ds) {
  if (!ds.length || !H.isAdmin()) return;
  monOpen = false;
  const site = ds[0].site, pc = String(site).slice(3), from = [...new Set(ds.map(d => d.swHost))], known = {};
  const add = (h, c) => { if (h && c && !from.includes(h)) known[h + "|" + c] = { h, c }; };
  monDevs.filter(d => d.check === "fdb").forEach(d => add(d.swHost, d.swComm));
  let un = null;
  const stop = () => { if (un) { un(); un = null; } };
  const user = String(ds[0].swComm || "").startsWith("ssh:") ? String(ds[0].swComm).slice(4) : "";
  H.sheet("🔌 העברה ל-Forti אחר", `<div class="monWrap">
    <div class="field tx"><b>${ds.length}</b> ${ds.length === 1 ? "מכשיר" : "מכשירים"} של הסוכן <b>${H.esc(pc)}</b> · נבדקים עכשיו דרך <b dir="ltr">${H.esc(from.join(", "))}</b>.<div class="sub">כותבים את הכתובת כפי שהמחשב ${H.esc(pc)} מגיע אליה (מתוך הרשת – בדרך כלל הכתובת הפנימית).</div></div>
    <div id="mvKnown" class="row"></div>
    <div class="row"><label>כתובת</label><input id="mvH" style="direction:ltr" placeholder="175.16.0.1" autocomplete="off"><label>משתמש</label><input id="mvU" style="direction:ltr" value="${H.esc(user)}" autocomplete="off"></div>
    <div class="row"><label>סיסמה</label><input id="mvP" type="password" style="direction:ltr" autocomplete="new-password" placeholder="ריק = השמורה במחשב הסוכן"></div>
    <div class="row"><button class="btn" id="mvRead">🔎 בדוק מי מהם נמצא שם</button><button class="btn ghost" id="mvX">← חזרה</button></div><div id="mvOut"></div></div>`);
  const $ = id => document.getElementById(id);
  const chips = () => { const b = $("mvKnown"); if (!b) return; const l = Object.values(known).filter(x => x.c.startsWith("ssh:")); b.innerHTML = l.map((x, i) => `<button class="btn small ghost" data-mvk="${i}" dir="ltr">${H.esc(x.h)} · ${H.esc(x.c.slice(4))}</button>`).join("");
    b.querySelectorAll("[data-mvk]").forEach(q => q.onclick = () => { const x = l[+q.dataset.mvk]; $("mvH").value = x.h; $("mvU").value = x.c.slice(4); }); };
  chips();
  if (pc === monPc && D.mon.fortis) D.mon.fortis().then(l => { (l || []).forEach(f => add(f.host, "ssh:" + f.user)); chips(); }).catch(() => { });
  $("mvX").onclick = () => { stop(); monDialog(); };
  const show = (sw, comm, rows, err) => {
    if (!$("mvOut")) return;
    $("mvRead").disabled = false;
    if (err || !rows.length) { $("mvOut").innerHTML = `<div class="field" style="border-color:#c33">❌ ${H.esc(sw)} ${err ? "לא נקרא: " + H.esc(FORTI_ERR(err)) : "נקרא אבל לא החזיר מכשירים"}. שום דבר לא השתנה.</div>`; return; }
    const by = {}; rows.forEach(r => { by[macKey(r.mac)] = r; });
    const hit = ds.filter(d => by[macKey(d.mac)]), miss = ds.filter(d => !by[macKey(d.mac)]);
    $("mvOut").innerHTML = `<div class="field"><b dir="ltr">${H.esc(sw)}</b> נקרא: ${rows.length} מכשירים.<div>✔️ נמצאים שם: <b>${hit.length}</b> · ❓ לא נמצאים שם עכשיו: <b>${miss.length}</b></div>
      ${miss.length ? `<details class="mg"><summary class="sub">מי לא נמצא</summary>${miss.slice(0, 80).map(d => `<div class="sub">${H.esc(d.name || d.mac)} · <span dir="ltr">${H.esc(d.mac)}</span></div>`).join("")}</details><div class="sub">מכשיר שלא נמצא שם יסומן "לא מגיב" אחרי המעבר, ועלולה להיפתח עליו קריאה.</div>` : ""}
      <div class="row">${hit.length ? `<button class="btn" id="mvHit">🔌 העבר את ${hit.length} שנמצאו</button>` : ""}${miss.length ? `<button class="btn ghost" id="mvAll">העבר את כל ה-${ds.length}</button>` : ""}</div></div>`;
    const go = async list => {
      $("mvOut").querySelectorAll("button").forEach(b => { b.disabled = true; });
      let n = 0;
      for (const d of list) { const r = by[macKey(d.mac)];
        try { await updateDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id), { host: sw, swHost: sw, swComm: comm, swPort: (r && r.port) || "" }); n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; } }
      H.toast(`✅ ${n} הועברו ל-${sw}`);
      try { await addDoc(monCol("monReq"), { dev: "all", at: Date.now(), by: H.me().uid }); } catch (e) { console.warn("move: check now", e); }
      monDialog();
    };
    if ($("mvHit")) $("mvHit").onclick = () => go(hit);
    if ($("mvAll")) $("mvAll").onclick = () => { if (confirm(`${miss.length} מהמכשירים לא נמצאים עכשיו ב-${sw}. להעביר גם אותם?`)) go(ds); };
  };
  $("mvRead").onclick = async () => {
    const sw = $("mvH").value.trim(), u = $("mvU").value.trim(), pass = $("mvP").value;
    if (!/^[A-Za-z0-9.\-]+(:\d{1,5})?$/.test(sw) || !u) { H.toast("צריך כתובת ושם משתמש"); return; }
    if (from.length === 1 && from[0] === sw) { H.toast("זו הכתובת הנוכחית"); return; }
    const comm = "ssh:" + u;
    $("mvRead").disabled = true; stop();
    $("mvOut").innerHTML = `<div class="field">⏳ ${H.esc(pc)} קורא מ-${H.esc(sw)}…</div>`;
    if (pc === monPc && D.mon.fdb) { const r = await D.mon.fdb(sw, comm, pass).catch(e => ({ err: String(e.message || e) })); show(sw, comm, r.rows || [], r.err); return; }
    const at = Date.now(), ref = doc(H.db, "orgs", H.org(), "monFdb", pc);
    try { await setDoc(ref, { swHost: sw, swComm: comm, ask: at, by: H.me().uid, ...(pass ? { sshPass: pass } : {}) }, { merge: true }); } catch (e) { $("mvRead").disabled = false; $("mvOut").innerHTML = `<div class="field">נכשל: ${H.esc(e.code || e.message)}</div>`; return; }
    un = onSnapshot(ref, x => { const v = x.data(); if (v && v.at >= at) { stop(); show(sw, comm, v.rows || [], v.err); } }, () => { });
    setTimeout(() => { if (un && $("mvOut") && $("mvOut").textContent.includes("⏳")) { stop(); $("mvRead").disabled = false; $("mvOut").innerHTML = `<div class="field">המחשב ${H.esc(pc)} לא ענה תוך 3 דקות. שום דבר לא השתנה.</div>`; } }, 180000);
  };
}
// ---- checks of a device: ping and / or ports (older devices: one "port")
const portsOf = d => Array.isArray(d.ports) ? d.ports : d.port ? [d.port] : [];
const pingOf = d => d.ping === undefined ? !portsOf(d).length : !!d.ping || !portsOf(d).length;
const checksOf = d => [pingOf(d) ? "ping" : "", ...portsOf(d).map(String)].filter(Boolean).join(" · ");
// ---- 👤 a device's client: picked from the client list -> its phone is kept too (the trouble ticket opens on that client)
const clientList = () => (H && H.clients ? H.clients() : []) || [];
const phoneKey = p => { const d = String(p || "").replace(/\D/g, ""); return d.startsWith("972") && d.length > 10 ? "0" + d.slice(3) : d; };
const ofClient = (d, name, phone) => {
  const a = phoneKey(d.clientPhone), b = phoneKey(phone);
  if (a.length >= 7 && b.length >= 7) return a === b;
  const n = s => String(s || "").trim().replace(/\s+/g, " ").toLowerCase();
  return !!n(d.client) && n(d.client) === n(name);
};
// the choice shows "name · phone" (two clients may share a name) and beside it the address / the card's first fields (family name...)
const clientOptVal = c => String(c.n || "").trim() + (c.ph ? " · " + c.ph : "");
const clientOptMore = c => [c.ad, ...(Array.isArray(c.f) ? c.f.slice(0, 3).map(x => x && x.v) : [])].filter(x => x && String(x).trim() !== String(c.n || "").trim() && x !== c.ph).join(" · ").slice(0, 80);
const clientOpts = () => `<datalist id="monCl">${clientList().slice(0, 4000).map(c => `<option value="${H.esc(clientOptVal(c))}">${H.esc(clientOptMore(c))}</option>`).join("")}</datalist>`;
// 👤 MAC addresses written in the clients' cards (any field): whose device a scanned MAC is
const MAC_IN_TEXT = /(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{4}\.){2}[0-9A-Fa-f]{4}|(?<![0-9A-Za-z])(?=[0-9]*[A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Za-z])/g;
let macIdx = null, macIdxOf = null;
function macOwner(mac) {
  const list = clientList(), k = String(mac || "").toUpperCase().replace(/[^0-9A-F]/g, "");
  if (k.length !== 12) return null;
  if (macIdxOf !== list) {
    macIdx = {}; macIdxOf = list;
    for (const c of list) {
      if (!String(c.n || "").trim()) continue;
      for (const t of [c.n, c.ad, c.k, ...(Array.isArray(c.f) ? c.f.map(x => x && x.v) : c.f && typeof c.f === "object" ? Object.values(c.f) : [])])
        for (const m of String(t == null ? "" : t).match(MAC_IN_TEXT) || []) { const mk = m.toUpperCase().replace(/[^0-9A-F]/g, ""); if (!macIdx[mk]) macIdx[mk] = c; }
    }
  }
  const c = macIdx[k];
  return c ? { name: String(c.n || "").trim(), phone: String(c.ph || ""), opt: clientOptVal(c), label: clientFull(c) } : null;
}
// the client's full name: the name column + the card's family-name field when the name column holds the first name only
function clientFull(c) {
  const n = String(c.n || "").trim();
  const fam = (Array.isArray(c.f) ? c.f : []).find(x => x && /משפחה|family|surname|last ?name/i.test(String(x.h || "")) && String(x.v || "").trim());
  const f = fam ? String(fam.v).trim() : "";
  return f && !n.includes(f) ? n + " " + f : n;
}
// the role in a device's name: "<client> - נתב"
const kindHe = k => k === "other" || !k ? "רכיב" : kindLabel(k).replace(/^\S+\s/, "");
/** The name a device of a known client gets: "<client> - <its role>" (a Switcher device: its name in the Switcher app). */
const ownerDev = h => { const o = ownerOf(h); return !o ? "" : o.dev || (o.label || o.name) + " - " + (h.switcher && h.switcher.name ? h.switcher.name : kindHe((h.ai && h.ai.kind) || h.kind)); };
/** What was typed / chosen in a client box -> { n: the client's name, ph: its phone when it was chosen from the list }. */
function clientPick(v) {
  const s = String(v || "").trim();
  const c = s && clientList().find(x => clientOptVal(x) === s);
  return c ? { n: String(c.n || "").trim(), ph: String(c.ph || ""), label: clientFull(c) } : { n: s, ph: "", label: s };
}
function clientPhoneOf(name, keep) {
  const n = String(name || "").trim(); if (!n) return "";
  const c = clientList().find(x => String(x.n || "").trim() === n);
  return c && c.ph ? String(c.ph) : keep && keep.client === n ? keep.clientPhone || "" : "";
}
let monFilter = "";   // "" = all, "-" = no client, else a client name
let monStF = "";      // "" = every state, else down / slow / up / off (the tiles above the list)
// 🖥️ the checking group shown ("" = all, "pc:<name>" = one agent PC, "cloud"; kept on this computer) and 🔎 a search: MAC / IP / name / client
let monSwF = "";   // the Forti chosen in the monitoring list ("" = all, "-" = devices not read from a Forti)
let monSiteF = (() => { try { return localStorage.getItem("monSiteF") || ""; } catch (e) { return ""; } })(), monFind = "";
/** The search: a full IP = that address only; otherwise any of name / client / MAC / IP / model contains it (MAC without separators, any case). */
/** The extra copies of a device followed by its MAC: same agent + same MAC more than once. The oldest copy is the one kept. */
export function monDupsOf(devs) {
  const first = {}, out = [];
  for (const d of [...devs].sort((a, b) => (a.created || 0) - (b.created || 0) || String(a.id).localeCompare(String(b.id)))) {
    const m = String(d.mac || "").toUpperCase().replace(/[^0-9A-F]/g, "");
    if (d.check !== "fdb" || m.length !== 12) continue;
    const k = (d.site || "") + "|" + m;
    if (first[k]) out.push(d); else first[k] = d;
  }
  return out;
}
const monDups = () => monDupsOf(monDevs);
export function monFindOk(d, q) {
  const t = String(q || "").trim(); if (!t) return true;
  // a whole address: the device's own (with or without a port written after it), or the Forti / switch its MAC is read from
  if (/^\d{1,3}(\.\d{1,3}){3}(:\d+)?$/.test(t)) { const ip = t.split(":")[0]; return [d.host, d.swHost, d.ip, d.ipNow].some(x => String(x || "").trim().split(":")[0] === ip); }
  const key = x => String(x || "").toLowerCase().replace(/[^0-9a-z\u0590-\u05ff]/g, ""), k = key(t);
  const nr = typeof netRecs !== "undefined" ? netRecs[String(d.mac || "").toUpperCase().replace(/[^0-9A-F]/g, "")] : null;
  const m = macQuery(t);   // a MAC or its last characters, also typed on a Hebrew keyboard
  return !!k && [d.name, d.client, d.mac, d.host, d.ipNow, d.model].concat(netNames(nr)).some(x => key(x).includes(k) || (m && key(x).includes(m))) || key(d.dname).includes(k) || key(d.dvendor).includes(k);
}
/** Every name a table record answers to: the owner in the router map, the owner in the network table (own2 - the map's owner is
 *  shown first and used to hide it from the search), every resident sharing the router, the house, the area and apartments. */
function netNames(r) { return !r ? [] : [r.owner, r.own2, r.house, r.share].concat(r.names || [], (r.units || []).map(u => u.name)); }
/** 🔎 22/12: a name that is in the tables (network table / router maps) but whose MAC is not monitored was simply "missing" from
 *  the search. It is listed under the devices, marked "not monitored" - a click opens its record. */
function monExtraPaint() {
  const box = document.getElementById("monExtra"); if (!box) return;
  const t = String(monFind || "").trim(), key = x => String(x || "").toLowerCase().replace(/[^0-9a-z\u0590-\u05ff]/g, ""), k = key(t);
  if (!k || /^\d{1,3}(\.\d{1,3}){3}$/.test(t) || typeof netRecs === "undefined") { box.innerHTML = ""; return; }
  const mk = x => String(x || "").toUpperCase().replace(/[^0-9A-F]/g, ""), have = new Set();
  monDevs.forEach(d => { const a = mk(d.mac); if (a) { have.add(a); if (macAlias[a]) have.add(mk(macAlias[a].to)); } });
  const m = macQuery(t);
  const hits = Object.entries(netRecs).filter(([id, r]) => !r.aliasOf && !have.has(id) && netNames(r).concat([id]).some(x => key(x).includes(k) || (m && key(x).includes(m)))).slice(0, 40);
  const adm = H.isAdmin();
  box.innerHTML = hits.length ? `<div class="sub" style="margin:12px 2px 4px"><b>📡 בטבלאות, לא בניטור (${hits.length})</b> – ה-MAC של הרשומות האלה לא נמצא ברשימת הניטור</div>` +
    (adm ? `<div class="row" style="gap:6px;flex-wrap:wrap;margin:4px 0"><button class="btn small ghost" id="nxAll">☑️ סמן הכול</button><button class="btn small" id="nxAdd">➕ הוסף את המסומנים לניטור</button></div>` : "") +
    hits.map(([id, r]) => `<div class="field" data-nx="${H.esc(id)}" style="cursor:pointer;padding:8px 12px;margin:4px 0">${adm ? `<input type="checkbox" class="nxOn" data-id="${H.esc(id)}" style="width:auto;margin-inline-end:8px">` : ""}📡 ${H.esc(netWho(r))}<div class="sub" style="direction:ltr;text-align:right">${H.esc(r.mac || macF(id))}</div></div>`).join("") : "";
  box.querySelectorAll("[data-nx]").forEach(b => b.onclick = () => netShow(netRecs[b.dataset.nx]));
  box.querySelectorAll(".nxOn").forEach(c => c.onclick = e => e.stopPropagation());
  const allB = document.getElementById("nxAll"), addB = document.getElementById("nxAdd");
  if (allB) allB.onclick = () => { const cs = [...box.querySelectorAll(".nxOn")], on = cs.some(c => !c.checked); cs.forEach(c => c.checked = on); };
  if (addB) addB.onclick = () => monAddByMac([...box.querySelectorAll(".nxOn")].filter(c => c.checked).map(c => c.dataset.id), addB);
}
/** ➕ 27/12: records of the tables whose MAC is not monitored (switches / routers that were replaced) go into the monitoring
 *  straight from the search - only the ones the user ticked (a search by a building's name also lists old routers that are
 *  gone: adding those would open a ticket for each). Each is watched by its MAC on the same Forti / switch and agent PC the
 *  other MAC-watched devices use (the one most of them use). Without any MAC-watched device there is nothing to copy the
 *  Forti from - the user is told. */
let nxAdding = false;
async function monAddByMac(ids, btn) {
  if (nxAdding) { H.toast("⏳ ההוספה כבר רצה"); return; }
  const mk = x => String(x || "").toUpperCase().replace(/[^0-9A-F]/g, "");
  const have = new Set(monDevs.map(d => mk(d.mac)).filter(Boolean));
  const todo = [...new Set(ids || [])].filter(id => netRecs[id] && !have.has(id));
  if (!todo.length) { H.toast(ids && ids.length ? "המסומנים כבר בניטור" : "לא סומנה אף רשומה"); return; }
  nxAdding = true; if (btn) btn.disabled = true;
  try {
    // 27/12 (2): a device that was investigated has an address and the agent PC that reached it - it is checked there, by
    // its address (ping + its web ports), and known by its MAC. Only a device nobody reached yet is looked for by its MAC
    // on the Forti / switch most MAC-watched devices use (a Forti read from outside does not list every device inside).
    const prof = {};
    for (const id of todo) { try { const x = await getDoc(doc(H.db, "orgs", H.org(), "devProfiles", id)); const p = x.exists() ? x.data() : null; if (p && p.ip && p.pc && /^\d{1,3}(\.\d{1,3}){3}$/.test(String(p.ip))) prof[id] = p; } catch (e) { /* no file for it */ } }
    const by = {}; monDevs.filter(d => d.check === "fdb" && d.swHost && d.site).forEach(d => { const k = d.site + "|" + d.swHost; (by[k] = by[k] || []).push(d); });
    const tpl = (Object.values(by).sort((a, b) => b.length - a.length)[0] || [])[0];
    const byIp = todo.filter(id => prof[id]), byMac = todo.filter(id => !prof[id]);
    if (byMac.length && !tpl) { H.toast(`ל-${byMac.length} מהמסומנים אין עדיין כתובת IP (לא תוחקרו) ואין מכשיר שמנוטר לפי MAC להעתיק ממנו – מתחקרים אותם קודם (🔬) או מוסיפים דרך 🔌`); if (!byIp.length) return; }
    const add = tpl ? todo : byIp;
    // 28/12: "why do I get no IP?" - the address the Forti / switch last reported for a MAC is shown next to it (when it has one),
    // and the box says why such a device is watched by its MAC: it was not investigated, so no agent PC is known to reach its address
    const seenIp = {};
    if (byMac.length) try { (await getDocs(collection(H.db, "orgs", H.org(), "monFdb"))).forEach(d => { for (const r of (d.data().rows || [])) if (r && r.mac && r.ip) seenIp[mk(r.mac)] = String(r.ip); }); } catch (e) { /* no reading yet */ }
    const list = add.slice(0, 6).map(id => "• " + (netWho(netRecs[id]) || macF(id)).slice(0, 50) + " – " + (prof[id] ? prof[id].ip + " (" + prof[id].pc + ")" : macF(id) + " (MAC)" + (seenIp[id] ? " · IP " + seenIp[id] : " · בלי IP"))).join("\n") + (add.length > 6 ? `\n… ועוד ${add.length - 6}` : "");
    if (!confirm(`${add.length === 1 ? "להוסיף מכשיר אחד לניטור?" : "להוסיף " + add.length + " מכשירים לניטור?"}\n${list}\n\n${byIp.length ? (byIp.length === 1 ? "אחד ייבדק" : byIp.length + " ייבדקו") + " לפי כתובת ה-IP, ממחשב הסוכן שתחקר אותם.\n" : ""}${tpl && byMac.length ? (byMac.length === 1 ? "אחד ייבדק" : byMac.length + " ייבדקו") + " לפי MAC, בטבלה של המתג " + tpl.swHost + " (לא תוחקרו, ולכן אין כתובת IP שמחשב סוכן יכול לבדוק – 🔬 תחקור נותן אותה).\n" : ""}\nניתוק יפתח קריאה והתראה אליך.`)) return;
    let n = 0;
    for (const id of add) {
      const mac = macF(id), name = netWho(netRecs[id]) || mac, t = Date.now(), p = prof[id];
      const base = { name, mac, client: "", clientPhone: "", tellClient: false, notify: "me", on: true, st: "unknown", since: t, at: 0, ms: 0, ticket: "", by: H.me().uid, created: t };
      if (p) {
        const ports = (Array.isArray(p.ports) ? p.ports : []).map(Number).filter(x => x === 80 || x === 443);
        await addDoc(monCol("monDevices"), { ...base, kind: typeof p.kind === "string" && p.kind && p.kind !== "other" ? p.kind : "router", host: String(p.ip), port: ports[0] || 0, ports, ping: true, slowMs: 0, site: "pc:" + p.pc, idBy: "mac" });
      } else {
        await addDoc(monCol("monDevices"), { ...base, kind: kindByName(name) || "router", host: tpl.swHost, check: "fdb", swHost: tpl.swHost, swComm: tpl.swComm || "", swPort: "", port: 0, ports: [], ping: false, vendor: "", model: "", site: tpl.site });
      }
      n++;
    }
    H.toast(`✅ ${n} נוספו לניטור`);
  } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
  finally { nxAdding = false; if (btn) btn.disabled = false; }
}
/** A MAC (or part of one) typed in a search -> its hex digits (lowercase), or null. Separators dropped; a Hebrew keyboard's
 *  letters on the hex keys count as those letters (ש=a נ=b ב=c ג=d ק=e כ=f). Mirrors MonLogic.macQuery on the phone. */
export function macQuery(q) {
  const heb = { "ש": "a", "נ": "b", "ב": "c", "ג": "d", "ק": "e", "כ": "f" };
  const t = [...String(q || "").trim().toLowerCase().replace(/[:\-. ]/g, "")].map(c => heb[c] || c).join("");
  if (t.length < 2 || t.length > 12 || /[^0-9a-f]/.test(t) || (!/\d/.test(t) && t.length < 4)) return null;
  return t;
}

const parsePorts = t => [...new Set(String(t || "").split(/[^0-9]+/).map(Number).filter(p => p > 0 && p < 65536))].slice(0, 12);
const PORT_NAMES = { 21: "FTP", 22: "SSH", 23: "Telnet", 53: "DNS", 80: "HTTP", 443: "HTTPS", 445: "SMB", 554: "RTSP", 3389: "RDP", 5000: "NAS", 5001: "NAS", 8000: "Hikvision",
  8080: "HTTP", 8291: "Winbox", 8443: "HTTPS", 9100: "מדפסת", 37777: "Dahua" };

// ---- 🔍 network scan: run here (button) or asked from the phone; the result is kept in the cloud (orgs/{org}/monScans/{pc})
let lastScan = null, scanProg = null;
/** What this PC scans: "" = its networks by their real masks; else ranges ("10.0.0.0/16, 10.0.1.1-10.0.3.254"). Kept on this PC. */
const SCAN_T = "onit-scan-targets";
const scanTargets = () => { try { return localStorage.getItem(SCAN_T) || ""; } catch (e) { return ""; } };
async function runScan(reqRef, targets) {
  if (!D.mon.scan) return null;
  scanProg = { stage: "ping", done: 0, total: 1, found: 0 };
  const r = await D.mon.scan({ targets: targets == null || targets === "" ? scanTargets() : String(targets) });
  scanProg = null;
  if (!r || r.error) { H.toast("🔍 " + ((r && r.error) || "הסריקה נכשלה")); return null; }
  const known = new Set(monDevs.filter(d => d.site === "pc:" + monPc).map(d => d.host));   // per checking PC: two sites may use the same addresses
  r.hosts.forEach(h => { h.known = known.has(h.ip); });
  lastScan = r;
  try { await setDoc(doc(H.db, "orgs", H.org(), "monScans", monPc), { ...r, by: (H.me() || {}).uid || "" }); } catch (e) { }
  if (reqRef) updateDoc(reqRef, { agentAt: Date.now(), agentBy: monPc }).catch(() => { });
  return r;
}

// 🔌 Follow devices by their MAC address on a managed switch (SNMP): the agent PC reads the switch's MAC table; the manager ticks
// the addresses of the clients (kibbutz members) and each becomes a monitored device that is "up" while the switch sees its MAC.
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
let fdbUn = null;
function fdbDialog() {
  monOpen = false;
  if (fdbUn) { fdbUn(); fdbUn = null; }
  const last = monDevs.find(d => d.check === "fdb") || {};
  const pcs = [...new Set([monPc, ...monAgents.map(a => a.id)])];
  const lastSsh = String(last.swComm || "").startsWith("ssh:");
  H.sheet("🔌 מעקב לפי MAC בסוויץ'", `${clientOpts()}
    <div class="field">מחשב הסוכן קורא מהסוויץ' / ה-Forti את כל כתובות ה-MAC שהוא רואה. מסמנים את הכתובות של הלקוחות, וכל אחת נכנסת לניטור:
      <b>מחוברת</b> כל עוד הסוויץ' רואה אותה, ו<b>לא מגיבה</b> כשהיא נעלמת מהטבלה (כמה דקות אחרי ניתוק) – בלי תלות בכתובת ה-IP.</div>
    <div class="row"><label>מחשב סוכן</label><select id="fdPc">${pcs.map(p => `<option ${p === monPc ? "selected" : ""}>${H.esc(p)}</option>`).join("")}</select></div>
    <div class="row"><label>איך לקרוא</label><select id="fdHow"><option value="ssh" ${lastSsh || !last.swComm ? "selected" : ""}>🔐 Forti – שם משתמש וסיסמה (כמו ממשק הניהול, או SSH)</option><option value="snmp" ${last.swComm && !lastSsh ? "selected" : ""}>SNMP v2c (community)</option></select></div>
    <div class="row"><label>כתובת ה-Forti / הסוויץ'</label><input id="fdHost" style="direction:ltr" placeholder="10.0.0.1:7443" value="${H.esc(last.swHost || "")}"></div>
    <div class="row" id="fdSnmp"><label>SNMP community</label><input id="fdComm" style="direction:ltr" autocomplete="off" placeholder="קריאה בלבד" value="${H.esc(lastSsh ? "" : last.swComm || "")}"></div>
    <div id="fdSsh"><div class="row"><label>משתמש</label><input id="fdUser" style="direction:ltr" autocomplete="off" placeholder="admin" value="${H.esc(lastSsh ? String(last.swComm).slice(4) : "")}"></div>
      <div class="row"><label>סיסמה</label><input id="fdPass" type="password" style="direction:ltr" autocomplete="new-password" placeholder="${lastSsh ? "נשמרה במחשב הסוכן – ריק = בלי שינוי" : ""}"></div>
      <div class="sub">כותבים את הכתובת כמו בדפדפן, עם הפורט של ממשק הניהול (למשל 10.0.0.1:7443): הסוכן נכנס כמו הדפדפן וקורא רק טבלאות (ARP, DHCP, MAC של FortiSwitch); אם אין ממשק ניהול – SSH. הסיסמה נשמרת <b>רק במחשב הסוכן</b>, מוצפנת ב-Windows; כשמגדירים מסוכן מרוחק היא עוברת דרך הענן פעם אחת ונמחקת ממנו מיד. כדאי משתמש קריאה בלבד (read-only admin) אם יש.</div></div>
    <div class="row"><button class="btn" id="fdRead">🔌 קרא את טבלת ה-MAC</button></div>
    <div id="fdSaved"></div><div id="fdOut"></div>`);
  // 🗑️ the Fortis this PC keeps a password for (each is asked about a device that is not found - a wrong one only costs time)
  const savedF = () => { if (!D.mon.fortis) return; D.mon.fortis().then(l => {
    const b = document.getElementById("fdSaved"); if (!b) return;
    b.innerHTML = l && l.length ? `<details class="mg"><summary style="padding:6px 0">🔐 ה-Forti השמורים במחשב הזה (${l.length})</summary>${l.map((f, i) => { const n = monDevs.filter(d => d.check === "fdb" && d.site === "pc:" + monPc && d.swHost === f.host && d.swComm === "ssh:" + f.user).length;
      return `<div class="row" style="align-items:center"><b dir="ltr">${H.esc(f.host)}</b> <span class="sub" dir="ltr">${H.esc(f.user)}</span> <span class="sub">${n ? `${n} מכשירים נבדקים דרכו` : "אין מכשירים שנבדקים דרכו"}</span>${H.isAdmin() ? `<button class="btn small ghost" data-fdel="${i}">🗑️ מחק</button>` : ""}</div>`; }).join("")}</details>` : "";
    b.querySelectorAll("[data-fdel]").forEach(q => q.onclick = async () => { const f = l[+q.dataset.fdel], n = monDevs.filter(d => d.check === "fdb" && d.site === "pc:" + monPc && d.swHost === f.host && d.swComm === "ssh:" + f.user).length;
      if (n) { H.toast(`${n} מכשירים נבדקים דרכו – קודם מעבירים אותם (סימון ← לחיצה ימנית ← העבר ל-Forti אחר)`); return; }
      if (!confirm(`למחוק מהמחשב הזה את המשתמש והסיסמה של ${f.host} (${f.user})?`)) return;
      await D.mon.fortiDel(f.host, f.user); H.toast("🗑️ נמחק"); savedF(); });
  }).catch(() => { }); };
  savedF();
  const $ = id => document.getElementById(id);
  const how = () => { const ssh = $("fdHow").value === "ssh"; $("fdSsh").style.display = ssh ? "" : "none"; $("fdSnmp").style.display = ssh ? "none" : ""; };
  $("fdHow").onchange = how; how();
  $("fdRead").onclick = async () => {
    const pc = $("fdPc").value, swHost = $("fdHost").value.trim(), ssh = $("fdHow").value === "ssh";
    const user = $("fdUser").value.trim(), pass = $("fdPass").value;
    const swComm = ssh ? (user ? "ssh:" + user : "") : $("fdComm").value.trim();
    if (!swHost || !swComm) { H.toast(ssh ? "כתובת ה-Forti ושם משתמש" : "כתובת הסוויץ' ו-community"); return; }
    // a web-admin port (https://x:7443) is not SSH: the agent uses SSH port 22 (or a port written as x:2222)

    $("fdOut").innerHTML = `<div class="field">⏳ קורא מ${ssh ? "ה-Forti" : "הסוויץ'"}…</div>`;
    const show = (rows, err) => fdbPick(pc, swHost, swComm, rows || [], err);
    if (pc === monPc && D.mon.fdb) {
      if (ssh && !(await sshOk())) { show([], "צריך לעדכן את On IT ל-Windows לגרסה 1.8.5 ומעלה"); return; }
      const r = await D.mon.fdb(swHost, swComm, ssh ? pass : ""); show(r.rows, r.err); return;
    }
    const ask = Date.now(), ref = doc(H.db, "orgs", H.org(), "monFdb", pc);
    try { await setDoc(ref, { swHost, swComm, ask, by: H.me().uid, ...(ssh && pass ? { sshPass: pass } : {}) }, { merge: true }); } catch (e) { H.toast("נכשל: " + (e.code || e.message)); return; }
    if (fdbUn) fdbUn();
    fdbUn = onSnapshot(ref, sn => { const v = sn.data(); if (v && v.at >= ask) { fdbUn(); fdbUn = null; show(v.rows, v.err); } });
    // no answer yet: say what the agent last reported (version / heartbeat) and keep waiting up to 3 minutes (an SSH read can take a minute)
    const agentNote = async () => { try { const a = (await getDoc(doc(H.db, "orgs", H.org(), "monAgents", pc))).data() || {};
      const ago = a.at ? Math.round((Date.now() - a.at) / 60000) : -1;
      return `סוכן ${H.esc(pc)}: גרסה ${H.esc(a.ver || "?")}${ago >= 0 ? ` · דיווח לפני ${ago} דק'` : " · לא דיווח מעולם"}`
        + (ssh && a.ver && a.ver.split(".").map(Number).reduce((t, x, i) => t || (x !== [1, 8, 5][i] ? (x < [1, 8, 5][i] ? -1 : 1) : 0), 0) < 0 ? ` – <b>צריך לעדכן ל-1.8.5 ומעלה</b> (ניטור ← הסוכן ← עדכון)` : "") + (ago > 5 ? ` – <b>On IT לא רץ שם כרגע</b>` : ""); } catch (e) { return ""; } };
    setTimeout(async () => { if (fdbUn && $("fdOut") && $("fdOut").textContent.includes("⏳")) $("fdOut").innerHTML = `<div class="field">⏳ עדיין מחכה לתשובה מ-${H.esc(pc)} (עד 3 דקות)…<br>${await agentNote()}</div>`; }, 45000);
    setTimeout(async () => { if (fdbUn && $("fdOut") && $("fdOut").textContent.includes("⏳")) { fdbUn(); fdbUn = null; $("fdOut").innerHTML = `<div class="field">המחשב ${H.esc(pc)} לא ענה תוך 3 דקות.<br>${await agentNote()}</div>`; } }, 180000);
  };
}
// 🔌🔌 Several Fortis / switches read from one agent: each read is kept (on this screen's computer, for a day) and the list
// shows them together, every row marked with the Forti it came from - a selector leaves only one of them.
// fdbMerge is pure: reads = { host: { swComm, rows, at } } -> rows tagged with _sw / _comm, the newest read first.
const FDB_KEEP = 24 * 3600000;
function fdbMerge(reads, now) {
  const out = [];
  for (const h of Object.keys(reads || {}).sort((a, b) => (reads[b].at || 0) - (reads[a].at || 0))) {
    const v = reads[h];
    if (!v || !Array.isArray(v.rows) || now - (v.at || 0) > FDB_KEEP) continue;
    for (const r of v.rows) out.push(Object.assign({}, r, { _sw: h, _comm: v.swComm }));
  }
  return out;
}
function fdbReads(pc, set) {
  const k = "onit-fdb-" + H.org() + "-" + pc;
  try {
    if (set) localStorage.setItem(k, JSON.stringify(set));
    return JSON.parse(localStorage.getItem(k) || "{}") || {};
  } catch (e) { console.warn("fdb reads", e); return set || {}; }
}
let fdbOnly = "";   // the Forti chosen in the selector ("" = all)
async function fdbPick(pc, swHost, swComm, rows, err, again) {
  const out = document.getElementById("fdOut"); if (!out) return;
  if (!err && rows.length && !again) {   // a fresh read: kept beside the other Fortis' reads; this one is shown first
    const all = fdbReads(pc), now = Date.now();
    for (const h of Object.keys(all)) if (now - (all[h].at || 0) > FDB_KEEP) delete all[h];
    all[swHost] = { swComm, rows: rows.map(r => { const x = Object.assign({}, r); delete x._sw; delete x._comm; return x; }), at: now };
    fdbReads(pc, all);
    rows = fdbMerge(all, now);
    if (fdbOnly && !all[fdbOnly]) fdbOnly = "";
  }
  if (err || !rows.length) {
    out.innerHTML = `<div class="field"><b style="color:#f55">הסוויץ' לא החזיר טבלת MAC</b>${err ? " (" + H.esc(err) + ")" : ""}.<br>${String(swComm).startsWith("ssh:")
      ? (/session-401/.test(err || "") ? "ה-Forti קיבל את הכניסה אבל דוחה את הקריאות – בודקים אצל מנהל ה-Forti: Trusted Hosts של המשתמש (כתובת מחשב הסוכן), אימות דו-שלבי ובאנר אחרי כניסה."
        : /המשתמש נעול/.test(err || "") ? "המשתמש נעול ב-Forti אחרי ניסיונות כניסה שגויים – מחכים לשחרור הנעילה ובודקים את הסיסמה לפני קריאה נוספת."
        : /דו-שלבי/.test(err || "") ? "למשתמש מוגדר אימות דו-שלבי – הסוכן לא יכול להיכנס איתו; צריך משתמש קריאה-בלבד בלי אימות דו-שלבי."
        : /no-macs: Forti/.test(err || "") ? "ה-Forti ענה, אבל בלי כתובות. לפי מה שכתוב ליד כל מקור: <b>403</b> – לפרופיל המשתמש חסרה הרשאת קריאה (Network / WiFi &amp; Switch); <b>404</b> – הקריאה לא קיימת בגרסת ה-Forti הזו; <b>0 רשומות</b> – הטבלה ריקה ב-VDOM של המשתמש (למשל ה-DHCP לא מנוהל ב-Forti)."
        : /ssh-auth|https-auth/.test(err || "") ? "שם המשתמש או הסיסמה של ה-Forti שגויים." : /no-pass/.test(err || "") ? "אין סיסמה שמורה במחשב הסוכן – מקלידים אותה שוב ולוחצים קרא."
        : /ECONNREFUSED|ETIMEDOUT|EHOSTUNREACH|Timed out/i.test(err || "") ? `ה-Forti לא מקבל SSH מהמחשב ${H.esc(pc)} – בודקים שהכתובת נכונה ושגישת SSH פתוחה בממשק שהסוכן מחובר אליו.`
        : /vdom/i.test(err || "") ? "ב-Forti מופעלים VDOM-ים – צריך משתמש של ה-VDOM (למשל root)." : "בודקים את הכתובת, המשתמש והסיסמה.")
      : `בודקים: SNMP v2c מופעל בסוויץ', ה-community נכון, ולמחשב ${H.esc(pc)} מותר לתשאל (UDP 161).`}${!D.mon.fdb && pc === monPc ? "<br>צריך On IT ל-Windows 1.7 ומעלה." : ""}</div>`;
    return;
  }
  const site = "pc:" + pc;
  const has = m => monDevs.find(d => d.check === "fdb" && d.site === site && macKey(d.mac) === macKey(m));
  const ignAll = await macIgnoreLoad(), ignN = rows.filter(r => ignAll[macK(r.mac)]).length;
  rows = rows.filter(r => !ignAll[macK(r.mac)]);   // 🚫 the ignored ones are not listed (undo: the MAC report's 🚫 list)
  rows = rows.map(r => r._sw ? r : Object.assign({}, r, { _sw: swHost, _comm: swComm }));
  const sws = [...new Set(rows.map(r => r._sw))], allRows = rows;
  if (fdbOnly && !sws.includes(fdbOnly)) fdbOnly = "";
  if (fdbOnly) rows = rows.filter(r => r._sw === fdbOnly);
  rows = [...rows].sort((a, b) => String(a._sw).localeCompare(String(b._sw)) || String(a.port).localeCompare(String(b.port), "en", { numeric: true }) || a.mac.localeCompare(b.mac));
  out.innerHTML = `<div class="field tx"><b>${rows.length} כתובות MAC</b> ${fdbOnly || sws.length === 1 ? "בסוויץ' " + H.esc(fdbOnly || sws[0]) : "מ-" + sws.length + " מקורות"}. מסמנים, ולכל אחת כותבים את הלקוח שלה.
      ${sws.length > 1 ? `<div class="row" style="margin-top:6px;flex-wrap:wrap;gap:6px"><button class="btn small ${fdbOnly ? "ghost" : ""}" data-sw="">🔌 הכול (${allRows.length})</button>${sws.map(h => `<button class="btn small ${fdbOnly === h ? "" : "ghost"}" data-sw="${H.esc(h)}" style="direction:ltr">${H.esc(h)} (${allRows.filter(r => r._sw === h).length})</button>`).join("")}
        <button class="btn small ghost" id="fdForget" title="מוחק מהרשימה את הקריאה של ה-Forti שנבחר">🗑 הסר מהרשימה</button></div>` : ""}
      <div class="row" style="margin-top:6px"><input id="fdFind" placeholder="🔎 סינון: MAC / שם / פורט / IP"></div>
      ${rows.some(r => !has(r.mac) && macOwner(r.mac)) ? `<div class="row"><button class="btn small ghost" id="fdOwn">👤 סמן את כל הכתובות שרשומות בכרטיסי הלקוחות (${rows.filter(r => !has(r.mac) && macOwner(r.mac)).length})</button></div>` : ""}
      <label>📲 הודעה בניתוק / בחזרה</label><select id="fdNt">${NOTIFY.map(x => `<option value="${x[0]}">${x[1]}</option>`).join("")}</select></div>
    <div style="max-height:46vh;overflow:auto"><table style="width:100%;border-collapse:collapse;font-size:13px">
    <tr><th></th><th>MAC · כתובת · שם המכשיר</th><th>פורט</th><th>לקוח</th><th>שם בניטור</th></tr>
    ${rows.map((r, i) => { const d = has(r.mac); return `<tr data-f="${i}" data-q="${H.esc((r.mac + " " + r.port + " " + (r.ip || "") + " " + (r.name || "") + " " + (r.vendor || "") + " " + (d ? d.client || "" : "")).toLowerCase())}" style="border-top:1px solid var(--line)">
      <td>${d ? "✅" : `<input type="checkbox" class="fdOn">`}</td>
      <td style="direction:ltr;text-align:right"><b>${H.esc(r.mac)}</b>${r.ip ? `<div class="sub">${H.esc(r.ip)}</div>` : ""}${r.name ? `<div>🏷️ ${H.esc(r.name)}</div>` : ""}${isRandomMac(macK(r.mac)) ? `<div class="sub" style="color:var(--orange)">📱 כתובת אקראית (טלפון / מכשיר אורח) – משתנה, לא מתאימה לניטור</div>` : ""}${r.lease ? `<div class="sub">⚪ רק ב-DHCP – לא מחובר כרגע</div>` : ""}${r.vendor || r.os ? `<div class="sub">${H.esc([r.vendor, r.os].filter(Boolean).join(" · "))}</div>` : ""}</td>
      <td style="direction:ltr;text-align:right">${H.esc(r.port)}${r.vlan ? `<div class="sub">VLAN ${r.vlan}</div>` : ""}${sws.length > 1 && !fdbOnly ? `<div class="sub">🔌 ${H.esc(r._sw)}</div>` : ""}</td>
      ${d ? `<td colspan="2" class="sub">בניטור · ${H.esc(d.name || "")}${d.client ? " · 👤 " + H.esc(d.client) : ""}</td>`
        : `<td><input class="fdClient" list="monCl" autocomplete="off" placeholder="חבר / לקוח" style="min-width:120px" value="${H.esc(macOwner(r.mac) ? macOwner(r.mac).opt : "")}">${macOwner(r.mac) ? `<div class="sub">🔗 ה-MAC רשום בכרטיס</div>` : ""}</td><td><input class="fdName" placeholder="${H.esc(r.name || "לקוח - נתב")}" style="min-width:90px"></td>`}</tr>`; }).join("")}
    </table></div>
    <div class="row"><button class="btn" id="fdAdd">➕ הוסף את המסומנים לניטור</button><button class="btn ghost" id="fdIgn">🚫 החרג את המסומנים</button></div>
    <div class="sub">🚫 מוחרגות לא יופיעו כאן ולא בדוח ה-MAC (לא "לא מזוהות" ולא "בטבלה ולא נראו"). ${ignN ? `${ignN} מוחרגות מוסתרות כרגע. ` : ""}ביטול: בדוח MAC ← 🚫 מוחרגות.</div>`;
  out.querySelectorAll("[data-sw]").forEach(b => b.onclick = () => { fdbOnly = b.dataset.sw; fdbPick(pc, swHost, swComm, allRows, "", true); });
  if (document.getElementById("fdForget")) document.getElementById("fdForget").onclick = () => {
    if (!fdbOnly) { H.toast("בוחרים קודם Forti אחד, ואז 🗑 מסיר אותו מהרשימה"); return; }
    const all = fdbReads(pc); delete all[fdbOnly]; fdbReads(pc, all);
    const gone = fdbOnly; fdbOnly = "";
    fdbPick(pc, swHost, swComm, allRows.filter(r => r._sw !== gone), "", true);
  };
  document.getElementById("fdFind").oninput = e => { const q = e.target.value.trim().toLowerCase(); out.querySelectorAll("tr[data-f]").forEach(tr => tr.style.display = !q || tr.dataset.q.includes(q) ? "" : "none"); };
  out.querySelectorAll(".fdClient, .fdName").forEach(x => x.addEventListener("input", () => { const on = x.closest("tr").querySelector(".fdOn"); if (on && x.value.trim()) on.checked = true; }));
  if (document.getElementById("fdOwn")) document.getElementById("fdOwn").onclick = () => out.querySelectorAll("tr[data-f]").forEach(tr => { const on = tr.querySelector(".fdOn"), c = tr.querySelector(".fdClient"); if (on && c && c.value.trim()) on.checked = true; });
  document.getElementById("fdIgn").onclick = async () => {
    const pick = [...out.querySelectorAll("tr[data-f]")].filter(tr => { const on = tr.querySelector(".fdOn"); return on && on.checked; }).map(tr => rows[+tr.dataset.f]);
    if (!pick.length) { H.toast("לא סומנה אף כתובת"); return; }
    const n = await macIgnoreSet(pick.map(r => ({ mac: r.mac, ip: r.ip, note: "🔌 " + r._sw + " · " + r.port })), true);
    H.toast(`🚫 ${n} כתובות הוחרגו`); fdbPick(pc, swHost, swComm, allRows, "", true);
  };
  let adding = false;
  document.getElementById("fdAdd").onclick = async () => {
    // one run at a time: a long list takes a while, and every extra click added the whole list again (the same MAC 6 times)
    if (adding) { H.toast("⏳ ההוספה כבר רצה – מחכים שתסתיים"); return; }
    adding = true;
    const btn = document.getElementById("fdAdd"); btn.disabled = true;
    const nt = document.getElementById("fdNt").value, tell = nt !== "me";
    const todo = [...out.querySelectorAll("tr[data-f]")].filter(tr => { const on = tr.querySelector(".fdOn"); return on && on.checked; });
    if (todo.length > 30 && !confirm(`להוסיף ${todo.length} מכשירים לניטור?\nכל אחד מהם ייבדק כל דקה, ומכשיר שיתנתק יפתח קריאה והתראה.`)) { adding = false; btn.disabled = false; return; }
    const done = new Set();   // a MAC is added once, also when the list shows it twice
    let n = 0, skip = 0;
    for (const tr of todo) {
      const r = rows[+tr.dataset.f], cp = clientPick(tr.querySelector(".fdClient").value), client = cp.n, t = Date.now();
      if (has(r.mac) || done.has(macKey(r.mac))) { skip++; continue; }
      done.add(macKey(r.mac));
      if (n % 10 === 0) btn.textContent = `⏳ מוסיף… ${n}/${todo.length}`;
      try {
        await addDoc(monCol("monDevices"), { name: tr.querySelector(".fdName").value.trim() || (client ? cp.label + " - " + (r.name || "נתב") : r.name || r.mac), kind: kindByName(r.name) || "router", host: r._sw, check: "fdb", mac: r.mac,
          swHost: r._sw, swComm: r._comm, swPort: r.port, port: 0, ports: [], ping: false, vendor: r.vendor || "", model: "", client, clientPhone: cp.ph || clientPhoneOf(client), tellClient: tell, notify: nt, site, on: true,
          st: "unknown", since: t, at: 0, ms: 0, ticket: "", by: H.me().uid, created: t });
        n++;
      } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
    }
    adding = false;
    if (n) { H.toast(`✅ ${n} כתובות MAC נוספו לניטור` + (skip ? ` · ${skip} כבר בניטור` : "")); monDialog(); }
    else { btn.disabled = false; btn.textContent = "➕ הוסף את המסומנים לניטור"; H.toast(skip ? "כל המסומנות כבר בניטור" : "לא סומנה אף כתובת"); }
  };
}

// ---- ❓ MAC delta: every MAC the monitoring saw (the agent PCs' scans, the switches' MAC tables) against what identifies it
// (the network table, a client's card, a monitored device, the scan's own identification). Mirrors MacDelta.kt in the app.
const isRandomMac = k => k.length === 12 && "26AE".includes(k[1]);
const prettyMac = k => k.length === 12 ? k.match(/../g).join(":") : k;
// ❔ why a network-table MAC was not seen (mirrors MacDelta.why in the app); the order = the ones that need action first
const WHY = { down: "🔴 לא עונה לפינג – כבוי / מנותק", switch: "🔴 לא בטבלת הסוויץ' – כנראה כבוי / מנותק", inscan: "🟠 בטווח הסריקה ולא ענה – כנראה כבוי",
  bad: "❌ MAC לא תקין בטבלה (טעות הקלדה?)", out: "🌐 מחוץ לרשת של הסוכן – לבדוק בפינג או לקרוא את ה-Forti", unk: "❔ אין IP ואין קריאת סוויץ' – אי אפשר לדעת מכאן",
  wait: "⚪ בניטור, עוד לא נבדק", up: "🟢 עונה לפינג – פעיל; רק ה-MAC שלו לא נראה (מאחורי נתב / ברשת אחרת)", near: "🔎 כנראה פעיל – נראתה כתובת אחרת של אותו נתב" };
const ipNum = ip => { const p = String(ip || "").trim().split("."); if (p.length !== 4 || p.some(x => !/^\d{1,3}$/.test(x) || +x > 255)) return null; return p.reduce((a, x) => a * 256 + +x, 0); };
function netRangeOf(t) {
  t = String(t || "").trim();
  if (t.includes("/")) { const a = ipNum(t.split("/")[0]), b = +t.split("/")[1]; if (a === null || !(b >= 0 && b <= 32)) return null; const size = 2 ** (32 - b), base = Math.floor(a / size) * size; return [base, base + size - 1]; }
  if (t.includes("-")) { const [x, y] = t.split("-"), a = ipNum(x); if (a === null) return null; const b = y.includes(".") ? ipNum(y) : /^\d{1,3}$/.test(y) ? Math.floor(a / 256) * 256 + +y : null; return b !== null && b >= a ? [a, b] : null; }
  const a = ipNum(t); return a === null ? null : [a, a];
}
// 🚫 MAC addresses to ignore (orgs/{org}/macIgnore/{MAC}, managers): left out of the switch read list and of the MAC report
// (not "unidentified", not "in the table and not seen"); undone from the report's 🚫 list. Mirrors the phone (MacDelta).
async function macIgnoreLoad() {
  const m = {};
  try { (await getDocs(collection(H.db, "orgs", H.org(), "macIgnore"))).forEach(d => { m[d.id] = d.data(); }); } catch (e) { }
  return m;
}
async function macIgnoreSet(list, on) {   // list: [{ mac, ip?, note? }]
  let n = 0;
  for (const x of list) {
    const k = macK(x.mac); if (k.length !== 12) continue;
    try { const ref = doc(H.db, "orgs", H.org(), "macIgnore", k);
      if (on) await setDoc(ref, { mac: prettyMac(k), ip: x.ip || "", note: x.note || "", by: H.me().uid, at: Date.now() }); else await deleteDoc(ref);
      n++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
  }
  return n;
}
async function macDeltaData(pc) {   // pc: one agent PC (its scan and its switch reads) / "" = all of them
  const seen = [], info = {}, scanNets = [];   // scanNets: the networks the scans covered ("175.16.0.0/22", ranges); info[pc] = { scanAt, scanN, scanMac, fdbAt, fdbN, swHost, fdbErr }
  const inf = id => info[id] || (info[id] = { scanAt: 0, scanN: 0, scanMac: 0, fdbAt: 0, fdbN: 0, swHost: "", fdbErr: "" });
  (await getDocs(collection(H.db, "orgs", H.org(), "monScans"))).forEach(d => {
    if (pc && d.id !== pc) return;
    const v = d.data();
    for (const n of v.nets || []) scanNets.push(String(n));
    const i = inf(d.id); i.scanAt = v.at || 0; i.scanN = (v.hosts || []).length; i.scanMac = (v.hosts || []).filter(h => h.mac).length;
    for (const h of v.hosts || []) {
      if (!h.mac) continue;
      const ow = h.owner || {}, ai = h.ai || {};
      seen.push({ mac: h.mac, ip: h.ip || "", name: h.name || "", vendor: h.vendor || "", ai: [ai.label, ai.model].filter(Boolean).join(" · "),
        where: "🔍 " + d.id, at: v.at || 0, owner: ow.dev || ow.name || (h.switcher && h.switcher.name) || "" });
    }
  });
  try {
    (await getDocs(collection(H.db, "orgs", H.org(), "monFdb"))).forEach(d => {
      if (pc && d.id !== pc) return;
      const v = d.data();
      const i = inf(d.id); i.fdbAt = v.at || 0; i.fdbN = (v.rows || []).length; i.swHost = v.swHost || ""; i.fdbErr = v.err || ""; i.fdbAsk = v.ask || 0;
      for (const r of v.rows || []) seen.push({ mac: r.mac, ip: r.ip || "", where: `🔌 ${v.swHost || d.id} · פורט ${r.port}${r.vlan && r.vlan !== "0" ? " · VLAN " + r.vlan : ""}`, at: v.at || 0, port: String(r.port || ""), portKey: r.port ? (v.swHost || d.id) + "|" + r.port : "" });
    });
  } catch (e) { }
  // 🩺📋 the devices behind a router / switch, from its last diagnosis (its device-list pages), up to 30 days old
  try {
    const last = {};
    (await getDocs(query(collection(H.db, "orgs", H.org(), "routerDiag"), where("at", ">", Date.now() - 30 * 86400000)))).forEach(d => {
      const v = d.data(), cl = ((v.data || {}).admin || {}).clients;
      if (!cl || !cl.length || (pc && v.pc !== pc)) return;
      const key = v.dev || v.host;
      if (!last[key] || (last[key].at || 0) < (v.at || 0)) last[key] = v;
    });
    for (const v of Object.values(last)) {
      const rk = macK(v.mac), rw = (rk.length === 12 && netRecs[rk] ? netWho(netRecs[rk]) : "") || v.client || "";
      for (const c of v.data.admin.clients) if (!c.self)
        seen.push({ mac: c.mac, ip: c.ip || "", name: c.name || "", where: `🩺 מאחורי ${v.name || v.host} (${v.host})${c.port ? " · פורט " + c.port : ""}`, at: v.at || 0, behind: rw });
    }
  } catch (e) { }
  // the devices in the monitoring of this agent are seen too (their last check)
  for (const d of monDevs) {
    if (!d.mac || (pc && d.site !== "pc:" + pc)) continue;
    seen.push({ mac: d.mac, ip: d.check === "fdb" ? "" : d.host || "", name: d.name || "", where: "🛰️ בניטור · " + String(d.site || "").replace(/^pc:/, ""), at: d.at || 0 });
  }
  if (pc) inf(pc);
  const by = new Map();
  const ign = await macIgnoreLoad();
  for (const x of seen) { const k = macK(x.mac); if (k.length !== 12 || k === "000000000000" || k === "FFFFFFFFFFFF" || ign[k]) continue; if (!by.has(k)) by.set(k, []); by.get(k).push(x); }
  const mon = {}; monDevs.forEach(d => { const k = macK(d.mac); if (k.length === 12 && !mon[k]) mon[k] = [d.name || d.host, d.client].filter(Boolean).join(" · "); });
  const uniq = a => [...new Set(a.filter(Boolean))];
  // 🔎 a MAC of the same router as a known one: a router owns a block of 8 addresses (same first 5 bytes, last byte but its low 3 bits);
  // the table holds the label's MAC (D-Link: …3 / …B, …2 / …A) and the switch sees another one of the block (WAN / LAN / Wi-Fi). Mirrors MacDelta.kt.
  const knownWho = kk => { const nr = netRecs[kk]; if (nr) return netWho(nr); const c = macOwner(kk); return c ? c.label || c.name : ""; };
  const nearOf = k => {
    const last = parseInt(k.slice(10), 16), hits = new Map();
    for (let x = last & 0xF8; x <= (last | 7); x++) { if (x === last) continue; const kk = k.slice(0, 10) + x.toString(16).toUpperCase().padStart(2, "0"); const w = knownWho(kk); if (w && !hits.has(w)) hits.set(w, kk); }
    return hits.size === 1 ? [...hits.entries()][0] : null;   // [who, the table's key]
  };
  const first = [...by.entries()].map(([k, xs]) => {
    const nr = netRecs[k], card = macOwner(k), scanOwner = (xs.find(x => x.owner) || {}).owner || "", behind = (xs.find(x => x.behind) || {}).behind || "";
    const ips = uniq(xs.map(x => x.ip));
    // 🔀 one MAC answering for many IP addresses = a router / firewall doing proxy-ARP (the devices are behind it), not a device
    const proxy = ips.length >= 4;
    const near = !proxy && !nr && !card ? nearOf(k) : null;
    const [how, who] = proxy ? ["שער / Proxy-ARP", "נתב / חומת אש – עונה בשם " + ips.length + " כתובות IP"] : nr ? [nr.aliasOf ? "כתובת נוספת של הנתב (אושרה)" : nr.share ? "מפת נתבים" : "טבלת רשת", netWho(nr)] : card ? ["כרטיס לקוח", card.label || card.name]
      : near ? ["MAC שכן", near[0]] : mon[k] ? ["בניטור", mon[k]] : scanOwner ? ["זיהוי בסריקה", scanOwner] : behind ? ["מאחורי נתב", "מכשיר ברשת של " + behind] : ["", ""];
    return { k, proxy, mac: prettyMac(k), ips, names: uniq(xs.map(x => x.name)), vendor: (xs.find(x => x.vendor) || {}).vendor || "",
      ai: (xs.find(x => x.ai) || {}).ai || "", wheres: uniq(xs.map(x => x.where)), port: (xs.find(x => x.port) || {}).port || "",
      ports: uniq(xs.map(x => x.portKey)), nearKey: near ? near[1] : "", nearMac: near ? prettyMac(near[1]) : "",
      at: Math.max(...xs.map(x => x.at || 0)), how, who, random: isRandomMac(k) };
  });
  // 🔌 by the switch port: the owners (network table / card / same router) seen on each port; 1–4 owners = that member / a shared
  // switch; more = an uplink, which says nothing. Every informative port of a MAC must say the same.
  const portOwners = {};
  for (const r of first) if (["טבלת רשת", "מפת נתבים", "כרטיס לקוח", "MAC שכן"].includes(r.how)) for (const p of r.ports) (portOwners[p] = portOwners[p] || new Set()).add(r.who);
  for (const r of first) {
    if (r.how || !r.ports.length) continue;
    const says = r.ports.map(p => [p, portOwners[p] ? [...portOwners[p]] : []]).filter(([, o]) => o.length >= 1 && o.length <= 4);
    if (!says.length || new Set(says.map(([, o]) => o.join("\u0001"))).size !== 1) continue;
    const [p, o] = says[0];
    r.how = "לפי פורט"; r.who = (o.length === 1 ? o[0] : "אחד מ: " + o.join(" / ")) + ` (פורט ${p.split("|").pop()})`;
  }
  const rows = first.sort((a, b) => (a.random - b.random) || String(a.port).localeCompare(String(b.port), "en", { numeric: true }) || a.k.localeCompare(b.k));
  // seen = seen itself, or another MAC of its router (its block of 8) was seen and matched to it
  const seenK = new Set([...rows.map(r => r.k), ...rows.map(r => r.nearKey).filter(Boolean), ...rows.map(r => netRecs[r.k] && netRecs[r.k].aliasOf).filter(Boolean)]);
  // a seen MAC that differs only in the last byte (±1..±3): a router's label MAC vs the one it answers with (WAN / LAN / Wi-Fi)
  const nearHint = k => rows.filter(r => r.k.slice(0, 10) === k.slice(0, 10) && r.k !== k && Math.abs(parseInt(r.k.slice(10), 16) - parseInt(k.slice(10), 16)) <= 3)
    .map(r => ` · 🔎 נראתה כתובת קרובה ${r.mac}${r.ips[0] ? " (" + r.ips[0] + ")" : ""} – כנראה ממשק אחר של אותו נתב`).join("");
  // an IP written in the record (e.g. horizen's "חוקית" column = a static / public WAN address) - for a ping check of a router the scan cannot see
  const recIp = r => { for (const x of [r.ip, ...(Array.isArray(r.f) ? r.f.map(y => y && y.v) : [])]) { const m = String(x == null ? "" : x).match(/\b(?:\d{1,3}\.){3}\d{1,3}\b/); if (m) return m[0]; } return ""; };
  // ❔ why each was not seen: another MAC of its router seen / its ping check / the switch read / inside or outside the scanned networks
  const nets = scanNets.map(netRangeOf).filter(Boolean);
  const fdbRead = Object.values(info).some(i => i.fdbAt > 0 && !i.fdbErr && i.fdbN > 0);
  const seenKeys = rows.map(r => r.k);
  const nearKeyOf = k => { if (k.length !== 12) return ""; const l = parseInt(k.slice(10), 16);
    return seenKeys.filter(s => s !== k && s.slice(0, 10) === k.slice(0, 10)).map(s => [s, Math.abs(parseInt(s.slice(10), 16) - l)]).filter(x => x[1] <= 8).sort((a, b) => a[1] - b[1]).map(x => x[0])[0] || ""; };
  const whyOf = (k, ip) => {
    if (k.length !== 12) return "bad";
    if (nearKeyOf(k)) return "near";
    const dev = monDevs.find(d => d.check !== "fdb" && (macK(d.mac) === k || (ip && String(d.host || "").trim() === ip)) && (!pc || d.site === "pc:" + pc));
    if (dev) return dev.st === "up" || dev.st === "slow" ? "up" : dev.st === "down" ? "down" : "wait";
    if (fdbRead) return "switch";
    const n = ipNum(ip);
    if (n !== null && nets.length) return nets.some(([a, b]) => n >= a && n <= b) ? "inscan" : "out";
    return "unk";
  };
  const unseen = Object.entries(netRecs).filter(([k, r]) => (k.length === 12 || (r && r.mac)) && !seenK.has(k) && !r.aliasOf && !ign[k]).map(([k, r]) => {
    const ip = recIp(r);
    return { k, mac: k.length === 12 ? prettyMac(k) : String(r.mac || k), who: netWho(r) + nearHint(k), owner: r.owner || "", ip, why: whyOf(k, ip), nearK: nearKeyOf(k) };
  }).sort((a, b) => a.who.localeCompare(b.who, "he"));
  return { rows, unseen, info, ign };
}
// 💾 the report as a table in an Access file: built on the first time, then rows updated by MAC (columns you added in Access stay)
const MAC_COLS = [["MAC", "TEXT(17)"], ["IP", "TEXT(100)"], ["שם_ברשת", "TEXT(255)"], ["יצרן", "TEXT(255)"], ["זיהוי_AI", "TEXT(255)"], ["איפה_נראה", "LONGTEXT"],
  ["נראה_לאחרונה", "DATETIME"], ["MAC_אקראי", "YESNO"], ["מזוהה", "YESNO"], ["של_מי", "TEXT(255)"], ["מקור_זיהוי", "TEXT(50)"], ["בדוח_האחרון", "YESNO"], ["עודכן", "DATETIME"]];
const isoLocal = t => { if (!t) return ""; const d = new Date(t - new Date(t).getTimezoneOffset() * 60000); return d.toISOString().slice(0, 19); };
function macToAccess(list, tab) {
  if (!D.access) { H.sheet("💾 לטבלה ב-Access", `<div class="field">צריך לעדכן את On IT ל-Windows לגרסה 1.7.5 ומעלה (הכתיבה ל-Access נעשית במחשב).</div><div class="row"><button class="btn ghost" id="maBack">← חזרה</button></div>`); document.getElementById("maBack").onclick = () => macDeltaDialog(); return; }
  if (!list.length) { H.toast("אין שורות לכתוב"); return; }
  let last = {}; try { last = JSON.parse(localStorage.getItem("macAcc") || "{}"); } catch (e) { }
  const defTable = ["MAC_לא_מזוהים", "MAC_מזוהים", "MAC_בטבלה_ולא_נראו"][tab] || "MAC_לא_מזוהים";
  const lastTable = (last.tables || {})[tab] || (tab === 0 ? last.table : "") || defTable;
  const box = document.createElement("div");
  box.style.cssText = "position:fixed;inset:0;z-index:9998;background:rgba(0,0,0,.5);display:flex;align-items:center;justify-content:center";
  box.innerHTML = `<div style="background:var(--surface2,#262b30);border:1px solid var(--line,#444);border-radius:12px;padding:16px 18px;min-width:420px;max-width:600px;direction:rtl">
    <b style="font-size:17px">💾 ${list.length} שורות לטבלה ב-Access</b>
    <div class="row" style="margin-top:10px"><label>קובץ</label><select id="maF"><option value="agent">קובץ הלקוחות של הסוכן</option>${last.file && last.file !== "agent" ? `<option value="${H.esc(last.file)}" selected>${H.esc(last.file)}</option>` : ""}<option value="?">📂 בחר קובץ אחר…</option></select></div>
    <div class="row"><label>שם הטבלה</label><input id="maT" value="${H.esc(lastTable)}" style="min-width:220px"></div>
    <div class="row"><label style="display:flex;gap:6px;align-items:center"><input type="radio" name="maM" value="update" ${last.mode !== "replace" ? "checked" : ""}> עדכון לפי MAC – שומר עמודות ושורות שהוספת ב-Access (שורה שלא בדוח הנוכחי מסומנת "בדוח_האחרון = לא")</label></div>
    <div class="row"><label style="display:flex;gap:6px;align-items:center"><input type="radio" name="maM" value="replace" ${last.mode === "replace" ? "checked" : ""}> החלפה – מוחק את כל השורות בטבלה וכותב את הדוח מחדש</label></div>
    <div class="sub">בפעם הראשונה הטבלה נבנית לבד: MAC (מפתח ראשי), IP, שם ברשת, יצרן, זיהוי AI, איפה נראה, נראה לאחרונה, MAC אקראי, מזוהה, של מי, מקור זיהוי, בדוח האחרון, עודכן. עמודה שחסרה בטבלה קיימת – נוספת.</div>
    <div class="row" style="margin-top:10px"><button class="btn" id="maGo">💾 כתוב</button><button class="btn ghost" id="maX">ביטול</button></div><div id="maOut"></div></div>`;
  document.body.appendChild(box);
  const $ = id => document.getElementById(id), close = () => box.remove();
  $("maX").onclick = close;
  // show the agent's file path in the choice (so it is clear which file is written)
  if (D.access.agentFile) D.access.agentFile().then(f => { const o = $("maF") && $("maF").querySelector('option[value="agent"]'); if (o && f) o.textContent = "קובץ הלקוחות של הסוכן – " + f; }).catch(() => { });
  $("maF").onchange = async () => { if ($("maF").value !== "?") return; const f = await D.access.choose(); if (!f) { $("maF").value = "agent"; return; }
    const o = document.createElement("option"); o.value = f; o.textContent = f; $("maF").insertBefore(o, $("maF").lastElementChild); $("maF").value = f; };
  $("maGo").onclick = async () => {
    const file = $("maF").value, table = $("maT").value.trim().replace(/[\[\]!.`]/g, "_"), mode = (document.querySelector("[name=maM]:checked") || {}).value || "update";
    if (!table || file === "?") { H.toast("בחר קובץ ושם טבלה"); return; }
    if (mode === "replace" && !confirm(`למחוק את כל השורות בטבלה "${table}" ולכתוב את הדוח מחדש?`)) return;
    $("maGo").disabled = true; $("maOut").innerHTML = `<div class="field">⏳ כותב ל-Access…</div>`;
    const now = isoLocal(Date.now());
    const rows = list.map(r => [r.mac, r.ips.join(", "), r.names.join(", "), r.vendor, r.ai, tab === 2 ? "לא נראה בסריקה / בסוויץ'" : r.wheres.join(" | "), isoLocal(r.at), !!r.random, !!r.how, r.who, r.how, tab !== 2, now]);
    const res = await D.access.write({ file, table, key: "MAC", flag: "בדוח_האחרון", mode, cols: MAC_COLS.map(([n, t]) => ({ n, t })), rows });
    $("maGo").disabled = false;
    if (res && res.ok) {
      try { localStorage.setItem("macAcc", JSON.stringify({ file, table, mode, tables: { ...(last.tables || {}), [tab]: table } })); } catch (e) { }
      const chk = res.verified === undefined ? "" : res.verified ? `<br>✔️ נבדק: הטבלה <b>${H.esc(table)}</b> נמצאת בקובץ.`
        : `<br><b style="color:#f80">⚠️ הטבלה לא נמצאה בקריאה חוזרת של הקובץ.</b> טבלאות בקובץ: ${H.esc((res.tables || []).join(", ") || "—")}`;
      $("maOut").innerHTML = `<div class="field">✅ ${res.created ? "הטבלה נבנתה ו" : ""}נכתבו ${res.inserted} שורות חדשות${res.updated ? ` ועודכנו ${res.updated}` : ""}.${chk}
        <br>📁 הקובץ: <b style="direction:ltr;unicode-bidi:embed">${H.esc(res.file)}</b><br>📋 הטבלה: <b>${H.esc(table)}</b>
        <br><span class="sub">ב-Access: חלונית הניווט ← טבלאות. אם Access היה פתוח על הקובץ – סגור ופתח אותו מחדש.</span>
        ${D.access.open ? `<div class="row"><button class="btn" id="maOpen">📂 פתח את הקובץ הזה ב-Access</button></div>` : ""}</div>`;
      if ($("maOpen")) $("maOpen").onclick = async () => { const e2 = await D.access.open(res.file); if (e2) H.toast("לא נפתח: " + e2); };
    } else {
      const e = res && res.error;
      $("maOut").innerHTML = `<div class="field"><b style="color:#f55">הכתיבה נכשלה</b><br>${e === "noprov" ? "לא נמצא מנוע Access במחשב (ACE). מתקינים את \"Microsoft Access Database Engine 2016 Redistributable\" מאתר Microsoft – באותה סיביות (32 / 64) של ה-Office."
        : e === "nofile" ? "הקובץ לא נמצא – בחר קובץ .accdb / .mdb." : e === "locked" ? "הקובץ נעול – סגור את הטבלה ב-Access (או את Access) ונסה שוב." : H.esc(e || "?")}</div>`;
    }
  };
}
let macDeltaPc = null;
async function macDeltaDialog(pcPick) {
  monOpen = false;
  netListen();
  // which agent: the one chosen now / last time / the monitoring's site filter ("pc:<name>"); "" = all the agents
  if (pcPick !== undefined) macDeltaPc = pcPick;
  if (macDeltaPc === null) macDeltaPc = monSiteF && monSiteF.startsWith("pc:") ? monSiteF.slice(3) : "";
  const pc = macDeltaPc;
  H.sheet("❓ MAC לא מזוהים מול הסריקה", `<div class="field">⏳ אוסף את הסריקות ואת טבלאות ה-MAC מהסוויצ'ים${pc ? " של " + H.esc(pc) : ""}…</div>`);
  let data;
  try { data = await macDeltaData(pc); } catch (e) { H.sheet("❓ MAC לא מזוהים", `<div class="field">נכשל: ${H.esc(e.code || e.message)}</div>`); return; }
  const { rows, unseen, info } = data, ign = data.ign || {}, un = rows.filter(r => !r.how), idd = rows.filter(r => r.how);
  const ago = t => !t ? "" : (Date.now() - t < 36e5 ? Math.max(1, Math.round((Date.now() - t) / 6e4)) + " דק' " : Date.now() - t < 864e5 ? Math.round((Date.now() - t) / 36e5) + " שע' " : Math.round((Date.now() - t) / 864e5) + " ימים ") + "לפני";
  const infoHtml = Object.entries(info).sort((a, b) => a[0].localeCompare(b[0])).map(([id, i]) => `<div class="row" style="align-items:center;gap:8px;flex-wrap:wrap">
      <b>🖥️ ${H.esc(id)}</b>
      <span class="sub">🔍 סריקה: ${i.scanAt ? `${ago(i.scanAt)} · ${i.scanN} מכשירים, ${i.scanMac} עם MAC` : "<b style='color:#f80'>אין סריקה</b>"}</span>
      <span class="sub">🔌 סוויץ': ${i.fdbAt ? `${H.esc(i.swHost)} · ${ago(i.fdbAt)} · ${i.fdbN} כתובות${i.fdbErr ? " · ⚠️ " + H.esc(i.fdbErr) : ""}` : i.swHost ? "עוד לא נקרא" : "<b style='color:#f80'>לא הוגדר</b>"}</span>
      <button class="btn small ghost" data-scan="${H.esc(id)}">🔍 סרוק עכשיו</button>
      <button class="btn small ghost" data-fdb="${H.esc(id)}">🔌 קרא את הסוויץ'</button></div>`).join("");
  let tab = 0, sel = new Set(), last = null, whyF = "", rndOff = true;
  const fmt = t => t ? new Date(t).toLocaleString("he-IL", { day: "numeric", month: "numeric", hour: "2-digit", minute: "2-digit" }) : "";
  const draw = () => {
    const q = (document.getElementById("mdQ") || {}).value || "", ql = q.trim().toLowerCase(), noRnd = document.getElementById("mdRnd") ? document.getElementById("mdRnd").checked : rndOff;   // 🎲 hidden by default
    rndOff = noRnd;
    // 28/12 "the search field does not work": it looked only in the open tab (a MAC that IS identified, or is in the network table
    // and was not seen, gave an empty list), needed 4 characters of a MAC, and a Hebrew keyboard's letters on the hex keys found nothing.
    // Now: part of a MAC from 2 characters (also typed on a Hebrew keyboard), every text column, all three tabs - with where it was found.
    const mq = macQuery(q), qk = mq ? mq.toUpperCase() : "";
    const inTxt = a => a.some(x => String(x || "").toLowerCase().includes(ql));
    const hitR = r => (!noRnd || !r.random) && (!ql || (qk && r.k.includes(qk)) || inTxt([r.mac, r.vendor, r.ai, r.who, r.how, ...r.ips, ...r.names, ...r.wheres]));
    const hitU = u => !ql || (qk && u.k.includes(qk)) || inTxt([u.mac, u.who, u.owner, u.ip]);
    const list = (tab === 0 ? un : idd).filter(hitR);
    const found = ql ? [un.filter(hitR).length, idd.filter(hitR).length, unseen.filter(hitU).length] : null;
    const TABS = ["❓ לא מזוהים", "✅ מזוהים", "📡 בטבלה ולא נראו"];
    H.sheet("❓ MAC לא מזוהים מול הסריקה", `
      <div class="row"><label>🖥️ סוכן</label><select id="mdPc"><option value="">כל הסוכנים</option>${[...new Set([monPc, ...monAgents.map(a => a.id)].filter(Boolean))].map(id => `<option value="${H.esc(id)}" ${id === pc ? "selected" : ""}>${H.esc(id)}${id === monPc ? " (המחשב הזה)" : ""}</option>`).join("")}</select>
        <span class="sub">הסריקה וטבלאות הסוויץ' של הסוכן הזה בלבד</span></div>
      <div class="field">${infoHtml || `<span class="sub">אין עדיין נתונים מאף סוכן.</span>`}<div class="sub">הדוח נבנה מהסריקה האחרונה ומהקריאה האחרונה של הסוויץ' של כל סוכן, ומהמכשירים שבניטור. ברשת מרוחקת עם סוויץ' מנוהל – טבלת ה-MAC מהסוויץ' היא העיקר (ה-ARP רואה רק את הרשת המקומית של הסוכן).</div></div>
      ${rows.some(r => r.proxy) ? `<div class="field tx" style="border-right:4px solid #f80">🔀 <b dir="ltr" style="unicode-bidi:isolate">${rows.filter(r => r.proxy).map(r => r.mac).join(", ")}</b> עונה בשם ${Math.max(...rows.filter(r => r.proxy).map(r => r.ips.length))} כתובות IP – זה נתב / חומת אש (Proxy ARP), לא מכשיר. מאחוריו הסריקה (ARP) לא רואה את ה-MAC של המכשירים; כדי לראות אותם צריך את טבלת ה-MAC מהסוויץ' (🔌 קרא את הסוויץ') – או סוכן שמחובר ישירות לאותה רשת (באותו VLAN).</div>` : ""}
      <div class="field tx"><b>נראו ${rows.length} כתובות MAC</b> ${pc ? "אצל " + H.esc(pc) : "בכל הסוכנים"} (סריקות וסוויצ'ים) · ✅ ${idd.length} מזוהות · <b style="color:#f80">❓ ${un.filter(r => !r.random).length} לא מזוהות</b>${un.some(r => r.random) ? ` · 🎲 ${un.filter(r => r.random).length} אקראיות (טלפונים / ניידים)` : ""}${unseen.length ? ` · 📡 ${unseen.length} בטבלת הרשת ולא נראו` : ""}
        ${rows.some(r => r.how === "MAC שכן" || r.how === "לפי פורט") ? `<br>🧩 שויכו אוטומטית: 🔎 ${rows.filter(r => r.how === "MAC שכן").length} לפי MAC של אותו נתב (בלוק של 8 כתובות) · 🔌 ${rows.filter(r => r.how === "לפי פורט").length} לפי הפורט בסוויץ'` : ""}
        ${!rows.length ? `<br>אין עדיין סריקה עם כתובות MAC: 🔍 סרוק את הרשת, או 🔌 MAC בסוויץ'.` : ""}</div>
      <div class="row"><button class="btn ${tab === 0 ? "" : "ghost"}" data-tab="0">❓ לא מזוהים (${noRnd ? un.filter(r => !r.random).length : un.length})</button><button class="btn ${tab === 1 ? "" : "ghost"}" data-tab="1">✅ מזוהים (${idd.length})</button><button class="btn ${tab === 2 ? "" : "ghost"}" data-tab="2">📡 בטבלה ולא נראו (${unseen.length})</button>
        <button class="btn ghost" id="mdCsv">📤 ייצוא ל-Excel (CSV)</button><button class="btn ghost" id="mdAcc">💾 לטבלה ב-Access</button><button class="btn ghost" id="mdIgn">🚫 מוחרגות (${Object.keys(ign).length})</button><button class="btn ghost" id="mdBack">← חזרה לניטור</button></div>
      <div class="row" style="align-items:center"><input id="mdQ" value="${H.esc(q)}" placeholder="🔎 MAC / IP / יצרן / פורט / שם – מחפש בכל הלשוניות" style="min-width:260px" autocomplete="off">
        ${found ? `<span class="sub" style="font-size:14px">${found.some(n => n) ? "נמצא: " + found.map((n, i) => n ? `<span data-tab="${i}" style="cursor:pointer;text-decoration:underline;${i === tab ? "font-weight:bold;color:var(--text)" : "color:var(--mint)"}">${TABS[i]} (${n})</span>` : "").filter(Boolean).join(" · ") : "לא נמצא באף לשונית – לא נראה בסריקות / בסוויץ' ולא רשום בטבלת הרשת"}</span>` : ""}</div>
      ${tab < 2 ? `<div class="row"><label style="display:flex;gap:6px;align-items:center"><input type="checkbox" id="mdRnd" ${noRnd ? "checked" : ""}> בלי MAC אקראי (טלפונים) – ${(tab === 0 ? un : idd).filter(r => r.random).length}</label>
        <span class="sub">לחיצה – בחירה (Ctrl / Shift לכמה), לחיצה ימנית – פעולות</span></div>
      <div style="max-height:58vh;overflow:auto"><table id="mdT" style="width:100%;border-collapse:collapse;font-size:13px;user-select:none">
        <tr style="position:sticky;top:0;background:var(--surface2,#262b30)"><th>#</th><th>MAC</th><th>IP</th><th>שם ברשת</th><th>יצרן</th><th>זיהוי AI</th><th>איפה נראה</th><th>נראה</th>${tab === 1 ? "<th>של מי</th><th>מקור</th>" : ""}</tr>
        ${list.map((r, i) => `<tr data-k="${r.k}" style="border-top:1px solid var(--line);cursor:default${sel.has(r.k) ? ";background:rgba(46,158,116,.25)" : ""}">
          <td class="sub">${i + 1}</td><td style="direction:ltr;text-align:right;white-space:nowrap"><b>${r.mac}</b>${r.random ? ` <span title="MAC אקראי – טלפון / נייד ב-Wi-Fi, משתנה">🎲</span>` : ""}</td>
          <td style="direction:ltr;text-align:right">${H.esc(r.ips.slice(0, 3).join(", "))}${r.ips.length > 3 ? ` <span class="sub">… +${r.ips.length - 3}</span>` : ""}${r.proxy ? `<div class="sub" style="direction:rtl">🔀 שער / חומת אש – לא מכשיר</div>` : ""}</td><td>${H.esc(r.names.join(", "))}</td><td>${H.esc(r.vendor)}</td><td>${H.esc(r.ai)}</td>
          <td class="sub">${H.esc(r.wheres.join(" | "))}</td><td class="sub" style="white-space:nowrap">${fmt(r.at)}</td>
          ${tab === 1 ? `<td><b>${H.esc(r.who)}</b></td><td class="sub">${r.how}${macAlias[r.k] ? ` <button class="btn small ghost" data-unalias="${r.k}" title="בטל את השיוך">✖</button>` : ""}${r.nearMac ? ` · <span style="direction:ltr;unicode-bidi:embed">${r.nearMac}</span>` : ""}</td>` : ""}</tr>`).join("")}
        ${!list.length ? `<tr><td colspan="10" class="sub" style="padding:14px;text-align:center">${ql ? "אין תוצאות בלשונית הזו" + (found && found.some(n => n) ? " – ראה למעלה איפה נמצא" : "") : "אין כתובות להצגה"}</td></tr>` : ""}
      </table></div>`
      : `<div class="field tx">📡 <b>בדיקת פינג לנתבים שהסריקה לא רואה:</b> נתב עם כתובת מחוץ לרשת של הסוכן (למשל כתובת ציבורית סטטית) לא יופיע בסריקה אף פעם. מסמנים ✔, ממלאים IP (מה שכתוב ברשומה כבר ממולא) ולוחצים "➕ לניטור בפינג" – בדיקת פינג בלבד מהסוכן${pc ? " " + H.esc(pc) : ""}, בלי פורטים ובלי סריקה; ההודעות רק אליך.</div>
      <div class="row"><button class="btn" id="mdPing">➕ לניטור בפינג (<span id="mdPn">0</span>)</button><button class="btn ghost small" id="mdPAll">☑️ סמן את כל מי שיש לו IP (${unseen.filter(u => u.ip).length})</button></div>
      <details><summary class="sub">📋 הדבקת רשימה (שורה לכל נתב: MAC ו-IP)</summary><textarea id="mdPaste" rows="5" style="width:100%;direction:ltr" placeholder="BC:0F:9A:DD:4E:C3 31.154.172.10"></textarea>
        <div class="row"><button class="btn small" id="mdPasteGo">📋 מלא וסמן</button></div></details>
      <div class="field"><b>❔ למה לא נראו</b> <span class="sub">(לחיצה מסננת; שוב – מבטלת)</span>${Object.keys(WHY).map(w => [w, unseen.filter(u => u.why === w).length]).filter(([, n]) => n)
        .map(([w, n]) => `<div data-why="${w}" style="cursor:pointer;padding:3px 0;${whyF === w ? "font-weight:bold" : ""}">${whyF === w ? "▶ " : ""}${WHY[w]} – ${n}</div>`).join("")}</div>
      <div style="max-height:56vh;overflow:auto"><table style="width:100%;border-collapse:collapse;font-size:13px">${unseen.filter(u => (!whyF || u.why === whyF) && hitU(u)).map(u => { const on = monDevs.some(d => d.site === "pc:" + pc && macK(d.mac) === u.k && d.check !== "fdb");
        return `<tr style="border-top:2px solid var(--line,#555);vertical-align:top"><td style="padding:10px 4px">${on ? "🛰️" : `<input type="checkbox" class="mdPk" data-k="${u.k}">`}</td><td style="direction:ltr;text-align:right;padding:10px 6px;font-family:Consolas,monospace;white-space:nowrap"><b>${u.mac}</b></td><td style="padding:10px 6px"><b>👤 ${H.esc(u.owner || u.who.split(" · 🔎")[0])}</b>${u.owner && u.who.split(" · 🔎")[0] !== u.owner ? `<div class="sub">${H.esc(u.who.split(" · 🔎")[0])}</div>` : ""}${u.ip ? `<div class="sub" style="direction:ltr;text-align:right">${H.esc(u.ip)}</div>` : ""}<div style="margin-top:3px">${WHY[u.why] || ""}</div>${u.why === "near" && u.nearK ? `${(r => `<div style="margin-top:6px;padding:6px 8px;border:1px solid var(--mint,#3ddc97);border-radius:8px"><div>🔎 נראתה: <b style="direction:ltr;unicode-bidi:embed;font-family:Consolas,monospace">${prettyMac(u.nearK)}</b>${r && r.ips[0] ? ` · <span style="direction:ltr;unicode-bidi:embed">${r.ips[0]}</span>` : ""}</div><div class="sub">${r && r.vendor ? "🏷️ " + H.esc(r.vendor) : ""}${r && r.names[0] ? " · " + H.esc(r.names[0]) : ""}${r && r.wheres[0] ? " · " + H.esc(r.wheres[0]) : ""}</div><button class="btn small ghost" data-alias="${u.k}" style="margin-top:4px">✔ זה אותו נתב</button></div>`)(rows.find(x => x.k === u.nearK))}` : ""}${(dip => dip ? `<div><button class="btn small ghost" data-diag="${u.k}" data-ip="${H.esc(dip)}" style="margin-top:4px">🩺 בדוק את הנתב – מי מחובר מאחוריו</button></div>` : "")(u.ip || ((rows.find(x => x.k === u.nearK) || {}).ips || [])[0] || "")}</td>
        <td>${on ? `<span class="sub">כבר בניטור</span>` : `<input class="mdIp" data-k="${u.k}" value="${H.esc(u.ip)}" placeholder="IP" style="direction:ltr;width:130px">`}</td></tr>`; }).join("")}</table></div>
        <div class="sub">רשומות בטבלת הרשת ולא נראו באף סריקה או סוויץ' – כבויות, מנותקות או ברשת שלא נסרקה.${pc ? ` <b style="color:#fb3">⚠️ נבדק רק מול הסריקות של ${H.esc(pc)} – לבדיקה מול כל הסוכנים בוחרים "כל הסוכנים".</b>` : ""}</div>`}`);
    const $ = id => document.getElementById(id);
    document.querySelectorAll("[data-tab]").forEach(b => b.onclick = () => { tab = +b.dataset.tab; sel.clear(); draw(); });
    document.querySelectorAll("[data-diag]").forEach(b => b.onclick = () => { const u = unseen.find(x => x.k === b.dataset.diag); diagMac(macDeltaPc, u.mac, b.dataset.ip, u.owner || u.who.split(" · 🔎")[0]); });
    document.querySelectorAll("[data-unalias]").forEach(b => b.onclick = async ev => {
      ev.stopPropagation();
      try { await deleteDoc(doc(H.db, "orgs", H.org(), "macAlias", b.dataset.unalias)); delete macAlias[b.dataset.unalias]; netMerge(); H.toast("✖ השיוך בוטל"); macDeltaDialog(); }
      catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
    });
    document.querySelectorAll("[data-alias]").forEach(b => b.onclick = async () => {
      const u = unseen.find(x => x.k === b.dataset.alias); if (!u || !u.nearK) return;
      try {
        await setDoc(doc(H.db, "orgs", H.org(), "macAlias", u.nearK), { to: u.k, who: u.owner || u.who, by: H.me().uid, at: Date.now() });
        macAlias[u.nearK] = { to: u.k }; netMerge();
        H.toast(`✔ ${prettyMac(u.nearK)} שויכה ל-${u.owner || u.mac}`); macDeltaDialog();
      } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
    });
    document.querySelectorAll("[data-why]").forEach(b => b.onclick = () => { whyF = whyF === b.dataset.why ? "" : b.dataset.why; draw(); });
    $("mdBack").onclick = () => monDialog();
    $("mdPc").onchange = () => macDeltaDialog($("mdPc").value);
    // 🔍 a scan on that agent (here or remote) and 🔌 its switch read again; the report reloads when the answer arrives
    const waitFor = (col, id, since, what) => {
      H.toast(`⏳ ${what} ב-${id}… (עד כמה דקות; המחשב שם צריך להיות דלוק עם On IT)`);
      const un = onSnapshot(doc(H.db, "orgs", H.org(), col, id), sn => { const v = sn.data(); if (v && (v.at || 0) >= since) { un(); clearTimeout(to); H.toast(`✅ ${what} הסתיימה ב-${id}`); macDeltaDialog(); } });
      const to = setTimeout(() => { un(); H.toast(`⚠️ ${id} לא ענה תוך 20 דקות – On IT ל-Windows צריך לרוץ שם`); }, 1200000);
    };
    document.querySelectorAll("[data-scan]").forEach(b => b.onclick = async () => {
      const id = b.dataset.scan, t = Date.now();
      b.disabled = true;
      if (id === monPc) { H.toast("⏳ סורק את הרשת של המחשב הזה…"); await runScan(null); macDeltaDialog(); return; }
      try { await addDoc(monCol("monReq"), { by: H.me().uid, at: t, dev: "scan", kind: "scan", pc: id }); waitFor("monScans", id, t, "הסריקה"); }
      catch (e) { H.toast("נכשל: " + (e.code || e.message)); b.disabled = false; }
    });
    document.querySelectorAll("[data-fdb]").forEach(b => b.onclick = async () => {
      const id = b.dataset.fdb, i = info[id] || {};
      if (!i.swHost) { fdbDialog(); return; }   // no switch set for this agent yet: the switch dialog (address + community)
      const t = Date.now();
      b.disabled = true;
      try { await setDoc(doc(H.db, "orgs", H.org(), "monFdb", id), { ask: t, by: H.me().uid }, { merge: true }); waitFor("monFdb", id, t, "קריאת הסוויץ'"); }
      catch (e) { H.toast("נכשל: " + (e.code || e.message)); b.disabled = false; }
    });
    $("mdIgn").onclick = () => {
      const list = Object.entries(ign).sort((a, b) => (b[1].at || 0) - (a[1].at || 0));
      H.sheet("🚫 כתובות MAC מוחרגות", list.length ? `<div class="field">לא מופיעות ברשימת הסוויץ' ובדוח ה-MAC. מסמנים ולוחצים ↩ כדי להחזיר.</div>
        <div style="max-height:60vh;overflow:auto"><table style="width:100%;border-collapse:collapse;font-size:13px">${list.map(([k, v]) => `<tr style="border-top:1px solid var(--line)">
          <td><input type="checkbox" class="igK" data-k="${k}"></td><td style="direction:ltr;text-align:right"><b>${H.esc(v.mac || prettyMac(k))}</b>${v.ip ? `<div class="sub">${H.esc(v.ip)}</div>` : ""}</td>
          <td class="sub">${H.esc(v.note || "")}${v.at ? " · " + new Date(v.at).toLocaleDateString("he-IL") : ""}</td></tr>`).join("")}</table></div>
        <div class="row"><button class="btn" id="igUndo">↩ בטל החרגה למסומנות</button><button class="btn ghost" id="igBack">← חזרה לדוח</button></div>`
        : `<div class="field">אין כתובות מוחרגות. מחריגים מרשימת הסוויץ' (🔌 MAC בסוויץ' ← סימון ← 🚫 החרג את המסומנים).</div><div class="row"><button class="btn ghost" id="igBack">← חזרה לדוח</button></div>`);
      document.getElementById("igBack").onclick = () => macDeltaDialog();
      if (document.getElementById("igUndo")) document.getElementById("igUndo").onclick = async () => {
        const ks = [...document.querySelectorAll(".igK:checked")].map(c => c.dataset.k);
        if (!ks.length) { H.toast("לא סומנה אף כתובת"); return; }
        const n = await macIgnoreSet(ks.map(k => ({ mac: k })), false); H.toast(`↩ ${n} כתובות חזרו`); macDeltaDialog();
      };
    };
    $("mdCsv").onclick = () => {
      const c = v => `"${String(v == null ? "" : v).replace(/"/g, '""')}"`;
      const lines = tab === 2 ? [["MAC", "בעלים בטבלת הרשת", "IP", "למה לא נראה"].map(c).join(",")].concat(unseen.filter(u => !whyF || u.why === whyF).map(u => [u.mac, u.who, u.ip, WHY[u.why] || ""].map(c).join(",")))
        : [["MAC", "IP", "שם ברשת", "יצרן", "זיהוי AI", "איפה נראה", "נראה לאחרונה", "MAC אקראי", "של מי", "מקור הזיהוי"].map(c).join(",")]
          .concat(list.map(r => [r.mac, r.ips.join(" "), r.names.join(" "), r.vendor, r.ai, r.wheres.join(" | "), fmt(r.at), r.random ? "✓" : "", r.who, r.how].map(c).join(",")));
      const a = document.createElement("a");
      a.href = URL.createObjectURL(new Blob(["﻿" + lines.join("\r\n")], { type: "text/csv;charset=utf-8" }));
      a.download = `${["MAC לא מזוהים", "MAC מזוהים", "MAC בטבלה ולא נראו"][tab]}${pc ? " - " + pc : ""} ${new Date().toISOString().slice(0, 10)}.csv`; a.click();
    };
    $("mdAcc").onclick = () => macToAccess(tab === 2 ? unseen.map(u => ({ k: u.k, mac: u.mac, ips: [], names: [], vendor: "", ai: "", wheres: [], at: 0, random: isRandomMac(u.k), how: "טבלת רשת", who: u.who })) : list, tab);
    if ($("mdPing")) {
      const cnt = () => { $("mdPn").textContent = document.querySelectorAll(".mdPk:checked").length; };
      document.querySelectorAll(".mdPk").forEach(c => c.onchange = cnt);
      document.querySelectorAll(".mdIp").forEach(i => i.oninput = () => { const c = document.querySelector(`.mdPk[data-k="${i.dataset.k}"]`); if (c && i.value.trim()) { c.checked = true; cnt(); } });
      $("mdPasteGo").onclick = () => {
        let n = 0, miss = 0;
        for (const l of $("mdPaste").value.split(/\r?\n/)) {
          const m = l.match(/(?:[0-9A-Fa-f]{2}[:\-]?){5}[0-9A-Fa-f]{2}/), ip = l.match(/\b(?:\d{1,3}\.){3}\d{1,3}\b/);
          if (!m || !ip) continue;
          const k = macK(m[0]), i = document.querySelector(`.mdIp[data-k="${k}"]`), c = document.querySelector(`.mdPk[data-k="${k}"]`);
          if (!i || !c) { miss++; continue; }
          i.value = ip[0]; c.checked = true; n++;
        }
        cnt(); H.toast(`📋 מולאו ${n}${miss ? ` · ${miss} לא נמצאו ברשימה (כבר בניטור / נראו)` : ""}`);
      };
      $("mdPAll").onclick = () => { document.querySelectorAll(".mdIp").forEach(i => { if (i.value.trim()) { const c = document.querySelector(`.mdPk[data-k="${i.dataset.k}"]`); if (c) c.checked = true; } }); cnt(); };
      $("mdPing").onclick = async () => {
        if (!pc) { H.toast("בוחרים קודם סוכן בראש הדוח – הוא זה שיבדוק בפינג"); return; }
        // the IP out of whatever was typed / pasted (spaces, direction marks, a trailing dot...)
        const all = [...document.querySelectorAll(".mdPk:checked")].map(c => { const u = unseen.find(x => x.k === c.dataset.k), i = document.querySelector(`.mdIp[data-k="${c.dataset.k}"]`);
          const m = String(i ? i.value : "").match(/\b(?:\d{1,3}\.){3}\d{1,3}\b/); return { u, ip: m ? m[0] : "" }; });
        if (!all.length) { H.toast("לא סומן אף נתב"); return; }
        const pick = all.filter(x => x.ip), bad = all.filter(x => !x.ip);
        if (!pick.length) { H.toast(`אין כתובת IP באף אחת מ-${all.length} השורות שסומנו`); return; }
        if (bad.length && !confirm(`ב-${bad.length} שורות אין כתובת IP (${bad.map(x => x.u.owner || x.u.mac).join(", ")}) – הן יידלגו. להוסיף את ${pick.length} האחרות?`)) return;
        $("mdPing").disabled = true;
        let n = 0;
        for (const { u, ip } of pick) {
          try {
            await addDoc(monCol("monDevices"), { name: (u.owner || u.mac) + " - נתב", kind: "router", host: ip, mac: u.mac, port: 0, ports: [], ping: true, slowMs: 0, client: "", clientPhone: "",
              site: "pc:" + pc, on: true, notify: "me", tellClient: false, st: "unknown", since: Date.now(), at: 0, ms: 0, ticket: "", by: H.me().uid, created: Date.now() });
            n++;
          } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
        }
        H.toast(`✅ ${n} נתבים נוספו לניטור בפינג מ-${pc} – התוצאות תוך כמה דקות`);
        macDeltaDialog();
      };
    }
    $("mdQ").oninput = () => { const pos = $("mdQ").selectionStart; draw(); const n = document.getElementById("mdQ"); if (n) { n.focus(); try { n.setSelectionRange(pos, pos); } catch (e) { /* not a text field */ } } };
    if (tab === 2) return;
    if ($("mdRnd")) $("mdRnd").onchange = draw;

    const trs = [...document.querySelectorAll("#mdT tr[data-k]")];
    const paint = () => trs.forEach(tr => tr.style.background = sel.has(tr.dataset.k) ? "rgba(46,158,116,.25)" : "");
    trs.forEach((tr, i) => {
      tr.onclick = e => {
        if (e.shiftKey && last != null) { const a = Math.min(last, i), b = Math.max(last, i); for (let j = a; j <= b; j++) sel.add(trs[j].dataset.k); }
        else if (e.ctrlKey || e.metaKey) { if (sel.has(tr.dataset.k)) sel.delete(tr.dataset.k); else sel.add(tr.dataset.k); }
        else { const only = sel.size === 1 && sel.has(tr.dataset.k); sel.clear(); if (!only) sel.add(tr.dataset.k); }
        last = i; paint();
      };
      tr.oncontextmenu = e => {
        e.preventDefault();
        if (!sel.has(tr.dataset.k)) { sel.clear(); sel.add(tr.dataset.k); last = i; paint(); }
        const ks = [...sel], one = ks.length === 1 ? ks[0] : null;
        const old = document.getElementById("mdCtx"); if (old) old.remove();
        const m = document.createElement("div");
        m.id = "mdCtx";
        m.style.cssText = `position:fixed;left:${e.clientX}px;top:${e.clientY}px;z-index:9999;min-width:220px;background:var(--surface2,#262b30);border:1px solid var(--line,#444);border-radius:10px;box-shadow:0 8px 24px rgba(0,0,0,.45);padding:4px 0;direction:rtl;font-size:14px`;
        const items = [
          ["📋", ks.length > 1 ? `העתק ${ks.length} כתובות MAC` : "העתק MAC", () => navigator.clipboard.writeText(ks.map(prettyMac).join("\n")).then(() => H.toast("📋 הועתק"))],
          ["📋", "העתק שורות (לאקסל)", () => { const rs = rows.filter(r => sel.has(r.k)); navigator.clipboard.writeText(rs.map(r => [r.mac, r.ips.join(" "), r.names.join(" "), r.vendor, r.ai, r.wheres.join(" | ")].join("\t")).join("\n")).then(() => H.toast("📋 הועתק")); }],
          one ? ["📡", "חפש בטבלת הרשת", () => netSearch(prettyMac(one).slice(-8))] : null,
          one && (r1 => r1 && r1.ips.length && r1.ips.length < 4)(rows.find(r => r.k === one)) ? ["🩺", "בדוק את הנתב – מי מחובר מאחוריו", () => { const r1 = rows.find(r => r.k === one); diagMac(macDeltaPc, r1.mac, r1.ips[0], r1.who || r1.names[0] || ""); }] : null,
          ["☑️", "בחר הכל", () => { trs.forEach(t => sel.add(t.dataset.k)); paint(); }],
          ["⬜", "בטל סימון", () => { sel.clear(); paint(); }],
        ].filter(Boolean);
        items.forEach(([ic, t, fn]) => { const r = document.createElement("div"); r.textContent = ic + "  " + t; r.style.cssText = "padding:7px 14px;cursor:pointer";
          r.onmouseenter = () => r.style.background = "rgba(255,255,255,.08)"; r.onmouseleave = () => r.style.background = ""; r.onclick = () => { m.remove(); fn(); }; m.appendChild(r); });
        document.body.appendChild(m);
        const rect = m.getBoundingClientRect();
        if (rect.right > innerWidth) m.style.left = (innerWidth - rect.width - 8) + "px";
        if (rect.bottom > innerHeight) m.style.top = (innerHeight - rect.height - 8) + "px";
        setTimeout(() => document.addEventListener("click", function off() { m.remove(); document.removeEventListener("click", off); }), 0);
      };
    });
  };
  draw();
}

/** Before the scan: which networks / ranges. The PC's networks come with their real masks (not only /24); more ranges can be added. */
async function scanChoose() {
  if (!D.mon.nets) return "";   // before 1.7.9: the old /24 scan
  const ns = await D.mon.nets().catch(() => []);
  const saved = scanTargets(), parts = saved.split(/[\s,;]+/).filter(Boolean);
  const isNet = t => ns.some(n => n.cidr === t);
  const extra = parts.filter(t => !isNet(t)).join(", ");
  const count = t => { const m = String(t).match(/\/(\d+)$/); return m ? Math.max(1, 2 ** (32 - +m[1]) - 2) : 0; };
  return new Promise(done => {
    H.sheet("🔍 סריקת רשת – מה לסרוק", `<div class="field"><div class="sub">הרשתות של המחשב הזה (לפי מסכת הרשת האמיתית שלהן):</div>
      ${ns.map((n, i) => `<label class="row" style="gap:6px;align-items:center"><input type="checkbox" class="scNet" data-i="${i}" ${!parts.length || parts.includes(n.cidr) ? "checked" : ""}>
        <span style="direction:ltr">${H.esc(n.cidr)}</span><span class="sub">· ${n.count.toLocaleString()} כתובות · ${H.esc(n.ifname)} (${H.esc(n.me)})</span></label>`).join("") || `<div class="sub late">לא נמצאה רשת</div>`}</div>
      <div class="field"><b>טווחים נוספים</b><div class="sub">כמה שרוצים, מופרדים בפסיק: ‎10.0.0.0/16 · ‎10.0.0.0/22 · ‎192.168.1.1-192.168.3.254 · ‎10.0.5.7. עד 65,536 כתובות (‎/16) בסריקה.</div>
        <input id="scExtra" style="direction:ltr;width:100%" value="${H.esc(extra)}" placeholder="10.0.0.0/16"></div>
      <div class="field sub" id="scEst"></div>
      <div class="row"><button class="btn" id="scGo">🔍 סרוק</button></div>`);
    const pick = () => [...document.querySelectorAll(".scNet")].filter(x => x.checked).map(x => ns[+x.dataset.i].cidr)
      .concat(($("scExtra").value || "").split(/[\s,;]+/).filter(Boolean));
    const est = () => { const n = pick().reduce((a, t) => a + (count(t) || (/-/.test(t) ? 254 : 1)), 0);
      $("scEst").textContent = `כ-${n.toLocaleString()} כתובות · ${n <= 1024 ? "כדקה–שתיים" : "כ-" + Math.max(2, Math.ceil(n / 128 * 0.6 / 60 + 1)) + " דקות"}`; };
    document.querySelectorAll(".scNet").forEach(x => x.onchange = est); $("scExtra").oninput = est; est();
    $("scGo").onclick = () => {
      const t = pick();
      if (!t.length) { H.toast("לבחור רשת או טווח"); return; }
      const v = t.join(", ");
      try { localStorage.setItem(SCAN_T, ns.length && t.every(isNet) && t.length === ns.length ? "" : v); } catch (e) { }
      done(v);
    };
  });
}

async function scanDialog() {
  if (!D.mon.scan) { H.sheet("🔍 סריקת רשת", `<div class="field">צריך לעדכן את On IT ל-Windows לגרסה 1.5 ומעלה.</div>`); return; }
  monOpen = false;
  const targets = await scanChoose();
  H.sheet("🔍 סריקת רשת", `<div class="field" id="scProg">סורק: ${H.esc(targets || "הרשת של המחשב הזה")}…</div>${D.mon.nets ? "" : `<div class="sub late">רק ‎/24 – לסריקה של רשת גדולה יותר צריך לעדכן את On IT ל-Windows לגרסה 1.7.9: https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe</div>`}`);
  D.mon.onScan(p => { const el = document.getElementById("scProg"); if (el) el.textContent = p.stage === "ping"
    ? `🔍 בודק כתובות: ${p.done}/${p.total} · נמצאו ${p.found} מכשירים` : `🔌 בודק פורטים: ${p.done}/${p.total}`; });
  const r = await runScan(null, targets);
  if (!r) return;
  scanPick(r);
  // 🤖 the identification (maker + AI) arrives from the server a few seconds later: show it in place, keeping the ticks
  const un = onSnapshot(doc(H.db, "orgs", H.org(), "monScans", monPc), sn => {
    const v = sn.data();
    if (!v || !v.identAt || v.at !== r.at) return;
    un();
    if (!document.getElementById("scAdd")) return;
    const keep = {};
    document.querySelectorAll("tr[data-i]").forEach(tr => {
      keep[tr.dataset.ip] = { has: (tr.querySelector(".scHas") || {}).checked, on: (tr.querySelector(".scOn") || {}).checked, name: (tr.querySelector(".scName") || {}).value,
        kind: (tr.querySelector(".scKind") || {}).value, ping: (tr.querySelector(".scPing") || {}).checked,
        ports: [...tr.querySelectorAll(".scPort")].filter(x => x.checked).map(x => x.value) };
    });
    lastScan = { ...r, hosts: v.hosts.map(h => ({ ...h, known: monDevs.some(d => d.host === h.ip && d.site === "pc:" + monPc) })) };
    scanPick(lastScan, keep);
    H.toast(v.identAi ? "🤖 המכשירים זוהו" : "🏷️ היצרנים זוהו (בלי AI – נגמרה המכסה היומית)");
  }, () => { });
  setTimeout(un, 120000);
}

// ---- 📊 disconnections report: how many times a device (found by client name / MAC / name / IP) went down between two dates,
// for how long, and when. The history is orgs/{org}/monEvents (written by the server on every change of state).
const dur = ms => { const m = Math.round(ms / 60000); if (m < 60) return m + " דק'"; const h = Math.floor(m / 60); return h < 24 ? h + " ש' " + (m % 60) + " דק'" : Math.floor(h / 24) + " ימים " + (h % 24) + " ש'"; };
const dayStr = t => { const d = new Date(t); return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0"); };
/** Why a device is "not answering", in words: the agent's short codes ("MAC", "SNMP") said nothing to the user. -> [text, what it means] */
function errHe(err, d) {
  const e = String(err || ""), sw = (d && (d.swHost || d.host)) || "המתג";
  if (e === "MAC") return ["ה-MAC לא מופיע בטבלה של " + sw, "ה-Forti / המתג ענה, אבל ה-MAC הזה לא נמצא אצלו עכשיו: המכשיר כבוי או מנותק, הוא יושב מאחורי נתב (ואז רואים רק את ה-MAC של הנתב), או שה-MAC בטבלת הרשת שגוי"];
  if (e.startsWith("MAC (DHCP")) return ["רשום ב-DHCP אבל לא מחובר עכשיו", "ה-Forti זוכר שנתן לו כתובת, אבל הוא לא בטבלת ה-ARP, לא על פורט, והכתובת לא עונה"];
  if (e.startsWith("SNMP")) return ["ה-Forti / המתג לא ענה", "לא התקבלה טבלה מ-" + sw + " - לא ידוע מה מצב המכשיר עצמו"];
  return [e, ""];
}
const ST_HE = { up: "🟢 תקין", down: "🔴 לא מגיב", slow: "🟠 איטי", unknown: "⚪ לא ידוע", "": "⚪" };
/** Pure: the report rows from the events (sorted by time) between [from, to), the devices now (for one that is still down) and a search text. */
export function monReport(evs, devsNow, from, to, q, dev, now) {
  now = now || Date.now();
  const key = s => String(s || "").toLowerCase().replace(/[^0-9a-z֐-׿]/g, "");
  const qk = key(q);
  const ip = /^\d{1,3}(\.\d{1,3}){3}$/.test(String(q || "").trim()) ? String(q).trim() : "";   // a full IP: that address only (not .15, .150…)
  const hit = e => dev ? e.dev === dev : ip ? String(e.host || "").trim() === ip : !qk || [e.name, e.client, e.mac, e.host].some(x => key(x).includes(qk));
  const by = {};
  for (const e of evs) {
    if (!hit(e)) continue;
    const r = by[e.dev] || (by[e.dev] = { dev: e.dev, name: e.name, client: e.client, mac: e.mac, host: e.host, downs: 0, slows: 0, downMs: 0, longest: 0, last: 0, evs: [] });
    Object.assign(r, { name: e.name || r.name, client: e.client || r.client, mac: e.mac || r.mac, host: e.host || r.host });
    r.evs.push(e);
    if (e.at >= from && e.at < to) {
      if (e.to === "down") { r.downs++; r.last = Math.max(r.last, e.at); }
      if (e.to === "slow") r.slows++;
    }
    if (e.from === "down" && e.prevSince && e.at >= from) {   // back up: the time it was down, inside the range
      const ms = Math.max(0, Math.min(e.at, to) - Math.max(e.prevSince, from));
      r.downMs += ms; r.longest = Math.max(r.longest, e.at - e.prevSince);
    }
  }
  for (const r of Object.values(by)) {   // went down and not back (yet, or not before the end of the range)
    const lastE = r.evs[r.evs.length - 1];
    if (lastE && lastE.to === "down" && lastE.at < to) {
      const d = devsNow.find(x => x.id === r.dev);
      const end = Math.min(to, d && d.st === "down" ? now : to, now);
      const ms = Math.max(0, end - Math.max(lastE.at, from));
      r.downMs += ms; r.longest = Math.max(r.longest, ms); r.open = !!(d && d.st === "down");
    }
  }
  return Object.values(by).filter(r => r.downs || r.slows || r.downMs).sort((a, b) => b.downs - a.downs || b.downMs - a.downMs);
}

async function repDialog(pre) {
  pre = pre || {};
  const t0 = new Date(); t0.setHours(0, 0, 0, 0);
  const st = { q: pre.q || "", dev: pre.dev || "", from: pre.from || dayStr(t0.getTime() - 29 * 864e5), to: pre.to || dayStr(t0.getTime()) };
  const opts = monDevs.map(d => `<option value="${H.esc(d.mac || d.host || d.name)}">${H.esc([d.name || d.host, d.client, d.mac].filter(Boolean).join(" · "))}</option>`).join("");
  const cl = [...new Set(monDevs.map(d => String(d.client || "").trim()).filter(Boolean))].map(n => `<option value="${H.esc(n)}">👤 לקוח</option>`).join("");
  H.sheet("📊 דוח ניתוקים", `
    <div class="field tx">מחפשים לפי <b>שם לקוח, כתובת MAC, שם מכשיר או IP</b>, בוחרים תאריכים, ומקבלים לכל מכשיר: כמה פעמים התנתק, כמה זמן בסך הכול היה מנותק, הניתוק הארוך ביותר ומתי היה האחרון. לחיצה על מכשיר – כל הניתוקים שלו לפי סדר.
      <div class="sub">ההיסטוריה נשמרת מגרסה 10.354 (13/12/2026) – ניתוקים מלפני כן לא מופיעים כאן (הם בקריאות השירות של הניטור).</div></div>
    <div class="row"><label>🔎 לקוח / MAC / מכשיר</label><input id="rpQ" list="rpL" autocomplete="off" value="${H.esc(st.q)}" placeholder="למשל: עינת כהן או 00:1A:2B" style="min-width:240px"><datalist id="rpL">${cl}${opts}</datalist></div>
    <div class="row"><label>מתאריך</label><input type="date" id="rpF" value="${st.from}"><label>עד תאריך</label><input type="date" id="rpT" value="${st.to}">
      <button class="btn ghost small" data-rg="1">היום</button><button class="btn ghost small" data-rg="7">7 ימים</button><button class="btn ghost small" data-rg="30">30 ימים</button><button class="btn ghost small" data-rg="90">90 ימים</button></div>
    <div class="row"><button class="btn" id="rpGo">📊 הצג דוח</button><button class="btn ghost" id="rpCsv">⬇️ Excel (CSV)</button><button class="btn ghost" id="rpBack">← חזרה לניטור</button></div>
    <div id="rpOut" class="sub"></div>`);
  const $ = id => document.getElementById(id);
  let rows = [], range = [0, 0];
  document.querySelectorAll("[data-rg]").forEach(b => b.onclick = () => { const n = +b.dataset.rg; $("rpF").value = dayStr(t0.getTime() - (n - 1) * 864e5); $("rpT").value = dayStr(t0.getTime()); go(); });
  $("rpBack").onclick = () => monDialog();
  $("rpQ").onchange = () => { st.dev = ""; };
  const go = async () => {
    const from = new Date($("rpF").value + "T00:00").getTime(), to = new Date($("rpT").value + "T00:00").getTime() + 864e5;
    if (!(from < to)) { H.toast("טווח תאריכים לא תקין"); return; }
    $("rpOut").innerHTML = "⏳ טוען…";
    let evs = [];
    try {
      // from a month earlier: a disconnection that began before the range and ended inside it is counted by its time inside the range
      // in pages of 1000 (Firestore refuses one very large limit: "invalid argument")
      let last = null;
      for (let pg = 0; pg < 30; pg++) {
        // a code agent (an agent PC without a Google account) may read only its own PC's history: asked by site, the dates filtered here
        const mine = H.agentPc && H.agentPc();
        const sn = await getDocs(mine
          ? query(monCol("monEvents"), where("site", "==", "pc:" + mine), ...(last ? [startAfter(last)] : []), limit(1000))
          : query(monCol("monEvents"), where("at", ">=", from - 31 * 864e5), where("at", "<", to), orderBy("at"), ...(last ? [startAfter(last)] : []), limit(1000)));
        evs.push(...sn.docs.map(x => ({ id: x.id, ...x.data() })).filter(x => !mine || (x.at >= from - 31 * 864e5 && x.at < to)));
        if (sn.docs.length < 1000) break;
        last = sn.docs[sn.docs.length - 1];
      }
    } catch (e) { $("rpOut").innerHTML = "נכשל: " + H.esc(e.code || e.message); return; }
    evs.sort((a, b) => (a.at || 0) - (b.at || 0));
    range = [from, to];
    rows = monReport(evs, monDevs, from, to, $("rpQ").value, st.dev);
    const tot = rows.reduce((a, r) => a + r.downs, 0);
    $("rpOut").innerHTML = !rows.length ? `<div class="field">✅ אין ניתוקים${$("rpQ").value ? " למכשיר / ללקוח הזה" : ""} בין ${new Date(from).toLocaleDateString("he-IL")} ל-${new Date(to - 1).toLocaleDateString("he-IL")}.</div>` :
      `<div style="margin:8px 0"><b>${tot}</b> ניתוקים ב-<b>${rows.length}</b> מכשירים · ${new Date(from).toLocaleDateString("he-IL")} – ${new Date(to - 1).toLocaleDateString("he-IL")}</div>
      <table style="width:100%;border-collapse:collapse"><tr class="sub"><td>מכשיר</td><td>MAC / IP</td><td>🔴 ניתוקים</td><td>⏱️ סה"כ מנותק</td><td>הארוך ביותר</td><td>🟠 איטי</td><td>אחרון</td></tr>
      ${rows.map((r, i) => `<tr data-ri="${i}" style="border-top:1px solid var(--line);cursor:pointer"><td><b>${H.esc(r.name || r.host)}</b>${r.client ? `<div class="sub">👤 ${H.esc(r.client)}</div>` : ""}</td>
        <td style="direction:ltr;text-align:right" class="sub">${H.esc(r.mac || "")}<br>${H.esc(r.host || "")}</td>
        <td><b style="color:${r.downs >= 5 ? "#f55" : r.downs ? "#fb3" : "inherit"};font-size:18px">${r.downs}</b></td><td>${r.downMs ? dur(r.downMs) : "–"}${r.open ? " <b style='color:#f55'>(עדיין)</b>" : ""}</td>
        <td>${r.longest ? dur(r.longest) : "–"}</td><td>${r.slows || "–"}</td><td class="sub">${r.last ? new Date(r.last).toLocaleString("he-IL", { day: "numeric", month: "numeric", hour: "2-digit", minute: "2-digit" }) : ""}</td></tr>
        <tr data-rd="${i}" style="display:none"><td colspan="7"></td></tr>`).join("")}</table>`;
    document.querySelectorAll("tr[data-ri]").forEach(tr => tr.onclick = () => {
      const i = +tr.dataset.ri, r = rows[i], d = document.querySelector(`tr[data-rd="${i}"]`);
      if (d.style.display !== "none") { d.style.display = "none"; return; }
      const list = r.evs.filter(e => e.at >= from && e.at < to || (e.from === "down" && e.at >= from && e.prevSince < from)).reverse();
      d.firstElementChild.innerHTML = `<div class="field" style="margin:4px 0">${list.map(e => `<div>${new Date(e.at).toLocaleString("he-IL", { day: "numeric", month: "numeric", year: "2-digit", hour: "2-digit", minute: "2-digit" })} · ${ST_HE[e.from] || e.from} ⇠ <b>${ST_HE[e.to] || e.to}</b>${e.from === "down" && e.prevSince ? ` · היה מנותק ${dur(e.at - e.prevSince)}` : ""}${e.to === "down" && e.err ? ` <span class="sub" title="${H.esc(errHe(e.err)[1])}">(${H.esc(errHe(e.err)[0])})</span>` : ""}${e.to === "slow" && e.ms ? ` <span class="sub">(${e.ms}ms${e.base ? ", רגיל " + e.base + "ms" : ""})</span>` : ""}</div>`).join("") || "אין אירועים"}
        ${r.downs >= 3 ? `<div style="margin-top:6px"><b>💡 ${r.downs} ניתוקים בתקופה – כדאי לבדוק כבל / ספק כוח / פורט בסוויץ'${r.longest < 10 * 60000 ? " (ניתוקים קצרים חוזרים – לרוב חיבור רופף או ציוד שמתאתחל)" : ""}.</b></div>` : ""}</div>`;
      d.style.display = "";
    });
    // one device asked for (from its row, its menu or an address): its history is open, no second click
    if (rows.length === 1) { const only = document.querySelector('tr[data-ri="0"]'); if (only) only.click(); }
  };
  $("rpGo").onclick = go;
  $("rpQ").onkeydown = e => { if (e.key === "Enter") go(); };
  $("rpCsv").onclick = () => {
    if (!rows.length) { H.toast("קודם \"הצג דוח\""); return; }
    const c = v => `"${String(v == null ? "" : v).replace(/"/g, '""')}"`;
    const lines = [["מכשיר", "לקוח", "MAC", "IP", "ניתוקים", "סה\"כ מנותק (דקות)", "הארוך ביותר (דקות)", "איטי", "ניתוק אחרון"].map(c).join(",")]
      .concat(rows.map(r => [r.name, r.client, r.mac, r.host, r.downs, Math.round(r.downMs / 60000), Math.round(r.longest / 60000), r.slows, r.last ? new Date(r.last).toLocaleString("he-IL") : ""].map(c).join(",")))
      .concat(["", ["תאריך", "מכשיר", "לקוח", "MAC", "מ-", "ל-", "משך (דקות)", "שגיאה"].map(c).join(",")])
      .concat(rows.flatMap(r => r.evs.filter(e => e.at >= range[0] && e.at < range[1]).map(e => [new Date(e.at).toLocaleString("he-IL"), r.name, r.client, r.mac, e.from, e.to, e.from === "down" && e.prevSince ? Math.round((e.at - e.prevSince) / 60000) : "", e.err].map(c).join(","))));
    const a = document.createElement("a");
    a.href = URL.createObjectURL(new Blob(["﻿" + lines.join("\r\n")], { type: "text/csv;charset=utf-8" }));
    a.download = `ניתוקים ${$("rpF").value} עד ${$("rpT").value}.csv`; a.click();
  };
  if (st.q || st.dev) go();
}

/** The scan result: tick devices, name them, choose ping / ports, and add them to the monitoring. */
const ownerOf = h => h.owner || macOwner(h.mac);
// the port a scanned device is checked on by default: 80 first (many devices don't answer ping but do on it), else another open one; ping only when none is open
const CHECK_PREF = [80, 443, 8080, 8443, 8000, 554, 22, 9100, 8291, 445, 3389, 5000, 5001, 37777, 21, 23, 53];
const defPort = h => { const o = h.ports || []; const p = CHECK_PREF.find(x => o.includes(x)); return p !== undefined ? p : o.length ? o[0] : null; };
/** 📟 how many devices of each model the scan found (the exact model from the device: HNAP / UPnP / its login page) */
export function modelCount(hosts) {
  const c = {};
  for (const h of hosts) { const m = h.fp && h.fp.model; const k = m && m.model ? [m.maker, m.model].filter(Boolean).join(" ") : ""; if (k) c[k] = (c[k] || 0) + 1; }
  return Object.entries(c).sort((a, b) => b[1] - a[1]);
}
function modelSummary(list) {
  const c = modelCount(list);
  return c.length ? `<div class="field tx">📟 <b>דגמים שזוהו:</b> ${c.map(([k, n]) => `${H.esc(k)} × ${n}`).join(" · ")}</div>` : "";
}
function scanPick(r, keep) {
  keep = keep || {};
  const mineOf = ip => monDevs.filter(d => d.host === ip && d.site === "pc:" + monPc);   // monitored from this PC: unticking removes it
  const rows = r.hosts.filter(h => !h.me).map((h, i) => `<tr data-i="${i}" data-ip="${h.ip}" style="border-top:1px solid var(--line)">
    <td>${h.known ? `<input type="checkbox" class="scHas" ${mineOf(h.ip).length ? "" : "disabled"} ${keep[h.ip] && keep[h.ip].has === false ? "" : "checked"}>` : `<input type="checkbox" class="scOn" ${keep[h.ip] && keep[h.ip].on ? "checked" : ""}>`}</td>
    <td style="direction:ltr;text-align:right"><b>${h.ip}</b><div class="sub">${H.esc(h.mac || "")}${h.ms ? " · " + h.ms + "ms" : ""}</div>
      ${h.switcher ? `<div style="direction:rtl;text-align:right">⚡ <b>${H.esc(h.switcher.name || "Switcher")}</b> <span class="sub">(${H.esc(h.switcher.model || "Switcher")})</span></div>` : h.vendor ? `<div class="sub">🏷️ ${H.esc(h.vendor)}</div>` : ""}${h.fp && h.fp.model && h.fp.model.model ? `<div style="direction:rtl;text-align:right">📟 <b>${H.esc([h.fp.model.maker, h.fp.model.model].filter(Boolean).join(" "))}</b>${h.fp.model.fw ? ` <span class="sub">קושחה ${H.esc(h.fp.model.fw)}</span>` : ""}</div>` : ""}${h.ai && h.ai.label ? `<div style="direction:rtl;text-align:right">🤖 <b>${H.esc(h.ai.label)}</b>${h.ai.model ? " · " + H.esc(h.ai.model) : ""}${h.ai.sure && h.ai.sure < 0.5 ? " <span class='sub'>(לא בטוח)</span>" : ""}</div>` : ""}</td>
    <td>${h.known ? `<span class="sub scSt">${keep[h.ip] && keep[h.ip].has === false ? "<b style='color:#f55'>🗑️ יוסר מהניטור</b>" : "✅ בניטור" + (mineOf(h.ip)[0] ? " · " + H.esc(mineOf(h.ip)[0].name || "") : "")}</span>` : `<input class="scName" value="${H.esc(keep[h.ip] && keep[h.ip].name ? keep[h.ip].name : ownerDev(h) || (h.switcher && h.switcher.name) || (h.name || "").split(".")[0] || (h.ai && h.ai.label) || "")}" placeholder="שם" style="width:160px">${ownerOf(h) ? `<div class="sub">👤 ${H.esc(ownerOf(h).name)} <span title="ה-MAC רשום בכרטיס הלקוח">🔗</span></div>` : ""}
      <select class="scKind">${KINDS.map(k => `<option value="${k[0]}" ${k[0] === (keep[h.ip] && keep[h.ip].on ? keep[h.ip].kind : h.ai && h.ai.kind ? h.ai.kind : h.kind) ? "selected" : ""}>${k[1]}</option>`).join("")}</select>`}</td>
    <td>${h.known ? "" : `<label class="check" style="margin:0"><input type="checkbox" class="scPing" ${(keep[h.ip] ? keep[h.ip].ping : defPort(h) === null) ? "checked" : ""}> ping${h.ping === false ? " <span class='sub'>(לא עונה)</span>" : ""}</label>` +
      h.ports.map(p => `<label class="check" style="margin:0;display:inline-flex"><input type="checkbox" class="scPort" value="${p}" ${(keep[h.ip] ? keep[h.ip].ports.includes(String(p)) : p === defPort(h)) ? "checked" : ""}> ${p}${PORT_NAMES[p] ? " " + PORT_NAMES[p] : ""}</label>`).join(" ")}</td></tr>`).join("");
  const list = r.hosts.filter(h => !h.me);
  H.sheet("🔍 סריקת רשת", `
    <div class="field tx">נמצאו <b>${list.length}</b> מכשירים ב-${H.esc(r.nets.join(", "))} (${new Date(r.at).toLocaleTimeString("he-IL", { hour: "2-digit", minute: "2-digit" })}).
      מסמנים מכשירים, נותנים שם, ובוחרים מה לבדוק: ping ו/או פורטים פתוחים. מכשיר שכבר בניטור מסומן ✔ – <b>מבטלים את הסימון והוא יורד מהניטור</b>. ${r.hosts.some(h => h.switcher) ? `<b>⚡ זוהו ${r.hosts.filter(h => h.switcher).length} רכיבי Switcher</b> – מכשיר Switcher שכבר בניטור מקבל את השם שלו מהאפליקציה אוטומטית. ` : ""}${r.hosts.some(h => h.ai) ? "🤖 הזיהוי (יצרן לפי MAC + AI) הוא הצעה – אפשר לשנות." : "⏳ הזיהוי של המכשירים (יצרן + AI) מגיע תוך כמה שניות…"}</div>
    <div class="row"><label>לקוח / מקום לכולם</label><input id="scClient" list="monCl" autocomplete="off" value="${H.esc(monFilter && monFilter !== "-" ? monFilter : "")}" placeholder="משרדי הקיבוץ">${clientOpts()}</div>
    ${modelSummary(list)}
    ${list.filter(h => !h.known).length > 1 ? `<div class="row"><button class="btn ghost" id="scAll">☑️ בחר הכל (${list.filter(h => !h.known).length})</button></div>` : ""}
    <table style="width:100%;border-collapse:collapse">${rows}</table>
    <div class="row" style="margin-top:10px"><button class="btn" id="scAdd">💾 עדכן את הניטור</button><span class="sub" id="scSum"></span><button class="btn ghost" id="scAgain">🔄 סרוק שוב</button></div>`);
  document.querySelectorAll("tr[data-i] .scPort, tr[data-i] .scPing, tr[data-i] .scName").forEach(x => x.addEventListener("change", () => {
    const on = x.closest("tr").querySelector(".scOn"); if (on && !on.disabled) on.checked = true; }));
  const sum = () => {
    const a = document.querySelectorAll("tr[data-i] .scOn:checked").length, d = document.querySelectorAll("tr[data-i] .scHas:not(:checked)").length;
    const el = document.getElementById("scSum"); if (el) el.innerHTML = a || d ? `${a ? "➕ " + a + " יתווספו" : ""}${a && d ? " · " : ""}${d ? "<b style='color:#f55'>🗑️ " + d + " יוסרו</b>" : ""}` : "";
  };
  document.querySelectorAll("tr[data-i] input").forEach(x => x.addEventListener("change", () => setTimeout(sum, 0)));
  document.querySelectorAll("tr[data-i] .scHas").forEach(x => x.addEventListener("change", () => {
    const st = x.closest("tr").querySelector(".scSt"), dv = mineOf(x.closest("tr").dataset.ip)[0];
    if (st) st.innerHTML = x.checked ? "✅ בניטור" + (dv ? " · " + H.esc(dv.name || "") : "") : "<b style='color:#f55'>🗑️ יוסר מהניטור</b>";
  }));
  // ☑️ select all: tick every device that is not monitored yet in one go (a second press clears them)
  const allBtn = document.getElementById("scAll");
  const allLbl = () => { if (!allBtn) return; const b = [...document.querySelectorAll("tr[data-i] .scOn")];
    allBtn.textContent = b.length && b.every(x => x.checked) ? "⬜ בטל בחירת הכל" : `☑️ בחר הכל (${b.length})`; };
  if (allBtn) {
    allBtn.onclick = () => { const b = [...document.querySelectorAll("tr[data-i] .scOn")], on = !b.every(x => x.checked);
      b.forEach(x => { x.checked = on; }); sum(); allLbl(); };
    document.querySelectorAll("tr[data-i] input").forEach(x => x.addEventListener("change", () => setTimeout(allLbl, 0)));
  }
  sum();
  document.getElementById("scAgain").onclick = () => scanDialog();
  document.getElementById("scAdd").onclick = async () => {
    const cp = clientPick(document.getElementById("scClient").value), client = cp.n;
    let n = 0;
    for (const tr of document.querySelectorAll("tr[data-i]")) {
      const on = tr.querySelector(".scOn"); if (!on || !on.checked) continue;
      const h = list[+tr.dataset.i];
      const ports = [...tr.querySelectorAll(".scPort")].filter(x => x.checked).map(x => +x.value);
      const ping = tr.querySelector(".scPing").checked || !ports.length;
      const t = Date.now();
      try {
        const ow = ownerOf(h);   // its MAC is written in a client's card: that client, not the one chosen for all
        await addDoc(monCol("monDevices"), { name: tr.querySelector(".scName").value.trim() || h.name || h.ip, kind: tr.querySelector(".scKind").value, host: h.ip,
          port: ports[0] || 0, ports, ping, mac: h.mac || "", vendor: h.vendor || "", model: h.fp && h.fp.model && h.fp.model.model ? [h.fp.model.maker, h.fp.model.model].filter(Boolean).join(" ") : h.ai ? [h.ai.brand, h.ai.model].filter(Boolean).join(" ") : "", client: ow ? ow.name : client, clientPhone: ow ? ow.phone : cp.ph || clientPhoneOf(client), site: "pc:" + monPc, on: true, st: "unknown", since: t, at: 0, ms: 0, ticket: "", by: H.me().uid, created: t });
        n++;
      } catch (e) { H.toast("נכשל: " + (e.code || e.message)); break; }
    }
    // ✔ removed from a monitored device = out of the monitoring
    let gone = 0;
    for (const tr of document.querySelectorAll("tr[data-i]")) {
      const has = tr.querySelector(".scHas"); if (!has || has.checked || has.disabled) continue;
      for (const d of mineOf(tr.dataset.ip)) {
        try { await deleteDoc(doc(H.db, "orgs", H.org(), "monDevices", d.id)); gone++; } catch (e) { H.toast("נכשל: " + (e.code || e.message)); }
      }
    }
    if (n || gone) { H.toast([n ? `✅ ${n} נוספו לניטור` : "", gone ? `🗑️ ${gone} הוסרו מהניטור` : ""].filter(Boolean).join(" · ")); if (n) setTimeout(() => D.mon.now(), 1500); monDialog(); }
    else H.toast("אין שינוי – לא סומן ולא בוטל אף מכשיר");
  };
}
