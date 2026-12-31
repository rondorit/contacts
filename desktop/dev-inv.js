// 🔬 Deep investigation of one device, READ ONLY (On IT for Windows 1.9.16).
// Everything that can be learned about a device, once: open ports and what it says on them, SNMP (system, the chassis'
// serial / model / firmware, the ports, LLDP neighbours, its ARP and MAC tables), its web admin (the login that fits, the
// status pages, the device lists), and - the point of it - the devices BEHIND it. Nothing is changed on the device:
// SNMP is "get" only, and the web admin is read through router-diag.js, which blocks every request that could save something.
// The parsers are pure and tested in test-inv.js; collect() gets its network through "io" (main.js).
const { guessKind } = require("./net-kind");

const OID = {
  sys: "1.3.6.1.2.1.1",                                  // .1 descr .2 objectID .3 upTime .4 contact .5 name .6 location .7 services
  entClass: "1.3.6.1.2.1.47.1.1.1.1.5", entDescr: "1.3.6.1.2.1.47.1.1.1.1.2", entHw: "1.3.6.1.2.1.47.1.1.1.1.8", entFw: "1.3.6.1.2.1.47.1.1.1.1.9",
  entSw: "1.3.6.1.2.1.47.1.1.1.1.10", entSerial: "1.3.6.1.2.1.47.1.1.1.1.11", entMfg: "1.3.6.1.2.1.47.1.1.1.1.12", entModel: "1.3.6.1.2.1.47.1.1.1.1.13",
  ifName: "1.3.6.1.2.1.31.1.1.1.1", ifAlias: "1.3.6.1.2.1.31.1.1.1.18", ifSpeed: "1.3.6.1.2.1.31.1.1.1.15", ifOper: "1.3.6.1.2.1.2.2.1.8", ifPhys: "1.3.6.1.2.1.2.2.1.6",
  arp: "1.3.6.1.2.1.4.22.1.2",                            // ipNetToMediaPhysAddress: index ifIndex.a.b.c.d
  lldpName: "1.0.8802.1.1.2.1.4.1.1.9", lldpPortId: "1.0.8802.1.1.2.1.4.1.1.7", lldpPortDesc: "1.0.8802.1.1.2.1.4.1.1.8", lldpChassis: "1.0.8802.1.1.2.1.4.1.1.5",
  lldpLocPort: "1.0.8802.1.1.2.1.3.7.1.4",
};

const tail = (oid, base) => String(oid).slice(base.length + 1).split(".").map(Number);
const clean = (s, n) => String(s == null ? "" : s).replace(/[^\x20-\x7E\u0590-\u05FF]+/g, " ").replace(/\s+/g, " ").trim().slice(0, n || 120);
/** an SNMP value as text (octet strings come as Buffers) */
const str = (v, n) => clean(Buffer.isBuffer(v) ? v.toString("utf8") : v, n);
const macOf = v => Buffer.isBuffer(v) && v.length === 6 && v.some(b => b) ? [...v].map(b => b.toString(16).padStart(2, "0")).join(":").toUpperCase() : "";
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const fmtMac = m => { const k = macKey(m); return k.length === 12 ? k.replace(/(..)(?!$)/g, "$1:") : ""; };

/** the system group: [{ oid, value }] -> { descr, oid, uptime (seconds), contact, name, location, services } */
function sysOf(vbs) {
  const o = {};
  for (const vb of vbs || []) o[tail(vb.oid, OID.sys)[0]] = vb.value;
  return { descr: str(o[1], 300), oid: str(o[2], 80), uptime: Math.floor((Number(o[3]) || 0) / 100), contact: str(o[4], 120), name: str(o[5], 80), location: str(o[6], 120), services: Number(o[7]) || 0 };
}
/** ENTITY-MIB columns -> the chassis: { mfg, model, serial, sw, fw, hw, descr }. The chassis row (class 3) when it has a serial / model, else the first row that has one. */
function entityOf(cols) {
  const by = {};
  const put = (k, vbs, base) => { for (const vb of vbs || []) { const i = tail(vb.oid, base)[0]; (by[i] || (by[i] = { i }))[k] = k === "cls" ? Number(vb.value) : str(vb.value, 80); } };
  put("cls", cols.cls, OID.entClass); put("descr", cols.descr, OID.entDescr); put("hw", cols.hw, OID.entHw); put("fw", cols.fw, OID.entFw);
  put("sw", cols.sw, OID.entSw); put("serial", cols.serial, OID.entSerial); put("mfg", cols.mfg, OID.entMfg); put("model", cols.model, OID.entModel);
  const rows = Object.values(by).sort((a, b) => a.i - b.i);
  const r = rows.find(x => x.cls === 3 && (x.serial || x.model)) || rows.find(x => x.serial) || rows.find(x => x.model) || {};
  return { mfg: r.mfg || "", model: r.model || "", serial: r.serial || "", sw: r.sw || "", fw: r.fw || "", hw: r.hw || "", descr: r.descr || "" };
}
/** IF-MIB columns -> [{ idx, name, alias, up, mbps, mac }] (at most 128, by index) */
function ifacesOf(cols) {
  const by = {};
  const put = (k, vbs, base, f) => { for (const vb of vbs || []) { const i = tail(vb.oid, base)[0]; (by[i] || (by[i] = { idx: i }))[k] = f(vb.value); } };
  put("name", cols.name, OID.ifName, v => str(v, 40)); put("alias", cols.alias, OID.ifAlias, v => str(v, 60));
  put("up", cols.oper, OID.ifOper, v => Number(v) === 1); put("mbps", cols.speed, OID.ifSpeed, v => Number(v) || 0); put("mac", cols.phys, OID.ifPhys, macOf);
  return Object.values(by).filter(x => x.name || x.alias).sort((a, b) => a.idx - b.idx).slice(0, 128)
    .map(x => ({ idx: x.idx, name: x.name || "", alias: x.alias || "", up: !!x.up, mbps: x.mbps || 0, mac: x.mac || "" }));
}
/** LLDP: who is connected to which port -> [{ port, name, rport, mac }] (index: timeMark.localPort.remIndex) */
function lldpOf(cols) {
  const loc = {};
  for (const vb of cols.locPort || []) loc[tail(vb.oid, OID.lldpLocPort)[0]] = str(vb.value, 40);
  const by = {};
  const put = (k, vbs, base, f) => { for (const vb of vbs || []) { const t = tail(vb.oid, base), key = t[1] + "." + t[2]; (by[key] || (by[key] = { lp: t[1] }))[k] = f(vb.value); } };
  // a port id may be a MAC (6 bytes) or a name
  const idOf = v => macOf(v) || str(v, 60);
  put("name", cols.name, OID.lldpName, v => str(v, 80)); put("rport", cols.portId, OID.lldpPortId, idOf);
  put("rdesc", cols.portDesc, OID.lldpPortDesc, v => str(v, 60)); put("mac", cols.chassis, OID.lldpChassis, macOf);
  return Object.values(by).filter(x => x.name || x.mac).slice(0, 64)
    .map(x => ({ port: loc[x.lp] || "port " + x.lp, name: x.name || "", rport: x.rdesc || x.rport || "", mac: x.mac || "" }));
}
/** the device's own ARP table -> [{ ip, mac }] */
function arpOf(vbs) {
  const out = [];
  for (const vb of vbs || []) { const t = tail(vb.oid, OID.arp), mac = macOf(vb.value); if (mac && t.length >= 5) out.push({ ip: t.slice(-4).join("."), mac }); }
  return out;
}
/**
 * The devices behind it, one row per MAC, from every source that names them. The first source that saw a MAC is kept as "src";
 * later ones only fill what is missing (a switch knows the port, the router's page knows the name, ARP knows the address).
 * Its own MACs (its ports) are not "behind" it.
 */
function behindOf({ fdb, arp, clients, lldp, forti, ssh, self }) {
  const mine = new Set((self || []).map(macKey).filter(k => k.length === 12)), by = new Map();
  const add = (src, x) => {
    const k = macKey(x && x.mac);
    if (k.length !== 12 || mine.has(k) || /^(FFFFFFFFFFFF|01005E|3333)/.test(k)) return;
    const r = by.get(k) || { mac: fmtMac(k), ip: "", name: "", port: "", vlan: 0, src };
    if (!r.ip && x.ip) r.ip = clean(x.ip, 40);
    if (!r.name && x.name) r.name = clean(x.name, 60);
    if (!r.port && x.port) r.port = clean(x.port, 40);
    if (!r.vlan && x.vlan) r.vlan = Number(x.vlan) || 0;
    by.set(k, r);
  };
  for (const x of clients || []) if (!x.self) add("web", x);
  for (const x of forti || []) add("forti", { mac: x.mac, ip: x.ip, name: x.name, port: x.port, vlan: x.vlan });
  for (const x of lldp || []) add("lldp", { mac: x.mac, name: x.name, port: x.port });
  for (const x of fdb || []) add("fdb", x);
  for (const x of ssh || []) add("ssh", x);
  for (const x of arp || []) add("arp", x);
  const ipN = ip => /^\d+\.\d+\.\d+\.\d+$/.test(ip) ? ip.split(".").reduce((a, n) => a * 256 + +n, 0) : 5e9;
  return [...by.values()].sort((a, b) => (!a.port - !b.port) || String(a.port).localeCompare(String(b.port), undefined, { numeric: true }) || ipN(a.ip) - ipN(b.ip)).slice(0, 1500);
}
/**
 * Cisco: the VLANs of the switch (vtpVlanState, index domain.vlan, 1 = operational). Its MAC table is kept per VLAN and each
 * one is read with the community "name@vlan". The FDDI / token-ring defaults (1002-1005) are not VLANs of devices. At most 64.
 */
const OID_VTP = "1.3.6.1.4.1.9.9.46.1.3.1.1.2";
function vlansOf(vbs) {
  const out = [];
  for (const vb of vbs || []) { const t = tail(vb.oid, OID_VTP), id = t[t.length - 1]; if (Number(vb.value) === 1 && id >= 1 && id <= 4094 && !(id >= 1002 && id <= 1005) && !out.includes(id)) out.push(id); }
  return out.sort((a, b) => a - b).slice(0, 64);
}
// facts written on the status pages as "label: value" (the pages are masked before - no passwords / Wi-Fi keys)
const FACT = /^\s*(Serial(?: Number| No\.?)?|S\/N|Hardware Version|Firmware(?: Version)?|Software Version|Model(?: Name| Number)?|Product(?: Name)?|WAN IP(?: Address)?|Internet IP(?: Address)?|IPv4 Address|Default Gateway|Gateway|Primary DNS|DNS(?: Server)?|SSID|Wireless Network Name|Channel|Up ?time|System Up ?Time|Connection Type|WAN MAC(?: Address)?|LAN MAC(?: Address)?|LAN IP(?: Address)?|Subnet Mask|PPPoE User(?:name)?|ISP|Host ?Name|Device Name|CPU(?: Usage| Load)?|Memory(?: Usage)?)\s*[:\t]\s*(\S.{0,79})$/i;
/** [{ k, v }] - at most 40, each label once (the first time it appears) */
function factsIn(text) {
  const out = [], seen = new Set();
  for (const line of String(text || "").split(/\r?\n/)) {
    const m = line.match(FACT);
    if (!m) continue;
    const k = clean(m[1], 30), v = clean(m[2], 80), key = k.toLowerCase().replace(/\s+/g, "");
    if (!v || /^[-–—*.]+$/.test(v) || seen.has(key)) continue;
    seen.add(key); out.push({ k, v });
    if (out.length >= 40) break;
  }
  return out;
}
const serialIn = facts => { const f = (facts || []).find(x => /^(serial|s\/n)/i.test(x.k) && /\d/.test(x.v) && x.v.length >= 5); return f ? f.v.split(/\s/)[0] : ""; };

// ---------------------------------------------------------------- SNMP (get only)
function walk(session, snmp, oid, max) {
  return new Promise(res => {
    const out = [];
    try {
      session.subtree(oid, 30, vbs => { for (const vb of vbs) if (!snmp.isVarbindError(vb)) out.push({ oid: vb.oid, value: vb.value }); if (out.length >= max) return true; }, () => res(out));
    } catch (e) { res(out); }
  });
}
/** every community in turn until one answers the system group; then the deep read. null when SNMP does not answer. */
async function snmpRead(host, comms) {
  let snmp;
  try { snmp = require("net-snmp"); } catch (e) { return null; }
  for (const comm of comms) {
    const session = snmp.createSession(String(host), String(comm), { version: snmp.Version2c, timeout: 1500, retries: 1 });
    try {
      const sys = sysOf(await walk(session, snmp, OID.sys, 12));
      if (!sys.descr && !sys.name && !sys.oid) continue;
      const W = (oid, max) => walk(session, snmp, oid, max);
      const ent = entityOf({ cls: await W(OID.entClass, 400), serial: await W(OID.entSerial, 400), model: await W(OID.entModel, 400), mfg: await W(OID.entMfg, 400),
        sw: await W(OID.entSw, 400), fw: await W(OID.entFw, 400), hw: await W(OID.entHw, 400), descr: await W(OID.entDescr, 400) });
      const ifaces = ifacesOf({ name: await W(OID.ifName, 600), alias: await W(OID.ifAlias, 600), oper: await W(OID.ifOper, 600), speed: await W(OID.ifSpeed, 600), phys: await W(OID.ifPhys, 600) });
      const lldp = lldpOf({ name: await W(OID.lldpName, 200), portId: await W(OID.lldpPortId, 200), portDesc: await W(OID.lldpPortDesc, 200), chassis: await W(OID.lldpChassis, 200), locPort: await W(OID.lldpLocPort, 600) });
      const arp = arpOf(await W(OID.arp, 3000));
      return { comm, ...sys, ent, ifaces, lldp, arp };
    } catch (e) { /* this community did not answer: the next one */ }
    finally { try { session.close(); } catch (e) { /* already closed */ } }
  }
  return null;
}

/**
 * req: { host, url, mac, byMac, kind, logins: [{u,p,tag}] }
 * io: { where(mac) -> {ip}|null, ports(host) -> [open], fingerprint(host, open) -> {http,ssh}, comms(host) -> [community],
 *       fdb(host, comm) -> rows, forti(host) -> rows|null, diagnose({host,url,logins}) -> router-diag result, snmp(host, comms),
 *       ssh(host, [{u,p}]) -> ssh-read result }
 * -> the data for the server's profile, or { err }
 */
async function collect(req, io) {
  let host = String(req.host || "").trim(), moved = false;
  if (req.byMac || !host) {
    const w = await Promise.resolve(io.where(req.mac)).catch(() => null);
    if (w && w.ip && w.ip !== host) { host = w.ip; moved = true; }
  }
  // 1.9.34: looked for properly before giving up, and a failure says what was asked (find-ip.js)
  if (!host && io.find) {
    const f = await Promise.resolve(io.find(req)).catch(() => null);
    if (f && f.ip) { host = f.ip; moved = true; }
    else return { err: "no-ip", ...(f && f.find ? { find: f.find } : {}) };
  }
  if (!host) return { err: "no-ip" };
  // an address a manager typed / confirmed: something must answer there, and it must not be another device - checked before any
  // password is tried on it
  if (req.manual && io.whoAt) {
    const w = await Promise.resolve(io.whoAt(host)).catch(() => null) || {};
    if (!w.alive) return { err: "no-answer" };
    const k = macKey(w.mac), mine = [req.mac, req.okMac].concat(req.alts || []).map(macKey).filter(x => x.length === 12);
    if (k.length === 12 && !mine.includes(k)) return { err: "other-mac", seenMac: w.mac };
  }
  const open = await io.ports(host).catch(() => []);
  const fp = await io.fingerprint(host, open).catch(() => ({}));
  const sn = await (io.snmp || snmpRead)(host, ["public", ...(await Promise.resolve(io.comms(host)).catch(() => [])), "onit"].filter((c, i, a) => c && a.indexOf(c) === i).slice(0, 5)).catch(() => null);
  let fdb = [];
  if (sn) fdb = await io.fdb(host, sn.comm).catch(() => []);
  const forti = await Promise.resolve(io.forti(host)).catch(() => null);
  // the web admin: its own address (a device found by its MAC answers where it is now)
  const webPort = [80, 8080, 443, 8443, 8000].find(p => open.includes(p));
  // its own admin address is used when a web port answers, or when it names a port of its own (not one of the scanned ones)
  const own = !moved && /^https?:\/\//i.test(String(req.url || "")) && (webPort || /^https?:\/\/[^/]+:\d+/i.test(String(req.url)));
  const url = own ? String(req.url) : webPort ? (webPort === 443 || webPort === 8443 ? "https://" : "http://") + host + ([80, 443].includes(webPort) ? "" : ":" + webPort) : "";
  const logins = (Array.isArray(req.logins) ? req.logins : []).filter(x => x && x.p).slice(0, 6);
  let dg = null;
  if (url) dg = await io.diagnose({ host, url, logins: logins.map(x => ({ u: x.u, p: x.p })) }).catch(e => ({ err: String(e && e.message || e) }));
  const adm = (dg && dg.admin) || { loggedIn: false, used: -1, pages: [], clients: [], err: url ? (dg && dg.err) || "" : "no-web" };
  const used = adm.loggedIn && adm.used >= 0 ? logins[adm.used] : null;
  // 🔐 1.9.17: SSH (read only) when port 22 answers - the login that opened the web admin first, each login once, at most 3.
  // A Forti is read in its own way (above), not here.
  let sh = null, shUsed = null;
  if (io.ssh && open.includes(22) && logins.length && !(forti && forti.length)) {
    const order = used ? [used, ...logins.filter(x => x !== used)] : logins;
    sh = await io.ssh(host, order.slice(0, 3).map(x => ({ u: x.u, p: x.p }))).catch(e => ({ ok: false, err: String(e && e.message || e) }));
    if (sh && sh.ok) shUsed = order[sh.used] || null;
  }
  const sv = (sh && sh.ok && sh.version) || {};
  const pagesText = (adm.pages || []).map(p => p.text || "").join("\n");
  const facts = factsIn(pagesText);
  const model = (dg && dg.model) || (fp && fp.model) || null;
  const ent = (sn && sn.ent) || {};
  const self = [req.mac, ...((sn && sn.ifaces) || []).map(x => x.mac)];
  const lldp = sn && sn.lldp && sn.lldp.length ? sn.lldp : (sh && sh.ok && sh.lldp) || [];
  const behind = behindOf({ fdb, arp: sn && sn.arp, clients: adm.clients, lldp, forti, self,
    ssh: sh && sh.ok ? [...(sh.fdb || []), ...(sh.arp || [])] : [] });
  const kind = guessKind(open, { ...fp, model: model || (sv.model ? { maker: sv.maker, model: sv.model } : undefined), snmp: sn ? { descr: sn.descr, services: sn.services } : undefined });
  return {
    host, kind: kind !== "other" ? kind : String(req.kind || "other"), kindSure: kind !== "other", ports: open,
    model: { maker: clean((model && model.maker) || ent.mfg || sv.maker, 60), model: clean((model && model.model) || ent.model || sv.model, 80), fw: clean((model && model.fw) || ent.sw || ent.fw || sv.fw, 60) },
    serial: clean(ent.serial || sv.serial || serialIn(facts), 60), sysName: clean((sn && sn.name) || sv.name, 80), lldp,
    sshRead: !sh ? null : sh.ok ? { ok: true, dialect: String(sh.dialect || ""), user: String((shUsed && shUsed.u) || ""), tag: String((shUsed && shUsed.tag) || ""), macs: (sh.fdb || []).length + (sh.arp || []).length }
      : { ok: false, err: clean(sh.err, 40) },
    http: fp && fp.http ? { title: clean(fp.http.title, 120), server: clean(fp.http.server, 80) } : null, ssh: clean(fp && fp.ssh, 120),
    snmp: sn ? { comm: sn.comm, descr: sn.descr, oid: sn.oid, uptime: sn.uptime, contact: sn.contact, name: sn.name, location: sn.location,
      ent: { mfg: ent.mfg || "", model: ent.model || "", serial: ent.serial || "", sw: ent.sw || ent.fw || "", hw: ent.hw || "" }, ifaces: sn.ifaces, lldp: sn.lldp } : null,
    net: dg && dg.net && dg.net.ping ? { loss: Number(dg.net.ping.loss) || 0, ms: Number(dg.net.ping.avg) || 0 } : null,
    login: used ? { ok: true, user: String(used.u || ""), tag: String(used.tag || "") } : { ok: false },
    loginErr: used ? "" : !url ? "no-web" : !logins.length ? "no-pass" : clean(adm.err || "login", 40),
    tried: url ? logins.length : 0,
    pages: (adm.pages || []).map(p => clean(p.name, 60)).filter(Boolean).slice(0, 20), facts, behind,
  };
}

module.exports = { collect, snmpRead, sysOf, entityOf, ifacesOf, lldpOf, arpOf, behindOf, factsIn, serialIn, vlansOf, OID, OID_VTP };
