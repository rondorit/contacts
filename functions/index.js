// On IT - server side (Firebase Cloud Functions, gen 2).
// Push notifications: a technician gets a push when a ticket/task is assigned to him or the
// manager adds a note; the managers get a push when a technician changes status or adds a note.
// Device tokens live in users/{uid}.fcmTokens (written by the app / web app).
const { onDocumentWritten, onDocumentCreated, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { setGlobalOptions } = require("firebase-functions/v2");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();
setGlobalOptions({ region: "europe-west1", maxInstances: 3, memory: "256MiB" });
const db = admin.firestore();

// ---------------------------------------------------------------- operating costs
// Every paid API call (Claude, Gemini on Vertex, Google Maps) is counted per day, per organisation and per kind of request
// in costs/{YYYY-MM-DD}, for the costs report (a.html, platform manager). Prices are list prices in USD and are estimates.
const { AsyncLocalStorage } = require("async_hooks");
const costCtx = new AsyncLocalStorage();
const MAPS_USD = [["places.googleapis.com", 0.032], ["routes.googleapis.com", 0.01], ["maps.googleapis.com/maps/api/geocode", 0.005], ["maps.googleapis.com", 0.005]];
const fetch0 = globalThis.fetch;
globalThis.fetch = async (url, opt) => {
  const r = await fetch0(url, opt);
  try {
    const u = String(url && url.url ? url.url : url);
    let usd = 0;
    if (u.includes("api.anthropic.com")) usd = costOf(await r.clone().json()).costUsd;
    else if (u.includes("aiplatform.googleapis.com")) {
      const m = (await r.clone().json()).usageMetadata || {};
      usd = (m.promptTokenCount || 0) * 1 / 1e6 + (m.candidatesTokenCount || 0) * 2.5 / 1e6;
    } else { const p = MAPS_USD.find(([h]) => u.includes(h)); if (p && r.ok) usd = p[1]; }
    if (usd > 0) {
      const c = costCtx.getStore() || { org: "_other", kind: process.env.K_SERVICE || process.env.FUNCTION_TARGET || "other" };
      costAdd(c.org, c.kind, usd);
    }
  } catch (e) { /* counting never breaks a call */ }
  return r;
};
function costAdd(org, kind, usd) {
  const inc = admin.firestore.FieldValue.increment;
  const day = new Date(Date.now() + 2 * 3600000).toISOString().slice(0, 10);   // Israel day (approx.)
  const o = String(org || "_other").replace(/[.\/]/g, "_"), k = String(kind || "other").replace(/[.\/]/g, "_");
  return db.doc(`costs/${day}`).set({ day, usd: inc(usd), n: inc(1), o: { [o]: { usd: inc(usd), n: inc(1), k: { [k]: inc(usd) } } }, k: { [k]: inc(usd) } }, { merge: true })
    .catch(() => { });
}

// The calendar day in Israel (YYYY-MM-DD, summer time included): the daily limits and counters start again at midnight in
// Israel, not at 02:00 / 03:00 (midnight UTC).
const IL_DAY = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Jerusalem", year: "numeric", month: "2-digit", day: "2-digit" });
const ilDay = (t) => IL_DAY.format(new Date(t || Date.now()));
const STATUS = { "Open": "\u05E4\u05EA\u05D5\u05D7\u05D4", "In progress": "\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC", "Waiting for client": "\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7", "Waiting for outsourcing": "\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5", "Closed": "\u05E1\u05D2\u05D5\u05E8\u05D4" };
const he = (s) => STATUS[s] || s || "";

async function tokensOf(uids) {
  const out = [];
  for (const u of new Set(uids.filter(Boolean))) {
    const d = await db.doc(`users/${u}`).get();
    for (const t of (d.get("fcmTokens") || [])) out.push({ uid: u, token: t });
  }
  return out;
}

async function admins(org, except) {
  const q = await db.collection(`orgs/${org}/members`).where("role", "==", "admin").get();
  return q.docs.map((d) => d.id).filter((u) => u !== except);
}

async function send(uids, title, body, data) {
  const list = await tokensOf(uids);
  if (!list.length) return;
  const res = await admin.messaging().sendEachForMulticast({
    tokens: list.map((x) => x.token),
    // Data message: the Android app builds the notification itself (works in foreground too).
    data: Object.assign({ title, body }, data),
    android: { priority: "high" },
    // Web / iPhone (PWA) show this one.
    webpush: {
      notification: { title, body, icon: "/contacts/icon.svg", dir: "rtl", lang: "he" },
      fcmOptions: { link: "/contacts/" },
    },
  });
  // Drop tokens of uninstalled apps / signed-out browsers.
  const dead = [];
  res.responses.forEach((r, i) => {
    const c = r.error && r.error.code;
    if (c === "messaging/registration-token-not-registered" || c === "messaging/invalid-registration-token") dead.push(list[i]);
  });
  for (const x of dead) {
    await db.doc(`users/${x.uid}`).update({ fcmTokens: admin.firestore.FieldValue.arrayRemove(x.token) }).catch(() => {});
  }
}

function changed(a, b, f) { return (a ? a[f] : undefined) !== (b ? b[f] : undefined); }

exports.ticketPush = onDocumentWritten("orgs/{org}/tickets/{id}", async (ev) => {
  const before = ev.data.before.exists ? ev.data.before.data() : null;
  const after = ev.data.after.exists ? ev.data.after.data() : null;
  if (!after) return;
  const org = ev.params.org;
  const by = after.updatedBy || "";
  const tech = after.assigneeUid || "";
  const title = after.title || "\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA";
  if (after.portalToken) await portalPage(org, after);
  const client = after.clientName || "";
  const data = { kind: "ticket", org, doc: ev.params.id };
  if (before) await waStatusNotify(org, ev.params.id, before, after).catch((x) => console.error("waStatusNotify", x.message));

  // a new ticket (the bot, a client, the web, a team member): the managers hear about it at once
  if (!before && !after.quiet) {   // quiet: a monitoring ticket of a device set to tell only the client
    const to = (await admins(org, by)).filter((u) => u !== tech);
    const src = after.source === "whatsapp" ? "\uD83E\uDD16 " : after.source ? "\uD83D\uDD33 " : "";
    if (to.length) await send(to, "\uD83C\uDD95 " + src + "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4: " + title, [client, after.description].filter(Boolean).join(" \u2022 ").slice(0, 300), data);
  }
  if (tech && changed(before, after, "assigneeUid") && tech !== by) {
    await send([tech], "\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D4\u05D5\u05E7\u05E6\u05EA\u05D4 \u05DC\u05DA", [title, client, after.clientAddress].filter(Boolean).join(" \u2022 "), data);
    return;
  }
  const fromTech = tech && by === tech;
  if (changed(before, after, "lastNote") && after.lastNote) {
    // from the technician → the managers; from anyone else (a client in WhatsApp, the web, a manager) → the technician and the managers
    const to = fromTech ? await admins(org, by) : [tech].concat(await admins(org, by));
    await send(to.filter((u) => u && u !== by), "\uD83D\uDCAC " + title, after.lastNote, data);
  }
  if (before && changed(before, after, "status") && fromTech) {
    await send(await admins(org, by), "\uD83D\uDD04 " + (after.assigneeName || "\u05D8\u05DB\u05E0\u05D0\u05D9") + ": " + he(after.status), [title, client].filter(Boolean).join(" \u2022 "), data);
  }
  if (after.arrivedAt && changed(before, after, "arrivedAt")) {
    const t = new Date(after.arrivedAt).toLocaleTimeString("he-IL", { hour: "2-digit", minute: "2-digit", timeZone: "Asia/Jerusalem" });
    await send(await admins(org, after.arrivedBy || by), "\uD83D\uDCCD " + (after.assigneeName || "\u05D8\u05DB\u05E0\u05D0\u05D9") + " \u05D4\u05D2\u05D9\u05E2 \u05DC\u05DC\u05E7\u05D5\u05D7 " + t, [client, title].filter(Boolean).join(" \u2022 "), data);
  }
  if (before && changed(before, after, "outStatus") && fromTech && after.outStatus) {
    await send(await admins(org, by), "\uD83D\uDCE6 " + title, "\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5: " + after.outStatus, data);
  }
});

exports.taskPush = onDocumentWritten("orgs/{org}/tasks/{id}", async (ev) => {
  const before = ev.data.before.exists ? ev.data.before.data() : null;
  const after = ev.data.after.exists ? ev.data.after.data() : null;
  if (!after) return;
  const org = ev.params.org;
  const by = after.updatedBy || "";
  const tech = after.assigneeUid || "";
  const data = { kind: "task", org, doc: ev.params.id };
  if (tech && changed(before, after, "assigneeUid") && tech !== by) {
    await send([tech], "\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D4\u05D5\u05E7\u05E6\u05EA\u05D4 \u05DC\u05DA", [after.title, after.client].filter(Boolean).join(" \u2022 "), data);
    return;
  }
  if (before && tech && by === tech && !before.doneAt && after.doneAt) {
    await send(await admins(org, by), "\u2714 " + (after.assigneeName || "\u05D8\u05DB\u05E0\u05D0\u05D9") + " \u05E1\u05D9\u05D9\u05DD \u05DE\u05E9\u05D9\u05DE\u05D4", after.title || "", data);
  }
});

// ---------------------------------------------------------------- the phones' watchdog, from the server
// Each phone that runs the routine bot check writes orgs/{org}/heartbeat/{uid} = {at, every, after (min), watch, bad[], badSince, bot, name, ver, token}.
// Every 10 minutes: a phone that went silent gets a high-priority wake-up ping first; still silent -> its owner's OTHER devices
// (web app / computer / another phone) and the org owner are told. A fault the phone reports for 20+ minutes is forwarded too.
async function hbPush(uids, except, title, body) {
  const list = (await tokensOf(uids)).filter((x) => x.token !== except);
  if (!list.length) return 0;
  await admin.messaging().sendEachForMulticast({
    tokens: list.map((x) => x.token),
    data: { title, body, kind: "watchdog" },
    android: { priority: "high" },
    webpush: { notification: { title, body, icon: "/contacts/icon.svg", dir: "rtl", lang: "he" }, fcmOptions: { link: "/contacts/" } },
  }).catch((e) => console.error("hbPush", e.message));
  return list.length;
}

const hbTime = (t) => new Date(t).toLocaleString("he-IL", { timeZone: "Asia/Jerusalem", weekday: "short", hour: "2-digit", minute: "2-digit" });

exports.heartbeatWatch = onSchedule({ schedule: "every 10 minutes", timeZone: "Asia/Jerusalem" }, async () => {
  const now = Date.now();
  const orgs = await db.collection("orgs").get();
  for (const o of orgs.docs) {
    if (o.get("suspended") === true) continue;   // ⛔ stopped by the platform
    const hs = await o.ref.collection("heartbeat").get();
    if (hs.empty) continue;
    const owner = o.get("owner");
    for (const d of hs.docs) {
      const h = d.data(), uid = d.id;
      if (!h.watch || !h.at) continue;
      const to = [uid].concat(owner && owner !== uid ? [owner] : []);
      const who = (h.uname ? h.uname + " – " : "") + (h.name || "הטלפון");
      const after = Math.max(30, Number(h.after) || 90) * 60000;
      const upd = {};
      if (now - h.at > after) {
        if (!h.pingAt || h.pingAt < h.at) {
          // wake it first: a phone in deep sleep answers a high-priority ping
          if (h.token) await admin.messaging().send({ token: h.token, data: { kind: "wdping" }, android: { priority: "high", ttl: 600000 } }).catch(() => { });
          upd.pingAt = now;
        } else if (now - h.pingAt > 8 * 60000 && (!h.alertedAt || h.alertedAt < h.at || now - h.alertedAt > 6 * 3600000)) {
          await hbPush(to, h.token, "📵 " + "הטלפון הפסיק לדווח: " + who,
            "דיווח אחרון מהטלפון: " + hbTime(h.at) + ". ייתכן שהוא כבוי, בלי אינטרנט, או ש-On IT נעצר בו" +
            (h.bot ? " – הבוט בטלפון לא עונה עכשיו." : "."));
          upd.alertedAt = now;
        }
      } else if (h.alertedAt && h.at > h.alertedAt) {
        await hbPush(to, h.token, "✅ " + "הטלפון חזר לדווח: " + who, "הבוטים נבדקו שוב ב-" + hbTime(h.at) + ".");
        upd.alertedAt = 0;
      }
      const bad = Array.isArray(h.bad) ? h.bad : [];
      if (bad.length && h.badSince && now - h.badSince > 20 * 60000 && now - h.at < after && (h.badSent || 0) < h.badSince) {
        await hbPush(to, h.token, "⚠️ " + "תקלה בבוטים: " + who, bad.slice(0, 4).join("\n").slice(0, 600));
        upd.badSent = now;
      }
      if (Object.keys(upd).length) await d.ref.set(upd, { merge: true });
    }
  }
});

// Task due reminders for technicians (every 5 minutes). Each task is pushed once per due time.
exports.taskDue = onSchedule({ schedule: "every 5 minutes", timeZone: "Asia/Jerusalem" }, async () => {
  const now = Date.now();
  const orgs = await db.collection("orgs").get();
  for (const o of orgs.docs) {
    if (o.get("suspended") === true) continue;   // ⛔ stopped by the platform
    const q = await db.collection(`orgs/${o.id}/tasks`).where("dueAt", "<=", now).where("dueAt", ">", now - 6 * 3600 * 1000).get();
    for (const d of q.docs) {
      const k = d.data();
      if (k.doneAt || !k.assigneeUid || k.pushedDue === k.dueAt) continue;
      await d.ref.update({ pushedDue: k.dueAt });
      await send([k.assigneeUid], "\u23F0 " + (k.title || "\u05DE\u05E9\u05D9\u05DE\u05D4"), [k.client, k.notes].filter(Boolean).join(" \u2022 ") || "\u05D4\u05D2\u05D9\u05E2 \u05DE\u05D5\u05E2\u05D3 \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4",
        { kind: "task", org: o.id, doc: d.id });
    }
  }
});

// Weekly summary for managers: Sunday 07:30.
// A reminder a team member sent: push to the person it is for.
exports.reminderPush = onDocumentCreated("orgs/{org}/reminders/{id}", async (ev) => {
  if (await orgOff(ev.params.org)) return;   // ⛔
  const r = ev.data.data() || {};
  if (!r.for || r.for === r.by || r.deleted) return;
  const when = r.when ? new Date(r.when).toLocaleString("he-IL", { timeZone: "Asia/Jerusalem", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" }) : "";
  await send([r.for], "\uD83D\uDD14 " + "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE" + (r.byName || ""), (r.text || "") + (when ? " \u2013 " + when : ""), { kind: "reminder", org: ev.params.org, doc: ev.params.id });
});

// ---------------------------------------------------------------- attendance enforcement
// Who hears about a worker: the managers; about a manager – the owner (the super user).
async function bosses(org, uid) {
  const m = await db.doc(`orgs/${org}/members/${uid}`).get();
  if (m.exists && m.get("role") === "admin") {
    const ow = (await db.doc(`orgs/${org}`).get()).get("owner");
    return ow && ow !== uid ? [ow] : [];
  }
  return admins(org, uid);
}

const ATT_SAY = {
  "in:mock": "\u05de\u05d9\u05e7\u05d5\u05dd \u05de\u05d6\u05d5\u05d9\u05e3 \u05d1\u05db\u05e0\u05d9\u05e1\u05d4",
  "out:mock": "\u05de\u05d9\u05e7\u05d5\u05dd \u05de\u05d6\u05d5\u05d9\u05e3 \u05d1\u05d9\u05e6\u05d9\u05d0\u05d4",
  "in:outside": "\u05db\u05e0\u05d9\u05e1\u05d4 \u05de\u05d7\u05d5\u05e5 \u05dc\u05de\u05e7\u05d5\u05dd \u05de\u05d5\u05db\u05e8",
  "arrive:far": "\"\u05d4\u05d2\u05e2\u05ea\u05d9\" \u05e8\u05d7\u05d5\u05e7 \u05de\u05d4\u05dc\u05e7\u05d5\u05d7",
};
const attSay = (f) => (ATT_SAY[String(f).split(" ")[0]] || f) + (String(f).includes(" ") ? " " + String(f).slice(String(f).indexOf(" ") + 1) : "");

// An immediate alert the worker's phone raised (did not clock in, forgot to clock out…).
exports.attendAlertPush = onDocumentCreated("orgs/{org}/attendAlerts/{id}", async (ev) => {
  const a = ev.data.data() || {};
  if (!a.uid) return;
  await send(await bosses(ev.params.org, a.uid), "\u23F1\uFE0F " + (a.name || ""), a.text || "", { kind: "attend", org: ev.params.org, doc: ev.params.id });
});

// Every shift write: a punch that reached the server long after its time is held for approval ("approve");
// managers hear about requests, held shifts and suspicious marks ("alerts").
exports.attendGuard = onDocumentWritten("orgs/{org}/attend/{id}", async (ev) => {
  const b = ev.data.before.exists ? ev.data.before.data() : null;
  const a = ev.data.after.exists ? ev.data.after.data() : null;
  if (!a || !a.uid) return;
  const org = ev.params.org;
  const writer = a.by || a.uid;
  if (writer !== a.uid) return;   // a manager's own change
  const pol = await db.doc(`orgs/${org}/attendPolicy/${a.uid}`).get();
  const f = pol.exists ? (pol.get("f") || []) : [];
  if (!f.length) return;
  const now = Date.parse(ev.time) || Date.now(), far = 20 * 60000;
  const upd = {};
  if (f.includes("approve") && !a.pending) {
    if (!b && Math.abs(a.inAt - now) > far) upd.pending = true;
    if (b && !b.outAt && a.outAt && Math.abs(a.outAt - now) > far) upd.pending = true;
    if (upd.pending) upd.flags = admin.firestore.FieldValue.arrayUnion("late:sync");
  }
  if (Object.keys(upd).length) await ev.data.after.ref.update(upd);
  const to = await bosses(org, a.uid);
  const data = { kind: "attend", org, doc: ev.params.id };
  const day = new Date(a.inAt).toLocaleDateString("he-IL", { timeZone: "Asia/Jerusalem", day: "numeric", month: "numeric" });
  if (a.req && !(b && b.req)) {
    await send(to, "\u270B " + (a.name || "") + ": \u05d1\u05e7\u05e9\u05ea \u05ea\u05d9\u05e7\u05d5\u05df \u05e9\u05e2\u05d5\u05ea", day + (a.req.note ? " \u2013 " + a.req.note : ""), data);
  } else if ((a.pending || upd.pending) && !(b && b.pending)) {
    await send(to, "\u23F3 " + (a.name || "") + ": \u05d3\u05d9\u05d5\u05d5\u05d7 \u05de\u05de\u05ea\u05d9\u05df \u05dc\u05d0\u05d9\u05e9\u05d5\u05e8", day, data);
  }
  if (f.includes("alerts")) {
    const old = (b && b.flags) || [];
    const fresh = (a.flags || []).filter((x) => !old.includes(x) && /mock|outside|arrive/.test(x));
    if (fresh.length) await send(to, "\u26A0\uFE0F " + (a.name || ""), fresh.map(attSay).join(" \u2022 ") + (a.note ? " \u2013 " + a.note : ""), data);
  }
});

// Weekly: only the exceptions (held, requests, marks not yet checked) – workers to the managers, managers to the owner.
exports.attendWeekly = onSchedule({ schedule: "40 7 * * 0", timeZone: "Asia/Jerusalem" }, async () => {
  const week = Date.now() - 7 * 86400000;
  const orgs = await db.collection("orgs").get();
  for (const o of orgs.docs) {
    if (o.get("suspended") === true) continue;   // ⛔ stopped by the platform
    const q = await db.collection(`orgs/${o.id}/attend`).where("inAt", ">=", week).get();
    if (q.empty) continue;
    const roles = {};
    (await db.collection(`orgs/${o.id}/members`).get()).docs.forEach((d) => { roles[d.id] = d.get("role"); });
    const per = {};
    for (const d of q.docs) {
      const s = d.data();
      const issue = s.pending || s.req || (!s.checked && ((s.flags && s.flags.length) || (s.edited && !s.approvedBy)));
      if (!issue) continue;
      const k = s.uid;
      per[k] = per[k] || { name: s.name || "", n: 0 };
      per[k].n++;
    }
    const line = (adm) => Object.entries(per).filter(([u]) => (roles[u] === "admin") === adm).map(([, v]) => v.name + ": " + v.n).join(" \u2022 ");
    const workers = line(false), managers = line(true);
    const title = "\u23F1\uFE0F \u05d7\u05e8\u05d9\u05d2\u05d9 \u05e0\u05d5\u05db\u05d7\u05d5\u05ea \u05d4\u05e9\u05d1\u05d5\u05e2 \u2013 " + (o.get("name") || "");
    if (workers) await send(await admins(o.id, ""), title, workers, { kind: "attend", org: o.id, doc: "week" });
    if (managers && o.get("owner")) await send([o.get("owner")], title + " (\u05de\u05e0\u05d4\u05dc\u05d9\u05dd)", managers, { kind: "attend", org: o.id, doc: "weekm" });
  }
});

exports.weeklySummary = onSchedule({ schedule: "30 7 * * 0", timeZone: "Asia/Jerusalem" }, async () => {
  const now = Date.now(), week = now - 7 * 86400000;
  const orgs = await db.collection("orgs").get();
  for (const o of orgs.docs) {
    if (o.get("suspended") === true) continue;   // ⛔ stopped by the platform
    const t = (await db.collection(`orgs/${o.id}/tickets`).get()).docs.map((d) => d.data());
    const k = (await db.collection(`orgs/${o.id}/tasks`).get()).docs.map((d) => d.data());
    const open = t.filter((x) => x.status !== "Closed");
    const late = open.filter((x) => x.followupAt && x.followupAt < now).length;
    const closed = t.filter((x) => x.status === "Closed" && (x.updated || 0) > week).length;
    const tasksDone = k.filter((x) => x.doneAt && x.doneAt > week).length;
    const tasksOpen = k.filter((x) => !x.doneAt).length;
    const body = `\u05E0\u05E1\u05D2\u05E8\u05D5 \u05D4\u05E9\u05D1\u05D5\u05E2 ${closed} \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u2022 \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA ${open.length}${late ? ` (\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 ${late})` : ""} \u2022 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA: \u05D1\u05D5\u05E6\u05E2\u05D5 ${tasksDone}, \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA ${tasksOpen}`;
    await send(await admins(o.id, ""), "\uD83D\uDCCA \u05E1\u05D9\u05DB\u05D5\u05DD \u05E9\u05D1\u05D5\u05E2\u05D9 \u2013 " + (o.get("name") || ""), body, { kind: "summary", org: o.id, doc: "" });
  }
});

// ---------------------------------------------------------------- client pages

// Ticket status page for the client (public/{token}) - only what the client may see.
async function portalPage(org, t) {
  const o = await db.doc(`orgs/${org}`).get();
  const notes = (t.publicNotes || []).slice(-5);
  await db.doc(`public/${t.portalToken}`).set({
    type: "ticket", org, by: "server", orgName: o.get("name") || "", lang: t.clientLang || "he",
    title: t.title || "", client: t.clientName || "", status: t.status || "Open", statusHe: he(t.status),
    tech: t.assigneeName || "", arrivedAt: t.arrivedAt || 0, followupAt: t.followupAt || 0,
    created: t.created || 0, updated: t.updated || Date.now(), notes,
  });
}

// Client answered a quote on the approval page -> push to whoever sent it.
exports.quoteAnswer = onDocumentWritten("public/{k}", async (ev) => {
  const b = ev.data.before.exists ? ev.data.before.data() : null;
  const a = ev.data.after.exists ? ev.data.after.data() : null;
  if (a && b && a.type === "locreq" && a.at && a.at !== b.at) {
    await send([a.by], "\uD83D\uDCCD " + (a.client || "\u05DC\u05E7\u05D5\u05D7") + " \u05E9\u05DC\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD", (a.note || "\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05E9\u05DE\u05E8 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7") + ` (\u05D3\u05D9\u05D5\u05E7 \u05DB-${Math.round(a.acc || 0)} \u05DE')`,
      { kind: "place", org: a.org || "", doc: "" });
    return;
  }
  if (!a || a.type !== "quote" || !b || b.status === a.status) return;
  if (a.status !== "Approved" && a.status !== "Rejected") return;
  const ok = a.status === "Approved";
  await send([a.by], (ok ? "\u2705 " : "\u274C ") + "\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 #" + a.quoteId + (ok ? " \u05D0\u05D5\u05E9\u05E8\u05D4" : " \u05E0\u05D3\u05D7\u05EA\u05D4") + " \u2013 " + (a.client || ""),
    a.reply || (ok ? "\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D0\u05D9\u05E9\u05E8 \u05D1\u05E7\u05D9\u05E9\u05D5\u05E8" : "\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D3\u05D7\u05D4 \u05D1\u05E7\u05D9\u05E9\u05D5\u05E8"), { kind: "quote", org: a.org || "", doc: String(a.quoteId) });
});

// Client reported a problem from the QR page -> new ticket for the managers.
// 🔒 The QR page needs no sign-in, so each client page (its unguessable key) may open only a few tickets: QR_HOUR an hour,
// QR_DAY a day, and the same text only once an hour. More than that is dropped (qrRate/{k} - server only); the managers hear
// once a day per page, so a flood cannot fill the organisation with tickets or with notifications.
const { flowClean, sketchExtras, itemExtra, botSkipMatch, labelFields, pickBot, qrDecide, planKeysOf, planMods, planClosed, wallScanClean, WALL_FURN, verifiedEmail, behindState, isBlind, accountDeleteGate, supportEnterNotify, QR_HOUR, QR_DAY } = require("./gates");
async function qrGate(k, text) {
  const ref = db.doc(`qrRate/${String(k).replace(/\//g, "_")}`), now = Date.now(), day = ilDay(now);
  return db.runTransaction(async (t) => {
    const s = await t.get(ref), d = qrDecide(s.exists ? s.data() : {}, text, now, day);
    t.set(ref, d.set);
    return d.r;
  });
}
exports.clientRequest = onDocumentCreated("requests/{r}", async (ev) => {
  const r = ev.data.data();
  await ev.data.ref.delete();
  const p = await db.doc(`public/${r.k}`).get();
  if (!p.exists || p.get("type") !== "client") return;
  const org = p.get("org");
  if (await orgOff(org)) return;   // ⛔ a stopped organisation gets no tickets
  const text = String(r.text || "").slice(0, 1000);
  const now = Date.now();
  const gate = await qrGate(r.k, text).catch((e) => { console.error("qrGate", e.message); return "ok"; });   // a failed read never loses a client's report
  if (gate !== "ok") {
    console.warn("clientRequest: dropped (" + gate + ") for page " + String(r.k).slice(0, 6) + "… of " + org);
    if (gate === "first") await send(await admins(org, ""), "🔒 יותר מדי דיווחים מדף ה-QR – " + (p.get("client") || ""),
      `הדף עבר את המגבלה (${QR_HOUR} בשעה / ${QR_DAY} ביום). דיווחים נוספים ממנו לא נפתחים כקריאות.`, { kind: "ticket", org }).catch(() => { });
    return;
  }
  const ref = await db.collection(`orgs/${org}/tickets`).add({
    title: text.split("\n")[0].slice(0, 60), description: text + (r.name ? `\n(\u05D3\u05D5\u05D5\u05D7 \u05E2"\u05D9 ${String(r.name).slice(0, 80)})` : ""),
    status: "Open", priority: "Normal", category: "Other",
    clientName: p.get("client") || "", clientPhone: String(r.phone || p.get("phone") || "").slice(0, 30), clientAddress: "",
    equipment: "", mac: "", provider: "", outStatus: "", followupAt: 0, created: now, updated: now,
    updatedBy: "portal", assigneeName: "", assigneeUid: "", source: "qr",
  });
  await send(await admins(org, ""), "\uD83C\uDD95 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u2013 " + (p.get("client") || ""), text.slice(0, 150),
    { kind: "ticket", org, doc: ref.id });
});

// ---------------------------------------------------------------- AI supplier search (Claude + web search)
// The app writes orgs/{org}/aiReq/{id} = {text, cat, area, by, at}; this function searches the web with Claude
// and writes back {status: "done", results: [...]} or {status: "error", error}. The API key comes from the
// ANTHROPIC_API_KEY GitHub secret (written to functions/.env at deploy) and never reaches the phones.
// Default daily AI requests per organisation; override per org with the field aiDailyLimit on orgs/{org}.
const AI_DAILY_LIMIT = 200;
// 🤖 WhatsApp bot: new conversations a day per organisation (a client who writes counts once a day); override per org with
// botDailyLimit on orgs/{org} (the platform panel, "plan").
const BOT_DAILY_LIMIT = 200;
// 🧾 The modules a plan can close for a whole organisation: PLAN_MODS / planMods in gates.js.

// ⛔ An organisation the platform stopped (orgs/{org}.suspended: did not pay / left the pilot): the rules block its users,
// and the server does nothing for it (bot, monitoring, reminders, AI, summaries). Cached for a minute per instance.
const orgOffCache = new Map();
async function orgOff(org) {
  if (!org) return false;
  const c = orgOffCache.get(org);
  if (c && c.t > Date.now() - 60000) return c.v;
  let v = false;
  try { v = (await db.doc(`orgs/${org}`).get()).get("suspended") === true; } catch (e) { /* keep working */ }
  orgOffCache.set(org, { v, t: Date.now() });
  return v;
}
// 🧾 The plan on the server: a module the platform closed for an organisation (orgs/{org}.allowed.{key} === false) is closed
// here too, not only on the screens - a request sent straight to the cloud gets "not_in_plan". Cached for a minute per instance.
const planCache = new Map();
async function planOff(org, key) {
  const c = planCache.get(org);
  let a = c && c.t > Date.now() - 60000 ? c.v : null;
  if (!a) {
    try { a = (await db.doc(`orgs/${org}`).get()).get("allowed") || {}; } catch (e) { return false; }   // a read that failed never blocks a customer
    planCache.set(org, { v: a, t: Date.now() });
  }
  return key === "monitor" ? a[key] === false : planClosed(a, key);   // a split module follows its parent unless marked itself
}

// 🔒 Who gets the paid services (AI, Google Maps, speech): anyone with a Google account can open an organisation, so the
// default limit is only for organisations the platform knows - its own (beki), one marked "pilot" or given a limit in the
// platform panel, or one opened with a setup package (biz / solo) the platform made. Any other organisation gets 0 until
// the platform manager marks it. (The owner cannot write aiDailyLimit / pilot - the rules keep them for the platform.)
const aiKnown = new Map();
async function aiLimitOf(org) {
  let o;
  try { o = await db.doc(`orgs/${org}`).get(); } catch (e) { return AI_DAILY_LIMIT; }   // a read that failed never blocks a known customer
  if (!o.exists || o.get("suspended") === true) return 0;
  const v = Number(o.get("aiDailyLimit"));
  if (v > 0) return v;
  if (org === "beki" || o.get("pilot") === true) return AI_DAILY_LIMIT;
  const c = aiKnown.get(org);
  if (c && c.t > Date.now() - 600000) return c.v;
  let ok = false;
  const code = String(o.get("bySetup") || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (code.length === 8) {
    try { const sc = await db.doc(`setupCodes/${code}`).get(); ok = sc.exists && ["biz", "solo"].includes(sc.get("kind")) && sc.get("usedBy") === o.get("owner") && (!sc.get("madeOrg") || sc.get("madeOrg") === org); } catch (e) { ok = false; }
  }
  const lim = ok ? AI_DAILY_LIMIT : 0;
  aiKnown.set(org, { v: lim, t: Date.now() });
  return lim;
}
const AI_MODEL = "claude-sonnet-5-5";

// What one AI call cost: Claude Sonnet 5.5 = $2 / $10 per million input / output tokens; web search = $10 per 1,000 searches.
// (Update if AI_MODEL or the prices change.) USD_ILS is a rough rate for showing shekels.
const PRICE_IN = 2 / 1e6, PRICE_OUT = 10 / 1e6, PRICE_SEARCH = 10 / 1000, USD_ILS = 3.7;
function costOf(j) {
  const u = (j && j.usage) || {};
  const inTok = (u.input_tokens || 0) + (u.cache_creation_input_tokens || 0) * 1.25 + (u.cache_read_input_tokens || 0) * 0.1;
  const searches = (u.server_tool_use && u.server_tool_use.web_search_requests) || 0;
  const usd = inTok * PRICE_IN + (u.output_tokens || 0) * PRICE_OUT + searches * PRICE_SEARCH;
  return { costUsd: Math.round(usd * 10000) / 10000, costIls: Math.round(usd * USD_ILS * 100) / 100, tokensIn: u.input_tokens || 0, tokensOut: u.output_tokens || 0, searches };
}

/** JSON from a model's answer: the <json> part, else the outermost {...} / [...]. Raw line breaks are made spaces
 * (outside strings they are only whitespace; inside strings they would break JSON.parse). Returns null if unreadable. */
function readJson(text) {
  const t = String(text || "");
  const tag = t.match(/<json>([\s\S]*?)(?:<\/json>|$)/);
  const cands = [];
  if (tag) cands.push(tag[1]);
  const a = t.indexOf("{"), b = t.lastIndexOf("}");
  if (a >= 0 && b > a) cands.push(t.slice(a, b + 1));
  const a2 = t.indexOf("["), b2 = t.lastIndexOf("]");
  if (a2 >= 0 && b2 > a2) cands.push(t.slice(a2, b2 + 1));
  for (const c of cands) {
    const x = c.replace(/[\r\n\t]+/g, " ").trim();
    for (const y of [x, x.replace(/,\s*([}\]])/g, "$1")]) { try { return JSON.parse(y); } catch (e) { /* next */ } }
  }
  return null;
}

/** When an answer is not valid JSON: a short second call (no tools) that rewrites it as JSON only. */
async function repairJson(key, text, shape) {
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 12000, messages: [{ role: "user", content:
      "Rewrite the following answer as ONE valid JSON value with this shape, keeping all its content and its language. Return only the JSON inside <json></json>.\nShape: " + shape + "\n\nAnswer:\n" + String(text || "").slice(0, 40000) }] })
  });
  const j = await r.json();
  if (!r.ok) return { o: null, j };
  return { o: readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")), j };
}

// ------------------------------------------------------------------ the team's price memory
// orgs/{org}/priceMem/{id}: market prices the AI found on the web (project quotes, quote checks), kept 45 days and
// given to the next quote, so the same item is not searched (and paid for) again.
const PRICE_MEM_DAYS = 45;
const memId = (name) => require("crypto").createHash("sha1").update(String(name || "").toLowerCase().replace(/\s+/g, " ").trim()).digest("hex").slice(0, 24);
async function loadPriceMem(org) {
  try {
    const since = Date.now() - PRICE_MEM_DAYS * 86400000;
    const qs = await db.collection(`orgs/${org}/priceMem`).orderBy("at", "desc").limit(300).get();
    return qs.docs.map((x) => x.data()).filter((x) => x.at >= since && x.name).map((x) =>
      `${x.name} | ${x.unit || ""} | ${x.price}${x.low && x.high ? ` (${x.low}–${x.high})` : ""} | ${x.source || ""} | ${new Date(x.at).toISOString().slice(0, 10)}`).join("\n");
  } catch (e) { return ""; }
}
async function savePriceMem(org, items) {
  try {
    const b = db.batch();
    let n = 0;
    for (const x of items.slice(0, 80)) {
      if (!x.name || !(x.price > 0)) continue;
      b.set(db.doc(`orgs/${org}/priceMem/${memId(x.name)}`), { name: String(x.name).slice(0, 200), unit: String(x.unit || "").slice(0, 20), price: x.price,
        low: x.low || 0, high: x.high || 0, source: String(x.source || "").slice(0, 200), from: x.from || "", at: Date.now() });
      n++;
    }
    if (n) await b.commit();
  } catch (e) { /* memory is best effort */ }
}

/** Two calls' costs added up. */
function addCost(a, b) {
  return { costUsd: Math.round((a.costUsd + b.costUsd) * 10000) / 10000, costIls: Math.round((a.costIls + b.costIls) * 100) / 100,
    tokensIn: a.tokensIn + b.tokensIn, tokensOut: a.tokensOut + b.tokensOut, searches: a.searches + b.searches };
}

const LANGS = { he: "Hebrew (עברית)", en: "English", ru: "Russian (русский)", pt: "Brazilian Portuguese (português do Brasil)", ar: "Arabic (العربية)", es: "Spanish (español)" };
const langLine = (d) => `\nWrite every "why" text, and the names where a local form exists, in ${LANGS[d.lang] || LANGS.he}.`;

function aiPrompt(d) {
  return `אתה עוזר למנהל תשתיות מחשוב ותקשורת בישראל למצוא איש מקצוע או ספק.
הצורך: ${String(d.text || "").slice(0, 600)}
תחום: ${d.catName || d.cat || "לא צוין"}
אזור: ${d.areaName || d.area || "כל הארץ"}

חפש באינטרנט עסקים אמיתיים ופעילים בישראל שמתאימים לצורך ולאזור. העדף עסקים עם טלפון ואתר, ביקורות טובות וניסיון בעבודה עם עסקים / מוסדות.
אל תמציא פרטים: כל טלפון ואתר חייבים להופיע במקורות שמצאת. אם לא מצאת טלפון – השאר ריק.
החזר עד 6 תוצאות, מהמתאימה ביותר, רק כ-JSON בתוך <json></json>, במבנה:
[{"name": "", "phone": "", "area": "", "website": "", "why": "משפט קצר למה זה מתאים", "source": "כתובת המקור"}]` + langLine(d);
}

// A meeting place: the app sends nearby places from OpenStreetMap; Claude checks them on the web and picks the best.
function venuePrompt(d) {
  return `אני מתכנן פגישת עבודה: "${String(d.text || "").slice(0, 300)}".
סוג מקום: ${d.type || ""}. אזור: ${d.area || ""}.
אלה מקומות אמיתיים בסביבה (n=שם, d=מרחק במטרים, a=כתובת, c=מטבח, h=שעות, k=כשרות, w=אתר):
${String(d.cands || "[]").slice(0, 9000)}

בדוק בקצרה באינטרנט (ביקורות, שקט, נוחות לפגישת עבודה, חניה, כשרות אם רלוונטי) ובחר עד 3 מקומות מהרשימה בלבד.
החזר רק JSON בתוך <json></json>: [{"name": "השם בדיוק כמו ברשימה", "why": "משפט קצר למה מתאים לפגישה"}]` + langLine(d);
}

// Google Maps places nearby (Places API, Text Search), when the GOOGLE_MAPS_API_KEY secret is set.
const PLACES_DAILY_LIMIT = 200;
const PLACE_WORDS = { cafe: "בית קפה", restaurant: "מסעדה", bar: "בר פאב", hotel: "מלון לובי", cowork: "חלל עבודה משותף חדר ישיבות", parking: "חניון", fuel: "תחנת דלק" };
// Without a Google key: OpenStreetMap (Overpass) from the server, trying a few public servers.
const OSM_TYPES = { cafe: ["amenity", "cafe"], restaurant: ["amenity", "restaurant|fast_food"], bar: ["amenity", "bar|pub"], hotel: ["tourism", "hotel"],
  cowork: ["amenity", "coworking_space|conference_centre"], parking: ["amenity", "parking"], fuel: ["amenity", "fuel"] };
async function osmPlaces(ref, d, lat, lng, radius) {
  const t = OSM_TYPES[d.type] || OSM_TYPES.cafe, lang = ["he", "en", "ru"].includes(d.lang) ? d.lang : "he";
  // the app sends its own filter for the newer types / free text; only simple tag filters are accepted
  const okFilter = typeof d.osm === "string" && /^(\["[a-z_:]+"(?:~|=)"[^"\\\[\]]{1,80}"(?:,i)?\])+$/.test(d.osm);
  const filter = okFilter ? d.osm : `["${t[0]}"~"^(${t[1]})$"]`;
  const q = `[out:json][timeout:20];nwr${filter}["name"](around:${radius},${lat},${lng});out center 120;`;
  for (const u of ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"]) {
    try {
      const r = await fetch(u, { method: "POST", body: "data=" + encodeURIComponent(q),
        headers: { "Content-Type": "application/x-www-form-urlencoded", "User-Agent": "OnIT/1.0 (firebase function)" } });
      if (!r.ok) continue;
      const j = await r.json();
      const places = (j.elements || []).map((e) => {
        const g = e.tags || {}, la = e.lat || (e.center && e.center.lat), lo = e.lon || (e.center && e.center.lon);
        const addr = [g["addr:street"] ? g["addr:street"] + (g["addr:housenumber"] ? " " + g["addr:housenumber"] : "") : "", g["addr:city"] || ""].filter(Boolean).join(", ");
        return { name: g["name:" + lang] || g.name || "", lat: la || 0, lng: lo || 0, address: addr, phone: g.phone || g["contact:phone"] || "",
          site: g.website || g["contact:website"] || "", hours: g.opening_hours || "", cuisine: g.cuisine ? g.cuisine.replace(/;/g, ", ") : "",
          kosher: g["diet:kosher"] || "", rating: 0, votes: 0, open: null, maps: "" };
      }).filter((p) => p.name && p.lat);
      return ref.update({ status: "done", places, source: "osm", doneAt: Date.now() });
    } catch (x) { /* next server */ }
  }
  return ref.update({ status: "error", error: "osm_failed", doneAt: Date.now() });
}

async function googlePlaces(ref, d, org) {
  const fail = (error) => ref.update({ status: "error", error, doneAt: Date.now() });
  const key = process.env.GOOGLE_MAPS_API_KEY;
  const day = ilDay(), cnt = db.doc(`orgs/${org}/meta/gp_${day}`);
  const ok = await db.runTransaction(async (t) => {
    const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
    if (n >= PLACES_DAILY_LIMIT) return false;
    t.set(cnt, { n: n + 1, day }, { merge: true });
    return true;
  });
  if (!ok) return fail("daily_limit");
  const lat = Number(d.lat), lng = Number(d.lng), radius = Math.min(Math.max(Number(d.radius) || 1000, 100), 50000);
  if (!isFinite(lat) || !isFinite(lng)) return fail("bad_location");
  if (!key) return osmPlaces(ref, d, lat, lng, radius);
  try {
    const r = await fetch("https://places.googleapis.com/v1/places:searchText", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key,
        "X-Goog-FieldMask": "places.displayName,places.formattedAddress,places.location,places.rating,places.userRatingCount,places.nationalPhoneNumber,places.websiteUri,places.currentOpeningHours.openNow,places.googleMapsUri" },
      body: JSON.stringify({ textQuery: (typeof d.q === "string" && d.q.trim() ? d.q.trim().slice(0, 80) : PLACE_WORDS[d.type]) || "בית קפה", languageCode: ["he", "en", "ru"].includes(d.lang) ? d.lang : "he", regionCode: "IL", maxResultCount: 20,
        locationBias: { circle: { center: { latitude: lat, longitude: lng }, radius } } })
    });
    const j = await r.json();
    if (!r.ok) return fail("google_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 200));
    const places = (j.places || []).map((p) => ({
      name: (p.displayName && p.displayName.text) || "", address: p.formattedAddress || "",
      lat: p.location ? p.location.latitude : 0, lng: p.location ? p.location.longitude : 0,
      rating: p.rating || 0, votes: p.userRatingCount || 0, phone: p.nationalPhoneNumber || "", site: p.websiteUri || "",
      open: p.currentOpeningHours ? !!p.currentOpeningHours.openNow : null, maps: p.googleMapsUri || "", hours: "", cuisine: "", kosher: ""
    })).filter((p) => p.name && p.lat);
    await ref.update({ status: "done", places, source: "google", doneAt: Date.now() });
  } catch (err) {
    await fail("exception: " + String(err.message || err).slice(0, 200));
  }
}

// A spoken note -> a calendar meeting (no web search): date, time, duration, place, client, linked ticket / task.
async function aiMeeting(ref, d, key) {
  const prompt = `Turn this note into a calendar meeting for an IT services manager in Israel. The note is either spoken, or messages copied from a WhatsApp chat (lines like "[date, time] name: message") – then find the meeting the people agreed on (the latest agreed date / time / place wins; a message's own date is the "now" for relative words in it), and put the other useful details (who, what to bring, phone numbers, addresses) briefly in notes.
Now (local time, Asia/Jerusalem): ${String(d.now || "").slice(0, 60)}
Note: "${String(d.text || "").slice(0, 4000)}"
Open service tickets (T) and tasks (K) – index|kind|title|client:
${String(d.items || "").slice(0, 7000)}

Rules: resolve relative dates ("מחר", "ביום שלישי", "בעוד שבוע") from now; "בעשר" in a work context = 10:00; if no time, use 10:00.
If the note refers to one of the tickets / tasks (by number, client or subject), give its index in "link", else -1.
Title: short, without the date/time words. Write title/notes in ${LANGS[d.lang] || LANGS.he}.
Return only JSON in <json></json>: {"title":"","date":"YYYY-MM-DD","time":"HH:MM","duration":60,"place":"","client":"","notes":"","link":-1}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 600, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const meeting = { title: c(o.title, 150), date: /^\d{4}-\d{2}-\d{2}$/.test(o.date) ? o.date : "", time: /^\d{1,2}:\d{2}$/.test(o.time) ? o.time : "",
    duration: Math.min(Math.max(parseInt(o.duration, 10) || 60, 5), 720), place: c(o.place, 150), client: c(o.client, 120), notes: c(o.notes, 800),
    link: Number.isInteger(o.link) ? o.link : parseInt(o.link, 10) || -1 };
  return ref.update({ status: "done", meeting, doneAt: Date.now() });
}

// WhatsApp messages (copied / shared) -> a reminder: what to remember and when.
async function aiRemind(ref, d, key) {
  const prompt = `Turn these messages into a personal reminder for an IT services manager in Israel. The text is copied from a WhatsApp chat (lines like "[date, time] name: message") or a single note.
Find what the user must remember to do (a promise they made, a request to them, an agreed call-back / delivery / payment / visit) and when. Relative words ("מחר", "ביום ראשון", "בעוד שבועיים", "אחרי החג") are relative to the date of the message that says them; the latest message wins. If no time is given, use 09:00. If no date at all, leave date empty.
Now (local time, Asia/Jerusalem): ${String(d.now || "").slice(0, 60)}
Text: "${String(d.text || "").slice(0, 4000)}"
"text": short, starting with a verb, what to do (e.g. "להתקשר לאורית לגבי ההתקנה"), in ${LANGS[d.lang] || LANGS.he}. "client": the person / business it is about (the chat name or who wrote), if clear. "repeat": "" or daily / weekly / monthly / yearly only if asked to repeat.
Return only JSON in <json></json>: {"text":"","date":"YYYY-MM-DD","time":"HH:MM","client":"","repeat":""}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 400, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const remind = { text: c(o.text, 200), date: /^\d{4}-\d{2}-\d{2}$/.test(o.date) ? o.date : "", time: /^\d{1,2}:\d{2}$/.test(o.time) ? o.time : "",
    client: c(o.client, 120), repeat: ["daily", "weekly", "monthly", "yearly"].includes(o.repeat) ? o.repeat : "" };
  return ref.update({ status: "done", remind, doneAt: Date.now() });
}

// A chat message -> a promise to act on: "אתקשר אליך בעוד שעתיים" (a reminder to call), "נקבע פגישה מחר ב-11 באוסישקין 38" (a meeting).
async function aiCommit(ref, d, key) {
  const prompt = `You help an IT services manager in Israel keep what he agrees in WhatsApp chats.
Now (local time, Asia/Jerusalem): ${String(d.now || "").slice(0, 60)}
Chat with: "${String(d.cands || "").slice(0, 80)}"
${!String(d.cands || "").trim() && d.type === "mine"
    ? "Text I chose and shared from another app (a text message, an e-mail, a page - written by anyone, often a notice sent TO me)"
    : "Message written by " + (d.type === "mine" ? "THE MANAGER (me)" : "THE CONTACT (to me)")}: "${String(d.text || "").slice(0, 900)}"
Decide if this message sets something I (the manager) must do at a time:
- "call": I will call / get back to them (or they ask me to call) at a time -> a reminder to call.
- "meeting": a meeting / visit / arrival agreed or proposed at a time (and maybe a place) -> a calendar meeting. Also an appointment, a booking or an invitation that a notice tells me about ("נקבע לך תור בתאריך 06/01/27 בשעה 11:05 בכתובת …" from a clinic, a garage, an office, a technician's visit window): the title says what it is and where ("תור במכבי", "טיפול במוסך …"), sure 0.9.
- "remind": another thing I promised to do at a time (send a quote, check, deliver).
- "none": nothing for me with a time (e.g. they will call me, small talk, a past event).
Dates written in digits are day first, as in Israel: DD/MM, DD/MM/YY, DD/MM/YYYY, DD.MM.YY ("06/01/27" = 6 January 2027, 2027-01-06); a two-digit year is 20YY.
Relative words ("בעוד שעתיים", "מחר", "ביום ראשון", "בשבוע הבא", "אחרי הצהריים") are relative to Now. A time without a date that already passed today means tomorrow. "בבוקר" with no hour = 09:00; "בצהריים" = 13:00; "אחרי הצהריים" = 15:00; "בערב" = 19:00.
Return only JSON in <json></json>: {"type":"","title":"","date":"YYYY-MM-DD","time":"HH:MM","minutes":60,"address":"","place":"","sure":0.0}
"title": short, in Hebrew, starting with a verb for call/remind ("להתקשר ל<name>…"), or a meeting subject ("פגישה עם <name>"). "address": a street address if given ("אוסישקין 38, נתניה" – the city only if said; a floor / building written with it stays: "רפפורט 3, כפר סבא, קומה 8"). "place": a named place if given. "sure": 0..1 how sure the message really sets this.`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 300, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const commit = { type: ["call", "meeting", "remind"].includes(o.type) ? o.type : "none", title: c(o.title, 160),
    date: /^\d{4}-\d{2}-\d{2}$/.test(o.date) ? o.date : "", time: /^\d{1,2}:\d{2}$/.test(o.time) ? o.time : "",
    minutes: Math.min(600, Math.max(10, Number(o.minutes) || 60)), address: c(o.address, 160), place: c(o.place, 120),
    sure: Math.min(1, Math.max(0, Number(o.sure) || 0)) };
  return ref.update({ status: "done", commitJson: JSON.stringify(commit), doneAt: Date.now() });
}

// A spoken command (field / driving screen) the phone did not understand -> one of the app's commands, in its exact words.
async function aiVoiceCmd(ref, d, key) {
  const prompt = `You turn a spoken Hebrew command (from speech recognition, may be misheard or informal) into ONE command of a field-technician app.
Screen: ${d.type === "drive" ? "driving (no hands)" : "field work (one hand)"}
Heard: "${String(d.text || "").slice(0, 400)}"
Commands (write the chosen one in Hebrew, in exactly this form, filling <...>):
- "נווט" (navigate to the next stop)  - "מה חדש" (read the last client reply)  - "השב" (answer it by voice)  - "עזרה"
- "מה נשאר" (summary of the day)  - "הלקוח הבא"  - "התקשר ל<name>"  - "אני בדרך"  - "סיימתי"  - "אני מאחר <N> דקות"
- "תזכיר לי <when> <what>"  - "קריאה חדשה <client> <problem>"  - "משימה חדשה <text>"  - "תוסיף <item> לרשימת <list>"
${d.type === "drive" ? '- "סיים נהיגה"' : '- "הערה <text>" (note on the open ticket)  - "צלם"  - "וואטסאפ" (to the client)  - "חזור ללקוח" (call back / answer)  - "פתח את הקריאה"'}
If the words clearly mean one of these (even with recognition errors), return it; keep names and texts as heard. If not – an empty cmd.
Return only JSON in <json></json>: {"cmd":""}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 150, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  return ref.update({ status: "done", cmd: String(o.cmd || "").trim().slice(0, 300), doneAt: Date.now() });
}

// A service ticket's description -> a short subject, the category (from the list or a new one) and the urgency.
/** The general search found no setting for a question in words: pick the app's tiles that answer it (or say it is not there). */
async function aiFindSetting(ref, d, key) {
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 600, messages: [{ role: "user", content:
      `A user of "On IT" (an Android app for IT field technicians: service tickets, clients, quotes, WhatsApp bot, calendar...) searched the app's settings for:
"${String(d.text || "").slice(0, 900)}"
These are the app's settings / actions screens, one per line: "number|title|keywords":
${String(d.items || "").slice(0, 9000)}
Pick up to 3 lines that let the user do what he asked (best first), each with a short reason telling what to choose there.
If none fits, say briefly that the app has no such setting and what is closest. Write in ${LANGS[d.lang] || LANGS.he}.
Return only JSON in <json></json>: {"answer":"one short sentence","picks":[{"i":0,"why":""}]}` }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
  const picks = (Array.isArray(o.picks) ? o.picks : []).slice(0, 3).map((x) => ({ i: Number(x.i), why: String(x.why || "").slice(0, 200) })).filter((x) => x.i >= 0);
  return ref.update({ status: "done", sumJson: JSON.stringify({ answer: String(o.answer || "").slice(0, 300), picks }), cost: costOf(j), doneAt: Date.now() });
}

async function aiTicket(ref, d, key) {
  const prompt = `You help an IT services technician in Israel file a service ticket.
Problem description (may be dictated, informal): "${String(d.text || "").slice(0, 900)}"
Categories in use: ${String(d.items || "").slice(0, 2000)}

Return only JSON in <json></json>: {"title":"","category":"","priority":"Normal","equipment":""}
- title: a short subject for the ticket, 2-6 words, in ${LANGS[d.lang] || LANGS.he}, no client name, no dates.
- category: exactly one of the categories in use if any fits; otherwise a new short category name (1-2 words, same language).
- priority: "Urgent" only if work is stopped / security / many users affected; "Low" if cosmetic or "when you can"; else "Normal".
- equipment: the device named (model / computer name / serial), else "".`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 300, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const ticket = { title: c(o.title, 80), category: c(o.category, 40), priority: ["Urgent", "Normal", "Low"].includes(o.priority) ? o.priority : "Normal", equipment: c(o.equipment, 120) };
  return ref.update({ status: "done", ticket, doneAt: Date.now() });
}

// ------------------------------------------------------------------ meeting recordings
// The phone records a meeting in segments (AAC, mono, ~24 kbps, up to 30 minutes each) and sends each one in parts
// under the request (like a quote file). Gemini on Vertex AI (this Google Cloud project, no key) writes the transcript;
// Claude then writes the summary, notes, decisions and follow-up tasks.
const GEMINI_MODELS = (process.env.GEMINI_MODEL ? [process.env.GEMINI_MODEL] : []).concat(["gemini-3.5-flash", "gemini-2.5-flash"]);
const GEM_IN = 1 / 1e6, GEM_OUT = 2.5 / 1e6;   // rough audio-in / text-out prices of a Flash model, USD per token
async function gcpToken() {
  const { GoogleAuth } = require("google-auth-library");
  const auth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/cloud-platform"] });
  const client = await auth.getClient();
  const project = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT || (await auth.getProjectId());
  const t = await client.getAccessToken();
  return { token: t.token || t, project };
}

async function aiTranscribe(ref, d) {
  const snap = await ref.collection("parts").get();
  const parts = snap.docs.map((x) => x.data()).filter((x) => x.by === d.by).sort((a, b) => (a.i || 0) - (b.i || 0));
  const data = parts.map((x) => String(x.b || "")).join("");
  const cleanup = () => Promise.all(snap.docs.map((x) => x.ref.delete())).catch(() => {});
  if (!data) { await cleanup(); return ref.update({ status: "error", error: "no_file", doneAt: Date.now() }); }
  let info = {};
  try { info = JSON.parse(String(d.q || "{}")); } catch (e) { info = {}; }
  const lang = LANGS[d.lang] || LANGS.he;
  const prompt = info.note ? `Transcribe this short spoken note (said in a car, mostly Hebrew; keep English technical terms as spoken) word for word.
Write only the text, with no speaker labels and no introduction. Fix nothing but obvious recognition errors. If there is no speech, answer only: [אין דיבור].` : `Transcribe this meeting recording${info.of > 1 ? ` (part ${info.seg} of ${info.of})` : ""} word for word, in the language(s) actually spoken (mostly Hebrew; keep English technical terms as spoken).
${info.title ? `Meeting: "${String(info.title).slice(0, 200)}". ` : ""}${info.guests ? `Participants may include: ${String(info.guests).slice(0, 400)}. ` : ""}
Label the speakers (use their names when they are said in the meeting, else "${d.lang === "he" || !d.lang ? "דובר א', דובר ב'" : "Speaker A, Speaker B"}"…), start a new paragraph at each change of speaker, and put the time [mm:ss] at the start of each paragraph.
Write only the transcript, with no introduction. Mark unclear words as [לא ברור]. If there is no speech, answer only: [אין דיבור].`;
  let lastErr = "", j = null, used = "";
  try {
    const { token, project } = await gcpToken();
    for (let attempt = 0; attempt < 2 && !used; attempt++) {
    if (attempt === 1) {
      // Vertex AI was off: turn it on from here (the functions' own account may), then wait for it to spread
      if (!/SERVICE_DISABLED|has not been used|is disabled/i.test(lastErr)) break;
      const en = await fetch(`https://serviceusage.googleapis.com/v1/projects/${project}/services/aiplatform.googleapis.com:enable`, {
        method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" }, body: "{}" });
      if (!en.ok) { lastErr += " | enable_" + en.status; break; }
      await new Promise((ok) => setTimeout(ok, 90000));
    }
    for (const model of GEMINI_MODELS) {
      const r = await fetch(`https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`, {
        method: "POST",
        headers: { authorization: "Bearer " + token, "content-type": "application/json" },
        body: JSON.stringify({ contents: [{ role: "user", parts: [{ inlineData: { mimeType: String(d.mime || "audio/aac"), data } }, { text: prompt }] }],
          generationConfig: { audioTimestamp: true, maxOutputTokens: 65536, temperature: 0.1 } })
      });
      j = await r.json();
      if (r.ok) { used = model; break; }
      lastErr = "vertex_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 200);
      if (r.status !== 404 && r.status !== 400) break;   // another model only when this one is not there
    }
    }
  } catch (err) {
    lastErr = "vertex: " + String(err.message || err).slice(0, 200);
  }
  await cleanup();
  if (!used) return ref.update({ status: "error", error: /SERVICE_DISABLED|has not been used|is disabled/i.test(lastErr) ? "vertex_disabled" : lastErr || "vertex", doneAt: Date.now() });
  const text = ((j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts) || []).map((x) => x.text || "").join("").trim();
  const u = j.usageMetadata || {};
  const usd = (u.promptTokenCount || 0) * GEM_IN + (u.candidatesTokenCount || 0) * GEM_OUT;
  return ref.update({ status: "done", transcript: text.slice(0, 900000), model: used, doneAt: Date.now(),
    costUsd: Math.round(usd * 10000) / 10000, costIls: Math.round(usd * USD_ILS * 100) / 100 });
}

// The transcript -> {summary, notes[], decisions[], tasks[{who, what, due}]} for the meeting's notes.
async function aiMeetSum(ref, d, key) {
  let info = {};
  try { info = JSON.parse(String(d.q || "{}")); } catch (e) { info = {}; }
  const tr = String(info.transcript || "").slice(0, 300000);
  if (!tr) return ref.update({ status: "error", error: "no_text", doneAt: Date.now() });
  const prompt = `This is the transcript of a work meeting of an IT & communications infrastructure manager in Israel.
${info.title ? `Meeting: "${String(info.title).slice(0, 200)}"\n` : ""}${info.guests ? `Participants: ${String(info.guests).slice(0, 400)}\n` : ""}${info.agenda ? `Agenda from the invitation: ${String(info.agenda).slice(0, 1500)}\n` : ""}
Write in ${LANGS[d.lang] || LANGS.he}, short and concrete, only what was really said:
- summary: 2-4 sentences.
- notes: the main points discussed.
- decisions: what was decided.
- tasks: follow-up tasks with who (a name if said, else ""), what, and due (as said, e.g. "עד יום ראשון", else "").
Return only JSON in <json></json>: {"summary":"","notes":[""],"decisions":[""],"tasks":[{"who":"","what":"","due":""}]}
Transcript:
"""${tr}"""`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 4000, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  const cost = costOf(j);
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now(), ...cost });
  const o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
  if (!o || typeof o !== "object") return ref.update({ status: "error", error: "not_read", doneAt: Date.now(), ...cost });
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const strs = (a) => (Array.isArray(a) ? a : []).slice(0, 30).map((x) => c(x, 400)).filter(Boolean);
  const out = { summary: c(o.summary, 1500), notes: strs(o.notes), decisions: strs(o.decisions),
    tasks: (Array.isArray(o.tasks) ? o.tasks : []).slice(0, 30).map((x) => ({ who: c(x && x.who, 80), what: c(x && x.what, 300), due: c(x && x.due, 60) })).filter((x) => x.what) };
  return ref.update({ status: "done", summaryJson: JSON.stringify(out), doneAt: Date.now(), ...cost });
}

// A quote's own texts (title, notes, client, issuer, line names) in the client's language: d.q = {"to":"ru","texts":[...]}.
// A client's request (a ticket from the WhatsApp bot) -> the matching message template for the outsourcing provider, prepared.
// d.text = title + description, d.cands = JSON [{n, s, b}] the user's templates, d.items = JSON [provider names].
async function aiTplPick(ref, d, key) {
  let tpls = [], provs = [];
  try { tpls = JSON.parse(String(d.cands || "[]")); } catch (e) { tpls = []; }
  try { provs = JSON.parse(String(d.items || "[]")); } catch (e) { provs = []; }
  tpls = (Array.isArray(tpls) ? tpls : []).filter((x) => x && x.n).slice(0, 40);
  if (!tpls.length) return ref.update({ status: "done", tplJson: "{}", doneAt: Date.now() });
  const prompt = `An IT / communications manager handles requests from residents (clients). Some requests are forwarded to an outsourcing provider (TV / internet / phone company) with a fixed message template.
The client's request (Hebrew):
"""${String(d.text || "").slice(0, 1000)}"""

The manager's templates (n = name, s = subject, b = body):
${JSON.stringify(tpls)}

Providers: ${JSON.stringify(provs.slice(0, 40))}

Pick the ONE template whose subject matches what the client asks for, even if the wording differs (for example "להוסיף סטרימר", "רוצה עוד סטרימר", "סטרימר נוסף" -> a template about a streamer; "לבטל את המנוי" -> a cancellation template; "מנוי חדש" -> a new-subscription template). When two templates are about the same device, take the closer one. Answer {"name": "", "why": "<short Hebrew reason>"} only when no template is about the same subject at all (for example a broken printer or a Wi-Fi problem).
Copy "name" exactly as it appears in "n".
If one fits, return it prepared:
- "body": the template's body, with blanks ("___", "______", "0002-" lines, [optional parts in brackets]) filled ONLY with facts stated in the request (for example the number of streamers); a blank you cannot fill stays as it is; remove a bracketed optional part that clearly does not apply. Keep every {field} placeholder exactly as written (they are filled later from the client's card) – EXCEPT when the request or the client's messages ("הודעות הלקוח") clearly give that value (for example the subscriber number, the address, the card number): then write the value instead of the placeholder, and likewise fill an empty "{}" from what the client wrote. Do not invent numbers.
- "subject": the template's subject, same rules.
- "provider": the provider (exactly as in the list) the request should go to, or "" if unsure.
- "why": one short Hebrew sentence – why this template.
- "missing": a short Hebrew list of details still missing for the request (for example "מספר הכרטיס בממיר הקיים"), or [].
Return only JSON inside <json></json>: {"name": "...", "subject": "...", "body": "...", "provider": "...", "why": "...", "missing": []}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 3000, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  const cost = costOf(j);
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now(), ...cost });
  const out = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
  const nm = (x) => String(x || "").replace(/[\s"'״׳]/g, "");
  const t = tpls.find((x) => x.n === out.name) || tpls.find((x) => out.name && nm(x.n) === nm(out.name)) || tpls.find((x) => out.name && (nm(x.n).includes(nm(out.name)) || nm(out.name).includes(nm(x.n))));
  console.log("tplpick", JSON.stringify({ req: String(d.text || "").slice(0, 120), names: tpls.map((x) => x.n), out: { name: out.name, why: out.why }, picked: t ? t.n : "" }));
  if (!t) return ref.update({ status: "done", tplJson: JSON.stringify({ name: "", why: String(out.why || "").slice(0, 300) }), doneAt: Date.now(), ...cost });
  const res = { name: t.n, subject: String(out.subject || t.s || "").slice(0, 300), body: String(out.body || t.b || "").slice(0, 6000),
    provider: provs.includes(out.provider) ? out.provider : "", why: String(out.why || "").slice(0, 300),
    missing: (Array.isArray(out.missing) ? out.missing : []).map((x) => String(x).slice(0, 120)).slice(0, 8) };
  return ref.update({ status: "done", tplJson: JSON.stringify(res), doneAt: Date.now(), ...cost });
}

// The history of a ticket / task / card -> a short summary of what matters + which entries are important (the rest is folded).
// d.text = what the card is (title, client, status), d.cands = JSON array of the entries ("dd/MM HH:mm  text"), oldest first.
async function aiNoteSum(ref, d, key) {
  let es = [];
  try { es = JSON.parse(String(d.cands || "[]")); } catch (e) { es = []; }
  es = (Array.isArray(es) ? es : []).slice(-80).map((x) => String(x == null ? "" : x).slice(0, 700));
  if (!es.length) return ref.update({ status: "error", error: "no_text", doneAt: Date.now() });
  const prompt = `You summarize the history of a card in a field-service / IT management app (a service ticket, a task or a client card).
Card: ${String(d.text || "").slice(0, 600)}
Entries, oldest first, numbered from 0:
${es.map((x, i) => `[${i}] ${x}`).join("\n")}

STAY ON THIS CARD'S SUBJECT. The entries can include things that belong to OTHER requests of the same client: WhatsApp messages
the client sent about a different problem while this ticket was open (e.g. the ticket is about e-mail and the client also asks
to add a streamer or a new subscription), linked items, or notes about other tickets. Leave all of those out of "sum" completely
and never pick them in "imp". When unsure whether an entry belongs to this subject, leave it out.
Write in Hebrew, short and concrete, for a technician who opens the card now:
- "sum": 2-5 short lines: what the problem / subject is, what has been done, the current state, and what is still open (and who it waits for). Include specific facts that matter (equipment, model, prices, dates, promises to the client, decisions). No passwords or secrets even if they appear. No generic phrases.
- "imp": the numbers of up to 4 entries a technician must still see in full (a decision, a promise, a price, an important technical detail, the latest answer from the client or supplier). Not routine or automatic entries.
Return only JSON inside <json></json>: {"sum": ["...", "..."], "imp": [3, 7]}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 1200, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  const cost = costOf(j);
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now(), ...cost });
  const out = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
  const sum = (Array.isArray(out.sum) ? out.sum : [out.sum]).filter(Boolean).map((x) => String(x).slice(0, 400)).slice(0, 6);
  if (!sum.length) return ref.update({ status: "error", error: "not_read", doneAt: Date.now(), ...cost });
  const imp = (Array.isArray(out.imp) ? out.imp : []).map(Number).filter((n) => Number.isInteger(n) && n >= 0 && n < es.length).slice(0, 4);
  return ref.update({ status: "done", sumJson: JSON.stringify({ sum, imp }), doneAt: Date.now(), ...cost });
}

async function aiOutSum(ref, d, key) {
  let es = [];
  try { es = JSON.parse(String(d.cands || "[]")); } catch (e) { es = []; }
  es = (Array.isArray(es) ? es : []).slice(-60).map((x) => String(x == null ? "" : x).slice(0, 600));
  const prompt = `You write a short message about a service ticket, to be sent to someone OUTSIDE the office (a service provider, a supplier, a colleague) by WhatsApp or e-mail.
Ticket details:
${String(d.text || "").slice(0, 1000)}
Ticket log, oldest first (internal - most of it must NOT go out):
${es.map((x) => "- " + x).join("\n")}

Only THIS ticket's subject: the log can contain messages about other requests of the same client (another problem raised in the
same WhatsApp chat, other tickets) - leave them out completely.
Write in Hebrew, 2-6 short lines, plain text:
- What the problem / request is, in one clear sentence (use the client's own request if it is clearer than the subject).
- Only the facts the recipient needs to act: equipment, model, account / package details, what the client asked for, what was already tried, a promised date.
- If something is asked of the recipient, say it plainly at the end.
Do NOT include: the app's internal workflow (bot messages, "the bot asked", templates prepared or removed, status changes, "sent by e-mail", follow-ups, who opened the ticket), dates and times of log entries, the client's ID number, passwords, prices that are internal, greetings or signatures. Do not repeat the client name / phone / address - they are added separately.
Return only JSON inside <json></json>: {"text": "..."}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 800, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  const cost = costOf(j);
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now(), ...cost });
  const out = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
  const text = String(out.text || "").trim().slice(0, 1500);
  if (!text) return ref.update({ status: "error", error: "not_read", doneAt: Date.now(), ...cost });
  return ref.update({ status: "done", sumJson: JSON.stringify({ text }), doneAt: Date.now(), ...cost });
}

async function aiTranslate(ref, d, key) {
  let req = {};
  try { req = JSON.parse(String(d.q || "{}")); } catch (e) { req = {}; }
  const texts = (Array.isArray(req.texts) ? req.texts : []).slice(0, 120).map((x) => String(x == null ? "" : x).slice(0, 2000));
  const to = LANGS[req.to] || LANGS[d.lang] || "English";
  if (!texts.length) return ref.update({ status: "error", error: "no_text", doneAt: Date.now() });
  const prompt = `Translate each string of this JSON array into ${to}, for a business price quote (IT / communications work) sent to a client.
Keep unchanged: numbers, prices, units written as symbols, brand and model names, e-mails, phone numbers, URLs, tax ids.
People's and companies' names written in Hebrew letters: transliterate them into the target alphabet. A string already in the target language, or empty, stays as it is.
Return only a JSON array of exactly ${texts.length} strings, in the same order, inside <json></json>.
${JSON.stringify(texts)}`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 8000, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  const cost = costOf(j);
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now(), ...cost });
  const out = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
  if (!Array.isArray(out) || out.length !== texts.length) return ref.update({ status: "error", error: "not_read", doneAt: Date.now(), ...cost });
  return ref.update({ status: "done", translatedJson: JSON.stringify(out.map((x, i) => String(x == null ? texts[i] : x).slice(0, 4000))), doneAt: Date.now(), ...cost });
}

// A project described in words ("30 data points in an office building, ~20 m apart, with a cabinet and a switch")
// -> a work plan and a priced bill of quantities, for the user to check and turn into a quote / a Gantt project.
// d.text = the description, d.q = title / client / extra notes, d.items = the user's price list ("name | unit | price" per line).
// Project types for the AI project quote (d.cat). Each: who the estimator is, how to count, what a quote needs, where prices come from.
const PROJ_DOMAINS = {
  net: { who: "an IT & communications infrastructure contractor (structured cabling, networks, Wi-Fi, telephony)",
    rules: "cable = points × average run × 1.1 waste, rounded up to 305 m boxes; patch panels with ~20% spare ports; a switch with room to grow; 90 m permanent link for copper Ethernet; solid copper, not CCA",
    need: "the quantities (how many points / units), the layout (distances or floors, where the cabinet goes), the equipment level wanted (brands / PoE / managed or not), existing infrastructure, and site conditions (ceiling / wall type, indoor or outdoor, working hours)",
    shops: "zap.co.il, KSP, Ivory, Bug, importers" },
  cctv: { who: "a security systems contractor (CCTV / IP cameras, NVR, access control, intercom, alarms)",
    rules: "cameras by area to cover and required detail (detection / recognition); storage = cameras × bitrate × days of retention; PoE budget of the switch; cable runs per camera; UPS for the recorder; licenses and remote viewing app",
    need: "how many cameras / doors / sensors, indoor or outdoor, resolution and night vision, days of recording, existing cabling, remote viewing, mounting height and surfaces",
    shops: "zap.co.il, security importers (Hikvision / Dahua / Provision ISR distributors), KSP, Ivory" },
  elec: { who: "a licensed electrical contractor (חשמלאי מוסמך) working to the Israeli electricity law and standards",
    rules: "points (sockets, light points, switches) by room; cable cross-sections by load and run; panel (לוח) with breakers, RCDs (ממסר פחת) and spare ways; separate circuits for heavy loads (AC, oven, boiler, EV charger); conduits and boxes; inspection (בודק חשמל) as a line",
    need: "the type of building and area, number of points / rooms, new or replacing existing wiring, panel size and connection (single / three phase, amps), heavy loads, wall type (block / drywall), whether a permit / inspector is needed",
    shops: "Israeli electrical suppliers (e.g. electric wholesalers, ACE, Home Center), zap.co.il" },
  it: { who: "an IT systems integrator (servers, storage, PCs, Microsoft 365 / Google Workspace, backup, firewalls, migrations)",
    rules: "hardware by users and workloads with growth; licenses per user / per core and their yearly cost as separate recurring lines; backup by data size and retention; migration and configuration hours; on-site vs remote labor; warranty / support terms",
    need: "number of users / devices, what runs today and what must move, data size, cloud or on-premises, required uptime and backup, security needs, existing licenses",
    shops: "zap.co.il, KSP, Ivory, Bug, Microsoft / Google list prices, Israeli distributors" },
  sw: { who: "a software / web development studio",
    rules: "break the work into modules / screens / integrations with design, development, QA and project-management hours per module; hourly rates typical in Israel; hosting, domains, third-party services and app-store fees as separate (often recurring) lines; a warranty / support period",
    need: "the platforms (web / iOS / Android), the main screens and features, users and roles, integrations (payments, ERP, APIs), design (existing or new), content and languages, hosting and maintenance after launch",
    shops: "typical Israeli freelance / studio rates, hosting and SaaS list prices" },
  av: { who: "an audio-visual integrator (meeting rooms, displays, projectors, sound, video conferencing)",
    rules: "display size by room depth and seats; microphones and speakers by room size; cabling (HDMI / HDBaseT / network); mounting and control; per-room configuration and training",
    need: "how many rooms and their size / seats, what each room is for, existing equipment, conferencing platform (Teams / Zoom), wall / ceiling mounting, wired or wireless sharing",
    shops: "zap.co.il, KSP, Ivory, AV importers" },
  solar: { who: "a solar PV contractor in Israel",
    rules: "system size (kWp) by roof area and consumption; panels, inverter(s), mounting structure, DC/AC cabling and protection, grid connection with the electric company, permits and engineer; storage batteries if asked; expected yearly yield in Israel",
    need: "roof area and type, orientation and shading, monthly electricity use, single / three phase connection, sell to the grid or self use, batteries",
    shops: "Israeli solar suppliers and importers, zap.co.il" },
  hvac: { who: "an HVAC contractor (air conditioning and ventilation) in Israel",
    rules: "cooling capacity (BTU / HP) by room area, height, sun and occupancy; split / mini-central / VRF choice; pipe runs, drains, electrical connection, wall openings; removing old units; condensate and outdoor unit placement",
    need: "rooms and their areas, existing units, type of system wanted, distances to the outdoor unit, electrical capacity, building restrictions (roof / facade)",
    shops: "Israeli AC importers and stores (Tadiran, Electra, Tornado distributors), zap.co.il" },
  reno: { who: "a renovation / building contractor in Israel (קבלן שיפוצים)",
    rules: "quantities per m² / linear meter by trade (demolition, masonry, plaster, drywall, flooring, tiling, painting, carpentry, plumbing, electricity, waste removal); materials and labor separately where usual; site protection and cleaning",
    need: "the rooms / areas in m², what is demolished and what is built, finish level (basic / standard / premium), materials supplied by the client or the contractor, occupied or empty site, access and parking",
    shops: "Israeli building suppliers (Home Center, ACE, tile and sanitary stores), typical contractor price lists" },
  plumb: { who: "a plumbing contractor in Israel",
    rules: "points (sinks, toilets, showers, appliances) with supply and drain lines; pipe types and lengths; water heater / boiler; leak tests; wall / floor opening and closing as lines",
    need: "the points and rooms, new or replacing pipes, pipe type, water heater, access to drain lines, floor / wall finishes",
    shops: "Israeli plumbing suppliers and stores, typical contractor rates" },
  maint: { who: "a service provider pricing an ongoing service / maintenance contract",
    rules: "a monthly (or yearly) fee from the expected visits, remote hours, response times (SLA) and coverage; what is included and what is billed extra; on-call; parts excluded unless said",
    need: "what is covered (devices / users / sites / systems), required response times and hours, expected monthly workload, on-site vs remote, contract length",
    shops: "typical Israeli service / support rates" },
  other: { who: "an experienced project estimator for contractors and service providers in Israel",
    rules: "split the work into its natural trades or stages; quantities from the description with explicit assumptions; materials, equipment, labor, transport, permits and subcontractors as separate lines",
    need: "the scope and quantities, the site and its conditions, the quality level wanted, what exists already, and the schedule",
    shops: "Israeli suppliers and stores relevant to the work (zap.co.il and others)" }
};

async function aiProjPlan(ref, d, key, org) {
  const mem = await loadPriceMem(org);
  const desc = String(d.text || "").slice(0, 1000), extra = String(d.q || "").slice(0, 1500), cat = String(d.items || "").slice(0, 9000);
  // "compare": price exactly the user's quote lines (d.cands: "i | name | qty | unit | his price") instead of building a plan
  const cmp = d.type === "compare", given = String(d.cands || "").slice(0, 12000);
  const dk = String(d.cat || "auto"), D = PROJ_DOMAINS[dk];
  const auto = !D;
  const who = auto ? "an experienced project estimator in Israel. First identify what kind of project this is (communications / networks, security cameras, electrical, IT systems, software, audio-visual, solar, air conditioning, renovation, plumbing, a service contract, or other) and work as a senior estimator of that trade" : "a senior estimator for " + D.who + " in Israel";
  const rulesTxt = auto ? "follow the professional practice and Israeli standards of the identified trade (e.g. for cabling: cable = points × average run × 1.1 waste; for electricity: circuits, RCDs and an inspector; for software: hours per module)" : D.rules;
  const needTxt = auto ? "the scope and quantities, the site / platform and its conditions, the quality or equipment level wanted, what exists already, and the schedule" : D.need;
  const shops = auto ? "Israeli suppliers and stores relevant to the trade (zap.co.il, KSP, Ivory, Bug, building / electrical / plumbing suppliers, importers)" : D.shops;
  const prompt = `You are ${who}.
${cmp ? `Compare prices for the items of a price quote the user is preparing ("${desc}"). Price EXACTLY these lines - do not add, remove, merge or reorder them; keep "i", the name, qty and unit as given ("i | name | qty | unit | the price he put now, 0 = none"):
${given}
Do not build a work plan (phases may be []).` : `Build a realistic work plan and a priced bill of quantities (כתב כמויות) for this project:
"""${desc}"""`}
${extra ? `More details from the user: """${extra}"""\n` : ""}${cat ? `The user's own price list (prices before VAT, ILS). When an item fits, use its name and price and set "cat":1:\n${cat}\n` : ""}
Rules:
${cmp ? `- Keep every given line as it is; price it as described (a vague name: price the common version and say what you assumed in "assumptions").
- If something a professional would include is missing from the quote (installation, small parts, testing, transport...), list it in "questions" as a suggestion - do not add lines.
` : `- Quantities must follow from the description with explicit, stated assumptions (${rulesTxt}). Respect the standards and regulations of the trade in Israel and say when the description is ambiguous.
- Include everything a professional would: materials, equipment, small parts, labor per unit, installation, configuration, testing / inspection, documentation, permits where needed, recurring costs (licenses, subscriptions, maintenance) as separate lines marked "לחודש" / "לשנה" in the unit, and items usually done by other trades as separate lines.
${mem ? `Prices your team's earlier searches found (ILS before VAT, "name | unit | price | source | date"). When an item here is the same product, use this price WITHOUT searching, set "mem":1 and source "זיכרון מחירים · " + its source:
${mem.slice(0, 20000)}
` : ""}`}- Prices: ILS before VAT, realistic for Israel today. For equipment and materials not in the price list or the team's prices, use web search for current Israeli prices (${shops}) and put the store / site in "source". Labor at typical Israeli rates for this trade.
- Price comparison for EVERY line, all per unit, ILS before VAT:
  "my" = ${cmp ? "the price the user put on the line (the last value given; 0 = none)" : "the price in the user's own price list when an item there fits (else 0)"};
  "market" = a typical current Israeli market price, with "low" / "high" = the usual range (web: stores, importers, contractors' price lists);
  "midrag" = the price Midrag (מדרג, midrag.co.il - Israel's contractor rating site, with price guides "מחירון" / "כמה עולה" for aluminum work, windows and doors, electricians, plumbers, renovation, AC, cameras, communication cabling and more) gives for this work or item, and "msrc" = that Midrag page's title or URL. Search Midrag (e.g. "מדרג מחירון <item>" or site:midrag.co.il) for the main contractor-work lines; 0 when Midrag has no price for it. Never invent a Midrag price.
  "price" = the price you recommend for the quote (the user's own price when it is reasonable, else the market price).
${cmp ? "" : `- Work plan: sequential phases with working days and crew, sized to the quantities.
`}${cmp || d.type === "force" ? "- The user asked to build now: where details are missing, assume what is typical, and state every such assumption in \"assumptions\"." : `- FIRST decide whether the description is enough for a quote a professional would stand behind. A good quote needs: ${needTxt}. If TWO OR MORE of these are not stated, or any one that changes the price by more than ~20%, do NOT search and do NOT build: return only {"need":[{"q":"the question","why":"why it matters for the price","options":["typical answer 1","typical answer 2"],"default":"the most common answer"}]} with 2-8 of the most important questions. Otherwise build, put what you assumed in "assumptions", and list the remaining open details in "questions".`}
Write all texts in ${LANGS[d.lang] || LANGS.he}.
Return only JSON in <json></json>:
{"title":"short project title","summary":"2-3 sentences","assumptions":["..."],
 "lines":[{${cmp ? '"i":0,' : ""}"name":"","qty":1,"unit":"","price":0,"my":0,"market":0,"low":0,"high":0,"midrag":0,"msrc":"","kind":"material|labor","source":"","cat":0,"mem":0}],
 "phases":[{"name":"","days":1,"crew":"","work":"what is done"}],
 "questions":[{"q":"an open detail to confirm with the client","why":"how it affects the price","options":["typical answer"],"default":"what you assumed"}],"risks":["..."]}
Numbers are plain numbers.`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 12000, messages: [{ role: "user", content: prompt }],
      tools: [{ type: "web_search_20250305", name: "web_search", max_uses: 8 }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 200), doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  let o = readJson(text), cost = costOf(j);
  if (!o && text.trim()) {
    const fx = await repairJson(key, text, '{"title","summary","assumptions":[],"lines":[{"i","name","qty","unit","price","my","market","low","high","midrag","msrc","kind","source","cat"}],"phases":[{"name","days","crew","work"}],"questions":[{"q","why","options":[],"default"}],"risks":[]} or {"need":[{"q","why","options":[],"default"}]}');
    o = fx.o;
    cost = addCost(cost, costOf(fx.j));
  }
  if (!o) return ref.update({ status: "error", error: j.stop_reason === "max_tokens" ? "too_long" : "not_read", doneAt: Date.now(), ...cost });
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  if (o && Array.isArray(o.need) && o.need.length && d.type !== "force" && !cmp) {
    const need = o.need.slice(0, 10).map((x) => ({ q: c(x.q, 200), why: c(x.why, 200), options: (Array.isArray(x.options) ? x.options : []).slice(0, 6).map((y) => c(y, 80)).filter(Boolean), default: c(x.default, 120) })).filter((x) => x.q);
    if (need.length) return ref.update({ status: "done", needJson: JSON.stringify(need), doneAt: Date.now(), ...cost });
  }
  if (!o || !Array.isArray(o.lines) || !o.lines.length) return ref.update({ status: "error", error: "not_built", doneAt: Date.now(), ...cost });
  const num = (v) => { const x = parseFloat(String(v == null ? "" : v).replace(/[^\d.\-]/g, "")); return isFinite(x) ? x : 0; };
  const strs = (a, k, n) => (Array.isArray(a) ? a : []).slice(0, k).map((x) => c(x, n)).filter(Boolean);
  const plan = {
    title: c(o.title, 120), summary: c(o.summary, 800), assumptions: strs(o.assumptions, 15, 300),
    lines: o.lines.slice(0, 80).map((x) => ({ ...(cmp ? { i: Math.round(num(x.i)) } : {}), name: c(x.name, 200), qty: num(x.qty) || 1, unit: c(x.unit, 20), price: num(x.price),
      my: num(x.my), market: num(x.market), low: num(x.low), high: num(x.high), midrag: num(x.midrag), msrc: c(x.msrc, 200),
      kind: x.kind === "labor" ? "labor" : "material", source: c(x.source, 200), cat: x.cat ? 1 : 0, mem: x.mem ? 1 : 0 })).filter((x) => x.name),
    phases: (Array.isArray(o.phases) ? o.phases : []).slice(0, 20).map((x) => ({ name: c(x.name, 120), days: Math.max(0.5, num(x.days) || 1), crew: c(x.crew, 80), work: c(x.work, 400) })).filter((x) => x.name),
    questions: (Array.isArray(o.questions) ? o.questions : []).slice(0, 10).map((x) => typeof x === "string" ? { q: c(x, 300), why: "", options: [], default: "" }
      : { q: c(x.q, 300), why: c(x.why, 200), options: (Array.isArray(x.options) ? x.options : []).slice(0, 6).map((y) => c(y, 80)).filter(Boolean), default: c(x.default, 120) }).filter((x) => x.q),
    risks: strs(o.risks, 10, 300)
  };
  // what was found on the web now goes to the team's price memory
  await savePriceMem(org, plan.lines.filter((x) => !x.cat && !x.mem && x.source && x.source !== "ידני").map((x) => ({ ...x, price: x.market || x.price, from: cmp ? "compare" : "project" })));
  if (cmp) plan.compare = 1;
  return ref.update({ status: "done", planJson: JSON.stringify(plan), doneAt: Date.now(), memUsed: plan.lines.filter((x) => x.mem).length, ...cost });
}

// A photo of one wall (uploaded in parts under the request), for the wall view of a plan. type "raw": the photo as taken ->
// the wall's corners in the picture and an estimate of its size. type "flat": the photo already straightened to the wall's
// rectangle (items = {"w","h"} in meters) -> the furniture standing in front of the wall, as boxes. Answer in sumJson.
async function aiWallScan(ref, d, key) {
  const snap = await ref.collection("parts").get();
  const parts = snap.docs.map((x) => x.data()).filter((x) => x.by === d.by).sort((a, b) => (a.i || 0) - (b.i || 0));
  const data = parts.map((x) => String(x.b || "")).join("");
  await Promise.all(snap.docs.map((x) => x.ref.delete())).catch(() => {});
  if (!data) return ref.update({ status: "error", error: "no_file", doneAt: Date.now() });
  const mime = /^image\/(jpeg|png|webp)$/.test(String(d.mime || "")) ? d.mime : "image/jpeg";
  let ctx = {}; try { ctx = JSON.parse(String(d.items || "{}")) || {}; } catch (e) { ctx = {}; }
  const W = Number(ctx.w) > 0 ? Math.min(60, Number(ctx.w)) : 0, H = Number(ctx.h) > 0 ? Math.min(12, Number(ctx.h)) : 0;
  const flat = d.type === "flat";
  const prompt = flat
    ? `This picture is ONE interior wall of a room, already straightened so that the picture's rectangle is the wall's rectangle${W && H ? ` (${W} m wide, ${H} m high)` : ""}: the left edge is the wall's start, the bottom edge is the floor.
An IT / communications installer plans sockets and cable trays on this wall. List every piece of FURNITURE or large object that stands in front of the wall or hangs on it and hides part of it: desks, tables, cupboards, shelves, drawers, sofas, beds, kitchen units, a fridge, a TV on a stand, a radiator, an air conditioner.
Do NOT list: sockets, switches, cables, small pictures, doors, windows, curtains, the floor, people.
For each one give the box of the wall area it hides, as fractions of the picture: x1, x2 from the left edge (0..1), y1, y2 from the top edge (0..1; 1 = the floor). "kind" is one of ${JSON.stringify(WALL_FURN)} (desk = a work desk, table = a big table, reception = a counter, closet = a tall cupboard, shelf = an open bookcase, low = a low cabinet / drawers, sofa, kitchen = kitchen units, bench = a long double desk, custom = anything else), and "name" is 1-3 words in Hebrew.
Return ONLY JSON: {"furn":[{"kind":"desk","name":"שולחן עבודה","x1":0.1,"x2":0.4,"y1":0.62,"y2":1}]}. No furniture: {"furn":[]}. All numbers plain.`
    : `This is a phone photo of ONE interior wall of a room in Israel, taken by an IT / communications installer who needs a scaled drawing of that wall.
1. Find the wall face that fills most of the picture and give its four corners in the picture - where it meets the ceiling (top) and the floor (bottom); when a corner is hidden behind furniture, continue the wall's edges to where it must be. Fractions of the picture: x from the left edge, y from the top edge (0..1), in the order top-left, top-right, bottom-right, bottom-left.
2. Estimate the real width and height of that wall in meters. Measure against things of a known size that you see ON or AT the wall: an interior door leaf is about 2.03 m high and 0.8 m wide; a socket / switch plate is about 8 cm; floor tiles are usually 60 or 80 cm (count them along the wall); a kitchen counter top is 0.9 m high; a desk is 0.75 m high; ceilings in Israel are usually 2.5-2.7 m.${W || H ? ` Already known from the plan: ${W ? `the wall is about ${W} m long` : ""}${W && H ? ", " : ""}${H ? `the ceiling is ${H} m` : ""} - use it as a reference.` : ""}
"basis": what you measured against, a few words in Hebrew. "conf": "high" only when a clear reference of known size is on the wall's plane, "medium" when the reference is near it, "low" when you guessed.
Return ONLY JSON: {"wallW":4.2,"wallH":2.6,"conf":"medium","basis":"דלת פנים בגובה 2.03 מ'","corners":[[0.08,0.1],[0.93,0.12],[0.95,0.9],[0.06,0.88]]}. All numbers plain.`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 1500, messages: [{ role: "user", content: [{ type: "image", source: { type: "base64", media_type: mime, data } }, { type: "text", text: prompt }] }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const cost = costOf(j);
  const o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
  if (!o) return ref.update({ status: "error", error: "unreadable", doneAt: Date.now(), ...cost });
  return ref.update({ status: "done", sumJson: JSON.stringify(wallScanClean(o)), doneAt: Date.now(), ...cost });
}

// A hand-drawn sketch of a floor (photo, uploaded in parts under the request) -> a communications plan to draw:
// the outline, the rooms, and the points / equipment the sketch marks, in a 0..1000 grid (y down), plus any dimensions.
// No photo (parts 0) and a spoken / typed description in items -> the same plan, drawn from the words.
async function aiSketch(ref, d, key) {
  const desc = String(d.items || "").trim().slice(0, 8000);
  if (!Number(d.parts) && desc) return aiSketchFrom(ref, d, key, [{ type: "text", text: `The installer DESCRIBED the place in words (dictated by voice, so expect spoken Hebrew, repetitions and transcription mistakes - read for meaning):
"""${desc}"""
${d.text ? `His extra note: "${String(d.text).slice(0, 800)}"\n` : ""}Draw the floor he describes as a clean plan, like a draftsman turning a phone call into a sketch:
1. The outline and inner walls as straight horizontal / vertical segments, with the rooms in a sensible layout that matches what he said (sizes, order, "next to", "at the end of the corridor", "on the left"). Use the sizes he gives to keep the proportions; where he gives none, assume ordinary sizes (an office room ~3x4 m, a corridor ~1.5 m wide). Coordinates are in a grid where the drawing maps to x 0..1000 and y 0..H (H keeps the proportions), y grows downward; leave a margin of ~40.
2. Rooms: their names as he said them and a rectangle polygon for each.
3. Every point / equipment he asks for, placed inside its room near a wall (not in the middle): data / network points, phone points, WiFi access points, cameras, access control / intercom, the communications cabinet, a switch, a patch panel, TV points, and anything else from the type list (router, firewall, NVR, server, NAS, UPS, PDU, fiber ODF, PoE injector, optical / media converter, SFP module, fiber patch cords, fiber splices, a fiber wall box, the fiber entry from the provider / another building (fin), a small edge switch, WiFi controller, cabinet accessories (brush panel, blank panel, shelf, cable manager, vertical cable manager, fan unit, grounding bar, screws kit), IP intercom, IP speaker, time clock, alarm panel, printer, display). "3 points in the manager's room" = one item with count 3. Put the cabinet where he says; if he says nothing about it, do not invent one, add a note.
4. Dimensions: one dim line for each size he gave (e.g. the building width), in meters.
5. widthM / heightM of the whole drawing in meters when known from his sizes, else null.
6. notes: every assumption you made (sizes you guessed, a layout he left open) so he can check it.
7. Heights he says ("שקע חשמל בגובה 110", "נקודה ליד השולחן ב-30", "מגש בתקרה") go into "h" (meters) of that point; "על הטיח" -> "surf": true; power sockets are type "power", a multi-socket box ("רב שקע", "D17") type "multi"; furniture he mentions -> "furn" (center x, y, sizes in meters when said); trays / conduits he mentions along walls -> "trays" (kind wall / skirt / ceil / pipe, points along the walls, "h" in meters); a ceiling height -> "ceilM".` }]);
  const snap = await ref.collection("parts").get();
  const parts = snap.docs.map((x) => x.data()).filter((x) => x.by === d.by).sort((a, b) => (a.i || 0) - (b.i || 0));
  const data = parts.map((x) => String(x.b || "")).join("");
  const cleanup = () => Promise.all(snap.docs.map((x) => x.ref.delete())).catch(() => {});
  if (!data) { await cleanup(); return ref.update({ status: "error", error: "no_file", doneAt: Date.now() }); }
  const mime = /^image\/(jpeg|png|webp)$/.test(String(d.mime || "")) ? d.mime : "image/jpeg";
  const note = String(d.text || "").slice(0, 800);
  const prompt = `This is a photo of a HAND-DRAWN sketch (pen on paper) of a floor / building outline, made by an IT & communications installer in Israel to plan a communications (network) installation.${note ? ` His note: "${note}"` : ""}
Read it like a draftsman and return a clean plan:
1. The outline and inner walls as straight line segments. Straighten shaky hand lines: snap to horizontal / vertical when nearly so, close corners. Coordinates are in a grid where the drawing's bounding box maps to x 0..1000 and y 0..H (H keeps the drawing's proportions), y grows downward.
2. Rooms: their names as written (Hebrew allowed) and a polygon for each (or a rectangle).
3. Everything marked for the installation, by free handwriting or symbols: data / network points ("נק"ד", "נקודה", "רשת", "D", "X" in a circle, a number of points like "3 נק'"), phone points, WiFi access points ("AP", "WIFI", "וויפי"), cameras ("מצלמה", "CAM"), access control / intercom ("בקרת כניסה", "קודן", "אינטרקום"), the communications cabinet ("ארון", "ארון תקשורת", "RACK"), a switch, a patch panel, TV points. For "3 points" at one spot return count 3. If no cabinet is marked, do not invent one.
4. Dimensions written on the sketch (e.g. "8 מ'", "12m", "450") with the segment they measure, in meters.
5. If there is a building width / length written, give widthM / heightM of the whole drawing in meters, else null.
6. Heights: a number written by a point / socket / box (e.g. "110", "ח-30", "גובה 1.2", "@40") is its mounting height from the floor - give it as "h" in meters (110 -> 1.1); none written -> null. "על הטיח" / "עה\"ט" / "חיצוני" by a point -> "surf": true. Power sockets ("חשמל", "שקע חשמל", "⚡", "E", "230") are type "power" (not data) - a double one "power2", a red / UPS-protected one ("מוגן", "אדום", "UPS") "powerups", a 16A / air-conditioner socket ("מזגן", "16A", "כוח") "power16", a USB socket "usb"; a multi-socket box ("רב שקע", "רב-שקע", "D17", "קופסה מודולרית") is type "multi", a floor box ("קופסת רצפה") "floorbox", a desk / pop-up box ("שולחני", "פופאפ") "deskbox", an HDMI / multimedia point "hdmi". A size written by the communications cabinet ("ארון 12U", "42U") goes in its "label".
7. Furniture drawn or written (a desk "שולחן", a meeting table, a reception counter "דלפק", a tall closet "ארון בגדים / ארון משרדי" - not the communications cabinet, shelves "ספרייה / כוורת", a low cabinet "שידה", a sofa "ספה", a kitchenette "מטבחון") -> "furn" with its center x, y in the same grid, w / d / h in meters when written (else null), rot in degrees (0 = its width along x).
8. Cable trays / conduits drawn as lines and marked ("תעלה", "תעלת תקשורת", "שיפולים", "מגש", "סולם כבלים", "צנרת", "משורית", "שרשורית") -> "trays": kind wall (a trunking on the wall) / skirt (skirting) / ceil (a tray in / above the ceiling) / pipe (conduit in the wall or floor) / split (a divided power + data trunking, "מחולקת") / panel (a panel trunking with modular sockets, "תעלת פאנל") / ladder (an open cable ladder / tray, "סולם") / floor (a floor trunking, "תעלת רצפה") / flex (flexible conduit, "שרשורית"), its points along the line, and "h" in meters when a height is written.
9. A room / ceiling height written ("תקרה 280", "גובה חדר 2.7", "תקרה אקוסטית 2.6") -> "ceilM" in meters, else null.
Return only JSON in <json></json>:
{"title":"","H":700,"widthM":null,"heightM":null,
 "walls":[[x1,y1,x2,y2]],
 "rooms":[{"name":"","poly":[[x,y]]}],
 "items":[{"type":"power|power2|powerups|power16|usb|multi|floorbox|deskbox|hdmi|data|phone|ap|camera|access|tv|intercom|speaker|clock|alarm|printer|display|cabinet|switch|panel|router|firewall|nvr|server|nas|wlc|ups|pdu|brush|blank|shelf|cabmgr|vmgr|fan|earth|screws|odf|sfp|fpatch|fsplice|fbox|fin|poeinj|mc|extsw|other","x":0,"y":0,"count":1,"room":"","label":"","h":null,"surf":false}],
 "dims":[{"x1":0,"y1":0,"x2":0,"y2":0,"m":0,"text":""}],
 "furn":[{"kind":"desk|table|reception|closet|shelf|low|sofa|kitchen|bench|custom","x":0,"y":0,"w":null,"d":null,"h":null,"rot":0,"name":""}],
 "trays":[{"kind":"wall|skirt|ceil|pipe|split|panel|ladder|floor|flex","pts":[[x,y]],"h":null}],
 "ceilM":null,
 "notes":["anything unclear the installer should check"]}
All numbers plain. Texts in ${LANGS[d.lang] || LANGS.he}.`;
  await cleanup();
  return aiSketchFrom(ref, d, key, [{ type: "image", source: { type: "base64", media_type: mime, data } }, { type: "text", text: prompt }]);
}
const SKETCH_JSON = `Return only JSON in <json></json>:
{"title":"","H":700,"widthM":null,"heightM":null,
 "walls":[[x1,y1,x2,y2]],
 "rooms":[{"name":"","poly":[[x,y]]}],
 "items":[{"type":"power|power2|powerups|power16|usb|multi|floorbox|deskbox|hdmi|data|phone|ap|camera|access|tv|intercom|speaker|clock|alarm|printer|display|cabinet|switch|panel|router|firewall|nvr|server|nas|wlc|ups|pdu|brush|blank|shelf|cabmgr|vmgr|fan|earth|screws|odf|sfp|fpatch|fsplice|fbox|fin|poeinj|mc|extsw|other","x":0,"y":0,"count":1,"room":"","label":"","h":null,"surf":false}],
 "dims":[{"x1":0,"y1":0,"x2":0,"y2":0,"m":0,"text":""}],
 "furn":[{"kind":"desk|table|reception|closet|shelf|low|sofa|kitchen|bench|custom","x":0,"y":0,"w":null,"d":null,"h":null,"rot":0,"name":""}],
 "trays":[{"kind":"wall|skirt|ceil|pipe|split|panel|ladder|floor|flex","pts":[[x,y]],"h":null}],
 "ceilM":null,
 "notes":["anything unclear the installer should check"]}
All numbers plain.`;
/** Sends the photo or the description to Claude and turns the answer into a plan. */
async function aiSketchFrom(ref, d, key, content) {
  if (content.length === 1) content[0].text += "\n" + SKETCH_JSON + ` Texts in ${LANGS[d.lang] || LANGS.he}.`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 8000, messages: [{ role: "user", content }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const cost = costOf(j);
  let o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
  if (!o) { const rp = await repairJson(key, (j.content || []).map((b) => b.text || "").join(""), "{title,H,widthM,heightM,walls:[[x1,y1,x2,y2]],rooms:[{name,poly}],items:[{type,x,y,count,room,label,h,surf}],dims:[{x1,y1,x2,y2,m,text}],furn:[{kind,x,y,w,d,h,rot,name}],trays:[{kind,pts,h}],ceilM,notes:[]}"); o = rp.o; }
  if (!o) return ref.update({ status: "error", error: "unreadable", doneAt: Date.now(), ...cost });
  const n = (v, a, b) => { const x = Number(v); return isFinite(x) ? Math.max(a, Math.min(b, x)) : a; };
  const H = n(o.H || 700, 100, 3000);
  const TYPES = ["power", "power2", "powerups", "power16", "usb", "multi", "floorbox", "deskbox", "hdmi", "data", "phone", "ap", "camera", "access", "tv", "intercom", "speaker", "clock", "alarm", "printer", "display", "cabinet", "switch", "panel", "router", "firewall", "nvr", "server", "nas", "wlc", "ups", "pdu", "brush", "blank", "shelf", "cabmgr", "vmgr", "fan", "earth", "screws", "odf", "sfp", "fpatch", "fsplice", "fbox", "fin", "poeinj", "mc", "extsw", "other"];
  const plan = {
    title: String(o.title || "").slice(0, 120), H,
    widthM: Number(o.widthM) > 0 ? Number(o.widthM) : null, heightM: Number(o.heightM) > 0 ? Number(o.heightM) : null,
    walls: (Array.isArray(o.walls) ? o.walls : []).slice(0, 400).filter((w) => Array.isArray(w) && w.length === 4).map((w) => w.map((v, i) => n(v, 0, i % 2 ? H : 1000))),
    rooms: (Array.isArray(o.rooms) ? o.rooms : []).slice(0, 80).map((x) => ({ name: String(x.name || "").slice(0, 60),
      poly: (Array.isArray(x.poly) ? x.poly : []).slice(0, 40).filter((p) => Array.isArray(p) && p.length === 2).map((p) => [n(p[0], 0, 1000), n(p[1], 0, H)]) })),
    items: (Array.isArray(o.items) ? o.items : []).slice(0, 400).map((x) => ({ type: TYPES.includes(x.type) ? x.type : "other",
      x: n(x.x, 0, 1000), y: n(x.y, 0, H), count: Math.round(n(x.count || 1, 1, 96)), room: String(x.room || "").slice(0, 60), label: String(x.label || "").slice(0, 60), ...itemExtra(x) })),
    dims: (Array.isArray(o.dims) ? o.dims : []).slice(0, 60).map((x) => ({ x1: n(x.x1, 0, 1000), y1: n(x.y1, 0, H), x2: n(x.x2, 0, 1000), y2: n(x.y2, 0, H), m: Number(x.m) || 0, text: String(x.text || "").slice(0, 30) })),
    notes: (Array.isArray(o.notes) ? o.notes : []).slice(0, 10).map((x) => String(x).slice(0, 300)),
    ...sketchExtras(o, H)
  };
  return ref.update({ status: "done", planJson: JSON.stringify(plan), doneAt: Date.now(), ...cost });
}

// 🧭 Diagrams (web/flow.html). The page writes aiReq {kind: "flowscan", type: flow | tech | net, cat: photo | ink | text}:
// photo - a picture of a diagram drawn on paper / a whiteboard or printed (in parts under the request);
// ink   - the page itself as a picture: the real shapes in grey with a short name each (N1, N2... listed in items), the new handwriting in black;
// text  - a description in words (items). The answer {flowJson} is the diagram in a grid 0..1000 wide (flowClean in gates.js).
const FLOW_KINDS = { flow: "an administrative flowchart (a work process: steps, decisions, approvals, forms, roles)", tech: "a technical diagram (systems, services, databases, data flow)", net: "an IT network topology (network devices and the links between them)" };
const FLOW_SHAPES = `Shape types ("t"):
- flowchart: start (rounded pill: start / end), proc (rectangle: an action / step), dec (diamond: a decision / question), io (parallelogram: input / output), doc (a document / form, wavy bottom), sub (rectangle with double side lines: a sub-process), person (a role / a person / who is responsible), wait (waiting / an approval step), note (a free remark in a box), text (free writing with no frame: a caption / a heading inside the drawing), lane (a big frame around several shapes: an area of responsibility / a department).
- technical: db (cylinder: database / storage), svc (a service / system / API), cloud (a cloud: an external service); the flowchart types are allowed too.
- network: inet (internet / WAN / provider), ont (fiber modem / ONT / the provider's entry), fw (firewall, e.g. FortiGate), router, sw (switch), ap (WiFi access point), server, pc (desktop / workstations), laptop, printer, phone (IP phone / PBX extension), cam (camera), nvr, nas (NAS / backup storage), ups, mobile (smartphone / tablet), patch (patch panel), pbx (telephone exchange / PBX), iot (smart-home / IoT / any other device), tv (TV / display screen), rack (a frame: communications cabinet), site (a frame: a building / site / floor / VLAN area).`;
const FLOW_JSON = `Return only JSON in <json></json>:
{"title":"","kind":"flow|tech|net","H":700,
 "nodes":[{"id":"a1","t":"proc","x":500,"y":80,"w":160,"h":60,"text":"","sub":""}],
 "edges":[{"a":"a1","b":"a2","text":"","line":"solid|dash|dot|fiber|wifi","arr":"end|both|none"}],
 "labels":[{"id":"N1","text":""}],
 "notes":["anything unclear the user should check"]}
Coordinates: a grid where the picture (or your own layout) is x 0..1000 and y 0..H, y grows downward, H keeps the proportions; x, y are the MIDDLE of the shape, w and h its size in the same grid (0 for network devices - they have a fixed size). Node ids: a1, a2, a3... All numbers plain.
"text" is the writing inside / beside the shape, exactly as written (keep its language; fix only obvious handwriting misreads); "sub" is a second small line when there is one (for a device: its IP address / model / port; for a step: who is responsible).
Edges: one per line / arrow between two shapes, "a" -> "b" in the arrow's direction; "text" is what is written on the line (כן / לא, a condition, a port, a VLAN, a speed); "line": dash for a dashed line, dot for a dotted one, fiber for an optical fiber link, wifi for a wireless link, else solid; "arr": end (an arrow head at b), both, or none (a plain line - usual in a network drawing).`;
async function aiFlowScan(ref, d, key) {
  const kind = FLOW_KINDS[d.type] ? d.type : "flow", mode = ["photo", "ink", "text"].includes(d.cat) ? d.cat : "photo";
  const lang = LANGS[d.lang] || LANGS.he, items = String(d.items || "").slice(0, 8800);
  let content, known = [];
  if (mode === "text") {
    if (items.trim().length < 5) return ref.update({ status: "error", error: "no_text", doneAt: Date.now() });
    content = [{ type: "text", text: `Build ${FLOW_KINDS[kind]} from this description. It may be dictated by voice: expect spoken Hebrew, repetitions and transcription mistakes - read for meaning.
"""${items}"""
Draw it like a professional: every step / device once, short clear texts (2-6 words in a shape), decisions as questions with their exits named (כן / לא), a clear start and end for a process. Lay it out top to bottom in tidy rows with even spacing and no overlaps (shapes about 160 x 60 in the grid, at least 60 between rows and 40 between shapes in a row); for a network: the internet at the top, then the firewall / router, the switches, and the end devices at the bottom.
${FLOW_SHAPES}
${FLOW_JSON}
"labels" stays empty. "notes": what you assumed. Texts in ${lang}.` }];
  } else {
    const snap = await ref.collection("parts").get();
    const parts = snap.docs.map((x) => x.data()).filter((x) => x.by === d.by).sort((a, b) => (a.i || 0) - (b.i || 0));
    const data = parts.map((x) => String(x.b || "")).join("");
    await Promise.all(snap.docs.map((x) => x.ref.delete())).catch(() => {});
    if (!data) return ref.update({ status: "error", error: "no_file", doneAt: Date.now() });
    const mime = /^image\/(jpeg|png|webp)$/.test(String(d.mime || "")) ? d.mime : "image/jpeg";
    let prompt;
    if (mode === "ink") {
      try { known = JSON.parse(items).map((x) => String(x.id || "")); } catch (e) { known = []; }
      prompt = `This picture is a page of a diagram editor (${FLOW_KINDS[kind]}). The GREY shapes and grey lines already exist in the editor; each grey shape has a short blue name above its corner (N1, N2...). Their list: ${items || "[]"}
Everything drawn in BLACK is new handwriting the user just drew with a pen / finger on top: shapes, lines / arrows, and handwritten words (Hebrew or English).
Turn only the BLACK handwriting into diagram parts:
1. "nodes": every new hand-drawn shape (with the words written in it or right beside it as its text), at the place and size it was drawn. Words written alone, not inside a shape and not on a line: a "note" node for a remark, or - in a network drawing - the device they name ("מתג", "SW", "נתב", "שרת", "AP", "מצלמה"...) as that device type.
2. "edges": every new hand-drawn line / arrow, between new shapes (their a1, a2... ids) and / or existing grey shapes (their N names), with the words written on it.
3. "labels": black words written INSIDE an existing grey shape become its text: {"id":"N3","text":"..."}.
Do not return the grey shapes or the grey lines themselves.
${FLOW_SHAPES}
${FLOW_JSON}
Texts stay in the language they were written in.`;
    } else {
      prompt = `This is a photo (or a screenshot) of a diagram: drawn by hand on paper or on a whiteboard, or printed. It is expected to be ${FLOW_KINDS[kind]} - if it is clearly another of the three kinds (flow / tech / net), say so in "kind".
Read it like a draftsman and return it as a clean, editable diagram:
1. "nodes": every shape with its writing (handwritten Hebrew / English - read carefully), at its place in the picture (the middle of the shape) and its size. Choose the type by the drawn form AND by what is written: a diamond is a decision, a pill / ellipse at the top or the bottom is start / end, a cylinder is a database; in a network drawing choose the device by its label or symbol ("FW", "Forti", "חומת אש" -> fw; "SW", "מתג", "סוויץ'" -> sw; "נתב", "Router", "D-Link" -> router; "AP", "WiFi" -> ap; "שרת" -> server; "מדפסת" -> printer; "מצלמה", "CAM" -> cam; "ארון" -> rack frame; a cloud / "אינטרנט" / a provider's name -> inet).
2. "edges": every line / arrow between two shapes, in the direction of the arrow head, with what is written on it. A line that branches to several shapes is several edges.
3. Writing that belongs to no shape and no line (a title, a remark): the title goes to "title", a remark becomes a "note" node.
4. Straighten: shapes drawn roughly in a row / a column get the same y / x.
${FLOW_SHAPES}
${FLOW_JSON}
"labels" stays empty. "notes": writing you could not read or a connection you are not sure about. The texts stay in the language they were written in; "title" and "notes" in ${lang}.`;
    }
    content = [{ type: "image", source: { type: "base64", media_type: mime, data } }, { type: "text", text: prompt }];
  }
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 12000, messages: [{ role: "user", content }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const cost = costOf(j);
  let o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
  if (!o) { const rp = await repairJson(key, (j.content || []).map((b) => b.text || "").join(""), "{title,kind,H,nodes:[{id,t,x,y,w,h,text,sub}],edges:[{a,b,text,line,arr}],labels:[{id,text}],notes:[]}"); o = rp.o; }
  if (!o) return ref.update({ status: "error", error: "unreadable", doneAt: Date.now(), ...cost });
  const flow = flowClean(o, known);
  if (!flow.kind) flow.kind = kind;
  return ref.update({ status: "done", flowJson: JSON.stringify(flow), doneAt: Date.now(), ...cost });
}

// A quote received from a supplier (PDF / photo / Word text, uploaded in parts under the request): are the prices reasonable?
// Claude reads the file, checks the market with web search, and answers {supplier, items[], totals, overall, summary, tips, missing}.
async function aiQuote(ref, d, key, org) {
  const mem = await loadPriceMem(org);
  const snap = await ref.collection("parts").get();
  const parts = snap.docs.map((x) => x.data()).filter((x) => x.by === d.by).sort((a, b) => (a.i || 0) - (b.i || 0));
  const data = parts.map((x) => String(x.b || "")).join("");
  const cleanup = () => Promise.all(snap.docs.map((x) => x.ref.delete())).catch(() => {});
  if (!data) { await cleanup(); return ref.update({ status: "error", error: "no_file", doneAt: Date.now() }); }
  const mime = String(d.mime || "");
  let file;
  if (mime === "application/pdf") file = { type: "document", source: { type: "base64", media_type: "application/pdf", data } };
  else if (/^image\/(jpeg|png|webp|gif)$/.test(mime)) file = { type: "image", source: { type: "base64", media_type: mime, data } };
  else file = { type: "text", text: "Quote text:\n" + Buffer.from(data, "base64").toString("utf8").slice(0, 60000) };
  const note = String(d.q || "").slice(0, 500);
  const prompt = `You help an IT & communications infrastructure manager in Israel decide whether a price quote (הצעת מחיר) he RECEIVED from a supplier is reasonable.
The quote is attached${note ? `. His note: "${note}"` : ""}.
1. Read every line item: name / model, quantity, unit price, line total. Note the currency and whether prices include VAT (Israel VAT is 18%).
2. Check the arithmetic: line totals, subtotal, VAT and grand total.
${mem ? `Prices your team's earlier searches found (ILS before VAT, "name | unit | price | source | date"); for the same product use them instead of searching:
${mem.slice(0, 20000)}
` : ""}3. Use web search to find current Israeli market prices (zap.co.il, KSP, Ivory, Bug, official importers, or typical labor rates for installation / service work) for the main items. Compare per unit, before VAT.
4. For each item give a reasonable price range per unit before VAT in ILS and a verdict: "ok" (within the range), "high" (clearly above), "low" (suspiciously below), "unclear" (cannot tell: vague description, custom work).
Write every text in ${LANGS[d.lang] || LANGS.he}. Be concrete and short.
Return only JSON in <json></json>:
{"supplier":"","date":"","currency":"ILS","vat":"included|excluded|unclear",
 "items":[{"name":"","qty":1,"unit":0,"total":0,"low":0,"high":0,"verdict":"ok","note":"","source":""}],
 "totals":{"items_sum":0,"stated_total":0,"math_ok":true,"note":""},
 "overall":"ok|high|mixed|low","summary":"2-3 sentences: is this a fair quote, and by roughly how much is it high or low overall",
 "tips":["what to ask the supplier / negotiate"],"missing":["things a good quote should state but this one doesn't: warranty, installation, delivery, validity…"]}
Numbers are plain numbers (no currency signs). source = the store / site the range is based on.`;
  try {
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({
        model: AI_MODEL,
        max_tokens: 6000,
        messages: [{ role: "user", content: [file, { type: "text", text: prompt }] }],
        tools: [{ type: "web_search_20250305", name: "web_search", max_uses: 6 }]
      })
    });
    const j = await r.json();
    await cleanup();
    if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 200), doneAt: Date.now() });
    const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
    let o = readJson(text), qcost = costOf(j);
    if ((!o || !Array.isArray(o.items)) && text.trim()) {
      const fx = await repairJson(key, text, '{"supplier","date","currency","vat","items":[{"name","qty","unit","total","low","high","verdict","note","source"}],"totals":{"items_sum","stated_total","math_ok","note"},"overall","summary","tips":[],"missing":[]}');
      o = fx.o;
      qcost = addCost(qcost, costOf(fx.j));
    }
    if (!o || !Array.isArray(o.items)) return ref.update({ status: "error", error: "not_read", doneAt: Date.now(), ...qcost });
    const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
    const num = (v) => { const x = parseFloat(String(v == null ? "" : v).replace(/[^\d.\-]/g, "")); return isFinite(x) ? x : 0; };
    const V = ["ok", "high", "low", "unclear"];
    const out = {
      supplier: c(o.supplier, 120), date: c(o.date, 40), currency: c(o.currency, 10) || "ILS", vat: c(o.vat, 20),
      items: o.items.slice(0, 80).map((x) => ({ name: c(x.name, 200), qty: num(x.qty) || 1, unit: num(x.unit), total: num(x.total), low: num(x.low), high: num(x.high),
        verdict: V.includes(x.verdict) ? x.verdict : "unclear", note: c(x.note, 300), source: c(x.source, 200) })).filter((x) => x.name),
      totals: { items_sum: num(o.totals && o.totals.items_sum), stated_total: num(o.totals && o.totals.stated_total), math_ok: !(o.totals && o.totals.math_ok === false), note: c(o.totals && o.totals.note, 300) },
      overall: ["ok", "high", "mixed", "low"].includes(o.overall) ? o.overall : "mixed",
      summary: c(o.summary, 800),
      tips: (Array.isArray(o.tips) ? o.tips : []).slice(0, 8).map((x) => c(x, 300)).filter(Boolean),
      missing: (Array.isArray(o.missing) ? o.missing : []).slice(0, 8).map((x) => c(x, 200)).filter(Boolean)
    };
    await savePriceMem(org, out.items.filter((x) => x.high > 0 && x.source).map((x) => ({ name: x.name, unit: "", price: Math.round((x.low + x.high) / 2), low: x.low, high: x.high, source: x.source, from: "check" })));
    return ref.update({ status: "done", quoteJson: JSON.stringify(out), doneAt: Date.now(), ...qcost });
  } catch (err) {
    await cleanup();
    return ref.update({ status: "error", error: "exception: " + String(err.message || err).slice(0, 200), doneAt: Date.now() });
  }
}

// A recipe by name ("מרק עוף") -> {n, s, m, i: [[ingredient, quantity, pantry]], st: [steps]} for the lists' shopping list.
async function aiRecipe(ref, d, key) {
  const prompt = `Give a good, standard home recipe for: "${String(d.text || "").slice(0, 200)}" (Israeli home cooking style when it fits).
Write everything in ${LANGS[d.lang] || LANGS.he}. Use metric quantities and the units people shop with (ק״ג, גרם, ליטר, יח׳, חבילה, קופסה, צרור, כפות, כוסות).
Return only JSON in <json></json>:
{"n":"recipe name","s":"servings, e.g. 6 מנות","m":"total time, e.g. שעה","i":[["ingredient","quantity",0]],"st":["step 1","step 2"]}
- i: every ingredient; the third value is 1 for basics usually at home (salt, pepper, oil, sugar, flour, water, common dry spices), else 0.
- st: 3-8 short clear steps.
If the text is not a dish or drink, return {"n":"","i":[],"st":[]}.`;
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 1800, messages: [{ role: "user", content: prompt }] })
  });
  const j = await r.json();
  if (!r.ok) return ref.update({ status: "error", error: "api_" + r.status, doneAt: Date.now() });
  const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
  const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
  let o = {};
  try { o = JSON.parse(m ? m[1] : "{}"); } catch (x) { o = {}; }
  const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const recipe = {
    n: c(o.n, 80), s: c(o.s, 40), m: c(o.m, 40),
    i: (Array.isArray(o.i) ? o.i : []).slice(0, 40).map((x) => Array.isArray(x) ? [c(x[0], 80), c(x[1], 40), x[2] ? 1 : 0] : [c(x, 80), "", 0]).filter((x) => x[0]),
    st: (Array.isArray(o.st) ? o.st : []).slice(0, 12).map((x) => c(x, 400)).filter(Boolean)
  };
  if (!recipe.n || !recipe.i.length) return ref.update({ status: "error", error: "not_found", doneAt: Date.now() });
  return ref.update({ status: "done", recipeJson: JSON.stringify(recipe), doneAt: Date.now() });
}

// A Google Maps link / shared text -> {name, address, lat, lng}: follows the short link, reads coordinates from the
// URLs and the page, else looks the name / address up (Google Places when the key is set, else OpenStreetMap).
async function mapLink(ref, d) {
  const text = String(d.text || "").slice(0, 1000);
  const C = (a, b) => { const la = +a, lo = +b; return isFinite(la) && isFinite(lo) && Math.abs(la) <= 90 && Math.abs(lo) <= 180 && (la || lo) ? [la, lo] : null; };
  const coords = (u) => {
    const s = decodeURIComponent(String(u || "")), D = "(-?\\d{1,2}\\.\\d{3,})(?:,|%2C)\\s*\\+?(-?\\d{1,3}\\.\\d{3,})";
    for (const p of ["!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)", "@" + D, "[?&](?:q|ll|query|destination|daddr|center|sll)=(?:loc:)?" + D, "geo:" + D]) {
      const m = s.match(new RegExp(p)); if (m) { const c = C(m[1], m[2]); if (c) return c; }
    }
    return null;
  };
  const urls = [];
  let u = (text.match(/https?:\/\/\S+/) || [])[0], page = "";
  for (let hop = 0; u && hop < 6; hop++) {
    urls.push(u);
    const cont = (u.match(/[?&]continue=([^&]+)/) || [])[1];
    if (cont) { u = decodeURIComponent(cont); continue; }
    try {
      const r = await fetch(u, { redirect: "manual", headers: { "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36", "Accept-Language": "he,en" } });
      const loc = r.headers.get("location");
      if (loc && r.status >= 300 && r.status < 400) { u = new URL(loc, u).toString(); continue; }
      page = (await r.text()).slice(0, 400000);
    } catch (x) { /* keep what we have */ }
    break;
  }
  let ll = null;
  for (const x of urls) { ll = coords(x); if (ll) break; }
  if (!ll && page) {
    const m = page.match(/APP_INITIALIZATION_STATE=\[\[\[[\d.]+,(-?\d+\.\d+),(-?\d+\.\d+)\]/);
    if (m) ll = C(m[2], m[1]);
    if (!ll) { const m2 = page.match(/(?:center|ll)=(-?\d{1,2}\.\d{4,})(?:%2C|,)(-?\d{1,3}\.\d{4,})/); if (m2) ll = C(m2[1], m2[2]); }
  }
  // the place's name / address: the shared text's lines (not "Shared location" and the like), ?q=, /place/<name>/
  const GENERIC = /^(shared location|dropped pin|my location|your location|location|google maps|מיקום משותף|מיקום ששותף|מיקום שיתוף|סיכה שהוצבה|סיכה|המיקום שלי|מיקום)$/i;
  const lines = text.split("\n").map((l) => l.replace(/https?:\/\/\S+/g, "").trim()).filter((l) => l && !GENERIC.test(l));
  let urlName = "";
  for (const x of urls) { const n = (x.match(/\/place\/([^/@?]+)/) || [])[1]; if (n) urlName = decodeURIComponent(n.replace(/\+/g, " ")).trim(); }
  if (coords(urlName) || GENERIC.test(urlName)) urlName = "";
  let ogName = "", ogAddr = "";
  const og = page.match(/<meta content="([^"]{2,200})" (?:property|itemprop)="(?:og:title|name)"/) || page.match(/<meta (?:property|itemprop)="(?:og:title|name)" content="([^"]{2,200})"/);
  if (og) { const parts = og[1].replace(/&amp;/g, "&").replace(/&#39;/g, "'").replace(/&quot;/g, '"').split(" · "); if (!GENERIC.test(parts[0]) && !/^google maps$/i.test(parts[0])) { ogName = parts[0]; ogAddr = parts.slice(1).join(", "); } }
  let words = lines.join(", ");
  for (const x of urls.slice().reverse()) {
    if (words) break;
    const q = (x.match(/[?&](?:q|query)=([^&]+)/) || [])[1] || (x.match(/\/place\/([^/@?]+)/) || [])[1];
    if (q && !coords(q)) words = decodeURIComponent(q.replace(/\+/g, " "));
  }
  if (!words && (urlName || ogName)) words = [urlName || ogName, ogAddr].filter(Boolean).join(", ");
  let name = lines[0] || urlName || ogName || "", address = lines.slice(1).join(", ") || (ogName && ogName === name ? ogAddr : "");
  const key = process.env.GOOGLE_MAPS_API_KEY;
  if ((!ll || !address) && words && key) {
    try {
      const body = { textQuery: words.slice(0, 200), languageCode: ["he", "en", "ru"].includes(d.lang) ? d.lang : "he", regionCode: "IL", maxResultCount: 1 };
      if (ll) body.locationBias = { circle: { center: { latitude: ll[0], longitude: ll[1] }, radius: 500 } };
      const r = await fetch("https://places.googleapis.com/v1/places:searchText", { method: "POST",
        headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key, "X-Goog-FieldMask": "places.displayName,places.formattedAddress,places.location" }, body: JSON.stringify(body) });
      const j = await r.json(), p = (j.places || [])[0];
      if (p) { if (!ll && p.location) ll = [p.location.latitude, p.location.longitude]; address = address || p.formattedAddress || ""; name = name || (p.displayName && p.displayName.text) || ""; }
    } catch (x) { /* next */ }
  }
  if (!ll && words) {
    try {
      const r = await fetch("https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=il&q=" + encodeURIComponent(words), { headers: { "User-Agent": "OnIT/1.0 (firebase function)" } });
      const j = await r.json();
      if (j[0]) { ll = [+j[0].lat, +j[0].lon]; address = address || String(j[0].display_name || "").split(",").slice(0, 3).join(","); }
    } catch (x) { /* none */ }
  }
  if (!ll) return ref.update({ status: "error", error: "not_found", doneAt: Date.now() });
  // a pin without a name: the nearest place (Google), and the street address
  if (!name && key) {
    try {
      const r = await fetch("https://places.googleapis.com/v1/places:searchNearby", { method: "POST",
        headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key, "X-Goog-FieldMask": "places.displayName,places.formattedAddress" },
        body: JSON.stringify({ maxResultCount: 1, rankPreference: "DISTANCE", languageCode: ["he", "en", "ru"].includes(d.lang) ? d.lang : "he",
          locationRestriction: { circle: { center: { latitude: ll[0], longitude: ll[1] }, radius: 40 } } }) });
      const j = await r.json(), p = (j.places || [])[0];
      if (p) { name = (p.displayName && p.displayName.text) || ""; address = address || p.formattedAddress || ""; }
    } catch (x) { /* keep */ }
  }
  if (!address) {
    try {
      const r = await fetch(`https://nominatim.openstreetmap.org/reverse?format=json&zoom=18&accept-language=${d.lang || "he"}&lat=${ll[0]}&lon=${ll[1]}`, { headers: { "User-Agent": "OnIT/1.0 (firebase function)" } });
      const j = await r.json(), a = j.address || {};
      address = [a.road ? a.road + (a.house_number ? " " + a.house_number : "") : "", a.city || a.town || a.village || ""].filter(Boolean).join(", ");
      if (!name && j.name) name = j.name;
    } catch (x) { /* none */ }
  }
  return ref.update({ status: "done", place: { name: name.slice(0, 120), address: address.slice(0, 200), lat: ll[0], lng: ll[1] }, doneAt: Date.now() });
}

// Driving time to a meeting: Google Routes (live traffic), else OSRM (route, no traffic).
// ---------------------------------------------------------------- the day's route (technician)
// The app writes aiReq {kind:"route", lat, lng (start), now: start time ms, cands: JSON [{lat,lng,fix (ms, 0 = any time),dur (min)}]}.
// Order: OSRM's free table (no traffic) + a search that keeps fixed-time stops on time; then ONE Google route with traffic
// for the chosen order gives the real leg times. Answer: {order:[stop indexes], legs:[sec], meters:[m], mx: table (sec, start = 0), source}.
async function routePlan(ref, d, org) {
  const fail = (error) => ref.update({ status: "error", error, doneAt: Date.now() });
  let stops = [];
  try { stops = JSON.parse(String(d.cands || "[]")); } catch (x) { return fail("bad_stops"); }
  stops = (Array.isArray(stops) ? stops : []).slice(0, 23).map((x) => ({ lat: Number(x.lat), lng: Number(x.lng), fix: Number(x.fix) || 0, dur: Math.max(0, Number(x.dur) || 0) }));
  const lat = Number(d.lat), lng = Number(d.lng), t0 = Number(d.now) || Date.now();
  if (!isFinite(lat) || !isFinite(lng) || !stops.length || stops.some((x) => !isFinite(x.lat) || !isFinite(x.lng))) return fail("bad_location");
  const pts = [{ lat, lng }].concat(stops), N = pts.length;
  // 1. the driving-time table
  let mx = null, source = "osrm";
  try {
    const r = await fetch(`https://router.project-osrm.org/table/v1/driving/${pts.map((p) => p.lng + "," + p.lat).join(";")}?annotations=duration`, { headers: { "User-Agent": "OnIT/1.0 (firebase function)" } });
    const j = await r.json();
    if (r.ok && Array.isArray(j.durations)) mx = j.durations.map((row) => row.map((v) => v == null ? null : Math.round(v * 1.2)));   // no traffic: +20%
  } catch (x) { /* fallback below */ }
  const crow = (a, b) => { const R = 6371000, r1 = a.lat * Math.PI / 180, r2 = b.lat * Math.PI / 180, dl = (b.lng - a.lng) * Math.PI / 180;
    const m = 2 * R * Math.asin(Math.sqrt(Math.sin((r2 - r1) / 2) ** 2 + Math.cos(r1) * Math.cos(r2) * Math.sin(dl / 2) ** 2)); return Math.round(m * 1.35 / (45000 / 3600)) + 120; };
  if (!mx) { source = "estimate"; mx = pts.map((a) => pts.map((b) => crow(a, b))); }
  for (let i = 0; i < N; i++) for (let k = 0; k < N; k++) if (mx[i][k] == null) mx[i][k] = i === k ? 0 : crow(pts[i], pts[k]);
  // 2. the order: drive time + 20x the minutes late at fixed-time stops (waiting for a fixed time is allowed)
  const cost = (ord) => {
    let t = t0, prev = 0, c = 0;
    for (const i of ord) {
      const s = stops[i - 1], dr = mx[prev][i];
      t += dr * 1000; c += dr;
      if (s.fix) { if (t > s.fix) c += 20 * (t - s.fix) / 1000; else t = s.fix; }
      t += s.dur * 60000; prev = i;
    }
    return c;
  };
  const ids = stops.map((_, i) => i + 1);
  let best = ids.slice().sort((a, b) => (stops[a - 1].fix || Infinity) - (stops[b - 1].fix || Infinity)), bc = cost(best);
  if (ids.length <= 8) {
    const perm = (arr, k) => { if (k === arr.length) { const c = cost(arr); if (c < bc) { bc = c; best = arr.slice(); } return; }
      for (let i = k; i < arr.length; i++) { [arr[k], arr[i]] = [arr[i], arr[k]]; perm(arr, k + 1); [arr[k], arr[i]] = [arr[i], arr[k]]; } };
    perm(ids.slice(), 0);
  } else {
    // nearest neighbour start, then moves of one stop and 2-opt reversals until nothing improves
    const nn = [], left = new Set(ids); let cur = 0;
    while (left.size) { let b = null; for (const i of left) if (b == null || mx[cur][i] < mx[cur][b]) b = i; nn.push(b); left.delete(b); cur = b; }
    if (cost(nn) < bc) { best = nn; bc = cost(nn); }
    for (let improved = true, loops = 0; improved && loops < 200; loops++) {
      improved = false;
      for (let i = 0; i < best.length; i++) for (let k = 0; k < best.length; k++) {
        if (i === k) continue;
        const a = best.slice(), [x] = a.splice(i, 1); a.splice(k, 0, x);
        const c = cost(a); if (c < bc - 0.5) { best = a; bc = c; improved = true; }
      }
      for (let i = 0; i < best.length - 1; i++) for (let k = i + 1; k < best.length; k++) {
        const a = best.slice(0, i).concat(best.slice(i, k + 1).reverse(), best.slice(k + 1));
        const c = cost(a); if (c < bc - 0.5) { best = a; bc = c; improved = true; }
      }
    }
  }
  // 3. the legs of the chosen order, with traffic (Google), else from the table
  let legs = [], meters = [];
  let prev = 0;
  for (const i of best) { legs.push(mx[prev][i]); meters.push(0); prev = i; }
  const key = process.env.GOOGLE_MAPS_API_KEY;
  if (key) {
    const day = ilDay(), cnt = db.doc(`orgs/${org}/meta/gp_${day}`);
    const ok = await db.runTransaction(async (t) => {
      const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
      if (n >= PLACES_DAILY_LIMIT) return false;
      t.set(cnt, { n: n + 1, day }, { merge: true });
      return true;
    });
    if (ok) try {
      const W = (p) => ({ location: { latLng: { latitude: p.lat, longitude: p.lng } } });
      const body = { origin: W(pts[0]), destination: W(pts[best[best.length - 1]]), intermediates: best.slice(0, -1).map((i) => W(pts[i])),
        travelMode: "DRIVE", routingPreference: "TRAFFIC_AWARE" };
      if (t0 > Date.now() + 60000) body.departureTime = new Date(t0).toISOString();
      const r = await fetch("https://routes.googleapis.com/directions/v2:computeRoutes", { method: "POST",
        headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key, "X-Goog-FieldMask": "routes.legs.duration,routes.legs.distanceMeters" }, body: JSON.stringify(body) });
      const j = await r.json(), L = r.ok && j.routes && j.routes[0] && j.routes[0].legs;
      if (L && L.length === best.length) { legs = L.map((x) => parseInt(x.duration, 10) || 0); meters = L.map((x) => x.distanceMeters || 0); source = "google"; }
    } catch (x) { /* keep the table */ }
  }
  return ref.update({ status: "done", order: best.map((i) => i - 1), legs, meters, mx: JSON.stringify(mx), source, doneAt: Date.now() });
}

async function eta(ref, d, org) {
  const fail = (error) => ref.update({ status: "error", error, doneAt: Date.now() });
  const day = ilDay(), cnt = db.doc(`orgs/${org}/meta/gp_${day}`);
  const ok = await db.runTransaction(async (t) => {
    const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
    if (n >= PLACES_DAILY_LIMIT) return false;
    t.set(cnt, { n: n + 1, day }, { merge: true });
    return true;
  });
  if (!ok) return fail("daily_limit");
  const lat = Number(d.lat), lng = Number(d.lng);
  let tlat = Number(d.tlat), tlng = Number(d.tlng);
  if (!isFinite(lat) || !isFinite(lng)) return fail("bad_location");
  if ((!isFinite(tlat) || !isFinite(tlng) || (!tlat && !tlng)) && typeof d.text === "string" && d.text.trim()) {
    try {
      const r = await fetch(`https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=il&q=${encodeURIComponent(d.text.trim().slice(0, 200))}`, { headers: { "User-Agent": "OnIT/1.0 (firebase function)" } });
      const j = await r.json();
      if (j[0]) { tlat = Number(j[0].lat); tlng = Number(j[0].lon); }
    } catch (x) { /* none */ }
  }
  if (!isFinite(tlat) || !isFinite(tlng) || (!tlat && !tlng)) return fail("no_target");
  const key = process.env.GOOGLE_MAPS_API_KEY;
  let gerr = "";
  if (key) {
    try {
      const r = await fetch("https://routes.googleapis.com/directions/v2:computeRoutes", { method: "POST",
        headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key, "X-Goog-FieldMask": "routes.duration,routes.distanceMeters" },
        body: JSON.stringify({ origin: { location: { latLng: { latitude: lat, longitude: lng } } }, destination: { location: { latLng: { latitude: tlat, longitude: tlng } } },
          travelMode: "DRIVE", routingPreference: "TRAFFIC_AWARE" }) });
      const j = await r.json(), rt = (j.routes || [])[0];
      if (r.ok && rt && rt.duration) return ref.update({ status: "done", sec: parseInt(rt.duration, 10) || 0, m: rt.distanceMeters || 0, source: "google", doneAt: Date.now() });
      gerr = "google_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 160);
    } catch (x) { gerr = "google: " + String(x.message || x).slice(0, 160); }
  }
  try {
    const r = await fetch(`https://router.project-osrm.org/route/v1/driving/${lng},${lat};${tlng},${tlat}?overview=false`, { headers: { "User-Agent": "OnIT/1.0 (firebase function)" } });
    const j = await r.json(), rt = (j.routes || [])[0];
    if (rt) return ref.update({ status: "done", sec: Math.round(rt.duration * 1.15), m: Math.round(rt.distance), source: "osrm", gerr, doneAt: Date.now() });
  } catch (x) { /* none */ }
  return fail(gerr || "no_route");
}

// ---------------------------------------------------------------- read aloud: natural Hebrew voice (Google Cloud Text-to-Speech, Chirp 3 HD)
// In this Firebase project (no key). The app sends up to ~1000 characters at a time and plays the MP3; it caches the audio.
const TTS_DAILY_LIMIT = 3000;
async function aiTts(ref, d, org) {
  const fail = (error) => ref.update({ status: "error", error, doneAt: Date.now() });
  const text = String(d.text || "").trim().slice(0, 1000);
  if (!text) return fail("empty");
  const day = ilDay();
  const cnt = db.doc(`orgs/${org}/meta/tts_${day}`);
  const ok = await db.runTransaction(async (t) => {
    const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
    if (n >= TTS_DAILY_LIMIT) return false;
    t.set(cnt, { n: n + 1, day }, { merge: true });
    return true;
  });
  if (!ok) return fail("daily_limit");
  const voice = /^[A-Za-z]{3,20}$/.test(String(d.type || "")) ? String(d.type) : "Kore";
  const rate = Math.min(1.4, Math.max(0.7, Number(d.q) || 1));
  // 1st choice: Gemini TTS – it reads Hebrew numbers, sums and names right (checked against Chirp 3 HD); MP3 for the phone.
  try {
    const { token: gt, project: gp } = await gcpToken();
    const pace = rate >= 1.25 ? " Speak quickly." : rate > 1.05 ? " Speak a little faster than usual." : rate < 0.9 ? " Speak slowly." : "";
    for (const model of ["gemini-2.5-flash-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"]) {
      const g = await fetch(`https://aiplatform.googleapis.com/v1/projects/${gp}/locations/global/publishers/google/models/${model}:generateContent`, {
        method: "POST", headers: { authorization: "Bearer " + gt, "content-type": "application/json" },
        body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: "Read aloud in Hebrew, clearly and naturally, exactly this text – do not add, drop or change any word." + pace + "\n\n" + text }] }],
          generationConfig: { responseModalities: ["AUDIO"], speechConfig: { languageCode: "he-IL", voiceConfig: { prebuiltVoiceConfig: { voiceName: voice } } } } }) });
      const j = await g.json().catch(() => ({}));
      if (!g.ok) continue;
      const part = ((((j.candidates || [])[0] || {}).content || {}).parts || []).find((x) => x.inlineData);
      if (!part) continue;
      const pcm = Buffer.from(part.inlineData.data, "base64");
      if (pcm.length < 2000) continue;
      const mp3 = await new Promise((ok, no) => {   // 16-bit 24 kHz mono -> MP3
        const f = require("child_process").spawn(require("ffmpeg-static"), ["-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "pipe:0", "-c:a", "libmp3lame", "-b:a", "48k", "-f", "mp3", "pipe:1"]);
        const out = [];
        f.stdout.on("data", (x) => out.push(x));
        f.on("error", no);
        f.on("close", (c) => c === 0 ? ok(Buffer.concat(out)) : no(new Error("ffmpeg " + c)));
        f.stdin.end(pcm);
      });
      costAdd(org, "tts", (pcm.length / 48000) * 25 * 10 / 1e6 + text.length / 3 * 0.5 / 1e6);
      return ref.update({ status: "done", audio: mp3.toString("base64"), engine: model, doneAt: Date.now() });
    }
  } catch (x) { console.error("gemini tts", x.message); }
  // else: Chirp 3 HD
  const { GoogleAuth } = require("google-auth-library");
  const auth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/cloud-platform"] });
  const token = (await (await auth.getClient()).getAccessToken()).token;
  const project = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT || "bekis-e82cd";
  const r = await fetch("https://texttospeech.googleapis.com/v1/text:synthesize", {
    method: "POST",
    headers: { "Authorization": "Bearer " + token, "Content-Type": "application/json", "x-goog-user-project": project },
    body: JSON.stringify({
      input: { text },
      voice: { languageCode: "he-IL", name: "he-IL-Chirp3-HD-" + voice },
      audioConfig: { audioEncoding: "MP3", speakingRate: rate },
    }),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || !j.audioContent) return fail("tts: " + String((j.error && j.error.message) || r.status).slice(0, 200));
  costAdd(org, "tts", text.length * 0.00003);   // Chirp 3 HD list price (the first million characters a month are free)
  return ref.update({ status: "done", audio: j.audioContent, doneAt: Date.now() });
}

// ---------------------------------------------------------------- voice check (developer tool): which engine says Hebrew numbers right
async function ttsSynth(engine, text, token, project) {
  if (engine === "chirp") {
    const r = await fetch("https://texttospeech.googleapis.com/v1/text:synthesize", { method: "POST",
      headers: { "Authorization": "Bearer " + token, "Content-Type": "application/json", "x-goog-user-project": project },
      body: JSON.stringify({ input: { text }, voice: { languageCode: "he-IL", name: "he-IL-Chirp3-HD-Kore" }, audioConfig: { audioEncoding: "MP3" } }) });
    const j = await r.json().catch(() => ({}));
    return j.audioContent ? { mime: "audio/mpeg", data: j.audioContent } : { err: JSON.stringify(j).slice(0, 200) };
  }
  for (const model of ["gemini-2.5-flash-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"]) {
    const g = await fetch(`https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`, {
      method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
      body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: "Read aloud in Hebrew, clearly and naturally: " + text }] }],
        generationConfig: { responseModalities: ["AUDIO"], speechConfig: { languageCode: "he-IL", voiceConfig: { prebuiltVoiceConfig: { voiceName: "Kore" } } } } }) });
    const j = await g.json().catch(() => ({}));
    if (!g.ok) continue;
    const part = ((((j.candidates || [])[0] || {}).content || {}).parts || []).find((x) => x.inlineData);
    if (!part) continue;
    const pcm = Buffer.from(part.inlineData.data, "base64"), h = Buffer.alloc(44);
    h.write("RIFF", 0); h.writeUInt32LE(36 + pcm.length, 4); h.write("WAVE", 8); h.write("fmt ", 12); h.writeUInt32LE(16, 16); h.writeUInt16LE(1, 20);
    h.writeUInt16LE(1, 22); h.writeUInt32LE(24000, 24); h.writeUInt32LE(48000, 28); h.writeUInt16LE(2, 32); h.writeUInt16LE(16, 34); h.write("data", 36); h.writeUInt32LE(pcm.length, 40);
    return { mime: "audio/wav", data: Buffer.concat([h, pcm]).toString("base64"), model };
  }
  return { err: "gemini tts failed" };
}
async function ttsEval(ref, d) {
  const { token, project } = await gcpToken();
  const pairs = JSON.parse(String(d.items || "[]"));
  const out = [];
  for (const [raw, norm] of pairs) {
    for (const [engine, text, label] of [["chirp", raw, "chirp-raw"], ["chirp", norm, "chirp-words"], ["gemini", raw, "gemini-raw"], ["gemini", norm, "gemini-words"]]) {
      const a = await ttsSynth(engine, text, token, project);
      if (a.err) { out.push({ label, text, heard: "ERR " + a.err }); continue; }
      let heard = "";
      for (const model of GEMINI_MODELS) {
        const r = await fetch(`https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`, {
          method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
          body: JSON.stringify({ contents: [{ role: "user", parts: [{ inlineData: { mimeType: a.mime, data: a.data } },
            { text: "Transcribe this Hebrew speech exactly as it is pronounced, word by word, in Hebrew letters. Write every number as the words that were actually said (never digits). Mark mispronounced or unclear words with [?]. Output only the transcription." }] }] }) });
        const j = await r.json().catch(() => ({}));
        if (r.ok) { heard = ((((j.candidates || [])[0] || {}).content || {}).parts || []).map((x) => x.text || "").join("").trim(); break; }
      }
      out.push({ label, text, heard, model: a.model || "" });
    }
  }
  return ref.update({ status: "done", evalJson: JSON.stringify(out), doneAt: Date.now() });
}

// ---------------------------------------------------------------- bot health check (the app's "🩺 מצב הבוטים")
// The organisation's WhatsApp Cloud API bots: on/off, the Meta token works, the number, quality, last message in. Managers may switch on/off.
async function botHealth(ref, d, org) {
  const m = await db.doc(`orgs/${org}/members/${d.by}`).get();
  const o = await db.doc(`orgs/${org}`).get();
  const boss = (m.exists && m.get("role") === "admin") || (o.exists && o.get("owner") === d.by);
  if (!boss) return ref.update({ status: "error", error: "only managers", doneAt: Date.now() });
  const qs = await db.collection("waBot").where("org", "==", org).get();
  if (d.kind === "bottoggle") {
    const pid = String(d.q || "").replace(/\D/g, "");
    const doc = qs.docs.find((x) => x.id === pid);
    if (!doc) return ref.update({ status: "error", error: "no bot", doneAt: Date.now() });
    // 🔒 switched off by the platform (the customer did not pay / left): only the platform switches it back on
    const locked = doc.get("on") === false && doc.get("offBy") === "platform" && d.by !== await platformOwner().catch(() => "");
    if (!locked) await doc.ref.set({ on: d.type === "on", at: Date.now(), offBy: admin.firestore.FieldValue.delete() }, { merge: true });
  }
  const out = [];
  for (const doc of (d.kind === "bottoggle" ? await db.collection("waBot").where("org", "==", org).get() : qs).docs) {
    const c = doc.data();
    const row = { pid: doc.id, name: c.name || "", on: c.on !== false, lastIn: c.lastIn || 0, phone: "", quality: "", tokenOk: false, err: "", locked: c.on === false && c.offBy === "platform" };
    try {
      const r = await fetch(`${WA_API}/${doc.id}?fields=display_phone_number,verified_name,quality_rating`, { headers: { Authorization: `Bearer ${c.token}` } });
      const j = await r.json().catch(() => ({}));
      if (r.ok) { row.tokenOk = true; row.phone = j.display_phone_number || ""; row.quality = j.quality_rating || ""; row.name = row.name || j.verified_name || ""; }
      else row.err = String((j.error || {}).message || r.status).slice(0, 160);
    } catch (x) { row.err = String(x.message).slice(0, 160); }
    out.push(row);
  }
  return ref.update({ status: "done", healthJson: JSON.stringify(out), doneAt: Date.now() });
}

exports.aiSupplierSearch = onDocumentCreated({ document: "orgs/{org}/aiReq/{id}", timeoutSeconds: 540, memory: "1GiB" }, (e) => {
  const kind = String((e.data.data() || {}).kind || "search");
  countReq(e.params.org, kind);
  return costCtx.run({ org: e.params.org, kind }, () => aiRequest(e));
});
// The counters page: how many requests of each type the app sent, per day (costs/{day}.r.{kind}, .o.{org}.r).
function countReq(org, kind) {
  const inc = admin.firestore.FieldValue.increment;
  const day = new Date(Date.now() + 2 * 3600000).toISOString().slice(0, 10);
  const o = String(org || "_other").replace(/[.\/]/g, "_"), k = String(kind || "other").replace(/[.\/]/g, "_");
  return db.doc(`costs/${day}`).set({ day, rn: inc(1), r: { [k]: inc(1) }, o: { [o]: { r: inc(1) } } }, { merge: true }).catch(() => { });
}
async function aiRequest(e) {
  const ref = e.data.ref, d = e.data.data() || {}, org = e.params.org;
  if (d.kind === "ttseval" && d.by === "tts-check") return ttsEval(ref, d);
  const limit = await aiLimitOf(org);
  if (!(limit > 0)) return ref.update({ status: "error", error: "daily_limit", why: "not_enabled", doneAt: Date.now() });   // 🔒 not a known customer
  for (const k of planKeysOf(d.kind)) if (await planOff(org, k)) return ref.update({ status: "error", error: "not_in_plan", why: k, doneAt: Date.now() });   // 🧾 the module is closed in the plan
  if (d.kind === "places") return googlePlaces(ref, d, org);
  if (d.kind === "maplink") return mapLink(ref, d);
  if (d.kind === "eta") return eta(ref, d, org);
  if (d.kind === "route") return routePlan(ref, d, org);
  if (d.kind === "tts") return aiTts(ref, d, org);
  if (d.kind === "bothealth" || d.kind === "bottoggle") return botHealth(ref, d, org);
  const fail = (error) => ref.update({ status: "error", error, doneAt: Date.now() });
  const key = process.env.ANTHROPIC_API_KEY;
  if (!key) return fail("not_configured");
  // daily limit per organisation
  const day = ilDay();
  const cnt = db.doc(`orgs/${org}/meta/ai_${day}`);
  const ok = await db.runTransaction(async (t) => {
    const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
    if (n >= limit) return false;
    t.set(cnt, { n: n + 1, day }, { merge: true });
    return true;
  });
  if (!ok) return fail("daily_limit");
  if (d.kind === "meeting") {
    try { return await aiMeeting(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "remind") {
    try { return await aiRemind(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "transcribe") {
    try { return await aiTranscribe(ref, d); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "meetsum") {
    try { return await aiMeetSum(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "translate") {
    try { return await aiTranslate(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "projplan") {
    try { return await aiProjPlan(ref, d, key, org); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "voicecmd") {
    try { return await aiVoiceCmd(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "commit") {
    try { return await aiCommit(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "sketch") {
    try { return await aiSketch(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "flowscan") {
    try { return await aiFlowScan(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "wallscan") {
    try { return await aiWallScan(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "quote") {
    try { return await aiQuote(ref, d, key, org); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "recipe") {
    try { return await aiRecipe(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "tplpick") {
    try { return await aiTplPick(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "newreq") {   // the phone's WhatsApp log: is this client message a new request? (text = ticket, items = message)
    const v = await waIsNewRequest({ title: String(d.text || "").split("\n")[0], description: String(d.text || "") }, String(d.items || ""));
    return ref.update({ status: "done", sumJson: JSON.stringify({ isNew: !!v.isNew, title: v.title || "" }), doneAt: Date.now() });
  }
  if (d.kind === "outsum") {
    try { return await aiOutSum(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "notesum") {
    try { return await aiNoteSum(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "ticket") {
    try { return await aiTicket(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  if (d.kind === "findsetting") {
    try { return await aiFindSetting(ref, d, key); } catch (err) { return fail("exception: " + String(err.message || err).slice(0, 200)); }
  }
  try {
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({
        model: AI_MODEL,
        max_tokens: 2500,
        messages: [{ role: "user", content: d.kind === "venue" ? venuePrompt(d) : aiPrompt(d) }],
        tools: [{ type: "web_search_20250305", name: "web_search", max_uses: d.kind === "venue" ? 3 : 4 }]   // no user_location: the web search does not accept country IL; the prompt says "in Israel"
      })
    });
    const j = await r.json();
    if (!r.ok) return fail("api_" + r.status + ": " + String((j.error && j.error.message) || "").slice(0, 200));
    const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
    const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\[[\s\S]*\])/);
    let list = [];
    try { list = JSON.parse(m ? m[1] : "[]"); } catch (x) { list = []; }
    const clean = (s, n) => String(s || "").trim().slice(0, n);
    if (d.kind === "venue") {
      const picks = (Array.isArray(list) ? list : []).slice(0, 3).map((x) => ({ name: clean(x.name, 120), why: clean(x.why, 300) })).filter((x) => x.name);
      return ref.update({ status: "done", picks, doneAt: Date.now() });
    }
    const results = (Array.isArray(list) ? list : []).slice(0, 6).map((x) => ({
      name: clean(x.name, 120), phone: clean(x.phone, 40), area: clean(x.area, 80),
      website: clean(x.website, 300), why: clean(x.why, 300), source: clean(x.source, 300)
    })).filter((x) => x.name);
    await ref.update({ status: "done", results, doneAt: Date.now(), searches: (j.usage && j.usage.server_tool_use && j.usage.server_tool_use.web_search_requests) || 0 });
  } catch (err) {
    await fail("exception: " + String(err.message || err).slice(0, 200));
  }
}

// ---------------------------------------------------------------- Affiliates (partners who sell On IT)
// affiliates/{uid} = {name, phone, email, status: pending|approved, code}; salesLeads/{id} = {ref, name, phone, biz, note, src, status};
// ideas/{id} = {text, by, byName, votes[], status}. The platform manager = owner of orgs/beki.
async function platformOwner() {
  const o = await db.doc("orgs/beki").get();
  return o.exists ? o.get("owner") || "" : "";
}

// ⛔ / 🧪 / 🤖 The platform manager controls each customer organisation from the management page: stop it (did not pay /
// left the pilot - its users can do nothing, the server does nothing for it) or let it work again, the pilot mark, and its
// WhatsApp bot(s) on / off. Every change is kept in orgs/{org}/platformLog.
exports.platformOrg = onCall({ maxInstances: 3 }, async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  const d = req.data || {}, org = String(d.org || "");
  const ref = db.doc(`orgs/${org}`), o = await ref.get();
  if (!org || !o.exists) throw new HttpsError("not-found", "org");
  const upd = {}, log = { at: Date.now(), by: req.auth.uid };
  if (typeof d.suspended === "boolean") {
    if (org === "beki" && d.suspended) throw new HttpsError("failed-precondition", "platform-org");
    Object.assign(upd, { suspended: d.suspended, suspendNote: String(d.note || "").slice(0, 300), suspendAt: Date.now(), suspendBy: req.auth.uid });
    log.suspended = d.suspended; log.note = upd.suspendNote;
    orgOffCache.delete(org);
  }
  if (typeof d.pilot === "boolean") { upd.pilot = d.pilot; if (d.pilot && !o.get("aiDailyLimit")) upd.aiDailyLimit = 200; log.pilot = d.pilot; }
  // 🧾 the customer's plan: which modules the whole organisation may use (its owner too) and its daily limits
  if (d.allowed && typeof d.allowed === "object") {
    if (org === "beki") throw new HttpsError("failed-precondition", "platform-org");
    upd.allowed = planMods(d.allowed); log.allowed = upd.allowed;
    planCache.delete(org);
  }
  for (const [k, max] of [["aiDailyLimit", 5000], ["botDailyLimit", 10000]]) if (d[k] !== undefined) {
    const v = Math.round(Number(d[k]) || 0);
    upd[k] = v > 0 ? Math.min(max, v) : admin.firestore.FieldValue.delete(); log[k] = v > 0 ? upd[k] : 0;
  }
  if (Object.keys(upd).length) await ref.update(upd);
  if (typeof d.bot === "boolean") {
    const bots = await db.collection("waBot").where("org", "==", org).get();
    // 🔒 a bot the platform switched off stays off: the customer's managers cannot switch it back on (botHealth)
    for (const b of bots.docs) await b.ref.update({ on: d.bot, offBy: d.bot ? admin.firestore.FieldValue.delete() : "platform" });
    log.bot = d.bot; log.bots = bots.size;
  }
  await ref.collection("platformLog").add(log);
  return { ok: true };
});

exports.affiliateJoin = onDocumentCreated("affiliates/{u}", async (ev) => {
  const d = ev.data.data() || {}, own = await platformOwner();
  if (own) await send([own], "🤝 שותף חדש מבקש להצטרף", `${d.name || ""} ${d.phone || ""}`.trim(), { kind: "sales" });
});

exports.salesLead = onDocumentCreated("salesLeads/{id}", async (ev) => {
  const ref = ev.data.ref, d = ev.data.data() || {};
  // The public form is open to anyone: drop spam (links in the fields, the same phone again within a day, a flood).
  if (d.src === "link") {
    const txt = [d.name, d.biz, d.note].join(" ");
    if (/https?:\/\/|www\.|<a\s/i.test(txt)) return ref.delete();
    const since = Date.now() - 24 * 3600 * 1000, ph = String(d.phone || "").replace(/\D/g, "");
    const recent = await db.collection("salesLeads").where("at", ">", since).get();
    const others = recent.docs.filter((x) => x.id !== ref.id);
    if (ph && others.some((x) => String(x.get("phone") || "").replace(/\D/g, "") === ph)) return ref.delete();
    if (others.filter((x) => x.get("src") === "link" && x.get("at") > Date.now() - 3600 * 1000).length >= 20) return ref.delete();
  }
  let aff = d.affUid || "", affName = d.affName || "";
  const code = String(d.ref || "").trim().toUpperCase();
  if (!aff && code) {
    const q = await db.collection("affiliates").where("code", "==", code).where("status", "==", "approved").limit(1).get();
    if (!q.empty) { aff = q.docs[0].id; affName = q.docs[0].get("name") || ""; }
  }
  await ref.update({ affUid: aff, affName, status: d.status || "new", created: admin.firestore.FieldValue.serverTimestamp() });
  const own = await platformOwner();
  const body = `${d.name || ""}${d.biz ? " · " + d.biz : ""}${d.phone ? " · " + d.phone : ""}${affName ? " – דרך " + affName : ""}`;
  const to = [own, aff].filter((u, i, a) => u && a.indexOf(u) === i && u !== d.by);
  if (to.length) await send(to, "🎯 ליד חדש ל-On IT", body.slice(0, 180), { kind: "sales" });
});

exports.salesIdea = onDocumentCreated("ideas/{id}", async (ev) => {
  const d = ev.data.data() || {}, own = await platformOwner();
  if (own && own !== d.by) await send([own], "💡 הצעה לשיפור מ" + (d.byName || "שותף"), String(d.text || "").slice(0, 180), { kind: "sales" });
});

// The public lead page (j.html) sends its form here; App Check (reCAPTCHA Enterprise) proves it came from the real page.
exports.submitLead = onCall({ enforceAppCheck: true }, async (req) => {
  const d = req.data || {};
  const str = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
  const lead = { ref: str(d.ref, 20).toUpperCase().replace(/[^A-Z0-9]/g, ""), name: str(d.name, 90), phone: str(d.phone, 30), email: str(d.email, 110),
    biz: str(d.biz, 140), note: str(d.note, 1400), at: Date.now(), src: "link" };
  if (!lead.name || lead.phone.replace(/\D/g, "").length < 9) throw new HttpsError("invalid-argument", "name_phone");
  await db.collection("salesLeads").add(lead);
  return { ok: true };
});

// The costs report's history: AI requests saved before live counting started (they carry costUsd) -> costs/{day}.h
// (kept apart from the live counters, so running it again never counts twice). Platform manager only.
exports.costBackfill = onCall({ timeoutSeconds: 300, memory: "512MiB" }, async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  const q = await db.collectionGroup("aiReq").select("at", "costUsd", "kind").get();
  const days = {};
  let n = 0;
  q.forEach((x) => {
    const usd = Number(x.get("costUsd")) || 0, at = Number(x.get("at")) || 0;
    if (!usd || !at) return;
    const org = x.ref.parent.parent ? x.ref.parent.parent.id : "_other", kind = String(x.get("kind") || "search").replace(/[.\/]/g, "_");
    const day = new Date(at + 2 * 3600000).toISOString().slice(0, 10);
    const d = days[day] || (days[day] = { usd: 0, n: 0, o: {}, k: {} });
    d.usd += usd; d.n++; n++;
    const o = d.o[org] || (d.o[org] = { usd: 0, n: 0, k: {} });
    o.usd += usd; o.n++; o.k[kind] = (o.k[kind] || 0) + usd;
    d.k[kind] = (d.k[kind] || 0) + usd;
  });
  const b = db.batch();
  for (const [day, h] of Object.entries(days)) b.set(db.doc(`costs/${day}`), { day, h }, { merge: true });
  await b.commit();
  return { days: Object.keys(days).length, requests: n };
});

// ---- The Google Cloud bill (Firebase, Maps, servers, storage) for the counters page: read from the billing export in
// BigQuery (dataset "billing" in this project; Billing -> Billing export -> BigQuery). Every night, and on request.
// Result: costs/_billing = {at, cur, month: {service: amount}, prev: {...}, total, prevTotal} or {err}.
async function billingRead() {
  const { GoogleAuth } = require("google-auth-library");
  const cl = await new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/bigquery"] }).getClient();
  const P = process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT || admin.app().options.projectId;
  const base = `https://bigquery.googleapis.com/bigquery/v2/projects/${P}`;
  let tables;
  try { tables = (await cl.request({ url: `${base}/datasets/billing/tables` })).data.tables || []; }
  catch (e) { return db.doc("costs/_billing").set({ at: Date.now(), err: "no_dataset" }); }
  const t = tables.map((x) => x.tableReference.tableId).find((x) => x.startsWith("gcp_billing_export_v1_"));
  if (!t) return db.doc("costs/_billing").set({ at: Date.now(), err: "no_data_yet" });
  const q = `SELECT invoice.month AS m, service.description AS s, currency AS c,
      SUM(cost) + SUM(IFNULL((SELECT SUM(x.amount) FROM UNNEST(credits) x), 0)) AS v
    FROM \`${P}.billing.${t}\`
    WHERE invoice.month >= FORMAT_DATE('%Y%m', DATE_SUB(CURRENT_DATE('Asia/Jerusalem'), INTERVAL 1 MONTH))
    GROUP BY m, s, c`;
  const r = (await cl.request({ url: `${base}/queries`, method: "POST", data: { query: q, useLegacySql: false, timeoutMs: 60000 } })).data;
  const cur = new Date(Date.now() + 2 * 3600000).toISOString().slice(0, 7).replace("-", "");
  const out = { at: Date.now(), cur: "", month: {}, prev: {}, total: 0, prevTotal: 0 };
  for (const row of r.rows || []) {
    const [m, s, c, v] = row.f.map((x) => x.v);
    const amt = Math.round(Number(v) * 100) / 100, key = String(s || "other").replace(/[.\/]/g, "_");
    out.cur = c;
    if (m === cur) { out.month[key] = (out.month[key] || 0) + amt; out.total += amt; } else { out.prev[key] = (out.prev[key] || 0) + amt; out.prevTotal += amt; }
  }
  out.total = Math.round(out.total * 100) / 100; out.prevTotal = Math.round(out.prevTotal * 100) / 100;
  return db.doc("costs/_billing").set(out);
}
exports.billingNightly = onSchedule({ schedule: "15 4 * * *", timeZone: "Asia/Jerusalem" }, () => billingRead().catch((e) => db.doc("costs/_billing").set({ at: Date.now(), err: String(e.message || e).slice(0, 300) })));
exports.billingNow = onCall({ timeoutSeconds: 120 }, async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  try { await billingRead(); } catch (e) { await db.doc("costs/_billing").set({ at: Date.now(), err: String(e.message || e).slice(0, 300) }); }
  return (await db.doc("costs/_billing").get()).data();
});

// ================================================================== WhatsApp service bot (Meta WhatsApp Cloud API)
// The business number lives at Meta (no phone). Meta calls waWebhook for every message; the bot greets the client
// (found by phone in orgs/{org}/clients), offers: new fault / status of my tickets / talk to a technician; a fault is
// classified by AI (title, category, urgency) and opened as a ticket in the team's cloud, with the client's details;
// further messages in the next 30 minutes go into that ticket's notes. Settings (from the management page, platform
// owner only): waBot/{phoneNumberId} = {org, token, verify, appSecret, name, on}; chats: waBot/{pid}/chats/{waId}.
const { onRequest } = require("firebase-functions/v2/https");
const WA_API = "https://graph.facebook.com/v21.0";
const waClients = new Map();   // org -> {at, list}

async function waSend(cfg, pid, to, msg) {
  const r = await fetch(`${WA_API}/${pid}/messages`, {
    method: "POST", headers: { Authorization: `Bearer ${cfg.token}`, "content-type": "application/json" },
    body: JSON.stringify(Object.assign({ messaging_product: "whatsapp", to }, msg)),
  });
  if (!r.ok) console.error("waSend", r.status, (await r.text()).slice(0, 300));
  // the client sent a voice note -> the answer is also spoken
  if (r.ok && waVoiceTo.has(pid + ":" + to) && cfg.voiceReply !== false && (msg.type === "text" || msg.type === "interactive")) {
    const it = msg.interactive || {};
    let say = msg.type === "text" ? msg.text.body : String((it.body || {}).text || "");
    const opts = it.type === "button" ? (it.action.buttons || []).map((b) => b.reply.title) : it.type === "list" ? ((it.action.sections || [])[0] || { rows: [] }).rows.map((x) => x.title) : [];
    if (opts.length) say += ". אפשר לבחור: " + opts.join(", ") + ".";
    await waSpeak(cfg, pid, to, say).catch((x) => console.error("waSpeak", x.message));
  }
  return r.ok;
}
const waVoiceTo = new Set();

// Hebrew speech (Gemini TTS on Vertex AI) -> OGG/Opus -> a WhatsApp voice note.
async function waSpeak(cfg, pid, to, text) {
  const say = String(text || "").replace(/\p{Extended_Pictographic}|\uFE0F|\u200D|[*_~`]/gu, "").replace(/\n+/g, ". ").replace(/\s{2,}/g, " ").trim().slice(0, 700);
  if (!say) return false;
  const { token, project } = await gcpToken();
  let pcm = null;
  for (const model of ["gemini-2.5-flash-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"]) {
    const g = await fetch(`https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`, {
      method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
      body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: "Say the following in Hebrew, in a friendly, calm and clear voice of a customer-service representative: " + say }] }],
        generationConfig: { responseModalities: ["AUDIO"], speechConfig: { languageCode: "he-IL", voiceConfig: { prebuiltVoiceConfig: { voiceName: cfg.voiceName || "Kore" } } } } }) });
    const j = await g.json().catch(() => ({}));
    if (!g.ok) { console.error("waSpeak tts", model, g.status, JSON.stringify(j).slice(0, 200)); continue; }
    const part = ((((j.candidates || [])[0] || {}).content || {}).parts || []).find((x) => x.inlineData);
    if (part) { pcm = Buffer.from(part.inlineData.data, "base64"); break; }
  }
  if (!pcm || pcm.length < 2000) return false;
  const ogg = await new Promise((ok, no) => {   // 16-bit 24 kHz mono -> Opus in OGG (what WhatsApp plays as a voice note)
    const f = require("child_process").spawn(require("ffmpeg-static"), ["-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "pipe:0", "-c:a", "libopus", "-b:a", "32k", "-f", "ogg", "pipe:1"]);
    const out = [];
    f.stdout.on("data", (d) => out.push(d));
    f.on("error", no);
    f.on("close", (c) => c === 0 ? ok(Buffer.concat(out)) : no(new Error("ffmpeg " + c)));
    f.stdin.end(pcm);
  });
  const fd = new FormData();
  fd.append("messaging_product", "whatsapp");
  fd.append("type", "audio/ogg");
  fd.append("file", new Blob([ogg], { type: "audio/ogg" }), "reply.ogg");
  const up = await fetch(`${WA_API}/${pid}/media`, { method: "POST", headers: { Authorization: `Bearer ${cfg.token}` }, body: fd });
  const uj = await up.json().catch(() => ({}));
  if (!up.ok || !uj.id) { console.error("waSpeak upload", up.status, JSON.stringify(uj).slice(0, 200)); return false; }
  const send = (voice) => fetch(`${WA_API}/${pid}/messages`, { method: "POST", headers: { Authorization: `Bearer ${cfg.token}`, "content-type": "application/json" },
    body: JSON.stringify({ messaging_product: "whatsapp", to, type: "audio", audio: voice ? { id: uj.id, voice: true } : { id: uj.id } }) });
  let r = await send(true);
  if (!r.ok) r = await send(false);
  try { costAdd(cfg.org, "tts", say.length * 0.00002); } catch (x) { /* only a counter */ }
  return r.ok;
}
const waText = (cfg, pid, to, body) => waSend(cfg, pid, to, { type: "text", text: { body: String(body).slice(0, 4000) } });
const waButtons = (cfg, pid, to, body, btns) => waSend(cfg, pid, to, { type: "interactive", interactive: { type: "button", body: { text: String(body).slice(0, 1000) },
  action: { buttons: btns.slice(0, 3).map(([id, title]) => ({ type: "reply", reply: { id, title: String(title).slice(0, 20) } })) } } });

const phone9 = (p) => { const d = String(p || "").replace(/\D/g, ""); return d.length > 9 ? d.slice(-9) : d; };
async function waClient(org, waId) {
  let c = waClients.get(org);
  if (!c || Date.now() - c.at > 10 * 60000) {
    const qs = await db.collection(`orgs/${org}/clients`).get();
    c = { at: Date.now(), list: qs.docs.map((d) => d.data()) };
    waClients.set(org, c);
  }
  const k = phone9(waId);
  for (const x of c.list) {
    const phones = [x.ph].concat((x.f || []).map((f) => f.v)).join(" ").match(/[\d\-+ ]{8,}/g) || [];
    if (phones.some((p) => phone9(p) === k)) return { name: x.n || "", phone: x.ph || "", address: x.ad || "" };
  }
  return null;
}

async function waClassify(text, org) {
  const key = process.env.ANTHROPIC_API_KEY;
  const o = { title: String(text).split("\n")[0].slice(0, 60), category: "Other", priority: "Normal", equipment: "" };
  if (!key) return o;
  try {
    const cats = new Set();
    (await db.collection(`orgs/${org}/tickets`).orderBy("updated", "desc").limit(150).get()).forEach((d) => { if (d.get("category")) cats.add(d.get("category")); });
    const prompt = `A client wrote to an IT services company on WhatsApp. Classify the request for a service ticket.
Message: "${String(text).slice(0, 1500)}"
Categories in use: ${[...cats].join(", ").slice(0, 1500)}
Return only JSON in <json></json>: {"title":"","category":"","priority":"Normal","equipment":""}
- title: 2-6 words in Hebrew, no client name. - category: one of the categories in use if any fits, else a short new one in Hebrew.
- priority: "Urgent" if work stopped / security / many users; "Low" if "when you can"; else "Normal". - equipment: device named, else "".`;
    const r = await fetch("https://api.anthropic.com/v1/messages", { method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({ model: AI_MODEL, max_tokens: 300, messages: [{ role: "user", content: prompt }] }) });
    const j = await r.json();
    const t = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
    const p = readJson(t) || {};
    const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
    if (c(p.title, 80)) o.title = c(p.title, 80);
    if (c(p.category, 40)) o.category = c(p.category, 40);
    if (["Urgent", "Normal", "Low"].includes(p.priority)) o.priority = p.priority;
    o.equipment = c(p.equipment, 120);
  } catch (e) { console.error("waClassify", e.message); }
  return o;
}

// 🏷️ A photo a client sent on WhatsApp may be the label of his router / device: the MAC, serial and model are read from it (AI),
// written into the ticket (the "mac" field when it is empty, a note with what was read) and the MAC is looked up in the network
// table, so the technician sees at once whose device it is. A photo that is not a label costs one short AI call and changes nothing.
async function waLabel(org, tref, img) {
  const key = process.env.ANTHROPIC_API_KEY;
  if (!key || !img) return null;
  try {
    const r = await fetch("https://api.anthropic.com/v1/messages", { method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({ model: AI_MODEL, max_tokens: 200, messages: [{ role: "user", content: [
        { type: "image", source: { type: "base64", media_type: "image/jpeg", data: img } },
        { type: "text", text: `A client of an IT / communications technician sent this photo on WhatsApp. If it shows the printed label / sticker of a router, modem, switch, phone adapter, computer or similar device, read from it: the MAC address ("MAC", "MAC ID", "WAN MAC", "LAN MAC" - the first one), the serial number ("S/N") and the model / part number ("Model", "P/N"), and the brand if printed.
Copy the characters exactly as printed; when a character is unclear leave that field empty rather than guess. Do not return passwords, Wi-Fi keys or WPS PINs.
If it is not such a label, return empty fields. Return only JSON in <json></json>: {"mac":"","serial":"","model":"","brand":""}` }] }] }) });
    const j = await r.json();
    if (!r.ok) { console.error("waLabel api", r.status); return null; }
    const f = labelFields(readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")));
    if (!f.any) return null;
    const tk = (await tref.get()).data() || {};
    let whose = "";
    if (f.mac) {
      const nr = await netRecOf(org, macKeyOf(f.mac));
      whose = nr && nr.exists ? [nr.get("owner"), nr.get("house")].filter(Boolean).join(" · ") : "";
    }
    const up = {};
    if (f.mac && !tk.mac) up.mac = f.mac;
    const dev = [f.brand && !String(f.model).toLowerCase().includes(f.brand.toLowerCase()) ? f.brand : "", f.model].filter(Boolean).join(" ");
    if (dev && !tk.equipment) up.equipment = (dev + (f.serial ? " · S/N " + f.serial : "")).slice(0, 120);
    if (Object.keys(up).length) await tref.update(up);
    await tref.collection("notes").add({ text: "🏷️ נקרא מהמדבקה שבתמונה: " + [f.mac ? "MAC " + f.mac : "", f.serial ? "S/N " + f.serial : "", dev ? "דגם " + dev : ""].filter(Boolean).join(" · ") +
      (f.mac ? "\n📡 " + (whose ? "בטבלת הרשת: " + whose : "ה-MAC הזה לא רשום בטבלת הרשת") : "") + (f.mac && tk.mac && macKeyOf(tk.mac) !== macKeyOf(f.mac) ? "\n⚠️ בקריאה רשום MAC אחר: " + tk.mac : ""),
      time: Date.now(), by: "whatsapp", byName: "WhatsApp" });
    return f;
  } catch (e) { console.error("waLabel", e.message); return null; }
}

// A picture the client sent: downloaded from Meta, made smaller (JPEG, up to 1280 px) and kept as base64 in the ticket
// note's img field, which the app and the web app already show.
async function waImage(cfg, mediaId) {
  try {
    const meta = await (await fetch(`${WA_API}/${mediaId}`, { headers: { Authorization: `Bearer ${cfg.token}` } })).json();
    if (!meta.url) return "";
    const r = await fetch(meta.url, { headers: { Authorization: `Bearer ${cfg.token}` } });
    if (!r.ok) return "";
    const buf = Buffer.from(await r.arrayBuffer());
    const sharp = require("sharp");
    let q = 72, out = await sharp(buf).rotate().resize({ width: 1280, height: 1280, fit: "inside", withoutEnlargement: true }).jpeg({ quality: q }).toBuffer();
    while (out.length > 650000 && q > 35) { q -= 12; out = await sharp(buf).rotate().resize({ width: 1024, height: 1024, fit: "inside" }).jpeg({ quality: q }).toBuffer(); }
    return out.toString("base64");
  } catch (e) { console.error("waImage", e.message); return ""; }
}

// 📷 Pictures the client sent before describing the problem: one document each, so a burst of several pictures
// (Meta sends each one separately, often at the same moment) all reach the ticket, not only the last one.
const waPics = (pid, waId) => db.collection(`waBot/${pid}/chats/${waId}/pics`);
async function waPicsTake(pid, waId, chat) {
  const s = await waPics(pid, waId).get();
  const docs = s.docs.slice().sort((a, b) => (a.get("at") || 0) - (b.get("at") || 0));
  const out = docs.filter((d) => Date.now() - (d.get("at") || 0) < 3 * 3600000).map((d) => d.get("img")).filter(Boolean);
  if (chat.pendingImg) out.unshift(chat.pendingImg);
  await Promise.all(docs.map((d) => d.ref.delete().catch(() => {})));
  return out;
}
// Several pictures arrive together: the client gets one answer, not one per picture. true = this message answers.
async function waOnce(chatRef, key, ms) {
  try {
    return await db.runTransaction(async (tx) => {
      const d = (await tx.get(chatRef)).data() || {};
      if (Date.now() - (d[key] || 0) < ms) return false;
      tx.set(chatRef, { [key]: Date.now() }, { merge: true });
      return true;
    });
  } catch (e) { return true; }
}

const ST_HE = { Open: "פתוחה", InProgress: "בטיפול", "In progress": "בטיפול", Waiting: "ממתינה", "Waiting for client": "ממתינה לך", "Waiting for outsourcing": "ממתינה לספק", Closed: "סגורה" };

// The self-service menu (editable in the management page): up to 10 items, each one of
// ticket (opens a ticket; cat = category, prompt = what to ask), status, addinfo, faq (q|a lines), text (an answer), human.
const WA_MENU = [
  { id: "new", title: "🛠️ תקלה חדשה", desc: "פתיחת קריאת שירות", type: "ticket", prompt: "תאר בקצרה את התקלה: מה לא עובד, איפה, ומאז מתי. אפשר גם לצרף תמונה." },
  { id: "status", title: "📋 מצב הקריאות שלי", desc: "הקריאות הפתוחות והסטטוס שלהן", type: "status" },
  { id: "add", title: "➕ הוספת מידע לקריאה", desc: "פרטים, תמונה או עדכון לקריאה קיימת", type: "addinfo" },
  { id: "visit", title: "📅 תיאום ביקור טכנאי", desc: "בקשה לביקור באתר", type: "ticket", cat: "תיאום ביקור", prompt: "איפה ומתי נוח לך? (כתובת, ימים ושעות)" },
  { id: "quote", title: "💰 בקשת הצעת מחיר", desc: "ציוד, התקנה או פרויקט", type: "ticket", cat: "הצעת מחיר", prompt: "מה צריך? (ציוד, כמויות, מיקום)" },
  { id: "faq", title: "❓ שאלות נפוצות", desc: "פתרונות מהירים לבעיות נפוצות", type: "faq",
    text: "המחשב איטי | הפעילו מחדש את המחשב. אם זה לא עוזר – פתחו תקלה.\nאין אינטרנט | כבו את הראוטר ל-30 שניות והדליקו. בדקו שהנורות דולקות.\nהמדפסת לא מדפיסה | בדקו נייר וחיבור, כבו והדליקו את המדפסת, והדפיסו שוב.\nשכחתי סיסמה | פתחו תקלה ונאפס לכם את הסיסמה." },
  { id: "hours", title: "🕘 שעות פעילות", desc: "מתי אנחנו זמינים", type: "text", text: "אנחנו זמינים בימים א'–ה' 08:00–17:00. בתקלה דחופה מחוץ לשעות – פתחו תקלה ונחזור בהקדם." },
  { id: "human", title: "👤 נציג אנושי", desc: "טכנאי יחזור אליך", type: "human" },
];
const waList = (cfg, pid, to, body, button, rows, title) => waSend(cfg, pid, to, { type: "interactive", interactive: { type: "list", body: { text: String(body).slice(0, 1000) },
  action: { button: String(button).slice(0, 20), sections: [{ title: String(title || "תפריט").slice(0, 24), rows: rows.slice(0, 10).map((r) => ({ id: String(r.id).slice(0, 200), title: String(r.title).slice(0, 24), description: String(r.desc || "").slice(0, 72) })) }] } } });

// A client message while a ticket is open: is it about that ticket, or a NEW, separate request?
async function waIsNewRequest(tk, text) {
  const key = process.env.ANTHROPIC_API_KEY;
  const t = String(text || "").trim();
  if (!key || t.length < 12 || /^(🎙️ הודעה קולית|📷 תמונה|📎)/.test(t)) return { isNew: false };
  try {
    const prompt = `A client of an IT / communications service wrote on WhatsApp while he has an OPEN service ticket.
Open ticket: "${String(tk.title || "").slice(0, 120)}" — ${String(tk.description || "").slice(0, 600)}
New message: "${t.slice(0, 800)}"
Is the new message a NEW, separate request (a different problem or a different service: e.g. the ticket is about e-mail and he asks to add a streamer, replace a converter, a new subscription) - or is it about the open ticket (details, answers, thanks, "is it fixed?", a photo description, an answer to our question)?
Only "new" when clearly a different subject. When unsure: "same".
Return only JSON in <json></json>: {"verdict":"same|new","title":"2-6 Hebrew words for the new request, else empty"}`;
    const r = await fetch("https://api.anthropic.com/v1/messages", { method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({ model: AI_MODEL, max_tokens: 200, messages: [{ role: "user", content: prompt }] }) });
    const j = await r.json();
    const o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
    return { isNew: o.verdict === "new", title: String(o.title || "").slice(0, 60) };
  } catch (e) { console.error("waIsNewRequest", e.message); return { isNew: false }; }
}

async function waHandle(cfg, pid, m, contactName) {
  const waId = m.from, org = cfg.org, now = Date.now();
  const chatRef = db.doc(`waBot/${pid}/chats/${waId}`);
  const chat = (await chatRef.get()).data() || {};
  await chatRef.set({ inAt: now }, { merge: true });   // the 24-hour window for free messages starts again
  const client = await waClient(org, waId);
  const who = client ? client.name : (contactName || "");
  let text = "";
  if (m.type === "text") text = m.text.body || "";
  else if (m.type === "interactive") text = (m.interactive.button_reply || m.interactive.list_reply || {}).id || "";
  else if (m.type === "button") text = m.button.payload || m.button.text || "";
  else text = `[${m.type === "image" ? "תמונה" : m.type === "audio" ? "הודעה קולית" : m.type === "document" ? "קובץ" : m.type}]` + ((m[m.type] || {}).caption ? " " + m[m.type].caption : "");
  const isImg = m.type === "image" || m.type === "sticker" || (m.type === "document" && /^image\//.test((m.document || {}).mime_type || ""));
  const img = isImg ? await waImage(cfg, (m[m.type] || {}).id) : "";
  const caption = String((m[m.type] || {}).caption || "").trim();
  if (m.type === "image" || m.type === "document") text = ((m[m.type] || {}).caption || "").trim() || (m.type === "image" ? "📷 תמונה" : "📎 " + ((m.document || {}).filename || "קובץ"));
  let voice = "";
  if (m.type === "audio") {   // a voice note: transcribed (Hebrew) and used like typed text
    voice = await waVoice(cfg, (m.audio || {}).id, org);
    text = voice ? "🎙️ " + voice : "🎙️ הודעה קולית (לא תומללה" + (waVoiceWhy ? " – " + waVoiceWhy : "") + ")";
    if (voice) waVoiceTo.add(pid + ":" + waId);
    const open = chat.ticket && (now - (chat.ticketAt || 0) < 30 * 60000 || now - (chat.replyAt || 0) < 24 * 3600000);
    if (voice && !chat.step && !open) { chat.step = "describe"; chat.at = now; chat.cat = chat.cat || ""; }
  }
  if (/^dg:[yn]:[\w-]+$/.test(text.trim())) return waText(cfg, pid, waId, await diagApproveAnswer(org, waId, text.trim()));   // 🩺✋ approval of a diagnosis
  const biz = cfg.name || "השירות";
  const items = (Array.isArray(cfg.menu) && cfg.menu.length ? cfg.menu : WA_MENU).slice(0, 10);
  const menu = (hello) => waList(cfg, pid, waId, (hello ? `שלום${who ? " " + who : ""} 👋\nכאן ${biz}. ` : "") + "במה אפשר לעזור? לחצו על \"תפריט\" ובחרו.",
    "תפריט", items.map((it) => ({ id: "m:" + it.id, title: it.title, desc: it.desc })), biz);
  const back = () => waButtons(cfg, pid, waId, "עוד משהו?", [["menu", "☰ תפריט"], ["m:" + ((items.find((i) => i.type === "ticket") || {}).id || "new"), "🛠️ פתיחת תקלה"]]);
  const t0 = text.trim();
  if (["תפריט", "menu", "0", "#", "היי", "שלום"].includes(t0.toLowerCase())) { await chatRef.set({ step: "", at: now, name: who }, { merge: true }); return menu(t0 !== "0" && t0 !== "תפריט"); }
  if (text === "menu") { await chatRef.set({ step: "", at: now }, { merge: true }); return menu(false); }
  // a number from the menu ("3") works too
  if (/^\d{1,2}$/.test(t0) && !chat.step && items[+t0 - 1]) text = "m:" + items[+t0 - 1].id;

  // the answer to a visit reminder
  if (/^v:(ok|no):/.test(text)) return waVisitAnswer(cfg, pid, waId, who, text.slice(2, 4) === "ok", text.slice(5));
  // the answer to "a new request?" (see below)
  if (text === "nr:new" || text === "nr:same") {
    const pend = String(chat.pendText || ""), pimg = String(chat.pendImg || "");
    await chatRef.set({ pendText: "", pendImg: "" }, { merge: true });
    if (!pend) return menu(false);
    if (text === "nr:same" && chat.ticket) {
      await db.collection(`orgs/${org}/tickets/${chat.ticket}/notes`).add(Object.assign({ text: "💬 " + (who || waId) + " (וואטסאפ): " + pend, time: Date.now(), by: "whatsapp", byName: "WhatsApp" }, pimg ? { img: pimg } : {}));
      await db.doc(`orgs/${org}/tickets/${chat.ticket}`).update({ updated: now, updatedBy: "whatsapp" });
      await chatRef.set({ ticketAt: now, at: now }, { merge: true });
      return waText(cfg, pid, waId, "✓ הוספתי לקריאה הקיימת.");
    }
    // open a new ticket from the saved message: the "describe" step below does it
    text = pend;
    chat.step = "describe"; chat.at = now; chat.cat = ""; chat.kind = ""; chat.pendingImg = pimg;
    chat.ticket = "";
  }
  // the client chose which ticket to add to
  if (text.startsWith("t:")) {
    await chatRef.set({ step: "", ticket: text.slice(2), ticketAt: now, at: now }, { merge: true });
    return waText(cfg, pid, waId, "✍️ שלחו עכשיו את הפרטים, התמונה או העדכון – הם ייכנסו לקריאה.");
  }
  if (text.startsWith("faq:")) {
    const it = items.find((i) => i.type === "faq") || {};
    const lines = String(it.text || "").split("\n").map((l) => l.split("|")).filter((x) => x.length >= 2);
    const q = lines[+text.slice(4)];
    if (q) await waText(cfg, pid, waId, `❓ ${q[0].trim()}\n\n${q.slice(1).join("|").trim()}`);
    return back();
  }
  if (text.startsWith("m:")) {
    const it = items.find((i) => i.id === text.slice(2));
    if (!it) return menu(false);
    if (it.type === "ticket") {
      await chatRef.set({ step: "describe", cat: it.cat || "", kind: it.title, at: now }, { merge: true });
      return waText(cfg, pid, waId, it.prompt || "תאר בקצרה את הבקשה. אפשר גם לצרף תמונה.");
    }
    if (it.type === "text") { await waText(cfg, pid, waId, it.text || ""); return back(); }
    if (it.type === "faq") {
      const lines = String(it.text || "").split("\n").map((l) => l.split("|")).filter((x) => x.length >= 2);
      if (!lines.length) return back();
      return waList(cfg, pid, waId, "בחרו שאלה:", "שאלות", lines.slice(0, 10).map((x, i) => ({ id: "faq:" + i, title: x[0].trim(), desc: x.slice(1).join("|").trim() })), "שאלות נפוצות");
    }
    if (it.type === "status" || it.type === "addinfo") {
      const k = phone9(waId);
      const qs = await db.collection(`orgs/${org}/tickets`).orderBy("updated", "desc").limit(400).get();
      const mine = qs.docs.filter((d) => { const t = d.data(); return t.status !== "Closed" && (phone9(t.clientPhone) === k || (client && t.clientName === client.name)); });
      await chatRef.set({ step: "", at: now }, { merge: true });
      if (!mine.length) { await waText(cfg, pid, waId, "אין לך כרגע קריאות פתוחות."); return back(); }
      if (it.type === "status") {
        await waText(cfg, pid, waId, "📋 הקריאות הפתוחות שלך:\n" + mine.slice(0, 8).map((d) => { const t = d.data(); return `• ${t.title} – ${ST_HE[t.status] || t.status}${t.assigneeName ? " (" + t.assigneeName + ")" : ""}`; }).join("\n"));
        return back();
      }
      return waList(cfg, pid, waId, "לאיזו קריאה להוסיף?", "בחירת קריאה", mine.slice(0, 10).map((d) => ({ id: "t:" + d.id, title: d.data().title || "קריאה", desc: ST_HE[d.data().status] || "" })), "הקריאות שלך");
    }
    if (it.type === "human") {
      await chatRef.set({ step: "", at: now }, { merge: true });
      await send(await admins(org, ""), `📞 ${who || waId} מבקש לדבר עם טכנאי`, "בוואטסאפ העסקי", { kind: "wa", org });
      return waText(cfg, pid, waId, "👤 העברתי את הבקשה לטכנאי, הוא יחזור אליך בהקדם.");
    }
    return menu(false);
  }

  // a ticket opened / chosen in the last 30 minutes: more details go into its notes
  // 📷 A picture (without words) while the client has an open ticket from the last week: straight into the ticket,
  // and the technician / managers get a push at once (the app shows it in the open ticket screen right away).
  if (img && !caption && chat.ticket && chat.step !== "describe" && now - Math.max(chat.ticketAt || 0, chat.replyAt || 0) < 7 * 24 * 3600000) {
    const tref = db.doc(`orgs/${org}/tickets/${chat.ticket}`);
    const tk = (await tref.get()).data();
    if (tk && tk.status !== "Closed") {
      // the time it is written, not the time it was sent: a picture is ready seconds later, and a note older than one the
      // phone already took was skipped there (pictures sent together arrived out of order - some never showed)
      await tref.collection("notes").add({ text: "📷 " + (who || waId) + " (וואטסאפ): תמונה מהלקוח", img, time: Date.now(), by: "whatsapp", byName: "WhatsApp" });
      await tref.update({ updated: now, updatedBy: "whatsapp", lastPicAt: now });
      await chatRef.set({ ticketAt: now, at: now }, { merge: true });
      await send([tk.assigneeUid].filter(Boolean).concat(await admins(org, "")), "📷 תמונה חדשה מ" + (who || waId), (tk.title || "") + " – נוספה לקריאה", { kind: "ticket", org, doc: chat.ticket, pic: "1" });
      if (await waOnce(chatRef, "picAckAt", 60000)) await waText(cfg, pid, waId, "📷 התמונה צורפה לקריאה \"" + String(tk.title || "").slice(0, 50) + "\". אפשר לשלוח עוד. לתפריט שלחו \"תפריט\".");
      await waLabel(org, tref, img);   // 🏷️ a label in the picture: its MAC / serial into the ticket
      return;
    }
  }
  if (chat.ticket && (now - (chat.ticketAt || 0) < 30 * 60000 || now - (chat.replyAt || 0) < 24 * 3600000) && chat.step !== "describe") {
    // a different subject? ask before mixing it into the open ticket
    const tk0 = (await db.doc(`orgs/${org}/tickets/${chat.ticket}`).get()).data() || {};
    const nr = tk0.status === "Closed" ? { isNew: true, title: "" } : await waIsNewRequest(tk0, text);
    if (nr.isNew) {
      await chatRef.set({ pendText: text, pendImg: img || "", at: now }, { merge: true });
      return waButtons(cfg, pid, waId, `נראה שזו בקשה חדשה${nr.title ? " (" + nr.title + ")" : ""}, לא קשורה לקריאה הפתוחה "${String(tk0.title || "").slice(0, 50)}".\nלפתוח עליה קריאה נפרדת?`,
        [["nr:new", "🆕 קריאה חדשה"], ["nr:same", "➕ לקריאה הקיימת"]]);
    }
    await db.collection(`orgs/${org}/tickets/${chat.ticket}/notes`).add(Object.assign({ text: "💬 " + (who || waId) + " (וואטסאפ): " + text, time: img ? Date.now() : now, by: "whatsapp", byName: "WhatsApp" }, img ? { img } : {}));
    await db.doc(`orgs/${org}/tickets/${chat.ticket}`).update({ updated: now, updatedBy: "whatsapp" });
    await chatRef.set({ ticketAt: now, at: now }, { merge: true });
    const tk = (await db.doc(`orgs/${org}/tickets/${chat.ticket}`).get()).data() || {};
    if (img || now - (chat.replyAt || 0) < 24 * 3600000) await send([tk.assigneeUid].filter(Boolean).concat(await admins(org, "")), (img ? "📷 " : "💬 ") + (who || waId) + (img ? " שלח תמונה" : " ענה בוואטסאפ"), (tk.title ? tk.title + ": " : "") + text.slice(0, 120), { kind: "ticket", org, doc: chat.ticket, pic: img ? "1" : "" });
    await waText(cfg, pid, waId, (img ? "📷 התמונה צורפה לקריאה." : "✓ הוספתי לקריאה.") + " לתפריט שלחו \"תפריט\".");
    if (img) await waLabel(org, db.doc(`orgs/${org}/tickets/${chat.ticket}`), img);   // 🏷️
    return;
  }
  // a picture with words and nothing open: the words are the description, the ticket opens now with the picture
  if (img && caption && chat.step !== "describe") { chat.step = "describe"; chat.at = now; chat.cat = ""; chat.kind = ""; }
  if (chat.step === "describe" && now - (chat.at || 0) < 60 * 60000 && img && !caption) {
    await waPics(pid, waId).add({ img, at: now });   // a picture first: wait for the words (every picture is kept)
    await chatRef.set({ at: now }, { merge: true });
    if (await waOnce(chatRef, "picAskAt", 60000)) return waText(cfg, pid, waId, "📷 קיבלתי. אפשר לשלוח עוד תמונות, ואז לכתוב במשפט מה הבעיה – ואפתח קריאה עם כל התמונות.");
    return;
  }
  if (chat.step === "describe" && now - (chat.at || 0) < 60 * 60000) {
    const cl = await waClassify(text, org);
    if (chat.cat) { cl.category = chat.cat; cl.title = (chat.cat + ": " + cl.title).slice(0, 80); }
    const phone = client && client.phone ? client.phone : "0" + phone9(waId);
    const viaBot = (await waBotCount(org)) > 1 ? " · " + (cfg.name || pid) : "";   // 🤖🤖 several numbers: which one the client wrote to
    const desc = `${chat.kind ? chat.kind + "\n" : ""}${text}\n\n— נפתח מוואטסאפ${viaBot} —\nשם: ${who || "לא מזוהה"}\nטלפון: ${phone}${client && client.address ? "\nכתובת: " + client.address : ""}${!client ? "\n⚠️ המספר לא נמצא ברשימת הלקוחות" : ""}`;
    // the notes (pictures) go in first and the ticket last, so a phone that syncs the new ticket already finds them
    const ref = db.collection(`orgs/${org}/tickets`).doc();
    const pics = (await waPicsTake(pid, waId, chat)).concat(img ? [img] : []);
    for (let i = 0; i < pics.length; i++) await ref.collection("notes").add({ text: "📷 תמונה מהלקוח (וואטסאפ)" + (pics.length > 1 ? ` ${i + 1}/${pics.length}` : ""), img: pics[i], time: now + i, by: "whatsapp", byName: "WhatsApp" });
    await ref.set({
      title: cl.title, description: desc, status: "Open", priority: cl.priority, category: cl.category,
      clientName: client ? client.name : (contactName || ""), clientPhone: phone, clientAddress: client ? client.address : "",
      equipment: cl.equipment, mac: "", provider: "", outStatus: "", followupAt: 0, created: now, updated: now,
      updatedBy: "whatsapp", assigneeName: "", assigneeUid: "", source: "whatsapp",
      waPid: pid, waBot: String(cfg.name || ""),   // 🤖🤖 the number it came through: the answers go out from it
    });
    await chatRef.set({ step: "", cat: "", kind: "", pendingImg: "", ticket: ref.id, ticketAt: now, at: now }, { merge: true });
    // 🩺 internet / Wi-Fi trouble of a known client: the agent PC diagnoses the client's router at once (the answer comes on WhatsApp)
    // (it waits for the manager's approval first - diagApproveAsk)
    if (client && BOT_NET.test(text + " " + cl.title + " " + cl.category)) await botDiag(org, ref.id, cl.title, client, phone).catch((e) => console.error("botDiag", e.message));
    await send(await admins(org, ""), `🆕 קריאה מוואטסאפ – ${who || phone}`, `${cl.priority === "Urgent" ? "🔴 דחוף · " : ""}${pics.length ? "📷×" + pics.length + " · " : ""}${cl.title}: ${text.slice(0, 120)}`, { kind: "ticket", org, doc: ref.id });
    await waText(cfg, pid, waId, `✅ פתחתי קריאת שירות: "${cl.title}"${cl.priority === "Urgent" ? " (דחוף)" : ""}.\n` +
      (pics.length ? `📷 ${pics.length > 1 ? pics.length + " תמונות צורפו" : "התמונה צורפה"} לקריאה.\n` : "") + "טכנאי יחזור אליך בהקדם." + " אפשר להוסיף פרטים או תמונות כאן בהודעה הבאה.");
    // 🏷️ a label among the pictures (the first 3 are looked at): MAC / serial / model into the ticket, with whose it is by the network table
    for (const p1 of pics.slice(0, 3)) if (await waLabel(org, ref, p1)) break;
    return;
  }
  if (img) {
    await waPics(pid, waId).add({ img, at: now });
    await chatRef.set({ step: "describe", cat: "", kind: "", at: now, name: who }, { merge: true });
    if (await waOnce(chatRef, "picAskAt", 60000)) return waText(cfg, pid, waId, "📷 קיבלתי. אפשר לשלוח עוד תמונות, ואז לכתוב במשפט מה הבעיה – ואפתח קריאה עם כל התמונות.");
    return;
  }
  await chatRef.set({ step: "", at: now, name: who }, { merge: true });
  return menu(true);
}

// 🚫 The bot's exclusion list of an organisation (orgs/{org}/botSkip/list: items [{phone, name, note}]), cached for a minute.
const botSkipCache = new Map();
async function botSkipped(org, waId) {
  if (!org) return null;
  let c = botSkipCache.get(org);
  if (!c || Date.now() - c.at > 60000) {
    const d = await db.doc(`orgs/${org}/botSkip/list`).get();
    c = { at: Date.now(), items: d.exists ? d.get("items") || [] : [] };
    botSkipCache.set(org, c);
  }
  return botSkipMatch(c.items, waId, "");
}

exports.waWebhook = onRequest({ timeoutSeconds: 120, maxInstances: 5 }, async (req, res) => {
  if (req.method === "GET") {   // Meta checks the webhook once
    const q = req.query;
    const all = await db.collection("waBot").get();
    const ok = all.docs.some((d) => d.get("verify") && d.get("verify") === q["hub.verify_token"]);
    if (q["hub.mode"] === "subscribe" && ok) return res.status(200).send(String(q["hub.challenge"]));
    return res.sendStatus(403);
  }
  try {
    const body = req.body || {};
    for (const e of body.entry || []) for (const ch of e.changes || []) {
      const v = ch.value || {};
      const pid = v.metadata && v.metadata.phone_number_id;
      if (!pid || !v.messages) continue;
      const cs = await db.doc(`waBot/${pid}`).get();
      if (cs.exists) db.doc(`waBot/${pid}`).set({ lastIn: Date.now() }, { merge: true }).catch(() => {});   // for the health check
      if (!cs.exists || cs.get("on") === false) continue;
      const cfg = cs.data();
      if (await orgOff(cfg.org)) continue;   // ⛔ the organisation was stopped: the bot does not answer
      // 🔒 the message must really come from Meta: signed with the bot's App Secret. A bot without one answers nothing
      // (anyone who knew the address could send messages in a client's name) - the platform manager hears once a day, per bot.
      if (!cfg.appSecret) {
        console.error("waWebhook: no App Secret for bot " + pid + " - message ignored");
        const day = ilDay();
        if (cs.get("noSecretDay") !== day) {
          await cs.ref.set({ noSecretDay: day }, { merge: true }).catch(() => { });
          const own = await platformOwner().catch(() => "");
          if (own) await send([own], "🔒 הבוט לא עונה: חסר App Secret", `הבוט ${cfg.name || ""} (${pid}) קיבל הודעה ולא ענה, כי לא הוגדר לו App Secret. מגדירים בדף הניהול ← בוט וואטסאפ ← 🤖 כל הבוטים (הסוד מ-Meta ← App settings ← Basic).`, { kind: "bot", org: cfg.org || "" }).catch(() => { });
        }
        continue;
      }
      {
        const crypto = require("crypto");
        const sig = Buffer.from(String(req.get("x-hub-signature-256") || ""));
        const mine = Buffer.from("sha256=" + crypto.createHmac("sha256", cfg.appSecret).update(req.rawBody).digest("hex"));
        if (sig.length !== mine.length || !crypto.timingSafeEqual(sig, mine)) { console.error("waWebhook: bad signature"); continue; }
      }
      const names = {};
      for (const c of v.contacts || []) names[c.wa_id] = (c.profile || {}).name || "";
      for (const m of v.messages) {
        const seen = db.doc(`waBot/${pid}/seen/${m.id}`);
        try { await seen.create({ at: Date.now() }); } catch (x) { continue; }   // Meta may send a message twice
        // 🚫 on the organisation's exclusion list: the bot does not answer; the managers see the message so it is not lost
        const skip = await botSkipped(cfg.org, m.from).catch((x) => { console.error("botSkip", x.message); return null; });
        if (skip) {
          const body = m.type === "text" ? String((m.text || {}).body || "") : "[" + m.type + "]";
          await send(await admins(cfg.org, ""), `💬 ${skip.name || names[m.from] || m.from} (ברשימת ההחרגה)`, body.slice(0, 300), { kind: "wa", org: cfg.org }).catch(() => { });
          continue;
        }
        if (!(await botGate(cfg, pid, m.from).catch((x) => { console.error("botGate", x.message); return true; }))) continue;   // 🧾 the plan's daily limit
        await waHandle(cfg, pid, m, names[m.from]).catch((x) => console.error("waHandle", x.message));
        waVoiceTo.delete(pid + ":" + m.from);
      }
    }
  } catch (e) { console.error("waWebhook", e.message); }
  res.sendStatus(200);
});

// 🧹 waBot/{pid}/seen/{message id} only stops a message Meta sent twice from being handled twice (minutes, at most hours):
// marks older than a week are deleted every night, so the collection does not grow for ever.
exports.waSeenClean = onSchedule({ schedule: "40 3 * * *", timeZone: "Asia/Jerusalem", timeoutSeconds: 300 }, async () => {
  const before = Date.now() - 7 * 86400000;
  let n = 0;
  for (const b of (await db.collection("waBot").get()).docs) {
    for (let i = 0; i < 40; i++) {   // up to 16,000 a night per bot
      const qs = await b.ref.collection("seen").where("at", "<", before).limit(400).get();
      if (qs.empty) break;
      const w = db.batch();
      qs.docs.forEach((d) => w.delete(d.ref));
      await w.commit();
      n += qs.size;
      if (qs.size < 400) break;
    }
  }
  if (n) console.log("waSeenClean: deleted " + n);
});

// 🧾 The plan's daily limit of bot conversations: a client counts once a day (his first message that day). Over the limit
// the client gets one polite answer a day and no ticket is opened; the organisation's managers and the platform hear once a day.
async function botGate(cfg, pid, waId) {
  const org = cfg.org, day = ilDay();
  let limit = BOT_DAILY_LIMIT;
  try { const v = Number((await db.doc(`orgs/${org}`).get()).get("botDailyLimit")); if (v > 0) limit = v; } catch (e) { /* default */ }
  const chatRef = db.doc(`waBot/${pid}/chats/${waId}`), cnt = db.doc(`orgs/${org}/meta/bot_${day}`);
  const r = await db.runTransaction(async (t) => {
    const ch = await t.get(chatRef), c = await t.get(cnt);
    if (ch.exists && ch.get("botDay") === day) return "ok";
    const n = (c.exists ? c.get("n") : 0) || 0;
    if (n < limit) { t.set(cnt, { n: n + 1, day }, { merge: true }); t.set(chatRef, { botDay: day }, { merge: true }); return "ok"; }
    const told = ch.exists && ch.get("fullDay") === day, first = !(c.exists && c.get("full"));
    t.set(chatRef, { fullDay: day }, { merge: true });
    t.set(cnt, { day, full: first ? Date.now() : c.get("full"), blocked: (c.exists ? c.get("blocked") || 0 : 0) + (told ? 0 : 1) }, { merge: true });
    return told ? "silent" : first ? "first" : "full";
  });
  if (r === "ok") return true;
  if (r !== "silent") await waSend(cfg, pid, waId, { type: "text", text: { body: "קיבלנו את ההודעה שלך 🙏 המערכת עמוסה כרגע – נציג יחזור אליך בהקדם." } }).catch(() => { });
  if (r === "first") {
    const own = await platformOwner().catch(() => "");
    const to = [...new Set([...(await admins(org, "")), own].filter(Boolean))];
    await send(to, "🤖 הבוט הגיע למגבלת הפניות היומית", `${limit} פניות היום. פניות חדשות מקבלות הודעה שנחזור אליהן, בלי קריאה. משנים את המגבלה בפאנל הפלטפורמה ← מסלול.`, { kind: "bot", org }).catch(() => { });
  }
  return false;
}

// The management page saves the bot settings (platform owner) and can send a test message.
exports.waSetup = onCall(async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  const d = req.data || {};
  const pid = String(d.pid || "").replace(/\D/g, "");
  if (!pid) throw new HttpsError("invalid-argument", "pid");
  const ref = db.doc(`waBot/${pid}`);
  const old = (await ref.get()).data() || {};
  const cfg = { org: String(d.org || old.org || ""), name: String(d.name || old.name || "").slice(0, 60), on: d.on === undefined ? old.on !== false : d.on !== false,
    token: String(d.token || old.token || ""), appSecret: String(d.appSecret || old.appSecret || ""),
    verify: old.verify || require("crypto").randomBytes(12).toString("hex"), at: Date.now(),
    menu: Array.isArray(d.menu) ? d.menu.slice(0, 10).map((x, i) => ({ id: String(x.id || "i" + i).replace(/[^\w-]/g, "").slice(0, 20) || "i" + i, title: String(x.title || "").slice(0, 24),
      desc: String(x.desc || "").slice(0, 72), type: ["ticket", "status", "addinfo", "faq", "text", "human"].includes(x.type) ? x.type : "text",
      cat: String(x.cat || "").slice(0, 40), prompt: String(x.prompt || "").slice(0, 500), text: String(x.text || "").slice(0, 3000) })).filter((x) => x.title) : (old.menu || null) };
  for (const k of ["notify", "notifyAll", "remind", "voiceReply", "missed"]) cfg[k] = d[k] === undefined ? (old[k] === undefined ? k !== "notifyAll" : !!old[k]) : !!d[k];
  if (d.waba) cfg.waba = String(d.waba).replace(/\D/g, "");
  if (!cfg.org || !cfg.token) throw new HttpsError("invalid-argument", "org/token");
  const chk = await fetch(`${WA_API}/${pid}?fields=display_phone_number,verified_name,quality_rating`, { headers: { Authorization: `Bearer ${cfg.token}` } });
  const info = await chk.json();
  if (!chk.ok) throw new HttpsError("failed-precondition", "meta: " + ((info.error || {}).message || chk.status));
  // the platform's own on / off (this page) is a platform decision too: off here = the customer cannot switch it back on
  if (cfg.on) cfg.offBy = admin.firestore.FieldValue.delete(); else if (d.on !== undefined) cfg.offBy = "platform";
  await ref.set(cfg, { merge: true });
  let test = null;
  if (d.testTo) test = await waText(cfg, pid, String(d.testTo).replace(/\D/g, "").replace(/^0/, "972"), "✅ בדיקה: הבוט של " + (cfg.name || "On IT") + " מחובר.");
  return { ok: true, verify: cfg.verify, phone: info.display_phone_number, name: info.verified_name, quality: info.quality_rating, test };
});
exports.waStatus = onCall(async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  const qs = await db.collection("waBot").get();
  return qs.docs.map((d) => ({ pid: d.id, org: d.get("org"), name: d.get("name"), on: d.get("on") !== false, verify: d.get("verify"), hasSecret: !!d.get("appSecret"), menu: d.get("menu") || WA_MENU,
    notify: d.get("notify") !== false, notifyAll: !!d.get("notifyAll"), remind: d.get("remind") !== false, voiceReply: d.get("voiceReply") !== false, missed: d.get("missed") !== false, tpl: d.get("tpl") || {}, waba: d.get("waba") || "" }));
});

// ------------------------------------------------------------------ messages to clients (from the ticket, status, visits)

const waIntl = (p) => { let d = String(p || "").replace(/\D/g, ""); if (d.startsWith("00")) d = d.slice(2); if (d.startsWith("0")) d = "972" + d.slice(1); else if (d.length === 9) d = "972" + d; return d; };
const waMobile = (p) => /^9725\d{8}$/.test(waIntl(p));
const waOne = (s, n) => String(s || "").replace(/[\n\t]+/g, " · ").replace(/ {4,}/g, " ").trim().slice(0, n || 900);
// 🤖🤖 Several numbers can serve one organisation (each with its own menu). to / ticketPid choose the number that speaks to
// this client: the one his ticket came through, else the one he last wrote to, else the first (pickBot in gates.js).
async function waCfgOf(org, to, ticketPid) {
  const qs = await db.collection("waBot").where("org", "==", org).get();
  const on = qs.docs.filter((x) => x.get("on") !== false);
  if (!on.length) return null;
  let d = on[0];
  if (on.length > 1) {
    const lastIn = {};
    if (to && !(ticketPid && on.some((x) => x.id === String(ticketPid)))) for (const x of on) {
      const c = (await db.doc(`waBot/${x.id}/chats/${to}`).get().catch(() => null));
      lastIn[x.id] = c && c.exists ? Number(c.get("inAt") || c.get("at") || 0) : 0;
    }
    const pid = pickBot(on.map((x) => x.id), ticketPid, lastIn);
    d = on.find((x) => x.id === pid) || d;
  }
  return { pid: d.id, cfg: d.data() };
}
const waBotCount = async (org) => (await db.collection("waBot").where("org", "==", org).get()).docs.filter((x) => x.get("on") !== false).length;

// Template messages (needed when the client has not written in the last 24 hours), created once from the management page.
const WA_TPL = {
  onit_update: { body: "שלום {{1}}, עדכון לגבי הקריאה \"{{2}}\": {{3}}\n\nאפשר לענות כאן בהודעה.", ex: ["ישראל", "המדפסת לא מדפיסה", "הטכנאי בדרך אליך"] },
  onit_missed: { body: "שלום {{1}}, ראינו שהתקשרת ל{{2}} ולא הספקנו לענות.\nאפשר לכתוב כאן במה מדובר, לפתוח קריאת שירות או לבקש שנחזור אליך.", ex: ["ישראל", "On IT"], btns: ["פתיחת קריאה", "שיחה חוזרת"] },
  onit_approve: { body: "🩺 בקשת אישור: אבחון אוטומטי לנתב של {{1}}.\nקריאה: \"{{2}}\"\nכתובת הנתב: {{3}}\n\nלהריץ את הבדיקה?", ex: ["ישראל ישראלי", "האינטרנט איטי", "10.0.0.1"], btns: ["✅ לאשר", "❌ לא"] },
  onit_visit: { body: "שלום {{1}}, תזכורת: ביקור טכנאי בנושא \"{{2}}\" מתוכנן ל{{3}}.\nנא לאשר, או לבקש מועד אחר.", ex: ["ישראל", "התקנת ראוטר", "מחר (יום ג' 08/12) בשעה 10:00"], btns: ["מאשר", "לתאם מועד אחר"] },
};
async function waTplStatus(pid, cfg, force) {
  if (!cfg.waba) return cfg.tpl || {};
  if (!force && Date.now() - (cfg.tplAt || 0) < 3600000) return cfg.tpl || {};
  const r = await fetch(`${WA_API}/${cfg.waba}/message_templates?fields=name,status&limit=100`, { headers: { Authorization: `Bearer ${cfg.token}` } });
  const j = await r.json().catch(() => ({}));
  const tpl = {};
  for (const t of j.data || []) if (WA_TPL[t.name]) tpl[t.name] = t.status;
  cfg.tpl = tpl; cfg.tplAt = Date.now();
  await db.doc(`waBot/${pid}`).set({ tpl, tplAt: cfg.tplAt }, { merge: true });
  return tpl;
}

/** Sends to a client: a free message inside the 24-hour window, else the template (if approved). -> "text" | "template" | "" */
async function waTell(pid, cfg, to, free, tpl) {
  const chat = (await db.doc(`waBot/${pid}/chats/${to}`).get()).data() || {};
  if (Date.now() - (chat.inAt || chat.at || 0) < 23.5 * 3600000) {
    const ok = free.buttons ? await waButtons(cfg, pid, to, free.text, free.buttons) : await waText(cfg, pid, to, free.text);
    if (ok) return "text";
  }
  if (!tpl) return "";
  let st = (cfg.tpl || {})[tpl.name];
  if (st !== "APPROVED") st = (await waTplStatus(pid, cfg, false))[tpl.name];
  if (st !== "APPROVED") return "";
  const comps = [{ type: "body", parameters: tpl.params.map((t) => ({ type: "text", text: waOne(t, 600) || "-" })) }];
  (tpl.payloads || []).forEach((p, i) => comps.push({ type: "button", sub_type: "quick_reply", index: String(i), parameters: [{ type: "payload", payload: p }] }));
  return (await waSend(cfg, pid, to, { type: "template", template: { name: tpl.name, language: { code: "he" }, components: comps } })) ? "template" : "";
}
const firstName = (n) => String(n || "").trim().split(/\s+/)[0] || "לקוח";

// The technician writes to the client from the ticket (app / web app): orgs/{org}/tickets/{id}/waOut/{m} {text, by, byName}.
exports.waOut = onDocumentCreated("orgs/{org}/tickets/{id}/waOut/{m}", async (ev) => {
  const ref = ev.data.ref, d = ev.data.data() || {}, org = ev.params.org, id = ev.params.id, now = Date.now();
  const tref = db.doc(`orgs/${org}/tickets/${id}`);
  const t = (await tref.get()).data();
  const to = waIntl(t && t.clientPhone);
  const bot = await waCfgOf(org, to, t && t.waPid);
  if (!t || !bot) return ref.update({ status: "nobot", at: now });
  if (!waMobile(to)) return ref.update({ status: "nophone", at: now });
  const text = String(d.text || "").trim().slice(0, 1500);
  if (!text) return ref.update({ status: "empty", at: now });
  const via = await waTell(bot.pid, bot.cfg, to, { text: "👷 " + (d.byName || "טכנאי") + ":\n" + text },
    { name: "onit_update", params: [firstName(t.clientName), t.title || "קריאת שירות", (d.byName ? d.byName + ": " : "") + text] });
  if (!via) return ref.update({ status: "window", phone: to, at: now });
  await db.doc(`waBot/${bot.pid}/chats/${to}`).set({ ticket: id, replyAt: now, ticketAt: now }, { merge: true });
  await tref.collection("notes").add({ text: "📤 " + (d.byName || "") + " ← ללקוח (וואטסאפ): " + text, time: now, by: "whatsapp", byName: "WhatsApp" });
  await tref.update({ updated: now, updatedBy: "whatsapp" });
  return ref.update({ status: "sent", via, at: now });
});

// Ticket status changes -> a short update to the client (tickets opened from the bot, or all tickets if chosen).
const WA_ST = { InProgress: "🔧 הקריאה בטיפול.", "In progress": "🔧 הקריאה בטיפול.", Waiting: "⏳ הקריאה ממתינה. נעדכן כשתתקדם.", "Waiting for client": "⏳ הקריאה ממתינה לתשובה או לפעולה מצדך – אפשר לענות כאן.",
  "Waiting for outsourcing": "⏳ הקריאה ממתינה לספק / לנותן שירות חיצוני. נעדכן כשתתקדם.",
  Closed: "✅ הקריאה טופלה ונסגרה. תודה! אם משהו עדיין לא תקין – כתבו כאן." };
async function waStatusNotify(org, id, before, after) {
  if (after.updatedBy === "whatsapp") return;
  const msgs = [];
  if (after.assigneeName && changed(before, after, "assigneeUid")) msgs.push("👷 הקריאה שובצה לטכנאי " + after.assigneeName + ".");
  if (changed(before, after, "status") && WA_ST[after.status]) msgs.push(WA_ST[after.status]);
  if (!msgs.length || !waMobile(after.clientPhone)) return;
  if (after.status === "Closed" && changed(before, after, "status")) {
    // closing from the app sends the client a summary through the bot: then no separate "closed" message
    await new Promise((r) => setTimeout(r, 25000));
    const recent = await db.collection(`orgs/${org}/tickets/${id}/waOut`).where("time", ">", Date.now() - 3 * 60000).limit(1).get().catch(() => null);
    if (recent && !recent.empty) { const i = msgs.indexOf(WA_ST.Closed); if (i >= 0) msgs.splice(i, 1); }
    if (!msgs.length) return;
  }
  const bot = await waCfgOf(org, waIntl(after.clientPhone), after.waPid);
  if (!bot || bot.cfg.notify === false) return;
  if (after.source !== "whatsapp" && !bot.cfg.notifyAll) return;
  const to = waIntl(after.clientPhone), title = after.title || "קריאת שירות", msg = msgs.join(" ");
  const via = await waTell(bot.pid, bot.cfg, to, { text: `עדכון לקריאה "${title}":\n${msgs.join("\n")}` },
    { name: "onit_update", params: [firstName(after.clientName), title, msg] });
  if (!via) return;
  const now = Date.now();
  await db.doc(`waBot/${bot.pid}/chats/${to}`).set({ ticket: id, replyAt: now, ticketAt: now }, { merge: true });
  await db.collection(`orgs/${org}/tickets/${id}/notes`).add({ text: "📤 עדכון נשלח ללקוח (וואטסאפ): " + msg, time: now, by: "whatsapp", byName: "WhatsApp" });
}

// Every evening: a reminder for tomorrow's meetings (linked to a ticket, or with a client from the clients list).
exports.waVisitRemind = onSchedule({ schedule: "0 18 * * *", timeZone: "Asia/Jerusalem" }, async () => {
  const bots = await db.collection("waBot").get();
  const tz = (ms) => new Date(new Date(ms).toLocaleString("en-US", { timeZone: "Asia/Jerusalem" }));
  const now = Date.now(), loc = tz(now), off = loc.getTime() - now;
  const day0 = new Date(loc.getFullYear(), loc.getMonth(), loc.getDate() + 1).getTime() - off, day1 = day0 + 86400000;
  for (const b of bots.docs) {
    const cfg = b.data(), pid = b.id, org = cfg.org;
    if (await orgOff(org)) continue;   // ⛔
    if (!org || cfg.on === false || cfg.remind === false) continue;
    const qs = await db.collection(`orgs/${org}/meetings`).where("start", ">=", day0).where("start", "<", day1).get().catch(() => null);
    for (const md of (qs ? qs.docs : [])) {
      const mt = md.data();
      if (mt.deleted || mt.extCopy || mt.noRemind) continue;
      let phone = "", name = mt.client || "", topic = mt.title || "ביקור", tid = "";
      const ln = mt.link || {};
      if (ln.kind === "ticket" && ln.cid) {
        const t = (await db.doc(`orgs/${org}/tickets/${ln.cid}`).get()).data();
        if (t && t.status !== "Closed") { phone = t.clientPhone; name = t.clientName || name; topic = t.title || topic; tid = ln.cid; }
      }
      if (!phone && name) {
        await waClient(org, "0");   // loads the clients list
        const c = ((waClients.get(org) || {}).list || []).find((x) => (x.n || "").trim() === name.trim());
        if (c) phone = c.ph;
      }
      if (!waMobile(phone)) continue;
      // 🤖🤖 several numbers in the organisation: only the client's own number reminds him (not once from each)
      const mine = await waCfgOf(org, waIntl(phone), tid ? ((await db.doc(`orgs/${org}/tickets/${tid}`).get()).get("waPid") || "") : "");
      if (mine && mine.pid !== pid) continue;
      try { await db.doc(`waBot/${pid}/sent/v_${md.id}_${day0}`).create({ at: now }); } catch (x) { continue; }
      const t = tz(mt.start), when = `מחר (יום ${"אבגדהוש"[t.getDay()]}' ${String(t.getDate()).padStart(2, "0")}/${String(t.getMonth() + 1).padStart(2, "0")}) בשעה ${String(t.getHours()).padStart(2, "0")}:${String(t.getMinutes()).padStart(2, "0")}`;
      const to = waIntl(phone);
      const via = await waTell(pid, cfg, to, { text: `שלום ${firstName(name)}, תזכורת: ביקור טכנאי בנושא "${topic}" מתוכנן ל${when}.`, buttons: [["v:ok:" + md.id, "✅ מאשר"], ["v:no:" + md.id, "📅 מועד אחר"]] },
        { name: "onit_visit", params: [firstName(name), topic, when], payloads: ["v:ok:" + md.id, "v:no:" + md.id] });
      if (via && tid) await db.collection(`orgs/${org}/tickets/${tid}/notes`).add({ text: "📤 נשלחה ללקוח תזכורת לביקור " + when, time: Date.now(), by: "whatsapp", byName: "WhatsApp" });
    }
  }
});

async function waVisitAnswer(cfg, pid, waId, who, ok, mid) {
  const org = cfg.org, now = Date.now();
  const mt = (await db.doc(`orgs/${org}/meetings/${mid}`).get()).data() || {};
  const ln = mt.link || {}, tid = ln.kind === "ticket" ? ln.cid || "" : "";
  const what = (mt.title || "הביקור") + (mt.start ? " " + new Date(mt.start).toLocaleString("he-IL", { timeZone: "Asia/Jerusalem", weekday: "short", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" }) : "");
  if (tid) {
    await db.collection(`orgs/${org}/tickets/${tid}/notes`).add({ text: ok ? "✅ הלקוח אישר בוואטסאפ את הביקור: " + what : "📅 הלקוח ביקש בוואטסאפ מועד אחר לביקור: " + what, time: now, by: "whatsapp", byName: "WhatsApp" });
    await db.doc(`orgs/${org}/tickets/${tid}`).update({ updated: now, updatedBy: "whatsapp" }).catch(() => {});
    await db.doc(`waBot/${pid}/chats/${waId}`).set({ ticket: tid, ticketAt: now, replyAt: now }, { merge: true });
  }
  await send(await admins(org, ""), (ok ? "✅ " : "📅 ") + (who || waId) + (ok ? " אישר את הביקור" : " מבקש מועד אחר"), what, tid ? { kind: "ticket", org, doc: tid } : { kind: "wa", org });
  return waText(cfg, pid, waId, ok ? "תודה, הביקור מאושר ✓" : "רשמתי. נחזור אליך לתיאום מועד חדש. אפשר לכתוב כאן מתי נוח לך.");
}

// A voice note from the client -> Hebrew text (Gemini on Vertex AI, like the other transcriptions).
// waVoiceWhy = why the last one was not transcribed, in words for the technician (shown in the ticket instead of a bare "not transcribed").
let waVoiceWhy = "";
async function waVoice(cfg, mediaId, org) {
  waVoiceWhy = "";
  try {
    const meta = await (await fetch(`${WA_API}/${mediaId}`, { headers: { Authorization: `Bearer ${cfg.token}` } })).json();
    if (!meta.url) { waVoiceWhy = "וואטסאפ לא מסר את קובץ ההקלטה"; console.error("waVoice no url", JSON.stringify(meta).slice(0, 200)); return ""; }
    const r = await fetch(meta.url, { headers: { Authorization: `Bearer ${cfg.token}` } });
    if (!r.ok) { waVoiceWhy = "הורדת ההקלטה מוואטסאפ נכשלה (" + r.status + ")"; console.error("waVoice download", r.status); return ""; }
    const buf = Buffer.from(await r.arrayBuffer());
    if (buf.length > 12e6) { waVoiceWhy = "ההקלטה ארוכה מדי לתמלול"; return ""; }
    const { token, project } = await gcpToken();
    const prompt = "Transcribe this WhatsApp voice message from a client of an IT service (mostly Hebrew; keep English technical terms as spoken) word for word. Write only the text, with no introduction. If there is no speech, answer only: [אין דיבור].";
    for (const model of GEMINI_MODELS) {
      const g = await fetch(`https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`, {
        method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
        body: JSON.stringify({ contents: [{ role: "user", parts: [{ inlineData: { mimeType: String(meta.mime_type || "audio/ogg").split(";")[0], data: buf.toString("base64") } }, { text: prompt }] }],
          generationConfig: { maxOutputTokens: 4096, temperature: 0.1 } }) });
      const j = await g.json();
      if (!g.ok) { waVoiceWhy = "שירות התמלול החזיר שגיאה (" + g.status + ")"; console.error("waVoice", model, g.status, JSON.stringify(j).slice(0, 200)); if (g.status === 404 || g.status === 400) continue; return ""; }
      const u = j.usageMetadata || {};
      try { costAdd(org, "transcribe", (u.promptTokenCount || 0) * GEM_IN + (u.candidatesTokenCount || 0) * GEM_OUT); } catch (x) { /* only a counter */ }
      const text = ((j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts) || []).map((x) => x.text || "").join("").trim();
      waVoiceWhy = text && !/^\[אין דיבור\]$/.test(text) ? "" : "לא זוהה דיבור בהקלטה";
      return /^\[אין דיבור\]$/.test(text) ? "" : text.slice(0, 3000);
    }
  } catch (e) { waVoiceWhy = waVoiceWhy || "תקלה בתמלול"; console.error("waVoice", e.message); }
  return "";
}

// The management page: create the two message templates in Meta (once) and read their approval status.
exports.waTemplates = onCall({ timeoutSeconds: 60 }, async (req) => {
  const own = await platformOwner();
  if (!req.auth || req.auth.uid !== own) throw new HttpsError("permission-denied", "platform");
  const pid = String((req.data || {}).pid || "").replace(/\D/g, "");
  const ref = db.doc(`waBot/${pid}`);
  const cfg = (await ref.get()).data();
  if (!cfg) throw new HttpsError("not-found", "pid");
  if ((req.data || {}).waba) cfg.waba = String(req.data.waba).replace(/\D/g, "");
  if (!cfg.waba) {   // the WhatsApp business account of this token
    const dj = await (await fetch(`${WA_API}/debug_token?input_token=${cfg.token}&access_token=${cfg.token}`)).json().catch(() => ({}));
    for (const g of ((dj.data || {}).granular_scopes || [])) if (g.scope === "whatsapp_business_management" && (g.target_ids || []).length) cfg.waba = String(g.target_ids[0]);
  }
  if (!cfg.waba) throw new HttpsError("failed-precondition", "waba");
  await ref.set({ waba: cfg.waba }, { merge: true });
  const have = await waTplStatus(pid, cfg, true);
  const made = {};
  if ((req.data || {}).create) for (const [name, t] of Object.entries(WA_TPL)) {
    if (have[name]) continue;
    const comps = [{ type: "BODY", text: t.body, example: { body_text: [t.ex] } }];
    if (t.btns) comps.push({ type: "BUTTONS", buttons: t.btns.map((x) => ({ type: "QUICK_REPLY", text: x })) });
    const r = await fetch(`${WA_API}/${cfg.waba}/message_templates`, { method: "POST", headers: { Authorization: `Bearer ${cfg.token}`, "content-type": "application/json" },
      body: JSON.stringify({ name, language: "he", category: "UTILITY", components: comps }) });
    const j = await r.json().catch(() => ({}));
    made[name] = r.ok ? (j.status || "PENDING") : "ERROR: " + ((j.error || {}).error_user_msg || (j.error || {}).message || r.status);
  }
  const tpl = await waTplStatus(pid, cfg, true);
  return { waba: cfg.waba, tpl, made };
});

// A call the phone did not answer (reported by the app: orgs/{org}/missed/{id} {phone, name, by}) -> a WhatsApp message from the bot.
exports.waMissed = onDocumentCreated("orgs/{org}/missed/{id}", async (ev) => {
  if (await orgOff(ev.params.org)) return;   // ⛔
  const ref = ev.data.ref, d = ev.data.data() || {}, org = ev.params.org, now = Date.now();
  const to = waIntl(d.phone);
  const bot = await waCfgOf(org, to);
  if (!bot || bot.cfg.missed === false) return ref.update({ status: "off" });
  if (!waMobile(to)) return ref.update({ status: "nophone" });
  try { await db.doc(`waBot/${bot.pid}/sent/miss_${to}_${Math.floor(now / (6 * 3600000))}`).create({ at: now }); } catch (x) { return ref.update({ status: "dup" }); }
  const biz = bot.cfg.name || "On IT", who = firstName(d.name && !/^[\d+\s-]+$/.test(d.name) ? d.name : "");
  const via = await waTell(bot.pid, bot.cfg, to,
    { text: `שלום${who !== "לקוח" ? " " + who : ""}, ראינו שהתקשרת ל${biz} ולא הספקנו לענות 🙏\nאפשר לכתוב כאן במה מדובר (גם בהודעה קולית), לפתוח קריאת שירות או לבקש שנחזור אליך.`,
      buttons: [["m:new", "🛠️ פתיחת קריאה"], ["m:human", "📞 שיחה חוזרת"], ["m:status", "📋 מצב קריאות"]] },
    { name: "onit_missed", params: [who, biz], payloads: ["m:new", "m:human"] });
  await db.doc(`waBot/${bot.pid}/chats/${to}`).set({ missedAt: now }, { merge: true });
  return ref.update({ status: via || "window", at: now });
});

// ------------------------------------------------------------------ 🛰️ monitoring: devices checked by the PC agent (internal network) or the cloud (public addresses)
// orgs/{org}/monDevices/{id}: { name, kind, host, port (0 = ping), client, site ("pc:<computer>" | "cloud"), on, st ("up"|"down"|"unknown"), since, at, ms, ticket }
const MON_KIND = { router: "נתב", switch: "מתג", ups: "UPS", camera: "מצלמה", nvr: "מקליט", server: "שרת", ap: "נקודת גישה", printer: "מדפסת", pc: "מחשב", other: "ציוד" };
const monName = (d) => `${MON_KIND[d.kind] || "ציוד"} ${d.name || d.host}`.trim();
const minutes = (ms) => { const m = Math.round(ms / 60000); return m < 60 ? m + " דק'" : Math.floor(m / 60) + " ש' " + (m % 60) + " דק'"; };

// 📲 The client of a monitored device (tellClient - chosen by the manager when the device was added) gets a WhatsApp message
// from the organization's bot when its ticket opens / when the device answers again. A reply continues on that ticket.
// 📲 who is told (notify, chosen per device): "me" = the managers (push), "client" = the client (WhatsApp), "both"; older devices: tellClient
const monToClient = (d) => d.notify ? d.notify === "client" || d.notify === "both" : !!d.tellClient;
const monToMe = (d) => d.notify !== "client";
async function monTellClient(org, dev, ticket, title, msg) {
  try {
    if (!monToClient(dev) || !ticket || !waMobile(dev.clientPhone)) return;
    const to = waIntl(dev.clientPhone), first = firstName(dev.client);
    const bot = await waCfgOf(org, to);
    if (!bot) return;
    const via = await waTell(bot.pid, bot.cfg, to, { text: `שלום ${first},\n${msg}` }, { name: "onit_update", params: [first, title, msg] });
    if (!via) return;
    const now = Date.now();
    await db.doc(`waBot/${bot.pid}/chats/${to}`).set({ ticket, replyAt: now, ticketAt: now }, { merge: true });
    await db.collection(`orgs/${org}/tickets/${ticket}/notes`).add({ text: "📤 הודעה נשלחה ללקוח (וואטסאפ): " + msg, time: now, by: "whatsapp", byName: "WhatsApp" });
  } catch (e) { console.error("monTellClient", e.message); }
}

// A device went down: a ticket opens by itself (the managers get the "new ticket" push); back up: a note on that ticket + a push.
/**
 * 🏷️ A device whose MAC is known: whose it is - the client card with that MAC gives an automatic name ("<client> - <role>"),
 * and the maker (by the MAC) goes in the model. Once per MAC (macNamed). A name typed by hand is left alone.
 */
const MAC_V = "#3";   // the naming rule's version: a device named by an older rule is looked at again
const macFmt = (k) => k.match(/.{2}/g).join(":");
/**
 * The card of a MAC: exactly, else another MAC of the same router - a router owns a block of 8 addresses (same first 5 bytes,
 * last byte but its low 3 bits): the table holds the label's MAC (D-Link: ...3 / ...B, ...2 / ...A), the network sees the WAN / LAN one.
 * Only when one owner has a MAC in that block. (Before #3: ±4 around it, which could reach the next router's block.)
 */
function macOwnerOf(owners, mac) {
  const k = macKeyOf(mac);
  if (owners[k]) return { o: owners[k], near: "" };
  if (k.length !== 12) return { o: null, near: "" };
  const base = k.slice(0, 10), last = parseInt(k.slice(10), 16), hits = [];
  for (let x = last & 0xF8; x <= (last | 7); x++) {
    if (x === last) continue;
    const kk = base + x.toString(16).toUpperCase().padStart(2, "0");
    if (owners[kk] && !hits.some((h) => h.o.name === owners[kk].name)) hits.push({ o: owners[kk], near: kk });
  }
  return hits.length === 1 ? hits[0] : { o: null, near: "" };
}
async function monMacName(ref, v, owners) {
  const up = { macNamed: v.mac + MAC_V }, cur = String(v.name || "").trim();
  const auto = !cur || cur === v.host || cur === v.autoName || /^ESP[_-]?[0-9A-F]{4,}$/i.test(cur) || (v.swName && cur === v.swName);
  const { o, near } = macOwnerOf(owners, v.mac);
  const nMacs = Object.keys(owners).length;
  // why the device got (or didn't get) a name - shown under it in the list
  up.macNote = o ? "👤 " + o.name + (near ? " (לפי MAC של אותו נתב " + macFmt(near) + ")" : "")
    : nMacs ? "לא נמצא כרטיס לקוח עם ה-MAC הזה (" + nMacs + " כתובות MAC בכרטיסים)" : "אין כתובות MAC בכרטיסי הלקוחות שבענן";
  if (auto && o) { const dev = (o.label || o.name) + " - " + (MON_KIND_HE[v.kind] || MON_KIND_HE.other); if (cur !== dev) { up.name = dev; up.autoName = dev; } }
  if (o && !o.net && !String(v.client || "").trim()) { up.client = o.name; up.clientPhone = o.phone; }
  if (!v.model && !/^.[26AE]/i.test(v.mac)) {
    const m = (await ouiMap()).get(macKeyOf(v.mac).slice(0, 6));
    if (m) up.model = String(m).slice(0, 60);
  }
  await ref.update(up);
  return !!up.name;
}

// Every 15 minutes: devices whose MAC was learned but not yet named (an agent writes only on a change, so the trigger may not see it).
exports.monMacNames = onSchedule({ schedule: "every 15 minutes", timeZone: "Asia/Jerusalem", timeoutSeconds: 300 }, async () => {
  const orgs = {};
  (await db.collectionGroup("monDevices").get()).forEach((d) => {
    const v = d.data();
    if (!v.mac || v.check === "fdb" || v.macNamed === v.mac + MAC_V) return;
    const org = d.ref.parent.parent.id;
    (orgs[org] = orgs[org] || []).push(d);
  });
  for (const [org, ds] of Object.entries(orgs)) {
    const owners = await macOwners(org).catch(() => ({}));
    let named = 0;
    for (const d of ds.slice(0, 400)) { try { if (await monMacName(d.ref, d.data(), owners)) named++; } catch (e) { console.error("monMacNames", e.message); } }
    console.log("monMacNames", org, ds.length, "checked,", named, "named,", Object.keys(owners).length, "MACs in cards");
  }
});

exports.monWatch = onDocumentWritten("orgs/{org}/monDevices/{id}", async (ev) => {
  if (await orgOff(ev.params.org)) return;   // ⛔
  await monWatchDev(ev);
  // 🧩 the switches without an address that are judged by this device; and this one, when it is such a switch and was changed
  const b = ev.data.before.exists ? ev.data.before.data() : null, a = ev.data.after.exists ? ev.data.after.data() : null;
  const org = ev.params.org, on = (x) => !!x && x.on !== false;
  if ((b || {}).st !== (a || {}).st || on(b) !== on(a)) await monBehindParents(org, ev.params.id).catch((e) => console.error("monBehind", e.message));
  if (a && a.check === "behind" && on(a) && (!b || b.check !== "behind" || !on(b) || JSON.stringify(b.behind || []) !== JSON.stringify(a.behind || [])))
    await monBehindSet(org, ev.data.after.ref).catch((e) => console.error("monBehind set", e.message));
});
/** a switch without an address: its state from the devices behind it. Written on a change, else once in 10 minutes ("checked at"). */
async function monBehindSet(org, ref) {
  const p = await ref.get(), v = p.exists ? p.data() : null;
  if (!v || v.check !== "behind" || v.on === false) return;
  const ids = (Array.isArray(v.behind) ? v.behind : []).filter((x) => typeof x === "string" && x && !x.includes("/") && x !== ref.id).slice(0, 48);
  const kids = ids.length ? (await db.getAll(...ids.map((i) => db.doc(`orgs/${org}/monDevices/${i}`)))).filter((x) => x.exists).map((x) => x.data()) : [];
  const r = behindState(kids), now = Date.now(), note = `${r.up}/${r.n}`;
  if (r.st === v.st && note === v.part && now - (v.at || 0) < 10 * 60000) return;
  await ref.update({ at: now, ms: 0, checker: "server", err: "", part: note, ...(r.st !== v.st ? { st: r.st, since: now } : {}) });
}
async function monBehindParents(org, id) {
  for (const p of (await db.collection(`orgs/${org}/monDevices`).where("behind", "array-contains", id).get()).docs) await monBehindSet(org, p.ref);
}

// 🔌 A Forti / switch that stopped giving its table: one ticket for it (its devices become "unknown", not "down"), one push when it is back.
const monSwRef = (org, d) => db.doc(`orgs/${org}/monSw/${monGroupId(`${d.site || ""}|${d.swHost || d.host || ""}`)}`);
async function monSwDown(org, before, d, now) {
  const ref = monSwRef(org, d), closed = (v) => !v || v.okAt || now - (v.downAt || 0) > 12 * 3600000;
  const cur = await ref.get();
  if (!closed(cur.exists ? cur.data() : null)) return;
  const fresh = db.collection(`orgs/${org}/tickets`).doc();
  const win = await db.runTransaction(async (t) => {
    const s = await t.get(ref), v = s.exists ? s.data() : null;
    if (!closed(v)) return null;
    // a ticket that is already open for it: its last one, or the one its devices shared before (they were marked "down" for this)
    let keep = "";
    for (const id of [v && v.ticket, before.st === "down" && before.err === "SNMP" ? before.ticket : ""].filter(Boolean)) {
      const k = await t.get(db.doc(`orgs/${org}/tickets/${id}`));
      if (k.exists && k.get("status") !== "Closed") { keep = id; break; }
    }
    t.set(ref, { site: d.site || "", host: d.swHost || d.host || "", downAt: now, okAt: 0, ticket: keep || fresh.id });
    return { keep };
  });
  if (!win) return;
  const host = d.swHost || d.host || "", what = monSwWhat(d), pc = String(d.site || "").replace(/^pc:/, "");
  const n = (await db.collection(`orgs/${org}/monDevices`).where("site", "==", d.site || "").get()).docs.filter((x) => x.get("check") === "fdb" && (x.get("swHost") || x.get("host")) === host).length;
  const title = `⚠️ ${what} לא עונה: ${host}`.slice(0, 80);
  const text = `${what} ${host} לא נותן את רשימת המכשירים למחשב הסוכן ${pc}.\n${n} מכשירים שנבדקים דרכו סומנו "לא ידוע": לא ידוע מה מצבם, וזה לא אומר שהם מנותקים.\n\nמה לבדוק: שהכתובת נכונה ונגישה מהמחשב הזה, ושהמשתמש והסיסמה לא השתנו. אם יש לו כתובת פנימית – אפשר להעביר אליה את המכשירים: ניטור ← סימון ← לחיצה ימנית ← "העבר ל-Forti אחר".\n\n— נפתח אוטומטית מהניטור —`;
  if (win.keep) {
    const t = db.doc(`orgs/${org}/tickets/${win.keep}`);
    await t.collection("notes").add({ text: "⚠️ " + text.split("\n\n")[0], time: now, by: "monitor", byName: "ניטור" });
    await t.update({ title, updated: now, updatedBy: "monitor", lastNote: `⚠️ ${what} ${host} לא עונה` });
    return;
  }
  await fresh.set({ title, description: text, status: "Open", priority: "Urgent", category: "רשת", clientName: "", clientPhone: "", clientAddress: "", equipment: `${what} ${host}`, mac: "", provider: "",
    outStatus: "", followupAt: 0, created: now, updated: now, updatedBy: "monitor", assigneeName: "", assigneeUid: "", source: "monitor", quiet: false });
}
async function monSwUp(org, d, now) {
  const ref = monSwRef(org, d), cur = await ref.get();
  if (!cur.exists || cur.get("okAt")) return;
  const win = await db.runTransaction(async (t) => { const s = await t.get(ref); if (!s.exists || s.get("okAt")) return null; t.update(ref, { okAt: now }); return s.data(); });
  if (!win) return;
  const msg = `✅ ${monSwWhat(d)} ${win.host} חזר לענות אחרי ${minutes(now - (win.downAt || now))}`;
  const t = db.doc(`orgs/${org}/tickets/${win.ticket}`);
  await t.collection("notes").add({ text: msg, time: now, by: "monitor", byName: "ניטור" }).catch(() => { });
  await t.update({ updated: now, updatedBy: "monitor" }).catch(() => { });
  await send(await admins(org, ""), msg, "המכשירים שנבדקים דרכו מתעדכנים.", { kind: "ticket", org, doc: win.ticket });
}

async function monWatchDev(ev) {
  const before = ev.data.before.exists ? ev.data.before.data() : null;
  const after = ev.data.after.exists ? ev.data.after.data() : null;
  // 🏷️ a MAC learned later (the agent PC fills it from its ARP table): name it by the client card with that MAC
  if (after && after.mac && after.check !== "fdb" && after.macNamed !== after.mac + MAC_V)
    await monMacName(ev.data.after.ref, after, await macOwners(ev.params.org).catch(() => ({}))).catch((e) => console.error("monWatch mac name", e.message));
  // 🏷️ a device that names itself like a computer (DESKTOP-..., ...-PC, iPhone) and still has the default kind: it is a computer
  if (after) { const nk = DEV_INV.kindFix(after, null); if (nk) await ev.data.after.ref.update({ kind: nk, kindBy: "auto" }).catch((e) => console.error("kindFix", e.message)); }
  // 🔬 added without a MAC, and the agent has now learned it: the first investigation
  if (after && after.inv === "wait" && macKeyOf(after.mac).length === 12)
    await devInvAsk(ev.params.org, ev.params.id, after, "first").catch((e) => console.error("devInv first", e.message));
  if (!after || !before || before.st === after.st) return;
  const org = ev.params.org, now = Date.now(), name = monName(after);
  // 📊 the device's history (the disconnections report): every change of state, with what it was before and since when
  await db.collection(`orgs/${org}/monEvents`).add({
    dev: ev.params.id, name: after.name || after.host || "", kind: after.kind || "", host: after.host || "", mac: String(after.mac || "").toUpperCase(),
    client: after.client || "", clientPhone: after.clientPhone || "", site: after.site || "", check: after.check || "",
    from: before.st || "", to: after.st || "", at: after.since || now, prevSince: before.since || 0, err: after.err || "", ms: after.ms || 0, base: after.base || 0,
  }).catch((e) => console.error("monEvents", e.message));
  // 💤 "away": a computer / a phone that does not answer is off or not there - not a fault. No ticket, no push, nothing to the
  // client; one that was "down" (its kind was corrected meanwhile) gets a closing note in its ticket instead of "it is back".
  if (after.st === "away") {
    if (before.st === "down" && after.ticket)
      await db.collection(`orgs/${org}/tickets/${after.ticket}/notes`).add({ text: "💤 המכשיר הוא מחשב / טלפון: כשהוא לא עונה הוא כבוי או לא ברשת – זו לא תקלה. מעכשיו הוא מסומן \"לא מחובר\" בלי קריאה ובלי התראה.", time: now, by: "monitor", byName: "ניטור" }).catch(() => { });
    return;
  }
  // 🔌 the Forti / switch it is read from does not answer: one ticket for that Forti, nothing about the device itself
  if (isBlind(after)) return monSwDown(org, before, after, now);
  if (isBlind(before)) {   // it answers again: this device is as it was, or it really went down meanwhile (a fault like any other)
    await monSwUp(org, after, now).catch((e) => console.error("monSwUp", e.message));
    if (after.st !== "down") return;
  }
  // 🧩 a switch judged by the devices behind it that became "unknown" (they were paused / removed): it did not come back
  if (after.st === "unknown") return;
  // a device that has never answered (just added, its first check says "down") is not a new fault: no ticket, no push,
  // nothing to the client. Adding a list of addresses that are not connected opened a ticket for each one.
  if (after.st === "down" && (!before.st || before.st === "unknown") && !isBlind(before)) return;
  if (after.st === "down") {
    // 🧩 a shared fault: devices behind the same switch port going down together get ONE ticket
    const grp = await monGroupJoin(org, ev.params.id, after, now).catch((e) => { console.error("monGroup", e.message); return null; });
    if (grp && grp.joined) return;
    if (after.ticket) {
      const t = await db.doc(`orgs/${org}/tickets/${after.ticket}`).get();
      if (t.exists && t.get("status") !== "Closed") {
        await t.ref.collection("notes").add({ text: "🔴 הציוד שוב לא מגיב (" + (after.host || "") + ")", time: now, by: "monitor", byName: "ניטור" });
        await t.ref.update(monToMe(after) ? { updated: now, updatedBy: "monitor", lastNote: "🔴 " + name + " שוב לא מגיב" } : { updated: now, updatedBy: "monitor" });
        return;
      }
    }
    const ref = grp && grp.first ? db.doc(`orgs/${org}/tickets/${grp.first}`) : db.collection(`orgs/${org}/tickets`).doc();
    await ref.set({
      title: ("🔴 לא מגיב: " + name).slice(0, 80),
      description: `הניטור זיהה שהציוד לא מגיב.\nציוד: ${name}\n` + (after.check === "behind" ? `סוויץ' בלי כתובת: כל הנתבים שמאחוריו לא מגיבים.\n` : after.check === "fdb" ? `MAC: ${after.mac || ""} (בסוויץ' ${after.host}${after.swPort ? ", " + after.swPort : ""})\n` : `כתובת: ${after.host}\n`) +
        (after.err ? `לא עונה: ${after.err === "MAC" ? "הכתובת נעלמה מטבלת ה-MAC של הסוויץ'" : after.err === "SNMP" ? (String(after.swComm || "").startsWith("ssh:") ? "ה-Forti לא נותן את טבלת ה-MAC (לא עונה, או שהסיסמה השתנתה)" : "הסוויץ' לא עונה ב-SNMP") : after.err}\n` : "") +
        `נבדק מ: ${after.site === "cloud" ? "הענן" : "המחשב " + String(after.site || "").replace(/^pc:/, "")}\nמאז: ${new Date(after.since || now).toLocaleString("he-IL", { timeZone: "Asia/Jerusalem" })}\n\n— נפתח אוטומטית מהניטור —`,
      status: "Open", priority: "Urgent", category: "רשת", clientName: after.client || "", clientPhone: after.clientPhone || "", clientAddress: "",
      equipment: name, mac: "", provider: "", outStatus: "", followupAt: 0, created: now, updated: now, updatedBy: "monitor",
      assigneeName: "", assigneeUid: "", source: "monitor", monDevice: ev.params.id, quiet: !monToMe(after),
    });
    await ev.data.after.ref.set({ ticket: ref.id }, { merge: true });
    if (after.err !== "SNMP")   // the switch itself not answering is not the client's line
      await monTellClient(org, after, ref.id, "ניתוק מהרשת", "מערכת הניטור זיהתה שהחיבור שלך לרשת לא מגיב. נפתחה קריאת שירות ואנחנו בודקים. אפשר להשיב כאן.");
  } else if (after.st === "slow" && before.st === "up") {
    // 🟠 slow: a push only (no ticket) - the usual time and now
    if (monToMe(after)) await send(await admins(org, ""), "🟠 איטי: " + name, [after.client, after.host, `${after.ms}ms` + (after.base ? ` (בדרך כלל ${after.base}ms)` : "")].filter(Boolean).join(" • "),
      { kind: "monitor", org });
  } else if (after.st === "up" && before.st === "slow") {
    if (before.since && now - before.since > 10 * 60000 && monToMe(after))   // a short slow spell ends quietly
      await send(await admins(org, ""), "✅ חזר לקצב רגיל: " + name, [after.client, "היה איטי " + minutes(now - before.since)].filter(Boolean).join(" • "), { kind: "monitor", org });
  } else if (after.st !== "down" && before.st === "down") {
    const down = before.since ? now - before.since : 0;
    if (after.ticket) {
      const t = db.doc(`orgs/${org}/tickets/${after.ticket}`);
      await t.collection("notes").add({ text: "✅ הציוד חזר להגיב" + (down ? " אחרי " + minutes(down) : ""), time: now, by: "monitor", byName: "ניטור" }).catch(() => { });
      await t.update({ updated: now, updatedBy: "monitor" }).catch(() => { });
      if (before.err !== "SNMP") await monTellClient(org, after, after.ticket, "החיבור חזר", "החיבור שלך לרשת חזר לפעול. אם משהו עדיין לא תקין – אפשר להשיב כאן.");
    }
    // 🔬 back after a fault: investigated again, once (what changed - firmware, address, who is behind it - goes into the ticket)
    if (before.err !== "SNMP" && after.check !== "behind" && DEV_INV.afterFault(after, now))
      await devInvAsk(org, ev.params.id, after, "fault", after.ticket ? { ticket: after.ticket } : null).catch((e) => console.error("devInv fault", e.message));
    if (monToMe(after)) await send(await admins(org, ""), "✅ חזר לפעול: " + name, [after.client, after.host, down ? "לא הגיב " + minutes(down) : ""].filter(Boolean).join(" • "),
      after.ticket ? { kind: "ticket", org, doc: after.ticket } : { kind: "monitor", org });
  }
}

// ------------------------------------------------------------------ 🧩 shared faults (one ticket for a switch port / a shared switch)
// Devices that hang on the same place: followed by MAC - the same switch and port (a members' shared switch is one port of the
// central switch); others - the same "switch / port" written in their network-table record. When a second device of a place goes
// down within 15 minutes of the first, it joins the first one's ticket: the title becomes "shared fault (N)", one note per device,
// and the managers get one push for the group instead of a new ticket each.
/** 📡 a network-table record by MAC; ✔ or by another MAC of the same router confirmed by a manager (macAlias/{MAC} = {to}) */
async function netRecOf(org, k) {
  if (String(k || "").length !== 12) return null;
  const r = await db.doc(`orgs/${org}/netRecs/${k}`).get().catch(() => null);
  if (r && r.exists) return r;
  const a = await db.doc(`orgs/${org}/macAlias/${k}`).get().catch(() => null);
  const t = a && a.exists ? macKeyOf(a.get("to")) : "";
  return t.length === 12 ? await db.doc(`orgs/${org}/netRecs/${t}`).get().catch(() => null) : null;
}
const MON_GROUP_MIN = 15 * 60000;
/** a device followed on a Forti (read over SSH / HTTPS, "ssh:<user>") or on a switch over SNMP */
const monSwWhat = (d) => String(d.swComm || "").startsWith("ssh:") ? "ה-Forti" : "הסוויץ'";
async function monGroupKey(org, id, d) {
  const site = String(d.site || "");
  // 🧩 a switch without an address and the devices chosen as behind it: one place
  if (d.check === "behind") return { key: `behind|${id}`, where: `סוויץ' ${String(d.name || "").slice(0, 50)}` };
  const up = await db.collection(`orgs/${org}/monDevices`).where("behind", "array-contains", id).limit(1).get();
  if (!up.empty && up.docs[0].get("check") === "behind") return { key: `behind|${up.docs[0].id}`, where: `סוויץ' ${String(up.docs[0].get("name") || "").slice(0, 50)}` };
  // the switch / Forti itself does not give its MAC table (agent 1.9.15 reports it as "SNMP"): every device read from it, on
  // any port, is one fault of that switch - one ticket, not one per device
  if (d.check === "fdb" && d.host && d.err === "SNMP") return { key: `${site}|${d.host}|SNMP`, where: `${monSwWhat(d)} ${d.host} (לא נותן את טבלת ה-MAC)` };
  if (d.check === "fdb" && d.host && d.swPort) return { key: `${site}|${d.host}|${d.swPort}`, where: `סוויץ' ${d.host} פורט ${d.swPort}` };
  const k = macKeyOf(d.mac);
  if (k.length !== 12) return null;
  const r = await netRecOf(org, k);
  if (!r || !r.exists) return null;
  const f = (r.get("f") || []).filter((x) => /סוויץ|switch|פורט|port|פנל|panel/i.test(String(x.h || "")) && String(x.v || "").trim());
  if (!f.length) return null;
  const where = f.map((x) => `${x.h} ${String(x.v).trim()}`).join(", ");
  return { key: `${site}|nr|` + f.map((x) => String(x.v).trim().toLowerCase()).join("|"), where };
}
const monGroupId = (key) => require("crypto").createHash("sha1").update(key).digest("hex").slice(0, 20);
/**
 * A device that went down: { joined } - it was added to a fresh group's open ticket; { first: ticketId } - it is the first of its
 * place and must open the ticket with that id; null - it belongs to no place. The first one takes the place in the same
 * transaction: devices that fall in the same minute used to find no group each, and each opened a ticket of its own.
 */
async function monGroupJoin(org, id, d, now) {
  const g = await monGroupKey(org, id, d);
  if (!g) return null;
  const ref = db.doc(`orgs/${org}/monGroups/${monGroupId(g.key)}`), fresh = db.collection(`orgs/${org}/tickets`).doc();
  const joined = await db.runTransaction(async (t) => {
    const s = await t.get(ref);
    const v = s.exists ? s.data() : null;
    if (v && v.ticket && now - (v.at || 0) <= MON_GROUP_MIN) {
      const tk = await t.get(db.doc(`orgs/${org}/tickets/${v.ticket}`));
      if (tk.exists ? tk.get("status") !== "Closed" : now - (v.openedAt || 0) < 60000) {   // not written yet: its first device is opening it now
        const devs = Array.from(new Set([...(v.devs || []), id])), names = Array.from(new Set([...(v.names || []), monName(d)]));
        t.set(ref, { devs, at: now, names: names.slice(0, 40) }, { merge: true });
        return { ticket: v.ticket, n: devs.length, where: v.where || g.where, names };
      }
    }
    // the first: with its own ticket when that is still open, else a new one
    const own = d.ticket ? await t.get(db.doc(`orgs/${org}/tickets/${d.ticket}`)) : null;
    const ticket = own && own.exists && own.get("status") !== "Closed" ? d.ticket : fresh.id;
    t.set(ref, { key: g.key, where: g.where, ticket, devs: [id], names: [monName(d)], at: now, openedAt: now });
    return { first: ticket };
  });
  if (joined.first) return joined;
  for (let k = 0; k < 10 && !(await db.doc(`orgs/${org}/tickets/${joined.ticket}`).get()).exists; k++) await new Promise((r) => setTimeout(r, 1000));
  const name = monName(d), tref = db.doc(`orgs/${org}/tickets/${joined.ticket}`);
  await tref.collection("notes").add({ text: `🔴 גם ${name} לא מגיב${d.client ? " (" + d.client + ")" : ""} – כנראה תקלה משותפת ב${joined.where}`, time: now, by: "monitor", byName: "ניטור" });
  await tref.update({ title: `🧩 תקלה משותפת (${joined.n}): ${joined.where}`.slice(0, 80), priority: "Urgent", updated: now, updatedBy: "monitor",
    description: `הניטור זיהה ש-${joined.n} מכשירים באותו מקום הפסיקו להגיב בתוך דקות – כנראה הבעיה בסוויץ' / בסיב / בחשמל שם, ולא אצל כל לקוח.\nמקום: ${joined.where}\nמכשירים: ${joined.names.join(", ")}\n\n— נפתח אוטומטית מהניטור —` });
  await db.doc(`orgs/${org}/monDevices/${id}`).set({ ticket: joined.ticket }, { merge: true });
  if (joined.n === 2 && monToMe(d)) await send(await admins(org, ""), `🧩 תקלה משותפת: ${joined.where}`, `${joined.names.join(", ")} לא מגיבים – כנראה הסוויץ' / הסיב שם`, { kind: "ticket", org, doc: joined.ticket });
  if (d.err !== "SNMP") await monTellClient(org, d, joined.ticket, "תקלה באזור", "מערכת הניטור זיהתה תקלה בתשתית הרשת באזור שלך (לא רק אצלך). נפתחה קריאת שירות ואנחנו מטפלים. אפשר להשיב כאן.");
  return { joined: true };
}
/** One check from the cloud: a TCP connection (the cloud cannot ping). */
function monTcp(host, port) {
  return new Promise((res) => {
    const t0 = Date.now();
    const s = require("net").connect({ host, port: port || 443, timeout: 4000 });
    const done = (ok, err) => { s.destroy(); res({ ok, ms: ok ? Date.now() - t0 : 0, err: err || "" }); };
    s.on("connect", () => done(true));
    s.on("timeout", () => done(false, "timeout"));
    s.on("error", (e) => done(false, e.code || "error"));
  });
}

/** Checks the org's cloud devices (all, or the ones asked for); down only after `need` failures in a row (now: two quick tries). */
async function monCloudCheck(org, ids, need) {
  const q = await db.collection(`orgs/${org}/monDevices`).where("site", "==", "cloud").get();
  const now = Date.now();
  for (const d of q.docs) {
    const v = d.data();
    if (v.on === false || !v.host || v.check === "behind" || (ids && !ids.includes(d.id))) continue;
    // the cloud cannot ping: every chosen port (none chosen: 443); down when any of them fails twice
    const ports = (Array.isArray(v.ports) && v.ports.length ? v.ports : [Number(v.port) || 443]).slice(0, 12);
    const bad = [];
    let ms = 0;
    for (const p of ports) {
      let x = await monTcp(v.host, Number(p));
      if (!x.ok) { await new Promise((w) => setTimeout(w, 1500)); x = await monTcp(v.host, Number(p)); }
      if (x.ok) ms = ms || x.ms; else bad.push(String(p));
    }
    const r = { ok: !bad.length, ms, err: bad.join(", ") };
    const fails = r.ok ? 0 : (v.fails || 0) + 1;
    const st = r.ok ? "up" : fails >= need ? "down" : (v.st || "unknown");
    const upd = { at: now, ms: r.ms, checker: "cloud", fails, err: r.err };
    if (st !== v.st) { upd.st = st; upd.since = now; }
    await d.ref.set(upd, { merge: true });
  }
}

// "check now" from any screen: the cloud checks its devices at once (the PC agent answers the same request by itself)
exports.monReqRun = onDocumentCreated("orgs/{org}/monReq/{id}", async (ev) => {
  const r = ev.data.data() || {};
  await monCloudCheck(ev.params.org, r.dev && r.dev !== "all" ? [r.dev] : null, 1);
  if (r.dev && r.dev !== "all" && !String(r.dev).includes("/")) await monBehindSet(ev.params.org, db.doc(`orgs/${ev.params.org}/monDevices/${r.dev}`)).catch((e) => console.error("monBehind now", e.message));
  await ev.data.ref.set({ cloudAt: Date.now() }, { merge: true });
});

// every 5 minutes: the cloud devices; and a PC agent that stopped reporting (its devices are no longer checked) → the managers hear
exports.monTick = onSchedule({ schedule: "every 5 minutes", timeZone: "Asia/Jerusalem" }, async () => {
  const now = Date.now();
  const orgs = await db.collection("orgs").get();
  for (const o of orgs.docs) {
    if (o.get("suspended") === true) continue;   // ⛔ stopped by the platform
    const any = await o.ref.collection("monDevices").limit(1).get();
    if (any.empty) continue;
    await monCloudCheck(o.id, null, 2).catch((e) => console.error("monCloud", o.id, e.message));
    for (const x of (await o.ref.collection("monDevices").where("check", "==", "behind").get()).docs) await monBehindSet(o.id, x.ref).catch((e) => console.error("monBehind tick", e.message));
    // 🩺 a bot's router diagnosis that got stuck (agent PC went off mid-way): ends as failed after 8 minutes
    for (const x of (await o.ref.collection("routerDiag").where("src", "==", "whatsapp").get().catch(() => ({ docs: [] }))).docs)
      if (x.get("state") === "approve" && now - (x.get("at") || 0) > 2 * 3600000) await x.ref.update({ state: "declined", declineWhy: "לא אושר תוך שעתיים" }).catch(() => { });
      else if (["ask", "ready", "collecting", "analyzing"].includes(x.get("state")) && now - (x.get("at") || 0) > 8 * 60000 && now - (x.get("approvedAt") || x.get("at") || 0) > 8 * 60000 && now - (x.get("at") || 0) < 6 * 3600000)
        await x.ref.update({ state: "err", err: "מחשב הסוכן לא השלים את הבדיקה", logins: admin.firestore.FieldValue.delete() }).catch(() => { });
    // 🔬 an investigation the agent PC took and did not finish within 15 minutes: the logins leave the cloud. One that waited
    // a day in the queue (the agent PC is off) ends too.
    for (const x of (await o.ref.collection("devInv").where("state", "in", ["queued", "take", "ready", "collecting"]).get().catch(() => ({ docs: [] }))).docs)
      if (x.get("state") === "queued" ? now - (x.get("at") || 0) > 24 * 3600000 : now - (x.get("takeAt") || x.get("agentAt") || x.get("at") || 0) > 15 * 60000) {
        // taken and not finished (the agent PC was restarted / updated in the middle): back to the queue, twice at most - then it fails
        if (x.get("state") !== "queued" && (x.get("tries") || 0) < 2) {
          await x.ref.update({ state: "queued", tries: (x.get("tries") || 0) + 1, logins: admin.firestore.FieldValue.delete(), takeAt: admin.firestore.FieldValue.delete() }).catch(() => { });
          continue;
        }
        await x.ref.update({ state: "err", err: "מחשב הסוכן לא השלים את התחקור", logins: admin.firestore.FieldValue.delete() }).catch(() => { });
        if (x.get("reason") === "first" && x.get("dev")) await o.ref.collection("monDevices").doc(x.get("dev")).update({ inv: "missed" }).catch(() => { });
      }
    const ag = await o.ref.collection("monAgents").get();
    for (const a of ag.docs) {
      const v = a.data();
      if (!v.at || !v.n) continue;
      if (now - v.at > 15 * 60000 && !v.alertedAt) {
        await send(await admins(o.id, ""), "🖥️ סוכן הניטור לא מדווח: " + (v.name || a.id),
          "דיווח אחרון: " + new Date(v.at).toLocaleTimeString("he-IL", { hour: "2-digit", minute: "2-digit", timeZone: "Asia/Jerusalem" }) + ". " + v.n + " מכשירים לא נבדקים – המחשב כבוי, בלי רשת, או ש-On IT לא רץ בו.", { kind: "monitor", org: o.id });
        await a.ref.set({ alertedAt: now }, { merge: true });
      } else if (now - v.at < 5 * 60000 && v.alertedAt) {
        await send(await admins(o.id, ""), "✅ סוכן הניטור חזר: " + (v.name || a.id), "הבדיקות ממשיכות.", { kind: "monitor", org: o.id });
        await a.ref.set({ alertedAt: 0 }, { merge: true });
      }
    }
  }
});

// ------------------------------------------------------------------ 🤖 identifying the devices of a network scan
// The PC agent writes orgs/{org}/monScans/{pc} with each device's fingerprint (MAC, name, open ports, web page title /
// Server, SSH banner). Here: the maker from the MAC (the IEEE list), then the AI names what each device probably is.
let OUI = null;
let OUI_FAIL = 0;
async function ouiMap() {
  if (OUI) return OUI;
  if (Date.now() - OUI_FAIL < 3600000) return new Map();
  try {
    const r = await fetch("https://standards-oui.ieee.org/oui/oui.csv", { headers: { "User-Agent": "Mozilla/5.0 (OnIT)" } });
    const t = await r.text();
    const m = new Map();
    for (const line of t.split("\n")) {
      const x = line.match(/^MA-L,([0-9A-F]{6}),(?:"([^"]*)"|([^,]*))/);
      if (x) m.set(x[1], (x[2] || x[3] || "").trim());
    }
    if (m.size > 1000) OUI = m; else { OUI_FAIL = Date.now(); console.error("oui: got " + m.size + " rows, status " + r.status); }
    return m;
  } catch (e) { OUI_FAIL = Date.now(); console.error("oui", e.message); return new Map(); }
}
const MON_KINDS = ["router", "switch", "ap", "ups", "camera", "nvr", "server", "pc", "printer", "other"];

// 👤 MAC addresses written in the clients' cards (in any field): a scanned device with that MAC belongs to that client.
// Accepted: AA:BB:CC:DD:EE:FF, AA-BB-..., AABB.CCDD.EEFF, and 12 hex digits in a row that include a letter.
const MAC_IN_TEXT = /(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{4}\.){2}[0-9A-Fa-f]{4}|(?<![0-9A-Za-z])(?=[0-9]*[A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Za-z])/g;
const macKeyOf = (m) => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
// the device's role in its name: "<client> - נתב"
const MON_KIND_HE = { router: "נתב", switch: "מתג", ap: "נקודת גישה", ups: "UPS", camera: "מצלמה", nvr: "מקליט", server: "שרת", pc: "מחשב", printer: "מדפסת", other: "רכיב" };
// the client's full name: the name column, and the family-name field of the card when the name column holds the first name only
function clientFullName(v) {
  const n = String(v.n || "").trim();
  const fam = (Array.isArray(v.f) ? v.f : []).find((x) => x && /משפחה|family|surname|last ?name/i.test(String(x.h || "")) && String(x.v || "").trim());
  const f = fam ? String(fam.v).trim() : "";
  return (f && !n.includes(f) ? n + " " + f : n).slice(0, 100);
}
async function macOwners(org) {
  const map = {};
  const qs = await db.collection(`orgs/${org}/clients`).get();
  qs.forEach((d) => {
    const v = d.data() || {}, name = String(v.n || "").trim();
    if (!name) return;
    const texts = [v.n, v.ad, v.k, ...(Array.isArray(v.f) ? v.f.map((x) => x && x.v) : v.f && typeof v.f === "object" ? Object.values(v.f) : [])];
    for (const t of texts) for (const m of String(t == null ? "" : t).match(MAC_IN_TEXT) || []) {
      const k = macKeyOf(m);
      if (k.length === 12 && !map[k]) map[k] = { name: name.slice(0, 100), phone: String(v.ph || "").slice(0, 30), label: clientFullName(v) };
    }
  });
  // 🗺️ the router maps (routerMap/{MAC}: the residents sharing the router) - before the network table
  try {
    (await db.collection(`orgs/${org}/routerMap`).select("owner", "share").get()).forEach((d) => {
      const v = d.data() || {}, owner = String(v.owner || "").trim();
      if (!owner || map[d.id]) return;
      map[d.id] = { name: owner.slice(0, 100), phone: "", label: (owner + (v.share ? " · 🗺️ " + v.share : "")).slice(0, 100), net: true };
    });
  } catch (e) { console.error("macOwners routerMap", e.message); }
  // 📡 the network table (netRecs/{MAC}: owner, house) - for a MAC that no client card has
  try {
    (await db.collection(`orgs/${org}/netRecs`).select("owner", "house", "share").get()).forEach((d) => {
      const v = d.data() || {}, owner = String(v.owner || "").trim();
      if (!owner || map[d.id]) return;
      map[d.id] = { name: owner.slice(0, 100), phone: "", label: (owner + (v.house ? " · בית " + v.house : "") + (v.share ? " · 🗺️ " + v.share : "")).slice(0, 100), net: true };
    });
  } catch (e) { console.error("macOwners netRecs", e.message); }
  // ✔ another MAC of a router, confirmed by a manager: the owner of the table's MAC
  try {
    (await db.collection(`orgs/${org}/macAlias`).get()).forEach((d) => { const t = macKeyOf(d.get("to")); if (!map[d.id] && map[t]) map[d.id] = map[t]; });
  } catch (e) { console.error("macOwners macAlias", e.message); }
  return map;
}

exports.monIdentify = onDocumentWritten({ document: "orgs/{org}/monScans/{pc}", timeoutSeconds: 300, memory: "512MiB" }, (ev) =>
  costCtx.run({ org: ev.params.org, kind: "monIdentify" }, async () => {
    const after = ev.data.after.exists ? ev.data.after.data() : null;
    if (!after || !Array.isArray(after.hosts) || !after.hosts.length || (after.identAt || 0) >= (after.at || 0)) return;
    const org = ev.params.org;
    const oui = await ouiMap();
    const hosts = after.hosts.map((h) => {
      const mac = String(h.mac || "").toUpperCase();
      const random = /^.[26AE]/.test(mac);   // a private (random) MAC - phones / laptops
      return { ...h, vendor: mac ? (random ? "" : oui.get(mac.replace(/[^0-9A-F]/g, "").slice(0, 6)) || "") : "", randomMac: random };
    });
    let ai = {};
    const key = process.env.ANTHROPIC_API_KEY;
    // the org's daily AI limit (one request per scan)
    const day = ilDay();
    const cnt = db.doc(`orgs/${org}/meta/ai_${day}`);
    const limit = await aiLimitOf(org);
    const ok = key && await db.runTransaction(async (t) => {
      const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
      if (n >= limit) return false;
      t.set(cnt, { n: n + 1, day }, { merge: true });
      return true;
    });
    if (ok) {
      const list = hosts.filter((h) => !h.me && !h.switcher).slice(0, 254).map((h) => ({
        ip: h.ip, maker: h.vendor || (h.randomMac ? "(random MAC - phone/laptop)" : ""), name: h.name || "", ports: h.ports || [],
        web: h.fp && h.fp.http ? [h.fp.http.title, h.fp.http.server, h.fp.http.realm, h.fp.http.loc].filter(Boolean).join(" | ") : "",
        ssh: (h.fp && h.fp.ssh) || "", ftp: (h.fp && h.fp.ftp) || "",
        model: h.fp && h.fp.model ? [h.fp.model.maker, h.fp.model.model, h.fp.model.fw && "fw " + h.fp.model.fw, "(" + h.fp.model.src + ")"].filter(Boolean).join(" ") : "",
      }));
      const prompt = `You identify devices found in a network scan of a small business / kibbutz office network in Israel, for an IT technician.
For each device: what it most probably is, from the MAC maker, the host name, the open ports, the web page (title | Server header | login realm | redirect), banners, and "model" (read from the device itself: D-Link HNAP / UPnP / its login page - trust it).
Devices:
${JSON.stringify(list)}
For each ip return: "kind" - one of ${MON_KINDS.join(", ")}; "brand" and "model" if you can tell (else ""); "label" - a short Hebrew description for the technician, like "מצלמת Hikvision", "נתב MikroTik", "מדפסת HP LaserJet", "טלפון / מחשב נייד (MAC אקראי)"; "sure" - 0 to 1.
Do not invent models: only when the data shows them. Return only JSON in <json></json>: {"<ip>": {"kind":"","brand":"","model":"","label":"","sure":0.0}}`;
      try {
        const r = await fetch("https://api.anthropic.com/v1/messages", {
          method: "POST",
          headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
          body: JSON.stringify({ model: AI_MODEL, max_tokens: 12000, messages: [{ role: "user", content: prompt }] }),
        });
        const j = await r.json();
        const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
        const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
        ai = JSON.parse(m ? m[1] : "{}") || {};
      } catch (e) { console.error("monIdentify ai", e.message); }
    }
    const c = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
    const out = hosts.map((h) => {
      // ⚡ a Switcher device identified itself (its own broadcast, with the name from the Switcher app): no guess needed
      if (h.switcher) {
        return { ...h, vendor: "Switcher", ai: { kind: "other", brand: "", model: c(h.switcher.model, 60),
          label: c("⚡ " + (h.switcher.model || "Switcher") + (h.switcher.name ? " · " + h.switcher.name : ""), 80), sure: 1 } };
      }
      const a = ai[h.ip];
      if (!a) return h;
      return { ...h, ai: { kind: MON_KINDS.includes(a.kind) ? a.kind : "other", brand: c(a.brand, 40), model: c(a.model, 60), label: c(a.label, 80),
        sure: Math.max(0, Math.min(1, Number(a.sure) || 0)) } };
    });
    // 👤 whose device it is: its MAC is written in a client's card
    const owners = await macOwners(org).catch((e) => { console.error("monIdentify owners", e.message); return {}; });
    for (let i = 0; i < out.length; i++) {
      const h = out[i], o = h.mac && owners[macKeyOf(h.mac)];
      if (!o) continue;
      // dev = the name the device gets: "<client> - <its role>" (a Switcher device: its name in the Switcher app)
      const role = h.switcher && h.switcher.name ? c(h.switcher.name, 40) : MON_KIND_HE[(h.ai && h.ai.kind) || h.kind] || MON_KIND_HE.other;
      out[i] = { ...h, owner: { ...o, dev: (o.label || o.name) + " - " + role } };
    }
    await ev.data.after.ref.set({ hosts: out, identAt: Date.now(), identAi: !!ok }, { merge: true });
    // devices already monitored from this PC with no client yet: the client of the card (and its name, when the device has only an automatic name)
    try {
      const own = out.filter((h) => h.owner && h.ip);
      if (own.length) {
        const snap = await db.collection(`orgs/${org}/monDevices`).where("site", "==", "pc:" + ev.params.pc).get();
        const batch = db.batch();
        let n = 0;
        for (const d of snap.docs) {
          const v = d.data(), h = own.find((x) => x.ip === v.host && (!v.mac || macKeyOf(v.mac) === macKeyOf(x.mac)));
          const cl = String(v.client || "").trim();
          if (!h || v.check === "fdb" || (cl && cl !== h.owner.name)) continue;   // assigned by hand to someone else: left alone
          const cur = String(v.name || "").trim(), up = {};
          if (!cl) { up.client = h.owner.name; up.clientPhone = h.owner.phone; }
          // only a name nobody chose is replaced: empty, the address, ESP_XXXX, the Switcher-app name, or the name given here before
          const auto = !cur || cur === v.host || /^ESP[_-]?[0-9A-F]{4,}$/i.test(cur) || cur === v.autoName || cur === h.owner.name || (v.swName && cur === v.swName);
          if (auto && cur !== h.owner.dev) up.name = h.owner.dev;
          if (auto && v.autoName !== h.owner.dev) up.autoName = h.owner.dev;
          if (!Object.keys(up).length) continue;
          batch.update(d.ref, up); n++;
        }
        if (n) await batch.commit();
      }
    } catch (e) { console.error("monIdentify owners apply", e.message); }
    // ⚡ Switcher devices that are already monitored from this PC: give them the name from the Switcher app.
    // Only a name that was never chosen by hand is replaced: empty, the IP, a network name like ESP_D1767A, or the
    // Switcher name it got before (so a rename in the Switcher app follows). Maker / model are filled in any case.
    try {
      const sw = out.filter((h) => h.switcher && h.ip);
      if (sw.length) {
        const snap = await db.collection(`orgs/${org}/monDevices`).where("site", "==", "pc:" + ev.params.pc).get();
        const batch = db.batch();
        let n = 0;
        for (const d of snap.docs) {
          const v = d.data(), h = sw.find((x) => x.ip === v.host);
          if (!h) continue;
          const swName = c(h.switcher.name, 60), model = c(h.switcher.model || "Switcher", 60), cur = String(v.name || "").trim();
          // automatic name = empty / the IP / ESP_xxxx / the old Switcher name / the AI's suggestion (e.g. "IoT device based on ESP") / the DNS name
          const ai = h.ai && h.ai.label ? String(h.ai.label).trim() : "", dns = String(h.name || "").split(".")[0].trim();
          const auto = !h.owner && (!cur || cur === v.host || /^ESP[_-]?[0-9A-F]{4,}$/i.test(cur) || (v.swName && cur === v.swName) || (ai && cur === ai) || (dns && cur === dns) || (v.autoName && cur === v.autoName));
          const up = {};
          if (swName && auto && cur !== swName) up.name = swName;
          if (swName && v.swName !== swName) up.swName = swName;
          if (v.vendor !== "Switcher") up.vendor = "Switcher";
          if (v.model !== model) up.model = model;
          if (!v.mac && h.mac) up.mac = h.mac;
          if (Object.keys(up).length) { batch.update(d.ref, up); n++; }
        }
        if (n) await batch.commit();
      }
    } catch (e) { console.error("monIdentify switcher names", e.message); }
  }));

// 🩺 the bot: a known client complains about the internet / Wi-Fi -> a router diagnosis of the client's monitored router
const BOT_NET = /אינטרנט|איטי|גלישה|גולש|ווי.?פי|וויפי|wi-?fi|wifi|נתב|ראוטר|router|רשת|אין חיבור|לא מתחבר|מתנתק|ניתוק|נופל|קליטה|internet|network/i;
async function botDiag(org, ticket, title, client, phone) {
  const set = ((await db.doc(`orgs/${org}`).get()).get("diagApprove")) || {};
  if (set.on === false) return false;   // the automatic diagnosis from the bot is off
  const devs = (await db.collection(`orgs/${org}/monDevices`).where("client", "==", client.name).get()).docs.filter((d) => d.get("on") !== false && String(d.get("site") || "").startsWith("pc:"));
  if (!devs.length) return false;
  const rank = (d) => (/router|נתב|ראוטר/i.test(`${d.get("kind")} ${d.get("name")}`) ? 0 : 1) + (d.get("check") === "fdb" ? 0.5 : 0);
  devs.sort((a, b) => rank(a) - rank(b));
  const IPV4 = /\b(?:\d{1,3}\.){3}\d{1,3}\b/;
  for (const d of devs) {
    const v = d.data();
    // the agent PC of that site must be reporting (else the client would wait for nothing)
    const ag = await db.doc(`orgs/${org}/monAgents/${String(v.site).slice(3)}`).get().catch(() => null);
    if (!ag || !ag.exists || Date.now() - (ag.get("at") || 0) > 10 * 60000) continue;
    let ip = v.check !== "fdb" && IPV4.test(String(v.host || "")) ? String(v.host).match(IPV4)[0] : "";
    if (!ip && macKeyOf(v.mac).length === 12) {
      const r = await netRecOf(org, macKeyOf(v.mac));
      const hit = r && r.exists ? (r.get("f") || []).map((x) => String(x.v || "").match(IPV4)).find(Boolean) : null;
      if (hit) ip = hit[0];
    }
    if (!ip) continue;
    // not twice in half an hour for the same device
    const recent = (await db.collection(`orgs/${org}/routerDiag`).where("dev", "==", d.id).get()).docs.some((x) => Date.now() - (x.get("at") || 0) < 30 * 60000);
    if (recent) return false;
    const ports = Array.isArray(v.ports) ? v.ports.map(Number) : [];
    const url = ports.includes(443) && !ports.includes(80) ? "https://" + ip : ports.includes(8080) ? `http://${ip}:8080` : "http://" + ip;
    await db.collection(`orgs/${org}/routerDiag`).add({ by: "bot", at: Date.now(), pc: String(v.site).slice(3), dev: d.id, host: ip, url, mac: v.mac || "",
      name: v.name || "", client: client.name, clientPhone: phone || v.clientPhone || "", ticket, ticketNote: title || "", src: "whatsapp", model: v.model || "", state: "approve" });
    return true;
  }
  return false;
}

/**
 * 🩺✋ A diagnosis the bot wants to run waits for the manager's yes: a WhatsApp with buttons to the approval phone (orgs/{org}.diagApprove.phone;
 * inside 24 hours of the manager's last message to the bot - free buttons, else the onit_approve template), a push to the managers, and the
 * app's diagnosis window has ✅ / ❌ too. No answer in 2 hours - not run.
 */
async function diagApproveAsk(org, id, v) {
  const now = Date.now();
  if (v.ticket) await db.collection(`orgs/${org}/tickets/${v.ticket}/notes`).add({ text: `🩺 ⏳ אבחון אוטומטי לנתב (${v.host}) ממתין לאישור מנהל`, time: now, by: "monitor", byName: "אבחון AI" });
  await send(await admins(org, ""), `🩺 לאשר אבחון לנתב של ${v.client || v.name}?`, `${v.ticketNote || ""} · ${v.host} – באפליקציה: ניטור ← המכשיר ← אבחונים קודמים, או בוואטסאפ`,
    v.ticket ? { kind: "ticket", org, doc: v.ticket } : { kind: "monitor", org });
  const phone = (((await db.doc(`orgs/${org}`).get()).get("diagApprove")) || {}).phone;
  const bot = await waCfgOf(org);
  if (!phone || !bot) return;
  const to = waIntl(phone), y = `dg:y:${id}`, n = `dg:n:${id}`;
  const text = `🩺 בקשת אישור: אבחון אוטומטי לנתב של ${v.client || v.name}.\nקריאה: "${v.ticketNote || ""}"\nכתובת הנתב: ${v.host}\n\nלהריץ את הבדיקה?`;
  const via = await waTell(bot.pid, bot.cfg, to, { text, buttons: [[y, "✅ לאשר"], [n, "❌ לא"]] },
    { name: "onit_approve", params: [v.client || v.name || "-", v.ticketNote || "-", v.host || "-"], payloads: [y, n] });
  if (!via) console.log("diagApprove: no WhatsApp (outside 24h and no approved onit_approve template)");
}
/** the manager's answer on WhatsApp ("dg:y:<id>" / "dg:n:<id>"); only from the approval phone. -> the reply text, or "" */
async function diagApproveAnswer(org, waId, text) {
  const set = ((await db.doc(`orgs/${org}`).get()).get("diagApprove")) || {};
  if (!set.phone || waIntl(set.phone) !== waId) return "⛔ רק המספר שהוגדר לאישור אבחונים יכול לאשר.";
  const [, yn, id] = text.split(":");
  const ref = db.doc(`orgs/${org}/routerDiag/${id}`);
  const d = await ref.get();
  if (!d.exists) return "האבחון לא נמצא.";
  if (d.get("state") !== "approve") return "האבחון הזה כבר טופל (" + (d.get("state") === "declined" ? "לא אושר" : "אושר") + ").";
  if (yn === "y") { await ref.update({ state: "ask", approvedBy: "whatsapp", approvedAt: Date.now() }); return `✅ אושר – מריץ אבחון לנתב של ${d.get("client") || d.get("name")}. התוצאה תיכנס לקריאה.`; }
  await ref.update({ state: "declined", declineWhy: "לא אושר בוואטסאפ" });
  return "❌ האבחון לא יורץ.";
}

// ------------------------------------------------------------------ 🩺 router diagnosis (orgs/{org}/routerDiag/{id})
// ask (a manager) -> ready: here the logins are added (the network table's password, then the organisation's defaults), only for a
// request by a manager -> the agent PC removes them at once, tests and reads the router's status pages READ ONLY -> analyzing:
// here the AI reads the data and writes the findings and what to do -> done. The AI never sends anything to the router.
const NET_SECRET = (h) => /סיסמ|password|pass\b|pwd|קוד/i.test(String(h || ""));
const LOGIN_USER = /משתמש|יוזר|user|login|שם כניסה/i, LOGIN_WIFI = /wi-?fi|אלחוט|wpa|ssid|psk/i, LOGIN_ADMIN = /ניהול|admin|נתב|ראוטר|router|ממשק|web|כניסה|גישה/i;
function netLogin(r) {
  const f = (r && r.f) || [];
  const pw = f.filter((x) => NET_SECRET(x.h) && String(x.v || "").trim());
  const pass = pw.find((x) => LOGIN_ADMIN.test(x.h) && !LOGIN_WIFI.test(x.h)) || pw.find((x) => !LOGIN_WIFI.test(x.h));
  const user = f.find((x) => LOGIN_USER.test(x.h) && !NET_SECRET(x.h) && !LOGIN_WIFI.test(x.h) && String(x.v || "").trim());
  return { user: user ? String(user.v).trim() : "", pass: pass ? String(pass.v) : "" };
}
/**
 * 💰 The status pages as the AI reads them, about half the text (and the cost): the router's menu and footer repeat on every page -
 * a short line without numbers seen on 3+ pages is dropped, any line seen before is kept once, empty / symbol-only lines go.
 */
function diagPagesText(pages) {
  const norm = (l) => l.replace(/\s+/g, " ").trim();
  const seenIn = {};
  pages.forEach((p, i) => { for (const l of new Set(String(p.text || "").split(/\n/).map(norm))) if (l) (seenIn[l] = seenIn[l] || new Set()).add(i); });
  const kept = new Set(), out = [];
  for (const p of pages) {
    const lines = [];
    for (const raw of String(p.text || "").split(/\n/)) {
      const l = norm(raw);
      if (!l || !/[\p{L}\d]/u.test(l) || kept.has(l)) continue;
      if (pages.length >= 3 && seenIn[l].size >= 3 && !/\d/.test(l) && l.length < 40) continue;   // a menu item
      kept.add(l); lines.push(l);
    }
    if (lines.length) out.push(`### ${p.name}${p.title ? " (" + p.title + ")" : ""}\n${lines.join("\n")}`);
  }
  return out.join("\n\n").slice(0, 24000);
}
exports.routerDiagRun = onDocumentWritten({ document: "orgs/{org}/routerDiag/{id}", timeoutSeconds: 300, memory: "512MiB" }, (ev) =>
  costCtx.run({ org: ev.params.org, kind: "routerDiag" }, async () => {
    const v = ev.data.after.exists ? ev.data.after.data() : null;
    const was = ev.data.before.exists ? ev.data.before.data().state : "";
    if (!v || v.state === was) return;
    const org = ev.params.org, ref = ev.data.after.ref;
    if (v.state === "err" && v.src === "whatsapp" && v.ticket && !v.errTold) {   // the bot promised an answer: the ticket + the client hear
      await ref.update({ errTold: true });
      await db.collection(`orgs/${org}/tickets/${v.ticket}/notes`).add({ text: "🩺 האבחון האוטומטי לנתב לא הצליח: " + (v.err || ""), time: Date.now(), by: "monitor", byName: "אבחון AI" });
      await monTellClient(org, { notify: "client", client: v.client, clientPhone: v.clientPhone }, v.ticket, "בדיקת הנתב", "הבדיקה האוטומטית לא הושלמה. טכנאי יבדוק את הנתב שלך ויחזור אליך בהקדם.");
      return;
    }
    if (await orgOff(org)) { await ref.update({ state: "err", err: "הארגון מושהה" }); return; }
    if (v.state === "approve") { await diagApproveAsk(org, ev.params.id, v); return; }
    if (v.state === "declined") {
      if (v.ticket) await db.collection(`orgs/${org}/tickets/${v.ticket}/notes`).add({ text: "🩺 האבחון האוטומטי לנתב לא אושר" + (v.declineWhy ? " (" + v.declineWhy + ")" : ""), time: Date.now(), by: "monitor", byName: "אבחון AI" });
      return;
    }
    if (v.state === "ask" && was === "approve" && v.src === "whatsapp" && v.ticket)   // approved: the client hears that the check runs now
      await monTellClient(org, { notify: "client", client: v.client, clientPhone: v.clientPhone }, v.ticket, "בדיקת הנתב", "🔎 אנחנו מריצים עכשיו בדיקה מרחוק לנתב שלך. נעדכן כאן תוך כמה דקות.");
    if (v.state === "ask") {
      const m = v.by === "bot" ? null : await db.doc(`orgs/${org}/members/${v.by}`).get();
      if (v.by !== "bot" && (!m.exists || m.get("role") !== "admin")) { await ref.update({ state: "err", err: "רק מנהל יכול לבקש אבחון נתב" }); return; }
      const logins = [];
      const add = (u, p) => { if (p && !logins.some((x) => x.p === p && x.u === u)) logins.push({ u, p }); };
      let lg = { user: "", pass: "" };
      const k = macKeyOf(v.mac);
      if (k.length === 12) { const r = await netRecOf(org, k); if (r && r.exists) lg = netLogin(r.data()); }
      if (lg.pass) add(lg.user || "admin", lg.pass);
      const dp = await db.doc(`orgs/${org}/devPass/default`).get().catch(() => null);
      for (const x of (dp && dp.exists && dp.get("list")) || []) if (x && x.p) add(x.u || lg.user || "admin", String(x.p));
      await ref.update({ state: "ready", logins: logins.slice(0, 6), nLogins: logins.length });
      return;
    }
    if (v.state !== "analyzing") return;
    const key = process.env.ANTHROPIC_API_KEY;
    const day = ilDay(), cnt = db.doc(`orgs/${org}/meta/ai_${day}`);
    const limit = await aiLimitOf(org);
    const ok = key && await db.runTransaction(async (t) => {
      const c = await t.get(cnt), n = (c.exists ? c.get("n") : 0) || 0;
      if (n >= limit) return false;
      t.set(cnt, { n: n + 1, day }, { merge: true });
      return true;
    });
    if (!ok) { await ref.update({ state: "err", err: key ? "נגמרה המכסה היומית של ה-AI – הנתונים נאספו, נסה מחר" : "אין מפתח AI בשרת" }); return; }
    const d = v.data || {};
    const pages = diagPagesText((d.admin && d.admin.pages) || []);
    const prompt = `You are a senior network technician in Israel. A client complains about a home / small-office router: slowness or trouble connecting.
An agent PC on the same network (the kibbutz / client network, usually on the router's WAN side) tested it and read its web admin status pages READ ONLY.
Device: ${JSON.stringify({ name: v.name, client: v.client, host: v.host, mac: v.mac, knownModel: v.model })}
Model probe (without login): ${JSON.stringify(d.model || null)}
Network tests from the agent PC: ${JSON.stringify(d.net || {})}  (ping = 10 pings to the router; inet = the agent PC's own internet, to tell the router's problem from the network's; webMs = TCP connect time to its web admin, -1 = closed)
Login to the web admin: ${JSON.stringify({ loggedIn: !!(d.admin && d.admin.loggedIn), err: (d.admin && d.admin.err) || "" })}
Devices connected to it, read from its device-list pages: ${((d.admin && d.admin.clients) || []).filter((c) => !c.self).length} (DHCP pool / Wi-Fi crowding / too many clients for this model?)
Status pages (secrets masked):
${pages || "(none - analyse from the network tests and the model only, and say what could not be checked)"}

Find the likely causes of slowness / connection trouble. Look at: WAN state / uptime / errors / PPPoE / IP conflicts, Wi-Fi channel and width and band (2.4 GHz crowding, 20/40 MHz, DFS), signal and number of clients, DHCP pool full / lease, DNS, firmware age and known issues of this model, CPU / memory, uptime (long uptime or frequent reboots), log errors (link down, auth failures, attacks), double NAT, MTU, duplex / port speed (100M instead of 1G), loss and jitter in the pings.
Answer in Hebrew, short and practical for the technician: at most 8 findings and 6 actions, each detail / how in one short sentence; skip findings that are fine unless they rule out a cause. Do not invent values that are not in the data; say what is missing. Never suggest anything that needs the agent to change the router - every change is done by the technician by hand.
Return only JSON in <json></json>:
{"severity":"ok|warn|bad","summary":"one line","cause":"the most likely cause, or empty",
 "findings":[{"level":"ok|info|warn|bad","title":"","detail":"the value seen and why it matters"}],
 "actions":[{"title":"","how":"where in this router's menus / what value to set","change":true,"risk":"what may break, or empty"}],
 "clientMsg":"a short, friendly WhatsApp message to the client in Hebrew: what we found and what we will do (no technical jargon, no passwords)"}`;
    try {
      const r = await fetch("https://api.anthropic.com/v1/messages", {
        method: "POST",
        headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
        body: JSON.stringify({ model: AI_MODEL, max_tokens: 2500, messages: [{ role: "user", content: prompt }] }),
      });
      const j = await r.json();
      const text = (j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("");
      const m = text.match(/<json>([\s\S]*?)<\/json>/) || text.match(/(\{[\s\S]*\})/);
      const a = JSON.parse(m ? m[1] : "{}") || {};
      const c = (x, n) => String(x == null ? "" : x).trim().slice(0, n);
      const lv = (x) => ["ok", "info", "warn", "bad"].includes(x) ? x : "info";
      const result = { severity: ["ok", "warn", "bad"].includes(a.severity) ? a.severity : "warn", summary: c(a.summary, 300), cause: c(a.cause, 400),
        findings: (Array.isArray(a.findings) ? a.findings : []).slice(0, 15).map((f) => ({ level: lv(f.level), title: c(f.title, 120), detail: c(f.detail, 500) })),
        actions: (Array.isArray(a.actions) ? a.actions : []).slice(0, 10).map((x) => ({ title: c(x.title, 120), how: c(x.how, 600), change: !!x.change, risk: c(x.risk, 200) })),
        clientMsg: c(a.clientMsg, 700) };
      if (!result.summary) throw new Error("empty answer");
      await ref.update({ state: "done", result, doneAt: Date.now() });
      // 🤖 asked by the WhatsApp bot: the report goes into the ticket, the client gets the friendly message
      if (v.src === "whatsapp" && v.ticket) {
        const lv2 = { ok: "🟢", info: "🔵", warn: "🟠", bad: "🔴" };
        const txt = [`🩺 אבחון אוטומטי לנתב (${v.name || v.host}, ${v.host})`, (lv2[result.severity] || "") + " " + result.summary, result.cause ? "סיבה: " + result.cause : "",
          ...result.findings.map((f) => "• " + f.title + (f.detail ? " – " + f.detail : "")), "מה לעשות:", ...result.actions.map((x, i) => `${i + 1}. ${x.title}${x.how ? " – " + x.how : ""}`)].filter(Boolean).join("\n");
        const t = db.doc(`orgs/${org}/tickets/${v.ticket}`);
        await t.collection("notes").add({ text: txt, time: Date.now(), by: "monitor", byName: "אבחון AI" });
        await t.update({ updated: Date.now(), updatedBy: "monitor", ...(result.severity === "bad" ? { priority: "Urgent" } : {}) });
        if (result.clientMsg) await monTellClient(org, { notify: "client", client: v.client, clientPhone: v.clientPhone }, v.ticket, "בדיקת הנתב", result.clientMsg);
        await send(await admins(org, ""), `🩺 אבחון אוטומטי: ${v.client || v.name}`, result.summary, { kind: "ticket", org, doc: v.ticket });
      }
      // the model found by the diagnosis goes to the monitored device (when it has none)
      const mm = d.model && d.model.model ? [d.model.maker, d.model.model].filter(Boolean).join(" ").slice(0, 60) : "";
      if (v.dev && mm) { const dr = db.doc(`orgs/${org}/monDevices/${v.dev}`); const ds = await dr.get(); if (ds.exists && !ds.get("model")) await dr.update({ model: mm }); }
    } catch (e) { console.error("routerDiag ai", e.message); await ref.update({ state: "err", err: "ניתוח ה-AI נכשל: " + String(e.message || e).slice(0, 120) }); }
  }));

// ------------------------------------------------------------------ 🔬 deep device investigation (orgs/{org}/devInv/{id})
// A device is investigated in depth ONCE - when it is added to the monitoring - and its file is kept by its MAC:
// orgs/{org}/devProfiles/{MAC} (everything known about it + the devices behind it; no password) and orgs/{org}/devSecrets/{MAC}
// (the login that worked, sealed). Afterwards only on request: a manager's "investigate again", or once when it is back after a fault.
// ask (a manager / the server) -> queued (checked; no password yet - a queue of hundreds may wait for hours) -> take (the agent PC
// is free for this one) -> ready: the server adds the logins to try (its saved one, the network table, the organisation's
// defaults, the maker's factory ones) -> the agent PC removes them at once, runs READ ONLY and writes the data and WHICH login
// worked (its tag - the password itself never comes back) -> analyzing: the server builds the profile and seals that login.
const DEV_INV = require("./dev-inv");
async function devInvLogins(org, mk, v) {
  const defaults = [];
  const dp = await db.doc(`orgs/${org}/devPass/default`).get().catch(() => null);
  for (const x of (dp && dp.exists && dp.get("list")) || []) if (x && x.p) defaults.push({ u: x.u || "", p: String(x.p) });
  let net = null, saved = null, ssh = null;
  if (mk.length === 12) {
    const r = await netRecOf(org, mk); if (r && r.exists) net = netLogin(r.data());
    const sec = await db.doc(`orgs/${org}/devSecrets/${mk}`).get().catch(() => null);
    if (sec && sec.exists && sec.get("sealed") && ACCT_KEY) { try { saved = { u: sec.get("u") || "admin", p: secretBox.open(sec.get("sealed"), ACCT_KEY), src: sec.get("src") || "" }; } catch (e) { saved = null; } }
    if (sec && sec.exists && sec.get("sshSealed") && ACCT_KEY) { try { ssh = { u: sec.get("sshU") || "admin", p: secretBox.open(sec.get("sshSealed"), ACCT_KEY) }; } catch (e) { ssh = null; } }
  }
  return DEV_INV.loginsToTry({ saved, ssh, net, defaults, maker: v.maker || "" });
}
exports.devInvRun = onDocumentWritten({ document: "orgs/{org}/devInv/{id}", timeoutSeconds: 300, memory: "512MiB" }, async (ev) => {
  const v = ev.data.after.exists ? ev.data.after.data() : null;
  const was = ev.data.before.exists ? ev.data.before.data().state : "";
  if (!v || v.state === was) return;
  const org = ev.params.org, ref = ev.data.after.ref, id = ev.params.id;
  if (v.state !== "ask" && v.state !== "take" && v.state !== "analyzing") return;
  if (await orgOff(org)) { await ref.update({ state: "err", err: "הארגון מושהה", logins: admin.firestore.FieldValue.delete() }); return; }
  const mk = DEV_INV.macKey(v.mac);
  if (v.state === "ask") {
    if (v.by !== "server") {
      const m = await db.doc(`orgs/${org}/members/${v.by}`).get();
      if (!m.exists || m.get("role") !== "admin") { await ref.update({ state: "err", err: "רק מנהל יכול לתחקר ציוד" }); return; }
    }
    if (mk.length !== 12) { await ref.update({ state: "err", err: "אין למכשיר כתובת MAC – התיק נשמר לפי MAC" }); return; }
    // the deep run is once: "first" is dropped when the device already has a file
    if (v.reason === "first" && (await db.doc(`orgs/${org}/devProfiles/${mk}`).get()).exists) { await ref.delete().catch(() => { }); return; }
    await ref.update({ state: "queued" });
    return;
  }
  if (v.state === "take") {
    if (was !== "queued") return;
    const logins = await devInvLogins(org, mk, v);
    await ref.update({ state: "ready", takeAt: Date.now(), logins: logins.map((x) => ({ u: x.u, p: x.p, tag: DEV_INV.loginTag(id, x) })), nLogins: logins.length });
    return;
  }
  try {
    const prevS = await db.doc(`orgs/${org}/devProfiles/${mk}`).get().catch(() => null);
    // the login that worked: found again here by the tag the agent sends back
    const tag = String((v.data && v.data.login && v.data.login.tag) || "");
    const tried = await devInvLogins(org, mk, v);
    const hit = tag ? tried.find((x) => DEV_INV.loginTag(id, x) === tag) : null;
    // 🔐 the login SSH took (often the same one)
    const stag = String((v.data && v.data.sshRead && v.data.sshRead.tag) || "");
    const shit = stag ? tried.find((x) => DEV_INV.loginTag(id, x) === stag) : null;
    const profile = DEV_INV.profileOf(v.data || {}, v, prevS && prevS.exists ? prevS.data() : null, hit ? { u: hit.u, src: hit.src } : null, Date.now());
    // the maker of each device behind it, by its MAC (the IEEE list; without the list the file is saved as it is)
    if (profile.behind.length) { const oui = await ouiMap(); if (oui.size) profile.behind = DEV_INV.withMakers(profile.behind, (k) => oui.get(k) || ""); }
    let pwKept = false;
    if (hit && ACCT_KEY) {   // 🔑 sealed with the key that is outside the database; without that key no password is kept at all
      await db.doc(`orgs/${org}/devSecrets/${mk}`).set({ u: String(hit.u || "admin").slice(0, 60), sealed: secretBox.seal(String(hit.p), ACCT_KEY), src: hit.src, at: Date.now() }, { merge: true });
      pwKept = true;
    }
    if (shit && ACCT_KEY) {
      await db.doc(`orgs/${org}/devSecrets/${mk}`).set({ sshU: String(shit.u || "admin").slice(0, 60), sshSealed: secretBox.seal(String(shit.p), ACCT_KEY), sshAt: Date.now() }, { merge: true });
      if (profile.sshLogin) profile.sshLogin.kept = true;
      pwKept = pwKept || !hit;   // a device with SSH only: its login is what "show the password" shows
    }
    profile.login.kept = pwKept || (!hit && !!(prevS && prevS.exists && prevS.get("login.kept")));
    await db.doc(`orgs/${org}/devProfiles/${mk}`).set(profile);
    if (v.dev) {
      // 🏷️ the kind the investigation found for sure corrects a default kind (everything added from the Forti was a "router")
      const dv = await db.doc(`orgs/${org}/monDevices/${v.dev}`).get().catch(() => null);
      const nk = dv && dv.exists ? DEV_INV.kindFix(dv.data(), { kind: profile.kind, sure: !!(v.data && v.data.kindSure) }) : "";
      await db.doc(`orgs/${org}/monDevices/${v.dev}`).update({ invAt: Date.now(), inv: "done", ...(nk ? { kind: nk, kindBy: "auto" } : {}) }).catch(() => { });
    }
    await ref.update({ state: "done", doneAt: Date.now(), data: admin.firestore.FieldValue.delete(),
      profile: { mac: profile.mac, maker: profile.maker, model: profile.model, fw: profile.fw, serial: profile.serial, behindN: profile.behindN, login: profile.login, changes: profile.changes.slice(0, 8) } });
    // 🎫 after a fault: what the investigation found, as a note in the fault's ticket
    if (v.reason === "fault" && v.ticket) {
      const ch = profile.changes.filter((c) => c.at === profile.at).map((c) => "• " + c.t).join("\n");
      await db.collection(`orgs/${org}/tickets/${v.ticket}/notes`).add({ time: Date.now(), by: "monitor", byName: "תחקור ציוד",
        text: `🔬 תחקור אחרי התקלה: ${[profile.maker, profile.model].filter(Boolean).join(" ") || profile.name || profile.mac}` + (profile.fw ? ` · קושחה ${profile.fw}` : "") +
          ` · ${profile.behindN} מכשירים מאחוריו` + (ch ? "\nמה השתנה מאז התחקור הקודם:\n" + ch : "\nאין שינוי מאז התחקור הקודם.") }).catch(() => { });
    }
  } catch (e) { console.error("devInv", e.message); await ref.update({ state: "err", err: String(e.message || e).slice(0, 150) }).catch(() => { }); }
});
/** the server's own request for a monitored device (first time / after a fault); false when it cannot be investigated */
async function devInvAsk(org, id, d, reason, extra) {
  const a = DEV_INV.askFor(d, id, reason, Date.now());
  if (!a) return false;
  await db.collection(`orgs/${org}/devInv`).add({ ...a, ...(extra || {}) });
  await db.doc(`orgs/${org}/monDevices/${id}`).update({ invAt: Date.now(), inv: "asked" }).catch(() => { });
  return true;
}
/** 🔬 a device added to the monitoring: investigated once. Its MAC may be learned a minute later (the agent's ARP table) - then monWatch asks. */
exports.devInvFirst = onDocumentCreated("orgs/{org}/monDevices/{id}", async (ev) => {
  const d = ev.data && ev.data.data();
  if (!d || await orgOff(ev.params.org)) return;
  if (!String(d.site || "").startsWith("pc:")) return;
  if (!(await devInvAsk(ev.params.org, ev.params.id, d, "first"))) await ev.data.ref.update({ inv: "wait" }).catch(() => { });
});
/** 🔑 a manager sees a device's saved login (the plain password leaves the server only here, and each time is written down) */
exports.devSecretReveal = onCall(async (req) => {
  const uid = req.auth && req.auth.uid, org = String((req.data && req.data.org) || ""), mk = DEV_INV.macKey(req.data && req.data.mac);
  if (!uid || !/^[A-Za-z0-9_-]{1,64}$/.test(org) || mk.length !== 12) throw new HttpsError("invalid-argument", "bad request");
  const m = await db.doc(`orgs/${org}/members/${uid}`).get();
  if (!m.exists || m.get("role") !== "admin" || await orgOff(org)) throw new HttpsError("permission-denied", "managers only");
  const sec = await db.doc(`orgs/${org}/devSecrets/${mk}`).get();
  if (!sec.exists || (!sec.get("sealed") && !sec.get("sshSealed"))) return { ok: false, why: "none" };
  if (!ACCT_KEY) return { ok: false, why: "nokey" };
  let p = "", sp = "";
  try { if (sec.get("sealed")) p = secretBox.open(sec.get("sealed"), ACCT_KEY); if (sec.get("sshSealed")) sp = secretBox.open(sec.get("sshSealed"), ACCT_KEY); } catch (e) { return { ok: false, why: "open" }; }
  await sec.ref.update({ seenBy: uid, seenAt: Date.now(), seenN: admin.firestore.FieldValue.increment(1) }).catch(() => { });
  return { ok: true, u: sec.get("u") || "", p, src: sec.get("src") || "", at: sec.get("at") || 0, ...(sp ? { sshU: sec.get("sshU") || "", sshP: sp, sshAt: sec.get("sshAt") || 0 } : {}) };
});
/** 🔑 a manager types a device's user and password (web admin / SSH): sealed at once, tried first in the next investigation */
exports.devSecretSet = onCall(async (req) => {
  const uid = req.auth && req.auth.uid, org = String((req.data && req.data.org) || ""), mk = DEV_INV.macKey(req.data && req.data.mac);
  const u = String((req.data && req.data.u) || "").trim().slice(0, 60), p = String((req.data && req.data.p) || "");
  if (!uid || !/^[A-Za-z0-9_-]{1,64}$/.test(org) || mk.length !== 12 || !u || !p || p.length > 200) throw new HttpsError("invalid-argument", "bad request");
  const m = await db.doc(`orgs/${org}/members/${uid}`).get();
  if (!m.exists || m.get("role") !== "admin" || await orgOff(org)) throw new HttpsError("permission-denied", "managers only");
  if (!ACCT_KEY) return { ok: false, why: "nokey" };
  await db.doc(`orgs/${org}/devSecrets/${mk}`).set({ u, sealed: secretBox.seal(p, ACCT_KEY), src: "manual", at: Date.now(), setBy: uid }, { merge: true });
  return { ok: true };
});

// ------------------------------------------------------------------ 🧪 pre-pilot tests: a failed test becomes a GitHub issue
// orgs/{org}/qa/{test} = {result: pass|fail|partial|none, note, module, what, how, expect, priority, ver, device, byName}.
// The reports go to the private repo rondorit/onit-qa: the issue carries the test, what happened, the app version and the phone - not the organisation's
// name or who reported it. Token: QA_GITHUB_TOKEN (repo secret; Issues read/write on rondorit/onit-qa only).
const QA_REPO = process.env.QA_REPO || "rondorit/onit-qa";   // a private repo: the reports stay private
async function gh(path, method, body) {
  const r = await fetch("https://api.github.com/repos/" + QA_REPO + path, {
    method, headers: { Authorization: "Bearer " + process.env.QA_GITHUB_TOKEN, Accept: "application/vnd.github+json", "User-Agent": "OnIT-QA",
      "content-type": "application/json" }, body: body ? JSON.stringify(body) : undefined,
  });
  if (!r.ok) throw new Error("github " + r.status + " " + (await r.text()).slice(0, 200));
  return r.json();
}
exports.qaIssue = onDocumentWritten("orgs/{org}/qa/{test}", async (ev) => {
  const before = ev.data.before.exists ? ev.data.before.data() : {};
  const after = ev.data.after.exists ? ev.data.after.data() : null;
  if (!after || !process.env.QA_GITHUB_TOKEN) return;
  // 🔒 only the platform's own organisation and the ones it marked "pilot" report into the private repo
  // (any Google account can open an organisation and mark tests in it)
  if (ev.params.org !== "beki") {
    const o = await db.doc(`orgs/${ev.params.org}`).get();
    if (!o.exists || o.get("pilot") !== true || o.get("suspended") === true) {
      if (after.issueErr !== "not_pilot") await ev.data.after.ref.set({ issueErr: "not_pilot" }, { merge: true });
      return;
    }
  }
  const bad = after.result === "fail" || after.result === "partial";
  const changed = after.result !== before.result || (after.note || "") !== (before.note || "");
  if (!changed) return;
  const label = after.result === "fail" ? "❌ נכשל" : after.result === "partial" ? "🟡 עבר חלקית" : after.result === "pass" ? "✅ עבר" : "↺ לא נבדק";
  try {
    if (bad) {
      const body = `**בדיקה:** ${after.what || ev.params.test} (\`${ev.params.test}\`)\n**מודול:** ${after.module || ""} · **עדיפות:** ${after.priority || ""}\n` +
        `**תוצאה:** ${label}\n\n**מה קרה (מהבודק):**\n> ${String(after.note || "—").replace(/\n/g, "\n> ")}\n\n**איך בודקים:** ${after.how || ""}\n**מה אמור לקרות:** ${after.expect || ""}\n\n` +
        `גרסה: ${after.ver || "?"} · מכשיר: ${after.device || "?"} · ${new Date().toISOString().slice(0, 16).replace("T", " ")} UTC`;
      if (after.issue && after.issueState === "open") {
        await gh(`/issues/${after.issue}/comments`, "POST", { body: "🔁 עדכון מהבודק:\n\n" + body });
      } else {
        const i = await gh("/issues", "POST", { title: `[בדיקה] ${label}: ${after.module || ""} – ${after.what || ev.params.test}`.slice(0, 200), body, labels: ["qa-fail"] });
        await ev.data.after.ref.set({ issue: i.number, issueUrl: i.html_url, issueState: "open" }, { merge: true });
      }
    } else if (after.result === "pass" && after.issue && after.issueState === "open") {
      await gh(`/issues/${after.issue}/comments`, "POST", { body: `✅ עבר בבדיקה חוזרת (גרסה ${after.ver || "?"}).` + (after.note ? "\n> " + after.note : "") });
      await gh(`/issues/${after.issue}`, "PATCH", { state: "closed", state_reason: "completed" });
      await ev.data.after.ref.set({ issueState: "closed" }, { merge: true });
    }
  } catch (e) { console.error("qaIssue", e.message); await ev.data.after.ref.set({ issueErr: String(e.message).slice(0, 200) }, { merge: true }); }
});


// ---------------------------------------------------------------- 🛰️ a monitoring agent connected with a code (no Google account)
// A manager adds orgs/{org}/agentCodes/{id} { by, client, clientPhone, at }; the server gives it a one-time code (24 hours).
// On the agent PC, On IT for Windows sends the code + the PC's name (agentJoin) and gets a sign-in token for a new account
// that is a member with the role "agent" and "pc" = that PC: by the rules it reads / writes only that PC's devices.
// Deleting the membership disconnects it (agentGone deletes the account).
const AGENT_ABC = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const agentRand = (n) => Array.from(require("crypto").randomBytes(n)).map((b) => AGENT_ABC[b % AGENT_ABC.length]).join("");

exports.agentCode = onDocumentCreated("orgs/{org}/agentCodes/{id}", async (ev) => {
  const v = ev.data.data() || {};
  if (v.code) return;
  const org = ev.params.org;
  const m = await db.doc(`orgs/${org}/members/${v.by || "-"}`).get();
  if (!m.exists || m.get("role") !== "admin") { await ev.data.ref.delete(); return; }
  const code = agentRand(8), exp = Date.now() + 24 * 3600000;
  await db.doc(`agentJoin/${code}`).set({ org, id: ev.params.id, exp });
  await ev.data.ref.update({ code, exp });
});

exports.agentJoin = onCall({ maxInstances: 2 }, async (req) => {
  const code = String((req.data || {}).code || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  const pc = String((req.data || {}).pc || "").trim().replace(/[\/\s]+/g, "-").slice(0, 63);
  if (code.length !== 8 || !pc) throw new HttpsError("invalid-argument", "code");
  const jref = db.doc(`agentJoin/${code}`);
  const j = await jref.get();
  if (!j.exists) throw new HttpsError("not-found", "code");
  const { org, id, exp } = j.data();
  const cref = db.doc(`orgs/${org}/agentCodes/${id}`);
  const c = await cref.get();
  if (!c.exists || c.get("usedAt") || c.get("code") !== code) throw new HttpsError("not-found", "code");   // deleted by the manager / used
  if (!(exp > Date.now())) throw new HttpsError("deadline-exceeded", "expired");
  const uid = "agent_" + agentRand(20).toLowerCase();
  // the token first: when the server may not sign tokens yet, the code is not spent
  let token;
  try { token = await admin.auth().createCustomToken(uid); }
  catch (e) { console.error("agentJoin token", e.message); throw new HttpsError("failed-precondition", "token-permission"); }
  const ok = await db.runTransaction(async (t) => {
    const cur = await t.get(cref);
    if (!cur.exists || cur.get("usedAt")) return false;
    t.update(cref, { usedAt: Date.now(), pc, uid });
    t.delete(jref);
    return true;
  });
  if (!ok) throw new HttpsError("not-found", "code");
  const client = String(c.get("client") || "").slice(0, 100), name = ("🛰️ " + pc + (client ? " · " + client : "")).slice(0, 120);
  await admin.auth().createUser({ uid, displayName: name });
  await db.doc(`orgs/${org}/members/${uid}`).set({ role: "agent", name, email: "", pc, client, clientPhone: String(c.get("clientPhone") || "").slice(0, 30),
    byCode: true, invitedBy: c.get("by") || "", joined: admin.firestore.FieldValue.serverTimestamp() });
  await db.doc(`users/${uid}`).set({ currentOrg: org, orgs: [org], email: "" });
  return { token, org };
});

// 🗑️ The user deletes his own account from the app (Google Play asks for it): the sign-in, the profile, the memberships and the
// last shared location. Work records (tickets, attendance) stay with the organisation, as the privacy page says.
// The memberships go first: after that the rules refuse anything this phone still writes to the organisation.
exports.accountDelete = onCall({ maxInstances: 2 }, async (req) => {
  const uid = req.auth ? req.auth.uid : "";
  const owned = uid ? (await db.collection("orgs").where("owner", "==", uid).limit(1).get()).size : 0;
  const gate = accountDeleteGate(req.auth, (req.data || {}).confirm, owned);
  if (gate === "login") throw new HttpsError("unauthenticated", "login");
  if (gate === "agent") throw new HttpsError("permission-denied", "agent");
  if (gate === "confirm") throw new HttpsError("invalid-argument", "confirm");
  if (gate === "owner") throw new HttpsError("failed-precondition", "owner");
  const uref = db.doc(`users/${uid}`), u = await uref.get();
  // users/{uid} is written by the app itself: only plain ids are used, and only this user's own documents are touched
  const list = [].concat(u.get("orgs") || [], u.get("currentOrg") || []);
  const orgs = [...new Set(list.filter((o) => typeof o === "string" && /^[A-Za-z0-9_-]{1,64}$/.test(o)))].slice(0, 50);
  for (const o of orgs) {
    await db.doc(`orgs/${o}/members/${uid}`).delete();
    await db.doc(`orgs/${o}/locations/${uid}`).delete();
    await db.doc(`orgs/${o}`).update({ [`modules.u_${uid}`]: admin.firestore.FieldValue.delete() }).catch((e) => console.error("accountDelete modules", e.message));
  }
  const email = verifiedEmail(req.auth.token);
  if (email) await db.doc(`invites/${email}`).delete();
  await uref.delete();
  await admin.auth().deleteUser(uid);   // last: when something above failed the user can still sign in and try again
  return { ok: true };
});

// 🏷️ The computer of a code agent was renamed in Windows: the agent tells the server its new name, and everything that
// carried the old one follows - the agent's membership, its devices (site "pc:<name>"), its heartbeat / scan / switch-read
// documents and its disconnection history. Without this the devices stay with the old name and nobody checks them.
// Only the agent itself can ask, and only for its own PC; a name another agent of the organisation uses is refused.
exports.agentRenamed = onCall({ maxInstances: 2 }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  const uid = req.auth.uid;
  const pc = String((req.data || {}).pc || "").trim().replace(/[\/\s]+/g, "-").slice(0, 63);
  if (!pc) throw new HttpsError("invalid-argument", "pc");
  const org = (await db.doc(`users/${uid}`).get()).get("currentOrg") || "";
  if (!org) throw new HttpsError("failed-precondition", "org");
  const mref = db.doc(`orgs/${org}/members/${uid}`), m = await mref.get();
  const old = m.exists ? String(m.get("pc") || "") : "";
  if (!m.exists || m.get("role") !== "agent" || !old) throw new HttpsError("permission-denied", "agent");
  if (old === pc) return { ok: true, same: true };
  const twin = await db.collection(`orgs/${org}/members`).where("pc", "==", pc).limit(1).get();
  const taken = await db.collection(`orgs/${org}/monDevices`).where("site", "==", "pc:" + pc).limit(1).get();
  if (!twin.empty || !taken.empty) throw new HttpsError("already-exists", "pc");
  let moved = 0;
  for (const col of ["monDevices", "monEvents"]) {
    const qs = await db.collection(`orgs/${org}/${col}`).where("site", "==", "pc:" + old).get();
    for (let i = 0; i < qs.docs.length; i += 400) {
      const b = db.batch();
      qs.docs.slice(i, i + 400).forEach((d) => b.update(d.ref, { site: "pc:" + pc }));
      await b.commit();
    }
    if (col === "monDevices") moved = qs.size;
  }
  for (const col of ["monAgents", "monFdb", "monScans"]) {
    const o = await db.doc(`orgs/${org}/${col}/${old}`).get();
    if (!o.exists) continue;
    await db.doc(`orgs/${org}/${col}/${pc}`).set({ ...o.data(), ...(col === "monAgents" ? { was: old, renamedAt: Date.now() } : {}) }, { merge: true });
    await o.ref.delete();
  }
  const client = String(m.get("client") || ""), name = ("🛰️ " + pc + (client ? " · " + client : "")).slice(0, 120);
  await mref.update({ pc, name, pcWas: old });
  await admin.auth().updateUser(uid, { displayName: name }).catch((e) => console.error("agentRenamed name", e.message));
  await send(await admins(org, ""), "🏷️ שם מחשב הסוכן השתנה", `${old} ← ${pc} · ${moved} מכשירים עברו לשם החדש`, { kind: "monitor", org }).catch(() => { });
  return { ok: true, old, pc, moved };
});

// ---------------------------------------------------------------- 📦 a setup code: one link that installs everything
// setupMake (a manager / the platform) stores setupCodes/{CODE} = { kind, org, name, ... preset }; the link
// rondorit.github.io/contacts/setup.html?c=CODE detects the device, downloads On IT and copies the code; the app reads it
// on its first run and calls setupRedeem, which does the whole setup on the server:
//  "biz"  - a business that bought On IT: a new organisation, the user its owner, modules + team invitations from the preset
//  "solo" - one person (no team): a new organisation marked solo
//  "site" - a monitoring PC at a client's site: an agent account (like agentJoin) + the PC's settings (start with Windows,
//           background, scan the network and add what answers, for that client)
//  "tech" - a new team member: joins the organisation with the role and modules of the preset (no e-mail invitation)
const SETUP_KINDS = ["biz", "solo", "site", "tech"];   // + "re" (reinstall of an existing member) - made by supportAct only
const setupClean = (v, n) => String(v == null ? "" : v).trim().slice(0, n);
exports.setupMake = onCall({ maxInstances: 5 }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  const d = req.data || {}, kind = String(d.kind || "");
  if (!SETUP_KINDS.includes(kind)) throw new HttpsError("invalid-argument", "kind");
  const uid = req.auth.uid;
  let org = "", orgName = "";
  if (kind === "biz" || kind === "solo") {   // a new customer of On IT: the platform's manager only
    const beki = await db.doc("orgs/beki").get();
    if (!beki.exists || beki.get("owner") !== uid) throw new HttpsError("permission-denied", "platform");
  } else {
    org = setupClean(d.org, 60);
    const m = await db.doc(`orgs/${org}/members/${uid}`).get(), o = await db.doc(`orgs/${org}`).get();
    if (!o.exists || !m.exists || m.get("role") !== "admin") throw new HttpsError("permission-denied", "admin");
    if (kind === "tech" && d.role === "admin" && o.get("owner") !== uid) throw new HttpsError("permission-denied", "owner");
    orgName = o.get("name") || "";
  }
  // 🔒 a package that makes an owner (biz / solo) or a manager is for one named Google account: without an e-mail, whoever
  // opened the link first got the organisation / the manager's rights
  if ((kind === "biz" || kind === "solo" || (kind === "tech" && d.role === "admin")) && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(setupClean(d.email, 120))) throw new HttpsError("invalid-argument", "need-email");
  const mods = {};
  for (const [k, v] of Object.entries(d.mods || {})) if (/^[a-z]{2,20}$/.test(k) && typeof v === "boolean") mods[k] = v;
  const team = (Array.isArray(d.team) ? d.team : []).slice(0, 30).map((t) => ({
    email: setupClean(t.email, 120).toLowerCase(), name: setupClean(t.name, 60), role: t.role === "admin" ? "admin" : "tech" }))
    .filter((t) => /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(t.email));
  const st = d.settings || {};
  const settings = {
    autostart: st.autostart !== false, background: st.background !== false,   // Windows
    scan: st.scan !== false, addFound: st.addFound !== false, check: ["ping", "80", "both"].includes(st.check) ? st.check : "both",
    notifyClient: !!st.notifyClient, aiLimit: Number(st.aiLimit) > 0 ? Math.min(5000, Math.round(Number(st.aiLimit))) : 0,
    contactsAsClients: st.contactsAsClients !== false, lock: !!st.lock,
    botLimit: Number(st.botLimit) > 0 ? Math.min(10000, Math.round(Number(st.botLimit))) : 0,
  };
  const allowed = (kind === "biz" || kind === "solo") ? planMods(d.allowed) : {};   // 🧾 the plan: modules the organisation may use
  let code = "";
  for (let i = 0; i < 5 && !code; i++) { const c = agentRand(8); if (!(await db.doc(`setupCodes/${c}`).get()).exists) code = c; }
  if (!code) throw new HttpsError("internal", "code");
  // 🤖 the customer's own WhatsApp bot (biz / solo, optional): registered now, switched off and without an organisation;
  // setupRedeem gives it the new organisation and turns it on. Token / App Secret left empty = those of the platform's own bot
  // (a number added to the same Meta app). The secrets stay in waBot (server only) - the code keeps the number's ID only.
  let bot = null;
  const bpid = (kind === "biz" || kind === "solo") && d.bot ? String(d.bot.pid || "").replace(/\D/g, "") : "";
  if (bpid) {
    const bref = db.doc(`waBot/${bpid}`), old = await bref.get();
    if (old.exists && (old.get("org") || !old.get("pendingSetup"))) throw new HttpsError("already-exists", "bot-in-use");
    let token = setupClean(d.bot.token, 600), appSecret = setupClean(d.bot.appSecret, 80);
    if (!token || !appSecret) {
      const mine = (await db.collection("waBot").where("org", "==", "beki").get()).docs.find((x) => x.get("token") && x.get("appSecret"));
      if (mine) { token = token || mine.get("token"); appSecret = appSecret || mine.get("appSecret"); }
    }
    if (!token) throw new HttpsError("invalid-argument", "bot-token");
    if (!/^[0-9a-f]{32}$/i.test(appSecret)) throw new HttpsError("invalid-argument", "bot-secret");
    const chk = await fetch(`${WA_API}/${bpid}?fields=display_phone_number,verified_name`, { headers: { Authorization: `Bearer ${token}` } });
    const info = await chk.json().catch(() => ({}));
    if (!chk.ok) throw new HttpsError("failed-precondition", "meta: " + String((info.error || {}).message || chk.status).slice(0, 200));
    bot = { pid: bpid, phone: String(info.display_phone_number || "").slice(0, 30) };
    await bref.set({ org: "", name: setupClean(d.bot.name || d.name, 60), on: false, token, appSecret, pendingSetup: code,
      verify: (old.exists && old.get("verify")) || require("crypto").randomBytes(12).toString("hex"), at: Date.now(),
      notify: true, notifyAll: false, remind: true, voiceReply: true, missed: true });
  }
  const days = Math.min(30, Math.max(1, Number(d.days) || 14));
  const rec = {
    kind, org, orgName, by: uid, byName: setupClean(req.auth.token.name || req.auth.token.email, 80), at: Date.now(), exp: Date.now() + days * 86400000,
    name: setupClean(d.name, 80), client: setupClean(d.client, 100), clientPhone: setupClean(d.clientPhone, 30), email: setupClean(d.email, 120).toLowerCase(),
    role: d.role === "admin" ? "admin" : "tech", mods, allowed, team, settings, note: setupClean(d.note, 300),
  };
  if (bot) rec.bot = bot;
  await db.doc(`setupCodes/${code}`).set(rec);
  return { code, exp: rec.exp, link: `https://rondorit.github.io/contacts/setup.html?c=${code}`, bot };
});

// ================================================================== 🛟 support (the platform manager inside a customer's organisation)
// The owner opens support (orgs/{o}.support = {until, mode: "done" = until the support finishes}); the platform manager then
// manages everything as a super user. supportAct: done (close it, the owner is told), devices (members, app versions and the
// newest version), update (asks the members' phones to update now), reinstall (fresh install links with everything, data kept).
async function supportOpen(org, uid) {
  if (!uid || uid !== await platformOwner()) return null;
  const o = await db.doc(`orgs/${org}`).get();
  return o.exists && Number((o.get("support") || {}).until) > Date.now() ? o : null;
}
async function latestApk() {
  try { const r = await fetch("https://github.com/rondorit/contacts/releases/download/preview/version.json"); if (r.ok) return await r.json(); } catch (e) { /* offline */ }
  return {};
}
exports.supportAct = onCall({ maxInstances: 3, timeoutSeconds: 60 }, async (req) => {
  const d = req.data || {}, org = String(d.org || ""), uid = req.auth && req.auth.uid;
  const o = await supportOpen(org, uid);
  if (!o) throw new HttpsError("permission-denied", "support");
  const log = (op, what) => db.collection(`orgs/${org}/supportLog`).add({ by: uid, byName: "On IT", at: Date.now(), op, path: "orgs/" + org, what: String(what || "").slice(0, 300) }).catch(() => { });
  const FV = admin.firestore.FieldValue;
  if (d.op === "done") {
    await db.doc(`orgs/${org}`).update({ support: { until: 0, by: uid, at: Date.now(), doneAt: Date.now() } });
    await db.doc(`users/${uid}`).set({ supportOrg: FV.delete() }, { merge: true });
    await log("exit", "התמיכה הסתיימה");
    await send([o.get("owner")].filter(Boolean), "🛟 התמיכה הסתיימה", `מפעיל On IT סיים לעבוד בארגון ${o.get("name") || ""}. הגישה נסגרה – היומן נמצא ב-👤 חשבון ← 🛟 גישת תמיכה.`, { kind: "support", org }).catch(() => { });
    return { ok: true };
  }
  const ms = (await db.collection(`orgs/${org}/members`).get()).docs.filter((m) => m.get("role") !== "agent");
  const pick = d.uid ? ms.filter((m) => m.id === d.uid) : ms;
  if (d.op === "devices") {
    const out = [];
    for (const m of ms) {
      const u = (await db.doc(`users/${m.id}`).get()).data() || {}, hb = (await db.doc(`orgs/${org}/heartbeat/${m.id}`).get()).data() || {};
      out.push({ uid: m.id, name: m.get("name") || m.get("email") || "", email: m.get("email") || "", role: m.get("role"), owner: m.id === o.get("owner"),
        ver: u.appVer || hb.ver || "", device: u.appDevice || hb.name || "", seen: u.appVerAt || hb.at || 0, updateReq: m.get("updateReq") || 0 });
    }
    return { members: out, latest: await latestApk() };
  }
  if (d.op === "update") {
    for (const m of pick) await m.ref.set({ updateReq: Date.now() }, { merge: true });
    await log("update", "בקשת עדכון גרסה: " + pick.map((m) => m.get("name") || m.get("email")).join(", "));
    return { n: pick.length };
  }
  if (d.op === "reinstall") {
    const links = [];
    for (const m of pick) {
      let code = "";
      for (let i = 0; i < 5 && !code; i++) { const c = agentRand(8); if (!(await db.doc(`setupCodes/${c}`).get()).exists) code = c; }
      if (!code) continue;
      await db.doc(`setupCodes/${code}`).set({ kind: "re", org, orgName: o.get("name") || "", by: uid, byName: "On IT", at: Date.now(), exp: Date.now() + 7 * 86400000,
        uid: m.id, name: m.get("name") || "", email: String(m.get("email") || "").toLowerCase(), role: m.get("role"), settings: { contactsAsClients: true } });
      links.push({ uid: m.id, name: m.get("name") || m.get("email") || "", code, link: `https://rondorit.github.io/contacts/setup.html?c=${code}` });
    }
    // invitations still waiting: sent again
    const inv = await db.collection("invites").where("orgId", "==", org).get();
    for (const x of inv.docs) await x.ref.set({ at: Date.now(), resent: true }, { merge: true });
    await log("reinstall", "התקנה מחדש: " + links.map((l) => l.name).join(", "));
    return { links, invites: inv.size };
  }
  throw new HttpsError("invalid-argument", "op");
});

// 🛟 The platform manager entered the organisation (the web app wrote "enter" in supportLog): the owner is told on his
// devices, once per SUP_QUIET (supportEnters/{org}.at - the server's own note, closed to every client).
exports.supportEnterPush = onDocumentCreated("orgs/{org}/supportLog/{id}", async (ev) => {
  const org = ev.params.org, x = ev.data.data() || {};
  if (x.op !== "enter") return;
  const note = db.doc(`supportEnters/${org}`), now = Date.now(), plat = await platformOwner();
  const ok = await db.runTransaction(async (tx) => {
    const n = await tx.get(note);
    if (!supportEnterNotify(x, plat, n.exists ? n.get("at") : 0, now)) return false;
    tx.set(note, { at: now });
    return true;
  });
  if (!ok) return;
  const o = await db.doc(`orgs/${org}`).get(), s = o.get("support") || {};
  if (!o.exists || !(Number(s.until) > now) || !o.get("owner")) return;
  const till = s.mode === "done" ? "עד שהתמיכה מסיימת" : "עד " + new Date(Number(s.until)).toLocaleString("he-IL", { timeZone: "Asia/Jerusalem", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });
  await send([o.get("owner")], "🛟 מפעיל On IT נכנס לארגון", `מפעיל On IT עובד עכשיו בארגון ${o.get("name") || ""} בגישת התמיכה שפתחת (${till}). נגיעה כאן – לאשר, לראות את היומן או לסגור את הגישה.`, { kind: "support", org, doc: "support" });
});

/** What a code installs (no secrets) - for the setup page before signing in. */
exports.setupInfo = onCall({ maxInstances: 5 }, async (req) => {
  const code = String((req.data || {}).code || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  const s = code.length === 8 ? await db.doc(`setupCodes/${code}`).get() : null;
  if (!s || !s.exists) throw new HttpsError("not-found", "code");
  const v = s.data();
  return { kind: v.kind, name: v.name, orgName: v.orgName, client: v.client, role: v.role, used: !!v.usedAt, expired: !(v.exp > Date.now()), email: v.email ? v.email.replace(/^(.).*@/, "$1…@") : "" };
});

exports.setupRedeem = onCall({ maxInstances: 5 }, async (req) => {
  const d = req.data || {};
  const code = String(d.code || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (code.length !== 8) throw new HttpsError("invalid-argument", "code");
  const ref = db.doc(`setupCodes/${code}`), snap = await ref.get();
  if (!snap.exists) throw new HttpsError("not-found", "code");
  const v = snap.data();
  if (v.usedAt) throw new HttpsError("already-exists", "used");
  if (!(v.exp > Date.now())) throw new HttpsError("deadline-exceeded", "expired");
  const claim = async (by) => db.runTransaction(async (t) => {   // one use
    const cur = await t.get(ref);
    if (!cur.exists || cur.get("usedAt")) return false;
    t.update(ref, { usedAt: Date.now(), usedBy: by });
    return true;
  });
  const FV = admin.firestore.FieldValue;

  if (v.kind === "site") {   // 🛰️ the agent PC: an account of its own, no Google
    const pc = String(d.pc || "").trim().replace(/[\/\s]+/g, "-").slice(0, 63);
    if (!pc) throw new HttpsError("invalid-argument", "pc");
    const uid = "agent_" + agentRand(20).toLowerCase();
    let token;
    try { token = await admin.auth().createCustomToken(uid); }
    catch (e) { console.error("setupRedeem token", e.message); throw new HttpsError("failed-precondition", "token-permission"); }
    if (!(await claim(uid))) throw new HttpsError("already-exists", "used");
    const name = ("🛰️ " + pc + (v.client ? " · " + v.client : "")).slice(0, 120);
    await admin.auth().createUser({ uid, displayName: name });
    await db.doc(`orgs/${v.org}/members/${uid}`).set({ role: "agent", name, email: "", pc, client: v.client || "", clientPhone: v.clientPhone || "",
      byCode: true, bySetup: code, invitedBy: v.by || "", joined: FV.serverTimestamp() });
    await db.doc(`users/${uid}`).set({ currentOrg: v.org, orgs: [v.org], email: "" });
    return { kind: "site", token, org: v.org, orgName: v.orgName, client: v.client, clientPhone: v.clientPhone, settings: v.settings };
  }

  if (!req.auth || !req.auth.token.email) throw new HttpsError("unauthenticated", "google");
  // an e-mail + password account must have opened its verification link: the package may be tied to this address
  if (!verifiedEmail(req.auth.token)) throw new HttpsError("failed-precondition", "verify-email");
  const uid = req.auth.uid, email = verifiedEmail(req.auth.token), myName = setupClean(req.auth.token.name || email, 80);
  if (v.email && v.email !== email) throw new HttpsError("permission-denied", "email:" + v.email.replace(/^(.).*@/, "$1…@"));

  if (v.kind === "re") {   // 🔁 a reinstall (support): the same member comes back with his role and the organisation's settings
    const mref = db.doc(`orgs/${v.org}/members/${uid}`), m = await mref.get();
    if (!m.exists || (v.uid && v.uid !== uid)) throw new HttpsError("permission-denied", "email:" + (v.email || "").replace(/^(.).*@/, "$1…@"));
    if (!(await claim(uid))) throw new HttpsError("already-exists", "used");
    await db.doc(`users/${uid}`).set({ currentOrg: v.org, orgs: FV.arrayUnion(v.org), email }, { merge: true });
    await mref.set({ reinstalledAt: Date.now(), bySetup: code }, { merge: true });
    return { kind: "tech", org: v.org, orgName: v.orgName, role: m.get("role"), settings: v.settings, reinstall: true };
  }

  if (v.kind === "tech") {   // 👷 joins the organisation straight away
    const mref = db.doc(`orgs/${v.org}/members/${uid}`);
    if ((await mref.get()).exists) throw new HttpsError("already-exists", "member");
    if (!(await claim(uid))) throw new HttpsError("already-exists", "used");
    await mref.set({ email, name: v.name || myName, role: v.role, joined: FV.serverTimestamp(), bySetup: code, invitedBy: v.by || "" });
    if (Object.keys(v.mods || {}).length) await db.doc(`orgs/${v.org}`).update({ [`modules.u_${uid}`]: v.mods });
    await db.doc(`users/${uid}`).set({ currentOrg: v.org, orgs: FV.arrayUnion(v.org), email }, { merge: true });
    await db.doc(`invites/${email}`).delete().catch(() => { });
    return { kind: "tech", org: v.org, orgName: v.orgName, role: v.role, settings: v.settings };
  }

  // 🏢 / 👤 a new organisation for this user
  if (!(await claim(uid))) throw new HttpsError("already-exists", "used");
  const oref = db.collection("orgs").doc();
  const o = { name: v.name || myName, owner: uid, created: FV.serverTimestamp(), plan: v.kind, bySetup: code };
  if (v.kind === "solo") o.solo = true;
  if (Object.keys(v.mods || {}).length) o.modules = { role_tech: v.mods };
  if (v.settings && v.settings.aiLimit) o.aiDailyLimit = v.settings.aiLimit;
  if (v.settings && v.settings.botLimit) o.botDailyLimit = v.settings.botLimit;
  if (Object.keys(v.allowed || {}).length) o.allowed = v.allowed;   // 🧾 the plan: modules closed for the whole organisation
  await oref.set(o);
  await oref.collection("members").doc(uid).set({ email, name: myName, role: "admin", joined: FV.serverTimestamp(), bySetup: code });
  await ref.update({ madeOrg: oref.id }).catch(() => { });   // the one organisation this code opened (aiLimitOf)
  let botOn = false;
  if (v.bot && v.bot.pid) {   // 🤖 the bot prepared with the package: now it belongs to this organisation and answers
    try {
      const bref = db.doc(`waBot/${v.bot.pid}`), b = await bref.get();
      if (b.exists && b.get("pendingSetup") === code && !b.get("org")) { await bref.update({ org: oref.id, on: true, pendingSetup: FV.delete(), at: Date.now() }); botOn = true; }
    } catch (e) { console.error("setupRedeem bot", e.message); }
    const own = await platformOwner().catch(() => "");
    if (own) await send([own], botOn ? "🤖 הבוט של " + o.name + " פעיל" : "⚠️ הבוט של " + o.name + " לא חובר", botOn ? `העסק התקין את On IT – הבוט במספר ${v.bot.phone || v.bot.pid} עונה עכשיו ופותח קריאות אצלו.` : "החבילה הותקנה, אבל הבוט שהוכן לה לא נמצא. מחברים אותו בדף הניהול ← בוט וואטסאפ.", { kind: "bot", org: oref.id }).catch(() => { });
  }
  await db.doc(`users/${uid}`).set({ currentOrg: oref.id, orgs: FV.arrayUnion(oref.id), email }, { merge: true });
  for (const t of v.team || []) {   // the team from the preset: invitations (they join when they sign in)
    if (t.email === email) continue;
    await db.doc(`invites/${t.email}`).set({ orgId: oref.id, orgName: o.name, role: t.role, name: t.name, by: email, at: Date.now() }).catch(() => { });
  }
  return { kind: v.kind, org: oref.id, orgName: o.name, role: "admin", settings: v.settings, team: (v.team || []).length, bot: botOn };
});

// the membership of a code agent was removed (the manager disconnected it): its account goes too
exports.agentGone = onDocumentDeleted("orgs/{org}/members/{uid}", async (ev) => {
  const uid = ev.params.uid;
  if (!uid.startsWith("agent_")) return;
  await admin.auth().deleteUser(uid).catch(() => { });
  await db.doc(`users/${uid}`).delete().catch(() => { });
});

// ---------------------------------------------------------------- 🧾 Invoices & basic bookkeeping (Morning / Green Invoice)
// Documents are issued by Morning - registered with the Tax Authority, it asks for the allocation number (חשבוניות ישראל)
// itself; On IT keeps a copy of each document for the lists, the debts and the reports.
// acctKeys/{org} = {env, id, secret}: the organisation's API key - server only (no Firestore rule opens it to any device).
// orgs/{org}/acct/cfg = connection status (managers read it). orgs/{org}/invoices/{morningId} = the documents issued.
// The app asks through orgs/{org}/invReq/{id} {op, by, ...}; the answer is written on the same document.
const MORNING = { prod: "https://api.greeninvoice.co.il/api/v1", sandbox: "https://sandbox.d.greeninvoice.co.il/api/v1" };
const INV_TYPES = { 300: "חשבון עסקה", 305: "חשבונית מס", 320: "חשבונית מס / קבלה", 330: "חשבונית זיכוי", 400: "קבלה" };
const INV_PAY = [1, 2, 3, 4, 10, 11];   // cash, check, credit card, bank transfer, payment app (bit / PayBox), other
const INV_VAT = 0.18;
const mTok = new Map();
const r2 = (v) => Math.round((Number(v) || 0) * 100) / 100;
const ilDate = (t) => ilDay(t);

const secretBox = require("./secret-box");
const ACCT_KEY = process.env.ACCT_SECRET_KEY || "";
async function morningKey(org) {
  const k = (await db.doc(`acctKeys/${org}`).get()).data();
  if (!k || !k.id || !k.secret) throw new Error("not_connected");
  // 🔐 the secret is kept sealed (secret-box.js); a plain one from before is sealed now, once the server has its key
  if (ACCT_KEY && !secretBox.isSealed(k.secret)) await db.doc(`acctKeys/${org}`).update({ secret: secretBox.seal(k.secret, ACCT_KEY) }).catch((e) => console.error("acctKeys seal", org, e.message));
  k.secret = secretBox.open(k.secret, ACCT_KEY);
  return k;
}
async function morningTok(k, org, force) {
  const base = MORNING[k.env] || MORNING.prod;
  const c = mTok.get(org);
  if (!force && c && c.id === k.id && c.env === k.env && c.exp > Date.now()) return { tok: c.tok, base };
  const r = await fetch(base + "/account/token", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ id: k.id, secret: k.secret }) });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || !j.token) throw new Error("auth: " + String(j.errorMessage || j.message || r.status).slice(0, 200));
  mTok.set(org, { tok: j.token, id: k.id, env: k.env, exp: Date.now() + 45 * 60000 });
  return { tok: j.token, base };
}
async function morning(org, method, path, body, key) {
  const k = key || await morningKey(org);
  for (let i = 0; i < 2; i++) {
    const { tok, base } = await morningTok(k, org, i > 0);
    const r = await fetch(base + path, { method, headers: { "content-type": "application/json", Authorization: "Bearer " + tok }, body: body ? JSON.stringify(body) : undefined });
    if (r.status === 401 && i === 0) continue;
    const j = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error("morning " + r.status + ": " + String(j.errorMessage || j.message || "").slice(0, 300));
    return j;
  }
}

/** Who may issue: the owner (and support access), managers, or a member the manager gave the "acct" module. */
async function acctRights(org, uid) {
  const o = (await db.doc(`orgs/${org}`).get()).data() || {};
  if (o.allowed && o.allowed.acct === false) return { issue: false, manage: false };   // 🧾 not in the organisation's plan
  if (o.owner === uid) return { issue: true, manage: true };
  if (o.support && o.support.until > Date.now() && uid === await platformOwner()) return { issue: true, manage: true };
  const m = (await db.doc(`orgs/${org}/members/${uid}`).get()).data();
  if (!m || m.role === "agent") return { issue: false, manage: false };
  const mods = o.modules || {}, u = mods["u_" + uid], r = mods["role_" + m.role];
  let issue = m.role === "admin";
  if (r && r.acct !== undefined) issue = !!r.acct;
  if (u && u.acct !== undefined) issue = !!u.acct;
  return { issue, manage: m.role === "admin" && issue };
}

function invBody(d) {
  const type = Number(d.type);
  const lines = (Array.isArray(d.lines) ? d.lines : []).slice(0, 100).map((l) => ({
    description: String(l.name || "").trim().slice(0, 300), quantity: Number(l.qty) > 0 ? Number(l.qty) : 1, price: r2(l.price), currency: "ILS",
    vatType: d.vatIncluded ? 1 : 0   // 0 = the price is before VAT, 1 = VAT included
  })).filter((l) => l.description && l.price !== 0);
  const c = d.client || {};
  const body = {
    description: String(d.title || "").slice(0, 200), type, date: ilDate(), lang: d.lang === "en" ? "en" : "he", currency: "ILS", vatType: 0,
    rounding: false, signed: true, attachment: false,
    client: { name: String(c.name || "").slice(0, 120), phone: String(c.phone || "").slice(0, 30), emails: c.email ? [String(c.email).slice(0, 120)] : [],
      taxId: String(c.taxId || "").replace(/\D/g, "").slice(0, 9), add: true },
    remarks: String(d.remarks || "").slice(0, 1000)
  };
  // net / VAT / total as On IT calculates them (the reports use Morning's own numbers when it returns them)
  let gross = lines.reduce((s, l) => s + l.quantity * l.price, 0);
  const disc = Math.min(100, Math.max(0, Number(d.discountPct) || 0));
  gross = gross * (1 - disc / 100);
  const net = r2(d.vatIncluded ? gross / (1 + INV_VAT) : gross), vat = r2(net * INV_VAT);
  const calc = { net, vat, total: r2(net + vat) };
  if (type !== 400) {
    if (!lines.length) throw new Error("no_lines");
    body.income = lines;
    if (disc) body.discount = { amount: disc, type: "percentage" };
  }
  if (type === 320 || type === 400) {
    const pay = INV_PAY.includes(Number(d.payType)) ? Number(d.payType) : 4;
    const amount = type === 400 ? r2(d.amount) : calc.total;
    if (!(amount > 0)) throw new Error("no_amount");
    body.payment = [{ type: pay, price: amount, date: ilDate(), currency: "ILS" }];
    if (type === 400) { calc.net = 0; calc.vat = 0; calc.total = amount; }
  }
  if (d.linked) body.linkedDocumentIds = [String(d.linked).slice(0, 80)];
  if (!body.client.name) throw new Error("no_client");
  return { body, calc };
}

/** The document's address for the client (PDF), whatever shape Morning returns it in. */
function invUrl(x) {
  const u = x && x.url;
  if (typeof u === "string") return u;
  return u ? String(u.he || u.origin || u.en || Object.values(u)[0] || "") : "";
}
function invAlloc(x) {
  for (const k of Object.keys(x || {})) if (/alloc/i.test(k) && x[k] && typeof x[k] !== "object") return String(x[k]);
  return "";
}

async function invIssue(org, ref, d) {
  const { body, calc } = invBody(d);
  const made = await morning(org, "POST", "/documents", body);
  if (!made || !made.id) throw new Error("morning: no id");
  let full = {};
  try { full = await morning(org, "GET", "/documents/" + made.id); } catch (e) { /* the copy keeps On IT's numbers */ }
  const type = body.type;
  const num = (v, f) => (typeof v === "number" && isFinite(v) ? r2(v) : f);
  const total = num(full.amount, calc.total), vat = num(full.vat, calc.vat);
  const net = num(full.amountExcludeVat, type === 400 ? 0 : r2(total - vat));
  const sign = type === 330 ? -1 : 1;
  const inv = {
    mid: made.id, num: String(made.number || full.number || ""), type, typeName: INV_TYPES[type] || String(type), title: body.description,
    client: { name: body.client.name, phone: body.client.phone, email: (body.client.emails || [])[0] || "", taxId: body.client.taxId },
    net: sign * Math.abs(net), vat: sign * Math.abs(vat), total: sign * Math.abs(total), date: body.date, at: Date.now(), by: d.by,
    url: invUrl(made) || invUrl(full), alloc: invAlloc(full) || invAlloc(made),
    status: type === 305 || type === 300 ? "open" : type === 330 ? "credit" : "paid", payType: (body.payment || [{}])[0].type || null,
    linked: body.linkedDocumentIds ? body.linkedDocumentIds[0] : "", src: d.src && typeof d.src === "object" ? { kind: String(d.src.kind || "").slice(0, 20), id: String(d.src.id || "").slice(0, 80) } : null,
    env: (await morningKey(org)).env || "prod"
  };
  if (inv.status === "paid" && type !== 400) inv.paidAt = Date.now();
  await db.doc(`orgs/${org}/invoices/${made.id}`).set(inv);
  // a receipt (or invoice-receipt) for an open invoice closes it; a credit invoice marks the original as credited
  if (inv.linked) {
    const lref = db.doc(`orgs/${org}/invoices/${inv.linked}`);
    const l = await lref.get();
    if (l.exists) await lref.update(type === 330 ? { credited: admin.firestore.FieldValue.increment(Math.abs(inv.total)) } : { status: "paid", paidAt: Date.now(), paidBy: made.id });
  }
  return ref.update({ status: "done", inv, doneAt: Date.now() });
}

/** Payment status from Morning (0 open, 1 closed, 2 closed by hand, 3/4 being cancelled / cancelled). */
async function invRefresh(org, limit) {
  const qs = await db.collection(`orgs/${org}/invoices`).where("status", "==", "open").limit(limit || 60).get();
  let changed = 0;
  for (const d of qs.docs) {
    try {
      const x = await morning(org, "GET", "/documents/" + d.id);
      const st = Number(x.status);
      if (st === 1 || st === 2) { await d.ref.update({ status: "paid", paidAt: Date.now(), paidVia: "morning" }); changed++; }
      else if (st === 3 || st === 4) { await d.ref.update({ status: "canceled" }); changed++; }
      const a = invAlloc(x);
      if (a && !d.get("alloc")) await d.ref.update({ alloc: a });
    } catch (e) { if (/not_connected|auth/.test(e.message)) break; }
  }
  return changed;
}

/** A photo of an expense receipt / supplier invoice -> its details (AI). */
async function invScan(org, ref, d) {
  const key = process.env.ANTHROPIC_API_KEY;
  if (!key) throw new Error("ai_not_configured");
  const img = String(d.img || "");
  if (!img) throw new Error("no_image");
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: AI_MODEL, max_tokens: 1500, messages: [{ role: "user", content: [
      { type: "image", source: { type: "base64", media_type: "image/jpeg", data: img } },
      { type: "text", text: `This is a photo of an expense document (supplier tax invoice / receipt) of a small Israeli IT & communications business.
Read it. Amounts in ILS. Israel VAT is 18%: if only the total is printed, VAT = total * 18 / 118.
category: one of "ציוד וחומרים", "קבלני משנה", "רכב ודלק", "תקשורת וטלפון", "תוכנה ומנויים", "משרד", "אחר".
Return only JSON in <json></json>:
{"supplier":"","taxId":"","docNum":"","date":"YYYY-MM-DD","net":0,"vat":0,"total":0,"category":"","desc":"short Hebrew description of what was bought"}` }] }] })
  });
  const j = await r.json();
  if (!r.ok) throw new Error("api_" + r.status);
  const o = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join("")) || {};
  const s = (v, n) => String(v || "").trim().slice(0, n);
  const out = { supplier: s(o.supplier, 120), taxId: s(o.taxId, 12).replace(/\D/g, ""), docNum: s(o.docNum, 40), date: /^\d{4}-\d\d-\d\d$/.test(o.date) ? o.date : "",
    net: r2(o.net), vat: r2(o.vat), total: r2(o.total), category: s(o.category, 40), desc: s(o.desc, 200) };
  if (!out.total && out.net) out.total = r2(out.net + out.vat);
  return ref.update({ status: "done", scan: out, img: admin.firestore.FieldValue.delete(), doneAt: Date.now() });
}

exports.invReq = onDocumentCreated({ document: "orgs/{org}/invReq/{id}", timeoutSeconds: 120 }, async (ev) => {
  const ref = ev.data.ref, d = ev.data.data() || {}, org = ev.params.org;
  const fail = (e) => ref.update({ status: "error", error: String(e && e.message || e).slice(0, 300), secret: admin.firestore.FieldValue.delete(),
    img: admin.firestore.FieldValue.delete(), doneAt: Date.now() }).catch(() => { });
  // 🔒 once only: Firestore may deliver the same event twice, and a second run would issue a second tax invoice
  const mine = await db.runTransaction(async (t) => {
    const cur = await t.get(ref);
    if (!cur.exists || cur.get("claimedAt") || cur.get("status")) return false;
    t.update(ref, { claimedAt: Date.now() });
    return true;
  }).catch((e) => { console.error("invReq claim", e.message); return false; });
  if (!mine) return;
  try {
    const rights = await acctRights(org, d.by);
    if (d.op === "connect") {
      const secret = String(d.secret || "");
      await ref.update({ secret: admin.firestore.FieldValue.delete() });   // never left readable on the request
      if (!rights.manage) throw new Error("permission");
      const k = { env: d.env === "sandbox" ? "sandbox" : "prod", id: String(d.keyId || "").trim().slice(0, 100), secret: secret.trim().slice(0, 200) };
      if (!k.id || !k.secret) throw new Error("missing_key");
      mTok.delete(org);
      await morningTok(k, org, true);   // checks the key
      let biz = {};
      try { const b = await morning(org, "GET", "/businesses/me", null, k); biz = { name: String(b.name || "").slice(0, 120), taxId: String(b.taxId || "").slice(0, 12) }; } catch (e) { /* optional */ }
      await db.doc(`acctKeys/${org}`).set({ ...k, secret: secretBox.seal(k.secret, ACCT_KEY), at: Date.now(), by: d.by });
      await db.doc(`orgs/${org}/acct/cfg`).set({ provider: "morning", env: k.env, keyId: k.id, ok: true, at: Date.now(), by: d.by, biz, err: "" });
      return ref.update({ status: "done", biz, doneAt: Date.now() });
    }
    if (d.op === "disconnect") {
      if (!rights.manage) throw new Error("permission");
      mTok.delete(org);
      await db.doc(`acctKeys/${org}`).delete();
      await db.doc(`orgs/${org}/acct/cfg`).set({ ok: false, at: Date.now(), by: d.by, err: "" }, { merge: true });
      return ref.update({ status: "done", doneAt: Date.now() });
    }
    if (!rights.issue) throw new Error("permission");
    if (d.op === "issue") return await costCtx.run({ org, kind: "invoice" }, () => invIssue(org, ref, d));
    if (d.op === "refresh") return ref.update({ status: "done", changed: await invRefresh(org, 100), doneAt: Date.now() });
    if (d.op === "scan") { countReq(org, "invscan"); return await costCtx.run({ org, kind: "invscan" }, () => invScan(org, ref, d)); }
    throw new Error("bad_op");
  } catch (e) {
    console.error("invReq", org, d.op, e.message);
    if (/^auth/.test(e.message) && d.op !== "connect") await db.doc(`orgs/${org}/acct/cfg`).set({ ok: false, err: e.message.slice(0, 200), at: Date.now() }, { merge: true }).catch(() => { });
    return fail(e);
  }
});

// every two hours: open invoices that were paid (a receipt issued in Morning, a payment page) become "paid" in On IT
exports.invSync = onSchedule({ schedule: "every 2 hours", timeZone: "Asia/Jerusalem", timeoutSeconds: 300 }, async () => {
  const qs = await db.collection("acctKeys").get();
  for (const k of qs.docs) await invRefresh(k.id, 60).catch((e) => console.error("invSync", k.id, e.message));
});

// ---------------------------------------------------------------- 🗺️ router maps from Google Drive (source "cloud")
// The owner shares the Excel files (or a folder of them) with this server's service account (Viewer). Every 5 minutes the
// files' modified time is checked; a changed file is downloaded, read (MAC cell -> area -> name | apartment) and
// orgs/{org}/routerMap is rewritten (only the MACs that changed). Config: orgs/{org}.clients.mapSrc == "cloud",
// clients.mapDrive = [{ id, name }]. Status: clients.mapCloud = { at, ok, err, sa, files: [{ id, name, count, mod }] }.
const { readRouterMap: rmapParse } = require("./router-map");
const RMAP_XLSX = /\.(xlsx|xlsm|xls)$/i;
async function driveToken() {
  const { GoogleAuth } = require("google-auth-library");
  const auth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/drive.readonly"] });
  const client = await auth.getClient();
  const t = await client.getAccessToken();
  let sa = "";
  try { sa = (await auth.getCredentials()).client_email || ""; } catch (e) { sa = ""; }
  return { token: t.token || t, sa };
}
async function driveGet(token, url) {
  const r = await fetch(url, { headers: { authorization: "Bearer " + token } });
  if (r.ok) return r;
  const t = await r.text().catch(() => "");
  if (/SERVICE_DISABLED|has not been used|accessNotConfigured/i.test(t)) {   // the Drive API is off in this project: turn it on once
    const { token: gt, project } = await gcpToken();
    await fetch(`https://serviceusage.googleapis.com/v1/projects/${project}/services/drive.googleapis.com:enable`,
      { method: "POST", headers: { authorization: "Bearer " + gt, "content-type": "application/json" }, body: "{}" }).catch(() => {});
    throw new Error("drive_api_enabling");
  }
  throw new Error(r.status === 404 ? "not_shared" : "drive_" + r.status);
}
const DRIVE = "https://www.googleapis.com/drive/v3/files";
const DQ = "supportsAllDrives=true&includeItemsFromAllDrives=true";
/** The files behind the configured entries (a file, or a folder -> its Excel files). */
async function rmapFiles(token, entries) {
  const out = [];
  for (const e of entries) {
    const m = await (await driveGet(token, `${DRIVE}/${encodeURIComponent(e.id)}?fields=id,name,mimeType,modifiedTime&${DQ}`)).json();
    if (!e.name) e.name = m.name;
    if (m.mimeType === "application/vnd.google-apps.folder") {
      const q = encodeURIComponent(`'${m.id}' in parents and trashed = false`);
      const l = await (await driveGet(token, `${DRIVE}?q=${q}&fields=files(id,name,mimeType,modifiedTime)&pageSize=200&${DQ}`)).json();
      for (const f of l.files || []) if (RMAP_XLSX.test(f.name) || f.mimeType === "application/vnd.google-apps.spreadsheet") out.push({ ...f, folder: m.name });
    } else out.push(m);
  }
  return out;
}
async function rmapCloudSync(org, force) {
  const ref = db.doc(`orgs/${org}`), o = (await ref.get()).data() || {}, c = o.clients || {};
  if (c.mapSrc !== "cloud") return { off: true };
  const entries = (Array.isArray(c.mapDrive) ? c.mapDrive : []).filter((x) => x && x.id).slice(0, 30).map((x) => ({ ...x }));
  const before = JSON.stringify(entries.map((e) => ({ id: e.id, kind: e.kind || "", name: e.name || "" })));
  const prev = c.mapCloud || {};
  const { token, sa } = await driveToken();
  let files;
  try { files = await rmapFiles(token, entries); }
  catch (e) { await ref.update({ "clients.mapCloud": { ...prev, at: Date.now(), ok: false, err: e.message, sa } }); return { error: e.message, sa }; }
  const sig = files.map((f) => f.id + "@" + f.modifiedTime).join("|");
  if ((Number(c.mapCloudReq) || 0) > (Number(prev.at) || 0)) force = true;   // "check now" from the phone
  if (!force && prev.sig === sig && prev.ok) { if (prev.sa !== sa) await ref.update({ "clients.mapCloud.sa": sa }); return { same: true, sa }; }
  const docs = {}, info = [], errs = [];
  for (const f of files) {
    try {
      const url = f.mimeType === "application/vnd.google-apps.spreadsheet"
        ? `${DRIVE}/${f.id}/export?mimeType=${encodeURIComponent("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")}`
        : `${DRIVE}/${f.id}?alt=media&${DQ}`;
      const buf = Buffer.from(await (await driveGet(token, url)).arrayBuffer());
      const tmp = require("os").tmpdir() + "/rmap-" + f.id + ".xlsx";
      require("fs").writeFileSync(tmp, buf);
      let n = 0;
      for (const b of rmapParse(tmp)) {
        if (docs[b.key]) { errs.push(`${b.mac} כבר ב-${docs[b.key].file}`); continue; }
        docs[b.key] = rmapDoc(b, f.name); n++;
      }
      require("fs").unlinkSync(tmp);
      info.push({ id: f.id, name: f.name, count: n, mod: f.modifiedTime || "" });
    } catch (e) { info.push({ id: f.id, name: f.name, count: 0, err: e.message }); errs.push(f.name + ": " + e.message); }
  }
  const w = await rmapWrite(org, docs, "cloud");
  // the names of the linked files / folders, for the lists in the apps
  const named = entries.map((e) => ({ id: e.id, kind: e.kind || "", name: e.name || "" }));
  const upd = { "clients.mapCloud": { at: Date.now(), ok: !errs.length, err: errs.slice(0, 5).join(" · "), sa, sig, files: info, put: w.put, gone: w.gone } };
  if (JSON.stringify(named) !== before) upd["clients.mapDrive"] = named;
  await ref.update(upd);
  return { ok: true, count: Object.keys(docs).length, ...w, files: info, errs, sa };
}
/** The record of one router (the same shape the Windows agent and the phone write). */
function rmapDoc(b, file) {
  if (b.table) {   // 📋 a table sheet (e.g. הורייזן): the row's own columns
    const owner = String(b.owner || "").trim();
    return { mac: b.mac, owner, names: owner ? [owner] : [], share: "", area: "", house: b.house || "", units: [], f: b.f || [], file: file || "", cell: b.cell || "" };
  }
  const units = (b.units || []).map((u) => ({ apt: String(u.apt || ""), name: String(u.name || "").trim() }));
  const names = [...new Set(units.map((u) => u.name).filter(Boolean))];
  const nums = [...new Set(units.map((u) => Number(u.apt)).filter((x) => Number.isFinite(x) && x > 0))].sort((a, b2) => a - b2), rg = [];
  for (let i = 0; i < nums.length; i++) { let j = i; while (j + 1 < nums.length && nums[j + 1] === nums[j] + 1) j++; rg.push(i === j ? String(nums[i]) : nums[i] + "\u2013" + nums[j]); i = j; }
  const share = [b.area || "", rg.join(", ")].filter(Boolean).join(" ");
  return { mac: b.mac, owner: names.length ? names.join(", ") : "דירות " + share, names, share, area: b.area || "", units, file: file || "", cell: b.cell || "" };
}
/** Rewrites orgs/{org}/routerMap: changed records set, missing ones deleted. */
async function rmapWrite(org, docs, src) {
  const col = db.collection(`orgs/${org}/routerMap`), old = {};
  (await col.get()).forEach((d) => { old[d.id] = JSON.stringify({ ...d.data(), upd: null, src: null }); });
  const put = [], gone = [];
  for (const [k, v] of Object.entries(docs)) if (old[k] !== JSON.stringify({ ...v, upd: null, src: null })) put.push([k, v]);
  for (const k of Object.keys(old)) if (!docs[k]) gone.push(k);
  const ops = put.map(([k, v]) => (b) => b.set(col.doc(k), { ...v, src, upd: Date.now() })).concat(gone.map((k) => (b) => b.delete(col.doc(k))));
  for (let i = 0; i < ops.length; i += 400) { const b = db.batch(); ops.slice(i, i + 400).forEach((f) => f(b)); await b.commit(); }
  return { put: put.length, gone: gone.length };
}
exports.routerMapSync = onSchedule({ schedule: "every 5 minutes", timeZone: "Asia/Jerusalem", timeoutSeconds: 300, memory: "512MiB" }, async () => {
  const qs = await db.collection("orgs").where("clients.mapSrc", "==", "cloud").get();
  for (const o of qs.docs) if (o.get("suspended") !== true) await rmapCloudSync(o.id, false).catch((e) => console.error("routerMapSync", o.id, e.message));
});
// ---------------------------------------------------------------- 📡 the network table from Google Drive (source "cloud")
// One Excel / Google Sheets / CSV file shared with the service account (Viewer): every 5 minutes its modified time is
// checked; a change -> the sheet is read and orgs/{org}/netRecs rewritten (only the MACs that changed).
// Config: clients.netSrc == "cloud", clients.netDrive = { id, name }, clients.net = { on, table (sheet), owner }.
// Status: clients.netCloud = { at, ok, err, sa, sig, name, sheets, sheet, headers, owner, count, put, gone }.
const { readNetTable, netDocs } = require("./net-table");
async function netCloudSync(org, force) {
  const ref = db.doc(`orgs/${org}`), o = (await ref.get()).data() || {}, c = o.clients || {};
  if (c.netSrc !== "cloud") return { off: true };
  const prev = c.netCloud || {}, net = c.net || {}, d = c.netDrive || {};
  const { token, sa } = await driveToken();
  const fail = async (err) => { await ref.update({ "clients.netCloud": { ...prev, at: Date.now(), ok: false, err, sa } }); return { error: err, sa }; };
  if (!d.id) return fail("no_file");
  let m;
  try { m = await (await driveGet(token, `${DRIVE}/${encodeURIComponent(d.id)}?fields=id,name,mimeType,modifiedTime&${DQ}`)).json(); }
  catch (e) { return fail(e.message); }
  const sig = m.id + "@" + m.modifiedTime + "#" + (net.table || "") + "#" + (net.owner || "");
  if ((Number(c.netCloudReq) || 0) > (Number(prev.at) || 0)) force = true;   // "check now" from the phone / the PC
  if (!force && prev.sig === sig && prev.ok) { if (prev.sa !== sa) await ref.update({ "clients.netCloud.sa": sa }); return { same: true, sa }; }
  let t;
  try {
    const url = m.mimeType === "application/vnd.google-apps.spreadsheet"
      ? `${DRIVE}/${m.id}/export?mimeType=${encodeURIComponent("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")}`
      : `${DRIVE}/${m.id}?alt=media&${DQ}`;
    t = readNetTable(Buffer.from(await (await driveGet(token, url)).arrayBuffer()), net.table || "");
  } catch (e) { return fail(e.message); }
  const r = netDocs(t.headers, t.rows, net.owner || "");
  const status = { at: Date.now(), sa, sig, name: m.name, sheets: t.sheets.slice(0, 50), sheet: t.sheet, headers: t.headers.slice(0, 80) };
  if (r.error) { await ref.update({ "clients.netCloud": { ...status, ok: false, err: r.error } }); return { error: r.error, ...status }; }
  const w = net.on === false ? { put: 0, gone: 0 } : await netWrite(org, r.docs);
  const upd = { "clients.netCloud": { ...status, ok: true, err: "", owner: r.owner, count: Object.keys(r.docs).length, put: w.put, gone: w.gone } };
  if (d.name !== m.name) upd["clients.netDrive.name"] = m.name;
  await ref.update(upd);
  return { ok: true, count: Object.keys(r.docs).length, ...w, sa };
}
/** Rewrites orgs/{org}/netRecs: changed records set, missing ones deleted. */
async function netWrite(org, docs) {
  const col = db.collection(`orgs/${org}/netRecs`), old = {};
  (await col.get()).forEach((x) => { const v = x.data(); old[x.id] = JSON.stringify({ mac: v.mac, owner: v.owner, house: v.house, f: v.f, k: v.k }); });
  const put = [], gone = [];
  for (const [k, v] of Object.entries(docs)) if (old[k] !== JSON.stringify(v)) put.push([k, v]);
  for (const k of Object.keys(old)) if (!docs[k]) gone.push(k);
  const ops = put.map(([k, v]) => (b) => b.set(col.doc(k), { ...v, src: "cloud", upd: Date.now() })).concat(gone.map((k) => (b) => b.delete(col.doc(k))));
  for (let i = 0; i < ops.length; i += 400) { const b = db.batch(); ops.slice(i, i + 400).forEach((f) => f(b)); await b.commit(); }
  return { put: put.length, gone: gone.length };
}
exports.netTableSync = onSchedule({ schedule: "every 5 minutes", timeZone: "Asia/Jerusalem", timeoutSeconds: 300, memory: "512MiB" }, async () => {
  const qs = await db.collection("orgs").where("clients.netSrc", "==", "cloud").get();
  for (const o of qs.docs) if (o.get("suspended") !== true) await netCloudSync(o.id, false).catch((e) => console.error("netTableSync", o.id, e.message));
});

/** "Check now" / the service account's address to share with. Managers only. */
exports.routerMapNow = onCall({ timeoutSeconds: 300, memory: "512MiB" }, async (req) => {
  const org = String((req.data || {}).org || "");
  if (!req.auth || !org) throw new HttpsError("unauthenticated", "auth");
  const m = await db.doc(`orgs/${org}/members/${req.auth.uid}`).get();
  const o = (await db.doc(`orgs/${org}`).get()).data() || {};
  if (m.get("role") !== "admin" && o.owner !== req.auth.uid) throw new HttpsError("permission-denied", "admin");
  if ((req.data || {}).saOnly) return { sa: (await driveToken()).sa };
  if ((req.data || {}).net) return netCloudSync(org, true);   // 📡 the network table
  return rmapCloudSync(org, true);
});
