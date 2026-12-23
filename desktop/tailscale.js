// 🔐 Tailscale from the Windows app, as on the phone: a device's admin page that cannot be reached from where this PC is
// (the PC is outside the client's network) -> Tailscale is switched on, the page opens, and when the admin window is closed
// Tailscale is switched off again - but only if this app was the one that switched it on.
// Nothing is installed or signed in from here: Tailscale must be installed and signed in once on this PC (the same account
// as the agent PC that shares the network). The decisions are kept apart from Electron so they can be tested (test-ts.js).
const { execFile } = require("child_process");
const fs = require("fs");
const path = require("path");

/** tailscale.exe on this PC ("" = not installed). Other systems: the command on the PATH. */
function exePath() {
  if (process.platform !== "win32") return "tailscale";
  const dirs = [process.env.ProgramFiles, process.env["ProgramFiles(x86)"], "C:\\Program Files", "C:\\Program Files (x86)"].filter(Boolean);
  for (const d of dirs) { const p = path.join(d, "Tailscale", "tailscale.exe"); try { if (fs.existsSync(p)) return p; } catch (e) { /* next */ } }
  return "";
}

/** One tailscale command: { code, out } - never throws (code -1 = could not run / timed out). */
function run(args, ms) {
  const exe = exePath();
  if (!exe) return Promise.resolve({ code: -1, out: "not-installed" });
  return new Promise(res => execFile(exe, args, { timeout: ms || 15000, windowsHide: true }, (e, out, err) =>
    res({ code: e ? (typeof e.code === "number" ? e.code : -1) : 0, out: String(out || "") + String(err || "") })));
}

/** "Running" / "Stopped" / "NeedsLogin" / … ; "" when Tailscale is not installed or does not answer. */
async function state(runFn) {
  const r = await (runFn || run)(["status", "--json"], 8000);
  try { return String(JSON.parse(r.out.slice(r.out.indexOf("{"))).BackendState || ""); } catch (e) { return ""; }
}

/**
 * Makes the address reachable: { ok, ts, started, err }.
 *   reach() -> true when the device's admin port answers; o.run / o.sleep / o.installed are for the tests.
 *   ts = Tailscale was needed; started = this call switched it on (so the caller switches it off when done).
 *   err: "no-tailscale" (not installed) | "ts-login" (installed, not signed in) | "ts-up" (would not switch on) |
 *        "ts-unreachable" (on, and the address still does not answer - the route is not shared / the device is off).
 */
async function ensure(o) {
  const runFn = o.run || run, sleep = o.sleep || (ms => new Promise(r => setTimeout(r, ms)));
  if (await o.reach()) return { ok: true, ts: false, started: false };
  if (!(o.installed === undefined ? !!exePath() : o.installed)) return { ok: false, ts: true, started: false, err: "no-tailscale" };
  const st = await state(runFn);
  if (!st || st === "NeedsLogin" || st === "NeedsMachineAuth" || st === "NoState") return { ok: false, ts: true, started: false, err: st ? "ts-login" : "no-tailscale" };
  let started = false;
  if (st !== "Running") {
    // plain "up": the settings Tailscale already has on this PC are kept as they are
    const r = await runFn(["up"], 25000);
    if (r.code !== 0) return { ok: false, ts: true, started: false, err: "ts-up", detail: String(r.out).trim().slice(0, 160) };
    started = true;
  }
  // the network the agent PC shares (subnet route) is used by this PC
  await runFn(["set", "--accept-routes=true"], 8000);
  for (let i = 0; i < 15; i++) { if (await o.reach()) return { ok: true, ts: true, started }; await sleep(1000); }
  return { ok: false, ts: true, started, err: "ts-unreachable" };
}

const down = runFn => (runFn || run)(["down"], 15000);

/**
 * Is the address inside one of this PC's own networks (os.networkInterfaces())? Such a device is reached directly:
 * Tailscale cannot help with it, so it is never switched on for it. Tailscale's own interface (100.64.0.0/10) does not count.
 */
function sameNet(host, ifaces) {
  const ip4 = s => { const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(String(s || "").trim()); return m ? ((+m[1] * 16777216) + (+m[2] << 16) + (+m[3] << 8) + +m[4]) >>> 0 : null; };
  const h = ip4(host);
  if (h == null) return false;
  for (const list of Object.values(ifaces || {})) for (const a of list || []) {
    if (!a || (a.family !== "IPv4" && a.family !== 4) || a.internal) continue;
    const ip = ip4(a.address), mask = ip4(a.netmask);
    if (ip == null || !mask) continue;
    if (((ip & 0xFFC00000) >>> 0) === 0x64400000) continue;   // 100.64.0.0/10 - Tailscale
    if (((h & mask) >>> 0) === ((ip & mask) >>> 0)) return true;
  }
  return false;
}

module.exports = { exePath, run, state, ensure, down, sameNet };
