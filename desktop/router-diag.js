// 🩺 Router diagnosis + model identification (On IT for Windows 1.9.0)
//
// modelProbe(ip, open): the router's make / model / firmware WITHOUT logging in:
//   - D-Link HNAP (GET /HNAP1/ answers ModelName, FirmwareVersion, VendorName to anyone),
//   - the login page (model names such as DIR-842 / Archer C6 / TL-WR840N written in it),
//   - UPnP description XML (LOCATION from an SSDP search on this PC's networks).
// ssdpSearch(): one UPnP M-SEARCH on every network card, ~3 s: { ip: location URL }.
//
// diagnose(opts): the diagnosis of one router, READ ONLY:
//   1. network tests from this PC: 10 pings (loss, avg, jitter), TCP connect time to its web port, and this PC's own internet,
//   2. the model probe above,
//   3. a hidden window logs in to its web admin (the network table's password, then the organisation's defaults) and reads the
//      status pages (status / wireless / DHCP / WAN / log / system...). Every request that could change something is blocked:
//      after the login, no POST / PUT / DELETE except reads, and no URL with reboot / reset / logout / upgrade / save... at all.
//      Passwords and Wi-Fi keys shown on the pages are masked before anything leaves this PC.
//   4. 📋 (1.9.3) the devices connected to it, from its device-list pages (DHCP clients / attached devices / wireless stations /
//      ARP / a switch's MAC table): admin.clients = [{ mac, ip, name, port, page, self }], read first, before the other pages.
const http = require("http");
const https = require("https");
const net = require("net");
const { execFile } = require("child_process");

const MODEL_RES = [
  /\b(DIR|DSL|DWR|DAP|COVR|DES|DGS|DXS|DVA|DSR)[- ]?(\d{2,4}[A-Z]{0,3})\b/,          // D-Link
  /\b(Archer\s?[A-Z]{0,2}\d{1,4}[A-Z]{0,3}(?:\s?v\d)?|TL-[A-Z]{2,4}\d{2,4}[A-Z]{0,3}|Deco\s?[A-Z]?\d{1,3}|EX\d{3}[A-Z]?|EC\d{3}|XX\d{3}v?)\b/i,   // TP-Link
  /\b(RT-[A-Z]{1,3}\d{2,5}[A-Z]{0,3}|GT-[A-Z]{1,3}\d{3,5})\b/,                                // ASUS
  /\b(RB\d{3,4}[A-Za-z0-9+-]*|hAP\s?[a-z0-9 ]{0,8}|CCR\d{4}[-A-Z0-9]*|CRS\d{3}[-A-Z0-9]*)\b/,    // MikroTik
  /\b(ZTE\s?[A-Z]\d{3,4}[A-Z]?|F\d{3,4}[A-Z]?|HG\d{4}[A-Z]?|EG\d{4}[A-Z]?|HS\d{4}[A-Z]?)\b/,   // ISP fiber boxes (ZTE / Huawei)
];
const clean = s => String(s || "").replace(/\s+/g, " ").trim();

function get(ip, port, path, ms, extraHeaders) {
  return new Promise(res => {
    let done = false;
    const end = v => { if (!done) { done = true; res(v); } };
    try {
      const mod = port === 443 || port === 8443 ? https : http;
      const req = mod.get({ host: ip, port, path, timeout: ms || 2500, rejectUnauthorized: false,
        headers: { "User-Agent": "Mozilla/5.0 (OnIT diag)", ...(extraHeaders || {}) } }, r => {
        let body = "";
        r.setEncoding("utf8");
        r.on("data", c => { if (body.length < 60000) body += c; else r.destroy(); });
        const fin = () => end({ status: r.statusCode, headers: r.headers, body });
        r.on("end", fin); r.on("close", fin);
      });
      req.on("timeout", () => { req.destroy(); end(null); });
      req.on("error", () => end(null));
      setTimeout(() => { try { req.destroy(); } catch (e) { } end(null); }, (ms || 2500) + 1500);
    } catch (e) { end(null); }
  });
}
const tag = (xml, t) => clean(((xml || "").match(new RegExp("<(?:\\w+:)?" + t + "[^>]*>([^<]{0,120})<", "i")) || [])[1]);

/** A model name written anywhere in a text (page / title / banner). */
function modelIn(text) {
  const s = String(text || "");
  for (const re of MODEL_RES) { const m = s.match(re); if (m) return clean(m[0]).replace(/^(DIR|DSL|DWR|DAP|COVR|DES|DGS|DXS|DVA|DSR)\s?(\d)/, "$1-$2"); }
  const g = s.match(/(?:model(?:\s*(?:name|no\.?|number))?|product(?:\s*page)?|דגם)\s*[:=]\s*["']?([A-Za-z][\w\- ]{2,24})/i);
  return g ? clean(g[1]) : "";
}
function fwIn(text) {
  const m = String(text || "").match(/(?:firmware(?:\s*version)?|fw\s*ver(?:sion)?|גרסת קושחה)\s*[:=]?\s*["']?([vV]?\d[\w.\- ()]{1,30})/i);
  return m ? clean(m[1]).slice(0, 30) : "";
}
function makerOf(text) {
  const s = String(text || "");
  if (/d-?link/i.test(s)) return "D-Link";
  if (/tp-?link|archer|deco\b/i.test(s)) return "TP-Link";
  if (/asus/i.test(s)) return "ASUS";
  if (/mikrotik|routeros/i.test(s)) return "MikroTik";
  if (/zte/i.test(s)) return "ZTE";
  if (/huawei/i.test(s)) return "Huawei";
  if (/netgear/i.test(s)) return "Netgear";
  if (/ubiquiti|unifi|edgeos/i.test(s)) return "Ubiquiti";
  if (/fortigate|fortinet|fortiswitch/i.test(s)) return "Fortinet";
  return "";
}

/** UPnP: who answers an SSDP search on this PC's networks. { ip: LOCATION url } */
function ssdpSearch(meIps, ms) {
  const dgram = require("dgram");
  const found = {};
  const msg = Buffer.from("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: upnp:rootdevice\r\n\r\n");
  const socks = [];
  for (const me of meIps.length ? meIps : [undefined]) {
    try {
      const s = dgram.createSocket({ type: "udp4", reuseAddr: true });
      s.on("error", () => { try { s.close(); } catch (e) { } });
      s.on("message", (m, r) => { const loc = (String(m).match(/^location:\s*(\S+)/im) || [])[1]; if (loc && !found[r.address]) found[r.address] = loc; });
      s.bind({ port: 0, address: me }, () => { try { s.send(msg, 1900, "239.255.255.250"); setTimeout(() => { try { s.send(msg, 1900, "239.255.255.250"); } catch (e) { } }, 800); } catch (e) { } });
      socks.push(s);
    } catch (e) { }
  }
  return new Promise(res => setTimeout(() => { socks.forEach(s => { try { s.close(); } catch (e) { } }); res(found); }, ms || 3000));
}
async function upnpInfo(loc) {
  try {
    const u = new URL(loc);
    const r = await get(u.hostname, +(u.port || 80), u.pathname + u.search, 2500);
    if (!r || !r.body) return null;
    const v = { maker: tag(r.body, "manufacturer"), model: clean([tag(r.body, "modelName"), tag(r.body, "modelNumber")].filter(Boolean).join(" ")),
      name: tag(r.body, "friendlyName"), desc: tag(r.body, "modelDescription") };
    return v.maker || v.model ? v : null;
  } catch (e) { return null; }
}

/** make / model / firmware without logging in. { maker, model, fw, src } or null */
async function modelProbe(ip, open, upnpLoc) {
  const web = [80, 8080, 443, 8443].filter(p => !open || open.includes(p));
  // 1. D-Link HNAP
  for (const p of web.slice(0, 2)) {
    const r = await get(ip, p, "/HNAP1/", 2500);
    if (r && /ModelName|DeviceName/i.test(r.body)) {
      const model = tag(r.body, "ModelName"), fw = tag(r.body, "FirmwareVersion"), maker = tag(r.body, "VendorName") || "D-Link";
      if (model) return { maker, model, fw, hw: tag(r.body, "HardwareVersion"), src: "HNAP" };
    }
  }
  // 2. UPnP description
  if (upnpLoc) { const u = await upnpInfo(upnpLoc); if (u && u.model) return { maker: u.maker, model: u.model, fw: "", src: "UPnP", name: u.name }; }
  // 3. the login page (and a redirect it asks for)
  for (const p of web.slice(0, 2)) {
    let r = await get(ip, p, "/", 2500);
    if (r && r.status >= 300 && r.status < 400 && r.headers.location) {
      try { const u = new URL(r.headers.location, `http://${ip}:${p}/`); if (u.hostname === ip) r = await get(ip, +(u.port || p), u.pathname + u.search, 2500) || r; } catch (e) { }
    }
    if (!r) continue;
    const txt = [r.headers.server, r.headers["www-authenticate"], r.body].join(" ");
    const model = modelIn(txt), maker = makerOf(txt + " " + model);
    if (model || maker) return { maker, model, fw: fwIn(r.body), src: "web" };
  }
  return null;
}

// ------------------------------------------------------------------ network tests
function pingN(host, n) {
  return new Promise(res => execFile("ping", process.platform === "win32" ? ["-n", String(n), "-w", "1000", host] : ["-c", String(n), "-W", "1", "-i", "0.3", host],
    { timeout: n * 1500 + 5000, windowsHide: true }, (e, out) => {
      const s = String(out || "");
      const times = [...s.matchAll(/[=<]\s*(\d+(?:\.\d+)?)\s*ms/gi)].map(m => +m[1]).filter(x => x < 100000);
      const got = s.split(/\r?\n/).filter(l => /ttl[=:]/i.test(l)).length;
      const avg = times.length ? Math.round(times.reduce((a, b) => a + b, 0) / times.length) : 0;
      const jit = times.length > 1 ? Math.round(times.slice(1).reduce((a, t, i) => a + Math.abs(t - times[i]), 0) / (times.length - 1)) : 0;
      res({ sent: n, got, loss: Math.round((1 - got / n) * 100), avg, min: times.length ? Math.min(...times) : 0, max: times.length ? Math.max(...times) : 0, jitter: jit });
    }));
}
function tcpTime(host, port) {
  return new Promise(res => {
    const t0 = Date.now();
    const s = net.connect({ host, port, timeout: 3000 });
    const done = ok => { s.destroy(); res(ok ? Date.now() - t0 : -1); };
    s.on("connect", () => done(true)); s.on("timeout", () => done(false)); s.on("error", () => done(false));
  });
}

// ------------------------------------------------------------------ reading the admin pages (hidden window, read only)
// words of a control that changes something: never clicked, never requested
const DANGER = /reboot|restart|reset|factory|default|restore|upgrade|update|firmware\s*upgrade|logout|log ?out|sign ?out|save|apply|submit|delete|remove|clear|erase|backup|wps|pin|format|eject|disconnect|release|renew|שמור|החל|אתחל|אפס|מחק|יציאה|התנתק|עדכן/i;
// what is worth reading
const WANT = /status|state|overview|summary|dashboard|device ?info|system ?(info|status|log)|information|internet|wan|lan|dhcp|client|attached|connected|wireless|wi-?fi|wlan|radio|channel|statistic|traffic|log|event|network map|topology|arp|station|neighbo|mac ?(address )?table|address ?table|fdb|forwarding|device ?list|client ?list|מצב|סטטוס|מידע|אינטרנט|אלחוט|לקוחות|מכשירים|יומן|סטטיסטיק/i;
const WRITE_URL = /reboot|restart|reset|factory|restore|upgrade|logout|logoff|signout|save|apply|commit|set_|_set\b|setconfig|delete|remove|erase|backup|operation=write|action=(?:save|apply|set)|formSet|goform\/set|wps/i;
// the words of a secret in a page: their value is masked
const SECRET = /(password|passphrase|pass ?key|psk|wpa ?key|pre-?shared|security key|network key|pin|סיסמ[אה]|מפתח)(\s*[:=]?\s*)([^\s|]{3,64})/gi;
const mask = t => String(t || "").replace(SECRET, (m, a, b) => a + b + "•••");

const PAGE_TEXT = `(function(){function vis(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)}
 var b=document.body;if(!b)return {t:"",title:document.title};
 var t=(b.innerText||"").replace(/[ \\t]+/g," ").replace(/\\n\\s*\\n+/g,"\\n").trim();
 // values of read-only fields (some routers show the status in disabled inputs) - never password fields
 var f=Array.prototype.filter.call(document.querySelectorAll("input,select"),function(e){return vis(e)&&e.type!=="password"&&e.type!=="hidden"&&(e.readOnly||e.disabled||e.tagName==="SELECT")})
  .slice(0,80).map(function(e){var l=(e.labels&&e.labels[0]&&e.labels[0].innerText)||e.name||e.id||"";var v=e.tagName==="SELECT"?(e.options[e.selectedIndex]||{}).text:e.value;return l+": "+v}).join("\\n");
 return {t:(t+(f?"\\n"+f:"")).slice(0,9000),title:document.title,pw:Array.prototype.some.call(document.querySelectorAll("input[type=password]"),vis)}})()`;
const LINKS = (want, danger) => `(function(W,D){function vis(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)}
 var out=[],seen={};Array.prototype.forEach.call(document.querySelectorAll("a,li,span,div,td,button[type=button]"),function(e,i){
  if(!vis(e)||e.children.length>3)return;var t=(e.innerText||e.textContent||"").trim();if(!t||t.length>40||seen[t])return;
  if(!W.test(t)||D.test(t))return;var h=e.getAttribute("href")||"",oc=e.getAttribute("onclick")||"";if(D.test(h)||D.test(oc))return;
  seen[t]=1;e.setAttribute("data-onit",String(i));out.push({t:t,k:String(i)})});return out.slice(0,30)})(${want},${danger})`;
const CLICK = k => `(function(){var e=document.querySelector('[data-onit="${k}"]');if(!e)return false;e.click();return true})()`;
// a page that is not drawn yet: still loading, a "Loading..." title, or (almost) no text on it
const LOADING = "(function(){try{var t=((document.body&&document.body.innerText)||'').replace(/\\s+/g,' ').trim();return document.readyState!=='complete'||/^\\s*(loading|please wait|\u05D8\u05D5\u05E2\u05DF)/i.test(document.title||'')||t.length<40||/^(loading|please wait)[. \u2026]*$/i.test(t)}catch(e){return false}})()";
const HAS_PW = "(function(){function v(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)}function has(d,k){if(!d||k>4)return false;if(Array.prototype.some.call(d.querySelectorAll('input'),function(e){return v(e)&&(e.type==='password'||(/^(text|)$/i.test(e.type||'')&&/pass|pwd|psw/i.test((e.name||'')+' '+(e.id||'')+' '+(e.placeholder||''))))}))return true;var f=d.querySelectorAll('iframe,frame');for(var i=0;i<f.length;i++){try{if(has(f[i].contentDocument,k+1))return true}catch(x){}}return false}return has(document,0)})()";
// 📋 the pages that list the devices connected to the router / switch: read first, before the rest of the menu
const CLIENTS_PAGE = /dhcp|client|attached|connected|device ?list|station|arp|neighbo|mac ?(address )?table|address ?table|fdb|forwarding|network map|topology|לקוחות|מכשירים|מחוברים/i;
const MAC_RE = /(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{4}\.){2}[0-9A-Fa-f]{4}/g;
const IP_RE = /\b(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}\b/g;
// a MAC written next to these words is the router's own (WAN / LAN / Wi-Fi BSSID), not a connected device
const SELF_RE = /\b(wan|lan|bssid|router|gateway|device|base|system|my|this)\b.{0,25}mac|mac.{0,12}\b(wan|lan|router|base)\b|bssid|clone/i;
const LABEL_RE = /\b(mac|ip|ipv4|address|host ?name|device ?name|name|lease|expires?|time|remaining|status|type|interface|port|vlan|signal|rssi|rate|tx|rx|connected|dhcp|static|dynamic|wired|wireless|lan|wlan|2\.4g(hz)?|5g(hz)?|ghz|mbps|kbps|dbm|days?|hours?|minutes?|seconds?|forever|permanent|learned|delete|block|edit)\b|כתובת|שם|זמן|מחובר/gi;
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
/**
 * The devices connected to the router / switch, from the text of its status pages (DHCP client list, attached devices,
 * wireless stations, ARP table, a switch's MAC address table): [{ mac, ip, name, port, page, self }].
 * A row is one line with one MAC; its IP / name are on the same line, or on the line before / after (a "card" layout).
 */
function attachedIn(pages) {
  const out = new Map();
  for (const pg of pages || []) {
    const lines = String(pg.text || "").split(/\n/);
    lines.forEach((ln, i) => {
      const macs = ln.match(MAC_RE) || [];
      if (macs.length !== 1) return;   // none, or a table squeezed into one line: skip
      const k = macKey(macs[0]);
      if (k.length !== 12 || k === "000000000000" || k === "FFFFFFFFFFFF" || (parseInt(k.slice(0, 2), 16) & 1)) return;   // multicast / broadcast
      let ips = ln.match(IP_RE) || [];
      const near = [lines[i - 1] || "", lines[i + 1] || ""].filter(x => !(x.match(MAC_RE) || []).length);
      if (!ips.length) for (const x of near) { const m = x.match(IP_RE); if (m) { ips = m; break; } }
      const ip = (ips.find(x => !/^(255|0)\./.test(x) && !/\.255$/.test(x)) || "");
      let name = ln.replace(MAC_RE, " ").replace(IP_RE, " ").replace(/\b\d+[:hms]\d*[:hms]?\d*\b/g, " ").replace(LABEL_RE, " ")
        .replace(/[|:=()\[\],;•*]+/g, " ").replace(/\s-\s|^-|-$/g, " ").replace(/(^|\s)[-\d.%]+(?=\s|$)/g, " ").replace(/\s+/g, " ").trim();
      if (!/[\p{L}]{2}/u.test(name)) name = "";
      const pm = ln.match(/\b(?:port|lan|eth|ge|fe)\s*[-#]?\s*(\d{1,2}(?:\/\d{1,2})*)\b/i) || ln.match(/^\s*(\d{1,2}(?:\/\d{1,2})+)\s/);
      const self = SELF_RE.test(ln) || SELF_RE.test(lines[i - 1] || "");
      const was = out.get(k);
      if (was) { if (!was.ip && ip) was.ip = ip; if (!was.name && name) was.name = name.slice(0, 40); if (!was.port && pm) was.port = pm[1]; if (!self) was.self = false; return; }
      out.set(k, { mac: k.match(/../g).join(":"), ip, name: name.slice(0, 40), port: pm ? pm[1] : "", page: String(pg.name || "").slice(0, 30), self });
    });
  }
  return [...out.values()].sort((a, b) => (a.self - b.self) || ipN(a.ip) - ipN(b.ip)).slice(0, 400);
}
const ipN = ip => ip ? ip.split(".").reduce((a, x) => a * 256 + +x, 0) : 4e9;

const wait = ms => new Promise(r => setTimeout(r, ms));

async function readAdmin(BrowserWindow, session, FILL, url, logins, deadline) {
  const part = "diag-" + Date.now();   // a fresh, in-memory session: nothing kept after
  const ses = session.fromPartition(part);
  let loggedIn = false, blocked = 0;
  // 🔒 read only: until the login a POST is allowed (the login form); after it, only GETs and POSTs that read
  ses.webRequest.onBeforeRequest((d, cb) => {
    const url2 = String(d.url || "");
    // 1.9.33: the page's own files (scripts, styles, pictures, fonts) are always let through - a script named "backupRestore.js" /
    // "reset.js" was refused by its name, and an admin page that loads its parts one by one (TP-Link JetStream) never got drawn.
    // Reading such a file changes nothing on the device; the rule below still covers every page, frame and data request.
    if (d.method === "GET" && /^(script|stylesheet|image|font|media)$/.test(String(d.resourceType || ""))) return cb({});
    if (WRITE_URL.test(url2) && !(!loggedIn && /login|auth|signin/i.test(url2))) { blocked++; return cb({ cancel: true }); }
    if (loggedIn && d.method !== "GET" && d.method !== "HEAD" && d.method !== "OPTIONS") {
      let body = "";
      try { body = (d.uploadData || []).map(x => x.bytes ? x.bytes.toString("latin1") : "").join("").slice(0, 3000); } catch (e) { }
      const readish = /operation=read|action=(?:get|read|load)|"?method"?\s*[:=]\s*"?(?:get|do)\b|GetDevice|Get[A-Z]\w*Settings|getStatus|query/i.test(url2 + " " + body);
      if (!readish || WRITE_URL.test(body) || /operation=write|"?method"?\s*[:=]\s*"?set\b|Set[A-Z]\w*Settings/i.test(body)) { blocked++; return cb({ cancel: true }); }
    }
    cb({});
  });
  ses.setPermissionRequestHandler((wc, p, cb) => cb(false));
  const w = new BrowserWindow({ show: false, width: 1280, height: 900, webPreferences: { session: ses, contextIsolation: true, sandbox: true, nodeIntegration: false, javascript: true } });
  w.webContents.setAudioMuted(true);
  w.webContents.on("certificate-error", (ev, u, err, cert, cb) => { ev.preventDefault(); cb(true); });   // a device on the local network
  w.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
  w.webContents.on("will-prevent-unload", ev => ev.preventDefault());
  let auth = 0;
  w.webContents.on("login", (ev, det, a, cb) => { ev.preventDefault(); const L = logins[auth++]; if (L) cb(L.u, L.p); else cb(); });
  const frames = () => w.isDestroyed() ? [] : w.webContents.mainFrame.framesInSubtree;
  const run = js => Promise.all(frames().map(f => f.executeJavaScript(js).catch(() => null)));
  const pages = [], all = [];   // all: the full text of the pages with MAC addresses (the device lists are long)
  let used = -1, err = "";
  try {
    await w.loadURL(url).catch(() => { });
    await wait(2500);
    // log in: each login once; a password field still on screen = it did not fit
    let pw = (await run(HAS_PW)).some(Boolean);
    // 1.9.32: an admin page that draws itself with a script (TP-Link JetStream: the title is still "Loading...") has no form
    // yet after 2.5 s - no password was ever typed, and the result said "no password fits". Wait for the form (up to ~14 s more).
    // 1.9.33: 9 s for any page (a splash text made it look drawn), up to ~17 s while it still says it is loading.
    for (let t = 0; !pw && !auth && t < 10 && Date.now() < deadline - 25000 && (t < 5 || (await run(LOADING)).some(Boolean)); t++) { await wait(1700); pw = (await run(HAS_PW)).some(Boolean); }
    const sawForm = pw;
    if (!pw && auth) used = auth - 1;   // HTTP basic auth answered
    for (let i = 0; pw && i < logins.length && Date.now() < deadline - 15000; i++) {
      await run(FILL.trim() + "(" + JSON.stringify(logins[i].u) + "," + JSON.stringify(logins[i].p) + ",true)");
      await wait(5500);
      pw = (await run(HAS_PW)).some(Boolean);
      if (!pw) used = i;
    }
    if (pw) { err = "login"; return { loggedIn: false, used: -1, pages, blocked, err }; }
    if (!sawForm && !auth) err = "no-form" + (blocked ? ":" + blocked : "");   // nothing asked for a password: no login was tried (the pages are still read)
    loggedIn = true;
    const grab = async label => {
      const r = (await run(PAGE_TEXT)).filter(x => x && x.t);
      const full = mask(r.map(x => x.t).join("\n"));
      if (CLIENTS_PAGE.test(label) || MAC_RE.test(full)) { MAC_RE.lastIndex = 0; all.push({ name: label, text: full.slice(0, 60000) }); }
      const t = full.slice(0, 9000);
      if (t && !pages.some(p => p.text === t)) pages.push({ name: label, title: clean((r[0] || {}).title).slice(0, 80), text: t });
    };
    await grab("home");
    // the menu items worth reading, from every frame; each clicked once (a menu click navigates - nothing is saved)
    const lists = await Promise.all(frames().map(f => f.executeJavaScript(LINKS(WANT.toString(), DANGER.toString())).then(l => ({ f, l: l || [] })).catch(() => ({ f, l: [] }))));
    const items = [];
    for (const { f, l } of lists) for (const x of l) if (!items.some(y => y.t === x.t)) items.push({ f, ...x });
    items.sort((a, b) => CLIENTS_PAGE.test(b.t) - CLIENTS_PAGE.test(a.t));   // 📋 the device lists first
    for (const it of items.slice(0, 16)) {
      if (Date.now() > deadline - 6000 || pages.length >= 14) break;
      try { await it.f.executeJavaScript(CLICK(it.k)); } catch (e) { continue; }
      await wait(2800);
      if ((await run(HAS_PW)).some(Boolean)) { err = "logged-out"; break; }   // a click that logged out: stop
      await grab(it.t);
    }
  } catch (e) { err = String(e && e.message || e).slice(0, 120); }
  finally { try { if (!w.isDestroyed()) w.destroy(); } catch (e) { } try { ses.clearStorageData(); } catch (e) { } }
  const total = pages.reduce((a, p) => a + p.text.length, 0);
  if (total > 45000) { const per = Math.floor(45000 / pages.length); pages.forEach(p => { p.text = p.text.slice(0, per); }); }
  const clients = attachedIn(all);
  return { loggedIn, used, pages, blocked, err, clients };
}

/**
 * opts: { host, url, logins: [{u,p}], ports }  ->  { at, host, net: {...}, model, admin: { loggedIn, used, pages, blocked, err } }
 */
async function diagnose(electron, FILL, opts) {
  const { BrowserWindow, session } = electron;
  const t0 = Date.now(), deadline = t0 + 110000;
  const host = String(opts.host || "");
  const pm = String(opts.url || "").match(/^https?:\/\/[^/:]+:(\d+)/i);
  const port = pm ? +pm[1] : /^https/i.test(opts.url || "") ? 443 : 80;
  const [ping, inet, webMs] = await Promise.all([pingN(host, 10), pingN("8.8.8.8", 4), tcpTime(host, port)]);
  const model = await modelProbe(host, null, null).catch(() => null);
  const logins = (opts.logins || []).filter(x => x && x.p).slice(0, 6);
  let admin = { loggedIn: false, used: -1, pages: [], clients: [], blocked: 0, err: webMs < 0 ? "no-web" : logins.length ? "" : "no-pass" };
  if (webMs >= 0 && logins.length) admin = await readAdmin(BrowserWindow, session, FILL, opts.url, logins, deadline);
  if (!model || !model.model) {   // the model as written in the status pages
    const txt = admin.pages.map(p => p.title + " " + p.text).join("\n");
    const m = modelIn(txt);
    if (m) Object.assign(model || {}, { maker: makerOf(txt + " " + m), model: m, fw: fwIn(txt), src: "admin" });
  }
  return { at: Date.now(), took: Date.now() - t0, host, port, net: { ping, inet, webMs }, model: model || null,
    admin: { loggedIn: admin.loggedIn, used: admin.used, pages: admin.pages, clients: admin.clients || [], blocked: admin.blocked, err: admin.err } };
}

module.exports = { attachedIn, modelProbe, ssdpSearch, diagnose, modelIn, makerOf, fwIn, mask, DANGER, WRITE_URL };
