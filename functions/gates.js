// Pure decisions of the server (no database), kept apart so they can be tested: node --test test/
// - the QR page's limit of tickets per client page
// - the plan: which modules can be closed, and which AI requests a closed module blocks

const QR_HOUR = 5, QR_DAY = 20;
function qrDecide(v, text, now, day) {
  v = v || {};
  const hits = (Array.isArray(v.hits) ? v.hits : []).filter((x) => x > now - 3600000);
  const same = v.day === day, n = same ? v.n || 0 : 0, blocked = same ? v.blocked || 0 : 0;
  const h = require("crypto").createHash("sha1").update(String(text).trim().toLowerCase()).digest("hex").slice(0, 16);
  if (v.last === h && v.lastAt > now - 3600000) return { r: "dup", set: { hits, day, n, blocked, last: h, lastAt: v.lastAt, toldDay: v.toldDay || "" } };
  if (hits.length >= QR_HOUR || n >= QR_DAY) return { r: v.toldDay === day ? "full" : "first", set: { hits, day, n, blocked: blocked + 1, last: v.last || "", lastAt: v.lastAt || 0, toldDay: day } };
  hits.push(now);
  return { r: "ok", set: { hits, day, n: n + 1, blocked, last: h, lastAt: now, toldDay: v.toldDay || "" } };
}

// 🧾 The modules a plan can close for a whole organisation (orgs/{org}.allowed = {key: false}); only "false" is kept.
const PLAN_MODS = ["tickets", "tasks", "projects", "quotes", "maint", "reports", "clients", "ai", "calendar", "reminders", "attend", "acct", "monitor"];
function planMods(m) {
  const out = {};
  for (const k of PLAN_MODS) if (m && m[k] === false) out[k] = false;
  return out;
}

// the AI requests each module's screens send (the same split as Modules.AI / modOn("ai") in the apps); no kind = the supplier search
const PLAN_AI = { ai: ["search", "venue", "meeting", "remind", "recipe", "translate", "quote", "projplan", "transcribe", "meetsum", "findsetting"], quotes: ["quote", "projplan"] };
const planKeysOf = (kind) => Object.keys(PLAN_AI).filter((k) => PLAN_AI[k].includes(kind || "search"));

// The calendar day in Israel (YYYY-MM-DD, summer time included): the daily limits and counters start again at midnight in
// Israel, not at 02:00 / 03:00 (midnight UTC).
const IL_DAY = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Jerusalem", year: "numeric", month: "2-digit", day: "2-digit" });
const ilDay = (t) => IL_DAY.format(new Date(t || Date.now()));

// 🔒 Who gets the paid services (AI, Maps, speech) - the part that needs no more reads. o = the organisation's document data
// (null = no such organisation). A number = the daily limit; null = "not known yet": only a business / private setup package
// that this owner used can still make it a customer (setupKnown).
function aiLimitFirst(org, o, dflt) {
  if (!o || o.suspended === true) return 0;
  const v = Number(o.aiDailyLimit);
  if (v > 0) return v;
  if (org === "beki" || o.pilot === true) return dflt;
  return null;
}
const setupKnown = (sc, org, owner) => !!sc && ["biz", "solo"].includes(sc.kind) && !!owner && sc.usedBy === owner && (!sc.madeOrg || sc.madeOrg === org);

// 🔒 A setup package that makes an owner (biz / solo) or a manager is for one named Google account.
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const pkgNeedsEmail = (kind, role) => kind === "biz" || kind === "solo" || (kind === "tech" && role === "admin");
const pkgEmailOk = (kind, role, email) => !pkgNeedsEmail(kind, role) || EMAIL.test(String(email || "").trim());

// 🔒 A bot the platform switched off: only the platform's owner switches it back on.
const botLocked = (bot, by, platformOwner) => !!bot && bot.on === false && bot.offBy === "platform" && !(platformOwner && by === platformOwner);

// 🔒 Failed pre-pilot tests become issues in the private repo only from the platform's own organisation and pilot organisations.
const qaReports = (org, o) => org === "beki" || (!!o && o.pilot === true && o.suspended !== true);

module.exports = {
  ilDay, aiLimitFirst, setupKnown, pkgNeedsEmail, pkgEmailOk, botLocked, qaReports, qrDecide, planKeysOf, planMods, QR_HOUR, QR_DAY, PLAN_MODS };
