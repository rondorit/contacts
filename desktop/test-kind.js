// Tests of what a scanned address is (net-kind.js): switches are recognised, the old port rules still hold.
const assert = require("assert");
const { guessKind, isSwitchText } = require("./net-kind");

// switches by what they say
assert.strictEqual(guessKind([80, 443], { http: { title: "TL-SG108E" } }), "switch");
assert.strictEqual(guessKind([80], { http: { title: "NETGEAR GS308E" } }), "switch");
assert.strictEqual(guessKind([80, 443], { http: { title: "D-Link DGS-1210-28" } }), "switch");
assert.strictEqual(guessKind([22, 80], { snmp: { descr: "Cisco IOS Software, C2960 Software (C2960-LANBASEK9-M)" } }), "switch");
assert.strictEqual(guessKind([22, 80], { snmp: { descr: "HP ProCurve J9019A Switch 2510-24" } }), "switch");
assert.strictEqual(guessKind([22, 80, 443], { ssh: "SSH-2.0-OpenSSH", http: { title: "UniFi Switch" } }), "switch");
// a MikroTik CRS answers Winbox (8291) too - it is a switch, not a router
assert.strictEqual(guessKind([22, 80, 8291], { http: { title: "RouterOS router configuration page" }, model: { model: "CRS326-24G-2S+" } }), "switch");
// by SNMP layers: bridging without routing
assert.strictEqual(guessKind([80], { snmp: { descr: "Linux", services: 2 } }), "switch");
assert.strictEqual(guessKind([], { snmp: { descr: "", services: 78 } }), "router");

// the old rules
assert.strictEqual(guessKind([8291], {}), "router");
assert.strictEqual(guessKind([53, 80], { http: { title: "Archer C6" } }), "router");
assert.strictEqual(guessKind([9100, 80], {}), "printer");
assert.strictEqual(guessKind([554, 80], {}), "camera");
assert.strictEqual(guessKind([3389], {}), "pc");
assert.strictEqual(guessKind([80], {}), "other");
assert.strictEqual(guessKind([80]), "other");

// words that are not a switch
assert.ok(!isSwitchText("Archer AX55 Wi-Fi router"));
assert.ok(!isSwitchText("Hikvision DS-2CD2043"));
assert.ok(!isSwitchText("Smart Switcher boiler"));   // the Switcher water heater is not a network switch

console.log("test-kind: all passed");
