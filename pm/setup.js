/* On IT – 🧭 setup guide with checklists: how to set up an organization, a monitoring agent PC, a new client and a new
 * technician, step by step, with links to install. The ticks are kept per organization / agent / client / technician
 * (orgs/{org}/setup/{id}) so every manager sees what is done and what is left.
 * Shared by the Android app (WebView, SetupActivity) and the team web app / On IT for Windows.
 * The host gives a store:
 *   save(rec) / remove(id)   keep one checklist: { id, kind: "org"|"agent"|"client"|"tech", name, done: { itemId: { by, at } }, upd }
 *   canSave                  false: ticks are not kept (no team cloud / not a manager) - the guide still reads
 *   names(kind)              optional: suggestions for a new list [names] (clients, agent PCs, team members)
 *   me                       the current user's name
 *   share(text), openUrl(u)  optional
 *   tr(s), back()            optional
 * and pushes data with SETUP.setData(list). SETUP.render(el) draws into el; SETUP.find(q) -> [{kind, id, t}] for a search;
 * SETUP.open(kind, itemId) opens a list at one item.
 */
(function () {
  "use strict";
  var S = null, root = null, data = [], tab = "org", cur = null, q = "", openIt = {}, focusId = "", hideDone = false;
  var L = {
    apk: "https://github.com/rondorit/contacts/releases/download/preview/ClientCallerID.apk",
    win: "https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe",
    web: "https://rondorit.github.io/contacts",
    guide: "https://github.com/rondorit/contacts/releases/download/preview/user-guide.pdf"
  };
  // ---- the checklists: id, title, steps, links [[label, url]]
  var LISTS = {
    org: { icon: "🏢", name: "ארגון", one: true, about: "הקמה של ארגון חדש ב-On IT – פעם אחת, על ידי מנהל-העל (מי שפותח את הארגון).", items: [
      ["o-apk", "להתקין את On IT בטלפון של מנהל-העל", ["פותחים בטלפון את הקישור – מתחילה הורדה של ClientCallerID.apk.", "בסיום ההורדה: פתח ← התקן. אם מתבקש – מאשרים \"התקנה ממקורות לא ידועים\".", "לפני עדכון – למחוק מההורדות קובצי APK ישנים."], [["📥 הורדת האפליקציה", L.apk]]],
      ["o-cloud", "לפתוח את הארגון בענן", ["במסך הראשי ← ☁️ ענן – צוות ← כניסה עם Google.", "המשתמש הראשון הוא מנהל-העל (👑) – רק הוא מוסיף מנהלים וקובע את ההרשאות שלהם.", "לבחור שם ארגון ברור (הוא מופיע להודעות וללקוחות)."]],
      ["o-perms", "לאשר הרשאות בטלפון", ["⚙️ ניהול ← הרשאות – לאשר טלפון, אנשי קשר, יומן, התראות, \"הצגה מעל אפליקציות\" ו\"זיהוי מתקשר\".", "לאשר \"גישה להתראות\" (זיהוי לקוחות בוואטסאפ).", "הגדרות Android ← סוללה ← On IT ← ללא הגבלה (שההתראות והתזכורות לא יתעכבו)."]],
      ["o-clients", "לטעון את רשימת הלקוחות", ["⚙️ ניהול ← נתוני לקוחות ← 📥 ייבוא – קובץ Excel (xlsx), CSV או Access (accdb).", "לבדוק את עמודת השם ואת עמודות הטלפון: ⚙️ ניהול ← 🔤 עמודת שם / 📞 עמודות טלפון.", "שדות שלא צריך לראות: 🙈 שדות מוסתרים."]],
      ["o-cloudclients", "להעלות את הלקוחות לענן (לצוות)", ["☁️ ענן – צוות ← 👥 לקוחות בענן ← לבחור עמודות: שם, טלפונים, כתובת, MAC.", "עמודות רגישות (ת\"ז, בנק, תאריך לידה) מסומנות 🔒 – לא להעלות.", "לבחור מי רואה: כל הצוות או מנהלים בלבד."]],
      ["o-modules", "לקבוע מודולים והרשאות", ["⚙️ ניהול ← 🧩 מודולים והרשאות (באתר: 👤 חשבון).", "מה פתוח למנהלים ומה לטכנאים; חריג לאיש צוות מסוים גובר על התפקיד."]],
      ["o-team", "להזמין את אנשי הצוות", ["לכל איש צוות – רשימת \"👷 טכנאי\" במדריך הזה (➕ חדש בשמו), ולעבור עליה איתו."]],
      ["o-win", "להתקין On IT ל-Windows במחשב המשרד", ["מורידים את OnIT-Setup.exe ומריצים. אם מופיע \"Windows protected your PC\": More info ← Run anyway.", "נכנסים עם Google בחשבון של הארגון.", "קובץ ← \"הפעל עם Windows\"."], [["💻 הורדה ל-Windows", L.win]]],
      ["o-agentfile", "לחבר את קובץ הלקוחות במחשב (סוכן לקוחות)", ["ב-On IT ל-Windows (מנהל-העל): קובץ ← סוכן הלקוחות ← 📂 בחר קובץ (Excel / Access) ← גיליון ← הפעל.", "מעכשיו המחשב הוא המקור: כל שמירה של הקובץ מעדכנת את הענן.", "אפשר לשים את הקובץ בתיקיית Google Drive / OneDrive מסונכרנת."]],
      ["o-web", "לפתוח את אפליקציית הרשת (מחשב / אייפון)", ["בדפדפן: rondorit.github.io/contacts ← כניסה עם Google.", "באייפון: ספארי ← שתף ← \"הוסף למסך הבית\"."], [["🌐 אפליקציית הרשת", L.web]]],
      ["o-quote", "פרטי העסק להצעות מחיר וחשבוניות", ["💰 הצעות מחיר ← 🧾 פרטי המציע: שם, ח.פ / עוסק, כתובת, טלפון, לוגו.", "מחירון: ⚙️ ניהול ← מחירון (אפשר לייבא מ-Excel).", "חשבוניות (לא חובה): 🧾 חשבוניות ← חיבור ל-Morning בעזרת מפתח API."]],
      ["o-wa", "וואטסאפ", ["תבניות הודעה: ⚙️ ניהול ← תבניות.", "🤖 בוט שירות (לא חובה): מספר וואטסאפ עסקי שמחובר ל-Meta – הלקוח פותח קריאה לבד. מחברים דרך מנהל הפלטפורמה."]],
      ["o-backup", "גיבוי ונעילה", ["⚙️ ניהול ← גיבוי – להפעיל גיבוי אוטומטי.", "⚙️ ניהול ← הרשאות ← 🔒 נעילת אפליקציה – מומלץ אחרי 5 דקות."]],
      ["o-monitor", "לתכנן את הניטור", ["להחליט באילו אתרים יהיה מחשב סוכן (מחשב דלוק תמיד באותה רשת של הציוד).", "לכל מחשב סוכן – רשימת \"🛰️ סוכן ניטור\" במדריך הזה."]],
      ["o-qa", "בדיקה לפני שמתחילים לעבוד", ["לפתוח קריאת ניסיון, לשייך לטכנאי, לוודא שקיבל התראה, להוסיף הערה ותמונה ולסגור.", "⚙️ ניהול ← 🧪 בדיקות לפני פיילוט – לעבור על הרשימה."]]
    ] },
    agent: { icon: "🛰️", name: "סוכן ניטור", about: "מחשב Windows באתר (אצל לקוח, או על הסוויץ' המרכזי) שבודק את הציוד ברשת ופותח קריאה כשמשהו נופל. רשימה לכל מחשב.", items: [
      ["a-pc", "להכין מחשב מתאים", ["Windows 10 / 11, דלוק תמיד, מחובר בכבל לאותה רשת של הציוד (למשל לסוויץ' המרכזי).", "הגדרות ← מערכת ← צריכת חשמל: מסך ושינה – \"אף פעם\" כשמחובר לחשמל.", "עדיף UPS, ושהמחשב יעלה לבד אחרי הפסקת חשמל (הגדרה ב-BIOS)."]],
      ["a-code", "להפיק קוד חיבור (מנהל)", ["בטלפון: 🛰️ ניטור ← \"🛰️ חיבור מחשב סוכן בקוד\" ← לקוח / אתר ← הפק קוד.", "באתר / Windows: 👤 חשבון ← \"🛰️ סוכני ניטור בקוד\".", "קוד של 8 תווים, בתוקף 24 שעות ולשימוש אחד; \"📤 שלח את הקוד\" למי שמתקין."]],
      ["a-install", "להתקין On IT ל-Windows במחשב", ["מורידים את OnIT-Setup.exe ומריצים.", "\"Windows protected your PC\" ← More info ← Run anyway."], [["💻 הורדה ל-Windows", L.win]]],
      ["a-join", "לחבר את המחשב כסוכן", ["במסך הכניסה: \"🛰️ מחשב סוכן ניטור\" ← מקלידים את הקוד ← \"חבר את המחשב הזה כסוכן\".", "בלי חשבון Google: הסוכן רואה רק את הציוד שנבדק מהמחשב שלו."]],
      ["a-startup", "להפעיל עם Windows ולהשאיר ברקע", ["קובץ ← \"הפעל עם Windows\".", "סגירת החלון משאירה את On IT ליד השעון – לא לבחור \"יציאה\".", "אם Windows שואל על חומת האש – לאשר לרשתות פרטיות."]],
      ["a-scan", "לסרוק את הרשת", ["🛰️ ניטור ← \"🔍 סרוק את הרשת\" ← לבחור את הרשתות (עם המסכה האמיתית) ולהוסיף טווחים נוספים אם יש עוד תת-רשתות (למשל 10.0.0.0/16, 192.168.1.1-192.168.3.254).", "/16 לוקח כ-5–10 דקות."]],
      ["a-add", "להוסיף ציוד לניטור", ["בתוצאות הסריקה: לסמן מכשירים, לתת שם, לבחור ping ו/או פורט (80 כשאין ping), ולשייך ללקוח (📋).", "\"➕ הוסף לניטור\"."]],
      ["a-switch", "מעקב MAC בסוויץ' מנוהל (לא חובה)", ["בסוויץ': SNMP v2c, community לקריאה בלבד, ולהתיר למחשב הסוכן (UDP 161).", "🛰️ ניטור ← \"🔌 MAC בסוויץ'\" ← מחשב סוכן, כתובת הסוויץ' ו-community ← קרא ← לסמן את הכתובות."]],
      ["a-maps", "טבלת רשת / מפות נתבים (לא חובה)", ["🗂️ סוכן לקוחות ← 📡 טבלת רשת (Access) ו-🗺️ מפות נתבים – מי חולק איזה נתב.", "המקור למפות: המחשב, הטלפון או ענן (Google Drive)."]],
      ["a-notify", "לקבוע למי הולכות ההתראות", ["בכל מכשיר: 🔔 למי להודיע – רק לי / גם ללקוח (SMS / וואטסאפ).", "לבדוק שהלקוח של המכשיר נבחר מהרשימה (🔗)."]],
      ["a-test", "בדיקת ניתוק", ["לנתק מכשיר אחד מהרשת לכמה דקות ← אמורה להיפתח קריאה ולהגיע התראה.", "לחבר בחזרה ← המצב חוזר ל-🟢."]],
      ["a-done", "לרשום איפה המחשב ומי אחראי עליו", ["שם המחשב, מיקום פיזי, איש קשר באתר, ומה עושים אם הוא כבוי (התראת \"הסוכן לא עונה\")."]]
    ] },
    client: { icon: "👤", name: "לקוח", about: "קליטה של לקוח חדש – הכרטיס, הציוד, הניטור וההתראות. רשימה לכל לקוח.", items: [
      ["c-card", "לפתוח כרטיס לקוח", ["👥 לקוחות ← ➕ לקוח חדש (או בקובץ ה-Excel / Access, ואז ייבוא / סוכן הלקוחות).", "שם מלא, טלפון נייד (לזיהוי מתקשר ולוואטסאפ), מייל, כתובת."]],
      ["c-loc", "מיקום הלקוח", ["בכרטיס ← \"📍 מיקום הלקוח\" ← ➕ הוסף מיקום – כשאין כתובת רגילה (קיבוץ / מושב)."]],
      ["c-mac", "לרשום כתובות MAC בכרטיס", ["כתובת ה-MAC של הנתב / המחשבים בשדה בכרטיס (AA:BB:CC:DD:EE:FF).", "כך סריקת הרשת מזהה לבד למי המכשיר שייך ונותנת לו שם \"שם הלקוח - נתב\"."]],
      ["c-equip", "ציוד אצל הלקוח", ["בכרטיס ← \"ציוד אצל הלקוח\" – נתב, מתג, מצלמות, מחשבים, עם דגם ו-MAC.", "פריט ← \"🛰️ ניטור הפריט\" – מוסיף אותו לניטור עם הפרטים."]],
      ["c-monitor", "לחבר את הציוד לניטור", ["בכרטיס ← \"🔍 סריקת רשת ללקוח\" או \"👤 שיוך ציוד מהניטור ללקוח\".", "אם אין סוכן באתר – רשימת \"🛰️ סוכן ניטור\"."]],
      ["c-notify", "התראות ללקוח", ["במכשירים שלו: 🔔 למי להודיע – \"גם ללקוח\" (SMS / וואטסאפ), אם הוא רוצה לדעת על ניתוקים.", "לוודא שהטלפון בכרטיס נכון."]],
      ["c-wa", "להסביר ללקוח איך פותחים קריאה", ["לשלוח לו את מספר הוואטסאפ של השירות (הבוט) – \"🛠️ תקלה חדשה\" פותח קריאה לבד.", "או טלפון: השיחה מזוהה ונפתח הכרטיס שלו."]],
      ["c-maint", "תחזוקה מחזורית (אם יש חוזה)", ["בכרטיס ← 🔁 תחזוקה מחזורית – כל כמה זמן, מה בודקים; נפתחת קריאה / משימה לבד."]],
      ["c-quote", "הצעת מחיר / הסכם", ["💰 הצעה חדשה ← הלקוח ← פריטים מהמחירון ← שליחה בוואטסאפ / מייל, ומעקב אישור."]],
      ["c-test", "קריאת ניסיון", ["לפתוח קריאה ללקוח ולוודא שהיא מופיעה בכרטיס שלו ובאפליקציית הרשת."]]
    ] },
    tech: { icon: "👷", name: "טכנאי", about: "צירוף איש צוות חדש – הזמנה, התקנה, הרשאות וקריאת ניסיון. רשימה לכל איש צוות.", items: [
      ["t-gmail", "לקבל ממנו כתובת Gmail", ["הכניסה ל-On IT היא עם חשבון Google – צריך את הכתובת המדויקת."]],
      ["t-invite", "להזמין אותו לצוות (מנהל)", ["☁️ ענן – צוות ← ➕ הזמן איש צוות ← שם + כתובת Gmail ← לשלוח לו את ההודעה המוכנה.", "באתר: 👤 חשבון ← הזמנת איש צוות."]],
      ["t-role", "תפקיד והרשאות", ["טכנאי רואה רק קריאות ומשימות ששויכו אליו; מנהל – הכל.", "🧩 מודולים והרשאות – אם צריך לפתוח / לסגור לו מודול."]],
      ["t-install", "להתקין אצלו את האפליקציה", ["אנדרואיד: הקישור ← הורדת ClientCallerID.apk ← התקן.", "אייפון: ספארי ← rondorit.github.io/contacts ← שתף ← \"הוסף למסך הבית\" (ולפתוח רק מהאייקון).", "מחשב: OnIT-Setup.exe."], [["📥 אנדרואיד", L.apk], ["🌐 אייפון / דפדפן", L.web], ["💻 Windows", L.win]]],
      ["t-login", "כניסה עם אותה כתובת Gmail", ["☁️ ענן – צוות (באנדרואיד) / 🔑 כניסה עם Google (באתר) – עם הכתובת שהוזמנה. ההצטרפות אוטומטית."]],
      ["t-perms", "הרשאות והתראות בטלפון שלו", ["אנדרואיד: ⚙️ ניהול ← הרשאות – לאשר הכל; סוללה ← ללא הגבלה.", "אייפון: לאשר התראות כשמתבקש (רק מהאפליקציה שבמסך הבית)."]],
      ["t-location", "שיתוף מיקום (לפי המדיניות שלכם)", ["👤 חשבון ← שיתוף מיקום – למפת הצוות ולמסלול היום.", "להסביר לו מתי המיקום משותף."]],
      ["t-test", "קריאת ניסיון", ["המנהל פותח קריאה ומשייך אליו ← הוא מקבל התראה.", "הוא משנה סטטוס, מוסיף הערה ותמונה וסוגר – והמנהל רואה את זה."]],
      ["t-day", "להראות לו את העבודה היומית", ["🗓️ היום שלי ומסלול היום, ✅ משימות, ⏱️ שעון נוכחות (אם בשימוש).", "🚦 מצבי עבודה: שטח (יד אחת), נהיגה (בקול)."]],
      ["t-guide", "לשלוח לו את המדריך", ["המדריך למשתמש (PDF), ובאפליקציה: ⚙️ ניהול ← 📖 מדריך למשתמש."], [["📖 המדריך (PDF)", L.guide]]]
    ] }
  };
  var KINDS = ["org", "agent", "client", "tech"];

  function tr(s) { return S && S.tr ? S.tr(s) : s; }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function norm(s) { return String(s || "").toLowerCase().replace(/[׳'"״]/g, "").trim(); }
  function keyOf(kind, name) { return kind === "org" ? "org" : kind + "_" + String(name || "").trim().replace(/[\/.#$\[\]\s]+/g, "_").slice(0, 80); }
  function recOf(id) { for (var i = 0; i < data.length; i++) if (data[i].id === id) return data[i]; return null; }
  function count(rec, kind) { var n = 0, d = (rec && rec.done) || {}; LISTS[kind].items.forEach(function (it) { if (d[it[0]]) n++; }); return n; }
  function when(t) { if (!t) return ""; var d = new Date(t); return d.getDate() + "/" + (d.getMonth() + 1) + " " + ("0" + d.getHours()).slice(-2) + ":" + ("0" + d.getMinutes()).slice(-2); }
  function css() {
    if (document.getElementById("setup-css")) return;
    var st = document.createElement("style"); st.id = "setup-css";
    st.textContent = ".su{max-width:760px;margin:0 auto}.su h2{margin:4px 0 8px;font-size:20px}.su .tabs{display:flex;gap:6px;flex-wrap:wrap;margin:8px 0}" +
      ".su .tb{flex:1;min-width:70px;padding:10px 6px;border-radius:12px;border:1px solid var(--line,#333);background:var(--surface,#1c1c1e);color:var(--text,#fff);font-size:15px;cursor:pointer}" +
      ".su .tb.on{background:var(--mint,#3ddc97);color:#000;font-weight:bold}.su .q{width:100%;box-sizing:border-box;padding:10px;border-radius:12px;border:1px solid var(--line,#333);background:var(--surface,#1c1c1e);color:var(--text,#fff);font-size:15px}" +
      ".su .card{background:var(--surface,#1c1c1e);border:1px solid var(--line,#333);border-radius:14px;padding:10px 12px;margin:8px 0}.su .sub{color:var(--muted,#999);font-size:13px}" +
      ".su .it{display:flex;gap:10px;align-items:flex-start;padding:8px 0;border-top:1px solid var(--line,#333)}.su .it:first-child{border-top:0}.su .it input{width:24px;height:24px;margin-top:2px;flex:none;accent-color:var(--mint,#3ddc97)}" +
      ".su .it .tt{font-size:16px;font-weight:bold;cursor:pointer}.su .it.dn .tt{color:var(--muted,#999);text-decoration:line-through}.su ol{margin:6px 0 4px;padding-inline-start:20px}.su li{margin:3px 0;font-size:14px;line-height:1.45}" +
      ".su .bar{height:8px;border-radius:4px;background:var(--line,#333);overflow:hidden;margin:6px 0}.su .bar i{display:block;height:100%;background:var(--mint,#3ddc97)}" +
      ".su .btn{display:inline-block;padding:8px 12px;margin:4px 4px 0 0;border-radius:10px;border:1px solid var(--mint,#3ddc97);background:transparent;color:var(--mint,#3ddc97);font-size:14px;cursor:pointer;text-decoration:none}" +
      ".su .btn.solid{background:var(--mint,#3ddc97);color:#000;font-weight:bold}.su .row{display:flex;gap:6px;align-items:center;flex-wrap:wrap}.su .row input[type=text]{flex:1;min-width:140px}.su .focus{outline:2px solid var(--mint,#3ddc97);border-radius:8px}" +
      // the host page (team web app / On IT for Windows) styles .card as a flex row and stretches what is in a .row: not here
      ".su .card{display:block;cursor:auto}.su .card[data-open]{cursor:pointer}.su .tabs{overflow:visible}.su .row{margin:0}.su .row>*{flex:0 1 auto;min-width:0}.su .row>input[type=text]{flex:1;min-width:140px}" +
      ".su .it>div{min-width:0}.su .it .tt:hover{color:var(--mint,#3ddc97)}.su .it.nx{background:rgba(61,220,151,.07);border-radius:10px;padding:8px;margin:2px -8px}" +
      ".su .nxb{display:inline-block;font-size:12px;font-weight:bold;color:#000;background:var(--mint,#3ddc97);border-radius:8px;padding:1px 7px;margin-inline-start:6px;vertical-align:middle}" +
      ".su .tb small{font-weight:normal;opacity:.75;font-size:12px}.su .hd{display:flex;justify-content:space-between;align-items:baseline;gap:8px;flex-wrap:wrap}" +
      "@media(min-width:1100px){.su{max-width:900px}.su li{font-size:15px}}";
    document.head.appendChild(st);
  }

  function draw() {
    if (!root) return;
    css();
    var h = '<div class="su"><h2>🧭 ' + tr("מדריך הקמה וצ'קליסטים") + "</h2>" +
      '<input class="q" id="suQ" placeholder="🔎 ' + esc(tr("חיפוש בהוראות: התקנה, קוד, סריקה, הזמנה, MAC…")) + '" value="' + esc(q) + '">';
    if (!S.canSave) h += '<div class="sub" style="margin-top:6px">' + esc(tr("הסימונים נשמרים רק למנהלים בצוות הענן. ההוראות פתוחות לכולם.")) + "</div>";
    h += '<div class="sub" style="margin-top:6px;padding:8px;border:1px solid #3fb68b;border-radius:10px">📦 ' + esc(tr("קיצור דרך: חבילת התקנה – קישור אחד שמתקין הכל לבד (אתר ניטור, טכנאי, עסק / לקוח פרטי) במקום לעבור על הרשימות. באתר / Windows: 👤 חשבון ← 📦 חבילת התקנה.")) + "</div>";
    if (q.trim().length >= 2) { h += results(); root.innerHTML = h + "</div>"; wire(); return; }
    h += '<div class="tabs">' + KINDS.map(function (k) { return '<button class="tb' + (tab === k ? " on" : "") + '" data-tab="' + k + '">' + LISTS[k].icon + " " + esc(tr(LISTS[k].name)) + tabNote(k) + "</button>"; }).join("") + "</div>";
    var L1 = LISTS[tab];
    h += '<div class="sub">' + esc(tr(L1.about)) + "</div>";
    if (L1.one) h += list("org");
    else if (cur && recOf(cur)) h += '<button class="btn" id="suBack">→ ' + esc(tr("כל הרשימות")) + "</button>" + list(cur);
    else h += targets();
    root.innerHTML = h + "</div>";
    wire();
    if (focusId) { var f = document.getElementById("it_" + focusId); if (f) { f.classList.add("focus"); f.scrollIntoView({ block: "center" }); } focusId = ""; }
  }
  /** What a tab shows next to its name: the organization's progress, or how many lists of that kind are still open. */
  function tabNote(k) {
    if (LISTS[k].one) { var r = recOf("org"); return " <small>" + count(r, k) + "/" + LISTS[k].items.length + "</small>"; }
    var all = data.filter(function (r) { return r.kind === k; }), left = all.filter(function (r) { return count(r, k) < LISTS[k].items.length; }).length;
    return all.length ? " <small>" + (left ? left + " " + esc(tr("פתוחות")) : "✅") + "</small>" : "";
  }
  /** The first step that is not ticked: it opens by itself, so the next thing to do is always in front of the eyes. */
  function nextOf(rec, kind) { var d = (rec && rec.done) || {}, it = LISTS[kind].items.filter(function (x) { return !d[x[0]]; })[0]; return it ? it[0] : ""; }
  function isOpen(id, next) { return openIt[id] === undefined ? id === next : openIt[id]; }
  /** The lists of one kind (agents / clients / technicians), with progress, and a new one. */
  function targets() {
    var L1 = LISTS[tab], mine = data.filter(function (r) { return r.kind === tab; }).sort(function (a, b) { return (b.upd || 0) - (a.upd || 0); });
    var sug = S.names ? (S.names(tab) || []) : [];
    var h = '<div class="card"><div class="row"><input type="text" class="q" id="suNew" list="suSug" placeholder="' + esc(tr(tab === "agent" ? "שם המחשב / האתר" : tab === "client" ? "שם הלקוח" : "שם איש הצוות")) + '">' +
      '<button class="btn solid" id="suAdd">➕ ' + esc(tr("רשימה חדשה")) + "</button></div>" +
      '<datalist id="suSug">' + sug.slice(0, 300).map(function (n) { return '<option value="' + esc(n) + '">'; }).join("") + "</datalist>" +
      (S.canSave ? "" : '<div class="sub">' + esc(tr("בלי שמירה: אפשר לפתוח את ההוראות של רשימה חדשה ולעבור עליהן.")) + "</div>") + "</div>";
    if (!mine.length) h += '<div class="sub">' + esc(tr("עוד אין רשימות. מקלידים שם ו\"רשימה חדשה\".")) + "</div>";
    mine.forEach(function (r) {
      var n = count(r, tab), all = L1.items.length;
      h += '<div class="card" data-open="' + esc(r.id) + '" style="cursor:pointer"><b>' + L1.icon + " " + esc(r.name) + "</b> " + (n === all ? "✅" : "") +
        '<div class="bar"><i style="width:' + Math.round(n * 100 / all) + '%"></i></div><div class="sub">' + n + "/" + all + " · " + esc(tr("עודכן")) + " " + when(r.upd) + "</div></div>";
    });
    return h;
  }
  function list(id) {
    var rec = recOf(id) || { id: id, kind: tab, name: tab === "org" ? tr("הארגון") : "", done: {} };
    var kind = rec.kind || tab, L1 = LISTS[kind], d = rec.done || {}, n = count(rec, kind), all = L1.items.length, next = nextOf(rec, kind);
    var h = '<div class="card"><div class="hd"><b>' + L1.icon + " " + esc(rec.name || "") + "</b><span>" + n + "/" + all + " · " + Math.round(n * 100 / all) + "%" + (n === all ? " ✅ " + esc(tr("הכל בוצע")) : "") + "</span></div>" +
      '<div class="bar"><i style="width:' + Math.round(n * 100 / all) + '%"></i></div>' +
      '<button class="btn" id="suShare">📤 ' + esc(tr("שלח את מה שנשאר")) + '</button><button class="btn" id="suAll">' + esc(tr("📖 פתח / סגור הכל")) + "</button>" +
      (n && n < all ? '<button class="btn" id="suHide">' + esc(tr(hideDone ? "👁️ הצג גם מה שבוצע" : "🙈 הסתר מה שבוצע")) + "</button>" : "") +
      (kind !== "org" && S.canSave ? '<button class="btn" id="suDel" style="border-color:var(--red,#f55);color:var(--red,#f55)">🗑️ ' + esc(tr("מחק רשימה")) + "</button>" : "") + "</div>";
    h += '<div class="card">';
    L1.items.forEach(function (it, i) {
      var x = d[it[0]], op = isOpen(it[0], next), nx = it[0] === next;
      if (x && hideDone && n < all) return;
      h += '<div class="it' + (x ? " dn" : "") + (nx ? " nx" : "") + '" id="it_' + it[0] + '"><input type="checkbox" data-tick="' + it[0] + '"' + (x ? " checked" : "") + ">" +
        '<div style="flex:1"><div class="tt" data-tog="' + it[0] + '">' + (i + 1) + ". " + esc(tr(it[1])) + (nx ? '<span class="nxb">' + esc(tr("השלב הבא")) + "</span>" : "") + " <span class=\"sub\">" + (op ? "▴" : "▾") + "</span></div>" +
        (x ? '<div class="sub">✓ ' + esc(x.by || "") + " · " + when(x.at) + "</div>" : "") +
        (op ? '<ol>' + it[2].map(function (s) { return "<li>" + esc(tr(s)) + "</li>"; }).join("") + "</ol>" +
          (it[3] || []).map(function (l) { return '<a class="btn" href="' + esc(l[1]) + '" data-url="' + esc(l[1]) + '" target="_blank">' + esc(tr(l[0])) + "</a>"; }).join("") : "") +
        "</div></div>";
    });
    return h + "</div>";
  }
  function results() {
    var r = find(q), h = '<div class="card">';
    if (!r.length) h += '<div class="sub">' + esc(tr("לא נמצא – נסו מילה אחרת")) + "</div>";
    r.forEach(function (x) {
      var it = LISTS[x.kind].items.filter(function (y) { return y[0] === x.id; })[0];
      h += '<div class="it"><div style="flex:1"><div class="tt" data-go="' + x.kind + "|" + x.id + '">' + LISTS[x.kind].icon + " " + esc(tr(it[1])) + ' <span class="sub">· ' + esc(tr(LISTS[x.kind].name)) + "</span></div>" +
        "<ol>" + it[2].map(function (s) { return "<li>" + esc(tr(s)) + "</li>"; }).join("") + "</ol>" +
        (it[3] || []).map(function (l) { return '<a class="btn" href="' + esc(l[1]) + '" data-url="' + esc(l[1]) + '" target="_blank">' + esc(tr(l[0])) + "</a>"; }).join("") + "</div></div>";
    });
    return h + "</div>";
  }
  /** Items whose title / steps hold every word of q. */
  function find(text) {
    var w = norm(text).split(/\s+/).filter(function (x) { return x.length >= 2; }), out = [];
    if (!w.length) return out;
    KINDS.forEach(function (k) {
      LISTS[k].items.forEach(function (it) {
        var hay = norm(it[1] + " " + it[2].join(" ") + " " + LISTS[k].name + " הקמה צקליסט מדריך");
        var title = norm(it[1]), sc = 0, ok = true;
        w.forEach(function (x) {
          // Hebrew forms: "התקנה" / "להתקין" / "התקנת" share their first letters; a prefix letter (ו ה ב ל מ ש) is dropped
          var he = /[א-ת]/.test(x), y = x.replace(/^[והבלמש](?=.{3,})/, "");
          var forms = [x, y].concat(he ? [x.slice(0, Math.max(3, x.length - 2)), y.slice(0, Math.max(3, y.length - 2))] : []);
          var hit = forms.filter(function (f) { return hay.indexOf(f) >= 0; });
          if (hit.length) sc += hit.some(function (f) { return title.indexOf(f) >= 0; }) ? 3 : 1; else ok = false;
        });
        if (ok) out.push({ kind: k, id: it[0], t: it[1], sc: sc });
      });
    });
    return out.sort(function (a, b) { return b.sc - a.sc; }).slice(0, 12);
  }
  function save(rec) { rec.upd = Date.now(); var i = data.indexOf(recOf(rec.id)); if (i >= 0) data[i] = rec; else data.push(rec); if (S.canSave) S.save(rec); }
  function wire() {
    var $ = function (id) { return document.getElementById(id); };
    var qi = $("suQ");
    if (qi) qi.oninput = function () { var p = qi.selectionStart; q = qi.value; draw(); var n = $("suQ"); if (n) { n.focus(); try { n.setSelectionRange(p, p); } catch (e) { } } };
    root.querySelectorAll("[data-tab]").forEach(function (b) { b.onclick = function () { tab = b.dataset.tab; cur = null; draw(); }; });
    root.querySelectorAll("[data-open]").forEach(function (b) { b.onclick = function () { cur = b.dataset.open; draw(); }; });
    root.querySelectorAll("[data-tog]").forEach(function (b) { b.onclick = function () {
      var id = tab === "org" ? "org" : cur, k = b.dataset.tog;
      openIt[k] = !isOpen(k, nextOf(recOf(id), tab)); draw();
    }; });
    root.querySelectorAll("[data-go]").forEach(function (b) { b.onclick = function () { var p = b.dataset.go.split("|"); q = ""; open(p[0], p[1]); }; });
    root.querySelectorAll("[data-url]").forEach(function (a) { a.onclick = function (e) { if (S.openUrl) { e.preventDefault(); S.openUrl(a.dataset.url); } }; });
    root.querySelectorAll("[data-tick]").forEach(function (c) {
      c.onchange = function () {
        var id = tab === "org" ? "org" : cur, rec = recOf(id);
        rec = rec ? JSON.parse(JSON.stringify(rec)) : { id: "org", kind: "org", name: tr("הארגון"), done: {} };
        rec.done = rec.done || {};
        if (c.checked) rec.done[c.dataset.tick] = { by: S.me || "", at: Date.now() }; else delete rec.done[c.dataset.tick];
        save(rec); draw();
      };
    });
    if ($("suBack")) $("suBack").onclick = function () { cur = null; draw(); };
    if ($("suAdd")) $("suAdd").onclick = function () {
      var n = ($("suNew").value || "").trim(); if (!n) { $("suNew").focus(); return; }
      var id = keyOf(tab, n), rec = recOf(id);
      if (!rec) { rec = { id: id, kind: tab, name: n, done: {} }; save(rec); }
      cur = id; draw();
    };
    if ($("suAll")) $("suAll").onclick = function () {
      var L1 = LISTS[tab], nx = nextOf(recOf(tab === "org" ? "org" : cur), tab), any = L1.items.some(function (it) { return !isOpen(it[0], nx); });
      L1.items.forEach(function (it) { openIt[it[0]] = any; }); draw();
    };
    if ($("suHide")) $("suHide").onclick = function () { hideDone = !hideDone; draw(); };
    if ($("suDel")) $("suDel").onclick = function () {
      var rec = recOf(cur); if (!rec || !confirm(tr("למחוק את הרשימה של") + " " + rec.name + "?")) return;
      data = data.filter(function (r) { return r.id !== cur; }); if (S.canSave) S.remove(cur); cur = null; draw();
    };
    if ($("suShare")) $("suShare").onclick = function () {
      var id = tab === "org" ? "org" : cur, rec = recOf(id) || { done: {}, name: "" }, L1 = LISTS[tab], d = rec.done || {};
      var left = L1.items.filter(function (it) { return !d[it[0]]; });
      var t = "🧭 " + tr(L1.name) + (rec.name ? ": " + rec.name : "") + " – " + tr("מה נשאר") + " (" + left.length + "/" + L1.items.length + ")\n\n" +
        left.map(function (it, i) { return "☐ " + (i + 1) + ". " + tr(it[1]) + "\n" + it[2].map(function (s) { return "   • " + tr(s); }).join("\n") +
          (it[3] ? "\n" + it[3].map(function (l) { return "   " + tr(l[0]) + ": " + l[1]; }).join("\n") : ""); }).join("\n\n");
      if (S.share) S.share(t); else if (navigator.share) navigator.share({ text: t }).catch(function () { }); else window.open("https://wa.me/?text=" + encodeURIComponent(t), "_blank");
    };
  }
  function open(kind, itemId) {
    tab = LISTS[kind] ? kind : "org"; q = "";
    if (itemId) { openIt[itemId] = true; focusId = itemId; }
    if (tab !== "org") { var mine = data.filter(function (r) { return r.kind === tab; }).sort(function (a, b) { return (b.upd || 0) - (a.upd || 0); }); cur = mine.length === 1 ? mine[0].id : (cur && recOf(cur) && recOf(cur).kind === tab ? cur : null); }
    draw();
  }

  window.SETUP = {
    init: function (store) { S = store || {}; },
    setData: function (list) { data = (list || []).filter(function (r) { return r && r.id; }); draw(); },
    render: function (el) { root = el; draw(); },
    detach: function () { root = null; },
    find: find,
    open: open,
    lists: function () { return LISTS; },
    back: function () { if (q) { q = ""; draw(); return true; } if (cur) { cur = null; draw(); return true; } return false; }
  };
})();
