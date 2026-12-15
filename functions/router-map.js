// 🗺️ The router map : a drawn sheet, not a table. Every cell holding a MAC address opens a frame:
// the cell under it holds the area (neighbourhood / building), and the rows under that hold name | apartment number,
// until an empty row. Result: one record per MAC - which apartments / residents share that router.
const fs = require("fs");

const MAC_RE = /^\s*([0-9a-f]{2}[:\-.]){5}[0-9a-f]{2}\s*$/i;
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macFmt = k => (k.match(/.{2}/g) || []).join(":");
const txt = v => (v == null ? "" : String(v).replace(/\r/g, "").trim());

/** Apartment numbers as a short range: [5,6,7,8] -> "5–8", [9,11,12] -> "9, 11–12". */
function aptRange(nums) {
  const n = [...new Set(nums.map(Number).filter(x => Number.isFinite(x)))].sort((a, b) => a - b);
  const out = [];
  for (let i = 0; i < n.length; i++) {
    let j = i; while (j + 1 < n.length && n[j + 1] === n[j] + 1) j++;
    out.push(i === j ? String(n[i]) : `${n[i]}–${n[j]}`); i = j;
  }
  const other = nums.filter(x => !Number.isFinite(Number(x)) && txt(x)).map(txt);
  return out.concat(other).join(", ");
}

/** Reads the map file: [{ mac, key, area, cell, units: [{ apt, name }] }] */
function readRouterMap(file) {
  const XLSX = require("xlsx");
  const wb = XLSX.read(fs.readFileSync(file), { type: "buffer" });
  const out = [], seen = new Set();
  for (const sn of wb.SheetNames) {
    const ws = wb.Sheets[sn];
    const g = XLSX.utils.sheet_to_json(ws, { header: 1, raw: true, defval: null, blankrows: true });
    const range = XLSX.utils.decode_range(ws["!ref"] || "A1");
    const at = (r, c) => { const row = g[r - range.s.r]; return row ? row[c - range.s.c] : null; };   // absolute row / column
    for (let r = range.s.r; r <= range.e.r; r++) {
      for (let c = range.s.c; c <= range.e.c; c++) {
        const v = at(r, c);
        if (typeof v !== "string" || !MAC_RE.test(v)) continue;
        const key = macKey(v);
        const area = txt(at(r + 1, c));
        const units = [];
        for (let rr = r + 2; rr <= range.e.r + 1; rr++) {
          const name = at(rr, c), apt = at(rr, c + 1);
          if (txt(name) === "" && txt(apt) === "") break;          // an empty row closes the frame
          if (typeof name === "string" && MAC_RE.test(name)) break; // the next frame starts right away
          units.push({ apt: txt(apt), name: txt(name) });
        }
        if (seen.has(key)) continue;   // the same MAC twice: the first frame wins
        seen.add(key);
        out.push({ mac: macFmt(key), key, area, cell: `${sn}!${XLSX.utils.encode_cell({ r, c })}`, units });
      }
    }
  }
  return out;
}

module.exports = { readRouterMap, aptRange, macKey };
