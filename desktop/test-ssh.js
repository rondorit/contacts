// Tests of the SSH reading (ssh-read.js) with outputs as the devices print them: which dialect, version / serial, MAC table,
// ARP / DHCP, neighbours - and that only printing commands exist.
const assert = require("assert");
const S = require("./ssh-read");

// only commands that print
for (const [d, list] of Object.entries(S.CMDS)) for (const c of list)
  assert.ok(/^(terminal length 0|no page|show |\/[a-z\- ]+ print\b|cat |ip neigh|brctl showmacs)/.test(c) && !/\b(conf|configure|write|reload|reboot|reset|erase|delete|set|enable|copy|remove|add)\b/i.test(c.replace(/2>\/dev\/null/g, "")), d + ": " + c);

// dialects
assert.strictEqual(S.dialectOf("\n  MikroTik RouterOS 7.11\n[admin@MikroTik] > ", ""), "mikrotik");
assert.strictEqual(S.dialectOf("Welcome to EdgeOS\nubnt@ubnt:~$ ", ""), "linux");
assert.strictEqual(S.dialectOf("BusyBox v1.25 built-in shell\nroot@OpenWrt:~# ", ""), "linux");
assert.strictEqual(S.dialectOf("(UBNT EdgeSwitch) >", ""), "edgeswitch");
assert.strictEqual(S.dialectOf("HP J9019A ProCurve Switch 2510-24\nProCurve Switch 2510-24# ", ""), "hp");
assert.strictEqual(S.dialectOf("SW-OFFICE>", "Cisco IOS Software, C2960 Software\nSW-OFFICE uptime is 3 weeks"), "cisco");
assert.strictEqual(S.dialectOf("weird> ", ""), "");

// Cisco
const cv = S.versionOf("cisco", `Cisco IOS Software, C2960 Software (C2960-LANBASEK9-M), Version 15.0(2)SE11, RELEASE SOFTWARE (fc3)
SW-OFFICE uptime is 3 weeks, 2 days
cisco WS-C2960-24TT-L (PowerPC405) processor (revision B0) with 65536K bytes of memory.
Processor board ID FOC1234X0YZ
Model number                    : WS-C2960-24TT-L
System serial number            : FOC1234X0YZ
NAME: "1", DESCR: "WS-C2960-24TT-L"
PID: WS-C2960-24TT-L   , VID: V02  , SN: FOC1234X0YZ`);
assert.deepStrictEqual(cv, { maker: "Cisco", model: "WS-C2960-24TT-L", serial: "FOC1234X0YZ", fw: "15.0(2)SE11", name: "SW-OFFICE" });
const cm = S.macRows("cisco", `          Mac Address Table
-------------------------------------------
Vlan    Mac Address       Type        Ports
----    -----------       --------    -----
 All    0100.0ccc.cccc    STATIC      CPU
  10    0011.2233.4455    DYNAMIC     Gi1/0/5
  20    aabb.cc00.0001    DYNAMIC     Fa0/12
Total Mac Addresses for this criterion: 3`);
assert.deepStrictEqual(cm, [{ mac: "00:11:22:33:44:55", port: "Gi1/0/5", vlan: 10 }, { mac: "AA:BB:CC:00:00:01", port: "Fa0/12", vlan: 20 }]);
assert.deepStrictEqual(S.arpRows(`Protocol  Address          Age (min)  Hardware Addr   Type   Interface
Internet  10.0.0.7                5   0011.2233.4455  ARPA   Vlan10
Internet  10.0.0.1                -   aabb.cc00.00ff  ARPA   Vlan10`), [{ mac: "00:11:22:33:44:55", ip: "10.0.0.7", name: "" }, { mac: "AA:BB:CC:00:00:FF", ip: "10.0.0.1", name: "" }]);
assert.deepStrictEqual(S.neighRows("cisco", `Capability codes:
    (R) Router, (B) Bridge
Device ID           Local Intf     Hold-time  Capability      Port ID
SW-Core.lan         Gi1/0/24       120        B,R             Gi0/1
AP-Lobby            Gi1/0/3        120        B               eth0

Total entries displayed: 2`), [{ port: "Gi1/0/24", name: "SW-Core.lan", rport: "Gi0/1", mac: "" }, { port: "Gi1/0/3", name: "AP-Lobby", rport: "eth0", mac: "" }]);

// HP / Aruba
const hv = S.versionOf("hp", ` Status and Counters - General System Information
  System Name        : SW-FLOOR2
  System Contact     :
  Software revision  : Q.11.57          Base MAC Addr      : 001a2b-3c4d00
  ROM Version        : Q.10.02          Serial Number      : CN12345678
HP J9019A ProCurve Switch 2510-24`);
assert.deepStrictEqual([hv.maker, hv.serial, hv.fw], ["HP", "CN12345678", "Q.11.57"]);
assert.deepStrictEqual(S.macRows("hp", ` Status and Counters - Port Address Table
  MAC Address   Port  VLAN
  ------------- ----- ----
  001a2b-3c4d5e 12    10
  aabbcc-000002 Trk1  1`), [{ mac: "00:1A:2B:3C:4D:5E", port: "12", vlan: 10 }, { mac: "AA:BB:CC:00:00:02", port: "Trk1", vlan: 1 }]);

// MikroTik
const mv = S.versionOf("mikrotik", `                   uptime: 3w2d
                  version: 7.11.2 (stable)
               board-name: hAP ac^2
                    model: RBD52G-5HacD2HnD
            serial-number: HD208ABCDEF
                     name: Kibbutz-GW`);
assert.deepStrictEqual(mv, { maker: "MikroTik", model: "RBD52G-5HacD2HnD", serial: "HD208ABCDEF", fw: "7.11.2", name: "Kibbutz-GW" });
assert.deepStrictEqual(S.macRows("mikrotik", `Flags: X - disabled, I - invalid, D - dynamic, L - local, E - external
 #       MAC-ADDRESS        VID ON-INTERFACE    BRIDGE
 0   D   AA:BB:CC:00:00:07      ether3          bridge
 1   DL  AA:BB:CC:00:00:FE      bridge          bridge`).map(r => r.mac + " " + r.port), ["AA:BB:CC:00:00:07 ether3", "AA:BB:CC:00:00:FE bridge"]);
assert.deepStrictEqual(S.arpRows(` 0 D 10.0.0.7   AA:BB:CC:00:00:07 Dana-PC   dhcp1
 1 D 10.0.0.8   AA:BB:CC:00:00:08 bridge`), [{ mac: "AA:BB:CC:00:00:07", ip: "10.0.0.7", name: "Dana-PC" }, { mac: "AA:BB:CC:00:00:08", ip: "10.0.0.8", name: "" }]);
assert.deepStrictEqual(S.neighRows("mikrotik", ` # INTERFACE ADDRESS   MAC-ADDRESS       IDENTITY  VERSION
 0 ether2    10.0.0.2  AA:BB:CC:00:00:02 SW-Lobby  7.11`), [{ port: "ether2", name: "SW-Lobby", rport: "", mac: "AA:BB:CC:00:00:02" }]);

// a Linux shell (EdgeRouter / OpenWrt): neighbours and dnsmasq leases; brctl leaves its own ports out
assert.deepStrictEqual(S.arpRows(`10.0.0.7 dev br0 lladdr aa:bb:cc:00:00:07 REACHABLE
1735100000 aa:bb:cc:00:00:09 10.0.0.9 Printer-HP 01:aa:bb:cc:00:00:09`), [{ mac: "AA:BB:CC:00:00:07", ip: "10.0.0.7", name: "" }, { mac: "AA:BB:CC:00:00:09", ip: "10.0.0.9", name: "Printer-HP" }]);
assert.deepStrictEqual(S.macRows("linux", `port no mac addr                is local?       ageing timer
  1     aa:bb:cc:00:00:07       no                 0.50
  2     aa:bb:cc:00:00:fe       yes                0.00`), [{ mac: "AA:BB:CC:00:00:07", port: "port 1", vlan: 0 }]);

// all together
const all = S.parseAll("cisco", { "show version": "Cisco IOS Software, Version 15.2(4)E\nModel number : WS-C2960X\nSystem serial number : FCW1\nSW1 uptime is 1 day",
  "show mac address-table": "  10    0011.2233.4455    DYNAMIC     Gi1/0/5", "show ip arp": "Internet  10.0.0.7  5  0011.2233.4455  ARPA  Vlan10", "show lldp neighbors": "", "show cdp neighbors": "" });
assert.deepStrictEqual([all.version.model, all.fdb.length, all.arp.length, all.lldp.length], ["WS-C2960X", 1, 1, 0]);
console.log("test-ssh: all passed");
