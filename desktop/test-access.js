// Test of access-write.js on the Windows build machine: creates an empty .accdb (ADOX), builds the table, updates it.
// Skipped (warning only) when the machine has no Access engine (ACE).
const fs = require("fs"), os = require("os"), path = require("path");
const { execFileSync } = require("child_process");
const { writeAccessTable } = require("./access-write");

const file = path.join(os.tmpdir(), "onit-test-" + Date.now() + ".accdb");
function create() {
  const ps = `$c = New-Object -ComObject ADOX.Catalog; foreach ($p in @("Microsoft.ACE.OLEDB.16.0","Microsoft.ACE.OLEDB.12.0")) { try { [void]$c.Create("Provider=$p;Data Source=${file}"); Write-Output "OK"; exit 0 } catch { } }; Write-Output "NOPROV"`;
  for (const exe of [path.join(process.env.WINDIR, "System32", "WindowsPowerShell", "v1.0", "powershell.exe"), path.join(process.env.WINDIR, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe")]) {
    try { if (String(execFileSync(exe, ["-NoProfile", "-Command", ps])).includes("OK")) return true; } catch (e) { }
  }
  return false;
}
const COLS = [["MAC", "TEXT(17)"], ["IP", "TEXT(100)"], ["שם_ברשת", "TEXT(255)"], ["איפה_נראה", "LONGTEXT"], ["נראה_לאחרונה", "DATETIME"], ["מזוהה", "YESNO"], ["בדוח_האחרון", "YESNO"]]
  .map(([n, t]) => ({ n, t }));
const fail = m => { console.error("::error::access-write: " + m); process.exit(1); };
(async () => {
  if (!create()) { console.log("::warning::no Access engine on this machine - access-write not tested"); return; }
  const spec = rows => ({ file, table: "MAC_לא_מזוהים", key: "MAC", flag: "בדוח_האחרון", mode: "update", cols: COLS, rows });
  let r = await writeAccessTable(spec([["AA:BB:CC:00:00:01", "10.0.0.5", "router", "pc1 | sw port 3", "2026-12-13T21:00:00", false, true],
    ["AA:BB:CC:00:00:02", "", "", "", "", true, true]]));
  console.log("first:", JSON.stringify(r));
  if (!r.ok || !r.created || r.inserted !== 2) fail("first write " + JSON.stringify(r));
  // the same check the app makes after writing: the table is seen when the file is read again (mdb-reader)
  const { default: MDBReader } = await import("mdb-reader");
  const names = new MDBReader(fs.readFileSync(file)).getTableNames();
  console.log("tables:", names.join(", "));
  if (!names.includes("MAC_לא_מזוהים")) fail("table not seen by mdb-reader: " + names.join(", "));
  r = await writeAccessTable(spec([["AA:BB:CC:00:00:02", "10.0.0.9", "pc", "", "", true, true], ["AA:BB:CC:00:00:03", "", "", "", "", false, true]]));
  console.log("second:", JSON.stringify(r));
  if (!r.ok || r.created || r.inserted !== 1 || r.updated !== 1) fail("second write " + JSON.stringify(r));
  r = await writeAccessTable({ ...spec([["AA:BB:CC:00:00:04", "", "", "", "", false, true]]), mode: "replace", cols: COLS.concat([{ n: "עודכן", t: "DATETIME" }]) });
  console.log("replace + new column:", JSON.stringify(r));
  if (!r.ok || r.inserted !== 1) fail("replace " + JSON.stringify(r));
  // 🔗 1.9.20: the device files - a parent table and the devices behind each one, related by the parent's MAC
  const P = [["MAC", "TEXT(17)"], ["שם", "TEXT(255)"]].map(([n, t]) => ({ n, t }));
  const C = [["מפתח", "TEXT(40)"], ["MAC_של_הציוד", "TEXT(17)"], ["MAC", "TEXT(17)"], ["מחובר", "YESNO"]].map(([n, t]) => ({ n, t }));
  r = await writeAccessTable({ file, table: "ציוד_תחקור", key: "MAC", mode: "update", cols: P, rows: [["AA:BB:CC:00:00:01", "router"], ["AA:BB:CC:00:00:02", "switch"]] });
  if (!r.ok || r.inserted !== 2) fail("parent table " + JSON.stringify(r));
  const child = rows => ({ file, table: "ציוד_מאחורי", key: "מפתח", flag: "מחובר", mode: "update", cols: C, rows, link: { table: "ציוד_תחקור", col: "MAC_של_הציוד", key: "MAC" } });
  r = await writeAccessTable(child([["AABBCC000001|AABBCC000007", "AA:BB:CC:00:00:01", "AA:BB:CC:00:00:07", true], ["AABBCC000002|AABBCC000007", "AA:BB:CC:00:00:02", "AA:BB:CC:00:00:07", true]]));
  console.log("child + link:", JSON.stringify(r));
  if (!r.ok || r.inserted !== 2 || r.link !== "made") fail("child table / link " + JSON.stringify(r));
  r = await writeAccessTable(child([["AABBCC000001|AABBCC000008", "AA:BB:CC:00:00:01", "AA:BB:CC:00:00:08", true]]));
  console.log("child again:", JSON.stringify(r));
  if (!r.ok || r.inserted !== 1 || r.link !== "exists") fail("the link is made once " + JSON.stringify(r));
  // the parent is written again after the link exists (its rows are updated, not replaced)
  r = await writeAccessTable({ file, table: "ציוד_תחקור", key: "MAC", mode: "update", cols: P, rows: [["AA:BB:CC:00:00:01", "router 2"]] });
  if (!r.ok || r.updated !== 1) fail("parent update with a link " + JSON.stringify(r));
  console.log("access-write OK");
})();
