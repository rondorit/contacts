// Tests of the search for a device's address by its MAC (find-ip.js), with a simulated network.
const assert = require("assert");
const F = require("./find-ip");
const M = "00:1A:2B:00:00:10", n = ip => ip.split(".").reduce((a, x) => a * 256 + Number(x), 0);
(async () => {
  // addresses and MACs
  assert.deepStrictEqual(["10.0.0.5", " 175.16.0.1 ", "0.0.0.0", "127.0.0.1", "224.0.0.5", "255.255.255.255", "10.0.0.256", "abc", ""].map(F.goodIp), ["10.0.0.5", "175.16.0.1", "", "", "", "", "", "", ""]);
  assert.ok(F.isNear(M, "00:1a:2b:00:00:11") && F.isNear(M, "00-1A-2B-00-00-0F") && F.isNear("00:1A:2B:00:00:FF", "00:1A:2B:00:01:00"));
  assert.ok(!F.isNear(M, M) && !F.isNear(M, "00:1A:2B:00:00:30") && !F.isNear(M, "AA:1A:2B:00:00:11") && !F.isNear(M, "00:1A"));
  // what is swept: a /24 whole; of a /16 only around this PC and around the last address; never more than the limit
  const net24 = { from: n("192.168.1.1"), to: n("192.168.1.254"), me: "192.168.1.7", cidr: "192.168.1.0/24" }, net16 = { from: n("175.16.0.1"), to: n("175.16.255.254"), me: "175.16.0.9", cidr: "175.16.0.0/16" };
  assert.deepStrictEqual(F.sweepRanges([net24], ""), [{ from: net24.from, to: net24.to }]);
  assert.deepStrictEqual(F.sweepRanges([net16], "175.16.5.20"), [{ from: n("175.16.5.1"), to: n("175.16.5.254") }, { from: n("175.16.0.1"), to: n("175.16.0.254") }]);
  assert.deepStrictEqual(F.sweepRanges([net16], "10.1.1.1"), [{ from: n("175.16.0.1"), to: n("175.16.0.254") }]);
  assert.ok(F.sweepRanges(Array.from({ length: 9 }, (_, i) => ({ from: n(`10.0.${i}.1`), to: n(`10.0.${i}.254`), me: `10.0.${i}.2` })), "").reduce((a, r) => a + r.to - r.from + 1, 0) <= F.SWEEP_MAX);

  let sweeps = 0, arp = {}, pinged = [];
  const io = { fortis: async () => [], arp: async () => arp, ping: async ip => { pinged.push(ip); return true; }, nets: () => [net24], sweep: async () => { sweeps++; return { n: 254, arp: {} }; } };
  // 1. another MAC of the same router (confirmed) is on the Forti
  let r = await F.findIp({ mac: M, alts: ["00:1A:2B:00:00:11"] }, { ...io, fortis: async () => [{ host: "f", rows: { "001A2B000011": { ip: "10.0.0.4", port: "p1" } } }] });
  assert.deepStrictEqual(r, { ip: "10.0.0.4", how: "forti", mac: "00:1A:2B:00:00:11" });
  // 2. the last address: used only when this MAC answers there
  arp = { "192.168.1.50": M };
  pinged = [];
  r = await F.findIp({ mac: M, hint: "192.168.1.50" }, { ...io, arp: async () => pinged.length ? arp : {} });
  assert.deepStrictEqual([r.ip, r.how, sweeps], ["192.168.1.50", "last", 0]);
  r = await F.findIp({ mac: M, hint: "192.168.1.50" }, { ...io, arp: async () => pinged.length ? { "192.168.1.50": "AA:AA:AA:00:00:01" } : {} });
  assert.ok(r.find && !r.ip, "another device on the last address is not taken");
  r = await F.findIp({ mac: M, hint: "10.9.9.9" }, { ...io, arp: async () => ({}) });
  assert.ok(r.find && !r.ip && r.find.hint === "10.9.9.9", "an address of another network cannot be verified: not taken");
  // 3. found by the sweep; another device answers there by now: not taken
  r = await F.findIp({ mac: M }, { ...io, arp: async () => ({}), sweep: async () => ({ n: 254, arp: { "192.168.1.77": M } }) });
  assert.deepStrictEqual([r.ip, r.how], ["192.168.1.77", "sweep"]);
  r = await F.findIp({ mac: M }, { ...io, arp: async () => ({ "192.168.1.77": "AA:AA:AA:00:00:01" }), sweep: async () => ({ n: 254, arp: { "192.168.1.77": M } }) });
  assert.ok(r.find && !r.ip);
  // 4. not found: what each source said, and the neighbouring MACs - offered, never used
  r = await F.findIp({ mac: M }, { ...io, arp: async () => ({}), fortis: async () => [
    { host: "175.16.0.1", err: "auth", rows: {} }, { host: "175.16.0.2", rows: { "001A2B000010": { ip: "", port: "port7" }, "001A2B000013": { ip: "10.0.0.13", port: "p" }, "001A2B000011": { ip: "10.0.0.11", port: "p" }, "AAAAAA000001": { ip: "10.0.0.1" }, "001A2B00000F": { ip: "" } } }],
    sweep: async () => ({ n: 254, arp: { "192.168.1.3": "00:1A:2B:00:00:12" } }) });
  assert.strictEqual(r.ip, undefined);
  assert.deepStrictEqual(r.find.forti, [{ host: "175.16.0.1", n: 0, err: "auth", port: "" }, { host: "175.16.0.2", n: 5, err: "", port: "port7" }]);
  assert.deepStrictEqual(r.find.near.map(x => x.mac + " " + x.ip), ["00:1A:2B:00:00:11 10.0.0.11", "00:1A:2B:00:00:12 192.168.1.3", "00:1A:2B:00:00:13 10.0.0.13"]);
  assert.deepStrictEqual([r.find.swept, r.find.nets], [254, ["192.168.1.0/24"]]);
  // 5. every source fails: still an answer
  const boom = async () => { throw new Error("x"); };
  r = await F.findIp({ mac: M, hint: "10.0.0.1" }, { fortis: boom, arp: boom, ping: boom, nets: boom, sweep: boom });
  assert.deepStrictEqual(r.find, { forti: [], nets: [], swept: 0, hint: "10.0.0.1", near: [] });
  // 6. 1.9.36: on another network behind the Forti, where its sisters are: that network is pinged and the Forti read again
  const f6 = { host: "175.16.0.1", rows: { "001A2B0000A1": { ip: "172.16.0.35" }, "AAAAAA000001": { ip: "192.168.1.9" }, "BBBBBB000001": { ip: "8.8.8.8" }, "CCCCCC000001": { ip: "10.5.5.5" } } };
  assert.deepStrictEqual(F.behindNets([f6], [net24], M), [{ from: n("172.16.0.1"), to: n("172.16.0.254") }]);   // its maker; not this PC's own, not public, not a network with one stranger
  const swept = [];
  const io6 = { ...io, arp: async () => ({}), fortis: async () => [f6], sweep: async g => { swept.push(g[0].from); return { n: 254, arp: {} }; } };
  r = await F.findIp({ mac: M }, { ...io6, again: async () => [{ host: "175.16.0.1", rows: { ...f6.rows, "001A2B000010": { ip: "172.16.0.41" } } }] });
  assert.deepStrictEqual([r, swept], [{ ip: "172.16.0.41", how: "forti-sweep", mac: M }, [n("192.168.1.1"), n("172.16.0.1")]]);
  r = await F.findIp({ mac: M }, { ...io6, again: async () => [f6] });
  assert.deepStrictEqual([r.find.nets, r.find.swept], [["192.168.1.0/24", "172.16.0.0/24"], 508]);
  console.log("test-find: all passed");
})().catch(e => { console.error(e); process.exit(1); });
