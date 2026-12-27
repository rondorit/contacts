// 💾 Writes a table into an Access file (.accdb / .mdb) on this PC: builds the table when it is missing, adds missing
// columns, and updates rows by the key column (or clears them first - "replace"). Columns the user added himself in
// Access (notes, owner...) are left alone. Uses the Access engine installed with Office / Access (ACE OLEDB) through
// PowerShell - 64-bit first, then 32-bit (Office 32-bit installs only the 32-bit engine).
const fs = require("fs");
const os = require("os");
const path = require("path");
const { execFile } = require("child_process");

const PS = String.raw`
param([string]$DataFile)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$d = Get-Content -Raw -Encoding UTF8 -LiteralPath $DataFile | ConvertFrom-Json
$c = $null; $last = ""
foreach ($p in @("Microsoft.ACE.OLEDB.16.0", "Microsoft.ACE.OLEDB.12.0")) {
  try { $x = New-Object System.Data.OleDb.OleDbConnection("Provider=$p;Data Source=$($d.file)"); $x.Open(); $c = $x; break } catch { $last = $_.Exception.Message }
}
if ($c -eq $null) { if ($last -match "not registered|לא רשום") { Write-Output "ERR:NOPROV" } else { Write-Output ("ERR:OPEN:" + $last) }; exit 2 }
function Q([string]$n) { return "[" + $n.Replace("]", "") + "]" }
try {
  $t = [string]$d.table
  $exists = $false
  foreach ($r in $c.GetSchema("Tables").Rows) { if ($r.TABLE_NAME -eq $t -and $r.TABLE_TYPE -eq "TABLE") { $exists = $true } }
  $cmd = $c.CreateCommand()
  $created = 0
  if (-not $exists) {
    $defs = ($d.cols | ForEach-Object { (Q $_.n) + " " + $_.t }) -join ", "
    $pk = "pk_" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
    $cmd.CommandText = "CREATE TABLE " + (Q $t) + " (" + $defs + ", CONSTRAINT " + $pk + " PRIMARY KEY (" + (Q $d.key) + "))"
    [void]$cmd.ExecuteNonQuery(); $created = 1
  } else {
    $have = @{}
    $cmd.CommandText = "SELECT * FROM " + (Q $t) + " WHERE 1=0"
    $rd = $cmd.ExecuteReader()
    for ($i = 0; $i -lt $rd.FieldCount; $i++) { $have[[string]$rd.GetName($i)] = 1 }
    $rd.Close()
    foreach ($col in $d.cols) { if (-not $have.ContainsKey([string]$col.n)) { $cmd.CommandText = "ALTER TABLE " + (Q $t) + " ADD COLUMN " + (Q $col.n) + " " + $col.t; [void]$cmd.ExecuteNonQuery() } }
  }
  $tx = $c.BeginTransaction(); $cmd.Transaction = $tx
  if ($d.mode -eq "replace") { $cmd.CommandText = "DELETE FROM " + (Q $t); [void]$cmd.ExecuteNonQuery() }
  elseif ($d.flag) { $cmd.CommandText = "UPDATE " + (Q $t) + " SET " + (Q $d.flag) + " = False"; [void]$cmd.ExecuteNonQuery() }
  $names = @($d.cols | ForEach-Object { [string]$_.n })
  $types = @($d.cols | ForEach-Object { [string]$_.t })
  $ki = [Array]::IndexOf($names, [string]$d.key)
  function P($cm, [string]$ty, $v) {
    if ($ty -like "DATETIME*") { $p = $cm.Parameters.Add("?", [System.Data.OleDb.OleDbType]::Date); if ($v) { $p.Value = [DateTime]::Parse([string]$v) } else { $p.Value = [DBNull]::Value } }
    elseif ($ty -like "YESNO*") { $p = $cm.Parameters.Add("?", [System.Data.OleDb.OleDbType]::Boolean); $p.Value = [bool]$v }
    elseif ($ty -like "LONGTEXT*") { $p = $cm.Parameters.Add("?", [System.Data.OleDb.OleDbType]::LongVarWChar); if ($v -ne $null -and "$v" -ne "") { $p.Value = [string]$v } else { $p.Value = [DBNull]::Value } }
    else { $p = $cm.Parameters.Add("?", [System.Data.OleDb.OleDbType]::VarWChar); if ($v -ne $null -and "$v" -ne "") { $s = [string]$v; if ($s.Length -gt 255) { $s = $s.Substring(0, 255) }; $p.Value = $s } else { $p.Value = [DBNull]::Value } }
  }
  $set = (($names | Where-Object { $_ -ne $d.key }) | ForEach-Object { (Q $_) + " = ?" }) -join ", "
  $ins = 0; $upd = 0
  foreach ($row in $d.rows) {
    $u = $c.CreateCommand(); $u.Transaction = $tx
    $u.CommandText = "UPDATE " + (Q $t) + " SET " + $set + " WHERE " + (Q $d.key) + " = ?"
    for ($i = 0; $i -lt $names.Count; $i++) { if ($i -ne $ki) { P $u $types[$i] $row[$i] } }
    P $u $types[$ki] $row[$ki]
    $n = 0; if ($d.mode -ne "replace") { $n = $u.ExecuteNonQuery() }
    if ($n -gt 0) { $upd++ } else {
      $a = $c.CreateCommand(); $a.Transaction = $tx
      $a.CommandText = "INSERT INTO " + (Q $t) + " (" + (($names | ForEach-Object { Q $_ }) -join ", ") + ") VALUES (" + ((1..$names.Count | ForEach-Object { "?" }) -join ", ") + ")"
      for ($i = 0; $i -lt $names.Count; $i++) { P $a $types[$i] $row[$i] }
      [void]$a.ExecuteNonQuery(); $ins++
    }
  }
  $tx.Commit()
  # a relationship to the parent table (spec.link): made once, so Access shows the two tables linked (the "+" beside each row)
  $link = ""
  if ($d.link) {
    try {
      $has = $false
      $fk = $c.GetOleDbSchemaTable([System.Data.OleDb.OleDbSchemaGuid]::Foreign_Keys, $null)
      foreach ($r in $fk.Rows) { if ($r.FK_TABLE_NAME -eq $t -and $r.PK_TABLE_NAME -eq [string]$d.link.table) { $has = $true } }
      if ($has) { $link = "LINK:0" } else {
        $fkName = "fk_" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
        $k2 = $c.CreateCommand()
        $k2.CommandText = "ALTER TABLE " + (Q $t) + " ADD CONSTRAINT " + $fkName + " FOREIGN KEY (" + (Q ([string]$d.link.col)) + ") REFERENCES " + (Q ([string]$d.link.table)) + " (" + (Q ([string]$d.link.key)) + ") ON UPDATE CASCADE ON DELETE CASCADE"
        [void]$k2.ExecuteNonQuery(); $link = "LINK:1"
      }
    } catch { $link = "LINK:ERR:" + $_.Exception.Message }
  }
  Write-Output ("OK:" + $created + ":" + $ins + ":" + $upd)
  if ($link) { Write-Output $link }
} catch {
  Write-Output ("ERR:SQL:" + $_.Exception.Message); exit 3
} finally { $c.Close() }
`;

function runPs(exe, script, data) {
  return new Promise(res => execFile(exe, ["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script, "-DataFile", data],
    { timeout: 180000, windowsHide: true, maxBuffer: 4 * 1024 * 1024 }, (e, out, err) => res({ out: String(out || "").trim(), err: String(err || e && e.message || "").trim() })));
}

/**
 * spec.link (optional): { table, col, key } - a relationship from this table's column "col" to the parent table's key
 *   (ON UPDATE / DELETE CASCADE), made once after the rows are written; the result says link: "made" | "exists" | "err".
 * spec: { file, table, key, flag (a yes/no column set False on rows not in this report), mode: "update" | "replace",
 *         cols: [{ n: name, t: "TEXT(255)" | "LONGTEXT" | "DATETIME" | "YESNO" }], rows: [[values in cols order]] }
 * -> { ok, created, inserted, updated } or { error: "noprov" | "locked" | text }
 */
async function writeAccessTable(spec) {
  if (process.platform !== "win32") return { error: "windows only" };
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "onit-acc-"));
  const script = path.join(dir, "w.ps1"), data = path.join(dir, "d.json");
  fs.writeFileSync(script, "\uFEFF" + PS, "utf8");
  fs.writeFileSync(data, JSON.stringify(spec), "utf8");
  const win = process.env.WINDIR || "C:\\Windows";
  const ps64 = path.join(win, process.arch === "ia32" ? "Sysnative" : "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
  const ps32 = path.join(win, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe");
  try {
    let r = await runPs(ps64, script, data);
    if (/ERR:NOPROV/.test(r.out) && fs.existsSync(ps32)) r = await runPs(ps32, script, data);
    const m = /OK:(\d+):(\d+):(\d+)/.exec(r.out);
    const lk = /LINK:(0|1|ERR:[^\r\n]*)/.exec(r.out);
    if (m) return { ok: true, created: m[1] === "1", inserted: +m[2], updated: +m[3], ...(lk ? { link: lk[1] === "1" ? "made" : lk[1] === "0" ? "exists" : "err", ...(lk[1].startsWith("ERR:") ? { linkErr: lk[1].slice(4, 300) } : {}) } : {}) };
    if (/ERR:NOPROV/.test(r.out)) return { error: "noprov" };
    if (/could not use|already in use|exclusively locked|נעול|בשימוש/i.test(r.out + r.err)) return { error: "locked" };
    return { error: (r.out.replace(/^ERR:\w+:?/m, "") || r.err || "?").slice(0, 400) };
  } finally {
    try { fs.rmSync(dir, { recursive: true, force: true }); } catch (e) { }
  }
}

// 🔗 1.9.21: relating our tables to a table of the user's own in the same file (the network table, e.g. "הורייזן"), by the MAC.
// Not every MAC is in both tables, so the relationship cannot be an enforced one: it is made with DAO as a relationship
// WITHOUT referential integrity (the line in Access' Relationships window; nothing is ever refused or deleted because of it),
// and a saved query per table shows the rows that match. Nothing in the user's table is changed.
const PS_REL = String.raw`
param([string]$DataFile)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$d = Get-Content -Raw -Encoding UTF8 -LiteralPath $DataFile | ConvertFrom-Json
function Q([string]$n) { return "[" + $n.Replace("]", "") + "]" }
$e = $null
foreach ($p in @("DAO.DBEngine.120", "DAO.DBEngine.36")) { try { $e = New-Object -ComObject $p; break } catch { } }
if ($e -eq $null) { Write-Output "ERR:NOPROV"; exit 2 }
$db = $null
try {
  $db = $e.OpenDatabase([string]$d.file)
  $pt = [string]$d.parent.table; $pc = [string]$d.parent.col
  $made = 0; $had = 0; $qn = 0; $errs = @(); $keyed = -1
  # 1.9.22 parent.keyCol: a column added to the user's table with the MAC as 12 characters (no spaces, dashes, colons, dots;
  # capital letters), filled again at every write - the tables are related by it, so the way the MAC is typed does not matter
  if ($d.parent.keyCol) {
    $kc = [string]$d.parent.keyCol
    $td = $db.TableDefs.Item($pt)
    $hasCol = $false
    foreach ($fl in $td.Fields) { if (([string]$fl.Name) -eq $kc) { $hasCol = $true } }
    if (-not $hasCol) { $nf = $td.CreateField($kc, 10, 12); $td.Fields.Append($nf) }
    $rs = $db.OpenRecordset("SELECT " + (Q $pc) + ", " + (Q $kc) + " FROM " + (Q $pt))
    $keyed = 0
    while (-not $rs.EOF) {
      $v = [string]$rs.Fields.Item(0).Value
      $m = [regex]::Match($v, "(?<![0-9A-Fa-f])[0-9A-Fa-f]{2}(?:[:\-. ]?[0-9A-Fa-f]{2}){5}(?![0-9A-Fa-f])")
      $h = ""; if ($m.Success) { $h = ($m.Value.ToUpper() -replace "[^0-9A-F]", "") }
      if (([string]$rs.Fields.Item(1).Value) -ne $h) {
        $rs.Edit()
        if ($h) { $rs.Fields.Item(1).Value = $h } else { $rs.Fields.Item(1).Value = [System.DBNull]::Value }
        $rs.Update(); $keyed++
      }
      $rs.MoveNext()
    }
    $rs.Close()
    $pc = $kc
  }
  foreach ($x in $d.tables) {
    $ct = [string]$x.table; $cc = [string]$x.col
    try {
      $has = $false; $old = @()
      foreach ($r in $db.Relations) { if ((([string]$r.Table) -eq $pt -and ([string]$r.ForeignTable) -eq $ct) -or (([string]$r.Table) -eq $ct -and ([string]$r.ForeignTable) -eq $pt)) {
        # the same columns = it is there; a relationship of ours on other columns (made before the key column) is replaced
        if (([string]$r.Fields.Item(0).Name) -eq $pc -and ([string]$r.Fields.Item(0).ForeignName) -eq $cc) { $has = $true } elseif (([string]$r.Name) -like "onit_*") { $old += [string]$r.Name } else { $has = $true }
      } }
      foreach ($n in $old) { $db.Relations.Delete($n) }
      if ($has) { $had++ } else {
        $rel = $db.CreateRelation(("onit_" + [Guid]::NewGuid().ToString("N").Substring(0, 8)), $pt, $ct, 2)
        $f = $rel.CreateField($pc); $f.ForeignName = $cc
        $rel.Fields.Append($f); $db.Relations.Append($rel); $made++
      }
    } catch { $errs += ("rel " + $ct + ": " + $_.Exception.Message) }
    if ($x.query) {
      try {
        $sql = "SELECT " + (Q $ct) + ".*, " + (Q $pt) + ".* FROM " + (Q $ct) + " INNER JOIN " + (Q $pt) + " ON " + (Q $ct) + "." + (Q $cc) + " = " + (Q $pt) + "." + (Q $pc)
        $qd = $null
        foreach ($q in $db.QueryDefs) { if (([string]$q.Name) -eq [string]$x.query) { $qd = $q } }
        if ($qd -ne $null) { $qd.SQL = $sql } else { [void]$db.CreateQueryDef([string]$x.query, $sql) }
        $qn++
      } catch { $errs += ("query " + [string]$x.query + ": " + $_.Exception.Message) }
    }
  }
  Write-Output ("REL:" + $made + ":" + $had + ":" + $qn)
  if ($keyed -ge 0) { Write-Output ("KEYED:" + $keyed) }
  if ($errs.Count -gt 0) { Write-Output ("RELERR:" + ($errs -join " | ")) }
} catch {
  Write-Output ("ERR:DAO:" + $_.Exception.Message); exit 3
} finally { if ($db -ne $null) { $db.Close() } }
`;
/**
 * spec: { file, parent: { table, col, keyCol? }, tables: [{ table, col, query }] }   (keyCol: see the script)
 *  -> { ok, made, had, queries, warn } | { error: "noprov" | "locked" | text }
 */
async function relateTables(spec) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "onit-rel-"));
  const script = path.join(dir, "r.ps1"), data = path.join(dir, "d.json");
  fs.writeFileSync(script, "\uFEFF" + PS_REL, "utf8");
  fs.writeFileSync(data, JSON.stringify(spec), "utf8");
  const win = process.env.WINDIR || "C:\\Windows";
  const ps64 = path.join(win, process.arch === "ia32" ? "Sysnative" : "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
  const ps32 = path.join(win, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe");
  try {
    let r = await runPs(ps64, script, data);
    if (/ERR:NOPROV/.test(r.out) && fs.existsSync(ps32)) r = await runPs(ps32, script, data);
    const m = /REL:(\d+):(\d+):(\d+)/.exec(r.out), w = /RELERR:([^\r\n]*)/.exec(r.out);
    const kd = /KEYED:(\d+)/.exec(r.out);
    if (m) return { ok: true, made: +m[1], had: +m[2], queries: +m[3], ...(kd ? { keyed: +kd[1] } : {}), ...(w ? { warn: w[1].slice(0, 400) } : {}) };
    if (/ERR:NOPROV/.test(r.out)) return { error: "noprov" };
    if (/could not use|already in use|exclusively locked|נעול|בשימוש/i.test(r.out + r.err)) return { error: "locked" };
    return { error: (r.out.replace(/^ERR:\w+:?/m, "") || r.err || "?").slice(0, 400) };
  } finally {
    try { fs.rmSync(dir, { recursive: true, force: true }); } catch (e) { }
  }
}

// 🔎 1.9.26: reading a saved QUERY of an Access file (mdb-reader reads tables only). An organised database keeps people,
// routers and subscriptions in tables of their own, and a query joins them into the one flat list On IT reads - always current.
// Read only: "SELECT * FROM [query]" through the Access engine; the names come from the file's own list of its queries.
const PS_READ = String.raw`
param([string]$DataFile)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$d = Get-Content -Raw -Encoding UTF8 -LiteralPath $DataFile | ConvertFrom-Json
$c = $null; $last = ""
foreach ($p in @("Microsoft.ACE.OLEDB.16.0", "Microsoft.ACE.OLEDB.12.0")) {
  try { $x = New-Object System.Data.OleDb.OleDbConnection("Provider=$p;Data Source=$($d.file);Mode=Read"); $x.Open(); $c = $x; break } catch { $last = $_.Exception.Message }
}
if ($c -eq $null) { if ($last -match "not registered|לא רשום") { Write-Output "ERR:NOPROV" } else { Write-Output ("ERR:OPEN:" + $last) }; exit 2 }
$US = [string][char]31; $RS = [string][char]30
try {
  $names = New-Object System.Collections.Generic.List[string]
  foreach ($r in $c.GetSchema("Tables").Rows) { if ($r.TABLE_TYPE -eq "VIEW" -and -not ([string]$r.TABLE_NAME).StartsWith("~")) { $names.Add([string]$r.TABLE_NAME) } }
  try { foreach ($r in $c.GetSchema("Procedures").Rows) { $n = [string]$r.PROCEDURE_NAME; if (-not $n.StartsWith("~") -and -not $names.Contains($n)) { $names.Add($n) } } } catch { }
  if ($d.list) {
    [System.IO.File]::WriteAllText([string]$d.out, ($names -join $RS), (New-Object System.Text.UTF8Encoding($false)))
    Write-Output ("OK:" + $names.Count); exit 0
  }
  $q = [string]$d.query
  if (-not $names.Contains($q)) { Write-Output "ERR:NOQUERY"; exit 3 }
  $cmd = $c.CreateCommand(); $cmd.CommandText = "SELECT * FROM [" + $q.Replace("]", "") + "]"
  $rd = $cmd.ExecuteReader()
  $sb = New-Object System.Text.StringBuilder
  $heads = @(); for ($i = 0; $i -lt $rd.FieldCount; $i++) { $heads += [string]$rd.GetName($i) }
  [void]$sb.Append(($heads -join $US))
  $n = 0
  while ($rd.Read()) {
    [void]$sb.Append($RS)
    for ($i = 0; $i -lt $rd.FieldCount; $i++) {
      if ($i -gt 0) { [void]$sb.Append($US) }
      $v = $rd.GetValue($i)
      if ($v -is [System.DBNull]) { $t = "" }
      elseif ($v -is [DateTime]) { $t = $v.ToString("dd/MM/yyyy") }
      elseif ($v -is [bool]) { if ($v) { $t = "כן" } else { $t = "לא" } }
      elseif ($v -is [byte[]]) { $t = "" }
      else { $t = [System.Convert]::ToString($v, [System.Globalization.CultureInfo]::InvariantCulture) }
      [void]$sb.Append($t.Replace($US, " ").Replace($RS, " "))
    }
    $n++
  }
  $rd.Close()
  [System.IO.File]::WriteAllText([string]$d.out, $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))
  Write-Output ("OK:" + $n)
} catch {
  Write-Output ("ERR:SQL:" + $_.Exception.Message); exit 3
} finally { $c.Close() }
`;
async function runRead(spec) {
  if (process.platform !== "win32") return { error: "windows only" };
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "onit-qry-"));
  const script = path.join(dir, "q.ps1"), data = path.join(dir, "d.json"), out = path.join(dir, "out.txt");
  fs.writeFileSync(script, "\uFEFF" + PS_READ, "utf8");
  fs.writeFileSync(data, JSON.stringify({ ...spec, out }), "utf8");
  const win = process.env.WINDIR || "C:\\Windows";
  const ps64 = path.join(win, process.arch === "ia32" ? "Sysnative" : "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
  const ps32 = path.join(win, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe");
  try {
    let r = await runPs(ps64, script, data);
    if (/ERR:NOPROV/.test(r.out) && fs.existsSync(ps32)) r = await runPs(ps32, script, data);
    if (/OK:\d+/.test(r.out)) return { ok: true, text: fs.existsSync(out) ? fs.readFileSync(out, "utf8") : "" };
    if (/ERR:NOPROV/.test(r.out)) return { error: "noprov" };
    if (/ERR:NOQUERY/.test(r.out)) return { error: "noquery" };
    return { error: (r.out.replace(/^ERR:\w+:?/m, "") || r.err || "?").slice(0, 400) };
  } finally {
    try { fs.rmSync(dir, { recursive: true, force: true }); } catch (e) { }
  }
}
/** the saved queries of an Access file: [names] ([] when the Access engine is not installed - tables are still read without it) */
async function accessQueries(file) {
  const r = await runRead({ file, list: true }).catch(() => null);
  return r && r.ok ? r.text.split("\x1e").filter(Boolean) : [];
}
/** one saved query as { headers, rows } (every value as text, like the tables) - or throws with what went wrong */
async function readQuery(file, query) {
  const r = await runRead({ file, query });
  if (!r.ok) throw new Error(r.error === "noprov" ? "קריאת שאילתה דורשת את מנוע Access (Office / Access Database Engine) במחשב הזה" : r.error === "noquery" ? "השאילתה \"" + query + "\" לא נמצאה בקובץ" : r.error);
  const lines = r.text.split("\x1e"), headers = (lines[0] || "").split("\x1f");
  return { headers, rows: lines.slice(1).map(l => { const c = l.split("\x1f"); return headers.map((h, i) => (c[i] || "").replace(/\r/g, "").trim()); }) };
}

// 🔑 1.9.31: the clean-MAC column ("MAC_מפתח") kept true to the MAC beside it. It was filled only when a report was written,
// so a MAC corrected in the file (a client's card, a form in Access) kept its old key - and the device was "not found" by it.
// Every table of the file that has both a "MAC" and a "MAC_מפתח" column is gone over; only that column is written, and only
// in the rows where it differs. Linked and system tables are left alone.
const PS_KEY = String.raw`
param([string]$DataFile)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$d = Get-Content -Raw -Encoding UTF8 -LiteralPath $DataFile | ConvertFrom-Json
function Q([string]$n) { return "[" + $n.Replace("]", "") + "]" }
$e = $null
foreach ($p in @("DAO.DBEngine.120", "DAO.DBEngine.36")) { try { $e = New-Object -ComObject $p; break } catch { } }
if ($e -eq $null) { Write-Output "ERR:NOPROV"; exit 2 }
$db = $null
try {
  $db = $e.OpenDatabase([string]$d.file)
  $mc = [string]$d.col; $kc = [string]$d.keyCol
  $names = @()
  foreach ($td in $db.TableDefs) {
    $n = [string]$td.Name
    if ($n.StartsWith("MSys") -or $n.StartsWith("~") -or ([string]$td.Connect)) { continue }
    $hm = $false; $hk = $false
    foreach ($fl in $td.Fields) { if (([string]$fl.Name) -eq $mc) { $hm = $true }; if (([string]$fl.Name) -eq $kc -and [int]$fl.Type -eq 10) { $hk = $true } }
    if ($hm -and $hk) { $names += $n }
  }
  $keyed = 0; $errs = @()
  foreach ($n in $names) {
    try {
      $rs = $db.OpenRecordset("SELECT " + (Q $mc) + ", " + (Q $kc) + " FROM " + (Q $n))
      while (-not $rs.EOF) {
        $v = [string]$rs.Fields.Item(0).Value
        $m = [regex]::Match($v, "(?<![0-9A-Fa-f])[0-9A-Fa-f]{2}(?:[:\-. ]?[0-9A-Fa-f]{2}){5}(?![0-9A-Fa-f])")
        $h = ""; if ($m.Success) { $h = ($m.Value.ToUpper() -replace "[^0-9A-F]", "") }
        if (([string]$rs.Fields.Item(1).Value) -ne $h) {
          $rs.Edit()
          if ($h) { $rs.Fields.Item(1).Value = $h } else { $rs.Fields.Item(1).Value = [System.DBNull]::Value }
          $rs.Update(); $keyed++
        }
        $rs.MoveNext()
      }
      $rs.Close()
    } catch { $errs += ($n + ": " + $_.Exception.Message) }
  }
  Write-Output ("KEYED:" + $keyed + ":" + $names.Count)
  if ($errs.Count -gt 0) { Write-Output ("KEYERR:" + ($errs -join " | ")) }
} catch {
  Write-Output ("ERR:DAO:" + $_.Exception.Message); exit 3
} finally { if ($db -ne $null) { $db.Close() } }
`;
/** -> { ok, keyed (rows whose key was corrected), tables, warn? } | { error: "noprov" | "locked" | text } */
async function rekeyMacs(file) {
  if (process.platform !== "win32") return { error: "windows only" };
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "onit-key-"));
  const script = path.join(dir, "k.ps1"), data = path.join(dir, "d.json");
  fs.writeFileSync(script, "\uFEFF" + PS_KEY, "utf8");
  fs.writeFileSync(data, JSON.stringify({ file, col: "MAC", keyCol: "MAC_מפתח" }), "utf8");
  const win = process.env.WINDIR || "C:\\Windows";
  const ps64 = path.join(win, process.arch === "ia32" ? "Sysnative" : "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
  const ps32 = path.join(win, "SysWOW64", "WindowsPowerShell", "v1.0", "powershell.exe");
  try {
    let r = await runPs(ps64, script, data);
    if (/ERR:NOPROV/.test(r.out) && fs.existsSync(ps32)) r = await runPs(ps32, script, data);
    const m = /KEYED:(\d+):(\d+)/.exec(r.out), w = /KEYERR:([^\r\n]*)/.exec(r.out);
    if (m) return { ok: true, keyed: +m[1], tables: +m[2], ...(w ? { warn: w[1].slice(0, 400) } : {}) };
    if (/ERR:NOPROV/.test(r.out)) return { error: "noprov" };
    if (/could not use|already in use|exclusively locked|נעול|בשימוש/i.test(r.out + r.err)) return { error: "locked" };
    return { error: (r.out.replace(/^ERR:\w+:?/m, "") || r.err || "?").slice(0, 400) };
  } finally {
    try { fs.rmSync(dir, { recursive: true, force: true }); } catch (e) { }
  }
}

module.exports = { writeAccessTable, relateTables, accessQueries, readQuery, rekeyMacs };
