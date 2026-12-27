// 📂 On IT -> Access: which form is asked for a MAC, and that only a MAC ever reaches the condition sent to Access.
const assert = require("assert");
const { showPlan, showRowPlan } = require("./access-show");

const p = showPlan("02:00:5e:10:20:63");
assert.strictEqual(p.key, "02005E102063"); assert.strictEqual(p.mac, "02:00:5E:10:20:63");
assert.deepStrictEqual(p.steps.map(s => s.form), ["דף_תושב", "דף_נקודות_רשת", "דף_ציוד_תחקור", "דף_ציוד_מאחורי", "דף_MAC_לא_מזוהים"]);
const BY = "([MAC_מפתח]='02005E102063' OR Replace(Replace(Replace(Replace(UCase([MAC] & ''),':',''),'-',''),'.',''),' ','')='02005E102063')";
assert.strictEqual(p.steps[1].where, BY);   // the key, or the MAC itself (a MAC corrected in the file, its key not refreshed yet)
assert.ok(p.steps[0].where.includes("SELECT [מזהה_נקודה] FROM [נקודות_רשת] WHERE " + BY));
// every way a MAC is written gives the same key
for (const m of ["02-00-5E-10-20-63", "02005e102063", "0200.5E10.2063".replace(/\./g, ""), " 02:00:5e:10:20:63 "]) assert.strictEqual(showPlan(m).key, "02005E102063");
// anything else never becomes a condition
for (const bad of ["", null, "10.0.0.1", "x' OR '1'='1", "02:00:5E:10:20", "02:00:5E:10:20:63:11", "GG:00:5E:10:20:63", "02:00:5E:10:20:63' --"]) assert.strictEqual(showPlan(bad), null);
for (const s of p.steps) assert.ok(!/["`;]/.test(s.where));
// 👤 a resident's card by its numeric key - and nothing but a known table, a plain column name and digits
assert.deepStrictEqual(showRowPlan("תושבים", "מזהה_תושב", "47").steps, [{ form: "דף_תושב", table: "תושבים", where: "[מזהה_תושב]=47" }]);
for (const bad of [["מנויים", "מזהה_תושב", "1"], ["תושבים", "מזהה_תושב", "1 OR 1=1"], ["תושבים", "x] OR [y", "1"], ["תושבים", "", "1"], ["תושבים", "מזהה_תושב", ""]]) assert.strictEqual(showRowPlan(...bad), null);
console.log("access-show OK");
