// 📂 On IT -> Access: which form is asked for a MAC, and that only a MAC ever reaches the condition sent to Access.
const assert = require("assert");
const { showPlan } = require("./access-show");

const p = showPlan("bc:0f:9a:dd:39:63");
assert.strictEqual(p.key, "BC0F9ADD3963"); assert.strictEqual(p.mac, "BC:0F:9A:DD:39:63");
assert.deepStrictEqual(p.steps.map(s => s.form), ["דף_תושב", "דף_נקודות_רשת", "דף_ציוד_תחקור", "דף_ציוד_מאחורי", "דף_MAC_לא_מזוהים"]);
assert.strictEqual(p.steps[1].where, "[MAC_מפתח]='BC0F9ADD3963'");
assert.ok(p.steps[0].where.includes("SELECT [מזהה_נקודה] FROM [נקודות_רשת] WHERE [MAC_מפתח]='BC0F9ADD3963'"));
// every way a MAC is written gives the same key
for (const m of ["BC-0F-9A-DD-39-63", "bc0f9add3963", "BC0F.9ADD.3963".replace(/\./g, ""), " bc:0f:9a:dd:39:63 "]) assert.strictEqual(showPlan(m).key, "BC0F9ADD3963");
// anything else never becomes a condition
for (const bad of ["", null, "175.16.0.1", "x' OR '1'='1", "BC:0F:9A:DD:39", "BC:0F:9A:DD:39:63:11", "GG:0F:9A:DD:39:63", "BC:0F:9A:DD:39:63' --"]) assert.strictEqual(showPlan(bad), null);
for (const s of p.steps) assert.ok(!/["`;]/.test(s.where));
console.log("access-show OK");
