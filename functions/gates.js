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
// 🛰️ The monitoring is the other way round: a customer does not have it unless the platform opened it (allowed.monitor === true),
// so only "true" is kept for it. The platform's own organisation always has it (the apps decide that).
const PLAN_MODS = ["tickets", "tasks", "projects", "quotes", "maint", "reports", "clients", "ai", "calendar", "reminders", "attend", "acct", "plans", "route", "vault", "bot"];
// Modules split out of another one: closed with their parent unless the plan says otherwise (allowed.{k} true / false).
const PLAN_PARENT = {"catalog": "quotes", "qcheck": "quotes", "alu": "plans", "flow": "plans", "lists": "reminders", "transcribe": "ai", "loans": "maint"};
const PLAN_OPT_IN = ["monitor"];
function planMods(m) {
  const out = {};
  for (const k of PLAN_MODS) if (m && m[k] === false) out[k] = false;
  for (const k of PLAN_OPT_IN) if (m && m[k] === true) out[k] = true;
  for (const k of Object.keys(PLAN_PARENT)) if (m && typeof m[k] === "boolean") out[k] = m[k];
  return out;
}

// the AI requests each module's screens send (the same split as Modules.AI / modOn("ai") in the apps); no kind = the supplier search
const PLAN_AI = { ai: ["search", "venue", "meeting", "remind", "recipe", "translate", "quote", "projplan", "findsetting"], quotes: ["projplan"], qcheck: ["quote"], transcribe: ["transcribe", "meetsum"], plans: ["sketch", "wallscan"], flow: ["flowscan"] };
/** Is a module closed by the plan: its own mark, else its parent's (a split module follows the one it came from). */
const planClosed = (allowed, key) => { const a = allowed || {}; if (typeof a[key] === "boolean") return !a[key]; if (PLAN_OPT_IN.includes(key)) return true; return PLAN_PARENT[key] ? planClosed(a, PLAN_PARENT[key]) : false; };
const planKeysOf = (kind) => Object.keys(PLAN_AI).filter((k) => PLAN_AI[k].includes(kind || "search"));

// The signed-in e-mail, lower case - only when it is verified. Google accounts always are; an e-mail + password account
// is after its verification link was opened. "" otherwise: an unverified address proves nothing about who signed up with it.
function verifiedEmail(token) {
  if (!token || !token.email || token.email_verified !== true) return "";
  return String(token.email).toLowerCase();
}

// 🗑️ "Delete my account" from the app: what the server does with the request.
// "ok" - deletes; "owner" - he owns an organisation: its data belongs to a whole team, so it is closed by request and never here.
function accountDeleteGate(auth, confirm, ownedOrgs) {
  if (!auth || !auth.uid) return "login";
  if (String(auth.uid).startsWith("agent_")) return "agent";   // a monitoring PC is disconnected by its manager
  if (confirm !== "DELETE") return "confirm";
  return Number(ownedOrgs) > 0 ? "owner" : "ok";
}

// 🛟 The owner hears when the platform manager enters his organisation in support mode. Only a real "enter" line that the
// platform manager wrote counts, and not again within SUP_QUIET (the web app writes "enter" on every reload).
const SUP_QUIET = 30 * 60000;
function supportEnterNotify(log, platformUid, lastAt, now) {
  if (!log || log.op !== "enter" || !platformUid || log.by !== platformUid) return false;
  return !(Number(lastAt) > now - SUP_QUIET);
}

// 🤖🤖 An organisation can have several bot numbers (e.g. one per body it serves), each with its own menu and greeting.
// Which number speaks to a client: the one the ticket came through, else the one the client last wrote to, else the first.
// pids: the organisation's active numbers, in a fixed order; lastIn: {pid: when this client last wrote to it}.
function pickBot(pids, ticketPid, lastIn) {
  pids = Array.isArray(pids) ? pids : [];
  if (!pids.length) return "";
  if (ticketPid && pids.includes(String(ticketPid))) return String(ticketPid);
  let best = "", at = 0;
  for (const p of pids) { const t = Number((lastIn || {})[p]) || 0; if (t > at) { at = t; best = p; } }
  return best || pids[0];
}

// 🏷️ What the AI read on an equipment label in a client's photo -> clean fields. A MAC is 12 hex digits whatever the separators;
// anything else is dropped (a serial that merely looks like one stays a serial). Passwords / PINs on the label are never kept.
function labelFields(o) {
  o = o && typeof o === "object" ? o : {};
  const s = (v, n) => String(v == null ? "" : v).replace(/[\u0000-\u001f<>]/g, " ").trim().slice(0, n);
  const k = String(o.mac == null ? "" : o.mac).toUpperCase().replace(/[^0-9A-F]/g, "");
  const mac = k.length === 12 && !/^(0{12}|F{12})$/.test(k) ? k.match(/../g).join(":") : "";
  const out = { mac, serial: s(o.serial, 40), model: s(o.model, 60), brand: s(o.brand, 40) };
  out.any = !!(out.mac || out.serial || out.model);
  return out;
}

// 🚫 The bot's exclusion list: people the WhatsApp bot does not answer (family, a supplier, a partner...).
// An entry matches by its phone (the last 9 digits, any prefix: 050…, +972 50…, 97250…) or, for the phone bot, by the exact
// WhatsApp name. Entries without either never match.
function phoneKey(p) {
  const d = String(p == null ? "" : p).replace(/\D/g, "");
  return d.length >= 7 ? d.slice(-9) : "";
}
function botSkipMatch(items, phone, name) {
  const k = phoneKey(phone), n = String(name == null ? "" : name).trim().toLowerCase();
  for (const it of Array.isArray(items) ? items : []) {
    if (!it || typeof it !== "object") continue;
    const ik = phoneKey(it.phone);
    if (ik && k && ik === k) return it;
    const nn = String(it.name == null ? "" : it.name).trim().toLowerCase();
    if (!ik && nn && n && nn === n) return it;   // a name only: an entry without a phone
  }
  return null;
}

// 📐 What the AI read on a sketch beyond walls and points: heights, "surface mounted", furniture, cable trays and the
// ceiling height -> clean values for the plan (numbers clamped, unknown kinds dropped, at most a few hundred of each).
const FURN_KINDS = ["desk", "table", "reception", "closet", "shelf", "low", "sofa", "kitchen", "bench", "custom"];
const TRAY_KINDS = ["wall", "skirt", "ceil", "pipe", "split", "panel", "ladder", "floor", "flex"];
function sketchExtras(o, H) {
  o = o && typeof o === "object" ? o : {};
  const num = (v, a, b) => { const x = Number(v); return isFinite(x) && v !== null && v !== "" ? Math.max(a, Math.min(b, x)) : null; };
  const m = (v) => { let x = num(v, 0, 600); if (x == null) return null; if (x > 6) x = x / 100; return Math.round(x * 100) / 100; };   // "110" (cm) or 1.1 (m)
  const pt = (p) => Array.isArray(p) && p.length === 2 && num(p[0], 0, 1000) != null && num(p[1], 0, H) != null ? [num(p[0], 0, 1000), num(p[1], 0, H)] : null;
  const furn = (Array.isArray(o.furn) ? o.furn : []).slice(0, 200).filter((f) => f && FURN_KINDS.includes(f.kind) && num(f.x, 0, 1000) != null && num(f.y, 0, H) != null).map((f) => {
    const r = { kind: f.kind, x: num(f.x, 0, 1000), y: num(f.y, 0, H), rot: Math.round(num(f.rot, -360, 360) || 0) };
    for (const k of ["w", "d", "h"]) { const v = m(f[k]); if (v && v >= 0.1) r[k] = Math.min(v, 6); }
    if (f.kind === "custom" && f.name) r.name = String(f.name).slice(0, 40);
    return r;
  });
  const trays = (Array.isArray(o.trays) ? o.trays : []).slice(0, 200).filter((t) => t && TRAY_KINDS.includes(t.kind)).map((t) => {
    const r = { kind: t.kind, pts: (Array.isArray(t.pts) ? t.pts : []).slice(0, 40).map(pt).filter(Boolean) };
    const h = m(t.h); if (h != null && t.kind !== "ceil") r.h = h;
    return r;
  }).filter((t) => t.pts.length >= 2);
  const c = m(o.ceilM);
  return { furn, trays, ceilM: c && c >= 2 && c <= 6 ? c : null };
}
/** The height / surface mark of one point from the AI (only when it was written on the sketch). */
function itemExtra(x) {
  const out = {};
  const v = x && x.h != null && x.h !== "" ? Number(x.h) : NaN;
  if (isFinite(v) && v > 0) { const h = v > 6 ? v / 100 : v; if (h <= 6) out.h = Math.round(h * 100) / 100; }
  if (x && (x.surf === true || x.surf === "true")) out.surf = true;
  return out;
}

// The AI's reading of a wall photo, made safe: the wall's size (m) and corners (fractions of the picture), and the
// furniture in front of it as boxes in fractions of the picture (x from the left, y from the top).
const WALL_FURN = ["desk", "table", "reception", "closet", "shelf", "low", "sofa", "kitchen", "bench", "custom"];
function wallScanClean(o) {
  o = o && typeof o === "object" ? o : {};
  const n = (v, a, b) => { const x = Number(v); return isFinite(x) ? Math.max(a, Math.min(b, x)) : null; };
  const out = { conf: ["low", "medium", "high"].includes(o.conf) ? o.conf : "low", basis: String(o.basis || "").slice(0, 160) };
  const w = n(o.wallW, 0, 60), h = n(o.wallH, 0, 12);
  if (w >= 0.5) out.wallW = Math.round(w * 100) / 100;
  if (h >= 1.5) out.wallH = Math.round(h * 100) / 100;
  const c = o.corners;
  if (Array.isArray(c) && c.length === 4 && c.every((p) => Array.isArray(p) && p.length === 2 && n(p[0], 0, 1) != null && n(p[1], 0, 1) != null)) out.corners = c.map((p) => [n(p[0], 0, 1), n(p[1], 0, 1)]);
  out.furn = (Array.isArray(o.furn) ? o.furn : []).slice(0, 20).map((f) => {
    if (!f || typeof f !== "object") return null;
    const a = [n(f.x1, 0, 1), n(f.x2, 0, 1), n(f.y1, 0, 1), n(f.y2, 0, 1)];
    if (a.some((v) => v == null)) return null;
    const x1 = Math.min(a[0], a[1]), x2 = Math.max(a[0], a[1]), y1 = Math.min(a[2], a[3]), y2 = Math.max(a[2], a[3]);
    if (x2 - x1 < 0.02 || y2 - y1 < 0.02) return null;
    return { kind: WALL_FURN.includes(f.kind) ? f.kind : "custom", name: String(f.name || "").slice(0, 40), x1, x2, y1, y2 };
  }).filter(Boolean);
  return out;
}

// 🧩 A switch with no address of its own (an unmanaged one): nothing can be asked of it, but the devices behind it say how it is.
// kids: the monitored devices chosen for it. One that answers = the switch passes traffic (up). All of them down, and at least two -
// down (one device alone cannot tell its own fault from the switch's). Anything else is unknown. A paused device, a computer that is
// off (away) and another such switch say nothing.
function behindState(kids) {
  const k = (Array.isArray(kids) ? kids : []).filter((x) => x && x.on !== false && x.check !== "behind");
  const up = k.filter((x) => x.st === "up" || x.st === "slow").length, down = k.filter((x) => x.st === "down").length, away = k.filter((x) => x.st === "away").length;
  const st = up ? "up" : down >= 2 && down === k.length - away ? "down" : "unknown";
  return { st, up, down, n: k.length };
}

// 🔌 The Forti / switch a device is read from did not give its table: "unknown", never "down" (31/12: a Forti address that stopped
// answering painted a client's working line red). err "SNMP" = was seen before; "SNMP-new" = never seen yet.
const isBlind = (d) => !!d && d.st === "unknown" && d.err === "SNMP";

// 🧭 Diagrams (web/flow.html): what the AI read from a photo, from handwriting on the page or from a description, cleaned.
// The AI works in a grid 0..1000 wide and 0..H high; x, y are the middle of a shape. "known" = the short names (N1, N2...) of
// shapes already on the page, which edges and labels may point to.
const FLOW_TYPES = ["start", "proc", "dec", "io", "doc", "sub", "person", "wait", "note", "lane", "db", "svc", "cloud",
  "inet", "fw", "router", "sw", "ap", "server", "pc", "laptop", "printer", "phone", "cam", "nvr", "nas", "ups", "ont", "mobile", "rack", "site", "text", "patch", "pbx", "iot", "tv"];
const FLOW_LINES = ["solid", "dash", "dot", "fiber", "wifi"];
function flowClean(o, known) {
  o = o && typeof o === "object" ? o : {};
  const n = (v, a, b) => { const x = Number(v); return isFinite(x) ? Math.max(a, Math.min(b, x)) : a; };
  const idOf = (v) => { const s = String(v == null ? "" : v).trim(); return /^[A-Za-z0-9_-]{1,24}$/.test(s) ? s : ""; };
  const txt = (v, m) => String(v == null ? "" : v).replace(/[\u0000-\u0008\u000B-\u001F]/g, " ").trim().slice(0, m);
  const H = n(o.H || 700, 100, 4000), old = new Set((Array.isArray(known) ? known : []).map(idOf).filter(Boolean)), seen = new Set();
  const nodes = [];
  for (const x of (Array.isArray(o.nodes) ? o.nodes : []).slice(0, 200)) {
    const id = idOf(x && x.id);
    if (!id || seen.has(id) || old.has(id) || !FLOW_TYPES.includes(x.t)) continue;
    seen.add(id);
    const sub = txt(x.sub, 80);
    nodes.push({ id, t: x.t, x: Math.round(n(x.x, 0, 1000)), y: Math.round(n(x.y, 0, H)), w: Math.round(n(x.w, 0, 1000)), h: Math.round(n(x.h, 0, H)), text: txt(x.text, 200), ...(sub ? { sub } : {}) });
  }
  const edges = [], pairs = new Set();
  for (const x of (Array.isArray(o.edges) ? o.edges : []).slice(0, 400)) {
    const a = idOf(x && x.a), b = idOf(x && x.b), ok = (v) => seen.has(v) || old.has(v);
    if (!a || !b || a === b || !ok(a) || !ok(b) || pairs.has(a + ">" + b)) continue;
    pairs.add(a + ">" + b);
    edges.push({ a, b, text: txt(x.text, 60), ...(FLOW_LINES.includes(x.line) && x.line !== "solid" ? { line: x.line } : {}), ...(["end", "both", "none"].includes(x.arr) ? { arr: x.arr } : {}) });
  }
  const labels = (Array.isArray(o.labels) ? o.labels : []).slice(0, 200).map((x) => ({ id: idOf(x && x.id), text: txt(x && x.text, 200) })).filter((x) => old.has(x.id) && x.text);
  return { title: txt(o.title, 120), kind: ["flow", "tech", "net"].includes(o.kind) ? o.kind : "", H, nodes, edges, labels,
    notes: (Array.isArray(o.notes) ? o.notes : []).slice(0, 6).map((x) => txt(x, 300)).filter(Boolean) };
}

module.exports = { flowClean, FLOW_TYPES, behindState, isBlind, accountDeleteGate, wallScanClean, WALL_FURN, sketchExtras, itemExtra, botSkipMatch, phoneKey, labelFields, pickBot, supportEnterNotify, SUP_QUIET, qrDecide, planKeysOf, planMods, planClosed, PLAN_PARENT, verifiedEmail, QR_HOUR, QR_DAY, PLAN_MODS, PLAN_OPT_IN };
