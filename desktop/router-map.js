// 🗺️ The router map : a drawn sheet, not a table. Every cell holding a MAC address opens a frame:
// the cell under it holds the area (neighbourhood / building), and the rows under that hold name | apartment number,
// until an empty row. Result: one record per MAC - which apartments / residents share that router.
// A sheet that is a plain table (a header row, then a row per device with a MAC column - e.g. "horizen" / "הורייזן")
// is read as a table: one record per row, with all its columns (owner, house, switch / port, extension, Wi-Fi...).
const fs = require("fs");

const MAC_RE = /^\s*([0-9a-f]{2}[:\-.]){5}[0-9a-f]{2}\s*$/i;
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macFmt = k => (k.match(/.{2}/g) || []).join(":");
const txt = v => (v == null ? "" : String(v).replace(/\r/g, "").trim());
// table sheets: the MAC column (by its header or its contents), the owner / house columns, secret columns kept out of the owner
const MAC_ANY = /^(?:[0-9a-f]{2}[:\-. ]?){5}[0-9a-f]{2}$/i;
const MACNAME_RE = /\bmac\b|^מק$|מק אדרס|כתובת מק|mac address/i;
const OWNER_RE = /שיוך|בעלים|דייר|שם|owner|name/i;
const SECRET_RE = /סיסמ|password|pass\b|pwd|(?<!נ)קוד/i;   // "קוד" (a code), not the "קוד" inside נקודה / נקודות
const HOUSE_RE = /^בית$|מס.? ?בית|house/i;
const macsIn = v => txt(v).split(/[\s,;/]+/).filter(x => MAC_ANY.test(x));
const cellTxt = v => { const t = txt(v); return /^-?\d+\.0+$/.test(t) ? t.split(".")[0] : t; };

/** A plain table in the sheet (rows of cells, from 0): { head, headers, macCol } or null - a drawn map gives null. */
function tableOf(g) {
  const nonEmpty = [];
  for (let r = 0; r < g.length && nonEmpty.length < 10; r++) if ((g[r] || []).some(v => txt(v) !== "")) nonEmpty.push(r);
  for (const hr of nonEmpty) {
    const headers = (g[hr] || []).map(cellTxt);
    if (headers.filter(Boolean).length < 2 || headers.some(h => macsIn(h).length)) continue;   // a header row holds no MAC
    const rows = g.slice(hr + 1, hr + 501);
    for (let c = 0; c < headers.length; c++) {
      let filled = 0, macs = 0;
      for (const row of rows) { const v = txt((row || [])[c]); if (!v) continue; filled++; if (macsIn(v).length) macs++; }
      if (macs && (MACNAME_RE.test(headers[c]) || (filled >= 3 && macs * 3 >= filled * 2))) return { head: hr, headers, macCol: c };
    }
  }
  return null;
}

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
    const t = tableOf(g);
    if (t) {   // 📋 a table sheet: a record per row, with all its columns
      const oc = t.headers.findIndex(h => OWNER_RE.test(h) && !SECRET_RE.test(h));
      const hc = t.headers.findIndex(h => HOUSE_RE.test(h.trim()));
      for (let i = t.head + 1; i < g.length; i++) {
        const row = g[i] || [];
        for (const one of macsIn(row[t.macCol])) {
          const key = macKey(one);
          if (key.length !== 12 || seen.has(key)) continue;
          seen.add(key);
          const f = t.headers.map((h, c) => ({ h, v: cellTxt(row[c]) })).filter(x => x.h && x.v);
          out.push({ mac: macFmt(key), key, area: "", house: hc >= 0 ? cellTxt(row[hc]) : "",
            owner: oc >= 0 ? cellTxt(row[oc]) : "", f, table: true, cell: `${sn}!${XLSX.utils.encode_cell({ r: i + range.s.r, c: t.macCol + range.s.c })}`, units: [] });
        }
      }
      continue;
    }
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
