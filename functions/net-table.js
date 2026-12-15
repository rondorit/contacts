// 📡 The network table: a plain table (header row, then a row per device) with a MAC column -
// owner, house, extension, Wi-Fi, passwords... Read from an Excel sheet / CSV (Google Drive, source "cloud").
// The records are the same shape the Windows agent (desk.js netUpload) and the phone (NetTablePhone.kt) write:
// netRecs/{MAC key} = { mac, owner, house, f: [{ h, v }], k (search text, no secret columns) }.
const MAC_RE = /^(?:[0-9A-Fa-f]{2}[:\-. ]?){5}[0-9A-Fa-f]{2}$/;
const NET_OWNER = /שיוך|בעלים|דייר|שם|owner|name/i;
const netSecret = h => /סיסמ|password|pass\b|pwd|קוד/i.test(String(h || ""));
const macK = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macF = k => (k.match(/.{2}/g) || []).join(":");
const cell = v => {
  if (v == null) return "";
  if (v instanceof Date) return isNaN(v) ? "" : `${String(v.getDate()).padStart(2, "0")}/${String(v.getMonth() + 1).padStart(2, "0")}/${v.getFullYear()}`;
  if (typeof v === "boolean") return v ? "כן" : "לא";
  return String(v).replace(/\r/g, "").trim();
};

/** The columns that hold MAC addresses: named MAC, or at least a third of the filled cells look like a MAC. */
function macColumns(headers, rows) {
  return headers.map((h, i) => i).filter(i => {
    if (/\bmac\b|^מק$|מק אדרס|כתובת מק|mac address/i.test(String(headers[i]).trim())) return true;
    let filled = 0, macs = 0;
    for (const r of rows.slice(0, 500)) { const v = String(r[i] || "").trim(); if (!v) continue; filled++; if (v.split(/[\s,;/]+/).some(x => MAC_RE.test(x))) macs++; }
    return filled >= 3 && macs * 3 >= filled;
  });
}

/** One sheet as { headers, rows } (the first non-empty row holds the headers). */
function sheetRows(XLSX, ws) {
  const all = XLSX.utils.sheet_to_json(ws, { header: 1, raw: true, defval: "" });
  const start = all.findIndex(r => r.some(v => String(v).trim()));
  if (start < 0) return { headers: [], rows: [] };
  const headers = all[start].map(v => String(v).trim());
  const rows = all.slice(start + 1).filter(r => r.some(v => String(v).trim())).map(r => headers.map((h, i) => cell(r[i])));
  return { headers, rows };
}

/** Reads an Excel / CSV buffer: the sheet asked for, or the first sheet that has a MAC column. */
function readNetTable(buf, sheet) {
  const XLSX = require("xlsx");
  const wb = XLSX.read(buf, { type: "buffer", cellDates: true });
  const sheets = wb.SheetNames;
  let name = sheet && sheets.includes(sheet) ? sheet : "", t = null;
  if (name) t = sheetRows(XLSX, wb.Sheets[name]);
  else for (const s of sheets) { const x = sheetRows(XLSX, wb.Sheets[s]); if (macColumns(x.headers, x.rows).length) { name = s; t = x; break; } }
  if (!t) { name = sheets[0] || ""; t = name ? sheetRows(XLSX, wb.Sheets[name]) : { headers: [], rows: [] }; }
  return { sheets, sheet: name, headers: t.headers, rows: t.rows };
}

/** The records: { MAC key: doc }; error when there is no MAC column. */
function netDocs(headers, rows, owner) {
  const mc = macColumns(headers, rows)[0];
  if (mc == null) return { error: "no_mac" };
  let oc = headers.indexOf(owner); if (oc < 0) oc = headers.findIndex(h => NET_OWNER.test(h) && !netSecret(h));
  const hc = headers.findIndex(h => /^בית$|מס.? ?בית|house/i.test(String(h).trim()));
  const docs = {};
  for (const r of rows) {
    for (const one of String(r[mc] || "").split(/[\s,;/]+/)) {
      const k = macK(one); if (k.length !== 12) continue;
      const f = headers.map((h, i) => ({ h, v: String(r[i] || "").trim() })).filter(x => x.v && x.h);
      const ow = oc >= 0 ? String(r[oc] || "").trim() : "", house = hc >= 0 ? String(r[hc] || "").trim() : "";
      docs[k] = { mac: macF(k), owner: ow, house, f, k: [ow, house, macF(k), k].concat(f.filter(x => !netSecret(x.h)).map(x => x.v)).join(" ").toLowerCase() };
    }
  }
  return { docs, owner: oc >= 0 ? headers[oc] : "" };
}

module.exports = { readNetTable, netDocs, macColumns, NET_OWNER, netSecret };
