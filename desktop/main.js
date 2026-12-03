// On IT for Windows: the team web app (rondorit.github.io/contacts) in its own window,
// with links (WhatsApp, maps, Waze, phone) opening in their own apps and Google sign-in in a popup.
const { app, BrowserWindow, shell, Menu, session } = require("electron");
const path = require("path");
const fs = require("fs");

const HOME = "https://rondorit.github.io/contacts/";
const SITE = "rondorit.github.io";
// sign-in windows that must stay inside the app (Firebase / Google / Microsoft)
const AUTH = [/\.firebaseapp\.com$/, /^accounts\.google\.com$/, /\.googleapis\.com$/, /^login\.microsoftonline\.com$/, /^login\.live\.com$/];
// Google refuses sign-in from browsers that say "Electron": present as plain Chrome
const UA = () => session.defaultSession.getUserAgent().replace(/\s?Electron\/\S+/, "").replace(/\s?on-it-desktop\/\S+/, "");

if (!app.requestSingleInstanceLock()) app.quit();

const stateFile = () => path.join(app.getPath("userData"), "window.json");
function loadState() { try { return JSON.parse(fs.readFileSync(stateFile(), "utf8")); } catch (e) { return { width: 1280, height: 860 }; } }
function saveState(w) { try { if (!w.isMinimized()) fs.writeFileSync(stateFile(), JSON.stringify({ ...w.getNormalBounds(), max: w.isMaximized() })); } catch (e) { } }

function host(u) { try { return new URL(u).hostname; } catch (e) { return ""; } }
function inApp(u) { const h = host(u); return h === SITE || AUTH.some(r => r.test(h)); }

let win;
function create() {
  const st = loadState();
  win = new BrowserWindow({
    ...st, minWidth: 380, minHeight: 500, title: "On IT", backgroundColor: "#0D1117",
    icon: path.join(__dirname, "build", "icon.png"), autoHideMenuBar: true, show: false,
    webPreferences: { contextIsolation: true, sandbox: true, spellcheck: false }
  });
  if (st.max) win.maximize();
  win.once("ready-to-show", () => win.show());
  win.webContents.setUserAgent(UA());
  win.loadURL(HOME);

  // new windows: sign-in popups stay in the app, everything else opens outside (browser, WhatsApp, maps…)
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (AUTH.some(r => r.test(host(url)))) return { action: "allow", overrideBrowserWindowOptions: { width: 520, height: 700, autoHideMenuBar: true, parent: win } };
    if (host(url) === SITE) return { action: "allow", overrideBrowserWindowOptions: { width: 1100, height: 800, autoHideMenuBar: true, icon: path.join(__dirname, "build", "icon.png") } };
    shell.openExternal(url);
    return { action: "deny" };
  });
  win.webContents.on("will-navigate", (e, url) => { if (!inApp(url)) { e.preventDefault(); shell.openExternal(url); } });
  // no connection: a page with "try again"
  win.webContents.on("did-fail-load", (e, code, desc, url, main) => { if (main && code !== -3) win.loadFile(path.join(__dirname, "offline.html")); });
  ["resize", "move", "close"].forEach(ev => win.on(ev, () => saveState(win)));
}

app.on("second-instance", () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
app.on("web-contents-created", (e, wc) => wc.setUserAgent(UA()));
app.whenReady().then(() => {
  app.setAppUserModelId("il.org.kmetzer.onit");
  // microphone / location / notifications for the app's own site
  session.defaultSession.setPermissionRequestHandler((wc, perm, cb, d) => cb(host(d.requestingUrl || wc.getURL()) === SITE || ["notifications"].includes(perm)));
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    { label: "On IT", submenu: [
      { label: "רענון", accelerator: "F5", click: () => win && win.reload() },
      { label: "דף הבית", accelerator: "Alt+Home", click: () => win && win.loadURL(HOME) },
      { label: "פתח בדפדפן", click: () => shell.openExternal(HOME) },
      { type: "separator" },
      { label: "הגדלה", accelerator: "CmdOrCtrl+=", role: "zoomIn" },
      { label: "הקטנה", accelerator: "CmdOrCtrl+-", role: "zoomOut" },
      { label: "גודל רגיל", accelerator: "CmdOrCtrl+0", role: "resetZoom" },
      { label: "מסך מלא", accelerator: "F11", role: "togglefullscreen" },
      { label: "כלי מפתחים", accelerator: "CmdOrCtrl+Shift+I", role: "toggleDevTools" },
      { type: "separator" },
      { label: "יציאה", role: "quit" }
    ] }
  ]));
  create();
});
app.on("window-all-closed", () => app.quit());
