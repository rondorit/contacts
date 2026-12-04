// Fills a language's texts with Claude: the app (ClientCallerID/app/src/main/assets/i18n/<code>.json, Hebrew -> text)
// and the client web page (web/p.html, DICTS.<code>). Only missing texts are translated, so it can be run again
// after new texts are added. Usage: ANTHROPIC_API_KEY=... node tools/i18n-fill.mjs pt "Brazilian Portuguese (português do Brasil)"
import fs from "node:fs";

const [code, langName] = process.argv.slice(2);
const KEY = process.env.ANTHROPIC_API_KEY;
const MODEL = process.env.MODEL || "claude-sonnet-5-5";
if (!code || !langName || !KEY) { console.error("usage: ANTHROPIC_API_KEY=... node tools/i18n-fill.mjs <code> <language name>"); process.exit(1); }
const I18N = "ClientCallerID/app/src/main/assets/i18n/";
const en = JSON.parse(fs.readFileSync(I18N + "en.json", "utf8"));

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
Each item has the Hebrew original "he" and an English version "en" for reference. Translate the meaning of the Hebrew; keep the tone short and natural for a phone app.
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
  for (let i = 0; i < missing.length; i += 120) {
    const batch = missing.slice(i, i + 120);
    const out = await translate(batch);
    if (!out) { console.error("batch failed", i); continue; }
    let bad = 0;
    batch.forEach(([he, e], k) => { const t = fit(he, e, out[k]); if (t) have[he] = t; else bad++; });
    console.log(`  ${Math.min(i + 120, missing.length)}/${missing.length}${bad ? ` (${bad} not kept: line breaks differ)` : ""}`);
  }
  return have;
}

// 1. the app
const file = I18N + code + ".json";
const have = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, "utf8")) : {};
await fill(Object.entries(en), have);
const ordered = {};
for (const he of Object.keys(en)) ordered[he] = have[he] || en[he];   // not translated: English, better than Hebrew
fs.writeFileSync(file, JSON.stringify(ordered, null, 1) + "\n");
console.log(`app: ${Object.keys(en).filter((h) => have[h]).length}/${Object.keys(en).length} translated in ${file}`);

// 2. the client web page: DICTS = { en: [[he, en]…], ru: […], <code>: […] }
const P = "web/p.html";
let html = fs.readFileSync(P, "utf8");
const lines = html.split("\n");
const enLine = lines.findIndex((l) => l.startsWith("const DICTS = { en: "));
if (enLine >= 0) {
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
