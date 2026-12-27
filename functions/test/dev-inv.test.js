// 🔬 device investigation: the logins tried, what is investigated automatically, the profile and what changed.
const test = require("node:test");
const assert = require("node:assert");
const DI = require("../dev-inv");

test("logins: saved first, then the network table, the organisation's defaults, the factory ones; at most 6, no duplicates", () => {
  const l = DI.loginsToTry({ saved: { u: "admin", p: "S1" }, net: { user: "root", pass: "N1" }, defaults: [{ u: "", p: "D1" }, { u: "admin", p: "S1" }], maker: "TP-Link" });
  assert.deepStrictEqual(l.map((x) => x.src + ":" + x.u + "/" + x.p), ["saved:admin/S1", "net:root/N1", "org:root/D1", "factory:admin/admin"]);
  const many = DI.loginsToTry({ defaults: Array.from({ length: 10 }, (_, i) => ({ u: "a", p: "p" + i })), maker: "x" });
  assert.strictEqual(many.length, 6);
});

test("factory logins by maker, at most 2", () => {
  assert.deepStrictEqual(DI.factoryLogins("NETGEAR, Inc."), [{ u: "admin", p: "password", src: "factory" }]);
  assert.strictEqual(DI.factoryLogins("Cisco Systems").length, 2);
  assert.deepStrictEqual(DI.factoryLogins(""), [{ u: "admin", p: "admin", src: "factory" }]);
});

test("the server's request: monitored by an agent PC and with a MAC only; a device on a switch is found by its MAC", () => {
  const a = DI.askFor({ site: "pc:OFFICE", mac: "50:c7:bf:12:34:56", host: "10.0.0.5:8080", ports: [8080], name: "Router", kind: "router" }, "d1", "first", 5);
  assert.strictEqual(a.pc, "OFFICE"); assert.strictEqual(a.host, "10.0.0.5"); assert.strictEqual(a.url, "http://10.0.0.5:8080");
  assert.strictEqual(a.by, "server"); assert.strictEqual(a.state, "ask"); assert.strictEqual(a.mac, "50:C7:BF:12:34:56");
  assert.strictEqual(DI.askFor({ site: "pc:A", mac: "50:C7:BF:12:34:56", host: "10.0.0.9", ports: [443] }, "d", "first", 1).url, "https://10.0.0.9");
  const f = DI.askFor({ site: "pc:A", mac: "50:C7:BF:12:34:56", host: "10.9.9.1", check: "fdb" }, "d", "first", 1);
  assert.strictEqual(f.host, ""); assert.strictEqual(f.byMac, true);   // 10.9.9.1 is the switch, not the device
  assert.strictEqual(DI.askFor({ site: "cloud", mac: "50:C7:BF:12:34:56", host: "1.1.1.1" }, "d", "first", 1), null);
  assert.strictEqual(DI.askFor({ site: "pc:A", mac: "", host: "10.0.0.5" }, "d", "first", 1), null);
  assert.strictEqual(DI.askFor({ site: "pc:A", mac: "50:C7:BF:12:34:56", host: "10.0.0.5", on: false }, "d", "first", 1), null);
});

test("after a fault: once when it is back, not again within 6 hours", () => {
  const d = { site: "pc:A", mac: "50:C7:BF:12:34:56" }, H = 3600000;
  assert.ok(DI.afterFault(d, 100 * H));
  assert.ok(!DI.afterFault({ ...d, invAt: 97 * H }, 100 * H));
  assert.ok(DI.afterFault({ ...d, invAt: 90 * H }, 100 * H));
  assert.ok(!DI.afterFault({ ...d, site: "cloud" }, 100 * H));
});

test("the login that worked is found again by its tag, never by a password sent back", () => {
  const l = DI.loginsToTry({ net: { user: "admin", pass: "N1" }, defaults: [{ u: "", p: "D1" }], maker: "Netgear" });
  const tags = l.map((x) => DI.loginTag("req1", x));
  assert.strictEqual(new Set(tags).size, l.length);
  assert.strictEqual(l.findIndex((x) => DI.loginTag("req1", x) === tags[1]), 1);
  assert.notStrictEqual(DI.loginTag("req2", l[1]), tags[1]);
});

test("the profile keeps no password and lists what changed", () => {
  const req = { mac: "50c7bf123456", host: "10.0.0.1", name: "Router", pc: "PC1", reason: "first", url: "http://10.0.0.1" };
  const d1 = { kind: "router", model: { maker: "TP-Link", model: "Archer C6", fw: "1.0" }, ports: [80, 443], behind: [{ mac: "aa:bb:cc:00:00:01", ip: "10.0.0.5", name: "pc1" }] };
  const p1 = DI.profileOf(d1, req, null, { u: "admin", p: "SECRET", src: "net" }, 1000);
  assert.strictEqual(p1.mac, "50:C7:BF:12:34:56");
  assert.deepStrictEqual(p1.login, { ok: true, user: "admin", src: "net", tried: 0 });
  assert.ok(!JSON.stringify(p1).includes("SECRET"));
  assert.strictEqual(p1.behindN, 1);
  assert.deepStrictEqual(p1.changes, []);
  const d2 = { ...d1, model: { ...d1.model, fw: "1.2" }, behind: [{ mac: "aa:bb:cc:00:00:02", name: "cam" }] };
  const p2 = DI.profileOf(d2, req, p1, null, 2000);
  const t = p2.changes.map((c) => c.t).join(" | ");
  assert.match(t, /קושחה: 1.0 ← 1.2/);
  assert.match(t, /הכניסה לממשק הניהול נכשלה/);
  assert.match(t, /נוספו 1 מכשירים מאחוריו: cam/);
  assert.match(t, /1 מכשירים כבר לא מאחוריו: pc1/);
  assert.strictEqual(p2.firstAt, 1000);
  assert.strictEqual(p2.n, 2);
});

test("a login typed by a manager is tried first; the one SSH took is kept apart and tried too", () => {
  const l = DI.loginsToTry({ saved: { u: "admin", p: "M1", src: "manual" }, ssh: { u: "netadmin", p: "S1" }, net: { user: "admin", pass: "N1" }, maker: "Cisco" });
  assert.deepStrictEqual(l.slice(0, 3).map((x) => x.src + ":" + x.u + "/" + x.p), ["manual:admin/M1", "ssh:netadmin/S1", "net:admin/N1"]);
  const p = DI.profileOf({ sshRead: { ok: true, user: "netadmin", dialect: "cisco", tag: "T", macs: 40 }, sysName: "SW1", lldp: [{ port: "Gi1/0/24", name: "Core", rport: "Gi0/1" }] },
    { mac: "50c7bf123456", host: "10.0.0.2" }, null, null, 5);
  assert.deepStrictEqual(p.sshLogin, { ok: true, user: "netadmin", dialect: "cisco", macs: 40 });
  assert.strictEqual(p.sysName, "SW1"); assert.strictEqual(p.lldp.length, 1);
  assert.ok(!JSON.stringify(p).includes('"tag"'));
});

test("the kind corrects itself: a computer by its own name, the rest by a sure investigation; never a kind a person chose", () => {
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "DESKTOP-H83ERVL" }, null), "pc");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "Dana-PC" }, null), "pc");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "iPhone-shel-Yossi" }, null), "pc");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "ArtnetRouter-Site43" }, null), "");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "DESKTOP-H83ERVL", kindBy: "user" }, null), "");
  assert.strictEqual(DI.kindFix({ kind: "camera", dname: "DESKTOP-H83ERVL" }, null), "");                      // not a default kind: left alone
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "SW-FLOOR2" }, { kind: "switch", sure: true }), "switch");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "" }, { kind: "printer", sure: false }), "");           // the kind it was asked with, not found
  // a router with a shared disk answers on the ports of a computer: the ports alone never make it one
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "HP79BDCA" }, { kind: "pc", sure: true }), "");
  assert.strictEqual(DI.kindFix({ kind: "pc", dname: "DESKTOP-1" }, null), "");
  assert.strictEqual(DI.kindFix({ kind: "router", name: "משפחת כהן - DESKTOP-ONODS7N" }, null), "pc");
  // names that only look alike: a Cisco switch "WS-C2960", a Windows server "WIN-9A8B7C"
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "WS-C2960-24TT" }, null), "");
  assert.strictEqual(DI.kindFix({ kind: "router", dname: "WIN-9A8B7C6D5E" }, null), "");
});

test("the maker of each device behind it comes from its MAC; a private (random) MAC has none", () => {
  const get = (k) => ({ "788CB5": "TP-Link Systems Inc", "E0D362": "x".repeat(80) })[k] || "";
  const r = DI.withMakers([{ mac: "78:8C:B5:82:1F:14", port: "port 9" }, { mac: "56:00:01:26:1A:49", port: "port 3" }, { mac: "E0:D3:62:2B:D6:F0" }, { mac: "00:11:22:33:44:55", ip: "10.0.0.9" }, { mac: "bad" }], get);
  assert.deepStrictEqual(r[0], { mac: "78:8C:B5:82:1F:14", port: "port 9", maker: "TP-Link Systems Inc" });
  assert.deepStrictEqual(r[1], { mac: "56:00:01:26:1A:49", port: "port 3", rnd: true });   // the second hex digit 2/6/A/E: locally administered
  assert.strictEqual(r[2].maker.length, 40);
  assert.deepStrictEqual(r[3], { mac: "00:11:22:33:44:55", ip: "10.0.0.9" });   // not in the list: left as it is
  assert.deepStrictEqual(r[4], { mac: "bad" });
  assert.deepStrictEqual(DI.withMakers(null, get), []);
  assert.deepStrictEqual(DI.withMakers([{ mac: "78:8C:B5:82:1F:14" }], null), [{ mac: "78:8C:B5:82:1F:14" }]);
});
