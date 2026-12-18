// Fills a language's texts with Claude: the app (ClientCallerID/app/src/main/assets/i18n/<code>.json, Hebrew -> text)
// and the client web page (web/p.html, DICTS.<code>). Only missing texts are translated, so it can be run again
// after new texts are added. Usage: ANTHROPIC_API_KEY=... node tools/i18n-fill.mjs pt "Brazilian Portuguese (português do Brasil)"
// The texts to translate are the keys of en.json plus every Hebrew text the code passes to T.t("…") / t("…") - so run "en"
// first after adding texts (it adds the new ones to en.json), then the other languages. SCAN_ONLY=1 only counts what is missing.
import fs from "node:fs";

const KNOWN = { en: "English", ru: "Russian (русский)", ar: "Arabic (العربية)", pt: "Brazilian Portuguese (português do Brasil)", es: "Spanish (español)" };
const [code, langArg] = process.argv.slice(2);
const langName = langArg || KNOWN[code];
const KEY = process.env.ANTHROPIC_API_KEY;
const MODEL = process.env.MODEL || "claude-sonnet-5-5";
const SCAN_ONLY = !!process.env.SCAN_ONLY;
if (!code || !langName || (!KEY && !SCAN_ONLY && !process.env.MOCK)) { console.error("usage: ANTHROPIC_API_KEY=... node tools/i18n-fill.mjs <code> [language name]"); process.exit(1); }
const I18N = "ClientCallerID/app/src/main/assets/i18n/";
const en = JSON.parse(fs.readFileSync(I18N + "en.json", "utf8"));

/** Every Hebrew text literal the app's code translates: T.t("…"), T.msg("…") and the Kotlin screens' t("…"). */
function scanCode() {
  const dir = "ClientCallerID/app/src/main/java/com/clientcaller/app/";
  const re = /(?<![A-Za-z0-9_.])(?:T\.t|T\.msg|t)\(\s*"((?:[^"\\]|\\.)*)"\s*[,)]/g, out = new Set();
  for (const f of fs.readdirSync(dir)) {
    if (!/\.(java|kt)$/.test(f)) continue;
    const src = fs.readFileSync(dir + f, "utf8");
    for (const m of src.matchAll(re)) {
      let s;
      try { s = JSON.parse('"' + m[1].replace(/\\\$/g, "$").replace(/\\'/g, "'") + '"'); } catch (e) { continue; }   // \uXXXX, \n, \" as in the source
      if (/[\u0590-\u05FF]/.test(s) && !/\$\{|\$[A-Za-z_]/.test(m[1].replace(/\\\$/g, ""))) out.add(s);   // not a Kotlin template
    }
  }
  return [...out];
}
const inCode = scanCode();
const newKeys = inCode.filter((he) => !(he in en));
console.log(`code: ${inCode.length} Hebrew texts, ${newKeys.length} not in en.json`);

function readJson(t) {
  t = String(t || "");
  const m = t.match(/<json>([\s\S]*?)(?:<\/json>|$)/);
  const s = (m ? m[1] : t.slice(t.indexOf("["), t.lastIndexOf("]") + 1)).trim();
  try { return JSON.parse(s); } catch (e) { return null; }
}
const count = (s, re) => (String(s).match(re) || []).length;
/** A translation keeps the source's line breaks, its leading / trailing spaces and its {placeholders}. */
function fit(he, ref, out) {
  if (typeof out !== "string" || !out.trim()) return null;
  if (count(he, /\n/g) !== count(out, /\n/g)) return null;
  const lead = he.match(/^\s*/)[0], trail = he.match(/\s*$/)[0];
  return lead + out.trim() + trail;
}

let calls = 0;
async function translate(pairs) {
  if (process.env.MOCK) return pairs.map(([he]) => "PT " + he.trim().slice(0, 3) + (he.includes("\n") ? "\n".repeat(count(he, /\n/g)) : ""));
  const prompt = `Translate the user-interface texts of an Android app for IT technicians (service tickets, tasks, reminders, price quotes, clients, network equipment) into ${langName}.
Each item has the Hebrew original "he" and, when there is one, an English version "en" for reference. Translate the meaning of the Hebrew; keep the tone short and natural for a phone app.
Keep exactly: emoji, symbols, numbers, line breaks (\\n), leading/trailing spaces, punctuation at the ends, brand names (WhatsApp, Excel, Google…), technical terms commonly left in English (MAC, VLAN, PoE, PDF, SMS…). A text that starts or ends mid-sentence is a fragment that is joined to other words: translate it as a fragment.
Return only a JSON array of exactly ${pairs.length} strings, in order, inside <json></json>.
${JSON.stringify(pairs.map(([he, e]) => ({ he, en: e || "" })))}`;
  for (let attempt = 0; attempt < 3; attempt++) {
    calls++;
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "x-api-key": KEY, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({ model: MODEL, max_tokens: 16000, messages: [{ role: "user", content: prompt }] })
    });
    const j = await r.json();
    if (!r.ok) { console.error("API", r.status, JSON.stringify(j).slice(0, 300)); await new Promise((res) => setTimeout(res, 5000)); continue; }
    const out = readJson((j.content || []).filter((b) => b.type === "text").map((b) => b.text).join(""));
    if (Array.isArray(out) && out.length === pairs.length) return out;
    console.error("bad answer, retry", attempt);
  }
  return null;
}

async function fill(pairs, have) {
  const missing = pairs.filter(([he]) => !have[he]);
  console.log(`${missing.length} to translate`);
  const batches = [];
  for (let i = 0; i < missing.length; i += 100) batches.push(missing.slice(i, i + 100));
  let next = 0, done = 0;
  const worker = async () => {   // a few batches at a time: a full language in minutes, not an hour
    while (next < batches.length) {
      const n = next++, batch = batches[n];
      const out = await translate(batch);
      if (!out) { console.error("batch failed", n); continue; }
      let bad = 0;
      batch.forEach(([he, e], k) => { const t = fit(he, e, out[k]); if (t) have[he] = t; else bad++; });
      done += batch.length;
      console.log(`  ${done}/${missing.length}${bad ? ` (${bad} not kept: line breaks differ)` : ""}`);
    }
  };
  await Promise.all(Array.from({ length: Math.min(Number(process.env.PARALLEL) || 4, batches.length) }, worker));
  return have;
}

// 1. the app
const file = I18N + code + ".json";
const have = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, "utf8")) : {};
const all = Object.entries(en).concat(newKeys.map((he) => [he, ""]));   // en.json's texts, then the new ones from the code
if (SCAN_ONLY) { console.log(`${code}: ${all.filter(([he]) => !have[he]).length} of ${all.length} missing`); process.exit(0); }
await fill(all, have);
const ordered = {};
for (const [he, e] of all) { const v = have[he] || e; if (v) ordered[he] = v; }   // not translated: English, better than Hebrew; neither: Hebrew (no entry)
// one text per line, in the format the file is already kept in (small diffs)
const pad = fs.existsSync(file) && fs.readFileSync(file, "utf8").startsWith("{\n ") ? " " : "";   // keep each file's own indent
fs.writeFileSync(file, "{\n" + Object.entries(ordered).map(([k, v]) => pad + JSON.stringify(k) + ": " + JSON.stringify(v)).join(",\n") + "\n}\n");
console.log(`app: ${all.filter(([h]) => have[h]).length}/${all.length} translated in ${file}`);

// 2. the client web page: DICTS = { en: [[he, en]…], ru: […], <code>: […] }
const P = "web/p.html";
let html = fs.readFileSync(P, "utf8");
const lines = html.split("\n");
const enLine = lines.findIndex((l) => l.startsWith("const DICTS = { en: "));
if (enLine >= 0 && code !== "en") {   // English is the page's own base list
  const enArr = JSON.parse(lines[enLine].replace(/^const DICTS = \{ en: /, "").replace(/,\s*$/, ""));
  const pi = lines.findIndex((l) => l.startsWith(`  ${code}: `));
  const old = {};
  if (pi >= 0) JSON.parse(lines[pi].replace(new RegExp(`^  ${code}: `), "").replace(/(,|\s*\};)\s*$/, "")).forEach(([h, t]) => { old[h] = t; });
  await fill(enArr, old);
  const arr = enArr.filter(([h]) => old[h]).map(([h]) => [h, old[h]]);
  const line = `  ${code}: ${JSON.stringify(arr)},`;
  if (pi >= 0) lines[pi] = lines[pi].trimEnd().endsWith("};") ? line.replace(/,$/, " };") : line;
  else lines.splice(enLine + 1, 0, line);
  fs.writeFileSync(P, lines.join("\n"));
  console.log(`web page: ${arr.length}/${enArr.length} texts`);
}
console.log(`${calls} API calls`);
