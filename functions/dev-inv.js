// 🔬 Device investigation (orgs/{org}/devInv/{id} -> orgs/{org}/devProfiles/{MAC} + devSecrets/{MAC}): pure decisions, tested in
// test/dev-inv.test.js. A device is investigated in depth once - the first time it is seen - and again only when asked
// (a manager's "🔬 investigate again", or once when it comes back after a fault).

const macKey = (m) => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const s = (v, n) => String(v == null ? "" : v).replace(/\s+/g, " ").trim().slice(0, n);

// 🔑 factory logins, a short list per maker (a wrong login is tried once - never a guessing loop that could lock the device)
const FACTORY = [
  [/tp-?link|mercusys/i, [["admin", "admin"]]],
  [/netgear/i, [["admin", "password"]]],
  [/asus/i, [["admin", "admin"]]],
  [/ubiquiti|ubnt|unifi/i, [["ubnt", "ubnt"]]],
  [/cisco|linksys/i, [["cisco", "cisco"], ["admin", "admin"]]],
  [/huawei/i, [["admin", "admin"], ["root", "admin"]]],
  [/zte/i, [["admin", "admin"], ["user", "user"]]],
  [/hikvision/i, [["admin", "12345"]]],
  [/dahua/i, [["admin", "admin"]]],
  [/d-?link/i, [["admin", "admin"]]],
  [/zyxel/i, [["admin", "1234"]]],
  [/tenda/i, [["admin", "admin"]]],
  [/mikrotik|routerboard/i, [["admin", "admin"]]],
  [/fortinet|fortigate/i, [["admin", "admin"]]],
  [/\bhp\b|hewlett|procurve|aruba/i, [["admin", "admin"]]],
];
/** vendor / maker text -> at most 2 factory logins [{u,p}] (none for an unknown maker but admin/admin) */
function factoryLogins(text) {
  const t = String(text || "");
  for (const [re, l] of FACTORY) if (re.test(t)) return l.slice(0, 2).map(([u, p]) => ({ u, p, src: "factory" }));
  return [{ u: "admin", p: "admin", src: "factory" }];
}
/** the logins to try, in order: the device's saved one, the network table, the organisation's defaults, the factory ones - at most 6 */
function loginsToTry({ saved, ssh, net, defaults, maker }) {
  const out = [];
  const add = (u, p, src) => { if (p && out.length < 6 && !out.some((x) => x.u === u && x.p === p)) out.push({ u: u || "admin", p: String(p), src }); };
  if (saved && saved.p) add(saved.u, saved.p, saved.src === "manual" ? "manual" : "saved");
  if (ssh && ssh.p) add(ssh.u, ssh.p, "ssh");
  if (net && net.pass) add(net.user || "admin", net.pass, "net");
  for (const x of defaults || []) if (x && x.p) add(x.u || (net && net.user) || "admin", x.p, "org");
  for (const x of factoryLogins(maker)) add(x.u, x.p, "factory");
  return out;
}

const IPV4 = /\b(?:\d{1,3}\.){3}\d{1,3}\b/;
/** the admin page of a device, from its address and the ports it is checked on (as the screens build it) */
function adminUrlOf(host, ports) {
  const h = String(host || "").trim(), ps = (Array.isArray(ports) ? ports : []).map(Number);
  if (/^https?:\/\//i.test(h)) return h;
  if (ps.includes(443) && !ps.includes(80)) return "https://" + h;
  const alt = ps.find((x) => [8080, 8000, 8008, 8888, 81].includes(x));
  return alt ? `http://${h}:${alt}` : "http://" + h;
}
/**
 * The request the server writes for a monitored device (reason "first" - when it is added; "fault" - when it comes back).
 * null when it cannot be investigated: not checked by an agent PC, or no MAC (the profile is kept by MAC).
 * A device followed by its MAC on a switch has no address of its own here: byMac - the agent PC finds where it is.
 */
function askFor(d, id, reason, now) {
  const site = String((d && d.site) || "");
  if (!d || d.on === false || !site.startsWith("pc:") || macKey(d.mac).length !== 12) return null;
  const fdb = d.check === "fdb", m = String(d.host || "").match(IPV4);
  const host = fdb ? "" : /^https?:\/\//i.test(String(d.host || "")) ? String(d.host).replace(/^https?:\/\//i, "").replace(/[/:].*$/, "") : m ? m[0] : String(d.host || "").replace(/:\d+$/, "");
  if (!fdb && !host) return null;
  const ports = Array.isArray(d.ports) && d.ports.length ? d.ports : d.port ? [d.port] : [];
  return { by: "server", reason, state: "ask", at: now, pc: site.slice(3), dev: String(id), host, url: !host ? "" : /^https?:\/\//i.test(String(d.host)) ? String(d.host) : /:\d+$/.test(String(d.host)) ? "http://" + String(d.host).trim() : adminUrlOf(host, ports), byMac: fdb || d.idBy === "mac",
    mac: String(d.mac).toUpperCase(), name: s(d.name, 100), client: s(d.client, 100), kind: s(d.kind, 20), maker: s(d.dvendor || d.model, 60) };
}
// a device that names itself like a computer / a phone (DESKTOP-ABC123, Dana-PC, iPhone...) is one
const PC_NAME = /^(desktop|laptop|pc|workstation)[-_]|[-_](pc|laptop|desktop)$|^(macbook|imac|ipad|iphone|galaxy|android|redmi|xiaomi|pixel|oneplus)/i;
const kindByName = (n) => (PC_NAME.test(String(n || "").trim()) ? "pc" : "");
/**
 * The kind of a monitored device, corrected by itself: a list added from the Forti made every device a "router".
 * Only a default kind ("", other, router) is corrected, never one a person chose (kindBy "user").
 * To "pc" - the kind that is not a fault when it is off - only by the device's own name, never by open ports (a router with a
 * shared disk answers like a computer). To the other kinds - by what the investigation found for sure.
 * dev: the monDevices record; prof: { kind, sure } from an investigation, or null. -> the new kind, or "".
 */
function kindFix(dev, prof) {
  const d = dev || {}, cur = String(d.kind || "");
  if (d.kindBy === "user" || !["", "other", "router"].includes(cur)) return "";
  // its own name: as the Forti / DHCP gave it, or the name it was added with ("<client> - DESKTOP-ABC123")
  let k = kindByName(d.dname) || kindByName(String(d.name || "").split(" - ").pop());
  if (!k && prof && prof.sure && prof.kind && !["other", "pc"].includes(prof.kind)) k = String(prof.kind);
  return k && k !== cur ? k : "";
}
/** after a fault: once, when the device is back - and not again within 6 hours (a flapping line) */
const afterFault = (d, now) => !!d && macKey(d.mac).length === 12 && String(d.site || "").startsWith("pc:") && now - (Number(d.invAt) || 0) > 6 * 3600000;
/** a fingerprint of a login as it was handed to the agent: the server finds the one that worked again without the password coming back */
const loginTag = (salt, x) => require("crypto").createHash("sha256").update(`${salt}\n${x.u}\n${x.p}`).digest("hex").slice(0, 16);

/**
 * The agent's data -> the profile (no password in it). prev: the profile before (for what changed). login: { u, src } that worked or null.
 */
function profileOf(data, req, prev, login, now) {
  const d = data || {}, sn = d.snmp || {}, ent = sn.ent || {}, m = d.model || {};
  const behind = (Array.isArray(d.behind) ? d.behind : []).filter((x) => x && macKey(x.mac).length === 12).slice(0, 1500).map((x) => ({
    mac: macKey(x.mac).replace(/(..)(?!$)/g, "$1:"), ip: s(x.ip, 40), name: s(x.name, 60), port: s(x.port, 40), vlan: Number(x.vlan) || 0, src: s(x.src, 12) }));
  const p = {
    mac: macKey(req.mac).replace(/(..)(?!$)/g, "$1:"), ip: s(d.host || req.host, 100), name: s(req.name, 100), client: s(req.client, 100), kind: s(d.kind || req.kind, 20),
    maker: s(m.maker || ent.mfg || req.maker, 60), model: s(m.model || ent.model, 80), fw: s(m.fw || ent.sw, 60), serial: s(ent.serial || d.serial, 60), hw: s(ent.hw, 40),
    sysName: s(sn.name || d.sysName, 80), sysDescr: s(sn.descr, 300), sysLocation: s(sn.location, 120), sysContact: s(sn.contact, 120), sysObjectID: s(sn.oid, 80),
    uptimeSec: Number(sn.uptime) || 0, snmpComm: sn.comm ? (String(sn.comm) === "public" ? "public" : "✔") : "",
    ports: (Array.isArray(d.ports) ? d.ports : []).map(Number).filter((x) => x > 0).slice(0, 40),
    web: s(d.http && d.http.title, 120), webServer: s(d.http && d.http.server, 80), ssh: s(d.ssh, 120), adminUrl: s(req.url || (d.host && d.http ? "http://" + d.host : ""), 200),
    login: login ? { ok: true, user: s(login.u, 60), src: s(login.src, 10), tried: Number(d.tried) || 0 } : { ok: false, user: "", src: "", err: s(d.loginErr, 40), tried: Number(d.tried) || 0 },
    sshLogin: d.sshRead && d.sshRead.ok ? { ok: true, user: s(d.sshRead.user, 60), dialect: s(d.sshRead.dialect, 20), macs: Number(d.sshRead.macs) || 0 } : d.sshRead ? { ok: false, err: s(d.sshRead.err, 40) } : null,
    facts: (Array.isArray(d.facts) ? d.facts : []).slice(0, 40).map((x) => ({ k: s(x && x.k, 30), v: s(x && x.v, 80) })).filter((x) => x.k && x.v),
    ifaces: (Array.isArray(sn.ifaces) ? sn.ifaces : []).slice(0, 128).map((x) => ({ idx: Number(x.idx) || 0, name: s(x.name, 40), alias: s(x.alias, 60), up: !!x.up, mbps: Number(x.mbps) || 0, mac: s(x.mac, 17) })),
    lldp: (Array.isArray(sn.lldp) && sn.lldp.length ? sn.lldp : Array.isArray(d.lldp) ? d.lldp : []).slice(0, 64).map((x) => ({ port: s(x.port, 40), name: s(x.name, 80), rport: s(x.rport, 60), mac: s(x.mac, 17) })),
    behind, behindN: behind.length, pages: (Array.isArray(d.pages) ? d.pages : []).slice(0, 20).map((x) => s(x, 60)),
    net: d.net ? { loss: Number(d.net.loss) || 0, ms: Number(d.net.ms) || 0 } : null,
    at: now, pc: s(req.pc, 63), reason: s(req.reason, 10), firstAt: (prev && prev.firstAt) || now, n: ((prev && prev.n) || 0) + 1,
  };
  p.changes = [...changesOf(prev, p), ...((prev && prev.changes) || [])].slice(0, 30);
  return p;
}
/**
 * The maker of each device behind it, from its MAC (27/12: "what is on port 3?" had no answer before the device itself was
 * reached). get: (6 hex digits) -> the maker's name or "". A private (random) MAC - phones, laptops - has no maker: rnd.
 */
function withMakers(behind, get) {
  return (Array.isArray(behind) ? behind : []).map((x) => {
    const k = macKey(x && x.mac);
    if (k.length !== 12) return x;
    if (/^.[26AE]/.test(k)) return { ...x, rnd: true };
    const m = s(get ? get(k.slice(0, 6)) : "", 40);
    return m ? { ...x, maker: m } : x;
  });
}
/** what changed since the last investigation, in Hebrew, newest first: [{at, t}] */
function changesOf(prev, p) {
  if (!prev || !prev.at) return [];
  const out = [], at = p.at;
  const ch = (label, a, b) => { if (String(a || "") !== String(b || "") && (a || b)) out.push({ at, t: `${label}: ${a || "—"} ← ${b || "—"}` }); };
  ch("דגם", prev.model, p.model); ch("קושחה", prev.fw, p.fw); ch("מספר סידורי", prev.serial, p.serial); ch("כתובת IP", prev.ip, p.ip); ch("שם", prev.sysName, p.sysName);
  if (!!(prev.login && prev.login.ok) !== !!p.login.ok) out.push({ at, t: p.login.ok ? "הכניסה לממשק הניהול הצליחה" : "הכניסה לממשק הניהול נכשלה (הסיסמה השתנתה?)" });
  const was = new Set((prev.behind || []).map((x) => macKey(x.mac))), now = new Set(p.behind.map((x) => macKey(x.mac)));
  const added = p.behind.filter((x) => !was.has(macKey(x.mac))), gone = (prev.behind || []).filter((x) => !now.has(macKey(x.mac)));
  if (added.length) out.push({ at, t: `נוספו ${added.length} מכשירים מאחוריו: ` + added.slice(0, 5).map((x) => x.name || x.mac).join(", ") + (added.length > 5 ? "…" : "") });
  if (gone.length) out.push({ at, t: `${gone.length} מכשירים כבר לא מאחוריו: ` + gone.slice(0, 5).map((x) => x.name || x.mac).join(", ") + (gone.length > 5 ? "…" : "") });
  return out;
}

module.exports = { macKey, factoryLogins, loginsToTry, adminUrlOf, askFor, afterFault, loginTag, profileOf, changesOf, kindByName, kindFix, withMakers };
