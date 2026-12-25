// Test of access-write.js on the Windows build machine: creates an empty .accdb (ADOX), builds the table, updates it.
// Skipped (warning only) when the machine has no Access engine (ACE).
const fs = require("fs"), os = require("os"), path = require("path");
const { execFileSync } = require("child_process");
const { writeAccessTable, relateTables } = require("./access-write");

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
  // 🔗 1.9.21: the user's own table (the network table "הורייזן": not every MAC is in both) related to ours, with a query of the matches
  const H = [["מזהה", "TEXT(20)"], ["MAC", "TEXT(17)"], ["בעלים", "TEXT(255)"]].map(([n, t]) => ({ n, t }));
  r = await writeAccessTable({ file, table: "הורייזן", key: "מזהה", mode: "update", cols: H, rows: [["1", "AA:BB:CC:00:00:01", "דנה"], ["2", "AA:BB:CC:00:00:07", "יוסי"], ["3", "AA:BB:CC:00:00:99", "לא בניטור"]] });
  if (!r.ok || r.inserted !== 3) fail("the user's table " + JSON.stringify(r));
  const relSpec = { file, parent: { table: "הורייזן", col: "MAC" }, tables: [{ table: "ציוד_תחקור", col: "MAC", query: "התאמות_ציוד_הורייזן" }, { table: "ציוד_מאחורי", col: "MAC", query: "התאמות_מאחורי_הורייזן" }] };
  r = await relateTables(relSpec);
  console.log("relate:", JSON.stringify(r));
  if (!r.ok || r.made !== 2 || r.queries !== 2 || r.warn) fail("relate " + JSON.stringify(r));
  r = await relateTables(relSpec);
  console.log("relate again:", JSON.stringify(r));
  if (!r.ok || r.made !== 0 || r.had !== 2 || r.queries !== 2 || r.warn) fail("relating twice " + JSON.stringify(r));
  // no integrity is enforced: a device that is not in the user's table is still written, and the user's table is untouched
  r = await writeAccessTable({ file, table: "ציוד_תחקור", key: "MAC", mode: "update", cols: P, rows: [["AA:BB:CC:00:00:55", "not in the network table"]] });
  if (!r.ok || r.inserted !== 1) fail("a device outside the user's table after relating " + JSON.stringify(r));
  const db2 = new MDBReader(fs.readFileSync(file));
  if (db2.getTable("הורייזן").getData().length !== 3) fail("the user's table changed");
  // the saved query gives the matching rows (ציוד_תחקור: only ...01 is in both)
  const qps = "$c = New-Object System.Data.OleDb.OleDbConnection('Provider=Microsoft.ACE.OLEDB.12.0;Data Source=" + file + "'); $c.Open(); $m = $c.CreateCommand(); $m.CommandText = 'SELECT COUNT(*) FROM [התאמות_ציוד_הורייזן]'; Write-Output ('N=' + $m.ExecuteScalar()); $c.Close()";
  let qn = "";
  for (const exe of [path.join(process.env.WINDIR, "System32", "WindowsPowerShell", "v1.0", "powershell.exe"), path.join(process.env.WINDIR, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe")]) {
    try { qn = String(execFileSync(exe, ["-NoProfile", "-Command", "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8; " + qps])); if (/N=\d/.test(qn)) break; } catch (e) { qn = String(e.message || e).slice(0, 300); }
  }
  console.log("matches query:", qn.trim());
  if (!/N=1\b/.test(qn)) fail("the matches query " + qn);
  // 🔑 1.9.22: the MAC typed in other ways in the user's table (small letters, dashes, no separators, a space, a note beside it):
  // a clean-MAC column is added to it and the tables are related by that column - every one of them matches
  const P2 = P.concat([{ n: "MAC_מפתח", t: "TEXT(12)" }]);
  r = await writeAccessTable({ file, table: "ציוד_תחקור", key: "MAC", mode: "update", cols: P2,
    rows: [["AA:BB:CC:00:00:01", "router", "AABBCC000001"], ["AA:BB:CC:00:00:02", "switch", "AABBCC000002"], ["AA:BB:CC:00:00:55", "x", "AABBCC000055"]] });
  if (!r.ok) fail("our table with the key column " + JSON.stringify(r));
  r = await writeAccessTable({ file, table: "הורייזן", key: "מזהה", mode: "update", cols: H,
    rows: [["1", "aa-bb-cc-00-00-01", "דנה"], ["2", " aabbcc000002 ", "יוסי"], ["3", "AA:BB:CC:00:00:99", "לא בניטור"], ["4", "MAC: aa:bb:cc:00:00:55 (חדש)", "רותי"], ["5", "", "בלי MAC"]] });
  if (!r.ok) fail("the user's table, other spellings " + JSON.stringify(r));
  const keySpec = { file, parent: { table: "הורייזן", col: "MAC", keyCol: "MAC_מפתח" }, tables: [{ table: "ציוד_תחקור", col: "MAC_מפתח", query: "התאמות_ציוד_הורייזן" }] };
  r = await relateTables(keySpec);
  console.log("relate by the key column:", JSON.stringify(r));
  if (!r.ok || r.keyed !== 4 || r.made !== 1 || r.queries !== 1 || r.warn) fail("relate by key " + JSON.stringify(r));   // the old relationship on MAC is replaced
  r = await relateTables(keySpec);
  console.log("again:", JSON.stringify(r));
  if (!r.ok || r.keyed !== 0 || r.made !== 0 || r.had !== 1 || r.warn) fail("relate by key twice " + JSON.stringify(r));
  const hz = new MDBReader(fs.readFileSync(file)).getTable("הורייזן").getData();
  const keys = hz.map(x => String(x["מזהה"]) + "=" + (x["MAC_מפתח"] || "")).sort().join(",");
  console.log("keys:", keys);
  if (keys !== "1=AABBCC000001,2=AABBCC000002,3=AABBCC000099,4=AABBCC000055,5=") fail("the key column " + keys);
  if (hz.find(x => String(x["מזהה"]) === "1")["MAC"] !== "aa-bb-cc-00-00-01") fail("the user's own MAC column changed");
  qn = "";
  for (const exe of [path.join(process.env.WINDIR, "System32", "WindowsPowerShell", "v1.0", "powershell.exe"), path.join(process.env.WINDIR, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe")]) {
    try { qn = String(execFileSync(exe, ["-NoProfile", "-Command", "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8; " + qps])); if (/N=\d/.test(qn)) break; } catch (e) { qn = String(e.message || e).slice(0, 300); }
  }
  console.log("matches by the key:", qn.trim());
  if (!/N=3\b/.test(qn)) fail("the matches query by the key " + qn);
  console.log("access-write OK");
})();
