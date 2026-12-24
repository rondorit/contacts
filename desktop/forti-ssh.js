// 🔌 Reading a Fortinet (FortiGate / FortiSwitch) over SSH with an admin user and password - no change in the Forti's settings
// (no SNMP, no API token). Read-only commands only:
//   get system arp                                  - every IP <-> MAC the Forti knows, on all its networks / VLANs
//   execute dhcp lease-list                         - the addresses its DHCP gave (also devices that are quiet now)
//   diagnose switch-controller switch-info mac-table - the MAC table of FortiSwitches managed by the FortiGate (port per MAC)
// The result has the same shape as the SNMP read: [{ mac: "AA:BB:CC:DD:EE:FF", port, vlan, ip }].
const MAC_RE = /\b([0-9a-f]{2}(?:[:-][0-9a-f]{2}){5})\b/i;
const IP_RE = /\b(\d{1,3}(?:\.\d{1,3}){3})\b/;
const macF = m => m.toUpperCase().replace(/-/g, ":");

/** get system arp: "175.16.0.1  0  bc:0f:9a:dd:5a:54 internal" -> { mac, ip, iface } */
function parseArp(out) {
  const rows = [];
  for (const l of String(out || "").split(/\r?\n/)) {
    const m = l.match(MAC_RE), ip = l.match(IP_RE);
    if (!m || !ip || /^0{2}([:-]0{2}){5}$/.test(m[1])) continue;
    const after = l.slice(l.indexOf(m[1]) + m[1].length).trim().split(/\s+/)[0] || "";
    rows.push({ mac: macF(m[1]), ip: ip[1], iface: after });
  }
  return rows;
}

/** execute dhcp lease-list: interface header lines, then "IP MAC hostname ..." -> { mac, ip, iface, name } */
function parseDhcp(out) {
  const rows = [];
  let iface = "";
  for (const l of String(out || "").split(/\r?\n/)) {
    const t = l.trim();
    if (!t) continue;
    const m = t.match(MAC_RE), ip = t.match(IP_RE);
    if (!m && !ip && /^[\w.\-]+$/.test(t)) { iface = t; continue; }   // a bare word line = the interface the next leases are on
    if (!m || !ip) continue;
    const name = t.slice(t.indexOf(m[1]) + m[1].length).trim().split(/\s+/)[0] || "";
    rows.push({ mac: macF(m[1]), ip: ip[1], iface, name: /^\d|^(Mon|Tue|Wed|Thu|Fri|Sat|Sun)$/.test(name) ? "" : name });
  }
  return rows;
}

/** diagnose switch-controller switch-info mac-table: "<switch serial> :" then "mac  port  vlan" rows -> { mac, port, vlan, sw } */
function parseMacTable(out) {
  const rows = [];
  let sw = "";
  for (const l of String(out || "").split(/\r?\n/)) {
    const t = l.trim();
    const h = t.match(/^([A-Za-z0-9_\-]+)\s*:\s*$/);
    if (h) { sw = h[1]; continue; }
    const m = t.match(MAC_RE);
    if (!m) continue;
    const toks = t.slice(t.indexOf(m[1]) + m[1].length).trim().split(/\s+/).filter(Boolean);
    const port = toks.find(x => /^[A-Za-z][\w.\-]*\d$/.test(x) && !IP_RE.test(x)) || toks[0] || "";
    const vlan = toks.find(x => /^\d{1,4}$/.test(x)) || "";
    rows.push({ mac: macF(m[1]), port, vlan: vlan ? Number(vlan) : 0, sw });
  }
  return rows;
}

/** One row per MAC: the switch port (FortiSwitch) when known, else the Forti's interface; the IP from ARP / DHCP.
 *  arp / sw = the MAC is in the ARP table / on a FortiSwitch port right now; a row with neither is a DHCP lease only,
 *  which stays for days after the device is gone - so it gives an address, not proof that the device is connected. */
function merge(arp, dhcp, table) {
  const by = new Map();
  const get = mac => { if (!by.has(mac)) by.set(mac, { mac, port: "", vlan: 0, ip: "", name: "", arp: false, sw: false }); return by.get(mac); };
  for (const r of table) { const x = get(r.mac); x.port = (r.sw ? r.sw + " " : "") + r.port; x.vlan = r.vlan; x.sw = true; }
  for (const r of dhcp) { const x = get(r.mac); x.ip = x.ip || r.ip; x.name = x.name || r.name; if (!x.port && r.iface) x.port = r.iface; }
  for (const r of arp) { const x = get(r.mac); x.ip = r.ip || x.ip; x.arp = true; if (!x.port && r.iface) x.port = r.iface; }   // ARP = the address now
  return [...by.values()].filter(r => r.mac.replace(/[^0-9A-F]/g, "").length === 12);
}

/** Runs one command over an open ssh2 connection (exec channel); "" on a command the Forti does not have. */
function run(conn, cmd, ms = 25000) {
  return new Promise(res => {
    let out = "", done = false;
    const end = () => { if (!done) { done = true; res(out); } };
    const to = setTimeout(end, ms);
    conn.exec(cmd, (err, st) => {
      if (err) { clearTimeout(to); end(); return; }
      st.on("data", d => { out += d; if (out.length > 4e6) st.close(); });
      st.stderr.on("data", d => { out += d; });
      st.on("close", () => { clearTimeout(to); end(); });
    });
  });
}

/** Logs in, reads, logs out. Throws a short error text (wrong password / no SSH / unreachable). */
/** "175.16.0.1" or "175.16.0.1:2222" -> { host, port } (SSH: 22 unless a port is written). A web-admin port (443 / 7443 / 80 / 8443) is not SSH: ignored. */
function hostPort(h) {
  const m = String(h || "").trim().replace(/^[a-z]+:\/\//i, "").match(/^([^:\/\s]+)(?::(\d{1,5}))?/);
  const host = m ? m[1] : String(h || ""), p = m && m[2] ? Number(m[2]) : 22;
  return { host, port: [80, 443, 7443, 8443, 10443].includes(p) ? 22 : p, raw: m && m[2] ? Number(m[2]) : 0 };
}
// 🌐 The same read over HTTPS, as the Forti's own web admin does (session login with the user / password, then the read-only
// monitor API): for a Forti whose admin is reached in the browser (e.g. :7443) and has no SSH. Self-signed certificate accepted
// (the Forti on the local network). Endpoints: monitor/network/arp (system/arp before 6.4), monitor/system/dhcp,
// monitor/switch-controller/detected-device; monitor/user/device/query when the first two are empty. Every read keeps the HTTP
// status the Forti answered, so an empty result says why (403 no permission / 404 not in this version / 0 rows).
function req(host, port, method, path, body, headers, ms = 8000) {
  return new Promise((res, rej) => {
    const r = require("https").request({ host, port, method, path, rejectUnauthorized: false, timeout: ms,
      headers: Object.assign({ "Accept": "application/json" }, headers || {}, body ? { "Content-Length": Buffer.byteLength(body) } : {}) }, rs => {
      let d = ""; rs.setEncoding("utf8"); rs.on("data", c => { d += c; if (d.length > 2e7) r.destroy(); }); rs.on("end", () => res({ status: rs.statusCode, headers: rs.headers, body: d }));
    });
    r.on("timeout", () => r.destroy(new Error("ETIMEDOUT"))); r.on("error", rej);
    if (body) r.write(body); r.end();
  });
}
/** A monitor answer -> its rows. One VDOM: { results: [...] }; "vdom=*": [{ vdom, results: [...] }, ...]. */
function resultsOf(j) {
  if (Array.isArray(j)) return j.reduce((all, x) => all.concat(x && Array.isArray(x.results) ? x.results : []), []);
  return j && Array.isArray(j.results) ? j.results : [];
}
/** What one source answered, for the message shown to the user: the HTTP status as the Forti gave it - never a guess. */
function sourceNote(s) {
  if (!s) return "לא נשאל";
  if (s.err) return s.err;
  if (s.status === 200) return s.json ? s.n + " רשומות" : "תשובה שאינה JSON";
  if (s.status === 401) return "401 לא מחובר";
  if (s.status === 403) return "403 אין הרשאה";
  if (s.status === 404) return "404 לא קיים בגרסה";
  if (s.status === 424) return "424 VDOM / תלות חסרה";
  if (s.status >= 300 && s.status < 400) return s.status + " הפניה לדף הכניסה";
  return String(s.status);
}
/** "no-macs: Forti v7.2.8 (vdom root) · ARP: 404 לא קיים בגרסה · DHCP: 0 רשומות · סוויץ': 403 אין הרשאה" */
function explain(info, src) {
  const head = "Forti" + (info.version ? " " + info.version : "") + (info.vdom ? " (vdom " + info.vdom + ")" : "");
  return "no-macs: " + head + " · ARP: " + sourceNote(src.arp) + " · DHCP: " + sourceNote(src.dhcp) + " · סוויץ': " + sourceNote(src.sw) + (src.dev ? " · מכשירים: " + sourceNote(src.dev) : "");
}
async function fortiHttpsRead(host, port, user, pass, reqFn, opts) {
  const rq = reqFn || req;
  const jar = {};
  const keep = rs => [].concat(rs.headers["set-cookie"] || []).forEach(c => { const m = c.match(/^([^=;]+)=([^;]*)/); if (m) jar[m[1]] = m[2]; });
  const cookie = () => Object.entries(jar).map(([k, v]) => k + "=" + v).join("; ");
  const authed = () => Object.keys(jar).some(k => /^(APSCOOKIE|session_key)/i.test(k));
  const parse = b => { try { return JSON.parse(b); } catch (e) { return null; } };
  // The login, as Fortinet's own tools do it. FortiOS 7.x: POST /api/v2/authentication with request_key -> the answer carries
  // "LOGIN_SUCCESS" and a session_key, sent on every read as "Authorization: Bearer" (from 7.6.3 the cookie of /logincheck no
  // longer opens the API). The login banners, when the Forti has them, are acknowledged in the same request - without that the
  // session stays closed. An older Forti does not know this address (no status_message in its answer): /logincheck, cookie session.
  let r = await rq(host, port, "POST", "/api/v2/authentication", JSON.stringify({ username: user, secretkey: pass, password: pass, ack_pre_disclaimer: true, ack_post_disclaimer: true, request_key: true }), { "Content-Type": "application/json" });
  keep(r);
  const j0 = parse(r.body) || {};
  let said = String(j0.status_message || ""), api = false, bearer = "";   // said: what the Forti answered about the login, for the error
  if (/LOGIN_SUCCESS/.test(String(r.body || ""))) { api = true; bearer = String(j0.session_key || ""); }
  else if (said) throw new Error("https-auth: " + said);   // the Forti answered the login and refused it: no second attempt (lock-out)
  else {
    for (const k of Object.keys(jar)) delete jar[k];
    r = await rq(host, port, "POST", "/logincheck", "username=" + encodeURIComponent(user) + "&secretkey=" + encodeURIComponent(pass) + "&ajax=1", { "Content-Type": "application/x-www-form-urlencoded" });
    keep(r);
    // /logincheck answers with one digit first: 1 = in, 0 = wrong user / password, 2 = locked out, 3 = a second factor is asked
    const d = String(r.body || "").trim().charAt(0);
    if (/^[023]$/.test(d) || !authed()) throw new Error("https-auth" + (/^[0-9]$/.test(d) ? ": logincheck ענה " + d + ({ "0": " (שם משתמש / סיסמה נדחו)", "2": " (המשתמש נעול)", "3": " (נדרש אימות דו-שלבי)" }[d] || "") : ""));
  }
  if (!bearer && !authed()) throw new Error("https-auth: " + (said || "no-session") + " – בלי מפתח חיבור");
  // the CSRF cookie: "ccsrftoken" (older) / "ccsrf_token_<port>_<hash>" (7.6.3+)
  const csrf = (Object.entries(jar).find(([k]) => /^ccsrf_?token/i.test(k)) || [, ""])[1].replace(/"/g, "");
  const auth = () => Object.assign({ "X-CSRFTOKEN": csrf }, cookie() ? { Cookie: cookie() } : {}, bearer ? { Authorization: "Bearer " + bearer } : {});
  // one read: the status and the rows as the Forti answered them (an error is kept, not turned into an empty list)
  const get = async path => {
    try {
      const x = await rq(host, port, "GET", path, null, auth(), 20000);
      const j = parse(x.body), rows = x.status === 200 ? resultsOf(j) : [];
      return { status: x.status, json: !!j, rows, n: rows.length, j };
    } catch (e) { return { status: 0, json: false, rows: [], n: 0, err: String(e.code || e.message || e).slice(0, 30) }; }
  };
  const first = async paths => { let s; for (const p of paths) { s = await get(p); if (![400, 404, 405].includes(s.status)) break; } return s; };
  try {
    // is the session really open? A cookie alone does not say so: a Forti can hand one out and still refuse every read.
    const st = await get("/api/v2/monitor/system/status");
    const info = { version: String((st.j && st.j.version) || ""), vdom: String((st.j && !Array.isArray(st.j) && st.j.vdom) || "") };
    if (st.status === 401) throw new Error("https-auth: session-401 – ה-Forti נתן עוגיית כניסה אבל דוחה את הקריאות" + (said ? " (" + said + ")" : ""));
    const read = async q => {
      const src = {};
      src.arp = await first(["/api/v2/monitor/network/arp" + q, "/api/v2/monitor/system/arp" + q]);   // network/arp: FortiOS 6.4+; system/arp: older
      src.dhcp = await get("/api/v2/monitor/system/dhcp" + q);
      src.sw = await get("/api/v2/monitor/switch-controller/detected-device" + q);
      // no ARP and no DHCP: the Forti's own device list (Users & Devices) also has a MAC and an address per device
      if (!src.arp.n && !src.dhcp.n) src.dev = await get("/api/v2/monitor/user/device/query" + q);
      return src;
    };
    const rowsOf = src => {
      const A = src.arp.rows.filter(x => x && x.mac).map(x => ({ mac: macF(x.mac), ip: x.ip || "", iface: x.interface || "" }));
      const D = src.dhcp.rows.concat(src.dev ? src.dev.rows.map(x => x && ({ mac: x.mac, ip: x.ipv4_address || x.ip, interface: x.detected_interface || x.interface, hostname: x.hostname })) : [])
        .filter(x => x && x.mac).map(x => ({ mac: macF(x.mac), ip: x.ip || "", iface: x.interface || "", name: x.hostname || "" }));
      const T = src.sw.rows.filter(x => x && x.mac).map(x => ({ mac: macF(x.mac), port: x.port_name || x.port || "", vlan: Number(x.vlan_id || 0), sw: x.switch_id || "" }));
      return merge(A, D, T);
    };
    let src = await read(""), rows = rowsOf(src);
    // answered, and empty: the networks may live in another VDOM than this admin's default one -> the same reads over all VDOMs
    if (!rows.length && [src.arp, src.dhcp, src.sw].some(s => s.status === 200)) {
      const all = await read("?vdom=*"), more = rowsOf(all);
      if (more.length) { src = all; rows = more; }
    }
    if (!rows.length) throw new Error(explain(info, src));
    // 🏷️ 1.9.12 - the names: a DHCP lease carries the host name; the Forti's own device list (Users & Devices) also knows
    // devices with a fixed address, and the maker / system of each. Asked only on a read somebody asked for (opts.names),
    // not on the periodic "is this MAC connected" read - one more request there would buy nothing.
    if (opts && opts.names && !src.dev && rows.some(r => !r.name || !r.vendor)) {
      const dev = await get("/api/v2/monitor/user/device/query").catch(() => null);
      const by = {};
      for (const x of (dev && dev.rows) || []) if (x && x.mac) by[macF(x.mac)] = x;
      for (const r of rows) {
        const x = by[r.mac]; if (!x) continue;
        r.name = r.name || String(x.hostname || x.host_name || x.alias || "");
        r.vendor = String(x.hardware_vendor || x.hardware_family || x.vendor || "");
        r.os = String(x.os_name || "") + (x.os_version ? " " + x.os_version : "");
      }
    }
    return rows;
  } finally { (api ? rq(host, port, "DELETE", "/api/v2/authentication", null, auth(), 4000) : rq(host, port, "POST", "/logout", "", auth(), 4000)).catch(() => { }); }
}

/** HTTPS first (the port written in the address, else 443 then 7443), SSH when no web admin answers. */
async function fortiRead(hostIn, user, pass, opts) {
  const { host, port, raw } = hostPort(hostIn);
  const webPorts = raw && raw !== 22 ? [raw] : (raw === 22 ? [] : [443, 7443]);
  let webErr = "";
  for (const wp of webPorts) {
    try { return await fortiHttpsRead(host, wp, user, pass, null, opts); }
    catch (e) { const m = String(e.message || e); if (/https-auth|no-macs/.test(m)) throw e; webErr = wp + ": " + (e.code || m); }   // reached the web admin -> its answer stands
  }
  try { return await fortiSshOnly(host, port, user, pass); }
  catch (e) { throw new Error(String(e.message || e) + (webErr ? " (https " + webErr + ")" : "")); }
}
async function fortiSshOnly(host, port, user, pass) {
  const { Client } = require("ssh2");
  const conn = new Client();
  await new Promise((res, rej) => {
    conn.on("ready", res).on("error", e => rej(new Error(e.level === "client-authentication" ? "ssh-auth" : (e.code || e.message || "ssh"))));
    conn.connect({ host, port, username: user, password: pass, readyTimeout: 15000, tryKeyboard: true });
    conn.on("keyboard-interactive", (n, i, l, prompts, finish) => finish(prompts.map(() => pass)));
  });
  try {
    const arpOut = await run(conn, "get system arp");
    const dhcpOut = await run(conn, "execute dhcp lease-list");
    const tblOut = await run(conn, "diagnose switch-controller switch-info mac-table");
    let rows = merge(parseArp(arpOut), parseDhcp(dhcpOut), parseMacTable(tblOut));
    let shellOut = "";
    if (!rows.length) {
      // some Fortis answer nothing on an exec channel, or need the VDOM first: the same commands in an interactive shell
      // ("--More--" pages answered with a space; with VDOMs: config vdom / edit root first)
      const vd = /vdom/i.test(arpOut + dhcpOut);
      shellOut = await shell(conn, (vd ? ["config vdom", "edit root"] : []).concat(["get system arp", "execute dhcp lease-list"], vd ? ["end"] : []));
      rows = merge(parseArp(shellOut), [], parseMacTable(shellOut));
    }
    if (!rows.length) {
      // what the Forti answered, for the error shown to the user (first line of each command)
      const first = x => (String(x || "").trim().split(/\r?\n/).find(l => l.trim()) || "(ריק)").trim().slice(0, 80);
      throw new Error("no-macs: arp: " + first(arpOut) + " | dhcp: " + first(dhcpOut) + " | shell: " + first(shellOut.replace(/^[^\n]*[#$>]\s*$/gm, "")));
    }
    return rows;
  } finally { try { conn.end(); } catch (e) { } }
}

/** An interactive shell: sends [cmds] one by one, answers "--More--" with a space, ends 3 s after the output goes quiet. */
function shell(conn, cmds, ms = 45000) {
  return new Promise(res => {
    let out = "", done = false, idle = null;
    const end = st => { if (done) return; done = true; clearTimeout(idle); clearTimeout(to); try { st && st.end("exit\n"); } catch (e) { } res(out); };
    const to = setTimeout(() => end(null), ms);
    conn.shell({ term: "vt100", cols: 200, rows: 1000 }, (err, st) => {
      if (err) { end(null); return; }
      let i = 0;
      const next = () => { if (i < cmds.length) st.write(cmds[i++] + "\n"); else idle = setTimeout(() => end(st), 3000); };
      st.on("data", d => {
        out += d; if (out.length > 4e6) return end(st);
        if (/--More--\s*$/.test(out)) { st.write(" "); return; }
        clearTimeout(idle);
        idle = setTimeout(next, 1500);   // the prompt is back (quiet 1.5 s): the next command
      });
      st.on("close", () => end(null));
      setTimeout(next, 1500);
    });
  });
}

module.exports = { fortiRead, fortiHttpsRead, hostPort, parseArp, parseDhcp, parseMacTable, merge, resultsOf, sourceNote, explain };
