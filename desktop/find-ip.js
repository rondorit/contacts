// 🔎 1.9.34: a device known by its MAC only, and neither the Forti nor this PC's ARP table gave its address (31/12: "no IP found (not on
// the Forti and not in the ARP table)" was also said when the Forti had not been read at all). Before giving up: the address it was last
// seen at, and one ping round over this PC's own network (Windows lists only devices it talked to lately). When it is still not found the
// answer says what was asked and what each one said. Apart from Electron: tested in test-find.js. An address is returned only when the
// device's own MAC (or one a manager confirmed is the same router) is seen on it - never a guess.
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macF = k => macKey(k).replace(/(..)(?!$)/g, "$1:");
const IP = /^(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)$/;
const ip2n = ip => String(ip).split(".").reduce((n, x) => n * 256 + Number(x), 0);
const n2ip = n => [24, 16, 8, 0].map(b => Math.floor(n / 2 ** b) % 256).join(".");
const SWEEP_MAX = 1024, NEAR = 8;

/** An address a device can have (typed by a manager, or remembered): not 0.x, 127.x, multicast or broadcast. */
function goodIp(ip) {
  const t = String(ip || "").trim();
  if (!IP.test(t)) return "";
  const a = Number(t.split(".")[0]);
  return a > 0 && a !== 127 && a < 224 ? t : "";
}

/** Two sides of one router usually have MACs next to each other (WAN / LAN / Wi-Fi): the same maker's half, up to 8 apart. */
function isNear(a, b) {
  const x = macKey(a), y = macKey(b);
  if (x.length !== 12 || y.length !== 12 || x === y || x.slice(0, 6) !== y.slice(0, 6)) return false;
  return Math.abs(parseInt(x.slice(6), 16) - parseInt(y.slice(6), 16)) <= NEAR;
}

/**
 * What to ping: each network of this PC that is small enough; of a bigger one only the 256 addresses around this PC and around the
 * address the device was last seen at. nets: [{ from, to, me }] (numbers; me = text). -> [{ from, to }]
 */
function sweepRanges(nets, hint) {
  const out = [];
  let left = SWEEP_MAX;
  const add = (from, to) => { const n = to - from + 1; if (n < 1 || n > left || out.some(r => r.from <= from && r.to >= to)) return; out.push({ from, to }); left -= n; };
  for (const n of nets || []) {
    if (n.to - n.from + 1 <= SWEEP_MAX) { add(n.from, n.to); continue; }
    for (const ip of [hint, n.me]) {
      if (!goodIp(ip)) continue;
      const base = Math.floor(ip2n(ip) / 256) * 256;
      if (ip2n(ip) >= n.from && ip2n(ip) <= n.to) add(Math.max(n.from, base + 1), Math.min(n.to, base + 254));
    }
  }
  return out;
}

/**
 * 1.9.36: the networks BEHIND the Forti (other VLANs) where this device may be. 31/12: a building's switch sat on the management VLAN
 * (172.16.0.x) with its sisters; the round covered only this PC's own network, and the Forti lists only who talked to it lately.
 * Pinging those addresses makes the Forti itself learn their MACs. fortis: as in io.fortis; own: this PC's networks (already done).
 * Order: where devices of the same maker are, then by the number of devices. Private / known addresses of the Forti's list only.
 */
function behindNets(fortis, own, mac) {
  const maker = macKey(mac).slice(0, 6), by = {};
  for (const f of fortis || []) for (const k of Object.keys(f.rows || {})) {
    const ip = goodIp(f.rows[k].ip); if (!ip) continue;
    const x = ip2n(ip), base = Math.floor(x / 256) * 256;
    if (!/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(ip) || (own || []).some(n => x >= n.from && x <= n.to)) continue;
    const g = by[base] || (by[base] = { from: base + 1, to: base + 254, n: 0, same: 0 });
    g.n++; if (macKey(k).slice(0, 6) === maker) g.same++;
  }
  return Object.values(by).filter(g => g.same || g.n >= 3).sort((a, b) => b.same - a.same || b.n - a.n).slice(0, 4).map(g => ({ from: g.from, to: g.to }));
}

/**
 * req: { mac, alts: [MAC], hint }
 * io: { fortis() -> [{ host, err, rows: { MAC: { ip, port } } }], arp() -> { ip: mac }, ping(ip) -> bool, nets() -> [{from,to,me,cidr}],
 *       sweep(ranges) -> { n, arp }, again() -> as fortis, read anew (1.9.36) }
 * -> { ip, how, mac } or { find: { forti: [{host, n, err, port}], nets, swept, hint, near: [{mac, ip, src}] } }
 */
async function findIp(req, io) {
  const mine = [req.mac].concat(req.alts || []).map(macKey).filter((k, i, a) => k.length === 12 && a.indexOf(k) === i);
  const arpNow = async () => { const t = await Promise.resolve(io.arp()).catch(() => null); return t || {}; };
  const there = async ip => { await Promise.resolve(io.ping(ip)).catch(() => false); return macKey((await arpNow())[ip]); };   // the ping makes the PC ask who has that address
  const hint = goodIp(req.hint);
  const fortis = await Promise.resolve(io.fortis()).catch(() => []) || [];
  let near = [];
  const collectNear = (mac, ip, src) => { const k = macKey(mac); if (goodIp(ip) && isNear(k, mine[0]) && !mine.includes(k) && !near.some(x => macKey(x.mac) === k)) near.push({ mac: macF(k), ip, src }); };
  // the other MACs of the same router (confirmed by a manager) on a Forti
  const onForti = (fs, how) => { for (const f of fs) for (const k of mine) { const r = (f.rows || {})[k]; if (r && goodIp(r.ip)) return { ip: r.ip, how, mac: macF(k) }; } return null; };
  const there0 = onForti(fortis, "forti");
  if (there0) return there0;
  const inArp = t => { const ip = Object.keys(t).find(a => mine.includes(macKey(t[a])) && goodIp(a)); return ip ? { ip, mac: macF(t[ip]) } : null; };
  let hit = inArp(await arpNow());
  if (hit) return { ...hit, how: "arp" };
  if (hint) { const m = await there(hint); if (mine.includes(m)) return { ip: hint, how: "last", mac: macF(m) }; }
  const nets = await Promise.resolve(io.nets()).catch(() => []) || [];
  const ranges = sweepRanges(nets, hint);
  const sw = ranges.length ? await Promise.resolve(io.sweep(ranges)).catch(() => null) : null;
  const seen = (sw && sw.arp) || {};
  hit = inArp(seen);
  if (hit) { const m = await there(hit.ip); if (!m || mine.includes(m)) return { ...hit, how: "sweep" }; }   // (a round of a few minutes ago: still it, not another device)
  // the other networks of the Forti: pinged, and the Forti read again
  const other = behindNets(fortis, nets, mine[0]);
  if (other.length && io.again) {
    const o = await Promise.resolve(io.sweep(other)).catch(() => null);
    if (o) other.n = o.n;
    const hit2 = onForti(await Promise.resolve(io.again()).catch(() => []) || [], "forti-sweep");
    if (hit2) return hit2;
  }
  for (const f of fortis) for (const k of Object.keys(f.rows || {})) collectNear(k, f.rows[k].ip, "forti");
  for (const ip of Object.keys(seen)) collectNear(seen[ip], ip, "arp");
  near = near.sort((a, b) => Math.abs(parseInt(macKey(a.mac).slice(6), 16) - parseInt(mine[0].slice(6), 16)) - Math.abs(parseInt(macKey(b.mac).slice(6), 16) - parseInt(mine[0].slice(6), 16))).slice(0, 4);
  return { find: {
    forti: fortis.slice(0, 6).map(f => { const r = mine.map(k => (f.rows || {})[k]).find(Boolean);
      return { host: String(f.host || "").slice(0, 60), n: Object.keys(f.rows || {}).length, err: String(f.err || "").slice(0, 80), port: r ? String(r.port || "?").slice(0, 40) : "" }; }),
    nets: nets.map(n => String(n.cidr || "").slice(0, 30)).concat(other.n ? other.map(r => n2ip(r.from - 1) + "/24") : []).slice(0, 8), swept: ((sw && sw.n) || 0) + (other.n || 0), hint, near } };
}

module.exports = { findIp, sweepRanges, behindNets, isNear, goodIp, macKey, macF, SWEEP_MAX };
