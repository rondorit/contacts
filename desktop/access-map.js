// 🗺️ The router map out of an Access file (1.9.28): no drawn sheet is needed when the file already says who sits behind which router.
// Two tables are looked for: the network points (a row per MAC, with a key column) and the residents (each row pointing at a
// network point through a column of the same name, e.g. "מזהה_נקודה"). Every point that has a MAC and at least one resident
// becomes one map record: the MAC, the point's own name (שיוך) and the residents with their apartment numbers.
const fs = require("fs");

const macKey = m => String(m || "").toUpperCase().replace(/[^0-9A-F]/g, "");
const macFmt = k => (k.match(/.{2}/g) || []).join(":");
const txt = v => (v == null ? "" : String(v).replace(/\r/g, "").trim());
const cellTxt = v => { const t = txt(v); return /^-?\d+\.0+$/.test(t) ? t.split(".")[0] : t; };
const MAC_ANY = /^(?:[0-9a-f]{2}[:\-. ]?){5}[0-9a-f]{2}$/i;
const macsIn = v => txt(v).split(/[\s,;/]+/).filter(x => MAC_ANY.test(x));
const MACNAME_RE = /^mac$|^מק$|מק אדרס|כתובת מק|mac address/i;
const KEY_RE = /^מזהה|^id$|_id$|^קוד_|^מספר_נקודה/i;
const FULLNAME_RE = /^שם[_ ]מלא$|^full[_ ]?name$/i;
const NAME_RE = /^שם$|^name$|^שם/i;
const APT_RE = /^דירה$|^apt$|^apartment$|^מס.? ?דירה$/i;
const AREA_RE = /^שיוך$|^אזור$|^שכונה$|^area$/i;
// 🔀 the switch a point hangs on (1.9.37): a column of the points table ("סוויץ") that a switches table explains (name, IP, place)
const SW_RE = /^סוויץ$|^סוויץ'$|^מתג$|^switch$|^meteg$/i;
const PORT_RE = /^פורט$|^port$/i;
const SWNAME_RE = /^שם$|^name$/i;
const IP_RE = /(^|[^a-z])ip([^a-z]|$)/i;
const PLACE_RE = /^מיקום$|^location$|^place$/i;

/** Where the points table says which switch / port each point is on: { sc, pc, by: Map(id -> { name, ip, place }) } or null. */
function switchLink(tables, pn, rn) {
  const P = tables[pn], sc = P.headers.findIndex(h => SW_RE.test(txt(h)));
  if (sc < 0) return null;
  const out = { sc, pc: P.headers.findIndex(h => PORT_RE.test(txt(h))), by: new Map(), table: "" };
  const used = new Set(P.rows.map(r => cellTxt(r[sc])).filter(Boolean));
  for (const sn of Object.keys(tables)) {
    if (sn === pn || sn === rn) continue;
    const S = tables[sn], kc = S.headers.findIndex(h => txt(h) === txt(P.headers[sc]));
    if (kc < 0) continue;
    const by = new Map(); let dup = false, hit = 0;
    const nc = S.headers.findIndex(h => SWNAME_RE.test(txt(h))), ic = S.headers.findIndex(h => IP_RE.test(txt(h))), lc = S.headers.findIndex(h => PLACE_RE.test(txt(h)));
    for (const r of S.rows) {
      const k = cellTxt(r[kc]); if (!k) continue;
      if (by.has(k)) dup = true;
      by.set(k, { name: nc >= 0 ? txt(r[nc]) : "", ip: ic >= 0 ? txt(r[ic]) : "", place: lc >= 0 ? txt(r[lc]) : "" });
      if (used.has(k)) hit++;
    }
    if (dup || !hit) continue;   // the key must name one switch, and at least one point must sit on one of them
    out.by = by; out.table = sn; break;
  }
  return out;
}

/** the MAC column of a table: by its name, else the column whose values are mostly MAC addresses; -1 = none */
function macCol(t) {
  const byName = t.headers.findIndex(h => MACNAME_RE.test(txt(h)));
  if (byName >= 0) return byName;
  for (let c = 0; c < t.headers.length; c++) {
    let filled = 0, macs = 0;
    for (const r of t.rows.slice(0, 500)) { const v = txt(r[c]); if (!v) continue; filled++; if (macsIn(v).length) macs++; }
    if (filled >= 3 && macs * 3 >= filled * 2) return c;
  }
  return -1;
}

/**
 * tables: { name: { headers: [..], rows: [[..]] } }  ->  { blocks, points, people, key } or { error }
 * blocks: [{ mac, key, area, share, cell, units: [{ apt, name }] }]  (the shape the drawn maps give, plus a ready "share")
 */
function accessMapBlocks(tables) {
  const names = Object.keys(tables || {});
  let best = null;
  for (const pn of names) {
    const P = tables[pn], mc = macCol(P);
    if (mc < 0) continue;
    for (const rn of names) {
      if (rn === pn) continue;
      const R = tables[rn];
      const nameCol = R.headers.findIndex(h => FULLNAME_RE.test(txt(h))) >= 0 ? R.headers.findIndex(h => FULLNAME_RE.test(txt(h))) : R.headers.findIndex(h => NAME_RE.test(txt(h)));
      if (nameCol < 0) continue;
      for (let kc = 0; kc < P.headers.length; kc++) {
        const kh = txt(P.headers[kc]);
        if (!KEY_RE.test(kh) || kc === mc) continue;
        const rk = R.headers.findIndex(h => txt(h) === kh);
        if (rk < 0) continue;
        // the key must name one point: unique in the points table
        const ids = new Map(); let dup = false;
        P.rows.forEach((r, i) => { const k = cellTxt(r[kc]); if (!k) return; if (ids.has(k)) dup = true; ids.set(k, i); });
        if (dup || !ids.size) continue;
        let linked = 0;
        for (const r of R.rows) if (ids.has(cellTxt(r[rk]))) linked++;
        if (linked && (!best || linked > best.linked)) best = { pn, rn, mc, kc, rk, nameCol, ids, linked };
      }
    }
  }
  if (!best) return { error: "לא נמצאו בקובץ ה-Access טבלת נקודות רשת (עם עמודת MAC ועמודת מזהה) וטבלת תושבים שמצביעה עליה באותה עמודת מזהה" };
  const P = tables[best.pn], R = tables[best.rn];
  const aptCol = R.headers.findIndex(h => APT_RE.test(txt(h)));
  const areaCol = P.headers.findIndex(h => AREA_RE.test(txt(h)));
  const keyName = txt(P.headers[best.kc]);
  const sw = switchLink(tables, best.pn, best.rn);
  const by = new Map();
  for (const r of R.rows) {
    const k = cellTxt(r[best.rk]); if (!best.ids.has(k)) continue;
    const name = txt(r[best.nameCol]); if (!name) continue;
    (by.get(k) || by.set(k, []).get(k)).push({ apt: aptCol >= 0 ? cellTxt(r[aptCol]) : "", name });
  }
  const blocks = [], seen = new Set();
  for (const r of P.rows) {
    const id = cellTxt(r[best.kc]), units = by.get(id);
    if (!units || !units.length) continue;
    units.sort((a, b) => (Number(a.apt) || 1e9) - (Number(b.apt) || 1e9) || a.name.localeCompare(b.name, "he"));
    const area = areaCol >= 0 ? txt(r[areaCol]) : "";
    for (const one of macsIn(r[best.mc])) {
      const key = macKey(one);
      if (key.length !== 12 || seen.has(key)) continue;   // the same MAC on two points: the first point wins
      seen.add(key);
      // a shared point carries its own name (e.g. "בניין 1-4"); a point named after its only resident is just that resident
      const own = units.length === 1 && area.split(/\s+/).filter(Boolean).every(w => units[0].name.includes(w));
      const b = { mac: macFmt(key), key, area, share: own ? "" : area, cell: `${best.pn} · ${keyName} ${id}`, units: units.map(u => ({ ...u })) };
      const sid = sw ? cellTxt(r[sw.sc]) : "";
      if (sid) {   // the switch and the port of the point: the diagram draws switch -> port -> router
        const s = sw.by.get(sid) || {};
        Object.assign(b, { sw: sid, swName: s.name || "", swIp: s.ip || "", swPlace: s.place || "", port: sw.pc >= 0 ? cellTxt(r[sw.pc]) : "" });
      }
      blocks.push(b);
    }
  }
  return { blocks, points: best.pn, people: best.rn, key: keyName, switches: sw ? sw.table : "" };
}

/** Reads the Access file: the map's blocks (throws with a clear text when the two tables are not there). */
async function readAccessMap(file) {
  const { default: MDBReader } = await import("mdb-reader");
  const { cell } = require("./clients-file");
  const r = new MDBReader(fs.readFileSync(file));
  const tables = {};
  for (const n of r.getTableNames()) {
    const t = r.getTable(n), headers = t.getColumnNames();
    // only tables that can take part: a MAC-like or a key-like column, or a name column
    if (!headers.some(h => MACNAME_RE.test(txt(h)) || KEY_RE.test(txt(h)) || NAME_RE.test(txt(h)) || SW_RE.test(txt(h)))) continue;
    tables[n] = { headers, rows: t.getData().map(o => headers.map(h => cell(o[h]))) };
  }
  const m = accessMapBlocks(tables);
  if (m.error) throw new Error(m.error);
  return m.blocks;
}

module.exports = { accessMapBlocks, readAccessMap, macCol };
