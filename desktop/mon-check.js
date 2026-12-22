// 🛰️ Is a monitored device on the air? One decision, kept apart from Electron so it can be tested (test-mon.js).
// The question the monitoring answers is "is the device connected and working", not "does it answer this one check":
//   1. the checks chosen for it (ping and / or ports) - one answer is enough;
//   2. nothing answered: the other usual doors - ping, 80, 443 (many routers drop ping, or serve their admin on HTTPS only);
//   3. still nothing, and its MAC is known: the Forti / switch is asked where that MAC is now -
//      - at another address (DHCP moved it): the same checks on that address;
//      - in the ARP / switch table right now: connected, even though it answers nothing (a router that drops everything).
//        A DHCP lease alone is not proof: a lease stays for days after the device is gone.
//   A device set to be identified by its MAC (byMac) goes through checkByMac below: whoever answers on its address must be it.
// Down = none of these. What did not answer is still reported (part), so a blocked ping is seen without turning the device red.
const EXTRA_PORTS = [80, 443];

/** The same network? Only then the device's address is moved to where its MAC is now (first two parts of the address). */
const sameNet = (a, b) => { const x = String(a || "").split("."), y = String(b || "").split("."); return x.length === 4 && y.length === 4 && x[0] === y[0] && x[1] === y[1]; };

/** The checks on one address: { ok, ms, fails: [what did not answer], tried: [everything asked] }. io = { ping(host), tcp(host, port) } -> { ok, ms }. */
async function probe(host, d, io) {
  const ports = Array.isArray(d.ports) ? d.ports : [];
  const run = async names => Promise.all(names.map(async n => ({ n: String(n), r: await (n === "ping" ? io.ping(host) : io.tcp(host, n)).catch(() => ({ ok: false, ms: 0 })) })));
  const first = (d.ping || !ports.length ? ["ping"] : []).concat(ports);
  const a = await run(first);
  const okA = a.filter(x => x.r.ok);
  if (okA.length) return { ok: true, ms: okA[0].r.ms || 0, fails: a.filter(x => !x.r.ok).map(x => x.n), tried: a.map(x => x.n) };
  const rest = ["ping"].concat(EXTRA_PORTS).filter(n => !first.map(String).includes(String(n)));
  const b = rest.length ? await run(rest) : [];
  const okB = b.filter(x => x.r.ok);
  const tried = a.concat(b).map(x => x.n);
  if (okB.length) return { ok: true, ms: okB[0].r.ms || 0, fails: a.map(x => x.n), tried };
  return { ok: false, ms: 0, fails: tried, tried };
}

/**
 * One device checked by its address: { ok, ms, err, part, via?, ip? }.
 * io adds seen(mac) -> { ip, live } | null | undefined (the Forti / switch table).
 * part = the device's own checks that did not answer while it is up; via "mac" = up only by the Forti's word; ip = its address now.
 */
async function check(d, io) {
  if (d.byMac && macKey(d.mac).length === 12) return checkByMac(d, io);
  const p = await probe(d.host, d, io);
  if (p.ok) return { ok: true, ms: p.ms, err: "", part: p.fails.join(", ") };
  // seen(mac): a row = the table knows this MAC; null = it does not; undefined = no Forti / switch to ask, or it did not answer
  const row = d.mac && io.seen ? await Promise.resolve(io.seen(d.mac)).catch(() => undefined) : undefined;
  if (row) {
    const moved = !!row.ip && row.ip !== d.host && sameNet(row.ip, d.host);
    if (moved) { const q = await probe(row.ip, d, io); if (q.ok) return { ok: true, ms: q.ms, err: "", part: q.fails.join(", "), ip: row.ip }; }
    if (row.live) return { ok: true, ms: 0, err: "", part: p.fails.join(", "), via: "mac", ...(moved ? { ip: row.ip } : {}) };
  }
  return { ok: false, ms: 0, err: p.tried.concat(row !== undefined ? ["MAC"] : []).join(", ") };
}

const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");

/**
 * A device whose identity is its MAC (d.byMac; Windows 1.9.9): the address is only where it was last. The same result as check().
 * io adds macAt(ip) -> the MAC this PC's own ARP table has for that address now ("" = it cannot tell: another network, no entry).
 *   1. its address answers, and the PC does not see ANOTHER MAC there: up. The Forti is not asked - no login while all is well.
 *   2. another MAC answers there, or nothing does: where is its MAC now (seen: the Forti, or this PC's ARP table)?
 *      - at another address of the same network that answers (and is not another device): up, with that address;
 *      - connected by the Forti's word (ARP / switch port): up.
 *   3. neither: down - "another device on its address" when that is what answered.
 */
async function checkByMac(d, io) {
  const mine = macKey(d.mac);
  const who = async ip => io.macAt ? macKey(await Promise.resolve(io.macAt(ip)).catch(() => "")) : "";
  const other = m => m.length === 12 && m !== mine;
  const p = await probe(d.host, d, io);
  const there = p.ok ? await who(d.host) : "";
  if (p.ok && !other(there)) return { ok: true, ms: p.ms, err: "", part: p.fails.join(", ") };
  const row = io.seen ? await Promise.resolve(io.seen(d.mac)).catch(() => undefined) : undefined;
  if (row) {
    const moved = !!row.ip && row.ip !== d.host && sameNet(row.ip, d.host);
    if (moved) { const q = await probe(row.ip, d, io); if (q.ok && !other(await who(row.ip))) return { ok: true, ms: q.ms, err: "", part: q.fails.join(", "), ip: row.ip }; }
    if (row.live) return { ok: true, ms: 0, err: "", part: other(there) ? "" : p.fails.join(", "), via: "mac", ...(moved ? { ip: row.ip } : {}) };
  }
  if (other(there)) return { ok: false, ms: 0, err: OTHER };
  return { ok: false, ms: 0, err: p.tried.concat(row !== undefined ? ["MAC"] : []).join(", ") };
}
const OTHER = "MAC (\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D0\u05D7\u05E8 \u05D1\u05DB\u05EA\u05D5\u05D1\u05EA)";   // "MAC (another device on the address)"

module.exports = { probe, check, checkByMac, sameNet, EXTRA_PORTS, OTHER };
