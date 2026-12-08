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

/** Reads the file: { headers: [...], rows: [[...]] } (values as text). */
async function readClients(file, table) {
  const ext = path.extname(file).toLowerCase();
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

module.exports = { readClients, accessTables, cell };
