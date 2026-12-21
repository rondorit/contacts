// Tests of the Tailscale decisions (tailscale.js) with a simulated CLI: nothing is run on this machine.
const assert = require("assert");
const TS = require("./tailscale");
const sleep = async () => { };
/** A fake CLI: state = BackendState; "up" moves Stopped -> Running (or fails); calls collects the commands. */
function cli(st, calls, upFails) {
  return async args => {
    calls.push(args.join(" "));
    if (args[0] === "status") return { code: 0, out: st.v ? JSON.stringify({ BackendState: st.v }) : "" };
    if (args[0] === "up") { if (upFails) return { code: 1, out: "Access denied" }; st.v = "Running"; return { code: 0, out: "" }; }
    return { code: 0, out: "" };
  };
}
(async () => {
  // 1. the address answers from here (inside the client's network): Tailscale is not touched
  let calls = [];
  let r = await TS.ensure({ reach: async () => true, run: cli({ v: "Stopped" }, calls), sleep, installed: true });
  assert.deepStrictEqual(r, { ok: true, ts: false, started: false }); assert.deepStrictEqual(calls, []);

  // 2. out of reach, Tailscale is off: switched on, routes accepted, the address answers -> started (the caller switches it off later)
  calls = []; let st = { v: "Stopped" };
  r = await TS.ensure({ reach: async () => st.v === "Running", run: cli(st, calls), sleep, installed: true });
  assert.deepStrictEqual(r, { ok: true, ts: true, started: true });
  assert.deepStrictEqual(calls, ["status --json", "up", "set --accept-routes=true"]);

  // 3. Tailscale was already on (the user keeps it on) and the address needs a moment: reached, NOT started by us -> it stays on
  calls = []; let n = 0;
  r = await TS.ensure({ reach: async () => ++n > 3, run: cli({ v: "Running" }, calls), sleep, installed: true });
  assert.deepStrictEqual(r, { ok: true, ts: true, started: false });
  assert.ok(!calls.includes("up"));

  // 4. not installed / not signed in: told apart, and nothing is switched on
  r = await TS.ensure({ reach: async () => false, run: cli({ v: "" }, []), sleep, installed: false });
  assert.strictEqual(r.err, "no-tailscale");
  calls = [];
  r = await TS.ensure({ reach: async () => false, run: cli({ v: "NeedsLogin" }, calls), sleep, installed: true });
  assert.strictEqual(r.err, "ts-login"); assert.ok(!calls.includes("up"));

  // 5. "up" fails: reported with what the CLI said
  r = await TS.ensure({ reach: async () => false, run: cli({ v: "Stopped" }, [], true), sleep, installed: true });
  assert.deepStrictEqual([r.ok, r.err, r.started, r.detail], [false, "ts-up", false, "Access denied"]);

  // 6. on, and the address never answers: unreachable - and started is kept, so it is still switched off afterwards
  st = { v: "Stopped" };
  r = await TS.ensure({ reach: async () => false, run: cli(st, []), sleep, installed: true });
  assert.deepStrictEqual([r.ok, r.err, r.started], [false, "ts-unreachable", true]);

  // 7. the state is read from the JSON even with text before it
  assert.strictEqual(await TS.state(async () => ({ code: 0, out: "warning: x\n{\"BackendState\":\"Running\"}" })), "Running");
  assert.strictEqual(await TS.state(async () => ({ code: -1, out: "" })), "");
  console.log("tailscale: all tests passed");
})().catch(e => { console.error(e); process.exit(1); });
