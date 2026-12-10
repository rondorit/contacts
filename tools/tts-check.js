// Checks the natural-voice reading end to end: writes a "tts" request like the app does and waits for the server's answer.
const { Firestore } = require("@google-cloud/firestore");   // works with the keyless (workload identity) login
const db = new Firestore({ projectId: "bekis-e82cd" });
(async () => {
  const org = "beki";
  const text = "שלום, זו בדיקה של הקול הטבעי. קריאה מספר 125: הלקוח ענה שאפשר להגיע מחר בעשר וחצי.";
  const ref = await db.collection(`orgs/${org}/aiReq`).add({ kind: "tts", text, type: "Kore", q: "1", by: "tts-check", at: Date.now() });
  for (let i = 0; i < 40; i++) {
    await new Promise((r) => setTimeout(r, 1000));
    const d = (await ref.get()).data() || {};
    if (d.status) {
      console.log("status:", d.status, "engine:", d.engine || "chirp", "error:", d.error || "-", "audio bytes:", d.audio ? Buffer.from(d.audio, "base64").length : 0);
      if (d.audio) require("fs").writeFileSync("tts-check.mp3", Buffer.from(d.audio, "base64"));
      await ref.delete();
      process.exit(d.status === "done" ? 0 : 1);
    }
  }
  console.log("no answer in 40 s");
  await ref.delete();
  process.exit(1);
})().catch((e) => { console.log("failed:", e.message); process.exit(1); });
