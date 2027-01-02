// On IT for Windows: the team web app (rondorit.github.io/contacts) in its own window, plus
//  - a command center window (cmd.html): the whole team on one screen,
//  - a menu with keyboard shortcuts and a tray icon (the app keeps running in the background),
//  - a local agent: watches the client Excel / Access file on this PC and hands its rows to the web app,
//    which uploads the changed rows to the team cloud (same format as the Android app).
// Links (WhatsApp, maps, Waze, phone) open in their own apps; Google sign-in stays in a popup.
const { app, BrowserWindow, shell, Menu, Tray, session, ipcMain, dialog, globalShortcut, nativeImage, Notification } = require("electron");
const path = require("path");
const fs = require("fs");

const HOME = "https://rondorit.github.io/contacts/";
const CMD = HOME + "cmd.html";
const SITE = "rondorit.github.io";
// sign-in windows that must stay inside the app (Firebase / Google / Microsoft)
const AUTH = [/\.firebaseapp\.com$/, /^accounts\.google\.com$/, /\.googleapis\.com$/, /^login\.microsoftonline\.com$/, /^login\.live\.com$/];
// Google refuses sign-in from browsers that say "Electron": present as plain Chrome
const UA = () => session.defaultSession.getUserAgent().replace(/\s?Electron\/\S+/, "").replace(/\s?on-it-desktop\/\S+/, "");
const ICON = path.join(__dirname, "build", "icon.png");

if (!app.requestSingleInstanceLock()) app.quit();

// 🔗 1.9.27: onit://mon?q=<MAC or IP> - a link in an Access form (or anywhere) opens the monitoring on that device.
// Registered for this user at every start (HKCU), so an installed copy that updated itself answers the link too.
const LINK = require("./app-link");
let linkWait = LINK.linkOf(process.argv), linkAt = Date.now();   // a link that started the app: taken by the screens once they are up
if (!process.defaultApp) { try { app.setAsDefaultProtocolClient("onit"); } catch (e) { } }
function openLink(l) { linkWait = l; linkAt = Date.now(); showMain(); if (win) win.webContents.send("onit-cmd", l); }

const dataFile = n => path.join(app.getPath("userData"), n);
function readJson(n, def) { try { return JSON.parse(fs.readFileSync(dataFile(n), "utf8")); } catch (e) { return def; } }
function writeJson(n, v) { try { fs.writeFileSync(dataFile(n), JSON.stringify(v, null, 1)); } catch (e) { } }
function saveState(w, n) { try { if (!w.isDestroyed() && !w.isMinimized()) writeJson(n, { ...w.getNormalBounds(), max: w.isMaximized() }); } catch (e) { } }

let prefs = readJson("prefs.json", { tray: true, trayHint: false });
const savePrefs = () => writeJson("prefs.json", prefs);

function host(u) { try { return new URL(u).hostname; } catch (e) { return ""; } }
// 🔒 links that leave the app: web, mail and phone only (never file:, ms-...: or other handlers a page could abuse)
function openOut(u) { try { if (["https:", "http:", "mailto:", "tel:"].includes(new URL(String(u)).protocol)) return shell.openExternal(String(u)); } catch (e) { } return Promise.resolve(); }
// 🔒 the bridge (preload.js) answers the On IT pages only - not a sign-in page, a router's web admin or anything else a window shows
function fromApp(e) {
  try {
    const f = e && e.senderFrame;
    if (!f || f.parent) return false;   // the top page only, never an inner frame
    const u = new URL(f.url);
    return (u.protocol === "https:" && u.hostname === SITE && u.pathname.startsWith("/contacts")) || (u.protocol === "file:" && u.pathname.endsWith("/offline.html"));
  } catch (x) { return false; }
}
{
  const h0 = ipcMain.handle.bind(ipcMain), on0 = ipcMain.on.bind(ipcMain);
  ipcMain.handle = (ch, fn) => h0(ch, (e, ...a) => { if (!fromApp(e)) throw new Error("not allowed"); return fn(e, ...a); });
  ipcMain.on = (ch, fn) => on0(ch, (e, ...a) => { if (fromApp(e)) fn(e, ...a); });
}
ipcMain.handle("link-take", () => { const l = linkWait && Date.now() - linkAt < 120000 ? linkWait : null; linkWait = null; return l; });
function inApp(u) { const h = host(u); return h === SITE || AUTH.some(r => r.test(h)); }

let win = null, cmdWin = null, tray = null, quitting = false;

function wire(w) {
  w.webContents.setUserAgent(UA());
  // new windows: sign-in popups stay in the app, the app's own pages open as app windows, the rest opens outside
  w.webContents.setWindowOpenHandler(({ url }) => {
    if (AUTH.some(r => r.test(host(url)))) return { action: "allow", overrideBrowserWindowOptions: { width: 520, height: 700, autoHideMenuBar: true, parent: w, webPreferences: { contextIsolation: true, sandbox: true, nodeIntegration: false } } };
    if (host(url) === SITE) {
      if (/\/cmd\.html/.test(url)) { openCommand(); return { action: "deny" }; }
      return { action: "allow", overrideBrowserWindowOptions: { width: 1100, height: 800, autoHideMenuBar: true, icon: ICON, webPreferences: webPrefs() } };
    }
    openOut(url);
    return { action: "deny" };
  });
  w.webContents.on("will-navigate", (e, url) => { if (!inApp(url)) { e.preventDefault(); openOut(url); } });
  // no connection: a page with "try again"
  w.webContents.on("did-fail-load", (e, code, desc, url, main) => { if (main && code !== -3) w.loadFile(path.join(__dirname, "offline.html")); });
}

const webPrefs = () => ({ contextIsolation: true, sandbox: true, spellcheck: false, preload: path.join(__dirname, "preload.js") });

function create() {
  const st = readJson("window.json", { width: 1280, height: 860 });
  win = new BrowserWindow({
    ...st, minWidth: 380, minHeight: 500, title: "On IT", backgroundColor: "#0D1117",
    icon: ICON, autoHideMenuBar: false, show: false, webPreferences: webPrefs()
  });
  if (st.max) win.maximize();
  // started with Windows (--hidden): stays in the tray
  win.once("ready-to-show", () => { if (!(process.argv.includes("--hidden") && prefs.tray)) win.show(); });
  wire(win);
  // the screens come from the site: never start from an old copy kept on this PC
  session.defaultSession.clearCache().catch(() => { }).then(() => win.loadURL(HOME));
  ["resize", "move"].forEach(ev => win.on(ev, () => saveState(win, "window.json")));
  // closing hides to the tray (the agent and the notifications keep working); "יציאה" really quits
  win.on("close", e => {
    saveState(win, "window.json");
    if (quitting || !prefs.tray || !tray) return;
    e.preventDefault();
    win.hide();
    if (!prefs.trayHint) {
      prefs.trayHint = true; savePrefs();
      try { new Notification({ title: "On IT ממשיכה לעבוד ברקע", body: "האייקון ליד השעון פותח אותה. יציאה מלאה: קליק ימני על האייקון ← יציאה.", icon: ICON }).show(); } catch (err) { }
    }
  });
}

function showMain() { if (!win) return; if (win.isMinimized()) win.restore(); win.show(); win.focus(); }

function openCommand() {
  if (cmdWin && !cmdWin.isDestroyed()) { if (cmdWin.isMinimized()) cmdWin.restore(); cmdWin.show(); cmdWin.focus(); return; }
  const st = readJson("command.json", { width: 1600, height: 950, max: true });
  cmdWin = new BrowserWindow({
    ...st, minWidth: 900, minHeight: 600, title: "On IT – מסך פיקוד", backgroundColor: "#0D1117",
    icon: ICON, autoHideMenuBar: true, show: false, webPreferences: webPrefs()
  });
  if (st.max) cmdWin.maximize();
  cmdWin.once("ready-to-show", () => cmdWin.show());
  wire(cmdWin);
  cmdWin.loadURL(CMD);
  ["resize", "move", "close"].forEach(ev => cmdWin.on(ev, () => saveState(cmdWin, "command.json")));
  cmdWin.on("closed", () => { cmdWin = null; });
}

// Platform management (a.html / s.html) in one reusable app window.
let platWin = null;
function openPlatform(page) {
  const url = HOME + page;
  if (platWin && !platWin.isDestroyed()) { platWin.loadURL(url); if (platWin.isMinimized()) platWin.restore(); platWin.show(); platWin.focus(); return; }
  const st = readJson("platform.json", { width: 1200, height: 860 });
  platWin = new BrowserWindow({ ...st, minWidth: 700, minHeight: 500, title: "On IT – ניהול הפלטפורמה", backgroundColor: "#0D1117",
    icon: ICON, autoHideMenuBar: true, show: false, webPreferences: webPrefs() });
  if (st.max) platWin.maximize();
  platWin.once("ready-to-show", () => platWin.show());
  wire(platWin);
  platWin.loadURL(url);
  ["resize", "move", "close"].forEach(ev => platWin.on(ev, () => saveState(platWin, "platform.json")));
  platWin.on("closed", () => { platWin = null; });
}

// A command for the main window's page (new ticket, go to a tab, open a ticket…)
function toMain(cmd, arg) { showMain(); if (win) win.webContents.send("onit-cmd", { cmd, arg }); }

// ------------------------------------------------------------------ 🌐 a device's web admin, logged in from the network table
// A window of its own (own session), the login form filled and submitted once; HTTP basic auth answered once;
// the self-signed certificate of a device on the local network accepted (that window only).
const FILL = (() => { try { return fs.readFileSync(path.join(__dirname, "admin-fill.js"), "utf8").replace(/^\/\/.*\n/gm, ""); } catch (e) { return ""; } })();
const adminWins = new Set();
// 🔐 Tailscale, as on the phone: switched on when a device's admin page is out of reach, and off again when the last admin
// window is closed - only when this app switched it on (a Tailscale the user keeps on stays on).
const TS = require("./tailscale");
const adminHost = new Map();   // the device each admin window was opened for: its certificate is accepted (175.16.x is not a "private" range)
let tsByUs = false;
function tsDone() { if (tsByUs && !adminWins.size) { tsByUs = false; TS.down().catch(() => { }); } }
const TS_MSG = {
  "no-tailscale": "Tailscale לא מותקן במחשב הזה. מתקינים אותו פעם אחת מ-tailscale.com/download ומתחברים עם אותו חשבון שבטלפון.",
  "ts-login": "Tailscale מותקן אבל לא מחובר לחשבון. פותחים את Tailscale (ליד השעון) ומתחברים פעם אחת עם אותו חשבון שבטלפון.",
  "ts-up": "Tailscale לא הצליח להתחבר.",
  "ts-unreachable": "Tailscale מחובר, אבל הכתובת לא עונה: המכשיר כבוי, או שמחשב הסוכן באתר לא משתף את הרשת (subnet route) כרגע."
};
const tsPage = (title, text) => "data:text/html;charset=utf-8," + encodeURIComponent(`<html dir="rtl"><body style="font-family:Segoe UI,Arial;background:#0D1117;color:#E6EDF3;display:flex;align-items:center;justify-content:center;height:100vh;margin:0"><div style="max-width:560px;text-align:center;line-height:1.7"><div style="font-size:44px">🔐</div><h2>${title}</h2><div style="color:#8B949E">${text}</div></div></body></html>`);
const privHost = h => /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|127\.|169\.254\.)/.test(h) || !h.includes(".");
// 🔑 Several logins (the network table's, then the organisation's default passwords): each is filled and submitted once; a login
// form still on screen 5 s later = wrong, the next one is tried. None fits -> a bar in the page to pick one again or type another.
const HAS_PW = "(function(){function v(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)}function has(d,k){if(!d||k>4)return false;if(Array.prototype.some.call(d.querySelectorAll('input'),function(e){return v(e)&&(e.type==='password'||(/^(text|)$/i.test(e.type||'')&&/pass|pwd|psw/i.test((e.name||'')+' '+(e.id||'')+' '+(e.placeholder||''))))}))return true;var f=d.querySelectorAll('iframe,frame');for(var i=0;i<f.length;i++){try{if(has(f[i].contentDocument,k+1))return true}catch(x){}}return false}return has(document,0)})()";
function pickBar(logins, tried) {
  // runs in the device's page: the same fill function, with the chosen / typed password
  return "(function(L,FILL){if(document.getElementById('onitPick'))return;var b=document.createElement('div');b.id='onitPick';" +
    "b.style.cssText='position:fixed;top:0;left:0;right:0;z-index:2147483647;background:#0D1117;color:#fff;font:14px Arial;padding:8px;direction:rtl;display:flex;gap:6px;align-items:center;flex-wrap:wrap';" +
    "b.innerHTML='\uD83D\uDD11 " + tried + " \u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05DC\u05D0 \u05D4\u05EA\u05D0\u05D9\u05DE\u05D5 \u2013 \u05D1\u05D7\u05E8 \u05D0\u05D5 \u05D4\u05E7\u05DC\u05D3:';" +
    "var s=document.createElement('select');L.forEach(function(x,i){var o=document.createElement('option');o.value=i;o.textContent=(x.u||'admin')+' \u00B7 \u05E1\u05D9\u05E1\u05DE\u05D4 '+(i+1);s.appendChild(o)});" +
    "var o2=document.createElement('option');o2.value='-1';o2.textContent='\u05D0\u05D7\u05E8\u05EA\u2026';s.appendChild(o2);" +
    "var u=document.createElement('input');u.placeholder='admin';u.style.cssText='width:90px;direction:ltr';var p=document.createElement('input');p.type='password';p.style.cssText='direction:ltr';p.placeholder='\u05E1\u05D9\u05E1\u05DE\u05D4';" +
    "var g=document.createElement('button');g.textContent='\u05DB\u05E0\u05D9\u05E1\u05D4';var x=document.createElement('button');x.textContent='\u2715';" +
    "function sync(){var i=+s.value;u.style.display=p.style.display=i<0?'':'none'}s.onchange=sync;sync();" +
    "g.onclick=function(){var i=+s.value,U=i<0?(u.value||'admin'):(L[i].u||'admin'),P=i<0?p.value:L[i].p;if(!P)return;FILL(U,P,true)};x.onclick=function(){b.remove()};" +
    "[s,u,p,g,x].forEach(function(e){b.appendChild(e)});document.body.appendChild(b)})(" + JSON.stringify(logins) + "," + FILL.trim() + ")";
}
ipcMain.handle("admin-open", async (e, o) => {
  const url = String((o && o.url) || "");
  if (!/^https?:\/\//i.test(url)) return false;
  let host = "", port = 80;
  try { const u = new URL(url); host = u.hostname; port = Number(u.port) || (u.protocol === "https:" ? 443 : 80); } catch (x) { return false; }
  const logins = (Array.isArray(o && o.logins) && o.logins.length ? o.logins : [{ u: String((o && o.user) || ""), p: String((o && o.pass) || "") }])
    .filter(x => x && x.p).map(x => ({ u: String(x.u || "admin"), p: String(x.p) }));
  const w = new BrowserWindow({ width: 1240, height: 880, title: "🌐 " + String((o && o.title) || url), icon: ICON, autoHideMenuBar: true, backgroundColor: "#ffffff",
    webPreferences: { partition: "persist:devadmin", contextIsolation: true, sandbox: true, nodeIntegration: false } });
  const wid = w.webContents.id; adminWins.add(wid); adminHost.set(wid, host);
  let idx = -1, started = false, authTries = 0, timer = null;
  const frames = () => w.isDestroyed() ? [] : w.webContents.mainFrame.framesInSubtree;
  const run = js => Promise.all(frames().map(f => f.executeJavaScript(js).catch(() => null)));
  const attempt = i => {
    if (!FILL || w.isDestroyed()) return;
    idx = i;
    const L = logins[i];
    run(FILL.trim() + "(" + JSON.stringify(L.u) + "," + JSON.stringify(L.p) + ",true)");
    clearTimeout(timer);
    timer = setTimeout(async () => {   // still a login form = that password did not fit
      if (w.isDestroyed()) return;
      const r = await run(HAS_PW);
      if (!r.some(Boolean)) return;   // logged in
      if (idx + 1 < logins.length) attempt(idx + 1);
      else run(pickBar(logins, logins.length));
    }, 5000);
  };
  w.webContents.on("did-finish-load", () => setTimeout(async () => {
    if (w.isDestroyed()) return;
    if (!started) {
      const r = await run(HAS_PW);
      if (!r.some(Boolean)) return;   // no login form (yet) - wait for the next page
      started = true;
      if (logins.length) attempt(0); else run(pickBar([], 0));
    } else if (idx >= logins.length - 1) {
      const r = await run(HAS_PW);
      if (r.some(Boolean)) run(pickBar(logins, logins.length));   // a new page after the last try: the bar again
    }
  }, 600));
  // HTTP basic auth: each login once, in order
  w.webContents.on("login", (ev, det, auth, cb) => { ev.preventDefault(); const L = logins[authTries++]; if (L) cb(L.u, L.p); else cb(); });
  w.webContents.setWindowOpenHandler(({ url: u }) => { w.loadURL(u); return { action: "deny" }; });
  w.on("closed", () => { clearTimeout(timer); adminWins.delete(wid); adminHost.delete(wid); tsDone(); });
  // out of reach from here (this PC is outside the client's network): Tailscale is switched on, then the page opens
  const reach = () => monTcp(host, port).then(r => !!r.ok, () => false);
  let ts = { ok: true, ts: false };
  // 1.9.10: a device in this PC's own network is opened directly - Tailscale is for addresses outside it only
  const local = TS.sameNet(host, os.networkInterfaces());
  if (local) {
    if (!(await reach())) w.loadURL(tsPage("פותח את " + host + "…", "הכתובת ברשת המקומית של המחשב הזה, אבל פורט " + port + " עדיין לא ענה. מנסה לפתוח את ממשק הניהול ישירות (בלי Tailscale).")).catch(() => { });
    w.loadURL(url).catch(() => { if (!w.isDestroyed()) w.loadURL(tsPage("אין תשובה מ-" + host, "המכשיר נמצא ברשת המקומית של המחשב הזה, אבל ממשק הניהול שלו לא עונה בפורט " + port + ": המכשיר כבוי, אין לו ממשק ניהול בדפדפן, או שהוא בפורט אחר.")).catch(() => { }); });
    return { ok: true, ts: false, started: false };
  }
  if (!(await reach())) {
    w.loadURL(tsPage("מתחבר דרך Tailscale…", "הכתובת " + host + " לא נגישה מהמחשב הזה. מפעיל את Tailscale ופותח את ממשק הניהול.")).catch(() => { });
    ts = await TS.ensure({ reach });
    if (ts.started) tsByUs = true;
    if (w.isDestroyed()) { tsDone(); return { ok: false, err: "closed" }; }
    if (!ts.ok) { w.loadURL(tsPage("לא ניתן להגיע ל-" + host, (TS_MSG[ts.err] || ts.err) + (ts.detail ? "<br><span dir=ltr>" + String(ts.detail).replace(/[<>&]/g, "") + "</span>" : ""))).catch(() => { }); return { ok: false, err: ts.err, msg: TS_MSG[ts.err] || "" }; }
  }
  w.loadURL(url).catch(() => { });
  return { ok: true, ts: !!ts.ts, started: !!ts.started };
});
app.on("certificate-error", (ev, wc, url, err, cert, cb) => {
  // 1.9.19: a window with its own answer (the hidden window of a diagnosis / a device investigation accepts the device's
  // self-signed certificate) has already called the callback - it is one-time, and a second call here threw
  // "One-time callback was called more than once" (an error box on the agent PC at every https device).
  if (ev.defaultPrevented) return;
  let h = ""; try { h = new URL(url).hostname; } catch (x) { }
  try { if (adminWins.has(wc.id) && (privHost(h) || adminHost.get(wc.id) === h)) { ev.preventDefault(); cb(true); } else cb(false); } catch (x) { /* answered elsewhere */ }
});

// ------------------------------------------------------------------ local agent: the client list file on this PC
let agent = readJson("agent.json", { file: "", table: "", on: false, netFile: "" });
// 📡 the network table may live in its own file (Excel / CSV / Access); "" = the client file itself
const netFileOf = () => agent.netFile || agent.file;
let agentState = { status: "off", text: "כבוי", at: 0, count: 0 };
let lastMtime = 0, netMtime = 0, watchTimer = null, debounce = null;

function setAgentState(s) {
  agentState = { ...agentState, ...s };
  [win, cmdWin].forEach(w => { if (w && !w.isDestroyed()) w.webContents.send("onit-agent-state", agentState); });
  buildTray();
}

const { readClients, accessTables, accessSources } = require("./clients-file");

async function agentRead(reason) {
  if (!agent.file) return null;
  try {
    const data = await readClients(agent.file, agent.table);
    lastMtime = fs.statSync(agent.file).mtimeMs;
    if (agent.on && win && !win.isDestroyed()) win.webContents.send("onit-agent-rows", { ...data, file: path.basename(agent.file), reason });
    return data;
  } catch (e) {
    setAgentState({ status: "error", text: "קריאת הקובץ נכשלה: " + String(e.message || e).slice(0, 160), at: Date.now() });
    return null;
  }
}

// 🔑 1.9.31: a MAC corrected in the Access file (a card, a form) gets its clean key ("MAC_מפתח") again before the file is read.
// Only after a change of the file, never in a loop: the read that follows takes the file's time as it is after this write.
async function rekeyFiles() {
  for (const f of [...new Set([agent.file, agent.netFile].filter(x => x && /\.(accdb|mdb)$/i.test(x)))]) {
    try {
      const r = await require("./access-write").rekeyMacs(f);
      if (r && r.error && r.error !== "noprov") console.log("rekey " + path.basename(f) + ": " + r.error);
      if (f === agent.netFile) { try { netMtime = fs.statSync(f).mtimeMs; } catch (e) { } }
    } catch (e) { console.log("rekey: " + String(e.message || e)); }
  }
}

// Excel saves through temporary files, so the file is polled (every 5 s) rather than watched.
function agentWatch() {
  if (watchTimer) clearInterval(watchTimer);
  watchTimer = null;
  if (!agent.on || !agent.file) { setAgentState({ status: "off", text: "כבוי" }); return; }
  watchTimer = setInterval(() => {
    let m = 0;
    try { m = fs.statSync(agent.file).mtimeMs; } catch (e) { setAgentState({ status: "error", text: "הקובץ לא נמצא: " + agent.file }); return; }
    // 📡 a separate network-table file: its save also re-runs the upload (only changed records go up)
    let nm = 0;
    if (agent.netFile) { try { nm = fs.statSync(agent.netFile).mtimeMs; } catch (e) { nm = netMtime; } }
    if (m === lastMtime && nm === netMtime) return;
    lastMtime = m; netMtime = nm;
    clearTimeout(debounce);
    debounce = setTimeout(async () => { await rekeyFiles(); agentRead("change"); }, 8000);   // let the save finish
  }, 5000);
}

ipcMain.handle("agent-get", () => ({ ...agent, state: agentState }));
/** The sheets (Excel) / tables (Access) of a file; a CSV has one. */
async function fileTables(file) {
  const ext = path.extname(file).toLowerCase();
  if (ext === ".accdb" || ext === ".mdb") return accessSources(file);   // tables + saved queries (1.9.26)
  const XLSX = require("xlsx"); return XLSX.read(fs.readFileSync(file), { type: "buffer", bookSheets: true }).SheetNames;
}
async function chooseFile(title) {
  const r = await dialog.showOpenDialog(win, {
    title, properties: ["openFile"],
    filters: [{ name: "Excel / Access / CSV", extensions: ["xlsx", "xlsm", "xls", "csv", "accdb", "mdb"] }]
  });
  if (r.canceled || !r.filePaths[0]) return null;
  const file = r.filePaths[0];
  try { return { file, tables: await fileTables(file) }; } catch (e) { return { file, error: String(e.message || e) }; }
}
ipcMain.handle("agent-choose", () => chooseFile("בחירת קובץ הלקוחות"));
// 📡 the network table from another file (Excel sheet / Access table / CSV)
ipcMain.handle("agent-net-choose", () => chooseFile("בחירת הקובץ של טבלת הרשת (MAC)"));
ipcMain.handle("agent-net-set", (e, file) => {
  agent = { ...agent, netFile: String(file || "") }; writeJson("agent.json", agent); netMtime = 0;
  return true;
});
ipcMain.handle("agent-preview", async (e, file, table) => {
  try { const d = await readClients(file, table); return { headers: d.headers, rows: d.rows.slice(0, 5), count: d.rows.length }; }
  catch (err) { return { error: String(err.message || err) }; }
});
// 📡 the network table, whole (MAC -> owner, house, extension, Wi-Fi...): from its own file, or another table of the client file
ipcMain.handle("agent-table", async (e, table, file) => {
  const f = String(file || "") || netFileOf();
  if (!f || !table) return { error: "no file / table" };
  try { const d = await readClients(f, table); return { headers: d.headers, rows: d.rows, table: d.table }; }
  catch (err) { return { error: String(err.message || err) }; }
});
ipcMain.handle("agent-tables", async (e, file) => {
  const f = String(file || "") || agent.file;
  if (!f) return [];
  try { return await fileTables(f); } catch (err) { return []; }
});
ipcMain.handle("agent-set", (e, cfg) => {
  agent = { ...agent, file: String(cfg.file || ""), table: String(cfg.table || ""), on: !!cfg.on };
  writeJson("agent.json", agent);
  lastMtime = 0;
  agentWatch();
  if (agent.on) agentRead("settings");
  return true;
});
ipcMain.handle("agent-now", () => agentRead("manual").then(d => !!d));
// 🗺️ the router map (also inside a Google Drive folder): MAC -> the apartments / residents behind that router.
// Polled like the client file; on every save the page re-uploads the network records (netRecs).
const { readRouterMap } = require("./router-map");
const { readAccessMap } = require("./access-map");   // 1.9.28: the map straight out of the Access file (network points + residents)
let rmap = readJson("routermap.json", { files: [], on: false });
if (!Array.isArray(rmap.files)) rmap = { files: rmap.file ? [rmap.file] : [], on: !!rmap.on };   // 1.7.7 kept one file
let rmapMtimes = {}, rmapTimer = null, rmapDebounce = null;
const cleanFiles = a => [...new Set((Array.isArray(a) ? a : []).map(f => String(f || "").trim()).filter(Boolean))];
/** Every map file, in order: the blocks (each with its file), per-file counts and errors; a MAC twice - the first file wins. */
async function rmapReadAll(files) {
  const blocks = [], perFile = [], errors = [], seen = new Map();
  for (const f of cleanFiles(files)) {
    const name = path.basename(f);
    try {
      const bs = /\.(accdb|mdb)$/i.test(f) ? await readAccessMap(f) : readRouterMap(f); let n = 0;
      for (const b of bs) {
        if (seen.has(b.key)) { errors.push({ file: name, error: `${b.mac} כבר מופיע ב-${seen.get(b.key)} – נלקח משם` }); continue; }
        seen.set(b.key, name); blocks.push({ ...b, file: name }); n++;
      }
      perFile.push({ file: f, name, count: n });
      try { rmapMtimes[f] = fs.statSync(f).mtimeMs; } catch (e) { }
    } catch (e) { perFile.push({ file: f, name, count: 0, error: true }); errors.push({ file: name, error: String(e.message || e).slice(0, 200) }); }
  }
  return { files: cleanFiles(files), blocks, perFile, errors };
}
function rmapWatch() {
  if (rmapTimer) clearInterval(rmapTimer);
  rmapTimer = null;
  if (!rmap.on || !rmap.files.length) return;
  rmapTimer = setInterval(() => {
    let changed = false;
    for (const f of rmap.files) {
      let m = 0;
      try { m = fs.statSync(f).mtimeMs; } catch (e) { continue; }   // Drive not synced yet / file moved: try again later
      if (m !== rmapMtimes[f]) { rmapMtimes[f] = m; changed = true; }
    }
    if (!changed) return;
    clearTimeout(rmapDebounce);
    rmapDebounce = setTimeout(() => { if (win && !win.isDestroyed()) win.webContents.send("onit-map-changed", { at: Date.now() }); }, 8000);
  }, 5000);
}
ipcMain.handle("map-get", () => ({ files: [...rmap.files], on: rmap.on, file: rmap.files[0] || "" }));
ipcMain.handle("map-choose", async () => {
  const r = await dialog.showOpenDialog(win, { title: "בחירת מפות נתבים (Excel / Access) – אפשר כמה", properties: ["openFile", "multiSelections"], filters: [{ name: "Excel / Access", extensions: ["xlsx", "xlsm", "xls", "accdb", "mdb"] }] });
  return r.canceled || !r.filePaths.length ? null : r.filePaths;
});
ipcMain.handle("map-preview", (e, files) => rmapReadAll(Array.isArray(files) ? files : [files]));
ipcMain.handle("map-set", (e, cfg) => {
  const c = cfg || {};
  rmap = { files: cleanFiles(Array.isArray(c.files) ? c.files : [c.file]), on: !!c.on };
  writeJson("routermap.json", rmap);
  rmapMtimes = {}; rmapWatch();
  return true;
});
ipcMain.handle("map-read", () => (rmap.on ? rmapReadAll(rmap.files) : { off: true }));
// 💾 a table into an Access file on this PC (built when missing; rows updated by the key). file "" = choose; "agent" = the client file.
ipcMain.handle("access-choose", async () => {
  const r = await dialog.showOpenDialog(win, { title: "בחירת קובץ Access", properties: ["openFile"], filters: [{ name: "Access", extensions: ["accdb", "mdb"] }] });
  return r.canceled || !r.filePaths[0] ? null : r.filePaths[0];
});
ipcMain.handle("access-open", async (e, file) => {
  const f = file === "agent" ? agent.file : String(file || "");
  if (!/\.(accdb|mdb)$/i.test(f) || !fs.existsSync(f)) return "nofile";
  return shell.openPath(f);   // "" = opened
});
ipcMain.handle("access-agent-file", () => agent.file || "");
// 📂 1.9.28: a device's MAC opens the Access file on the form that shows it (the network-table file, the client file or an Access router map)
ipcMain.handle("access-show", async (e, mac) => {
  try {
    // the file with the network data first (the network table's, a router map), the client file last - it may be an older file without the pages
    const file = [relFile, agent.netFile].concat(rmap.files || []).concat([agent.file]).map(f => String(f || "")).find(f => /\.(accdb|mdb)$/i.test(f) && fs.existsSync(f));
    if (!file) return { error: "nofile" };
    return { ...(await require("./access-show").showInAccess(file, String(mac || ""))), file: path.basename(file) };
  } catch (err) { return { error: String(err.message || err) }; }
});
// 👤 1.9.29: the client's panel - everything the Access file holds about one client (read here, when the card opens; never uploaded)
let relFile = "";   // the Access file the last client was found in: "open the card in Access" opens that one
const accFile = () => [relFile, agent.file, agent.netFile].concat(rmap.files || []).map(f => String(f || "")).find(f => /\.(accdb|mdb)$/i.test(f) && fs.existsSync(f));
ipcMain.handle("access-related", async (e, who) => {
  try {
    // every Access file this PC knows (the client file, the network table's, the router maps'): the first one that holds the client
    // (1.9.30 - the client file alone was read, and an older client file hid what the newer Access file says)
    const files = [...new Set([agent.file, agent.netFile].concat(rmap.files || []).map(f => String(f || "")).filter(f => /\.(accdb|mdb)$/i.test(f) && fs.existsSync(f)))];
    if (!files.length) return { error: "nofile" };
    const w = { name: String((who && who.name) || ""), phone: String((who && who.phone) || "") };
    let last = null;
    for (const f of files) {
      try { const r = await require("./access-related").readRelated(f, w); last = { ...r, file: path.basename(f) }; if (r.found) { relFile = f; return last; } }
      catch (err) { last = last || { error: String(err.message || err), file: path.basename(f) }; }
    }
    return { ...last, file: files.map(f => path.basename(f)).join(", ") };
  } catch (err) { return { error: String(err.message || err) }; }
});
ipcMain.handle("access-show-row", async (e, row) => {
  try {
    const file = accFile(); if (!file) return { error: "nofile" };
    const sh = require("./access-show"), plan = sh.showRowPlan(row && row.table, row && row.key, row && row.value);
    if (!plan) return { error: "noforms" };
    return { ...(await sh.showInAccess(file, "", plan)), file: path.basename(file) };
  } catch (err) { return { error: String(err.message || err) }; }
});
ipcMain.handle("access-write", async (e, spec) => {
  try {
    const s = spec || {};
    const file = s.file === "agent" ? agent.file : String(s.file || "");
    if (!/\.(accdb|mdb)$/i.test(file) || !fs.existsSync(file)) return { error: "nofile" };
    const r = await require("./access-write").writeAccessTable({ ...s, file });
    // read the file again (as it is on the disk): is the table really there, and which tables it has
    let tables = [];
    try { tables = await accessTables(file); } catch (err) { }
    return { ...r, file, tables, verified: tables.includes(String(s.table || "")) };
  } catch (err) { return { error: String(err.message || err) }; }
});
// 🔗 1.9.21: our tables related to a table of the user's own in the same file (no referential integrity) + a query of the matches
ipcMain.handle("access-relate", async (e, spec) => {
  try {
    const s = spec || {};
    const file = s.file === "agent" ? agent.file : String(s.file || "");
    if (!/\.(accdb|mdb)$/i.test(file) || !fs.existsSync(file)) return { error: "nofile" };
    const ok = x => x && typeof x.table === "string" && x.table && typeof x.col === "string" && x.col;
    if (!ok(s.parent) || !Array.isArray(s.tables) || !s.tables.length || !s.tables.every(ok)) return { error: "bad-args" };
    const keyCol = typeof s.parent.keyCol === "string" && /^[^\[\]!.`]{1,40}$/.test(s.parent.keyCol) ? s.parent.keyCol : "";
    return await require("./access-write").relateTables({ file, parent: { table: s.parent.table, col: s.parent.col, ...(keyCol ? { keyCol } : {}) },
      tables: s.tables.slice(0, 4).map(x => ({ table: x.table, col: x.col, query: String(x.query || "") })) });
  } catch (err) { return { error: String(err.message || err) }; }
});
ipcMain.on("agent-state", (e, s) => setAgentState(s));
ipcMain.on("open-command", () => openCommand());
ipcMain.on("open-platform", (e, page) => openPlatform(/^(a\.html(\?tab=[a-z]+)?|s\.html|plan\.html)$/.test(String(page)) ? String(page) : "a.html"));
ipcMain.on("open-ticket", (e, id) => toMain("ticket", String(id || "")));
ipcMain.on("main-cmd", (e, c) => toMain(String(c && c.cmd || ""), c && c.arg));
// ------------------------------------------------------------------ 🛰️ monitoring agent: pings / TCP checks of the devices on this PC's network
// The page (desk.js) hands the devices assigned to this PC; the results go back to it, and it writes the status to the team cloud.
const net = require("net");
const os = require("os");
const { execFile } = require("child_process");
let monList = [], monTimer = null, monBusy = false;
const HOST_OK = /^[A-Za-z0-9.\-:\[\]]{1,253}$/;   // an IP / a host name only - never passed through a shell

function monPing(host) {
  return new Promise(res => {
    const t0 = Date.now();
    execFile("ping", process.platform === "win32" ? ["-n", "1", "-w", "1500", host] : ["-c", "1", "-W", "2", host],
      { timeout: 5000, windowsHide: true }, (err, out) => {
        const s = String(out || "");
        const ok = /ttl[=:]/i.test(s);   // "TTL=" in every Windows language (an "unreachable" reply has none)
        const m = s.match(/[=<]\s*(\d+(?:\.\d+)?)\s*ms/i);
        res({ ok, ms: ok ? (m ? Math.round(+m[1]) : Date.now() - t0) : 0 });
      });
  });
}
function monTcp(host, port) {
  return new Promise(res => {
    const t0 = Date.now();
    const s = net.connect({ host, port, timeout: 2500 });
    const done = ok => { s.destroy(); res({ ok, ms: ok ? Date.now() - t0 : 0 }); };
    s.on("connect", () => done(true)); s.on("timeout", () => done(false)); s.on("error", () => done(false));
  });
}
// ---- 🔌 the MAC table of a managed switch, over SNMP v2c (read only). A device followed by its MAC address (a kibbutz member's
// router on the central switch) is "up" while the switch still sees that MAC on one of its ports - whatever its IP address is.
// Standard tables: Q-BRIDGE-MIB dot1qTpFdbPort (per VLAN), or BRIDGE-MIB dot1dTpFdbPort; port names from IF-MIB ifName.
const OID_QFDB = "1.3.6.1.2.1.17.7.1.2.2.1.2", OID_FDB = "1.3.6.1.2.1.17.4.3.1.2", OID_BPIF = "1.3.6.1.2.1.17.1.4.1.2", OID_IFNAME = "1.3.6.1.2.1.31.1.1.1.1";
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
function snmpWalk(session, oid) {
  const snmp = require("net-snmp");
  return new Promise((res, rej) => {
    const out = [];
    session.subtree(oid, 40, vbs => { for (const vb of vbs) if (!snmp.isVarbindError(vb)) out.push(vb); }, err => err ? rej(err) : res(out));
  });
}
/** [{ mac: "AA:BB:CC:DD:EE:FF", port: "port12", vlan: 10, ip }] - every MAC address the switch sees now. */
// 🔐 a Forti read over SSH: "community" = "ssh:<user>"; the password stays on this PC only, encrypted by Windows (safeStorage)
function fortiPass(host, user, set) {
  const { safeStorage } = require("electron");
  const all = readJson("forti.json", {}), k = String(host) + "|" + String(user);
  if (set !== undefined) {
    if (!set) delete all[k];
    else all[k] = safeStorage.isEncryptionAvailable() ? "e:" + safeStorage.encryptString(String(set)).toString("base64") : "p:" + Buffer.from(String(set)).toString("base64");
    writeJson("forti.json", all); return "";
  }
  const v = all[k] || "";
  try { return v.startsWith("e:") ? safeStorage.decryptString(Buffer.from(v.slice(2), "base64")) : v.startsWith("p:") ? Buffer.from(v.slice(2), "base64").toString() : ""; } catch (e) { return ""; }
}
async function fortiSshRead(host, user, opts) {
  const pass = fortiPass(host, user);
  if (!pass) throw new Error("no-pass");
  const rows = await require("./forti-ssh").fortiRead(String(host), String(user), pass, opts);
  const arp = await arpTable().catch(() => ({})), ipOf = {};
  for (const ip of Object.keys(arp)) ipOf[macKey(arp[ip])] = ip;
  // live: in the Forti's ARP table / on a FortiSwitch port now (a DHCP lease alone is not). When the Forti gave no ARP at all
  // (no permission for it), a lease is all there is and counts as before.
  const anyArp = rows.some(r => r.arp || r.sw);
  return rows.map(r => ({ mac: r.mac, port: r.port || "forti", vlan: r.vlan || 0, ip: r.ip || ipOf[macKey(r.mac)] || "", live: anyArp ? !!(r.arp || r.sw) : true, proof: anyArp,
    name: String(r.name || "").slice(0, 60), vendor: String(r.vendor || "").slice(0, 40), os: String(r.os || "").trim().slice(0, 40) })).slice(0, 4000);
}
// 🔌 the Forti this PC last read with a user and password: asked by MAC when a device answers nothing on its address.
// One read serves every device for 5 minutes (a login on the Forti each time - not one per device, not one per minute).
// 1.9.11: every Forti this PC has a saved user for is asked (a site with two firewalls), each read once in 5 minutes.
const FM = require("./forti-many");
let fortiLast = readJson("forti-last.json", null);
const fortiErrs = {};   // "host|user" -> why its last read failed (1.9.34: said when a device is not found)
const fortiTbls = {};   // "host|user" -> { at, p }
function fortiKnown() {
  const all = FM.known(readJson("forti.json", {}));
  if (fortiLast && fortiLast.host && fortiLast.user && !all.some(f => f.host === fortiLast.host && f.user === fortiLast.user)) all.unshift(fortiLast);
  return all;
}
function fortiTable(f) {
  const k = f.host + "|" + f.user, c = fortiTbls[k];
  if (!c || Date.now() - c.at > 5 * 60000)
    fortiTbls[k] = { at: Date.now(), p: fortiSshRead(f.host, f.user).then(rows => { const m = {}; for (const r of rows) m[macKey(r.mac)] = r; delete fortiErrs[k]; return m; }).catch(e => { fortiErrs[k] = String((e && e.message) || e).slice(0, 80); return null; }) };
  return fortiTbls[k].p;
}
function fortiSeen(mac) {
  const all = fortiKnown();
  if (!all.length) return Promise.resolve(undefined);
  // a lease-only table (no ARP from the Forti) cannot prove a device is connected: it still gives its address
  return Promise.all(all.map(f => fortiTable(f).then(t => { if (!t) return undefined; const r = t[macKey(mac)]; return r ? { ip: r.ip, live: !!(r.live && r.proof) } : null; })))
    .then(FM.merge);
}
async function fdbRead(host, community, opts) {
  if (!HOST_OK.test(String(host || "")) || !community) throw new Error("bad-args");
  if (String(community).startsWith("ssh:")) return fortiSshRead(host, String(community).slice(4), opts);
  const snmp = require("net-snmp");
  const session = snmp.createSession(String(host), String(community), { version: snmp.Version2c, timeout: 4000, retries: 1 });
  try {
    const tail = (vb, base) => vb.oid.slice(base.length + 1).split(".").map(Number);
    let rows = (await snmpWalk(session, OID_QFDB)).map(vb => { const t = tail(vb, OID_QFDB); return { vlan: t[0], mac: t.slice(1, 7), bp: Number(vb.value) }; });
    if (!rows.length) {
      rows = (await snmpWalk(session, OID_FDB)).map(vb => ({ vlan: 0, mac: tail(vb, OID_FDB).slice(0, 6), bp: Number(vb.value) }));
      // 🔀 1.9.17 Cisco: its MAC table is per VLAN - what was read above is VLAN 1 only. Every VLAN is read with the community
      // "name@vlan" (the port numbers too: they are per VLAN as well), and the rows carry their VLAN.
      const vlans = DINV.vlansOf(await snmpWalk(session, DINV.OID_VTP).catch(() => []));
      if (vlans.length > 1 || (vlans.length === 1 && vlans[0] !== 1)) {
        const per = [];
        for (const id of vlans) {
          const sv = snmp.createSession(String(host), String(community) + "@" + id, { version: snmp.Version2c, timeout: 3000, retries: 1 });
          try {
            const map = {};
            for (const vb of await snmpWalk(sv, OID_BPIF).catch(() => [])) map[tail(vb, OID_BPIF)[0]] = Number(vb.value);
            for (const vb of await snmpWalk(sv, OID_FDB).catch(() => [])) per.push({ vlan: id, mac: tail(vb, OID_FDB).slice(0, 6), bp: Number(vb.value), ifx: map[Number(vb.value)] || 0 });
          } finally { try { sv.close(); } catch (e) { /* closed */ } }
        }
        if (per.length) rows = per;   // nothing per VLAN (the switch does not take "name@vlan"): what VLAN 1 gave stays
      }
    }
    const bpIf = {}, ifName = {};
    for (const vb of await snmpWalk(session, OID_BPIF).catch(() => [])) bpIf[tail(vb, OID_BPIF)[0]] = Number(vb.value);
    for (const vb of await snmpWalk(session, OID_IFNAME).catch(() => [])) ifName[tail(vb, OID_IFNAME)[0]] = String(vb.value);
    const arp = await arpTable(), ipOf = {};
    for (const ip of Object.keys(arp)) ipOf[macKey(arp[ip])] = ip;
    return rows.filter(r => r.mac.length === 6 && r.bp > 0).map(r => {
      const mac = r.mac.map(b => b.toString(16).padStart(2, "0")).join(":").toUpperCase(), ifx = r.ifx || bpIf[r.bp] || r.bp;
      return { mac, port: ifName[ifx] || "port " + r.bp, vlan: r.vlan || 0, ip: ipOf[macKey(mac)] || "" };
    }).slice(0, 4000);
  } finally { try { session.close(); } catch (e) { } }
}
// 🔐 1.9.35: the Fortis kept on this PC - listed (never their passwords) and removed (one typed wrong was asked for ever)
ipcMain.handle("forti-list", () => FM.known(readJson("forti.json", {})));
ipcMain.handle("forti-del", (e, host, user) => {
  fortiPass(host, user, "");
  if (fortiLast && fortiLast.host === host && fortiLast.user === user) { fortiLast = null; writeJson("forti-last.json", null); }
  delete fortiTbls[host + "|" + user]; delete fortiErrs[host + "|" + user];
  return true;
});
ipcMain.handle("mon-fdb", async (e, host, community, pass) => {
  // a password typed now (here, or sent once from another screen) is kept on this PC and used for every later read
  if (pass && String(community).startsWith("ssh:") && HOST_OK.test(String(host || ""))) fortiPass(host, String(community).slice(4), pass);
  try {
    const rows = await fdbRead(host, community, { names: true });   // a read somebody asked for: with the devices' names
    if (String(community).startsWith("ssh:") && rows.length) {   // this Forti answers: it is the one asked by MAC from now on
      fortiLast = { host: String(host), user: String(community).slice(4) }; writeJson("forti-last.json", fortiLast);
      const m = {}; for (const r of rows) m[macKey(r.mac)] = r; fortiTbls[String(host) + "|" + String(community).slice(4)] = { at: Date.now(), p: Promise.resolve(m) };
    }
    // 1.9.12: the device's name / maker / system as the Forti knows them (they were read and dropped before)
    return { rows: rows.map(r => Object.assign({ mac: r.mac, port: r.port, vlan: r.vlan, ip: r.ip }, r.name ? { name: r.name } : {}, r.vendor ? { vendor: r.vendor } : {}, r.os ? { os: r.os } : {},
      r.proof && !r.live ? { lease: true } : {})) };   // 1.9.13: known from a DHCP lease only - not connected now
  } catch (err) { return { err: String(err && err.message || err).slice(0, 200) }; }
});
/** A device followed by its MAC: on the switch's table = up (and a ping to its address, when this PC knows it, gives the response time). */
// 🏷️ 1.9.14: the devices' names. Once an hour the periodic read also asks the Forti's device list (names of devices with a
// fixed address, maker); the names are remembered per Forti and handed with every result, so the list shows who a MAC is.
const swNames = {};   // "host|comm" -> { at, map: { MAC: { name, vendor } } }
async function monCheckMac(d, cache) {
  const key = d.swHost + "|" + d.swComm;
  if (!cache[key]) {
    const due = !swNames[key] || Date.now() - swNames[key].at > 3600000;
    cache[key] = fdbRead(d.swHost, d.swComm, due ? { names: true } : null).then(rows => {
      const m = {}; for (const r of rows) m[macKey(r.mac)] = r;
      const nm = (swNames[key] || (swNames[key] = { at: 0, map: {} }));
      if (due) nm.at = Date.now();
      for (const r of rows) if (r.name || r.vendor) nm.map[macKey(r.mac)] = { name: r.name || (nm.map[macKey(r.mac)] || {}).name || "", vendor: r.vendor || (nm.map[macKey(r.mac)] || {}).vendor || "" };
      return m;
    }).catch(() => null);
  }
  const tbl = await cache[key];
  // the switch / Forti itself did not answer its table: nothing is known of the client's line, but monitoring there is blind.
  // 1.9.15: reported as "SNMP" (it was skipped - no result, no alert): after 3 rounds the server opens ONE ticket for the
  // switch (all its devices join it) and tells no client.
  if (!tbl) return { ok: false, ms: 0, err: "SNMP" };
  const res = await monCheckMacRow(d, tbl);
  const who = ((swNames[key] || {}).map || {})[macKey(d.mac)];
  if (who && who.name) res.hn = who.name;
  if (who && who.vendor) res.hv = who.vendor;
  return res;
}
async function monCheckMacRow(d, tbl) {
  const r = tbl[macKey(d.mac)];
  if (!r) return { ok: false, ms: 0, err: "MAC" };
  let ms = 0, answers = false;
  if (r.ip) { const p = await monPing(r.ip); if (p.ok) { ms = p.ms; answers = true; } }
  // a Forti row that is only a DHCP lease (not in ARP, not on a switch port): connected only if its address answers something
  if (r.live === false && !answers) {
    const q = r.ip ? await MC.probe(r.ip, { ping: false, ports: MC.EXTRA_PORTS }, { ping: monPing, tcp: monTcp }) : { ok: false };
    if (!q.ok) return { ok: false, ms: 0, err: "MAC (DHCP בלבד)" };
    ms = q.ms;
  }
  // 1.9.18: where the device is now (the Forti's / this PC's ARP table) - shown beside its MAC in the list
  return { ok: true, ms, err: "", ...(r.ip ? { ip: r.ip } : {}) };
}
/** One device, by its address: on the air when anything answers - its own checks, then ping / 80 / 443, then its MAC on the Forti (mon-check.js). */
const MC = require("./mon-check");
// this PC's own ARP table, read at most once a second: who answers on an address of its own network, and where a MAC is
let arpC = { at: 0, p: null };
const arpNow = () => { if (!arpC.p || Date.now() - arpC.at > 1000) arpC = { at: Date.now(), p: arpTable().catch(() => ({})) }; return arpC.p; };
/** Where a MAC is now: the Forti's table when there is one, otherwise this PC's ARP table (an address only - it must still answer). */
async function macWhere(mac) {
  const f = await fortiSeen(mac);
  if (f) return f;
  const t = await arpNow(), k = macKey(mac), ip = Object.keys(t).find(a => macKey(t[a]) === k);
  return ip ? { ip, live: false } : f;
}
async function monCheck(d, cache) {
  if (d.swHost) return monCheckMac(d, cache || {});
  // identified by its MAC (1.9.9): whoever answers on its address must be it - this PC's ARP table says who answered
  if (d.byMac) return MC.check(d, { ping: monPing, tcp: monTcp, seen: macWhere, macAt: ip => arpNow().then(t => t[ip] || "") });
  return MC.check(d, { ping: monPing, tcp: monTcp, seen: fortiSeen });
}
async function monRun(ids) {
  const list = ids ? monList.filter(d => ids.includes(d.id)) : monList;
  if (!list.length) return [];
  const out = [], cache = {};   // one read of each switch's MAC table per round
  for (let i = 0; i < list.length; i += 16) {   // 16 at a time
    const part = await Promise.all(list.slice(i, i + 16).map(async d => ({ id: d.id, ...(await monCheck(d, cache)) })));
    out.push(...part.filter(x => !x.skip));
  }
  // the MAC of every device checked by its address: from this PC's ARP table, read after the pings (so it is fresh).
  // The page fills a missing MAC and notices when another device now answers on that address.
  if (list.some(d => !d.swHost)) {
    const arp = await arpTable().catch(() => ({}));
    for (const x of out) { const d = list.find(v => v.id === x.id); if (d && !d.swHost && arp[d.host]) x.mac = arp[d.host]; }
  }
  if (win && !win.isDestroyed()) win.webContents.send("onit-mon-results", { at: Date.now(), results: out, manual: !!ids });
  return out;
}

// ---- 🔍 network scan: every address of this PC's networks (by their real subnet mask, or ranges chosen by the user),
// who answers, its name / MAC, and which common ports are open
const SCAN_PORTS = [21, 22, 23, 53, 80, 443, 445, 554, 3389, 5000, 5001, 8000, 8080, 8291, 8443, 9100, 37777];
let scanning = false;
function nets() {
  const out = [];
  for (const [nm, list] of Object.entries(os.networkInterfaces())) for (const a of list || []) {
    if (a.family !== "IPv4" && a.family !== 4) continue;
    if (a.internal || a.address.startsWith("169.254.")) continue;
    const p = a.address.split(".");
    let bits = Number(String(a.cidr || "").split("/")[1]);
    if (!(bits >= 8 && bits <= 30)) bits = maskBits(a.netmask) || 24;
    const r = cidrRange(a.address + "/" + bits);
    out.push({ ifname: nm, me: a.address, base: p.slice(0, 3).join("."), bits, cidr: n2ip(r.from - 1) + "/" + bits, from: r.from, to: r.to });
  }
  return out.filter((n, i) => out.findIndex(x => x.cidr === n.cidr) === i);
}
// ---- address ranges: "10.0.0.0/16", "10.0.1.1-10.0.3.254", "10.0.1.1-254", "10.0.5.7"; several separated by , ; or spaces
const ip2n = ip => { const p = String(ip).trim().split(".").map(Number); return p.length === 4 && p.every(x => Number.isInteger(x) && x >= 0 && x <= 255) ? ((p[0] * 256 + p[1]) * 256 + p[2]) * 256 + p[3] : NaN; };
const n2ip = n => [n >>> 24 & 255, n >>> 16 & 255, n >>> 8 & 255, n & 255].join(".");
const maskBits = m => { const n = ip2n(m); if (!Number.isFinite(n)) return 0; let b = 0; for (let i = 31; i >= 0; i--) if (Math.floor(n / 2 ** i) % 2) b++; else break; return b; };
/** a.b.c.d/bits -> the usable hosts (no network / broadcast address) */
function cidrRange(c) {
  const [ip, b] = String(c).split("/"); const bits = Number(b), n = ip2n(ip);
  if (!Number.isFinite(n) || !(bits >= 8 && bits <= 32)) return null;
  const size = 2 ** (32 - bits), net0 = Math.floor(n / size) * size;
  return bits >= 31 ? { from: net0, to: net0 + size - 1 } : { from: net0 + 1, to: net0 + size - 2 };
}
const SCAN_MAX = 65536;
/** The user's text -> [{ from, to, label }] or { error } */
function parseTargets(text) {
  const out = [];
  for (const t of String(text || "").split(/[\s,;]+/).filter(Boolean)) {
    let r = null;
    if (t.includes("/")) r = cidrRange(t);
    else if (t.includes("-")) {
      const [a, b] = t.split("-"); const x = ip2n(a);
      const y = /^\d{1,3}$/.test(b.trim()) ? (Number.isFinite(x) ? Math.floor(x / 256) * 256 + Number(b) : NaN) : ip2n(b);
      if (Number.isFinite(x) && Number.isFinite(y) && y >= x) r = { from: x, to: y };
    } else { const x = ip2n(t); if (Number.isFinite(x)) r = { from: x, to: x }; }
    if (!r) return { error: "טווח לא תקין: " + t };
    out.push({ ...r, label: t });
  }
  const total = out.reduce((n, r) => n + r.to - r.from + 1, 0);
  if (total > SCAN_MAX) return { error: `הטווח גדול מדי (${total.toLocaleString()} כתובות) – עד ${SCAN_MAX.toLocaleString()} (‎/16) בסריקה אחת` };
  return out;
}
ipcMain.handle("mon-nets", () => nets().map(n => ({ ifname: n.ifname, me: n.me, cidr: n.cidr, bits: n.bits, count: n.to - n.from + 1 })));
function arpTable() {
  return new Promise(res => execFile("arp", ["-a"], { timeout: 8000, windowsHide: true }, (e, out) => {
    const m = {};
    for (const line of String(out || "").split(/\r?\n/)) {
      const x = line.match(/(\d+\.\d+\.\d+\.\d+)\s+([0-9a-f]{2}[-:][0-9a-f]{2}[-:][0-9a-f]{2}[-:][0-9a-f]{2}[-:][0-9a-f]{2}[-:][0-9a-f]{2})/i);
      if (x && !/^ff[-:]ff/i.test(x[2]) && !/^01[-:]00[-:]5e/i.test(x[2])) m[x[1]] = x[2].toUpperCase().replace(/-/g, ":");
    }
    res(m);
  }));
}
function rdns(ip) {
  return new Promise(res => {
    const t = setTimeout(() => res(""), 1500);
    require("dns").reverse(ip, (e, names) => { clearTimeout(t); res(!e && names && names[0] ? names[0] : ""); });
  });
}
// ---- the device's "fingerprint" for the AI identification: its web page (title, Server, login realm) and SSH banner
function httpInfo(ip, port) {
  return new Promise(res => {
    let done = false;
    const end = v => { if (!done) { done = true; res(v); } };
    try {
      const mod = port === 443 || port === 8443 ? require("https") : require("http");
      const req = mod.get({ host: ip, port, path: "/", timeout: 2500, rejectUnauthorized: false, headers: { "User-Agent": "Mozilla/5.0 (OnIT scan)" } }, r => {
        let body = "";
        r.setEncoding("utf8");
        r.on("data", c => { if (body.length < 30000) body += c; else r.destroy(); });
        const fin = () => {
          const t = (body.match(/<title[^>]*>([^<]{0,150})/i) || [])[1] || "";
          end({ port, status: r.statusCode, server: String(r.headers.server || "").slice(0, 80), title: t.replace(/\s+/g, " ").trim(),
            realm: String(r.headers["www-authenticate"] || "").slice(0, 80), loc: String(r.headers.location || "").slice(0, 100) });
        };
        r.on("end", fin); r.on("close", fin);
      });
      req.on("timeout", () => { req.destroy(); end(null); });
      req.on("error", () => end(null));
      setTimeout(() => { try { req.destroy(); } catch (e) { } end(null); }, 4000);
    } catch (e) { end(null); }
  });
}
function banner(ip, port) {
  return new Promise(res => {
    let got = "", done = false;
    const s = net.connect({ host: ip, port, timeout: 2000 });
    const fin = () => { if (done) return; done = true; s.destroy(); res(got.split(/\r?\n/)[0].trim().slice(0, 80)); };
    s.on("data", d => { got += d.toString("latin1"); fin(); });
    s.on("timeout", fin); s.on("error", fin);
    setTimeout(fin, 2500);
  });
}
async function fingerprint(ip, open) {
  const fp = {};
  for (const p of [80, 8080, 443, 8443, 8000]) if (open.includes(p)) { const h = await httpInfo(ip, p); if (h && (h.title || h.server || h.realm)) { fp.http = h; break; } }
  if (open.includes(22)) fp.ssh = await banner(ip, 22);
  if (open.includes(21)) fp.ftp = await banner(ip, 21);
  return fp;
}

/** A guess of what it is, from the open ports and what it says about itself (the user can change it) - net-kind.js. */
const { guessKind } = require("./net-kind");
/**
 * 🔀 1.9.15: SNMP read-only with the default community "public" (one short question, nothing changed on the device):
 * sysDescr and sysServices tell a switch from a router. A device that does not answer SNMP simply gets nothing here.
 */
function snmpInfo(ip) {
  return new Promise(res => {
    let session;
    try {
      const snmp = require("net-snmp");
      session = snmp.createSession(String(ip), "public", { version: snmp.Version2c, timeout: 800, retries: 0 });
      session.get(["1.3.6.1.2.1.1.1.0", "1.3.6.1.2.1.1.7.0"], (err, vbs) => {
        try { session.close(); } catch (e) { /* already closed */ }
        if (err || !vbs) return res(null);
        const ok = vb => vb && !snmp.isVarbindError(vb);
        const descr = ok(vbs[0]) ? String(vbs[0].value || "").replace(/\s+/g, " ").trim().slice(0, 160) : "";
        const services = ok(vbs[1]) ? Number(vbs[1].value) || 0 : 0;
        res(descr || services ? { descr, services } : null);
      });
    } catch (e) { try { if (session) session.close(); } catch (e2) { /* nothing to close */ } res(null); }
  });
}
// ---- ⚡ Switcher (smart-home switches / plugs / boilers / shutters): every device broadcasts a UDP status packet every few
// seconds with the name given to it in the Switcher app. Listening during the scan matches each IP to its app name.
// Packet layout as in aioswitcher (open source): starts fe f0; device id at bytes 18-20; name at 42-73; model at 74-75.
const SW_PORTS = [20002, 20003, 10002, 10003];
// newer firmware sends the status to this multicast group (ports 10002 / 10003) instead of a broadcast
const SW_GROUP = "239.145.145.145", SW_GROUP_PORTS = [10002, 10003];
const SW_MODELS = { "030f": "Switcher Mini", "01a8": "Switcher Power Plug", "030b": "Switcher Touch", "01a7": "Switcher V2", "01a1": "Switcher V2",
  "0317": "Switcher V4", "0e01": "Switcher Breeze", "0c01": "Switcher Runner", "0c02": "Switcher Runner Mini", "0f01": "Switcher Runner S11",
  "0f02": "Switcher Runner S12", "0f04": "Switcher Light SL01", "0f07": "Switcher Light SL01 Mini", "0f05": "Switcher Light SL02",
  "0f08": "Switcher Light SL02 Mini", "0f06": "Switcher Light SL03", "031f": "Switcher Heater" };
function switcherListen() {
  const dgram = require("dgram");
  const found = {};
  const socks = SW_PORTS.map(port => {
    try {
      const s = dgram.createSocket({ type: "udp4", reuseAddr: true });
      s.on("error", () => { try { s.close(); } catch (e) { } });
      s.on("message", (m, rinfo) => {
        if (m.length < 76 || m[0] !== 0xfe || m[1] !== 0xf0) return;
        const name = m.slice(42, 74).toString("utf8").replace(/\0[\s\S]*$/, "").trim();
        const code = m.slice(74, 76).toString("hex");
        found[rinfo.address] = { name, id: m.slice(18, 21).toString("hex"), model: SW_MODELS[code] || "Switcher" };
      });
      s.bind(port, () => {
        if (!SW_GROUP_PORTS.includes(port)) return;
        // join on every network card of this PC (the default one alone may be the wrong card / VLAN)
        for (const n of nets()) { try { s.addMembership(SW_GROUP, n.me); } catch (e) { } }
      });
      return s;
    } catch (e) { return null; }
  });
  return { found, stop: () => socks.forEach(s => { try { s && s.close(); } catch (e) { } }) };
}
async function pool(items, n, fn) {
  let i = 0;
  await Promise.all(Array.from({ length: Math.min(n, items.length) }, async () => { while (i < items.length) { const k = i++; await fn(items[k], k); } }));
}
async function scan(progress, opts) {
  if (scanning) return { error: "סריקה כבר רצה" };
  const ns = nets();
  if (!ns.length) return { error: "המחשב לא מחובר לרשת" };
  // what to scan: the ranges the user chose, else every network of this PC by its real mask (a huge one: its /16 around this PC)
  let ranges = parseTargets(opts && opts.targets);
  if (ranges.error) return { error: ranges.error };
  if (!ranges.length) ranges = ns.map(n => n.to - n.from + 1 > SCAN_MAX ? { ...cidrRange(n.me + "/16"), label: n2ip(cidrRange(n.me + "/16").from - 1) + "/16" } : { from: n.from, to: n.to, label: n.cidr });
  const inRange = ip => { const x = ip2n(ip); return ranges.some(r => x >= r.from && x <= r.to); };
  scanning = true;
  const sw = switcherListen();
  // 🏷️ 1.9.0: UPnP answers during the scan (the model / maker of routers, NAS, TVs...)
  const ssdpP = RD.ssdpSearch(ns.map(n => n.me), 3500).catch(() => ({}));
  try {
    const alive = {};
    let done = 0;
    const seen = new Set(), all = [];
    for (const r of ranges) for (let x = r.from; x <= r.to; x++) if (!seen.has(x)) { seen.add(x); all.push(n2ip(x)); }
    const big = all.length > 1024;
    await pool(all, big ? 128 : 48, async ip => {
      const r = await new Promise(res => execFile("ping", process.platform === "win32" ? ["-n", "1", "-w", big ? "500" : "700", ip] : ["-c", "1", "-W", "1", ip],
        { timeout: 3000, windowsHide: true }, (e, out) => { const s = String(out || ""); const m = s.match(/[=<]\s*(\d+)\s*ms/i); res(/ttl[=:]/i.test(s) ? (m ? +m[1] : 1) : -1); }));
      if (r >= 0) alive[ip] = { ms: r };
      if (++done % (big ? 128 : 16) === 0) progress({ stage: "ping", done, total: all.length, found: Object.keys(alive).length });
    });
    // devices that do not answer ping (a firewall) but talked to this PC are in the ARP table
    const arp = await arpTable();
    for (const ip of Object.keys(arp)) if (inRange(ip) && !alive[ip]) alive[ip] = { ms: 0, noPing: true };
    for (const ip of Object.keys(sw.found)) if (inRange(ip) && !alive[ip]) alive[ip] = { ms: 0, noPing: true };
    const upnp = await ssdpP;
    const ips = Object.keys(alive).sort((a, b) => ip2n(a) - ip2n(b));
    let k = 0;
    const hosts = [];
    await pool(ips, 12, async ip => {
      const open = [];
      await Promise.all(SCAN_PORTS.map(async p => { const r = await new Promise(res => {
        const s = net.connect({ host: ip, port: p, timeout: 700 });
        const done = ok => { s.destroy(); res(ok); };
        s.on("connect", () => done(true)); s.on("timeout", () => done(false)); s.on("error", () => done(false));
      }); if (r) open.push(p); }));
      open.sort((a, b) => a - b);
      const swd = sw.found[ip];
      const fp = await fingerprint(ip, open);
      const sn = await snmpInfo(ip);
      if (sn) fp.snmp = sn;
      // 🏷️ the exact model (D-Link HNAP / UPnP / the login page) - devices with a web page or a UPnP answer only
      if (!swd && (upnp[ip] || [80, 8080, 443, 8443].some(p => open.includes(p)))) {
        const m = await RD.modelProbe(ip, open, upnp[ip]).catch(() => null);
        if (m && (m.model || m.maker)) fp.model = { maker: String(m.maker || "").slice(0, 40), model: String(m.model || "").slice(0, 60), fw: String(m.fw || "").slice(0, 30), src: m.src };
      }
      hosts.push({ ip, name: (swd && swd.name) || await rdns(ip), mac: arp[ip] || "", ping: !alive[ip].noPing, ms: alive[ip].ms, ports: open, kind: guessKind(open, fp),
        me: ns.some(n => n.me === ip), fp, ...(swd ? { switcher: swd } : {}) });
      progress({ stage: "ports", done: ++k, total: ips.length, found: ips.length });
    });
    hosts.sort((a, b) => ip2n(a.ip) - ip2n(b.ip));
    return { at: Date.now(), pc: os.hostname(), nets: ranges.map(r => r.label), hosts, ports: SCAN_PORTS };
  } finally { scanning = false; sw.stop(); }
}
// ---- 🩺 1.9.0: router diagnosis (read only) and the model of one device
const RD = require("./router-diag");
let diagBusy = 0;
ipcMain.handle("diag-run", async (e, o) => {
  const host = String((o && o.host) || "").trim(), url = String((o && o.url) || "");
  if (!HOST_OK.test(host) || !/^https?:\/\//i.test(url)) return { err: "bad-args" };
  if (diagBusy >= 2) return { err: "busy" };
  diagBusy++;
  try {
    const logins = (Array.isArray(o.logins) ? o.logins : []).slice(0, 6).map(x => ({ u: String((x && x.u) || "admin"), p: String((x && x.p) || "") })).filter(x => x.p);
    return await RD.diagnose(require("electron"), FILL, { host, url, logins });
  } catch (err) { return { err: String(err && err.message || err).slice(0, 200) }; }
  finally { diagBusy--; }
});
// ---- 🔬 1.9.16: the deep investigation of one device (dev-inv.js), READ ONLY, one at a time (a queue on the page's side)
const DINV = require("./dev-inv");
// 🔎 1.9.34: the address of a device by its MAC, when the Forti and the ARP table did not give it (find-ip.js)
const FIP = require("./find-ip");
const sweepC = {};   // ranges -> { at, r }: one ping round serves the whole queue for 10 minutes
async function sweepNet(ranges) {
  const key = ranges.map(r => r.from + "-" + r.to).join(",");
  if (sweepC[key] && Date.now() - sweepC[key].at < 10 * 60000) return sweepC[key].r;
  const all = [];
  for (const r of ranges) for (let x = r.from; x <= r.to; x++) all.push(n2ip(x));
  // the answer to the ping does not matter: asking makes Windows learn who has the address (also a device that drops pings)
  const arp = {};
  for (let i = 0; i < all.length; i += 256) {   // the table is read after each part - an entry may leave it before the round ends
    await pool(all.slice(i, i + 256), 48, ip => new Promise(res => execFile("ping", process.platform === "win32" ? ["-n", "1", "-w", "500", ip] : ["-c", "1", "-W", "1", ip], { timeout: 3000, windowsHide: true }, () => res())));
    Object.assign(arp, await arpTable().catch(() => ({})));
  }
  sweepC[key] = { at: Date.now(), r: { n: all.length, arp } };
  return sweepC[key].r;
}
const fortisAll = () => Promise.all(fortiKnown().map(f => fortiTable(f).then(t => ({ host: f.host, rows: t || {}, err: t ? "" : fortiErrs[f.host + "|" + f.user] || "?" }))));
const findIp = q => FIP.findIp(q, {
  fortis: fortisAll,
  // after the round: the Fortis that did answer are read anew (at most once a minute each; one that is not reachable is not waited for again)
  again: () => { for (const f of fortiKnown()) { const k = f.host + "|" + f.user; if (!fortiErrs[k] && fortiTbls[k] && Date.now() - fortiTbls[k].at > 60000) delete fortiTbls[k]; } return fortisAll(); },
  arp: arpTable, ping: ip => monPing(ip).then(r => r.ok), nets, sweep: sweepNet,
});
let invBusy = false, invTurn = Promise.resolve();
function openPorts(ip) {
  return Promise.all(SCAN_PORTS.map(p => new Promise(res => {
    const s = net.connect({ host: ip, port: p, timeout: 900 });
    const done = ok => { s.destroy(); res(ok ? p : 0); };
    s.on("connect", () => done(true)); s.on("timeout", () => done(false)); s.on("error", () => done(false));
  }))).then(l => l.filter(Boolean).sort((a, b) => a - b));
}
ipcMain.handle("inv-run", async (e, o) => {
  const host = String((o && o.host) || "").trim(), url = String((o && o.url) || ""), mac = macKey(o && o.mac);
  if ((host && !HOST_OK.test(host)) || (url && !/^https?:\/\//i.test(url)) || mac.length !== 12) return { err: "bad-args" };
  // 1.9.24: two windows of On IT on this PC (the main one and the command screen) each asked for an investigation and the second
  // was refused ("busy") - dozens failed that way. They wait for one another here instead: one investigation at a time, in turn.
  const turn = invTurn; let free;
  invTurn = new Promise(res => { free = res; });
  await turn;
  invBusy = true;
  try {
    const logins = (Array.isArray(o.logins) ? o.logins : []).slice(0, 6).map(x => ({ u: String((x && x.u) || "admin"), p: String((x && x.p) || ""), tag: String((x && x.tag) || "") })).filter(x => x.p);
    // 1.9.25: an investigation that hangs (a device that accepts a connection and never answers) ends after 8 minutes - the
    // next ones in the queue must not wait for it for ever
    let tm = null;
    const late = new Promise(res => { tm = setTimeout(() => res({ err: "timeout" }), 8 * 60000); });
    return await Promise.race([late, DINV.collect({ host, url, mac, byMac: !!o.byMac, kind: String(o.kind || ""), logins, manual: !!o.manual, okMac: macKey(o.okMac), hint: String(o.hint || "").slice(0, 40),
      alts: (Array.isArray(o.alts) ? o.alts : []).slice(0, 6).map(macKey).filter(x => x.length === 12) }, {
      where: m => macWhere(m),
      find: findIp,
      whoAt: async ip => { const [p, open] = await Promise.all([monPing(ip), openPorts(ip)]); return { alive: p.ok || open.length > 0, mac: (await arpTable().catch(() => ({})))[ip] || "" }; },
      ports: openPorts,
      fingerprint: async (ip, open) => { const fp = await fingerprint(ip, open); const m = await RD.modelProbe(ip, open, null).catch(() => null); if (m && (m.model || m.maker)) fp.model = m; return fp; },
      // the communities this PC already reads that switch with (a device that is itself a monitored switch)
      comms: h => [...new Set(monList.filter(d => d.swHost === h && d.swComm && !String(d.swComm).startsWith("ssh:")).map(d => String(d.swComm)))],
      fdb: (h, c) => fdbRead(h, c, null),
      forti: h => { const f = fortiKnown().find(x => x.host === h); return f ? fortiSshRead(f.host, f.user, { names: true }) : null; },
      diagnose: q => RD.diagnose(require("electron"), FILL, q),
      ssh: (h, logins) => require("./ssh-read").sshRead(h, logins),
    })]).finally(() => clearTimeout(tm));
  } catch (err) { return { err: String(err && err.message || err).slice(0, 200) }; }
  finally { invBusy = false; free(); }
});
ipcMain.handle("diag-model", async (e, host) => HOST_OK.test(String(host || "")) ? RD.modelProbe(String(host), null, null).catch(() => null) : null);
ipcMain.handle("mon-scan", async (e, opts) => scan(p => { if (win && !win.isDestroyed()) win.webContents.send("onit-mon-scan", p); }, { targets: String((opts && opts.targets) || "").slice(0, 400) }));

ipcMain.handle("mon-set", (e, list) => {
  monList = (Array.isArray(list) ? list : []).map(d => {
    const ports = [...new Set((Array.isArray(d.ports) ? d.ports : d.port ? [d.port] : []).map(Number).filter(p => p > 0 && p < 65536))].slice(0, 12);
    const mac = macKey(d.mac), sw = mac.length === 12 && d.swHost && d.swComm && HOST_OK.test(String(d.swHost));   // followed by its MAC on a switch
    return { id: String(d.id || ""), host: String(d.host || "").trim(), ports, ping: d.ping === undefined ? !ports.length : !!d.ping || !ports.length,
      ...(sw ? { mac, swHost: String(d.swHost), swComm: String(d.swComm) } : mac.length === 12 ? { mac, ...(d.byMac ? { byMac: true } : {}) } : {}) };
  }).filter(d => d.id && HOST_OK.test(d.host));
  if (!monTimer) monTimer = setInterval(() => { if (monBusy) return; monBusy = true; monRun().finally(() => { monBusy = false; }); }, 60000);
  return monList.length;
});
ipcMain.handle("mon-now", (e, ids) => monRun(Array.isArray(ids) && ids.length ? ids.map(String) : null));
ipcMain.handle("mon-host", () => os.hostname());

// ---- The pages come from the site, and the window stays loaded for days (closing only hides it beside the clock): when the site
// was updated, reload the page - at once when the window is not in use, otherwise as soon as it loses the focus.
let siteTag = "", sitePending = false;
async function siteCheck() {
  try {
    const tags = await Promise.all(["index.html", "desk.js"].map(async f => {
      const r = await require("electron").net.fetch(`https://${SITE}/contacts/${f}?t=${Date.now()}`, { method: "HEAD", cache: "no-store" });
      return r.ok ? (r.headers.get("etag") || r.headers.get("last-modified") || "") : "";
    }));
    if (tags.some(t => !t)) return;
    const tag = tags.join("|");
    if (!siteTag) { siteTag = tag; return; }
    if (tag !== siteTag) { siteTag = tag; sitePending = true; }
    if (sitePending && win && !win.isDestroyed() && !win.isFocused()) { sitePending = false; win.webContents.reloadIgnoringCache(); }
  } catch (e) { }
}
setTimeout(siteCheck, 60000);
setInterval(siteCheck, 10 * 60000);

// 📦 a setup package: the code the setup page put on the clipboard (once), and the PC's settings from the package
ipcMain.handle("setup-clip", () => {
  try {
    const m = /ONIT-SETUP:([A-Z0-9]{8})/.exec(String(require("electron").clipboard.readText() || "").toUpperCase());
    if (!m) return "";
    require("electron").clipboard.clear();   // once: the next start does not install again
    return m[1];
  } catch (e) { return ""; }
});
ipcMain.handle("setup-apply", (e, o) => {
  o = o || {};
  if (o.autostart != null) app.setLoginItemSettings({ openAtLogin: !!o.autostart, args: ["--hidden"] });
  if (o.background != null) { prefs.tray = !!o.background; savePrefs(); }
  try { if (typeof buildMenu === "function") buildMenu(); } catch (err) { }
  return { login: app.getLoginItemSettings().openAtLogin, tray: !!prefs.tray };
});
ipcMain.handle("app-info", () => ({ version: app.getVersion(), tray: !!prefs.tray, login: app.getLoginItemSettings().openAtLogin, upd: { ...upd, on: upd.on !== false } }));

// ------------------------------------------------------------------ ⬆️ self-update (1.8.0)
// Agent PCs sit at clients' sites with nobody to install updates: shortly after start and every 6 hours the app reads
// version.json of the "desktop" release; a newer version is downloaded and installed silently (/S), and the installer
// starts On IT again (--force-run). Not while a scan runs; one try per version every 6 hours; can be turned off.
const UPD_BASE = "https://github.com/rondorit/contacts/releases/download/desktop/";
let upd = readJson("update.json", { on: true, tried: "", triedAt: 0, last: "", lastAt: 0, err: "" });
const verNum = v => String(v || "0").split(/[.\-]/).slice(0, 3).map(x => parseInt(x, 10) || 0).reduce((a, x) => a * 1000 + x, 0);
function updSay(state) { upd = { ...upd, ...state }; writeJson("update.json", upd); if (win && !win.isDestroyed()) win.webContents.send("onit-update", { ...upd, on: upd.on !== false, version: app.getVersion() }); }
async function updCheck(force) {
  if (!app.isPackaged || (!force && upd.on === false) || scanning) return { skip: true };
  try {
    const r = await require("electron").net.fetch(UPD_BASE + "version.json?t=" + Date.now(), { cache: "no-store" });
    if (!r.ok) throw new Error("version.json " + r.status);
    const meta = await r.json(), latest = String(meta.version || ""), want = String(meta.sha256 || "").toLowerCase();
    updSay({ last: latest, lastAt: Date.now(), err: "" });
    if (verNum(latest) <= verNum(app.getVersion())) return { latest, current: app.getVersion(), same: true };
    if (!force && upd.tried === latest && Date.now() - (upd.triedAt || 0) < 6 * 3600000) return { latest, waiting: true };
    updSay({ tried: latest, triedAt: Date.now(), state: "download" });
    const ex = await require("electron").net.fetch(UPD_BASE + "OnIT-Setup.exe?t=" + Date.now(), { cache: "no-store" });
    if (!ex.ok) throw new Error("OnIT-Setup.exe " + ex.status);
    const buf = Buffer.from(await ex.arrayBuffer());
    if (buf.length < 20 * 1024 * 1024 || buf[0] !== 0x4d || buf[1] !== 0x5a) throw new Error("bad file " + buf.length);   // an .exe starts with "MZ"
    // 🔒 the installer must be the one the build published: its SHA-256 is in version.json (a cut / swapped download is refused)
    const got = require("crypto").createHash("sha256").update(buf).digest("hex");
    if (!/^[0-9a-f]{64}$/.test(want) || got !== want) throw new Error("bad hash");
    const f = path.join(os.tmpdir(), "OnIT-Setup-" + latest + ".exe");
    fs.writeFileSync(f, buf);
    updSay({ state: "install" });
    require("child_process").spawn(f, ["/S", "--force-run"], { detached: true, stdio: "ignore", windowsHide: true }).unref();
    setTimeout(() => { quitting = true; app.quit(); }, 1500);   // the installer replaces the files once On IT is closed, then starts it again
    return { latest, installing: true };
  } catch (e) { updSay({ err: String(e.message || e).slice(0, 160), state: "" }); return { error: String(e.message || e) }; }
}
ipcMain.handle("upd-now", () => updCheck(true));
ipcMain.handle("upd-set", (e, on) => { updSay({ on: !!on }); return true; });

// ------------------------------------------------------------------ tray and menu
function buildTray() {
  if (!tray) return;
  const dot = { ok: "🟢", busy: "🔄", error: "🔴", off: "⚪" }[agentState.status] || "⚪";
  tray.setToolTip("On IT" + (agent.on ? ` · סוכן לקוחות: ${agentState.text}` : ""));
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: "פתח את On IT", click: showMain },
    { label: "🖥️ מסך פיקוד", click: openCommand },
    { label: "➕ קריאה חדשה", click: () => toMain("newTicket") },
    { type: "separator" },
    { label: `${dot} סוכן הלקוחות: ${agent.on ? agentState.text : "כבוי"}`, enabled: false },
    { label: "סנכרן את הלקוחות עכשיו", enabled: !!(agent.on && agent.file), click: () => agentRead("manual") },
    { label: "הגדרות הסוכן…", click: () => toMain("agent") },
    { type: "separator" },
    { label: "יציאה", click: () => { quitting = true; app.quit(); } }
  ]));
}

function buildMenu() {
  const tab = (label, v, key) => ({ label, accelerator: key, click: () => toMain("tab", v) });
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    { label: "קובץ", submenu: [
      { label: "➕ קריאה חדשה", accelerator: "CmdOrCtrl+N", click: () => toMain("newTicket") },
      { label: "✅ משימה חדשה", accelerator: "CmdOrCtrl+Shift+N", click: () => toMain("newTask") },
      { type: "separator" },
      { label: "🖥️ מסך פיקוד", accelerator: "CmdOrCtrl+Shift+D", click: openCommand },
      { label: "📐 תוכנית תקשורת מסקיצה", accelerator: "CmdOrCtrl+Shift+L", click: () => openPlatform("plan.html") },
      { label: "📏 סקיצות אלומיניום", click: () => openPlatform("alu.html") },
      { label: "🧭 תרשימים (זרימה / טופולוגיית רשת)", accelerator: "CmdOrCtrl+Shift+F", click: () => openPlatform("flow.html") },
      { label: "🗂️ סוכן הלקוחות…", click: () => toMain("agent") },
      { type: "separator" },
      { label: "השאר פעיל ברקע כשסוגרים את החלון", type: "checkbox", checked: !!prefs.tray, click: m => { prefs.tray = m.checked; savePrefs(); } },
      { label: "הפעל עם Windows", type: "checkbox", checked: app.getLoginItemSettings().openAtLogin,
        click: m => app.setLoginItemSettings({ openAtLogin: m.checked, args: ["--hidden"] }) },
      { type: "separator" },
      { label: "יציאה", accelerator: "CmdOrCtrl+Q", click: () => { quitting = true; app.quit(); } }
    ] },
    { label: "מעבר", submenu: [
      tab("🎫 קריאות", "tickets", "CmdOrCtrl+1"), tab("✅ משימות", "tasks", "CmdOrCtrl+2"), tab("📐 פרויקטים", "projects", "CmdOrCtrl+3"),
      tab("📅 יומן", "calendar", "CmdOrCtrl+4"), tab("🔔 תזכורות", "reminders", "CmdOrCtrl+5"), tab("🏁 נסגרו", "closed", "CmdOrCtrl+6"),
      tab("📊 לוח ומפה", "dash", "CmdOrCtrl+7"), tab("👥 לקוחות", "clients", "CmdOrCtrl+8"), tab("👤 חשבון", "me", "CmdOrCtrl+9"),
      { type: "separator" },
      { label: "🔎 חיפוש", accelerator: "CmdOrCtrl+F", click: () => toMain("tab", "search") },
      { label: "דף הבית", accelerator: "Alt+Home", click: () => { showMain(); win.loadURL(HOME); } }
    ] },
    { label: "👑 מנהל פלטפורמה", submenu: [
      { label: "📊 מונים", accelerator: "CmdOrCtrl+Shift+P", click: () => openPlatform("a.html?tab=count") },
      { label: "🤖 בוט וואטסאפ", click: () => openPlatform("a.html?tab=wa") },
      { label: "💰 עלויות, תמחור, תקרות AI ופיילוטים", click: () => openPlatform("a.html?tab=costs") },
      { label: "🧰 ספקים ואנשי מקצוע", click: () => openPlatform("s.html") },
      { type: "separator" },
      { label: "🤝 שותפים", click: () => openPlatform("a.html?tab=affs") },
      { label: "🎯 לידים", click: () => openPlatform("a.html?tab=leads") },
      { label: "💡 הצעות לשיפור", click: () => openPlatform("a.html?tab=ideas") },
      { type: "separator" },
      { label: "🛟 תמיכה בארגונים", click: () => toMain("tab", "me") },
      { label: "🖥️ מסך פיקוד", click: openCommand },
      { type: "separator" },
      { label: "(למפעיל הפלטפורמה בלבד – בעלי Beki Projects)", enabled: false }
    ] },
    { label: "תצוגה", submenu: [
      { label: "רענון", accelerator: "F5", click: () => { const w = BrowserWindow.getFocusedWindow() || win; w && w.webContents.reloadIgnoringCache(); } },
      { label: "הגדלה", accelerator: "CmdOrCtrl+=", role: "zoomIn" },
      { label: "הקטנה", accelerator: "CmdOrCtrl+-", role: "zoomOut" },
      { label: "גודל רגיל", accelerator: "CmdOrCtrl+0", role: "resetZoom" },
      { label: "מסך מלא", accelerator: "F11", role: "togglefullscreen" },
      { label: "פתח בדפדפן", click: () => shell.openExternal(HOME) },
      { label: "כלי מפתחים", accelerator: "CmdOrCtrl+Shift+I", role: "toggleDevTools" }
    ] },
    { label: "עזרה", submenu: [
      { label: "קיצורי מקלדת", click: () => dialog.showMessageBox(win, { title: "קיצורי מקלדת", message: "קיצורי מקלדת – On IT", detail:
        "Ctrl+N – קריאה חדשה\nCtrl+Shift+N – משימה חדשה\nCtrl+F – חיפוש\nCtrl+1…9 – מעבר בין הלשוניות\nCtrl+Shift+D – מסך פיקוד\nCtrl+Shift+P – ניהול הפלטפורמה (מונים)\nCtrl+Alt+O – הקפצת On IT מכל מקום\nF5 – רענון · F11 – מסך מלא\nCtrl + / Ctrl - – הגדלה / הקטנה" }) },
      { label: "מדריך למשתמש", click: () => shell.openExternal("https://github.com/rondorit/contacts/releases/download/preview/user-guide.pdf") },
      { label: `גרסה ${app.getVersion()}`, enabled: false }
    ] }
  ]));
}

app.on("second-instance", (e, argv) => { const l = LINK.linkOf(argv); if (l) openLink(l); else showMain(); });
app.on("web-contents-created", (e, wc) => wc.setUserAgent(UA()));
app.on("before-quit", () => { quitting = true; if (tsByUs) { tsByUs = false; TS.down().catch(() => { }); } });
app.whenReady().then(() => {
  app.setAppUserModelId("il.org.kmetzer.onit");
  // microphone / location / notifications for the app's own site
  session.defaultSession.setPermissionRequestHandler((wc, perm, cb, d) => cb(host(d.requestingUrl || wc.getURL()) === SITE || ["notifications"].includes(perm)));
  buildMenu();
  create();
  try {
    tray = new Tray(nativeImage.createFromPath(ICON).resize({ width: 16, height: 16 }));
    tray.on("click", showMain);
    buildTray();
  } catch (e) { tray = null; }
  globalShortcut.register("CommandOrControl+Alt+O", showMain);
  agentWatch();
  rmapWatch();
  setTimeout(() => updCheck(false), 3 * 60000);
  setInterval(() => updCheck(false), 6 * 3600000);
});
app.on("will-quit", () => globalShortcut.unregisterAll());
app.on("window-all-closed", () => { if (quitting || !tray) app.quit(); });
