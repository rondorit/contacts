// 🛰️ Is a monitored device on the air? One decision, kept apart from Electron so it can be tested (test-mon.js).
// The question the monitoring answers is "is the device connected and working", not "does it answer this one check":
//   1. the checks chosen for it (ping and / or ports) - one answer is enough;
//   2. nothing answered: the other usual doors - ping, 80, 443 (many routers drop ping, or serve their admin on HTTPS only);
//   3. still nothing, and its MAC is known: the Forti / switch is asked where that MAC is now -
//      - at another address (DHCP moved it): the same checks on that address;
//      - in the ARP / switch table right now: connected, even though it answers nothing (a router that drops everything).
//        A DHCP lease alone is not proof: a lease stays for days after the device is gone.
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

module.exports = { probe, check, sameNet, EXTRA_PORTS };
