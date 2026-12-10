// Developer check: the same sentences in two voices (Chirp 3 HD / Gemini TTS), as written and as words; each heard back by Gemini.
const { Firestore } = require("@google-cloud/firestore");
const db = new Firestore({ projectId: "bekis-e82cd" });
(async () => {
  const items = require("fs").readFileSync(__dirname + "/tts-pairs.json", "utf8");
  const ref = await db.collection("orgs/beki/aiReq").add({ kind: "ttseval", text: "eval", items, by: "tts-check", at: Date.now() });
  for (let i = 0; i < 240; i++) {
    await new Promise((r) => setTimeout(r, 2000));
    const d = (await ref.get()).data() || {};
    if (d.status) {
      if (d.error) console.log("error:", d.error);
      for (const x of JSON.parse(d.evalJson || "[]")) console.log(`\n[${x.label}] ${x.model || ""}\n  sent : ${x.text}\n  heard: ${x.heard}`);
      await ref.delete();
      process.exit(0);
    }
  }
  console.log("no answer"); await ref.delete(); process.exit(1);
})().catch((e) => { console.log("failed:", e.message); process.exit(1); });
