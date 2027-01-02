// 🗺️ the router map out of an Access file: network points (MAC + key) joined to the residents that point at them.
const assert = require("assert");
const { accessMapBlocks } = require("./access-map");

const tables = {
  "סוויצים": { headers: ["סוויץ", "שם", "כתובת_IP"], rows: [["1", "מרכזי", "10.0.0.1"]] },
  "נקודות_רשת": { headers: ["מזהה_נקודה", "שיוך", "בית", "MAC", "סיסמת_שלוחה"], rows: [
    ["1", "בניין 1-4", "", "02:00:5e:10:20:63", "x"],
    ["2", "כהן משה", "12", "AA-BB-CC-DD-EE-01", "y"],
    ["3", "מחסן", "", "AA:BB:CC:DD:EE:02", ""],          // no resident: not in the map (the network table shows it)
    ["4", "בלי MAC", "", "", ""],
    ["5", "כפול", "", "02:00:5E:10:20:63", ""] ] },      // the same MAC again: the first point wins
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
assert.strictEqual(a.mac, "02:00:5E:10:20:63"); assert.strictEqual(a.key, "02005E102063");   // upper case, whatever the file holds
assert.strictEqual(a.share, "בניין 1-4"); assert.strictEqual(a.area, "בניין 1-4");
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
// 🔀 1.9.37: the switch and the port of each point, explained by the switches table (name, IP, place)
const sw = accessMapBlocks({
  "סוויצים": { headers: ["סוויץ", "שם", "כתובת_IP", "מיקום", "הערות"], rows: [["A", "מתג נעורים", "10.0.0.2", "ארון 3", "x"], ["B", "מתג מרכז", "", "", ""]] },
  "נקודות_רשת": { headers: ["מזהה_נקודה", "שיוך", "MAC", "סוויץ", "פורט", "סיסמת_אלחוטי"], rows: [
    ["1", "נעורים 5-8", "AA:BB:CC:DD:EE:01", "A", "12.0", "sod"], ["2", "נעורים 9-12", "AA:BB:CC:DD:EE:02", "Z", "3", ""], ["3", "בלי מתג", "AA:BB:CC:DD:EE:03", "", "", ""]] },
  "תושבים": { headers: ["שם_מלא", "דירה", "מזהה_נקודה"], rows: [["א א", "5", "1"], ["ב ב", "9", "2"], ["ג ג", "1", "3"]] }
});
assert.strictEqual(sw.switches, "סוויצים");
assert.deepStrictEqual([sw.blocks[0].sw, sw.blocks[0].swName, sw.blocks[0].swIp, sw.blocks[0].swPlace, sw.blocks[0].port], ["A", "מתג נעורים", "10.0.0.2", "ארון 3", "12"]);
assert.deepStrictEqual([sw.blocks[1].sw, sw.blocks[1].swName, sw.blocks[1].port], ["Z", "", "3"]);   // a switch the table does not list: its code only
assert.strictEqual(sw.blocks[2].sw, undefined);                                                        // no switch written: no switch fields
assert.ok(!JSON.stringify(sw.blocks).includes("sod"));
assert.strictEqual(a.sw, undefined); assert.strictEqual(m.switches, "");                               // a file whose points name no switch: as before
console.log("access-map OK");
