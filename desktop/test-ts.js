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
// the device's address inside one of this PC's networks: local, never through Tailscale
const IF = { "Wi-Fi": [{ address: "192.168.1.20", netmask: "255.255.255.0", family: "IPv4", internal: false }, { address: "fe80::1", netmask: "ffff::", family: "IPv6", internal: false }],
  Tailscale: [{ address: "100.101.5.9", netmask: "255.255.255.255", family: "IPv4", internal: false }], lo: [{ address: "127.0.0.1", netmask: "255.0.0.0", family: "IPv4", internal: true }] };
assert.strictEqual(TS.sameNet("192.168.1.1", IF), true);
assert.strictEqual(TS.sameNet("192.168.2.1", IF), false);       // another network
assert.strictEqual(TS.sameNet("175.16.3.44", IF), false);       // the kibbutz, from home
assert.strictEqual(TS.sameNet("100.101.5.9", IF), false);       // Tailscale's own address is not "local"
assert.strictEqual(TS.sameNet("127.0.0.5", IF), false);
assert.strictEqual(TS.sameNet("router.local", IF), false);
assert.strictEqual(TS.sameNet("175.16.1.9", { eth: [{ address: "175.16.3.44", netmask: "255.255.252.0", family: 4, internal: false }] }), true);   // a /22

// several Fortis on one agent PC
const FM = require("./forti-many");
assert.deepStrictEqual(FM.known({ "175.16.0.1:7443|mon": "e:x", "10.0.0.1|ro": "e:y", bad: "z" }), [{ host: "175.16.0.1:7443", user: "mon" }, { host: "10.0.0.1", user: "ro" }]);
assert.strictEqual(FM.merge([undefined, undefined]), undefined);                       // no Forti answered: nothing is said
assert.strictEqual(FM.merge([null, undefined]), null);                                 // the one that answered does not know it
assert.deepStrictEqual(FM.merge([null, { ip: "10.0.0.7", live: true }]), { ip: "10.0.0.7", live: true });   // on the second Forti
assert.deepStrictEqual(FM.merge([{ ip: "1.1.1.1", live: false }, { ip: "", live: true }]), { ip: "1.1.1.1", live: true });
assert.deepStrictEqual(FM.merge([{ ip: "", live: false }, { ip: "2.2.2.2", live: false }]), { ip: "2.2.2.2", live: false });
assert.strictEqual(FM.merge([]), undefined);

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
