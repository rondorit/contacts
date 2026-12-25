// A link from outside the app (an Access form, a document, a shortcut): onit://mon?q=<MAC or IP>
// opens On IT on the monitoring list, searched for that device. Windows hands the link over as a command-line argument.
// Only a known command passes, and the search text may hold nothing but the characters of a MAC / an IP address.

/** The command of the first onit:// link among the arguments ({ cmd: "mon", arg }), or null. */
function linkOf(argv) {
  for (const a of argv || []) {
    const s = String(a || "").trim().replace(/^"|"$/g, "");
    if (!/^onit:/i.test(s)) continue;
    let u;
    try { u = new URL(s); } catch (e) { continue; }
    const cmd = String(u.hostname || u.pathname.replace(/^\/+/, "").split("/")[0] || "").toLowerCase();
    if (cmd !== "mon") continue;
    let q = "";
    try { q = String(u.searchParams.get("q") || "").trim(); } catch (e) { q = ""; }
    if (!/^[0-9A-Fa-f:.\- ]{0,40}$/.test(q)) q = "";
    return { cmd: "mon", arg: q };
  }
  return null;
}

module.exports = { linkOf };
