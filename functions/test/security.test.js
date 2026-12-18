// Tests of the server's pure decisions (no database): node --test test/
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { qrDecide, planKeysOf, planMods, QR_HOUR, QR_DAY } = require("../gates");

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
  assert.deepEqual(planKeysOf("quote").sort(), ["ai", "quotes"]);
  assert.deepEqual(planKeysOf("projplan").sort(), ["ai", "quotes"]);
  for (const k of ["tts", "eta", "route", "places", "maplink", "bothealth", "bottoggle", "voicecmd", "ticket", "notesum"]) assert.deepEqual(planKeysOf(k), [], k);
});

test("plan: only known modules, and only 'closed', are kept", () => {
  assert.deepEqual(planMods({ tickets: false, ai: true, hack: false, acct: false, quotes: 0 }), { tickets: false, acct: false });
  assert.deepEqual(planMods(null), {});
  assert.deepEqual(planMods({ monitor: false, acct: true }), { monitor: false });   // the monitoring is a module of the plan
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

// ---- the decisions behind the pre-pilot tests (checklist ids in brackets)
const G = require("../gates");

test("[ai-unknown-org] paid AI only for organisations the platform knows", () => {
  const D = 200;
  assert.equal(G.aiLimitFirst("x", null, D), 0);                               // no such organisation
  assert.equal(G.aiLimitFirst("x", { owner: "u" }, D), null);                  // opened by itself: not known yet
  assert.equal(G.aiLimitFirst("x", { pilot: true }, D), D);                    // marked pilot
  assert.equal(G.aiLimitFirst("x", { aiDailyLimit: 30 }, D), 30);              // a limit set in the panel
  assert.equal(G.aiLimitFirst("x", { aiDailyLimit: 0 }, D), null);
  assert.equal(G.aiLimitFirst("x", { pilot: "true" }, D), null);               // only a real true
  assert.equal(G.aiLimitFirst("x", { pilot: true, suspended: true }, D), 0);   // [org-suspend] stopped: nothing
  assert.equal(G.aiLimitFirst("beki", {}, D), D);
  // a business / private setup package that this owner used makes it a customer; anything else does not
  assert.equal(G.setupKnown({ kind: "biz", usedBy: "u1", madeOrg: "x" }, "x", "u1"), true);
  assert.equal(G.setupKnown({ kind: "solo", usedBy: "u1" }, "x", "u1"), true);
  assert.equal(G.setupKnown({ kind: "tech", usedBy: "u1" }, "x", "u1"), false);
  assert.equal(G.setupKnown({ kind: "biz", usedBy: "u2" }, "x", "u1"), false);
  assert.equal(G.setupKnown({ kind: "biz", usedBy: "u1", madeOrg: "other" }, "x", "u1"), false);
  assert.equal(G.setupKnown({ kind: "biz" }, "x", undefined), false);
  assert.equal(G.setupKnown(null, "x", "u1"), false);
});

test("[pkg-need-email] owner / manager packages need the e-mail; a technician's does not", () => {
  for (const [kind, role] of [["biz"], ["solo"], ["tech", "admin"]]) {
    assert.equal(G.pkgEmailOk(kind, role, ""), false, kind);
    assert.equal(G.pkgEmailOk(kind, role, "not an email"), false);
    assert.equal(G.pkgEmailOk(kind, role, "a@b"), false);
    assert.equal(G.pkgEmailOk(kind, role, " dana@gmail.com "), true);
  }
  assert.equal(G.pkgEmailOk("tech", "tech", ""), true);
  assert.equal(G.pkgEmailOk("tech", undefined, ""), true);
  assert.equal(G.pkgEmailOk("site", undefined, ""), true);
});

test("[bot-platform-off] a bot the platform switched off is locked for the customer", () => {
  const off = { on: false, offBy: "platform" };
  assert.equal(G.botLocked(off, "customer-admin", "plat"), true);
  assert.equal(G.botLocked(off, "plat", "plat"), false);          // the platform itself switches it back on
  assert.equal(G.botLocked(off, "customer-admin", ""), true);     // the platform's owner unknown: stays locked
  assert.equal(G.botLocked(off, "", ""), true);
  assert.equal(G.botLocked({ on: false }, "customer-admin", "plat"), false);                    // the customer switched it off himself
  assert.equal(G.botLocked({ on: true, offBy: "platform" }, "customer-admin", "plat"), false);  // on again
  assert.equal(G.botLocked(null, "x", "plat"), false);
});

test("[qa-pilot-only] failed tests are reported only from pilot organisations", () => {
  assert.equal(G.qaReports("beki", null), true);
  assert.equal(G.qaReports("x", { pilot: true }), true);
  assert.equal(G.qaReports("x", {}), false);
  assert.equal(G.qaReports("x", null), false);
  assert.equal(G.qaReports("x", { pilot: true, suspended: true }), false);
});

test("[limits-il-day] the day of the daily limits is Israel's - winter and summer time", () => {
  assert.equal(G.ilDay(Date.UTC(2026, 11, 17, 21, 59)), "2026-12-17");   // 23:59 in Israel (winter, UTC+2)
  assert.equal(G.ilDay(Date.UTC(2026, 11, 17, 22, 0)), "2026-12-18");    // 00:00
  assert.equal(G.ilDay(Date.UTC(2026, 6, 10, 20, 59)), "2026-07-10");    // 23:59 in Israel (summer, UTC+3)
  assert.equal(G.ilDay(Date.UTC(2026, 6, 10, 21, 0)), "2026-07-11");     // 00:00
  assert.match(G.ilDay(), /^\d{4}-\d{2}-\d{2}$/);
});

test("[plan-modules] the plan's module list is the same on the server, the phone and the web pages", () => {
  const fs = require("fs"), path = require("path"), root = path.join(__dirname, "..", "..");
  const server = [...G.PLAN_MODS].sort();
  const java = fs.readFileSync(path.join(root, "ClientCallerID/app/src/main/java/com/clientcaller/app/Modules.java"), "utf8");
  const consts = Object.fromEntries([...java.matchAll(/\b([A-Z]+) = "([a-z]+)"/g)].map((m) => [m[1], m[2]]));
  const phone = java.match(/KEYS = \{([^}]*)\}/)[1].split(",").map((s) => consts[s.trim()]).sort();
  assert.deepEqual(phone, server, "Modules.java KEYS");
  const keysIn = (file, re) => { const m = fs.readFileSync(path.join(root, file), "utf8").match(re); assert.ok(m, file); return [...m[0].matchAll(/\["([a-z]+)",/g)].map((x) => x[1]); };
  assert.deepEqual(keysIn("web/a.html", /const PLAN_MODS = \[[\s\S]*?\]\];/).sort(), server, "web/a.html PLAN_MODS");
  assert.deepEqual(keysIn("web/index.html", /const MODS = \[[\s\S]*?\]\];/).concat("acct").sort(), server, "web/index.html MODS (+ acct)");
  assert.deepEqual(keysIn("web/pkg.js", /const MODS = \[[\s\S]*?\]\];/).concat("acct").sort(), server, "web/pkg.js MODS (+ acct)");
});
