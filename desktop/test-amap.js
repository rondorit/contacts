// 🗺️ the router map out of an Access file: network points (MAC + key) joined to the residents that point at them.
const assert = require("assert");
const { accessMapBlocks } = require("./access-map");

const tables = {
  "סוויצים": { headers: ["סוויץ", "שם", "כתובת_IP"], rows: [["1", "מרכזי", "10.0.0.1"]] },
  "נקודות_רשת": { headers: ["מזהה_נקודה", "שיוך", "בית", "MAC", "סיסמת_שלוחה"], rows: [
    ["1", "קוביות 18-21", "", "bc:0f:9a:dd:39:63", "x"],
    ["2", "כהן משה", "12", "AA-BB-CC-DD-EE-01", "y"],
    ["3", "מחסן", "", "AA:BB:CC:DD:EE:02", ""],          // no resident: not in the map (the network table shows it)
    ["4", "בלי MAC", "", "", ""],
    ["5", "כפול", "", "BC:0F:9A:DD:39:63", ""] ] },      // the same MAC again: the first point wins
  "תושבים": { headers: ["מזהה_תושב", "שם_מלא", "שם_פרטי", "דירה", "מזהה_נקודה"], rows: [
    ["10", "דנה לוי", "דנה", "20", "1"], ["11", "אבי רון", "אבי", "18", "1"], ["12", "גל שחר", "גל", "", "1"],
    ["13", "משה כהן", "משה", "", "2"], ["14", "בלי נקודה", "x", "", ""], ["15", "רות דור", "רות", "3", "5"], ["16", "יעל נוי", "יעל", "1", "4"] ] },
  // another table with a MAC and a key, with no residents pointing at it: not chosen
  "ציוד": { headers: ["מפתח", "MAC", "שם"], rows: [["k1", "11:22:33:44:55:66", "מדפסת"]] }
};
const m = accessMapBlocks(tables);
assert.strictEqual(m.error, undefined);
assert.strictEqual(m.points, "נקודות_רשת"); assert.strictEqual(m.people, "תושבים"); assert.strictEqual(m.key, "מזהה_נקודה");
assert.strictEqual(m.blocks.length, 2);
const [a, b] = m.blocks;
assert.strictEqual(a.mac, "BC:0F:9A:DD:39:63"); assert.strictEqual(a.key, "BC0F9ADD3963");   // upper case, whatever the file holds
assert.strictEqual(a.share, "קוביות 18-21"); assert.strictEqual(a.area, "קוביות 18-21");
assert.deepStrictEqual(a.units, [{ apt: "18", name: "אבי רון" }, { apt: "20", name: "דנה לוי" }, { apt: "", name: "גל שחר" }]);   // by apartment, the full name
assert.strictEqual(a.cell, "נקודות_רשת · מזהה_נקודה 1");
assert.strictEqual(b.mac, "AA:BB:CC:DD:EE:01"); assert.strictEqual(b.share, "");   // one resident: a private point, no shared name
assert.deepStrictEqual(b.units, [{ apt: "", name: "משה כהן" }]);
assert.ok(!JSON.stringify(m.blocks).includes("סיסמ"));   // no column of the point travels with the map (passwords stay in the network table)
// a file without the two tables: a clear error, not an empty map
assert.ok(accessMapBlocks({ "לקוחות": { headers: ["שם", "טלפון"], rows: [["א", "1"]] } }).error);
assert.ok(accessMapBlocks({}).error);
// a key that is not unique in the points table does not link
assert.ok(accessMapBlocks({ P: { headers: ["id", "MAC"], rows: [["1", "AA:BB:CC:DD:EE:01"], ["1", "AA:BB:CC:DD:EE:02"]] }, R: { headers: ["id", "שם"], rows: [["1", "א"]] } }).error);
// one resident so far on a shared point: the point's name is kept
const one = accessMapBlocks({ "נקודות": { headers: ["מזהה", "שיוך", "MAC"], rows: [["7", "נעורים 1-4", "AA:BB:CC:DD:EE:07"]] }, "דיירים": { headers: ["שם", "מזהה"], rows: [["טל אור", "7"]] } });
assert.strictEqual(one.blocks[0].share, "נעורים 1-4");
console.log("access-map OK");
