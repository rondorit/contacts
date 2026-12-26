// 👤 what the Access file holds about one client: the person's row, the rows related by a named key, and by the client's MACs.
const assert = require("assert");
const { relatedOf } = require("./access-related");

const tables = {
  "תושבים": { headers: ["מזהה_תושב", "שם_מלא", "סלולאר", "תעודת_זהות", "מזהה_נקודה", "הערות"], rows: [
    ["1", "ישראלי דנה", "050-000-0101", "000000018", "7", ""], ["2", "ישראלי גיל", "050-000-0102", "", "7", ""], ["3", "לוי דן", "", "", "8", ""], ["4", "כהן גיל", "", "", "9", ""]] },
  "מנויים": { headers: ["אתר", "מסלול", "מזהה_תושב", "ב_hot"], rows: [["hot", "מלא", "1", "true"], ["nurit", "בסיס", "1", ""], ["hot", "מלא", "3", ""]] },
  "נקודות_רשת": { headers: ["מזהה_נקודה", "שיוך", "MAC", "MAC_מפתח", "סוויץ", "סיסמת_אלחוטי"], rows: [["7", "ישראלי", "02:00:5e:10:20:63", "02005E102063", "3", "secret1"], ["8", "לוי", "AA:BB:CC:DD:EE:08", "AABBCCDDEE08", "1", ""]] },
  "ציוד_מאחורי": { headers: ["מפתח", "MAC_של_הציוד", "MAC", "שם"], rows: [["a", "02:00:5E:10:20:63", "11:22:33:44:55:66", "טלוויזיה"], ["b", "AA:BB:CC:DD:EE:08", "11:22:33:44:55:77", "מחשב"]] },
  "ציוד_תחקור": { headers: ["MAC", "דגם"], rows: [["02-00-5E-10-20-63", "DIR-842"]] },
  "סוויצים": { headers: ["סוויץ", "שם"], rows: [["3", "מזרח"]] },
  // the imported sheets: a bare "מזהה" is their own counter - never a relation; and they are left out altogether
  "מקור_members": { headers: ["מזהה", "שם", "Mac"], rows: [["1", "ישראלי דנה", "02:00:5e:10:20:63"], ["7", "מישהו אחר", ""]] },
  "מקור_hot": { headers: ["מזהה", "שם פרטי"], rows: [["1", "זר"], ["7", "זר2"]] }
};
const r = relatedOf(tables, { name: "דנה ישראלי", phone: "" });   // the words in the other order
assert.ok(r.found); assert.strictEqual(r.table, "תושבים");
assert.deepStrictEqual(r.open, { table: "תושבים", key: "מזהה_תושב", value: "1" });
assert.ok(r.fields.find(f => f.h === "תעודת_זהות").s);            // the ID number: hidden until asked for
assert.ok(!r.fields.some(f => f.h === "הערות"));                   // empty fields are not shown
const by = Object.fromEntries(r.sections.map(s => [s.table + (s.same ? "*" : ""), s]));
assert.strictEqual(by["מנויים"].rows.length, 2);                    // this resident's subscriptions only
assert.ok(!by["מנויים"].rows[0].some(f => f.h === "מזהה_תושב"));   // the key itself is not repeated
assert.strictEqual(by["נקודות_רשת"].rows.length, 1);
assert.ok(by["נקודות_רשת"].rows[0].find(f => f.h === "סיסמת_אלחוטי").s);
assert.deepStrictEqual(by["תושבים*"].rows, [[{ h: "שם_מלא", v: "ישראלי גיל" }]]);   // who else sits on the same network point: the name only
assert.strictEqual(by["ציוד_מאחורי"].rows.length, 1); assert.strictEqual(by["ציוד_מאחורי"].by, "MAC");   // behind the client's router only
assert.strictEqual(by["ציוד_תחקור"].rows.length, 1);                // the same MAC written with other separators
assert.ok(!by["סוויצים"] && !by["מקור_members"] && !by["מקור_hot"]);
assert.deepStrictEqual(r.macs, ["02:00:5E:10:20:63"]);
// found by the phone when the name is written differently
assert.strictEqual(relatedOf(tables, { name: "דנה י.", phone: "+972 50-0000101" }).open.value, "1");
// nobody / nothing to look for
assert.strictEqual(relatedOf(tables, { name: "אין כזה", phone: "050-0000000" }).found, false);
assert.strictEqual(relatedOf(tables, { name: "", phone: "" }).found, false);
assert.strictEqual(relatedOf({}, { name: "x" }).found, false);
console.log("access-related OK");
