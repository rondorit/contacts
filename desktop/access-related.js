// 👤 Everything the Access file holds about one client (1.9.29) - for the client's panel in On IT for Windows.
// The client is found by name (any order of the words) or by phone in the table that describes people; from that row the
// file's own relations are followed: a table that has a key column of the same name (מזהה_תושב, מזהה_נקודה...) with the
// same value, and then every table that mentions one of the client's MAC addresses (the router's equipment, what is behind it).
// Read on this PC only, when a card is opened - nothing of it is uploaded.
const fs = require("fs");

const txt = v => (v == null ? "" : String(v).replace(/\r/g, "").trim());
const cellTxt = v => { const t = txt(v); return /^-?\d+\.0+$/.test(t) ? t.split(".")[0] : t; };
const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const MAC_ANY = /^(?:[0-9a-f]{2}[:\-. ]?){5}[0-9a-f]{2}$/i;
const nameKey = s => txt(s).toLowerCase().replace(/["'`׳״.,()\-_/\\]+/g, " ").split(/\s+/).filter(Boolean).sort().join(" ");
const phoneKey = s => { const d = txt(s).replace(/\D/g, "").replace(/^972/, "0"); return d.length >= 9 ? d.slice(-9) : ""; };
// a key that names what it points at ("מזהה_תושב", "MAC_מפתח", "client_id") - a bare "מזהה" / "id" is each table's own counter
const LINK_KEY = /^מזהה_.+|.+_מפתח$|.+_id$/i;
const FULLNAME_RE = /^שם[_ ]מלא$|^full[_ ]?name$/i;
const NAME_RE = /^שם$|^name$|^שם[_ ]לקוח$|^לקוח$/i;
const PHONE_RE = /סלולא|טלפון|נייד|phone|mobile|^tel/i;
const MACCOL_RE = /mac/i;
const SECRET_RE = /סיסמ|password|pass\b|pwd|(?<!נ)קוד|זהות|^ת\.?ז\.?$/i;   // shown hidden until asked for
const RAW_RE = /^מקור[_ ]|^~|^MSys/i;   // the sheets as they were imported: the same facts again

const fieldsOf = (t, r) => t.headers.map((h, i) => ({ h: txt(h), v: cellTxt(r[i]), ...(SECRET_RE.test(txt(h)) ? { s: true } : {}) })).filter(x => x.v && x.v !== "0");

/**
 * tables: { name: { headers, rows } }, who: { name, phone }
 * -> { found, table, fields, open: { table, key, value } | null, macs: [..], sections: [{ table, by, rows: [[{h,v,s?}]], more }] }
 */
function relatedOf(tables, who) {
  const names = Object.keys(tables || {}).filter(n => !RAW_RE.test(n));
  const wn = nameKey(who && who.name), wp = phoneKey(who && who.phone);
  if (!wn && !wp) return { found: false, sections: [], macs: [] };
  // the people table: the one whose row matches and that carries the most relation keys
  let start = null;
  for (const n of names) {
    const t = tables[n];
    const full = t.headers.findIndex(h => FULLNAME_RE.test(txt(h))), nc = full >= 0 ? full : t.headers.findIndex(h => NAME_RE.test(txt(h)));
    if (nc < 0) continue;
    const pcs = t.headers.map((h, i) => (PHONE_RE.test(txt(h)) ? i : -1)).filter(i => i >= 0);
    const keys = t.headers.map((h, i) => (LINK_KEY.test(txt(h)) ? i : -1)).filter(i => i >= 0);
    if (!keys.length) continue;
    let row = wn ? t.rows.find(r => nameKey(r[nc]) === wn) : null, how = "name";
    if (!row && wp) { row = t.rows.find(r => pcs.some(i => phoneKey(r[i]) === wp)); how = "phone"; }
    if (!row) continue;
    const score = keys.length * 2 + (how === "name" ? 1 : 0);
    if (!start || score > start.score) start = { n, t, row, keys, score };
  }
  if (!start) return { found: false, sections: [], macs: [] };
  const used = new Set([start.n]), sections = [], macs = new Set();
  const addMacs = (t, r) => t.headers.forEach((h, i) => { if (MACCOL_RE.test(txt(h))) txt(r[i]).split(/[\s,;/]+/).forEach(x => { if (MAC_ANY.test(x)) macs.add(macKey(x)); }); });
  addMacs(start.t, start.row);
  const cap = 40;
  // 1. the same key column, the same value
  for (const kc of start.keys) {
    const kh = txt(start.t.headers[kc]), kv = cellTxt(start.row[kc]);
    if (!kv) continue;
    for (const n of names) {
      const t = tables[n], c = t.headers.findIndex(h => txt(h) === kh);
      if (c < 0) continue;
      if (n === start.n) {   // others of the same table on the same key (the neighbours on one router): their names only
        const nc = t.headers.findIndex(h => FULLNAME_RE.test(txt(h)) || NAME_RE.test(txt(h)));
        const same = t.rows.filter(r => r !== start.row && cellTxt(r[c]) === kv);
        if (nc >= 0 && same.length && t.rows.filter(r => cellTxt(r[c])).length > same.length + 1)
          sections.push({ table: n, by: kh, same: true, rows: same.slice(0, cap).map(r => [{ h: txt(t.headers[nc]), v: cellTxt(r[nc]) }]), more: Math.max(0, same.length - cap) });
        continue;
      }
      if (used.has(n)) continue;
      const rows = t.rows.filter(r => cellTxt(r[c]) === kv);
      if (!rows.length) continue;
      used.add(n); rows.forEach(r => addMacs(t, r));
      sections.push({ table: n, by: kh, rows: rows.slice(0, cap).map(r => fieldsOf(t, r).filter(x => x.h !== kh)), more: Math.max(0, rows.length - cap) });
    }
  }
  // 2. every other table that mentions one of the client's MAC addresses
  if (macs.size) for (const n of names) {
    if (used.has(n)) continue;
    const t = tables[n], mcs = t.headers.map((h, i) => (MACCOL_RE.test(txt(h)) ? i : -1)).filter(i => i >= 0);
    if (!mcs.length) continue;
    const rows = t.rows.filter(r => mcs.some(i => { const k = macKey(r[i]); return k.length === 12 && macs.has(k); }));
    if (!rows.length) continue;
    used.add(n);
    sections.push({ table: n, by: "MAC", rows: rows.slice(0, cap).map(r => fieldsOf(t, r)), more: Math.max(0, rows.length - cap) });
  }
  const idc = start.keys.find(i => /^\d+$/.test(cellTxt(start.row[i])));
  return { found: true, table: start.n, fields: fieldsOf(start.t, start.row),
    open: idc !== undefined ? { table: start.n, key: txt(start.t.headers[idc]), value: cellTxt(start.row[idc]) } : null,
    macs: [...macs].map(k => k.match(/.{2}/g).join(":")), sections };
}

let cache = { file: "", at: 0, tables: null };
async function readTables(file) {
  const at = fs.statSync(file).mtimeMs;
  if (cache.file === file && cache.at === at && cache.tables) return cache.tables;
  const { default: MDBReader } = await import("mdb-reader");
  const { cell } = require("./clients-file");
  const r = new MDBReader(fs.readFileSync(file)), tables = {};
  for (const n of r.getTableNames()) { const t = r.getTable(n), headers = t.getColumnNames(); tables[n] = { headers, rows: t.getData().map(o => headers.map(h => cell(o[h]))) }; }
  cache = { file, at, tables };
  return tables;
}
/** Reads the Access file (kept until the file changes) and returns what it holds about that client. */
async function readRelated(file, who) { return relatedOf(await readTables(file), who); }

module.exports = { relatedOf, readRelated, nameKey };
