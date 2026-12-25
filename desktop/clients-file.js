// Reads the client list file (Excel / CSV / Access) into { headers, rows } with every value as text.
const fs = require("fs");
const path = require("path");

const cell = v => {
  if (v == null) return "";
  if (v instanceof Date) return isNaN(v) ? "" : `${String(v.getDate()).padStart(2, "0")}/${String(v.getMonth() + 1).padStart(2, "0")}/${v.getFullYear()}`;
  if (typeof v === "number") return Number.isInteger(v) ? String(v) : String(v);
  if (typeof v === "boolean") return v ? "כן" : "לא";
  if (Buffer.isBuffer(v)) return "";
  return String(v).replace(/\r/g, "").trim();
};

async function accessTables(file) {
  const { default: MDBReader } = await import("mdb-reader");
  return new MDBReader(fs.readFileSync(file)).getTableNames();
}
// 🔎 1.9.26: a saved query of the Access file can be chosen like a table - it is listed with this mark before its name
const QUERY = "\uD83D\uDD0E ";
/** tables, then the saved queries (marked); the queries need the Access engine - without it only the tables are listed */
async function accessSources(file) {
  const tables = await accessTables(file);
  let qs = [];
  try { qs = await require("./access-write").accessQueries(file); } catch (e) { qs = []; }
  return tables.concat(qs.filter(q => !tables.includes(q)).map(q => QUERY + q));
}

/** Reads the file: { headers: [...], rows: [[...]] } (values as text). */
async function readClients(file, table) {
  const ext = path.extname(file).toLowerCase();
  if ((ext === ".accdb" || ext === ".mdb") && String(table || "").startsWith(QUERY)) {
    const d = await require("./access-write").readQuery(file, String(table).slice(QUERY.length));
    return { headers: d.headers, rows: d.rows, table };
  }
  if (ext === ".accdb" || ext === ".mdb") {
    const { default: MDBReader } = await import("mdb-reader");
    const r = new MDBReader(fs.readFileSync(file));
    const names = r.getTableNames();
    const t = r.getTable(table && names.includes(table) ? table : names[0]);
    const headers = t.getColumnNames();
    const rows = t.getData().map(o => headers.map(h => cell(o[h])));
    return { headers, rows, table: t.name };
  }
  const XLSX = require("xlsx");
  const wb = XLSX.read(fs.readFileSync(file), { type: "buffer", cellDates: true });
  const ws = wb.Sheets[table && wb.SheetNames.includes(table) ? table : wb.SheetNames[0]];
  const all = XLSX.utils.sheet_to_json(ws, { header: 1, raw: true, defval: "" });
  const start = all.findIndex(r => r.some(v => String(v).trim()));   // the first non-empty row holds the headers
  if (start < 0) return { headers: [], rows: [] };
  const headers = all[start].map(v => String(v).trim());
  const rows = all.slice(start + 1).filter(r => r.some(v => String(v).trim())).map(r => headers.map((h, i) => cell(r[i])));
  return { headers, rows, table: table || wb.SheetNames[0] };
}

module.exports = { readClients, accessTables, accessSources, QUERY, cell };
