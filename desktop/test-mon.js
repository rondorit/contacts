// Tests of the "is the device on the air" decision (mon-check.js) with simulated answers: no network.
const assert = require("assert");
const MC = require("./mon-check");

/** answers: { "<host> ping": true, "<host> 80": true, ... } - anything not listed does not answer. calls collects what was asked. */
const io = (answers, seen, calls) => ({
  ping: async h => { if (calls) calls.push(h + " ping"); return { ok: !!answers[h + " ping"], ms: answers[h + " ping"] ? 7 : 0 }; },
  tcp: async (h, p) => { if (calls) calls.push(h + " " + p); return { ok: !!answers[h + " " + p], ms: answers[h + " " + p] ? 12 : 0 }; },
  ...(seen ? { seen } : {}),
});

(async () => {
  // 1. the kolbo case: checked by ping + 80, ping is dropped, 80 answers -> up, with the blocked ping as a note
  let calls = [];
  let r = await MC.check({ host: "192.116.176.194", ping: true, ports: [80] }, io({ "192.116.176.194 80": true }, null, calls));
  assert.deepStrictEqual(r, { ok: true, ms: 12, err: "", part: "ping" });
  assert.deepStrictEqual(calls.sort(), ["192.116.176.194 80", "192.116.176.194 ping"], "its own checks answered: nothing more is asked");

  // 2. everything it was given answers: no note
  r = await MC.check({ host: "10.0.0.1", ping: true, ports: [80] }, io({ "10.0.0.1 ping": true, "10.0.0.1 80": true }));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "" });

  // 3. checked by ping only, ping is dropped, the admin page is on 443 -> up (the other doors are tried), note: ping
  calls = [];
  r = await MC.check({ host: "175.16.2.114", ping: true, ports: [] }, io({ "175.16.2.114 443": true }, null, calls));
  assert.deepStrictEqual(r, { ok: true, ms: 12, err: "", part: "ping" });
  assert.deepStrictEqual(calls.sort(), ["175.16.2.114 443", "175.16.2.114 80", "175.16.2.114 ping"]);

  // 4. checked by port 80 only, 80 is closed, it answers ping -> up
  r = await MC.check({ host: "10.0.0.2", ping: false, ports: [80] }, io({ "10.0.0.2 ping": true }));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "80" });

  // 5. nothing answers and there is no Forti to ask: down, and the reason lists everything that was tried
  r = await MC.check({ host: "10.0.0.3", ping: true, ports: [] }, io({}));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: "ping, 80, 443" });
  r = await MC.check({ host: "10.0.0.3", ping: true, ports: [], mac: "AABBCC000001" }, io({}, async () => undefined));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: "ping, 80, 443" }, "the Forti did not answer: it says nothing");

  // 6. nothing answers, the Forti does not know the MAC: down, MAC is part of the reason
  r = await MC.check({ host: "10.0.0.3", ping: true, ports: [], mac: "AABBCC000001" }, io({}, async () => null));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: "ping, 80, 443, MAC" });

  // 7. a router that drops everything, but its MAC is in the Forti's ARP table now -> up by the Forti's word
  r = await MC.check({ host: "175.16.2.114", ping: true, ports: [], mac: "340A33221DA2" }, io({}, async () => ({ ip: "175.16.2.114", live: true })));
  assert.deepStrictEqual(r, { ok: true, ms: 0, err: "", part: "ping, 80, 443", via: "mac" });

  // 8. only a DHCP lease is left of it (not in ARP): a lease is not proof -> down
  r = await MC.check({ host: "175.16.2.114", ping: true, ports: [], mac: "340A33221DA2" }, io({}, async () => ({ ip: "175.16.2.114", live: false })));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: "ping, 80, 443, MAC" });

  // 9. DHCP moved it: the old address is silent, the Forti has the MAC at a new address that answers -> up, with the new address
  r = await MC.check({ host: "175.16.2.151", ping: true, ports: [], mac: "BC071DCCE57E" }, io({ "175.16.3.9 ping": true }, async () => ({ ip: "175.16.3.9", live: false })));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "", ip: "175.16.3.9" });

  // 10. the MAC is seen on another network (a device watched by its public address): up by the Forti, the address is NOT moved
  calls = [];
  r = await MC.check({ host: "192.116.176.194", ping: true, ports: [80], mac: "BC0F9ADD64C3" }, io({ "175.16.1.5 ping": true }, async () => ({ ip: "175.16.1.5", live: true }), calls));
  assert.deepStrictEqual(r, { ok: true, ms: 0, err: "", part: "ping, 80, 443", via: "mac" });
  assert.ok(!calls.some(c => c.startsWith("175.16.1.5")), "an address on another network is not probed in its place");

  // 11. the Forti is asked only when nothing answered on the address
  let asked = 0;
  await MC.check({ host: "10.0.0.1", ping: true, ports: [], mac: "AABBCC000002" }, io({ "10.0.0.1 ping": true }, async () => { asked++; return null; }));
  assert.strictEqual(asked, 0);

  // 12. a check that throws counts as no answer, not as a crash
  r = await MC.check({ host: "10.0.0.9", ping: true, ports: [8080] }, { ping: async () => { throw new Error("x"); }, tcp: async (h, p) => ({ ok: p === 8080, ms: 3 }) });
  assert.deepStrictEqual(r, { ok: true, ms: 3, err: "", part: "ping" });

  // ---- identified by its MAC (byMac): the address is only where it was last
  const M = "C4:D8:D5:2C:AC:1B", X = "38:42:0B:E7:8F:66";
  const io2 = (answers, arp, seen, calls) => ({ ...io(answers, seen, calls), macAt: async ip => arp[ip] || "" });
  // 13. it answers on its address and the PC sees its own MAC there: up, and the Forti is not asked
  asked = 0;
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M, byMac: true }, io2({ "192.168.1.215 ping": true }, { "192.168.1.215": M }, async () => { asked++; return null; }));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "" }); assert.strictEqual(asked, 0);
  // 14. it answers, the PC cannot tell whose MAC (another network): trusted, up
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M, byMac: true }, io2({ "192.168.1.215 ping": true }, {}, async () => null));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "" });
  // 15. ANOTHER device answers on its address and its MAC is nowhere: down, and the reason says so
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M, byMac: true }, io2({ "192.168.1.215 ping": true }, { "192.168.1.215": X }, async () => null));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: MC.OTHER });
  // 16. another device took its address, its MAC is now at another address that answers: up, with the new address
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M, byMac: true },
    io2({ "192.168.1.215 ping": true, "192.168.1.230 ping": true }, { "192.168.1.215": X, "192.168.1.230": M }, async () => ({ ip: "192.168.1.230", live: false })));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "", ip: "192.168.1.230" });
  // 17. another device took its address; the Forti sees its MAC connected at an address that answers nothing: up by the Forti's word
  r = await MC.check({ host: "175.16.2.20", ping: true, ports: [], mac: M, byMac: true },
    io2({ "175.16.2.20 ping": true }, { "175.16.2.20": X }, async () => ({ ip: "175.16.2.77", live: true })));
  assert.deepStrictEqual(r, { ok: true, ms: 0, err: "", part: "", via: "mac", ip: "175.16.2.77" });
  // 18. the table points at an address where yet another device answers: that is not it either
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M, byMac: true },
    io2({ "192.168.1.230 ping": true }, { "192.168.1.230": X }, async () => ({ ip: "192.168.1.230", live: false })));
  assert.deepStrictEqual(r, { ok: false, ms: 0, err: "ping, 80, 443, MAC" });
  // 19. the same address and another MAC, but identified by its address (the default): up as before - the page flags the changed MAC
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], mac: M }, io2({ "192.168.1.215 ping": true }, { "192.168.1.215": X }, async () => null));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "" });
  // 20. byMac with no MAC known yet: checked by its address until the MAC is learned
  r = await MC.check({ host: "192.168.1.215", ping: true, ports: [], byMac: true }, io2({ "192.168.1.215 ping": true }, { "192.168.1.215": X }));
  assert.deepStrictEqual(r, { ok: true, ms: 7, err: "", part: "" });

  assert.strictEqual(MC.sameNet("175.16.2.1", "175.16.3.9"), true);
  assert.strictEqual(MC.sameNet("192.116.176.194", "175.16.1.5"), false);
  console.log("mon-check: all tests passed");
})().catch(e => { console.error(e); process.exit(1); });
