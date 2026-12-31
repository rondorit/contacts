// Tests of the deep device investigation (dev-inv.js): the SNMP parsers, the devices behind it, and collect() with a simulated network.
const assert = require("assert");
const DI = require("./dev-inv");
const O = DI.OID, B = (...b) => Buffer.from(b), S = s => Buffer.from(s);

// the system group
const sys = DI.sysOf([{ oid: O.sys + ".1.0", value: S("HP J9019A ProCurve Switch 2510-24") }, { oid: O.sys + ".2.0", value: "1.3.6.1.4.1.11.2.3.7.11.90" },
  { oid: O.sys + ".3.0", value: 8640000 }, { oid: O.sys + ".5.0", value: S("SW-OFFICE") }, { oid: O.sys + ".6.0", value: S("Rack 2") }, { oid: O.sys + ".7.0", value: 2 }]);
assert.deepStrictEqual([sys.descr, sys.name, sys.location, sys.uptime, sys.services], ["HP J9019A ProCurve Switch 2510-24", "SW-OFFICE", "Rack 2", 86400, 2]);

// the chassis row wins over a module that also has a serial
const ent = DI.entityOf({
  cls: [{ oid: O.entClass + ".1", value: 3 }, { oid: O.entClass + ".5", value: 9 }],
  serial: [{ oid: O.entSerial + ".1", value: S("CN12345678") }, { oid: O.entSerial + ".5", value: S("SFP-999") }],
  model: [{ oid: O.entModel + ".1", value: S("J9019A") }], mfg: [{ oid: O.entMfg + ".1", value: S("HP") }], sw: [{ oid: O.entSw + ".1", value: S("Q.11.57") }] });
assert.deepStrictEqual([ent.mfg, ent.model, ent.serial, ent.sw], ["HP", "J9019A", "CN12345678", "Q.11.57"]);
assert.strictEqual(DI.entityOf({ serial: [{ oid: O.entSerial + ".7", value: S("ONLY1") }] }).serial, "ONLY1");

// the ports
const ifs = DI.ifacesOf({ name: [{ oid: O.ifName + ".1", value: S("1") }, { oid: O.ifName + ".2", value: S("2") }], alias: [{ oid: O.ifAlias + ".2", value: S("uplink") }],
  oper: [{ oid: O.ifOper + ".1", value: 1 }, { oid: O.ifOper + ".2", value: 2 }], speed: [{ oid: O.ifSpeed + ".1", value: 1000 }],
  phys: [{ oid: O.ifPhys + ".1", value: B(0, 0x1a, 0x2b, 0, 0, 1) }] });
assert.deepStrictEqual(ifs, [{ idx: 1, name: "1", alias: "", up: true, mbps: 1000, mac: "00:1A:2B:00:00:01" }, { idx: 2, name: "2", alias: "uplink", up: false, mbps: 0, mac: "" }]);

// LLDP: the neighbour on local port 3
const lldp = DI.lldpOf({ name: [{ oid: O.lldpName + ".0.3.1", value: S("AP-Lobby") }], portId: [{ oid: O.lldpPortId + ".0.3.1", value: S("eth0") }],
  chassis: [{ oid: O.lldpChassis + ".0.3.1", value: B(0xaa, 0xbb, 0xcc, 0, 0, 9) }], locPort: [{ oid: O.lldpLocPort + ".3", value: S("Port 3") }] });
assert.deepStrictEqual(lldp, [{ port: "Port 3", name: "AP-Lobby", rport: "eth0", mac: "AA:BB:CC:00:00:09" }]);

// its ARP table
assert.deepStrictEqual(DI.arpOf([{ oid: O.arp + ".12.10.0.0.7", value: B(0xaa, 0xbb, 0xcc, 0, 0, 7) }, { oid: O.arp + ".12.10.0.0.8", value: B(0, 0, 0, 0, 0, 0) }]), [{ ip: "10.0.0.7", mac: "AA:BB:CC:00:00:07" }]);

// behind it: one row per MAC; the page gives the name, the switch the port, ARP the address; its own MACs and broadcasts are left out
const behind = DI.behindOf({
  clients: [{ mac: "aa:bb:cc:00:00:07", name: "Dana-PC", self: false }, { mac: "00:1A:2B:00:00:01", name: "me", self: true }],
  fdb: [{ mac: "AA:BB:CC:00:00:07", port: "port 4", vlan: 10 }, { mac: "AA:BB:CC:00:00:08", port: "port 5" }, { mac: "00:1A:2B:00:00:01", port: "cpu" }, { mac: "FF:FF:FF:FF:FF:FF", port: "x" }],
  arp: [{ mac: "AA:BB:CC:00:00:07", ip: "10.0.0.7" }], lldp, self: ["00:1A:2B:00:00:01"] });
assert.deepStrictEqual(behind.map(x => x.mac), ["AA:BB:CC:00:00:09", "AA:BB:CC:00:00:07", "AA:BB:CC:00:00:08"]);
assert.deepStrictEqual(behind[1], { mac: "AA:BB:CC:00:00:07", ip: "10.0.0.7", name: "Dana-PC", port: "port 4", vlan: 10, src: "web" });

// facts from the status pages
const facts = DI.factsIn("Status\nFirmware Version: 1.2.3 Build 2024\nSerial Number:\t2215A8Q00123\nWAN IP Address: 82.80.1.2\nSSID: Office\nSerial Number: other\nPassword: ****\nUptime: -");
assert.deepStrictEqual(facts.map(f => f.k + "=" + f.v), ["Firmware Version=1.2.3 Build 2024", "Serial Number=2215A8Q00123", "WAN IP Address=82.80.1.2", "SSID=Office"]);
assert.strictEqual(DI.serialIn(facts), "2215A8Q00123");

(async () => {
  const calls = [];
  const io = {
    where: async mac => { calls.push("where " + mac); return { ip: "10.0.0.50" }; },
    ports: async h => { calls.push("ports " + h); return [80, 22]; },
    fingerprint: async () => ({ http: { title: "TL-SG108E", server: "httpd" }, ssh: "SSH-2.0-dropbear" }),
    comms: async () => ["kibbutz", "public"],
    snmp: async (h, comms) => { calls.push("snmp " + comms.join(",")); return { comm: "kibbutz", ...sys, ent, ifaces: ifs, lldp, arp: [{ mac: "AA:BB:CC:00:00:07", ip: "10.0.0.7" }] }; },
    fdb: async (h, c) => { calls.push("fdb " + c); return [{ mac: "AA:BB:CC:00:00:08", port: "port 5", vlan: 0 }]; },
    forti: async () => null,
    diagnose: async o => { calls.push("diag " + o.url + " " + o.logins.length); assert.ok(!("tag" in o.logins[0]));
      return { net: { ping: { loss: 10, avg: 4 } }, model: { maker: "TP-Link", model: "TL-SG108E", fw: "1.0.0" },
        admin: { loggedIn: true, used: 1, pages: [{ name: "home", text: "Serial Number: 99887766A" }, { name: "DHCP clients", text: "" }], clients: [{ mac: "AA:BB:CC:00:00:07", name: "Dana-PC" }], err: "" } }; },
  };
  // 1. a device with an address: every source is asked once, the second login worked and only its tag goes back
  let r = await DI.collect({ host: "10.0.0.2", url: "http://10.0.0.2", mac: "00:1A:2B:00:00:01", kind: "other", logins: [{ u: "admin", p: "a", tag: "T0" }, { u: "admin", p: "b", tag: "T1" }] }, io);
  assert.deepStrictEqual(calls, ["ports 10.0.0.2", "snmp public,kibbutz,onit", "fdb kibbutz", "diag http://10.0.0.2 2"]);
  assert.strictEqual(r.kind, "switch");
  assert.deepStrictEqual(r.login, { ok: true, user: "admin", tag: "T1" });
  assert.ok(!JSON.stringify(r).includes('"p"'), "no password in the data");
  assert.deepStrictEqual(r.model, { maker: "TP-Link", model: "TL-SG108E", fw: "1.0.0" });
  assert.strictEqual(r.serial, "CN12345678");   // the chassis' serial (SNMP) before the page's
  assert.deepStrictEqual(r.behind.map(x => x.mac + " " + x.src), ["AA:BB:CC:00:00:09 lldp", "AA:BB:CC:00:00:08 fdb", "AA:BB:CC:00:00:07 web"]);
  assert.deepStrictEqual(r.net, { loss: 10, ms: 4 });
  assert.deepStrictEqual(r.pages, ["home", "DHCP clients"]);
  assert.strictEqual(r.snmp.comm, "kibbutz");

  // 2. followed by its MAC on a switch: found where it is now; the admin page is at that address
  calls.length = 0;
  r = await DI.collect({ host: "", url: "", mac: "AA:BB:CC:00:00:50", byMac: true, logins: [{ u: "admin", p: "a", tag: "T0" }] }, io);
  assert.deepStrictEqual(calls.slice(0, 2), ["where AA:BB:CC:00:00:50", "ports 10.0.0.50"]);
  assert.ok(calls.includes("diag http://10.0.0.50 1"));
  assert.strictEqual(r.host, "10.0.0.50");

  // 3. nowhere to be found: said, nothing guessed
  r = await DI.collect({ host: "", mac: "AA:BB:CC:00:00:51", byMac: true, logins: [] }, { ...io, where: async () => null });
  assert.deepStrictEqual(r, { err: "no-ip" });

  // 3b. (1.9.34) looked for before giving up: found -> investigated there; not found -> what was asked comes back
  r = await DI.collect({ host: "", mac: "AA:BB:CC:00:00:51", byMac: true, logins: [] }, { ...io, where: async () => null, find: async () => ({ ip: "10.0.0.51", how: "sweep" }) });
  assert.strictEqual(r.host, "10.0.0.51");
  r = await DI.collect({ host: "", mac: "AA:BB:CC:00:00:51", byMac: true, logins: [] }, { ...io, where: async () => null, find: async () => ({ find: { swept: 254 } }) });
  assert.deepStrictEqual(r, { err: "no-ip", find: { swept: 254 } });
  // 3c. an address typed by hand: nothing there / another device there -> no password is tried; a confirmed neighbour MAC is fine
  const man = { host: "10.0.0.60", url: "http://10.0.0.60", mac: "AA:BB:CC:00:00:60", manual: true, logins: [{ u: "admin", p: "a", tag: "T0" }] };
  calls.length = 0;
  assert.deepStrictEqual(await DI.collect(man, { ...io, whoAt: async () => ({ alive: false, mac: "" }) }), { err: "no-answer" });
  assert.deepStrictEqual(await DI.collect(man, { ...io, whoAt: async () => ({ alive: true, mac: "AA:BB:CC:00:00:99" }) }), { err: "other-mac", seenMac: "AA:BB:CC:00:00:99" });
  assert.deepStrictEqual(calls, []);
  r = await DI.collect({ ...man, okMac: "AABBCC000061" }, { ...io, whoAt: async () => ({ alive: true, mac: "AA:BB:CC:00:00:61" }) });
  assert.strictEqual(r.host, "10.0.0.60");

  // 4. no web page and no SNMP: still a result (ports, what it says), and the login is "no-web" - no password is tried anywhere
  let tried = 0;
  r = await DI.collect({ host: "10.0.0.9", url: "http://10.0.0.9", mac: "AA:BB:CC:00:00:52", kind: "camera", logins: [{ u: "admin", p: "a", tag: "T0" }] },
    { ...io, ports: async () => [554], fingerprint: async () => ({}), snmp: async () => null, diagnose: async () => { tried++; return {}; } });
  assert.strictEqual(tried, 0);
  assert.deepStrictEqual([r.kind, r.login.ok, r.loginErr, r.snmp, r.behind.length], ["camera", false, "no-web", null, 0]);

  // 5. no login fits
  r = await DI.collect({ host: "10.0.0.2", url: "http://10.0.0.2", mac: "00:1A:2B:00:00:01", logins: [{ u: "admin", p: "a", tag: "T0" }] },
    { ...io, diagnose: async () => ({ admin: { loggedIn: false, used: -1, pages: [], clients: [], err: "login" } }) });
  assert.deepStrictEqual([r.login.ok, r.loginErr, r.tried], [false, "login", 1]);
  // 6. SSH (1.9.17): port 22 answers -> the login that opened the web admin is tried first; what SSH read fills what is missing
  const sshCalls = [];
  const ioS = { ...io, snmp: async () => null, fdb: async () => [], diagnose: async () => ({ admin: { loggedIn: true, used: 1, pages: [], clients: [], err: "" } }),
    fingerprint: async () => ({ ssh: "SSH-2.0-Cisco-1.25" }),
    ssh: async (h, l) => { sshCalls.push(l.map(x => x.p).join(",")); assert.ok(l.length <= 3 && !("tag" in l[0]));
      return { ok: true, used: 0, dialect: "cisco", version: { maker: "Cisco", model: "WS-C2960X", serial: "FCW1", fw: "15.2", name: "SW1" },
        fdb: [{ mac: "00:11:22:33:44:55", port: "Gi1/0/5", vlan: 10 }], arp: [{ mac: "00:11:22:33:44:55", ip: "10.0.0.7", name: "" }], lldp: [{ port: "Gi1/0/24", name: "SW-Core", rport: "Gi0/1", mac: "" }] }; } };
  r = await DI.collect({ host: "10.0.0.2", url: "http://10.0.0.2", mac: "00:1A:2B:00:00:01", logins: [{ u: "a", p: "p0", tag: "T0" }, { u: "a", p: "p1", tag: "T1" }, { u: "a", p: "p2", tag: "T2" }, { u: "a", p: "p3", tag: "T3" }] }, ioS);
  assert.deepStrictEqual(sshCalls, ["p1,p0,p2"]);
  assert.deepStrictEqual(r.sshRead, { ok: true, dialect: "cisco", user: "a", tag: "T1", macs: 2 });
  assert.deepStrictEqual([r.model.model, r.serial, r.sysName, r.kind], ["WS-C2960X", "FCW1", "SW1", "switch"]);
  assert.deepStrictEqual(r.behind, [{ mac: "00:11:22:33:44:55", ip: "10.0.0.7", name: "", port: "Gi1/0/5", vlan: 10, src: "ssh" }]);
  assert.deepStrictEqual(r.lldp, [{ port: "Gi1/0/24", name: "SW-Core", rport: "Gi0/1", mac: "" }]);
  assert.ok(!JSON.stringify(r).includes("p1"), "no password in the data");
  // no port 22 / a Forti read in its own way: SSH is not tried
  sshCalls.length = 0;
  await DI.collect({ host: "10.0.0.2", url: "http://10.0.0.2", mac: "00:1A:2B:00:00:01", logins: [{ u: "a", p: "p0", tag: "T0" }] }, { ...ioS, ports: async () => [80] });
  await DI.collect({ host: "10.0.0.2", url: "http://10.0.0.2", mac: "00:1A:2B:00:00:01", logins: [{ u: "a", p: "p0", tag: "T0" }] }, { ...ioS, forti: async () => [{ mac: "AA:BB:CC:00:00:01", ip: "10.0.0.5" }] });
  assert.deepStrictEqual(sshCalls, []);

  // Cisco: the VLANs to read the MAC table of
  assert.deepStrictEqual(DI.vlansOf([{ oid: DI.OID_VTP + ".1.1", value: 1 }, { oid: DI.OID_VTP + ".1.20", value: 1 }, { oid: DI.OID_VTP + ".1.10", value: 1 }, { oid: DI.OID_VTP + ".1.30", value: 2 },
    { oid: DI.OID_VTP + ".1.1002", value: 1 }]), [1, 10, 20]);
  console.log("test-inv: all passed");
})().catch(e => { console.error(e); process.exit(1); });
