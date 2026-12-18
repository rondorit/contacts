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
const db = (uid, email) => env.authenticatedContext(uid, { email: email || uid + "@example.com" }).firestore();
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

test("the plan: a closed module can still be read and cleaned up; the other modules stay open", async () => {
  await seed({ allowed: { tickets: false } });
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tickets/t1")));
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/tickets/t1")));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/tasks/n1"), ticket(TECH)));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/q1"), { type: "quote", org: "acme", by: OWNER }));
  await assertSucceeds(setDoc(doc(db(OWNER), "public/c1"), { type: "client", org: "acme", by: OWNER }));
});

test("the monitoring module: closed in the plan = nothing is added or reported; reading and cleaning up stay", async () => {
  const dev = { name: "router", host: "10.0.0.1", site: "cloud", on: true };
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/monDevices/d1"), dev));   // open plan: as before
  await assertSucceeds(updateDoc(doc(db(ADMIN), "orgs/acme/monDevices/d1"), { st: "up", at: 1 }));
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/monAgents/pc1"), { at: 1 }));
  await assertSucceeds(setDoc(doc(db(ADMIN), "orgs/acme/netRecs/aabbccddeeff"), { who: "Dana" }));
  await assertSucceeds(addDoc(collection(db(ADMIN), "orgs/acme/monReq"), { by: ADMIN, dev: "all" }));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/monDevices/d2"), dev));   // managers add devices
  await env.withSecurityRulesDisabled((c) => updateDoc(doc(c.firestore(), "orgs/acme"), { allowed: { monitor: false } }));
  for (const u of [ADMIN, OWNER]) {
    await assertFails(setDoc(doc(db(u), "orgs/acme/monDevices/n-" + u), dev));
    await assertFails(updateDoc(doc(db(u), "orgs/acme/monDevices/d1"), { st: "down", at: 2 }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/monAgents/pc2"), { at: 2 }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/monScans/pc1"), { at: 2, hosts: [] }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/monFdb/pc1"), { at: 2 }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/netRecs/001122334455"), { who: "x" }));
    await assertFails(setDoc(doc(db(u), "orgs/acme/routerMap/001122334455"), { who: "x" }));
    await assertFails(addDoc(collection(db(u), "orgs/acme/monReq"), { by: u, dev: "all" }));
    await assertFails(addDoc(collection(db(u), "orgs/acme/agentCodes"), { by: u, client: "", clientPhone: "", at: 1 }));
    await assertFails(addDoc(collection(db(u), "orgs/acme/routerDiag"), { by: u, state: "ask", dev: "d1" }));
  }
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/monDevices/d1")));
  await assertSucceeds(setDoc(doc(db(TECH), "orgs/acme/tickets/n1"), ticket(TECH)));   // the other modules stay open
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/monDevices/d1")));
  await assertSucceeds(deleteDoc(doc(db(ADMIN), "orgs/acme/netRecs/aabbccddeeff")));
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

// ---- the permission checks of the pre-pilot list (checklist ids in brackets): what the cloud itself lets each person do
const TECH2 = "u-tech2", AGENT = "u-agent";
async function seedTeam(orgExtra = {}) {
  await seed(orgExtra);
  await env.withSecurityRulesDisabled(async (c) => {
    const d = c.firestore();
    await setDoc(doc(d, "orgs/acme/members", TECH2), { role: "tech" });
    await setDoc(doc(d, "orgs/acme/members", AGENT), { role: "agent", pc: "pc1" });
    await setDoc(doc(d, "orgs/acme/tickets/t2"), { title: "other's", assigneeUid: TECH2, updatedBy: ADMIN });
    await setDoc(doc(d, "orgs/acme/tickets/t3"), { title: "nobody's", assigneeUid: "", updatedBy: ADMIN });
    await setDoc(doc(d, "orgs/acme/tasks/k2"), { title: "other's", assigneeUid: TECH2, updatedBy: ADMIN });
    await setDoc(doc(d, "orgs/acme/tickets/t2/notes/n1"), { text: "private", by: TECH2 });
    await setDoc(doc(d, "orgs/beki/tickets/b1"), { title: "Beki's", assigneeUid: PLATFORM, updatedBy: PLATFORM });
    await setDoc(doc(d, "orgs/beki/clients/bc1"), { name: "Beki's client" });
  });
}

test("[perm-tech-own] [tk-tech-only-mine] a technician reaches only the tickets and tasks assigned to him; a manager reaches all", async () => {
  await seedTeam();
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tickets/t1")));
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/tickets/t2")));          // another technician's
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/tickets/t3")));          // not assigned
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/tickets/t2/notes/n1")));
  await assertFails(updateDoc(doc(db(TECH), "orgs/acme/tickets/t2"), { title: "mine now" }));
  await assertFails(updateDoc(doc(db(TECH), "orgs/acme/tickets/t2"), { assigneeUid: TECH }));   // cannot take it
  await assertFails(updateDoc(doc(db(TECH), "orgs/acme/tickets/t1"), { assigneeUid: TECH2 }));  // cannot hand his own on
  await assertFails(deleteDoc(doc(db(TECH), "orgs/acme/tickets/t1")));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/tickets/n9"), { title: "x", assigneeUid: TECH2, updatedBy: TECH }));   // opens only for himself
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tasks/k1")));
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/tasks/k2")));
  for (const id of ["t1", "t2", "t3"]) await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/tickets/" + id)));
  await assertSucceeds(updateDoc(doc(db(ADMIN), "orgs/acme/tickets/t3"), { assigneeUid: TECH, updatedBy: ADMIN }));   // [tk-assign]
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tickets/t3")));       // assigned to him: now he sees it
});

test("[perm-isolation] a member of one organisation reaches nothing of another - the pilot's technician and Beki", async () => {
  await seedTeam();
  for (const u of [TECH, ADMIN, OWNER]) {
    await assertFails(getDoc(doc(db(u), "orgs/beki/tickets/b1")));
    await assertFails(getDoc(doc(db(u), "orgs/beki/clients/bc1")));
    await assertFails(getDoc(doc(db(u), "orgs/beki/members", PLATFORM)));
    await assertFails(setDoc(doc(db(u), "orgs/beki/tickets/x-" + u), ticket(u)));
    await assertFails(setDoc(doc(db(u), "orgs/beki/members", u), { role: "admin" }));
  }
  await assertFails(getDoc(doc(db(PLATFORM), "orgs/acme/clients/c1")));      // and the other way, without support access
});

test("[cl-team-list] the cloud client list: the whole team when the owner opened it to all, managers only otherwise; only the owner edits", async () => {
  await seedTeam({ clients: { on: true, who: "all" } });
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/clients/c1")));
  await assertFails(setDoc(doc(db(TECH), "orgs/acme/clients/c9"), { name: "x" }));
  await assertFails(setDoc(doc(db(ADMIN), "orgs/acme/clients/c9"), { name: "x" }));
  await assertSucceeds(setDoc(doc(db(OWNER), "orgs/acme/clients/c9"), { name: "x" }));
  await seedTeam({ clients: { on: true, who: "admins" } });
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/clients/c1")));
  await assertSucceeds(getDoc(doc(db(ADMIN), "orgs/acme/clients/c1")));
});

test("a monitoring agent PC is a member for the monitoring only - no tickets, clients or meetings", async () => {
  await seedTeam();
  for (const p of ["tickets/t1", "clients/c1", "meetings/m1", "tasks/k1", "projects/p1"]) await assertFails(getDoc(doc(db(AGENT), "orgs/acme/" + p)));
  await assertFails(setDoc(doc(db(AGENT), "orgs/acme/tickets/a1"), ticket(AGENT)));
  await assertSucceeds(setDoc(doc(db(AGENT), "orgs/acme/monAgents/pc1"), { at: 1 }));
  await assertFails(setDoc(doc(db(AGENT), "orgs/acme/monAgents/pc2"), { at: 1 }));   // only its own PC
});

test("[perm-support] [support-until-done] support access: only the real owner opens it, it holds until closed, and closing ends it", async () => {
  await seedTeam();
  const far = Date.now() + 365 * 86400000;   // "until support finishes"
  await assertFails(updateDoc(doc(db(ADMIN), "orgs/acme"), { support: { until: far } }));      // a manager cannot open it
  await assertFails(updateDoc(doc(db(PLATFORM), "orgs/acme"), { support: { until: far } }));   // nor the platform for itself
  await assertFails(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/t2")));
  await assertSucceeds(updateDoc(doc(db(OWNER), "orgs/acme"), { support: { until: far } }));
  for (const id of ["t1", "t2", "t3"]) await assertSucceeds(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/" + id)));   // the owner's rights
  await assertSucceeds(getDoc(doc(db(PLATFORM), "orgs/acme/clients/c1")));
  await assertSucceeds(updateDoc(doc(db(PLATFORM), "orgs/acme/tickets/t2"), { title: "fixed by support" }));
  await assertFails(updateDoc(doc(db(PLATFORM), "orgs/acme"), { owner: PLATFORM }));           // support never takes the organisation
  await assertFails(getDoc(doc(db(OTHER), "orgs/acme/tickets/t1")));                           // open for the platform only
  await assertSucceeds(updateDoc(doc(db(OWNER), "orgs/acme"), { support: { until: 0 } }));     // closed
  await assertFails(getDoc(doc(db(PLATFORM), "orgs/acme/tickets/t1")));
});

test("[org-suspend] a stopped organisation: closed for its team, and open again as it was once the platform restores it", async () => {
  await seedTeam();
  await assertSucceeds(updateDoc(doc(db(PLATFORM), "orgs/acme"), { suspended: true, suspendNote: "unpaid" }));
  await assertFails(getDoc(doc(db(TECH), "orgs/acme/tickets/t1")));
  await assertFails(getDoc(doc(db(OWNER), "orgs/acme/clients/c1")));
  await assertFails(updateDoc(doc(db(OWNER), "orgs/acme"), { suspended: false }));             // the customer cannot restore himself
  await assertFails(updateDoc(doc(db(PLATFORM), "orgs/beki"), { suspended: true }));           // the platform's own is never stopped
  await assertSucceeds(updateDoc(doc(db(PLATFORM), "orgs/acme"), { suspended: false }));
  await assertSucceeds(getDoc(doc(db(TECH), "orgs/acme/tickets/t1")));                         // the data is back as it was
});
