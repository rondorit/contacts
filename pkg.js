// 📦 Setup packages: one link that installs On IT from start to finish, with every setting (instead of the checklists).
// A manager makes a package (a monitoring site at a client / a new technician; the platform also: a business / a private
// person that bought On IT); the server keeps it as setupCodes/{CODE} and the link setup.html?c=CODE does the rest.
import { getFirestore, collection, query, where, onSnapshot, deleteDoc, doc } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { getFunctions, httpsCallable } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-functions.js";

const KINDS = {
  site: ["🛰️", "אתר ניטור אצל לקוח", "מחשב Windows ברשת של הלקוח: מתחבר כסוכן, נפתח עם Windows, נשאר ברקע, סורק את הרשת ומוסיף לניטור את מה שעונה – משויך ללקוח."],
  tech: ["👷", "טכנאי / מנהל חדש בצוות", "מצטרף לארגון מיד עם התפקיד והמודולים שבחרת – בלי הזמנה במייל. בטלפון: כל ההרשאות במסך אחד."],
  biz: ["🏢", "עסק שקונה On IT", "ארגון חדש: מי שמתקין הוא מנהל-העל, עם המודולים שבחרת והזמנות לאנשי הצוות."],
  solo: ["👤", "אדם פרטי שקונה On IT", "ארגון של משתמש אחד, בלי צוות."]
};
const MODS = [["tickets", "🎫 קריאות"], ["tasks", "✅ משימות"], ["projects", "📐 פרויקטים"], ["quotes", "💰 הצעות מחיר"], ["maint", "🔧 תחזוקה וציוד"],
  ["reports", "📊 דוחות"], ["clients", "👥 לקוחות בענן"], ["ai", "🤖 AI"], ["calendar", "📅 יומן"], ["reminders", "🔔 תזכורות"], ["attend", "⏱️ נוכחות"], ["plans", "📏 תכנון ושרטוט"],
  ["catalog", "🏷️ מחירון"], ["qcheck", "🔍 בדיקת הצעות ספקים"], ["alu", "🪟 אלומיניום"], ["flow", "🧭 תרשימים"], ["lists", "📝 רשימות"], ["transcribe", "🎙️ תמלול"], ["loans", "📦 ציוד בהשאלה"], ["route", "🗺️ מסלול היום"], ["vault", "🔐 קישורים וטפסים"], ["bot", "🤖 בוט וואטסאפ"]];
const MOD_PARENT = {"catalog": "quotes", "qcheck": "quotes", "alu": "plans", "flow": "plans", "lists": "reminders", "transcribe": "ai", "loans": "maint"};   // split modules: always written as chosen, so they do not follow their parent
// 🧾 the plan of a new business / private customer: the modules its whole organisation may use (the owner too)
const PLAN = [...MODS, ["acct", "🧾 חשבוניות"], ["monitor", "🛰️ ניטור"]];
const PLAN_OPT_IN = ["monitor"];   // closed for a customer unless ticked (allowed.monitor = true); the rest are open unless unticked
const fmt = t => new Date(t).toLocaleString("he-IL", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });

// 22/12: the settings screen is redrawn whenever its data changes (and the box with it), and the list of packages arrives a
// moment after the form is shown. Both used to rebuild the form - whatever was being typed was wiped and the cursor "ran away".
// What is typed is kept here, outside the box, and put back (with the cursor) after every redraw; the list is redrawn alone.
const keep = { kind: "site", made: null, vals: {}, focus: "", sel: [0, 0], typedAt: 0 };
let unsub = [];
const fieldKey = x => x.id || (x.classList.contains("pkPlan") ? "plan:" + x.value : x.classList.contains("pkMod") ? "mod:" + x.value : "");

/** Mounts the packages box in el. h: { app, org, me, isOwner, isPlatform, toast, esc, clients: () => [{name, phone}] } */
export function mount(el, h) {
  if (!el) return;
  const db = getFirestore(h.app), fn = name => httpsCallable(getFunctions(h.app, "europe-west1"), name);
  const esc = h.esc, kinds = Object.keys(KINDS).filter(k => h.isPlatform() || (k === "site" && (!h.monOn || h.monOn())) || k === "tech");   // 🧾 a monitoring site only with the monitoring module
  unsub.forEach(u => { try { u(); } catch (e) { } }); unsub = [];   // the box was mounted again: the earlier listeners go
  let kind = kinds.includes(keep.kind) ? keep.kind : kinds[0], list = [], made = keep.made;
  const remember = e => {
    const x = e.target, k = x && x.matches && x.matches("input,textarea,select") ? fieldKey(x) : "";
    if (!k) return;
    keep.vals[k] = x.type === "checkbox" ? x.checked : x.value;
    if (x.type !== "checkbox" && x.tagName !== "SELECT") { keep.focus = k; keep.typedAt = Date.now(); try { keep.sel = [x.selectionStart, x.selectionEnd]; } catch (e2) { } }
  };
  el.addEventListener("input", remember); el.addEventListener("change", remember);
  el.addEventListener("focusin", e => { const k = e.target && e.target.matches && e.target.matches("input,textarea") ? fieldKey(e.target) : ""; if (k) { keep.focus = k; keep.typedAt = Date.now(); } });
  el.addEventListener("toggle", e => { const i = [...el.querySelectorAll("details")].indexOf(e.target); if (i >= 0) keep.vals["det:" + i] = e.target.open; }, true);
  const restore = () => {
    el.querySelectorAll("details").forEach((d, i) => { if (("det:" + i) in keep.vals) d.open = !!keep.vals["det:" + i]; });
    el.querySelectorAll("input,textarea,select").forEach(x => { const k = fieldKey(x); if (!k || !(k in keep.vals)) return; if (x.type === "checkbox") x.checked = !!keep.vals[k]; else x.value = keep.vals[k]; });
    // the cursor goes back only when the redraw took it (the user was typing here seconds ago and nothing else has the focus now)
    const a = document.activeElement;
    if (keep.focus && Date.now() - keep.typedAt < 15000 && (!a || a === document.body)) {
      const x = [...el.querySelectorAll("input,textarea")].find(y => fieldKey(y) === keep.focus);
      if (x) { x.focus(); /* also brings it back into view when the redraw scrolled the screen away */ try { x.setSelectionRange(keep.sel[0], keep.sel[1]); } catch (e) { } }
    }
  };
  const listHtml = () => list.length ? "<b>חבילות שנוצרו</b><br>" + list.map(c => `${KINDS[c.kind] ? KINDS[c.kind][0] : "📦"} <span style="direction:ltr;unicode-bidi:embed">${c.id}</span> · ${esc(c.name || c.client || (KINDS[c.kind] || ["", ""])[1])} · ${c.usedAt ? "✅ הותקן " + fmt(c.usedAt) : c.exp < Date.now() ? "⌛ פג תוקף" : "⏳ ממתין עד " + fmt(c.exp)}
         ${c.usedAt ? "" : `<button class="btn small ghost" data-pkcp="${c.id}" style="padding:2px 8px">📋</button>`}<button class="btn small ghost" data-pkdel="${c.id}" style="padding:2px 8px">🗑️</button>`).join("<br>") : "";
  const bindList = () => {
    el.querySelectorAll("[data-pkdel]").forEach(b => b.onclick = () => deleteDoc(doc(db, "setupCodes", b.dataset.pkdel)).catch(e => h.toast("נכשל: " + e.code)));
    el.querySelectorAll("[data-pkcp]").forEach(b => b.onclick = () => navigator.clipboard.writeText("https://rondorit.github.io/contacts/setup.html?c=" + b.dataset.pkcp).then(() => h.toast("הקישור הועתק")));
  };
  /** The list of packages alone - the form above it is not touched. */
  const drawList = () => { const b = el.querySelector("#pkList"); if (!b) { draw(); return; } b.innerHTML = listHtml(); bindList(); };
  const draw = () => {
    const k = KINDS[kind];
    el.innerHTML = `<b>📦 חבילת התקנה – קישור אחד שמתקין הכל</b>
      <div class="sub">במקום הצ'קליסטים: בוחרים מה מתקינים, ומקבלים קישור + קוד. מי שפותח את הקישור מקבל את ההתקנה המתאימה למכשיר (Windows / אנדרואיד / אייפון), והאפליקציה מגדירה את עצמה לבד בהפעלה הראשונה.</div>
      <div class="row" style="margin-top:8px">${kinds.map(x => `<button class="btn small ${x === kind ? "" : "ghost"}" data-pk="${x}">${KINDS[x][0]} ${KINDS[x][1]}</button>`).join("")}</div>
      <div class="sub">${k[2]}</div>
      ${kind === "site" ? `<input id="pkClient" list="pkCl" placeholder="לקוח / אתר (שם מכרטיס הלקוח)" style="margin-top:6px">
         <datalist id="pkCl">${(h.clients() || []).slice(0, 2000).map(c => `<option value="${esc(c.name)}">`).join("")}</datalist>
         <label class="check"><input type="checkbox" id="pkScan" checked> 🔍 לסרוק את הרשת ולהוסיף לניטור את מה שעונה</label>
         <label>בדיקה</label><select id="pkCheck"><option value="both">ping, ואם אין – פורט 80</option><option value="ping">ping</option><option value="80">פורט 80</option></select>
         <label class="check"><input type="checkbox" id="pkNotify"> 📲 להודיע גם ללקוח על ניתוקים</label>
         <label class="check"><input type="checkbox" id="pkAuto" checked> 🚀 להפעיל עם Windows ולהשאיר ברקע</label>` : ""}
      ${kind === "tech" ? `<input id="pkName" placeholder="שם איש הצוות" style="margin-top:6px">
         <input id="pkMail" type="email" placeholder="Gmail שלו (חובה למנהל – רק הוא יכול להשתמש בקוד)" style="margin-top:6px">
         ${h.isOwner() ? `<label class="check"><input type="checkbox" id="pkAdmin"> ⭐ מנהל</label>` : ""}` : ""}
      ${kind === "biz" || kind === "solo" ? `<input id="pkName" placeholder="${kind === "biz" ? "שם העסק" : "שם"}" style="margin-top:6px">
         <input id="pkMail" type="email" placeholder="Gmail של הלקוח (חובה – רק הוא יכול להשתמש בקוד)" style="margin-top:6px">
         ${kind === "biz" ? `<textarea id="pkTeam" rows="3" placeholder="אנשי צוות – שורה לכל אחד: שם, Gmail (לא חובה)" style="margin-top:6px"></textarea>` : ""}` : ""}
      ${kind === "biz" || kind === "solo" ? `<details open style="margin-top:6px"><summary>🧾 המסלול של ${kind === "biz" ? "העסק" : "הלקוח"} – מודולים מורשים ומגבלות</summary>
         <div class="sub">מה פתוח לכל הארגון, כולל המנהל שלו. משנים בכל רגע בפאנל הפלטפורמה ← לקוחות ← ⚙️ מסלול.</div>
         ${PLAN.map(([m, t]) => `<label class="check"><input type="checkbox" class="pkPlan" value="${m}" ${PLAN_OPT_IN.includes(m) ? "" : "checked"}> ${t}</label>`).join("")}
         <div class="row"><label style="flex:0 0 auto;align-self:center">🤖 פניות לבוט ביום</label><input id="pkBot" type="number" min="1" max="10000" placeholder="200" style="max-width:100px">
           <label style="flex:0 0 auto;align-self:center">✨ AI ביום</label><input id="pkAi" type="number" min="1" max="5000" placeholder="200" style="max-width:100px"></div></details>
         <details style="margin-top:6px"><summary>🤖 בוט וואטסאפ משלו (לא חובה)</summary>
         <div class="sub">מספר וואטסאפ נפרד ל${kind === "biz" ? "עסק" : "לקוח"}. מוסיפים את המספר ב-Meta (האפליקציה של הבוט ← WhatsApp ← API Setup ← Add phone number) ומדביקים כאן את ה-Phone number ID שלו.
           הבוט נרשם עכשיו כבוי, ונדלק לבד ומתחבר לארגון ברגע שהחבילה מותקנת.</div>
         <input id="pkBotPid" inputmode="numeric" placeholder="Phone number ID של המספר החדש" style="margin-top:6px;direction:ltr">
         <input id="pkBotName" placeholder="שם שיופיע בברכה של הבוט (ריק = שם העסק)" style="margin-top:6px">
         <input id="pkBotTok" placeholder="Access token (ריק = כמו בבוט שלי – כשהמספר באותה אפליקציה ב-Meta)" style="margin-top:6px;direction:ltr" autocomplete="off">
         <input id="pkBotSec" placeholder="App secret (ריק = כמו בבוט שלי)" style="margin-top:6px;direction:ltr" autocomplete="off"></details>` : ""}
      ${kind !== "site" ? `<details style="margin-top:6px"><summary>🧩 מודולים${kind === "tech" ? " לאיש הצוות הזה" : kind === "biz" ? " לטכנאים" : ""} (ברירת מחדל: הכל)</summary>
         ${MODS.map(([m, t]) => `<label class="check"><input type="checkbox" class="pkMod" value="${m}" checked> ${t}</label>`).join("")}</details>
         <label class="check"><input type="checkbox" id="pkContacts" checked> 📇 אנשי הקשר של הטלפון כלקוחות</label>` : ""}
      <div class="row" style="margin-top:8px"><label style="flex:0 0 auto;align-self:center">תוקף (ימים)</label><input id="pkDays" type="number" min="1" max="30" value="14" style="max-width:90px"><button class="btn small" id="pkMake">📦 צור חבילה</button></div>
      ${made ? `<div class="card" style="display:block;cursor:default;border-color:var(--mint)"><b>✅ ${esc(made.title)}</b>
         <div style="font-size:26px;letter-spacing:4px;direction:ltr;text-align:center;margin:8px 0;font-weight:bold">${made.code.slice(0, 4)}-${made.code.slice(4)}</div>
         <div class="sub" style="direction:ltr;text-align:center;word-break:break-all">${esc(made.link)}</div>
         <div class="row"><button class="btn small" id="pkCopy">📋 העתק קישור</button><a class="btn small ghost" target="_blank" rel="noopener" href="https://wa.me/?text=${encodeURIComponent("התקנת On IT – פותחים את הקישור במכשיר שעליו מתקינים, והכל מוגדר לבד:\n" + made.link + "\nקוד: " + made.code)}">💬 וואטסאפ</a></div>
         <div class="sub">בתוקף עד ${fmt(made.exp)} · לשימוש אחד.</div>
         ${made.bot ? `<div class="sub">🤖 הבוט במספר <span style="direction:ltr;unicode-bidi:embed">${esc(made.bot.phone || made.bot.pid)}</span> נרשם ומחכה – יידלק כשהחבילה תותקן.</div>` : ""}</div>` : ""}
      <div id="pkList" class="sub" style="margin-top:8px">${listHtml()}</div>`;
    el.querySelectorAll("[data-pk]").forEach(b => b.onclick = () => { kind = keep.kind = b.dataset.pk; made = keep.made = null; keep.vals = {}; keep.focus = ""; draw(); });   // another kind = another form
    bindList(); restore();
    if (made) el.querySelector("#pkCopy").onclick = () => navigator.clipboard.writeText(made.link).then(() => h.toast("הקישור הועתק"));
    el.querySelector("#pkMake").onclick = make;
  };
  const v = id => { const x = el.querySelector("#" + id); return x ? (x.type === "checkbox" ? x.checked : x.value.trim()) : undefined; };
  async function make() {
    const b = el.querySelector("#pkMake");
    const data = { kind, org: h.org(), days: Number(v("pkDays")) || 14, settings: {} };
    if (kind === "site") {
      const cl = v("pkClient") || "", c = (h.clients() || []).find(x => x.name === cl);
      Object.assign(data, { client: cl, clientPhone: c ? c.phone || "" : "", name: cl });
      data.settings = { scan: v("pkScan"), addFound: v("pkScan"), check: v("pkCheck"), notifyClient: v("pkNotify"), autostart: v("pkAuto"), background: v("pkAuto") };
    } else {
      data.name = v("pkName") || ""; data.email = v("pkMail") || "";
      if ((kind === "biz" || kind === "solo") && !data.name) { h.toast("שם העסק / הלקוח"); return; }
      if (kind === "tech") data.role = v("pkAdmin") ? "admin" : "tech";
      // 🔒 a package that makes an owner / a manager is for one named Google account
      if ((kind === "biz" || kind === "solo" || data.role === "admin") && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(data.email)) { h.toast("חובה למלא את ה-Gmail של מי שמקבל את החבילה – רק הוא יוכל להשתמש בקישור"); return; }
      const mods = {}; el.querySelectorAll(".pkMod").forEach(x => { if (MOD_PARENT[x.value]) mods[x.value] = x.checked; else if (!x.checked) mods[x.value] = false; });
      data.mods = mods;
      data.settings = { contactsAsClients: v("pkContacts") };
      if (kind === "biz" || kind === "solo") {
        const al = {}; el.querySelectorAll(".pkPlan").forEach(x => { if (PLAN_OPT_IN.includes(x.value)) { if (x.checked) al[x.value] = true; } else if (MOD_PARENT[x.value]) al[x.value] = x.checked; else if (!x.checked) al[x.value] = false; });
        data.allowed = al; data.settings.botLimit = Number(v("pkBot")) || 0; data.settings.aiLimit = Number(v("pkAi")) || 0;
        const bp = String(v("pkBotPid") || "").replace(/\D/g, "");
        if (bp) data.bot = { pid: bp, name: v("pkBotName") || "", token: v("pkBotTok") || "", appSecret: v("pkBotSec") || "" };
      }
      if (kind === "biz") data.team = String(v("pkTeam") || "").split("\n").map(l => l.split(/[,;\t]/).map(x => x.trim())).filter(p => p.join("")).map(p => ({ name: p[0] || "", email: p.find(x => x.includes("@")) || "" }));
    }
    b.disabled = true; b.textContent = "⏳ יוצר…";
    try {
      const r = (await fn("setupMake")(data)).data;
      made = keep.made = { ...r, title: KINDS[kind][1] + (data.name ? " – " + data.name : "") };
      keep.vals = {}; keep.focus = "";   // made: the form starts clean for the next one
      h.toast("📦 החבילה מוכנה");
    } catch (e) {
      const m = String(e.message || "");
      h.toast("נכשל: " + (m.includes("platform") ? "רק מנהל הפלטפורמה יוצר חבילה לעסק / לקוח פרטי"
        : m.includes("need-email") ? "חובה למלא את ה-Gmail של מי שמקבל את החבילה"
        : m.includes("bot-in-use") ? "ה-Phone number ID הזה כבר שייך לבוט אחר"
        : m.includes("bot-token") ? "חסר Access token לבוט (אין בוט משלך להעתיק ממנו)"
        : m.includes("bot-secret") ? "חסר App secret לבוט, או שהוא לא 32 תווים"
        : m.startsWith("meta:") ? "Meta לא מאשרת את המספר עם ה-token הזה – " + m.slice(5) : e.code || e.message));
    }
    draw();
  }
  // the codes this manager made + those of the organisation
  const seen = {};
  const put = s => { s.docs.forEach(d => { seen[d.id] = { id: d.id, ...d.data() }; }); s.docChanges().forEach(ch => { if (ch.type === "removed") delete seen[ch.doc.id]; });
    list = Object.values(seen).sort((a, b) => (b.at || 0) - (a.at || 0)).slice(0, 30); drawList(); };
  unsub.push(onSnapshot(query(collection(db, "setupCodes"), where("by", "==", h.me().uid)), put, () => { }));
  if (h.org()) unsub.push(onSnapshot(query(collection(db, "setupCodes"), where("org", "==", h.org())), put, () => { }));
  draw();
}
