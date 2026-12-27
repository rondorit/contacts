// 📂 From On IT into Access (1.9.28): a device's MAC opens the Access file on the form that shows it - the other direction of
// the onit:// links that the Access forms carry. Nothing is written into the file and it needs no macro and no VBA:
// On IT asks the running Access (or starts it) to open a form filtered to that MAC ("DoCmd.OpenForm" with a condition).
// The forms are the navigation pages built by build-forms (דף_תושב, דף_נקודות_רשת, ...); the first one that has the MAC is opened.
const fs = require("fs");
const os = require("os");
const path = require("path");
const { execFile } = require("child_process");

const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macFmt = k => (k.match(/.{2}/g) || []).join(":");

/** Where a MAC is looked for, in order: [{ form, table, where }] - or null when it is not a MAC (nothing reaches Access then). */
function showPlan(mac) {
  const s = String(mac || "").trim();
  if (!/^(?:[0-9a-f]{2}[:\-. ]?){5}[0-9a-f]{2}$/i.test(s)) return null;
  const k = macKey(s);
  if (k.length !== 12) return null;
  // by the clean key, or by the MAC itself however it is typed - a MAC corrected in the file is found even before its key is refreshed
  const byKey = `([MAC_מפתח]='${k}' OR Replace(Replace(Replace(Replace(UCase([MAC] & ''),':',''),'-',''),'.',''),' ','')='${k}')`;
  return { key: k, mac: macFmt(k), steps: [
    // the residents behind that router (each with the network point and the subscriptions under the card)
    { form: "דף_תושב", table: "תושבים", where: `[מזהה_נקודה] In (SELECT [מזהה_נקודה] FROM [נקודות_רשת] WHERE ${byKey})` },
    { form: "דף_נקודות_רשת", table: "נקודות_רשת", where: byKey },
    { form: "דף_ציוד_תחקור", table: "ציוד_תחקור", where: byKey },
    { form: "דף_ציוד_מאחורי", table: "ציוד_מאחורי", where: byKey },
    { form: "דף_MAC_לא_מזוהים", table: "MAC_לא_מזוהים", where: `Replace(Replace(UCase([MAC] & ''),':',''),'-','')='${k}'` }
  ] };
}

const PS = String.raw`
param([string]$DataFile)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$d = Get-Content -Raw -Encoding UTF8 -LiteralPath $DataFile | ConvertFrom-Json
$file = [string]$d.file
$acc = $null
# the Access that already has this file open (or one started for it); a fresh Access when that is refused
try { $acc = [System.Runtime.InteropServices.Marshal]::BindToMoniker($file) } catch { $acc = $null }
$mine = $false
try { if ($acc -ne $null) { $null = $acc.CurrentProject.FullName } } catch { $acc = $null }
if ($acc -eq $null) {
  try { $acc = New-Object -ComObject Access.Application } catch { Write-Output "ERR:NOACCESS"; exit 2 }
  $mine = $true
  try { $acc.OpenCurrentDatabase($file, $false) } catch { Write-Output ("ERR:OPEN:" + $_.Exception.Message); try { $acc.Quit(2) } catch { }; exit 3 }
}
try { $acc.Visible = $true } catch { }
try { $acc.UserControl = $true } catch { }   # it stays open, in the user's hands, when this script ends
$forms = @{}
try { foreach ($o in $acc.CurrentProject.AllForms) { $forms[[string]$o.Name] = 1 } } catch { }
$done = ""; $anyForm = $false; $seen = $false
foreach ($s in $d.steps) {
  $form = [string]$s.form; $where = [string]$s.where
  $n = 0
  try { $n = [int]$acc.DCount("*", ("[" + [string]$s.table + "]"), $where) } catch { $n = 0 }
  if ($n -le 0) { continue }
  $seen = $true
  if (-not $forms.ContainsKey($form)) { continue }
  $anyForm = $true
  try { $acc.DoCmd.Close(2, $form, 2) } catch { }
  try { $acc.DoCmd.OpenForm($form, 0, "", $where); $done = ("OK:" + $form + ":" + $n); break } catch { $done = ("ERR:FORM:" + $_.Exception.Message) }
}
try {
  Add-Type -Namespace OnIt -Name W -MemberDefinition '[DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h); [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);'
  $h = [IntPtr][int64]$acc.hWndAccessApp()
  [void][OnIt.W]::ShowWindow($h, 9); [void][OnIt.W]::SetForegroundWindow($h)
} catch { }
if ($done) { Write-Output $done } elseif ($seen -and -not $anyForm) { Write-Output "ERR:NOFORMS" } else { Write-Output "ERR:NOTFOUND" }
`;

/** { file, mac } -> { ok, form, count } | { error: "bad-mac" | "noaccess" | "notfound" | "noforms" | text } */
/** 👤 1.9.29: one row by its numeric key - the form of the table it lives in (a resident's card). null = nothing to open. */
const ROW_FORMS = { "תושבים": "דף_תושב", "נקודות_רשת": "דף_נקודות_רשת" };
function showRowPlan(table, key, value) {
  const form = ROW_FORMS[String(table || "")];
  if (!form || !/^[^\[\]'"`;]{1,60}$/.test(String(key || "")) || !/^\d{1,12}$/.test(String(value || ""))) return null;
  return { steps: [{ form, table: String(table), where: `[${key}]=${value}` }] };
}

async function showInAccess(file, mac, rowPlan) {
  if (process.platform !== "win32") return { error: "windows only" };
  const plan = rowPlan || showPlan(mac);
  if (!plan) return { error: "bad-mac" };
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "onit-show-"));
  const script = path.join(dir, "s.ps1"), data = path.join(dir, "d.json");
  fs.writeFileSync(script, "\uFEFF" + PS, "utf8");
  fs.writeFileSync(data, JSON.stringify({ file, steps: plan.steps }), "utf8");
  const ps = path.join(process.env.WINDIR || "C:\\Windows", process.arch === "ia32" ? "Sysnative" : "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
  try {
    const r = await new Promise(res => execFile(ps, ["-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script, "-DataFile", data],
      { timeout: 90000, windowsHide: true, maxBuffer: 1024 * 1024 }, (e, out, err) => res({ out: String(out || "").trim(), err: String(err || (e && e.message) || "").trim() })));
    const ok = /OK:([^:\r\n]+):(\d+)/.exec(r.out);
    if (ok) return { ok: true, form: ok[1], count: Number(ok[2]), mac: plan.mac };
    if (/ERR:NOACCESS/.test(r.out)) return { error: "noaccess" };
    if (/ERR:NOTFOUND/.test(r.out)) return { error: "notfound", mac: plan.mac };
    if (/ERR:NOFORMS/.test(r.out)) return { error: "noforms" };
    return { error: (r.out.replace(/^ERR:\w+:?/m, "") || r.err || "?").slice(0, 300) };
  } finally {
    try { fs.rmSync(dir, { recursive: true, force: true }); } catch (e) { }
  }
}

module.exports = { showPlan, showRowPlan, showInAccess };
