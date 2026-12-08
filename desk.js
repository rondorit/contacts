// On IT for Windows – loaded by index.html only inside the Windows app (window.onitDesktop):
// a toolbar and a status bar, menu / shortcut commands, desktop notifications on new tickets,
// and the client agent: the Excel / Access file on this PC uploaded to the team cloud (orgs/{org}/clients),
// in the same format and with the same ids as the Android app.
import { doc, getDoc, getDocs, collection, updateDoc, writeBatch, serverTimestamp }
  from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";

const D = window.onitDesktop;
let H = null, agentState = { status: "off", text: "כבוי" }, ver = "";

export function init(hooks) {
  H = hooks;
  if (!D || document.getElementById("deskBar")) return;
  D.info().then(i => { ver = i.version; status(); }).catch(() => {});
  style();
  toolbar();
  statusBar();
  D.onCommand(onCommand);
  D.agent.onState(s => { agentState = s; status(); });
  D.agent.onRows(rows => upload(rows).catch(e => state("error", "ההעלאה נכשלה: " + (e.code || e.message))));
  D.agent.get().then(a => { if (a.state) agentState = a.state; status(); if (a.on) D.agent.now(); }).catch(() => {});
  watchNew();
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
    <button data-c="agent">🗂️ סוכן לקוחות</button>
    <button data-c="reload" title="F5">🔄</button>`;
  const tabs = document.getElementById("tabs");
  tabs.parentNode.insertBefore(bar, tabs);
  bar.querySelectorAll("[data-c]").forEach(b => b.onclick = () => {
    const c = b.dataset.c;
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
    <span style="margin-inline-start:auto">On IT ל-Windows ${H.esc(ver)}</span>`;
  const a = document.getElementById("dsAgent"); if (a) a.onclick = agentDialog;
}

function state(s, text) { agentState = { ...agentState, status: s, text, at: Date.now() }; D.agent.state(agentState); status(); }

// ---------------------------------------------------------------- commands from the menu / tray / command center
function onCommand(c) {
  if (!H || !c) return;
  if (c.cmd === "newTicket") H.newTicket();
  else if (c.cmd === "newTask") { H.goTab("tasks"); H.newTask(); }
  else if (c.cmd === "tab") H.goTab(c.arg);
  else if (c.cmd === "agent") agentDialog();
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

/** The rows as cloud documents: { id: doc } (only the columns chosen in orgs/{org}.clients.cols). */
async function build(headers, rows, want) {
  const { phoneCols, nameCol } = detect(headers, rows);
  const idx = headers.map((h, i) => i).filter(i => want.includes(headers[i]) || i === nameCol);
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

// ---------------------------------------------------------------- agent settings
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

  const render = () => {
    const heads = prev && prev.headers ? prev.headers : [];
    const det = heads.length ? detect(heads, prev.rows || []) : null;
    const want = cfg.cols && cfg.cols.length ? cfg.cols : heads.filter(h => !sensitive(h) && (USEFUL.some(u => h.toLowerCase().includes(u)) || (det && det.phoneCols.includes(heads.indexOf(h)))));
    H.sheet("🗂️ סוכן לקוחות", `
      <div class="field"><b>מה זה</b>הסוכן קורא את קובץ הלקוחות (Excel / Access) במחשב הזה, ובכל שמירה של הקובץ מעלה לענן רק את השורות שהשתנו –
        כמו "👥 לקוחות בענן" באנדרואיד, אבל מהמחשב, בלי הטלפון. עמודות רגישות (ת"ז, בנק, תאריך לידה…) מסומנות 🔒 ולא עולות אלא אם מסמנים אותן.
        <div class="sub" style="margin-top:6px">מצב: ${H.esc(agentState.text || "כבוי")} · מקור הרשימה בענן: <strong>${cfg.src === "pc" ? "🖥️ המחשב" : "📱 הטלפון"}</strong></div></div>
      <div class="field"><b>📄 קובץ הלקוחות</b><div style="direction:ltr;text-align:right;word-break:break-all">${H.esc(file || "לא נבחר")}</div>
        <div class="row"><button class="btn small ghost" id="agFile">📂 בחר קובץ</button></div>
        ${tables.length > 1 || table ? `<label>גיליון / טבלה</label><select id="agTable">${(tables.length ? tables : [table]).map(t => `<option ${t === table ? "selected" : ""}>${H.esc(t)}</option>`).join("")}</select>` : ""}
        ${prev && prev.error ? `<div class="sub late">${H.esc(prev.error)}</div>` : ""}
        ${prev && !prev.error ? `<div class="sub">${prev.count} שורות · עמודת השם: <strong>${H.esc(heads[det.nameCol] || "")}</strong> · טלפון: <strong>${H.esc(det.phoneCols.map(c => heads[c]).join(", ") || "—")}</strong></div>` : ""}</div>
      ${heads.length ? `<div class="field"><b>☁️ אילו עמודות עולות לענן</b>${heads.map((h, i) => `<label class="check" style="margin:0"><input type="checkbox" data-col="${H.esc(h)}"
        ${i === det.nameCol ? "checked disabled" : want.includes(h) ? "checked" : ""}> ${sensitive(h) ? "🔒 " : ""}${H.esc(h)}</label>`).join("")}
        <label>מי רואה את הלקוחות</label><select id="agWho"><option value="all" ${cfg.who !== "admin" ? "selected" : ""}>כל הצוות</option><option value="admin" ${cfg.who === "admin" ? "selected" : ""}>מנהלים בלבד</option></select></div>` : ""}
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
      prev = r.error ? { error: r.error } : await D.agent.preview(file, table);
      render();
    };
    if ($("agTable")) $("agTable").onchange = async e => { table = e.target.value; prev = await D.agent.preview(file, table); render(); };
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
        await updateDoc(doc(H.db, "orgs", H.org()), { clients: { on: true, cols, who: $("agWho").value, src: "pc", by: (H.me().email || ""), updated: serverTimestamp() } });
        cfg.on = true; cfg.cols = cols; cfg.who = $("agWho").value; cfg.src = "pc";
        await D.agent.set({ file, table, on: true });
        H.toast("✅ הסוכן פועל – הלקוחות עולים לענן");
        H.goTab("me");
      } catch (e) { H.toast("השמירה נכשלה: " + (e.code || e.message)); }
    };
  };
  if (file) { prev = await D.agent.preview(file, table); if (table) tables = [table]; }
  render();
}
