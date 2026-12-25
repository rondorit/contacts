// 🔐 Reading a switch / router over SSH, READ ONLY (On IT for Windows 1.9.17) - for the deep investigation (dev-inv.js).
// Logs in with a user and password, recognises what it is talking to (Cisco-like CLI, HP / Aruba, MikroTik RouterOS,
// Ubiquiti EdgeSwitch, a Linux shell: EdgeRouter / UniFi / OpenWrt) and runs a FIXED list of "show" / "print" commands of that
// dialect - version, serial, MAC table, ARP, DHCP leases, neighbours. Nothing else is ever sent: no "enable", no "configure",
// nothing built from what the device answers. The parsers are pure and tested in test-ssh.js (with outputs as the devices print them).
const MAC_ANY = /\b(?:[0-9a-f]{2}(?:[:-][0-9a-f]{2}){5}|[0-9a-f]{4}\.[0-9a-f]{4}\.[0-9a-f]{4}|[0-9a-f]{6}-[0-9a-f]{6})\b/i;
const IP_RE = /\b(\d{1,3}(?:\.\d{1,3}){3})\b/;
const macF = m => { const h = String(m || "").toUpperCase().replace(/[^0-9A-F]/g, ""); return h.length === 12 && !/^(0{12}|F{12})$/.test(h) ? h.replace(/(..)(?!$)/g, "$1:") : ""; };
const clean = s => String(s || "").replace(/\x1b\[[0-9;?]*[A-Za-z]/g, "").replace(/\x1b[=>]/g, "").replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g, "").replace(/\r/g, "");

// the commands of each dialect - all of them only print
const CMDS = {
  cisco: ["terminal length 0", "show version", "show inventory", "show mac address-table", "show ip arp", "show lldp neighbors", "show cdp neighbors"],
  hp: ["no page", "show system", "show version", "show mac-address", "show arp", "show lldp info remote-device"],
  mikrotik: ["/system resource print", "/system routerboard print", "/system identity print", "/interface bridge host print without-paging",
    "/ip arp print without-paging", "/ip dhcp-server lease print without-paging", "/ip neighbor print without-paging"],
  edgeswitch: ["terminal length 0", "show version", "show mac-addr-table", "show arp", "show lldp remote-device all"],
  linux: ["cat /etc/version /etc/board.info /etc/openwrt_release 2>/dev/null; uname -a", "ip neigh 2>/dev/null || cat /proc/net/arp",
    "cat /tmp/dhcp.leases /var/run/dnsmasq-dhcp.leases /config/dhcpd.leases 2>/dev/null | head -n 600", "brctl showmacs br0 2>/dev/null | head -n 600"],
};
/** which dialect: from the first screen (banner + prompt), then from what "show version" printed */
function dialectOf(banner, ver) {
  const b = clean(banner), v = clean(ver || "");
  if (/\[[^\]\s]+@[^\]]+\]\s*[>#]\s*$/.test(b.trimEnd()) || /MikroTik|RouterOS/i.test(b)) return "mikrotik";
  if (/EdgeSwitch|\(UBNT[^)]*\)\s*[>#]/i.test(b + v)) return "edgeswitch";
  if (/[\w.\-]+@[\w.\-]+:[^\n]*[$#]\s*$/.test(b.trimEnd()) || /BusyBox|EdgeOS|Welcome to (?:Edge|Ubuntu|Debian)|OpenWrt/i.test(b)) return "linux";
  if (/ProCurve|Aruba|Hewlett|HP-|HPE|Image stamp|Boot Image/i.test(b + v)) return "hp";
  if (/Cisco|IOS|NX-OS|Catalyst|uptime is|Invalid input detected/i.test(b + v)) return "cisco";
  return v ? "cisco" : "";   // a CLI that answered "show version" with something: read as the Cisco-like tables
}
const first = (text, res) => { for (const re of res) { const m = String(text).match(re); if (m && m[1]) return m[1].trim().replace(/[",;]+$/, "").slice(0, 80); } return ""; };
/** { maker, model, serial, fw, name } from the version / system / inventory commands */
function versionOf(dialect, text) {
  const t = clean(text);
  if (dialect === "mikrotik") return { maker: "MikroTik", model: first(t, [/^\s*model:\s*(.+)$/mi, /^\s*board-name:\s*(.+)$/mi]), serial: first(t, [/^\s*serial-number:\s*(\S+)/mi]),
    fw: first(t, [/^\s*version:\s*(\S+)/mi, /^\s*current-firmware:\s*(\S+)/mi]), name: first(t, [/^\s*name:\s*(.+)$/mi]) };
  if (dialect === "hp") return { maker: /aruba/i.test(t) ? "Aruba" : "HP", model: first(t, [/^\s*(?:Product Name|System Description)\s*:\s*(.+)$/mi, /\b((?:ProCurve|Aruba|HP)[^\n,]*Switch[^\n,]*)/i]),
    serial: first(t, [/Serial Number\s*:\s*(\S+)/i]), fw: first(t, [/(?:Software revision|Firmware revision|Software Version)\s*:\s*(\S+)/i, /^\s*([A-Z]{1,2}\.\d+\.\d+\S*)\s*$/m]), name: first(t, [/System Name\s*:\s*(\S.*?)\s{2,}|System Name\s*:\s*(\S+)/i]) };
  if (dialect === "edgeswitch") return { maker: "Ubiquiti", model: first(t, [/Machine Model\.*\s*(\S.*)$/mi, /System Description\.*\s*(\S.*)$/mi]), serial: first(t, [/Serial Number\.*\s*(\S+)/i]),
    fw: first(t, [/Software Version\.*\s*(\S+)/i]), name: "" };
  if (dialect === "linux") return { maker: /ubnt|edgeos|unifi|EdgeRouter/i.test(t) ? "Ubiquiti" : /openwrt/i.test(t) ? "OpenWrt" : "", model: first(t, [/board\.name=(.+)$/mi, /DISTRIB_DESCRIPTION=["']?([^"'\n]+)/i]),
    serial: first(t, [/board\.serial=(\S+)/i, /board\.hwaddr=(\S+)/i]), fw: first(t, [/^(?:EdgeRouter|UniFi|U\w+)\.?[\w.\-]*v(\d[\w.\-]+)/mi, /DISTRIB_RELEASE=["']?([^"'\n]+)/i, /^(v?\d+\.\d+[\w.\-]*)$/m]), name: "" };
  // Cisco-like
  return { maker: /cisco/i.test(t) ? "Cisco" : "", model: first(t, [/Model [Nn]umber\s*:\s*(\S+)/, /PID:\s*([A-Za-z0-9\-+\/]+)/, /^[Cc]isco\s+(\S+)\s+\(.*\)\s+processor/m, /^\s*Model\s*:\s*(\S+)/mi]),
    serial: first(t, [/System [Ss]erial [Nn]umber\s*:\s*(\S+)/, /SN:\s*([A-Za-z0-9]+)/, /Processor board ID\s+(\S+)/, /^\s*Serial (?:Number|No\.?)\s*:\s*(\S+)/mi]),
    fw: first(t, [/Version\s+([0-9][\w.()\-]+)/, /Software Version\s*:\s*(\S+)/i]), name: first(t, [/^(\S+)\s+uptime is/m]) };
}
/** the MAC table: [{ mac, port, vlan }] */
function macRows(dialect, text) {
  const rows = [], seen = new Set();
  for (const l of clean(text).split("\n")) {
    const m = l.match(MAC_ANY);
    if (!m) continue;
    const mac = macF(m[0]);
    if (!mac) continue;
    const before = l.slice(0, m.index).trim().split(/\s+/).filter(Boolean), after = l.slice(m.index + m[0].length).trim().split(/\s+/).filter(Boolean);
    let port = "", vlan = 0;
    if (dialect === "hp") { port = after[0] || ""; vlan = Number(after[1]) || 0; }                                   // 001a2b-3c4d5e 12   10
    else if (dialect === "mikrotik") { port = after.find(x => /^[A-Za-z]/.test(x)) || ""; vlan = Number(after.find(x => /^\d{1,4}$/.test(x))) || 0; }   // 0 D AA:BB:.. ether3 bridge
    else if (dialect === "linux") { if (/\byes\b/.test(l)) continue; port = before[0] ? "port " + before[0] : ""; }     // brctl: "  2  aa:bb:..  no  12.3" (yes = its own)
    else { vlan = Number(before.find(x => /^\d{1,4}$/.test(x))) || 0; port = [...after].reverse().find(x => /^[A-Za-z]/.test(x) && !/^(DYNAMIC|STATIC|Learned|Management|dynamic|static|ip|ipx|other|assigned|self|igmp)$/i.test(x)) || ""; }
    if (/^(CPU|Router|Switch|sup-eth\d*|vlan\d*)$/i.test(port)) continue;                                              // its own addresses
    const k = mac + "|" + vlan;
    if (seen.has(k)) continue;
    seen.add(k); rows.push({ mac, port: port.slice(0, 40), vlan });
    if (rows.length >= 4000) break;
  }
  return rows;
}
/** ARP tables and DHCP leases: [{ mac, ip, name }] */
function arpRows(text) {
  const rows = [], seen = new Set();
  for (const l of clean(text).split("\n")) {
    const m = l.match(MAC_ANY), ip = l.match(IP_RE);
    if (!m || !ip) continue;
    const mac = macF(m[0]);
    if (!mac || seen.has(mac)) continue;
    // a host name after the MAC (dnsmasq: "<time> <mac> <ip> <name>", RouterOS leases: "... <mac> <name> <server>")
    const tail = l.slice(Math.max(m.index + m[0].length, ip.index + ip[0].length)).trim().split(/\s+/)[0] || "";
    const name = /^[A-Za-z][\w.\-]{1,40}$/.test(tail) && !/^(ARPA|dynamic|static|ether\d*|bridge\S*|vlan\d*|REACHABLE|STALE|DELAY|PERMANENT|lladdr|dev|Vlan\d+|Gi\S*|Fa\S*|Te\S*|bound|waiting|offered|dhcp\S*|defconf|internal|external)$/i.test(tail) ? tail : "";
    seen.add(mac); rows.push({ mac, ip: ip[1], name });
    if (rows.length >= 4000) break;
  }
  return rows;
}
/** neighbours (LLDP / CDP / RouterOS neighbors): [{ port, name, rport, mac }] */
function neighRows(dialect, text) {
  const rows = [];
  for (const l of clean(text).split("\n")) {
    const t = l.trim();
    if (!t || /^(Device ID|Capability|Total|LocalPort|-{3,}|Flags|Columns|#|S -|R -)/i.test(t)) continue;
    let r = null;
    if (dialect === "mikrotik") {            // "0 ether2  10.0.0.2  AA:BB:CC:00:00:02  SW-Lobby  ..."
      const m = t.match(MAC_ANY); const tk = t.split(/\s+/);
      if (m && tk.length >= 4) { const after = t.slice(m.index + m[0].length).trim().split(/\s+/)[0] || ""; r = { port: tk.find(x => /^(ether|sfp|bridge|wlan|vlan|combo)/i.test(x)) || "", name: after, rport: "", mac: macF(m[0]) }; }
    } else if (dialect === "hp") {            // "  24        | 00 1a 2b ...  24     24        SW-Core"
      const p = t.split("|");
      if (p.length === 2 && /^\S+$/.test(p[0].trim())) { const tk = p[1].trim().split(/\s{2,}/); r = { port: p[0].trim(), name: tk[tk.length - 1] || "", rport: tk.length >= 3 ? tk[1] : "", mac: "" }; }
    } else {                                  // "SW-Core.lan   Gi1/0/24   120   B,R   Gi0/1"   (LLDP)   /   "SW-Core  Gig 1/0/24  150  S I  WS-C2960  Gig 0/1" (CDP)
      const m = t.match(/^(\S+)\s+((?:Gi|Gig|Fa|Fas|Te|Ten|Eth|Po|Twe|Fo|\d)\S*(?:\s\d\S*)?)\s+(\d+)\s+(.+)$/);
      if (m) { const rest = m[4].trim().split(/\s{2,}|\s(?=(?:Gi|Gig|Fa|Fas|Te|Ten|Eth|Po)\S*\s?\d\S*$)/); r = { port: m[2].replace(/\s/g, ""), name: m[1], rport: (rest[rest.length - 1] || "").replace(/\s/g, ""), mac: "" }; }
    }
    if (r && (r.name || r.mac) && !rows.some(x => x.port === r.port && x.name === r.name)) rows.push({ port: r.port.slice(0, 40), name: r.name.slice(0, 80), rport: r.rport.slice(0, 60), mac: r.mac });
    if (rows.length >= 64) break;
  }
  return rows;
}
/** everything the commands printed ({ cmd: text }) -> { dialect, version, fdb, arp, lldp } */
function parseAll(dialect, out) {
  const get = re => Object.keys(out).filter(c => re.test(c)).map(c => out[c]).join("\n");
  return {
    dialect, version: versionOf(dialect, get(/version|system|inventory|resource|routerboard|identity|board\.info|uname/i)),
    fdb: macRows(dialect, get(/mac[- ]addr|bridge host|showmacs/i)),
    arp: arpRows(get(/\barp\b|lease|ip neigh/i)),
    lldp: neighRows(dialect, get(/lldp|cdp|neighbor/i)),
  };
}

// ---------------------------------------------------------------- the connection
function connect(host, port, user, pass, legacy) {
  const { Client } = require("ssh2");
  const conn = new Client();
  return new Promise((res, rej) => {
    conn.on("ready", () => res(conn)).on("error", e => rej(Object.assign(new Error(e.level === "client-authentication" ? "ssh-auth" : (e.code || e.message || "ssh")), { auth: e.level === "client-authentication" })));
    conn.on("keyboard-interactive", (n, i, l, prompts, finish) => finish(prompts.map(() => pass)));
    const o = { host, port, username: user, password: pass, readyTimeout: 12000, tryKeyboard: true };
    // old switches offer only the old key exchange / ciphers
    if (legacy) o.algorithms = { kex: { append: ["diffie-hellman-group14-sha1", "diffie-hellman-group1-sha1", "diffie-hellman-group-exchange-sha1"] }, serverHostKey: { append: ["ssh-rsa"] }, cipher: { append: ["aes128-cbc", "aes256-cbc"] } };
    try { conn.connect(o); } catch (e) { rej(new Error("ssh-algorithms")); }
  });
}
/** an interactive shell: one command at a time, each one's output apart; pagers answered with a space */
function talk(conn, pick, ms = 70000) {
  return new Promise(res => {
    const out = {}; let buf = "", done = false, idle = null, cur = "", cmds = null, i = 0, banner = "", dialect = "";
    const end = st => { if (done) return; done = true; clearTimeout(idle); clearTimeout(to); try { st && st.end(dialect === "mikrotik" ? "/quit\r" : "exit\r"); } catch (e) { /* closed */ } res({ dialect, out, banner }); };
    const to = setTimeout(() => end(null), ms);
    conn.shell({ term: "vt100", cols: 220, rows: 1000 }, (err, st) => {
      if (err) return end(null);
      const step = () => {
        if (cmds === null) {                               // the first quiet moment: the banner and the prompt
          banner = clean(buf); buf = ""; dialect = dialectOf(banner, "");
          if (!dialect) { cur = "show version"; cmds = "probe"; st.write("show version\r"); return; }
          cmds = pick(dialect); i = 0;
        } else if (cmds === "probe") {
          out["show version"] = clean(buf); buf = ""; dialect = dialectOf(banner, out["show version"]);
          if (!dialect) return end(st);
          cmds = pick(dialect).filter(c => c !== "show version"); i = 0;
        } else { out[cur] = clean(buf).slice(0, 600000); buf = ""; }
        if (i >= cmds.length) return end(st);
        cur = cmds[i++]; st.write(cur + "\r");
      };
      st.on("data", d => {
        buf += d; if (buf.length > 3e6) return end(st);
        if (/(--\s*More\s*--|<-+\s*More\s*-+>|Press any key to continue|\(q\)uit)\s*$/i.test(buf.slice(-80))) { st.write(" "); return; }
        clearTimeout(idle); idle = setTimeout(step, 1600);
      });
      st.on("close", () => end(null));
      idle = setTimeout(step, 2500);
    });
  });
}
/**
 * logins: [{u,p}] tried in order, each once (at most 3). -> { ok, used, dialect, version, fdb, arp, lldp } | { ok: false, err }
 */
async function sshRead(host, logins, port = 22) {
  let err = "ssh";
  for (let k = 0; k < Math.min(3, logins.length); k++) {
    let conn = null;
    try {
      try { conn = await connect(host, port, logins[k].u, logins[k].p, false); }
      catch (e) { if (e.auth) throw e; conn = await connect(host, port, logins[k].u, logins[k].p, true); }
    } catch (e) { err = String(e.message || e); if (e.auth) continue; return { ok: false, err }; }
    try {
      const r = await talk(conn, d => CMDS[d] || []);
      if (!r.dialect) return { ok: true, used: k, dialect: "", version: {}, fdb: [], arp: [], lldp: [] };
      return { ok: true, used: k, ...parseAll(r.dialect, r.out) };
    } finally { try { conn.end(); } catch (e) { /* closed */ } }
  }
  return { ok: false, err };
}

module.exports = { sshRead, dialectOf, versionOf, macRows, arpRows, neighRows, parseAll, CMDS };
