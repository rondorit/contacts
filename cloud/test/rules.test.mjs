// Automatic tests of the database rules (cloud/firestore.rules), run against the Firestore emulator:
//   cd cloud/test && npm install && npm test
// They cover the rules the security review touched: the plan (closed modules), the platform-only fields of an
// organisation, a stopped organisation, the public QR request, and that members of one organisation never reach another.
import { test, before, after, beforeEach } from "node:test";
import { readFileSync } from "node:fs";
import { initializeTestEnvironment, assertFails, assertSucceeds } from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, addDoc, collection } from "firebase/firestore";

let env;
const PLATFORM = "u-platform", OWNER = "u-owner", ADMIN = "u-admin", TECH = "u-tech", OTHER = "u-other";
const db = (uid, email) => env.authenticatedContext(uid, { email: email || uid + "@example.com", email_verified: true }).firestore();
// an e-mail + password account whose address was not verified yet
const unverified = (uid, email) => env.authenticatedContext(uid, { email, email_verified: false }).firestore();
const anon = () => env.unauthenticatedContext().firestore();

before(async () => {
  env = await initializeTestEnvironment({ projectId: "demo-onit", firestore: { rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") } });
});
after(() => env.cleanup());

async function seed(orgExtra = {}) {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (c) => {
    const d = c.firestore();
    await setDoc(doc(d, "orgs/beki"), { name: "Beki", owner: PLATFORM });
    await setDoc(doc(d, "orgs/beki/members", PLATFORM), { role: "admin" });
    await setDoc(doc(d, "orgs/acme"), { name: "Acme", owner: OWNER, ...orgExtra });
    await setDoc(doc(d, "orgs/acme/members", OWNER), { role: "admin" });
    await setDoc(doc(d, "orgs/acme/members", ADMIN), { role: "admin" });
    await setDoc(doc(d, "orgs/acme/members", TECH), { role: "tech" });
    await setDoc(doc(d, "orgs/acme/tickets/t1"), { title: "x", assigneeUid: TECH, updatedBy: ADMIN });
    await setDoc(doc(d, "orgs/acme/tasks/k1"), { title: "x", assigneeUid: TECH, updatedBy: ADMIN });
    await setDoc(doc(d, "orgs/acme/meetings/m1"), { title: "x", by: TECH });
    await setDoc(doc(d, "orgs/acme/projects/p1"), { name: "x" });
    await setDoc(doc(d, "orgs/acme/clients/c1"), { name: "x" });
    await setDoc(doc(d, "orgs/acme/reminders/r1"), { text: "x", by: TECH, for: TECH });
    await setDoc(doc(d, "public/qr1"), { type: "client", org: "acme", by: OWNER, client: "Dana" });
  });
}
beforeEach(() => seed());

const ticket = (uid) => ({ title: "new", assigneeUid: uid, updatedBy: uid });

test("an open plan: the team works as before", async () => {
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/tickets/n1"), ticket(TECH)));
  await assertSucceeds(updateDoc(doc(db(TECH), "orgs/acme/tickets/t1"), { title: "y" }));
  await assertSucceeds(addDoc(collection(db(TECH), "orgs/acme/tickets/t1/notes"), { text: "n", by: TECH }));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/tasks/n1"), ticket(TECH)));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/meetings/n1"), { title: "m", by: TECH }));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/projects/n1"), { name: "p" }));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/reminders/n1"), { text: "r", by: TECH, for: TECH }));
  await assertSucceeds(setDoc(doc(db(OWNER), "orgs/acme/clients/n1"), { name: "c" }));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/q1"), { type: "quote", org: "acme", by: OWNER }));
});

test("the plan: a closed module cannot be written to - by the owner either", async () => {
  await seed({ allowed: { tickets: false, tasks: false, projects: false, calendar: false, reminders: false, clients: false, quotes: false, attend: false } });
  for (const u of [TECH, ADMIN, OWNER]) {
    await assertFails(setDoc(doc(db(u), "orgs/acme/tickets/n-" + u), ticket(u)));
    await assertFails(updateDoc(doc(db(u), "orgs/acme/tickets/t1"), { title: "y" }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/tasks/n-" + u), ticket(u)));
    await assertFails(updateDoc(doc(db(u), "orgs/acme/tasks/k1"), { title: "y" }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/meetings/n-" + u), { title: "m", by: u }));
    await assertFails(updateDoc(doc(db(u), "orgs/acme/meetings/m1"), { title: "y" }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/projects/n-" + u), { name: "p" }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/reminders/n-" + u), { text: "r", by: u, for: u }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/clients/n-" + u), { name: "c" }));
    await assertFails(setDoc(doc(db(u), "public/q-" + u), { type: "quote", org: "acme", by: u }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/attend/a-" + u), { uid: u, name: "n", inAt: 1, outAt: 0 }));
  }
  await assertFails(addDoc(collection(db(TECH), "orgs/acme/tickets/t1/notes"), { text: "n", by: TECH }));
  await assertFails(addDoc(collection(db(TECH), "orgs/acme/tickets/t1/waOut"), { text: "hi", by: TECH }));
});

test("the plan: planning (sketches) is its own module, apart from the quotes", async () => {
  await seed({ allowed: { quotes: false } });   // quotes closed: the plans stay open
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/plans/p1"), { name: "p", by: TECH, updated: 1 }));
  await seed({ allowed: { plans: false } });    // planning closed: nobody writes, the owner neither; reading stays
  for (const u of [TECH, ADMIN, OWNER]) {
    await assertFails(setDoc(doc(db(u), "orgs/acme/plans/n-" + u), { name: "p", by: u, updated: 1 }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/planParts/n-" + u), { name: "part", w: 1, h: 1, by: u, at: 1 }));
  }
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/plans/p1")));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/q-plans"), { type: "quote", org: "acme", by: OWNER }));
});

test("diagrams: the team writes in its own name; the plan closes them with the planning module or by themselves", async () => {
  const flow = (uid, extra = {}) => ({ name: "net", kind: "net", client: "", data: "{}", by: uid, updatedBy: uid, updated: 1, ...extra });
  await seed();
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/flows/f1"), flow(TECH)));
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/flows/f1"), flow(TECH, { updatedBy: ADMIN, name: "net 2" })));   // a teammate edits, the author stays
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/flows/f1"), flow(ADMIN)));                       // taking the authorship
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/flows/f2"), flow(ADMIN, { updatedBy: TECH })));   // somebody else's name
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/flows/f2"), flow(TECH, { kind: "x" })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/flows/f2"), flow(TECH, { extra: 1 })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/flows/f2"), flow(TECH, { data: 5 })));
  await assertFails(setDoc(doc(db(OTHER), "orgs/acme/flows/f2"), flow(OTHER)));
  await assertFails(getDoc(doc(db(OTHER), "orgs/acme/flows/f1")));
  await assertFails(getDoc(doc(anon(), "orgs/acme/flows/f1")));
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/flows/f1")));
  await seed({ allowed: { plans: false } });                 // the planning module closed: the diagrams with it, the owner too
  for (const u of [TECH, OWNER]) await assertFails(setDoc(doc(db(u), "orgs/acme/flows/n-" + u), flow(u)));
  await seed({ allowed: { plans: false, flow: true } });     // ...unless the plan opens them by themselves
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/flows/f3"), flow(TECH)));
  await seed({ allowed: { flow: false } });
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/flows/f4"), flow(TECH)));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/plans/p-flow"), { name: "p", by: TECH, updated: 1 }));   // the plans stay open
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/flows/f3")));                                           // reading stays
});

test("AR measuring: a member hands his own result to the plan page; nobody else reads it", async () => {
  await seed();
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/arMeasure/ar1")));   // the page waits before the result exists
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/arMeasure/ar1"), { w: 4.18, h: 2.6, by: TECH, at: 1 }));
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/arMeasure/ar1")));
  await assertFails(getDoc(doc(db(ADMIN), "orgs/acme/arMeasure/ar1")));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/arMeasure/ar2"), { w: 4.18, h: 2.6, by: ADMIN, at: 1 }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/arMeasure/ar3"), { w: 400, h: 2.6, by: TECH, at: 1 }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/arMeasure/ar4"), { w: 4, h: 2.6, by: TECH, at: 1, note: "x" }));
  await assertFails(setDoc(doc(db(PLATFORM), "orgs/acme/arMeasure/ar5"), { w: 4, h: 2.6, by: PLATFORM, at: 1 }));
  await assertSucceeds(deleteDoc(doc(db(TECH), "orgs/acme/arMeasure/ar1")));
  await seed({ allowed: { plans: false } });
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/arMeasure/ar6"), { w: 4, h: 2.6, by: TECH, at: 1 }));
});

test("the plan: a closed module can still be read and cleaned up; the other modules stay open", async () => {
  await seed({ allowed: { tickets: false } });
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tickets/t1")));
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/tickets/t1")));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/tasks/n1"), ticket(TECH)));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/q1"), { type: "quote", org: "acme", by: OWNER }));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/c1"), { type: "client", org: "acme", by: OWNER }));
});

test("the plan, the limits, pilot and stop are the platform's: the owner and managers cannot change them", async () => {
  await seed({ allowed: { tickets: false }, aiDailyLimit: 50, botDailyLimit: 50 });
  for (const u of [OWNER, ADMIN, TECH]) {
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { allowed: {} }));
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { aiDailyLimit: 5000 }));
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { botDailyLimit: 5000 }));
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { pilot: true }));
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { suspended: false }));
  }
  await assertSucceeds(updateDoc(doc(db(PLATFORM), "orgs/acme"), { allowed: {}, pilot: true }));
  await assertFails(updateDoc(doc(db(PLATFORM), "orgs/acme"), { owner: PLATFORM }));
  await assertFails(setDoc(doc(db(OTHER), "orgs/mine"), { name: "x", owner: OTHER, pilot: true }));
  await assertFails(setDoc(doc(db(OTHER), "orgs/mine"), { name: "x", owner: OTHER, aiDailyLimit: 9999 }));
  await assertSucceeds(setDoc(doc(db(OTHER), "orgs/mine"), { name: "x", owner: OTHER }));
});

test("a stopped organisation: its members can do nothing in it", async () => {
  await seed({ suspended: true });
  for (const u of [OWNER, ADMIN, TECH]) {
    await assertFails(getDoc(doc(db(u), "orgs/acme/tickets/t1")));
    await assertFails(setDoc(doc(db(u), "orgs/acme/tickets/n-" + u), ticket(u)));
    await assertFails(updateDoc(doc(db(u), "orgs/acme"), { name: "y" }));
  }
  await assertSucceeds(getDoc(doc(db(OWNER), "orgs/acme")));   // they still see that it was stopped
});

test("someone outside the organisation reaches nothing in it", async () => {
  for (const d of [db(OTHER), anon()]) {
    await assertFails(getDoc(doc(d, "orgs/acme/tickets/t1")));
    await assertFails(getDoc(doc(d, "orgs/acme/clients/c1")));
    await assertFails(getDoc(doc(d, "orgs/acme/members", OWNER)));
    await assertFails(setDoc(doc(d, "orgs/acme/tickets/n1"), ticket(OTHER)));
  }
  await assertFails(setDoc(doc(db(OTHER), "orgs/acme/members", OTHER), { role: "admin" }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/members", TECH), { role: "admin" }));
  await assertFails(updateDoc(doc(db(ADMIN), "orgs/acme/members", TECH), { role: "admin" }));   // only the owner promotes
  await assertFails(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/t1")));   // the platform too, without support access
});

test("support access: the platform manager works in the organisation only while the owner keeps it open", async () => {
  await seed({ support: { until: Date.now() + 3600000 }, allowed: { tickets: false } });
  await assertSucceeds(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/t1")));
  await assertSucceeds(updateDoc(doc(db(PLATFORM), "orgs/acme/tickets/t1"), { title: "fixed" }));   // support is above the plan
  await seed({ support: { until: Date.now() - 1000 } });
  await assertFails(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/t1")));
});

test("the QR page: only a short report for an existing client page; server-only collections are closed", async () => {
  const ok = { k: "qr1", text: "no internet", name: "Dana", phone: "0501234567", at: 1 };
  await assertSucceeds(addDoc(collection(anon(), "requests"), ok));
  await assertFails(addDoc(collection(anon(), "requests"), { ...ok, k: "nope" }));
  await assertFails(addDoc(collection(anon(), "requests"), { ...ok, text: "x".repeat(1000) }));
  await assertFails(addDoc(collection(anon(), "requests"), { ...ok, org: "acme" }));
  await assertFails(getDoc(doc(anon(), "requests/x")));
  for (const p of ["qrRate/qr1", "waBot/123", "acctKeys/acme", "setupCodes/ABCDEFGH"]) {
    await assertFails(setDoc(doc(db(OWNER), p), { x: 1 }));
    if (!p.startsWith("setupCodes")) await assertFails(getDoc(doc(db(OWNER), p)));
  }
});

test("the test checklist and the daily counters: managers mark tests, nobody writes the server's fields", async () => {
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/qa/t"), { result: "fail", note: "n", by: ADMIN }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/qa/t2"), { result: "fail", note: "n", by: TECH }));
  await assertFails(updateDoc(doc(db(ADMIN), "orgs/acme/qa/t"), { issue: 7, by: ADMIN }));
  await assertFails(setDoc(doc(db(OWNER), "orgs/acme/meta/ai_2026-12-17"), { n: 0 }));
});

test("an invitation by e-mail: only a verified address takes it (e-mail + password accounts verify first)", async () => {
  await seed();
  await env.withSecurityRulesDisabled(async (c) => {
    await setDoc(doc(c.firestore(), "invites/new@example.com"), { orgId: "acme", role: "tech", name: "New" });
  });
  const member = { email: "new@example.com", name: "New", role: "tech" };
  // someone signed up with the invited address and a password, and did not open the verification mail
  await assertFails(getDoc(doc(unverified("u-fake", "new@example.com"), "invites/new@example.com")));
  await assertFails(setDoc(doc(unverified("u-fake", "new@example.com"), "orgs/acme/members/u-fake"), member));
  await assertFails(deleteDoc(doc(unverified("u-fake", "new@example.com"), "invites/new@example.com")));
  // an address the invitation is not for
  await assertFails(setDoc(doc(db("u-else", "else@example.com"), "orgs/acme/members/u-else"), member));
  // the invited person, verified (Google, or after the verification link): reads it, joins with the invited role only, removes it
  const me = db("u-new", "new@example.com");
  await assertSucceeds(getDoc(doc(me, "invites/new@example.com")));
  await assertFails(setDoc(doc(me, "orgs/acme/members/u-new"), { ...member, role: "admin" }));
  await assertSucceeds(setDoc(doc(me, "orgs/acme/members/u-new"), member));
  await assertSucceeds(deleteDoc(doc(me, "invites/new@example.com")));
});

test("monitoring: an agent PC writes the status and its notes on its own devices - never the address, never another PC's devices", async () => {
  await seed();
  await env.withSecurityRulesDisabled(async (c) => {
    const d = c.firestore();
    await setDoc(doc(d, "orgs/acme/members", "u-agent"), { role: "agent", pc: "PC1" });
    await setDoc(doc(d, "orgs/acme/monDevices/d1"), { name: "router", host: "10.0.0.5", site: "pc:PC1", st: "down" });
    await setDoc(doc(d, "orgs/acme/monDevices/d2"), { name: "other", host: "10.0.0.6", site: "pc:PC2", st: "up" });
  });
  const a = db("u-agent");
  // the status, as always
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { st: "up", ms: 3, at: 1, since: 1, checker: "PC1", err: "", base: 0 }));
  // with the notes beside it (Windows 1.9.7): what did not answer, up by the Forti's word, the address it answers on now
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { st: "up", at: 2, part: "ping", via: "mac", ipNow: "10.0.0.9" }));
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { at: 3, dname: "PC-Office-3", dvendor: "HP" }));     // the Forti's name for it
  await assertFails(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { at: 4, dname: "x".repeat(61) }));
  await assertFails(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { at: 4, name: "renamed by an agent" }));
  // the address itself is the managers' (the admin page and its passwords follow it)
  await assertFails(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { st: "up", at: 3, host: "203.0.113.6" }));
  await assertFails(updateDoc(doc(a, "orgs/acme/monDevices/d1"), { part: "x".repeat(200) }));
  await assertFails(updateDoc(doc(a, "orgs/acme/monDevices/d2"), { st: "down", at: 3 }));
  await assertSucceeds(updateDoc(doc(db(ADMIN), "orgs/acme/monDevices/d1"), { host: "10.0.0.9", hostPrev: "10.0.0.5", hostAt: 5 }));
});

test("device investigation: a manager asks; the agent PC of that site takes it and writes the data - never a password; the saved login is closed to everyone", async () => {
  await seed();
  await env.withSecurityRulesDisabled(async (c) => {
    const d = c.firestore();
    await setDoc(doc(d, "orgs/acme/members", "u-agent"), { role: "agent", pc: "PC1" });
    await setDoc(doc(d, "orgs/acme/devInv/q1"), { by: "server", state: "queued", pc: "PC1", mac: "AA:BB:CC:00:00:01" });
    await setDoc(doc(d, "orgs/acme/devInv/q2"), { by: "server", state: "queued", pc: "PC2", mac: "AA:BB:CC:00:00:02" });
    await setDoc(doc(d, "orgs/acme/devInv/r1"), { by: "server", state: "ready", pc: "PC1", mac: "AA:BB:CC:00:00:03", logins: [{ u: "admin", p: "secret", tag: "t1" }] });
    await setDoc(doc(d, "orgs/acme/devProfiles/AABBCC000001"), { mac: "AA:BB:CC:00:00:01", model: "X" });
    await setDoc(doc(d, "orgs/acme/devSecrets/AABBCC000001"), { u: "admin", sealed: "v1:xxxx" });
  });
  const a = db("u-agent");
  // a manager asks - without logins or a ready-made profile; a technician does not
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/devInv/n1"), { by: ADMIN, state: "ask", pc: "PC1", mac: "AA:BB:CC:00:00:09", host: "10.0.0.9" }));
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/devInv/n2"), { by: ADMIN, state: "ask", pc: "PC1", logins: [{ u: "a", p: "b" }] }));
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/devInv/n3"), { by: ADMIN, state: "queued", pc: "PC1" }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/devInv/n4"), { by: TECH, state: "ask", pc: "PC1" }));
  await assertFails(setDoc(doc(a, "orgs/acme/devInv/n5"), { by: "u-agent", state: "ask", pc: "PC1" }));
  // the agent takes its own queued request - not another PC's, and cannot jump to "ready" by itself
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/devInv/q1"), { state: "take", agentAt: 1 }));
  await assertFails(updateDoc(doc(a, "orgs/acme/devInv/q2"), { state: "take", agentAt: 1 }));
  await assertFails(getDoc(doc(a, "orgs/acme/devInv/q2")));
  await assertFails(updateDoc(doc(a, "orgs/acme/devInv/q1"), { state: "ready" }));
  // ready: the logins must leave with the first write; then the data
  await assertFails(updateDoc(doc(a, "orgs/acme/devInv/r1"), { state: "collecting", agentAt: 2 }));
  const { deleteField } = await import("firebase/firestore");
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/devInv/r1"), { state: "collecting", agentAt: 2, logins: deleteField() }));
  await assertFails(updateDoc(doc(a, "orgs/acme/devInv/r1"), { state: "analyzing", data: { x: 1 }, profile: { model: "fake" } }));
  await assertSucceeds(updateDoc(doc(a, "orgs/acme/devInv/r1"), { state: "analyzing", data: { login: { tag: "t1" } } }));
  await assertFails(updateDoc(doc(a, "orgs/acme/devInv/r1"), { state: "err", err: "late" }));   // analyzing is the server's
  // the file: managers read, nobody writes; the sealed login: nobody at all (the server shows it to a manager)
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/devProfiles/AABBCC000001")));
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/devProfiles/AABBCC000001")));
  await assertFails(setDoc(doc(db(OWNER), "orgs/acme/devProfiles/AABBCC000001"), { model: "Y" }));
  for (const u of [OWNER, ADMIN, TECH, "u-agent", OTHER]) await assertFails(getDoc(doc(db(u), "orgs/acme/devSecrets/AABBCC000001")));
  await assertFails(setDoc(doc(db(OWNER), "orgs/acme/devSecrets/AABBCC000001"), { u: "x" }));
});

test("the bot's exclusion list: the team reads it, only managers write it, nobody outside", async () => {
  const list = (uid) => ({ items: [{ phone: "0501234567", name: "x" }], at: 1, by: uid });
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/botSkip/list"), list(ADMIN)));
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/botSkip/list")));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/botSkip/list"), list(TECH)));
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/botSkip/other"), list(ADMIN)));
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/botSkip/list"), { ...list(ADMIN), extra: 1 }));
  await assertFails(getDoc(doc(db(OTHER), "orgs/acme/botSkip/list")));
});

test("a wall's photo in a communications plan: the team only, the writer's own name, a JPEG of a limited size", async () => {
  const photo = (uid, extra = {}) => ({ by: uid, at: 1, img: "data:image/jpeg;base64,AAAA", x1: 0, x2: 5, z1: 0, z2: 2.6, ...extra });
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/plans/pl1"), { id: "pl1", name: "room", by: TECH, updated: 1, data: "{}" }));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/plans/pl1/photos/ph1"), photo(TECH)));
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/plans/pl1/photos/ph1")));
  await assertFails(getDoc(doc(db(OTHER), "orgs/acme/plans/pl1/photos/ph1")));
  await assertFails(getDoc(doc(anon(), "orgs/acme/plans/pl1/photos/ph1")));
  await assertFails(setDoc(doc(db(OTHER), "orgs/acme/plans/pl1/photos/ph2"), photo(OTHER)));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/plans/pl1/photos/ph2"), photo(ADMIN)));               // somebody else's name
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/plans/pl1/photos/ph2"), photo(TECH, { extra: 1 })));   // an unknown field
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/plans/pl1/photos/ph2"), photo(TECH, { img: "<svg onload=alert(1)>" })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/plans/pl1/photos/ph2"), photo(TECH, { img: "data:image/jpeg;base64," + "A".repeat(960000) })));
  await assertFails(deleteDoc(doc(db(OTHER), "orgs/acme/plans/pl1/photos/ph1")));
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/plans/pl1/photos/ph1")));
});

test("the plans' product catalogue: the team reads and writes in its own name, limited fields and picture; managers or the writer delete", async () => {
  const part = (uid, extra = {}) => ({ name: "RJ45 x2", maker: "M", sku: "123", w: 8.5, h: 8.5, price: 40, end: true, by: uid, at: 1, ...extra });
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/planParts/p1"), part(TECH, { img: "data:image/jpeg;base64,AAAA" })));
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/planParts/p1")));
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/planParts/p1"), part(ADMIN, { price: 45 })));
  await assertFails(getDoc(doc(db(OTHER), "orgs/acme/planParts/p1")));
  await assertFails(setDoc(doc(db(OTHER), "orgs/acme/planParts/p2"), part(OTHER)));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(ADMIN)));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(TECH, { name: "" })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(TECH, { w: "8" })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(TECH, { extra: 1 })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(TECH, { img: "javascript:alert(1)" })));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/planParts/p2"), part(TECH, { img: "data:image/jpeg;base64," + "A".repeat(300000) })));
  await assertFails(deleteDoc(doc(db(TECH), "orgs/acme/planParts/p1")));     // written last by the manager
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/planParts/p1")));
});
