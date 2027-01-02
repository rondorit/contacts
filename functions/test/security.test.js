// Tests of the server's pure decisions (no database): node --test test/
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { flowClean, sketchExtras, itemExtra, botSkipMatch, labelFields, pickBot, qrDecide, planKeysOf, planMods, planClosed, wallScanClean, verifiedEmail, behindState, isBlind, accountDeleteGate, supportEnterNotify, SUP_QUIET, QR_HOUR, QR_DAY } = require("../gates");

const DAY = "2026-12-17", T0 = Date.UTC(2026, 11, 17, 10, 0, 0);

test("QR page: the first reports open tickets, the flood is dropped", () => {
  let v = {}, r;
  for (let i = 0; i < QR_HOUR; i++) { r = qrDecide(v, "problem " + i, T0 + i * 1000, DAY); assert.equal(r.r, "ok"); v = r.set; }
  r = qrDecide(v, "one more", T0 + 60000, DAY); assert.equal(r.r, "first"); v = r.set;   // the managers hear once
  r = qrDecide(v, "and another", T0 + 61000, DAY); assert.equal(r.r, "full"); v = r.set;
  assert.equal(v.blocked, 2);
  assert.equal(v.n, QR_HOUR);
});

test("QR page: the hour's limit opens again after an hour, the day's limit holds", () => {
  let v = {}, r, t = T0, opened = 0;
  for (let i = 0; i < 200; i++) { t += 13 * 60000; if (t - T0 > 13 * 3600000) break; r = qrDecide(v, "p" + i, t, DAY); v = r.set; if (r.r === "ok") opened++; }
  assert.ok(opened > QR_HOUR, "more than one hour's worth over the day");
  assert.ok(opened <= QR_DAY, "never more than the day's limit: " + opened);
  let w = {}, x;
  for (let i = 0; i < QR_HOUR; i++) { x = qrDecide(w, "a" + i, T0, DAY); w = x.set; }
  assert.equal(qrDecide(w, "later", T0 + 3600001, DAY).r, "ok");
});

test("QR page: a new day starts a new count", () => {
  let v = {}, r;
  for (let i = 0; i < 40; i++) { r = qrDecide(v, "p" + i, T0 + i * 20 * 60000, DAY); v = r.set; }
  assert.equal(v.n, QR_DAY);
  r = qrDecide(v, "tomorrow", T0 + 86400000, "2026-12-18");
  assert.equal(r.r, "ok"); assert.equal(r.set.n, 1); assert.equal(r.set.blocked, 0);
});

test("QR page: the same text twice within the hour opens one ticket", () => {
  const a = qrDecide({}, "No internet ", T0, DAY);
  assert.equal(a.r, "ok");
  assert.equal(qrDecide(a.set, "no internet", T0 + 5000, DAY).r, "dup");
  assert.equal(qrDecide(a.set, "no internet", T0 + 3600001, DAY).r, "ok");
  assert.equal(qrDecide(a.set, "printer is stuck", T0 + 5000, DAY).r, "ok");
});

test("QR page: a broken counter document never throws", () => {
  for (const v of [null, undefined, {}, { hits: "x" }, { hits: [1, 2], day: 5 }]) assert.equal(qrDecide(v, "t", T0, DAY).r, "ok");
});

test("plan: which closed module blocks which AI request", () => {
  assert.deepEqual(planKeysOf(undefined), ["ai"]);          // the supplier search
  assert.deepEqual(planKeysOf("meeting"), ["ai"]);
  assert.deepEqual(planKeysOf("quote").sort(), ["ai", "qcheck"]);          // checking a supplier's quote: its own module
  assert.deepEqual(planKeysOf("transcribe"), ["transcribe"]);
  assert.deepEqual(planKeysOf("meetsum"), ["transcribe"]);
  assert.deepEqual(planKeysOf("projplan").sort(), ["ai", "quotes"]);
  assert.deepEqual(planKeysOf("sketch"), ["plans"]);
  assert.deepEqual(planKeysOf("wallscan"), ["plans"]);      // a wall photo read by the AI: the planning module too        // the plan from a sketch: its own module, not the quotes'
  for (const k of ["tts", "eta", "route", "places", "maplink", "bothealth", "bottoggle", "voicecmd", "ticket", "notesum"]) assert.deepEqual(planKeysOf(k), [], k);
});

test("plan: only known modules, and only 'closed', are kept", () => {
  assert.deepEqual(planMods({ tickets: false, ai: true, hack: false, acct: false, quotes: 0 }), { tickets: false, acct: false });
  assert.deepEqual(planMods(null), {});
  assert.deepEqual(planMods({ plans: false, quotes: true }), { plans: false });
  // split modules: kept as marked (open or closed); unmarked they follow the module they came from
  assert.deepEqual(planMods({ quotes: false, catalog: true, qcheck: false, lists: 1, vault: false, route: true }), { quotes: false, catalog: true, qcheck: false, vault: false });
  assert.equal(planClosed({ quotes: false }, "catalog"), true);
  assert.equal(planClosed({ quotes: false, catalog: true }, "catalog"), false);
  assert.equal(planClosed({ catalog: false }, "quotes"), false);
  assert.equal(planClosed({ ai: false }, "transcribe"), true);
  assert.equal(planClosed({ plans: false }, "alu"), true);
  assert.equal(planClosed({ plans: false }, "flow"), true);                 // 🧭 the diagrams follow the planning module...
  assert.equal(planClosed({ plans: false, flow: true }, "flow"), false);    // ...until the plan marks them by themselves
  assert.equal(planClosed({ flow: false }, "plans"), false);
  assert.deepEqual(planKeysOf("flowscan"), ["flow"]);
  assert.equal(planClosed({}, "lists"), false);
  assert.equal(planClosed({}, "monitor"), true);
  assert.equal(planClosed({ bot: false }, "bot"), true);
});

test("plan: the monitoring is closed unless the platform opened it - only 'true' is kept", () => {
  assert.deepEqual(planMods({ monitor: true, tickets: false }), { tickets: false, monitor: true });
  assert.deepEqual(planMods({ monitor: false }), {});
  assert.deepEqual(planMods({ monitor: 1, acct: true }), {});
});

test("several bot numbers in one organisation: the client is answered from his own number", () => {
  assert.equal(pickBot([], "1", {}), "");
  assert.equal(pickBot(["100"], "", {}), "100");                                  // one number: as before
  assert.equal(pickBot(["100", "200"], "200", { 100: 9 }), "200");               // the ticket's number wins
  assert.equal(pickBot(["100", "200"], "999", { 200: 5, 100: 3 }), "200");       // a number that was removed: the one last written to
  assert.equal(pickBot(["100", "200"], "", { 100: 3 }), "100");
  assert.equal(pickBot(["100", "200"], "", {}), "100");                           // never wrote: the first number
});

// ---- the secret box (customers' invoicing keys)
const box = require("../secret-box");
test("secret box: sealed with the key, opened only with the same key", () => {
  const s = box.seal("morning-secret-123", "k1");
  assert.ok(box.isSealed(s)); assert.ok(!s.includes("morning-secret"));
  assert.equal(box.open(s, "k1"), "morning-secret-123");
  assert.notEqual(box.seal("morning-secret-123", "k1"), s);   // a new iv every time
  assert.throws(() => box.open(s, "k2"), /secret_key_wrong/);
  assert.throws(() => box.open(s, ""), /secret_key_missing/);
  assert.throws(() => box.open(s.slice(0, -4) + "AAAA", "k1"), /secret_key_wrong/);   // changed data is refused
});
test("secret box: without a key nothing changes; a plain value stays readable", () => {
  assert.equal(box.seal("abc", ""), "abc");
  assert.equal(box.open("abc", "k1"), "abc");
  assert.equal(box.open("abc", ""), "abc");
  const s = box.seal("abc", "k1");
  assert.equal(box.seal(s, "k1"), s);   // never sealed twice
});

test("the signed-in e-mail counts only when verified (a setup package is tied to an address)", () => {
  assert.equal(verifiedEmail({ email: "Ron@Example.com", email_verified: true }), "ron@example.com");
  assert.equal(verifiedEmail({ email: "ron@example.com", email_verified: false }), "");   // e-mail + password, link not opened yet
  assert.equal(verifiedEmail({ email: "ron@example.com" }), "");
  assert.equal(verifiedEmail({ email_verified: true }), "");   // a code agent has no address
  assert.equal(verifiedEmail(null), "");
});

test("support: the owner is told when the platform manager enters, once per quiet period", () => {
  const now = Date.UTC(2026, 11, 22, 10, 0, 0), enter = { op: "enter", by: "plat" };
  assert.equal(supportEnterNotify(enter, "plat", 0, now), true);                       // the first entry
  assert.equal(supportEnterNotify(enter, "plat", now - 60000, now), false);            // a reload a minute later
  assert.equal(supportEnterNotify(enter, "plat", now - SUP_QUIET - 1, now), true);     // a new visit
  assert.equal(supportEnterNotify({ op: "update", by: "plat" }, "plat", 0, now), false);   // only entries, not every change
  assert.equal(supportEnterNotify({ op: "enter", by: "someone" }, "plat", 0, now), false); // only the platform manager
  assert.equal(supportEnterNotify(enter, "", 0, now), false);
  assert.equal(supportEnterNotify(null, "plat", 0, now), false);
});

test("label in a client's photo: a MAC in any form, nothing invented, no secrets kept", () => {
  assert.equal(labelFields({ mac: "BC0F9ADD5543", serial: "TK27107000421", model: "DVG-5402G" }).mac, "BC:0F:9A:DD:55:43");
  assert.equal(labelFields({ mac: "bc-0f-9a-dd-55-43" }).mac, "BC:0F:9A:DD:55:43");
  assert.equal(labelFields({ mac: "BC0F9ADD55" }).mac, "");            // too short: not a MAC
  assert.equal(labelFields({ mac: "000000000000" }).mac, "");
  assert.equal(labelFields({ mac: "TK27107000421" }).mac, "");          // a serial is not a MAC
  assert.equal(labelFields({}).any, false);
  assert.equal(labelFields(null).any, false);
  const f = labelFields({ mac: "", serial: "TK27107000421", wps: "56368543", password: "x" });
  assert.equal(f.any, true); assert.equal(f.wps, undefined); assert.equal(f.password, undefined);
});

test("bot exclusion list: by phone in any format, by name only without a phone", () => {
  const items = [{ phone: "050-1234567", name: "אמא" }, { name: "ספק הדפסות" }, { phone: "", name: "" }];
  assert.equal(botSkipMatch(items, "972501234567", "").name, "אמא");
  assert.equal(botSkipMatch(items, "+972 50 123 4567", "").name, "אמא");
  assert.equal(botSkipMatch(items, "", "ספק הדפסות").name, "ספק הדפסות");
  assert.equal(botSkipMatch(items, "972529999999", "אמא"), null);   // the name of an entry with a phone is not enough
  assert.equal(botSkipMatch(items, "972529999999", "לקוח"), null);
  assert.equal(botSkipMatch(null, "972501234567", ""), null);
});

test("sketch: heights in cm or m, surface marks, furniture and trays are cleaned", () => {
  assert.deepEqual(itemExtra({ h: 110 }), { h: 1.1 });
  assert.deepEqual(itemExtra({ h: 0.3, surf: true }), { h: 0.3, surf: true });
  assert.deepEqual(itemExtra({ h: null }), {});
  assert.deepEqual(itemExtra({ h: 9000 }), {});
  const x = sketchExtras({ ceilM: 280, furn: [{ kind: "desk", x: 100, y: 50, w: 140, d: 70, h: 75 }, { kind: "spaceship", x: 1, y: 1 }],
    trays: [{ kind: "wall", h: 40, pts: [[0, 0], [500, 0]] }, { kind: "ceil", h: 270, pts: [[0, 10], [10, 10]] }, { kind: "wall", pts: [[1, 1]] }, { kind: "laser", pts: [[0, 0], [1, 1]] }] }, 700);
  assert.equal(x.ceilM, 2.8);
  assert.equal(x.furn.length, 1);
  assert.deepEqual([x.furn[0].w, x.furn[0].d, x.furn[0].h], [1.4, 0.7, 0.75]);
  assert.equal(x.trays.length, 2);
  assert.equal(x.trays[0].h, 0.4);
  assert.equal(x.trays[1].h, undefined);   // a ceiling tray follows the ceiling
  assert.deepEqual(sketchExtras(null, 700), { furn: [], trays: [], ceilM: null });
});

test("wall photo: the AI's answer is kept only in safe shapes and ranges", () => {
  const r = wallScanClean({ wallW: "4.237", wallH: 2.6, conf: "sure", basis: "x".repeat(500), corners: [[0.1, 0.1], [0.9, 0.1], [1.4, 0.9], [-1, 0.9]],
    furn: [{ kind: "desk", name: "שולחן", x1: 0.4, x2: 0.1, y1: 0.6, y2: 1.2 }, { kind: "rocket", x1: 0, x2: 0.5, y1: 0, y2: 0.5 }, { kind: "sofa", x1: 0.5, x2: 0.505, y1: 0, y2: 1 }, null, { kind: "sofa", x1: "a", x2: 1, y1: 0, y2: 1 }] });
  assert.equal(r.wallW, 4.24); assert.equal(r.wallH, 2.6); assert.equal(r.conf, "low"); assert.equal(r.basis.length, 160);
  assert.deepEqual(r.corners, [[0.1, 0.1], [0.9, 0.1], [1, 0.9], [0, 0.9]]);
  assert.deepEqual(r.furn, [{ kind: "desk", name: "שולחן", x1: 0.1, x2: 0.4, y1: 0.6, y2: 1 }, { kind: "custom", name: "", x1: 0, x2: 0.5, y1: 0, y2: 0.5 }]);
  const e = wallScanClean("junk");
  assert.deepEqual(e, { conf: "low", basis: "", furn: [] });
  assert.equal(wallScanClean({ wallW: 0.1, wallH: 900, corners: [[0, 0]] }).wallW, undefined);
  assert.equal(wallScanClean({ wallH: 900 }).wallH, 12);
});

test("account deletion: only the signed-in user, with a confirmation, and never an owner or an agent PC", () => {
  assert.equal(accountDeleteGate(null, "DELETE", 0), "login");
  assert.equal(accountDeleteGate({ uid: "agent_abc" }, "DELETE", 0), "agent");
  assert.equal(accountDeleteGate({ uid: "u1" }, undefined, 0), "confirm");
  assert.equal(accountDeleteGate({ uid: "u1" }, true, 0), "confirm");
  assert.equal(accountDeleteGate({ uid: "u1" }, "DELETE", 1), "owner");
  assert.equal(accountDeleteGate({ uid: "u1" }, "DELETE", 0), "ok");
});

test("a switch without an address: judged by the devices behind it", () => {
  const st = (...a) => behindState(a.map((x) => typeof x === "string" ? { st: x } : x)).st;
  assert.equal(st("down", "down", "down", "up"), "up");   // one client online = the switch works
  assert.equal(st("down", "slow"), "up");
  assert.equal(st("down", "down"), "down");
  assert.equal(st("down", "down", "away"), "down");       // a computer that is off says nothing
  assert.equal(st("down"), "unknown");                    // one device alone: its own fault or the switch's
  assert.equal(st("down", "away"), "unknown");
  assert.equal(st("down", "down", "unknown"), "unknown"); // one of them is not known
  assert.equal(st(), "unknown");
  assert.equal(behindState(null).st, "unknown");
  assert.equal(st({ st: "up", on: false }, "down", "down"), "down");         // paused
  assert.equal(st({ st: "up", check: "behind" }, "down", "down"), "down");   // another such switch
  assert.deepEqual(behindState([{ st: "up" }, { st: "down" }]), { st: "up", up: 1, down: 1, n: 2 });
});

test("a Forti that does not answer: unknown, told apart from a device never seen and from a real fault", () => {
  assert.ok(isBlind({ st: "unknown", err: "SNMP" }));
  assert.ok(!isBlind({ st: "unknown", err: "SNMP-new" }) && !isBlind({ st: "down", err: "SNMP" }) && !isBlind({ st: "unknown", err: "" }) && !isBlind(null));
});

test("diagram scan: the AI's answer is cleaned - known shape types, edges between real shapes only, sizes inside the grid", () => {
  const f = flowClean({ title: "t", kind: "net", H: 500,
    nodes: [{ id: "a1", t: "fw", x: 500, y: 40, w: 0, h: 0, text: "Forti", sub: "175.16.0.1" }, { id: "a2", t: "sw", x: 5000, y: -3, text: "x".repeat(500) },
      { id: "a1", t: "pc", x: 1, y: 1 }, { id: "a3", t: "<script>", x: 1, y: 1 }, { id: "bad id!", t: "pc" }, { id: "N1", t: "pc", x: 1, y: 1 }],
    edges: [{ a: "a1", b: "a2", text: "1Gb", line: "fiber", arr: "none" }, { a: "a1", b: "a2" }, { a: "a1", b: "a1" }, { a: "a1", b: "zz" }, { a: "a2", b: "N1", line: "laser", arr: "up" }, { a: "a2", b: "N9" }],
    labels: [{ id: "N1", text: "שרת קבצים" }, { id: "a1", text: "no" }, { id: "N1", text: "" }], notes: ["n", "", 5] }, ["N1", "N2", "bad id"]);
  assert.deepEqual(f.nodes.map((n) => n.id), ["a1", "a2"]);                 // twice the same id, an unknown type, a bad id, the name of a shape on the page: dropped
  assert.deepEqual(f.nodes[0], { id: "a1", t: "fw", x: 500, y: 40, w: 0, h: 0, text: "Forti", sub: "175.16.0.1" });
  assert.equal(f.nodes[1].x, 1000); assert.equal(f.nodes[1].y, 0); assert.equal(f.nodes[1].text.length, 200);
  assert.deepEqual(f.edges, [{ a: "a1", b: "a2", text: "1Gb", line: "fiber", arr: "none" }, { a: "a2", b: "N1", text: "" }]);
  assert.deepEqual(f.labels, [{ id: "N1", text: "שרת קבצים" }]);
  assert.deepEqual(f.notes, ["n", "5"]);
  assert.equal(f.kind, "net");
  const e = flowClean(null); assert.deepEqual([e.nodes, e.edges, e.labels, e.kind, e.H], [[], [], [], "", 700]);
  assert.equal(flowClean({ kind: "hack", nodes: "x", edges: 3 }).kind, "");
  assert.deepEqual(flowClean({ nodes: ["text", "patch", "pbx", "iot", "tv"].map((t, i) => ({ id: "a" + i, t, x: 1, y: 1 })) }).nodes.map((n) => n.t), ["text", "patch", "pbx", "iot", "tv"]);
});
