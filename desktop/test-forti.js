// Tests of the Forti read over HTTPS (forti-ssh.js) against a simulated Forti: no network, no real device.
// What is checked: an empty result says what each source really answered (403 / 404 / 0 rows), never a guess;
// the ARP path of FortiOS 6.4+ (network/arp) with the older one (system/arp) as fallback; a login that only
// looks successful (a cookie, then 401 on every read); the answer shape of "vdom=*".
const assert = require("assert");
const F = require("./forti-ssh");

/** A fake Forti: routes = { "<METHOD> <path>": { status, body, cookies } | function }. Unknown path -> 404, as a Forti answers. */
function forti(routes, calls) {
  return async (host, port, method, path, body, headers) => {
    if (calls) calls.push(method + " " + path);
    let r = routes[method + " " + path];
    if (typeof r === "function") r = r({ body, headers });
    if (!r) r = { status: 404, body: JSON.stringify({ status: "error", http_status: 404 }) };
    return { status: r.status, headers: r.cookies ? { "set-cookie": r.cookies } : {}, body: typeof r.body === "string" ? r.body : JSON.stringify(r.body || {}) };
  };
}
const LOGIN_OLD = { "POST /logincheck": { status: 200, body: "1document.location=\"/ng/prompt\";", cookies: ["APSCOOKIE_123=\"abc\"; path=/", "ccsrftoken=\"TOK\"; path=/"] } };
const STATUS = { "GET /api/v2/monitor/system/status": { status: 200, body: { version: "v7.2.8", vdom: "root", results: { hostname: "fw" } } } };
const ok = rows => ({ status: 200, body: { results: rows, vdom: "root" } });
const denied = { status: 403, body: { status: "error", http_status: 403 } };
const fails = async (p, re) => { try { await p; } catch (e) { assert.match(String(e.message), re); return String(e.message); } assert.fail("expected an error matching " + re); };

(async () => {
  // 1. pure helpers
  assert.deepStrictEqual(F.resultsOf({ results: [1, 2] }), [1, 2]);
  assert.deepStrictEqual(F.resultsOf([{ vdom: "root", results: [1] }, { vdom: "members", results: [2, 3] }]), [1, 2, 3]);
  assert.deepStrictEqual(F.resultsOf(null), []);
  assert.deepStrictEqual(F.resultsOf({ results: { a: 1 } }), []);
  assert.strictEqual(F.sourceNote({ status: 403 }), "403 אין הרשאה");
  assert.strictEqual(F.sourceNote({ status: 404 }), "404 לא קיים בגרסה");
  assert.strictEqual(F.sourceNote({ status: 200, json: true, n: 0 }), "0 רשומות");
  assert.strictEqual(F.sourceNote({ status: 0, err: "ETIMEDOUT" }), "ETIMEDOUT");

  // 2. FortiOS 6.4+: ARP is at network/arp (system/arp answers 404 there) - the addresses are read
  let calls = [];
  let rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": ok([{ ip: "175.16.3.28", mac: "34:0a:33:22:15:b2", interface: "lan" }]),
    "GET /api/v2/monitor/system/dhcp": ok([{ ip: "175.16.3.30", mac: "aa:bb:cc:00:00:01", interface: "lan", hostname: "pc1" }]),
    "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
  }), calls));
  assert.strictEqual(rows.length, 2);
  assert.ok(rows.some(r => r.mac === "34:0A:33:22:15:B2" && r.ip === "175.16.3.28"));
  assert.ok(!calls.includes("GET /api/v2/monitor/system/arp"), "network/arp answered: the old path is not asked");
  assert.ok(!calls.some(c => /device\/query/.test(c)), "ARP / DHCP answered: the device list is not asked");

  // 2b. the names (1.9.12): the DHCP host name stays on the row; with opts.names the Forti's device list adds the name of
  // a device with a fixed address, and the maker / system
  calls = [];
  rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": ok([{ ip: "175.16.3.28", mac: "34:0a:33:22:15:b2", interface: "lan" }]),
    "GET /api/v2/monitor/system/dhcp": ok([{ ip: "175.16.3.30", mac: "aa:bb:cc:00:00:01", interface: "lan", hostname: "pc1" }]),
    "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
    "GET /api/v2/monitor/user/device/query": ok([{ mac: "34:0a:33:22:15:b2", hostname: "DLINK-Cohen", hardware_vendor: "D-Link", os_name: "Linux" }, { mac: "aa:bb:cc:00:00:01", hostname: "other", hardware_vendor: "HP" }]),
  }), calls), { names: true });
  assert.ok(calls.some(c => /device\/query/.test(c)));
  let one = rows.find(r => r.mac === "34:0A:33:22:15:B2");
  assert.strictEqual(one.name, "DLINK-Cohen"); assert.strictEqual(one.vendor, "D-Link"); assert.strictEqual(one.os, "Linux");
  one = rows.find(r => r.mac === "AA:BB:CC:00:00:01");
  assert.strictEqual(one.name, "pc1", "the DHCP name stays"); assert.strictEqual(one.vendor, "HP");

  // 3. an older Forti: network/arp is 404, system/arp has the table
  rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/system/arp": ok([{ ip: "10.0.0.5", mac: "AA-BB-CC-00-00-02", interface: "internal" }]),
    "GET /api/v2/monitor/system/dhcp": ok([]),
    "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
  })));
  assert.deepStrictEqual(rows.map(r => r.mac), ["AA:BB:CC:00:00:02"]);

  // 4. no permission on every source: the message says 403 for each, with the Forti's version - not "0 (permissions?)"
  let msg = await fails(F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": denied, "GET /api/v2/monitor/system/dhcp": denied,
    "GET /api/v2/monitor/switch-controller/detected-device": denied, "GET /api/v2/monitor/user/device/query": denied,
  }))), /^no-macs: Forti v7\.2\.8 \(vdom root\)/);
  assert.match(msg, /ARP: 403 אין הרשאה · DHCP: 403 אין הרשאה · סוויץ': 403 אין הרשאה · מכשירים: 403 אין הרשאה/);
  assert.ok(msg.length <= 200, "fits the 200 characters the agent reports: " + msg.length);

  // 5. a mix: ARP not in this version, DHCP really empty, no FortiSwitch permission - each one told apart
  msg = await fails(F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/system/dhcp": ok([]), "GET /api/v2/monitor/system/dhcp?vdom=*": { status: 200, body: [{ vdom: "root", results: [] }] },
    "GET /api/v2/monitor/switch-controller/detected-device": denied, "GET /api/v2/monitor/switch-controller/detected-device?vdom=*": denied,
  }))), /^no-macs/);
  assert.match(msg, /ARP: 404 לא קיים בגרסה · DHCP: 0 רשומות · סוויץ': 403 אין הרשאה · מכשירים: 404 לא קיים בגרסה/);

  // 6. empty in the admin's own VDOM, the networks are in another one: the read over all VDOMs brings them
  rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": ok([]), "GET /api/v2/monitor/system/dhcp": ok([]), "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
    "GET /api/v2/monitor/user/device/query": ok([]),
    "GET /api/v2/monitor/network/arp?vdom=*": { status: 200, body: [{ vdom: "root", results: [] }, { vdom: "members", results: [{ ip: "175.16.1.9", mac: "aa:bb:cc:00:00:03", interface: "fiber" }] }] },
    "GET /api/v2/monitor/system/dhcp?vdom=*": { status: 200, body: [{ vdom: "root", results: [] }] },
    "GET /api/v2/monitor/switch-controller/detected-device?vdom=*": { status: 200, body: [{ vdom: "root", results: [] }] },
  })));
  assert.deepStrictEqual(rows.map(r => r.mac + "@" + r.ip), ["AA:BB:CC:00:00:03@175.16.1.9"]);

  // 7. the Forti's own device list fills in when there is no ARP and no DHCP
  rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": denied, "GET /api/v2/monitor/system/dhcp": ok([]), "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
    "GET /api/v2/monitor/user/device/query": ok([{ mac: "aa:bb:cc:00:00:04", ipv4_address: "175.16.2.2", detected_interface: "lan", hostname: "tv" }]),
  })));
  assert.deepStrictEqual(rows.map(r => r.mac + "@" + r.ip), ["AA:BB:CC:00:00:04@175.16.2.2"]);

  // 8. a cookie is handed out but every read is 401: reported as a login that did not hold, not as empty tables
  msg = await fails(F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, {
    "GET /api/v2/monitor/system/status": { status: 401, body: "" },
  }))), /^https-auth: session-401/);

  // 9. wrong password / locked out / second factor: no session cookie -> https-auth with what the Forti answered
  for (const [digit, re] of [["0", /logincheck ענה 0/], ["2", /המשתמש נעול/], ["3", /דו-שלבי/]])
    await fails(F.fortiHttpsRead("f", 7443, "u", "p", forti({ "POST /logincheck": { status: 200, body: digit } })), new RegExp("^https-auth: .*" + re.source));

  // 10. FortiOS 7.6.3+ (as 7.6.9): /api/v2/authentication with request_key -> session_key, sent as "Authorization: Bearer" on
  //     every read; the cookie of /logincheck is not used; logout = DELETE /api/v2/authentication
  calls = []; let sentBody = null, bearerSeen = "", outAuth = "";
  const need = h => h.Authorization === "Bearer KEY76";
  rows = await F.fortiHttpsRead("f", 7443, "u", "p", forti({
    "POST /api/v2/authentication": x => { sentBody = JSON.parse(x.body); return { status: 200, body: { status_code: 5, status_message: "LOGIN_SUCCESS", session_key: "KEY76", session_key_timeout: "30" } }; },
    "GET /api/v2/monitor/system/status": x => need(x.headers) ? { status: 200, body: { version: "v7.6.9", vdom: "root", results: {} } } : { status: 401, body: "" },
    "GET /api/v2/monitor/network/arp": x => need(x.headers) ? ok([{ ip: "1.1.1.1", mac: "aa:bb:cc:00:00:05", interface: "Lan" }]) : { status: 401, body: "" },
    "GET /api/v2/monitor/system/dhcp": x => { bearerSeen = x.headers.Authorization; return need(x.headers) ? ok([{ ip: "175.16.2.201", mac: "bc:0f:9a:dd:4d:4b", interface: "Lan", hostname: "DVG_5402GF" }]) : { status: 401, body: "" }; },
    "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
    "DELETE /api/v2/authentication": x => { outAuth = x.headers.Authorization; return { status: 200, body: "{}" }; },
  }, calls));
  assert.strictEqual(rows.length, 2);
  assert.deepStrictEqual([sentBody.username, sentBody.secretkey, sentBody.password, sentBody.request_key, sentBody.ack_post_disclaimer, sentBody.ack_pre_disclaimer], ["u", "p", "p", true, true, true]);
  assert.strictEqual(bearerSeen, "Bearer KEY76");
  assert.ok(!calls.includes("POST /logincheck"), "the new login worked: the old one is not tried");
  await new Promise(r => setTimeout(r, 20));
  assert.strictEqual(outAuth, "Bearer KEY76");
  assert.ok(calls.includes("DELETE /api/v2/authentication") && !calls.includes("POST /logout"));

  // 10b. the same login with cookies only (no session_key in the answer): the cookies and the CSRF value are sent
  let sent = "";
  rows = await F.fortiHttpsRead("f", 443, "u", "p", forti(Object.assign({}, STATUS, {
    "POST /api/v2/authentication": { status: 200, body: { status_message: "LOGIN_SUCCESS", error: 0 }, cookies: ["session_key_443_ab=\"S\"; path=/", "ccsrf_token_443_ab=\"C76\"; path=/"] },
    "GET /api/v2/monitor/network/arp": ok([{ ip: "1.1.1.1", mac: "aa:bb:cc:00:00:05", interface: "lan" }]),
    "GET /api/v2/monitor/system/dhcp": ok([]), "GET /api/v2/monitor/switch-controller/detected-device": ok([]),
    "DELETE /api/v2/authentication": x => { sent = x.headers["X-CSRFTOKEN"]; return { status: 200, body: "" }; },
  })));
  assert.strictEqual(rows.length, 1);
  await new Promise(r => setTimeout(r, 20));
  assert.strictEqual(sent, "C76");

  // 10c. the Forti answers the new login and refuses it: reported with its own words, and /logincheck is NOT tried
  //      (a second attempt with the same password only brings the lock-out closer)
  calls = [];
  await fails(F.fortiHttpsRead("f", 7443, "u", "bad", forti({
    "POST /api/v2/authentication": { status: 401, body: { status_code: 0, status_message: "LOGIN_FAILED" } },
    "POST /logincheck": { status: 200, body: "0" },
  }, calls)), /^https-auth: LOGIN_FAILED$/);
  assert.deepStrictEqual(calls, ["POST /api/v2/authentication"]);

  // 11. a source that does not answer at all keeps its network error
  msg = await fails(F.fortiHttpsRead("f", 7443, "u", "p", forti(Object.assign({}, LOGIN_OLD, STATUS, {
    "GET /api/v2/monitor/network/arp": () => { const e = new Error("x"); e.code = "ETIMEDOUT"; throw e; },
    "GET /api/v2/monitor/system/dhcp": ok([]), "GET /api/v2/monitor/switch-controller/detected-device": ok([]), "GET /api/v2/monitor/user/device/query": ok([]),
    "GET /api/v2/monitor/system/dhcp?vdom=*": ok([]), "GET /api/v2/monitor/switch-controller/detected-device?vdom=*": ok([]), "GET /api/v2/monitor/user/device/query?vdom=*": ok([]),
  }))), /ARP: ETIMEDOUT · DHCP: 0 רשומות/);

  console.log("forti: all tests passed");
})().catch(e => { console.error(e); process.exit(1); });
