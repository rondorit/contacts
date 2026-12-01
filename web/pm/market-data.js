/* On IT supplier marketplace: categories, areas and a guess from free text (shared by the web app and the supplier portal;
 * the Android app has the same lists in Market.java). */
window.MKD = (function () {
  var CATS = [
    ["electric", "⚡ חשמל", "חשמל,שקע,לוח חשמל,קצר,הארקה,תאורה,נורה,ups,אל פסק"],
    ["network", "🌐 תקשורת ורשתות", "רשת,wifi,wi-fi,ווי פיי,וויפי,נתב,ראוטר,router,סוויץ,switch,מתג,כבל,אינטרנט,סיב,אקסס פוינט,access point,פריסה"],
    ["cctv", "📹 מצלמות ואבטחה", "מצלמ,אזעקה,dvr,nvr,בקרת כניסה,קודן,אינטרקום,אבטחה"],
    ["computers", "💻 מחשבים ותיקונים", "מחשב,לפטופ,laptop,נייד,מסך,windows,ווינדוס,וירוס,שרת,server,גיבוי"],
    ["printers", "🖨️ מדפסות וצילום", "מדפסת,טונר,דיו,סורק,צילום,printer"],
    ["phones", "☎️ טלפוניה ומרכזיות", "מרכזיה,מרכזייה,שלוחה,טלפוניה,voip,ip phone,קווי"],
    ["ac", "❄️ מיזוג אוויר", "מזגן,מיזוג,מזגנים"],
    ["plumbing", "🚰 אינסטלציה", "נזילה,אינסטלטור,ביוב,צנרת,סתימה,דוד"],
    ["build", "🧱 שיפוצים ובנייה", "שיפוץ,צבע,גבס,נגר,ריצוף,בנייה,מנעולן,מנעול,חלון,דלת"],
    ["it_buy", "🛒 רכש ציוד מחשוב", "לקנות,רכש,הזמנה,להזמין,ציוד,דיסק,זיכרון,כונן,ssd,מקלדת,עכבר,כבלים,רכישה"],
    ["office", "📦 ציוד משרדי וריהוט", "ציוד משרדי,ריהוט,כיסא,שולחן,ארון,נייר"],
    ["software", "🧩 תוכנה ורישוי", "רישיון,רשיון,תוכנה,אופיס,office,אנטי וירוס,antivirus,microsoft,מיקרוסופט,365"],
    ["cleaning", "🧹 ניקיון, הדברה וגינון", "ניקיון,הדברה,גינון,גנן"],
    ["other", "🔧 אחר", ""]
  ];
  var AREAS = [["all", "כל הארץ"], ["north", "צפון"], ["haifa", "חיפה והקריות"], ["sharon", "שרון"], ["center", "מרכז"],
    ["jerusalem", "ירושלים והסביבה"], ["shfela", "שפלה"], ["south", "דרום"]];
  function catName(k) { for (var i = 0; i < CATS.length; i++) if (CATS[i][0] === k) return CATS[i][1]; return k; }
  function areaName(k) { for (var i = 0; i < AREAS.length; i++) if (AREAS[i][0] === k) return AREAS[i][1]; return k; }
  function guess(text) {
    var t = String(text || "").toLowerCase(), best = "", n = 0;
    CATS.forEach(function (c) {
      var hits = 0;
      c[2].split(",").forEach(function (w) { if (w && t.indexOf(w) >= 0) hits++; });
      if (hits > n) { n = hits; best = c[0]; }
    });
    return best;
  }
  /** Suppliers for a category and area: recommended first. */
  function match(list, cat, area, q) {
    q = String(q || "").trim().toLowerCase();
    return list.filter(function (s) {
      if (cat && (s.cats || []).indexOf(cat) < 0) return false;
      if (area && area !== "all" && (s.areas || []).indexOf(area) < 0 && (s.areas || []).indexOf("all") < 0) return false;
      if (q && (s.biz + " " + (s.desc || "") + " " + (s.items || "") + " " + (s.contact || "")).toLowerCase().indexOf(q) < 0) return false;
      return true;
    }).sort(function (a, b) { return (b.featured ? 1 : 0) - (a.featured ? 1 : 0) || String(a.biz).localeCompare(String(b.biz), "he"); });
  }
  var BUY = "לקנות,לרכוש,רכישה,רכש,להזמין,הזמנה,הזמנת,הצעת מחיר,הצעות מחיר,להחליף,החלפת,חסר,נגמר,נגמרו,טונר,דיו,רישיון,רשיון,מנוי,לחדש".split(",");
  var OUT = "טכנאי,איש מקצוע,בעל מקצוע,מיקור חוץ,קבלן,חשמלאי,אינסטלטור,מתקין,נגר,מנעולן,הדברה,ספק חיצוני,מעבדה,להזמין טכנאי".split(",");
  /** Does the text show a need to buy something or bring in an outside professional? -> {kind:"buy"|"out", cat} or null */
  function need(text) {
    var t = String(text || "").toLowerCase(), cat = guess(t);
    var b = BUY.some(function (w) { return t.indexOf(w) >= 0; }), o = OUT.some(function (w) { return t.indexOf(w) >= 0; });
    if (!b && !o) return null;
    return { kind: o && !b ? "out" : "buy", cat: cat };
  }
  function needText(n) { return (n.kind === "buy" ? "🛒 נראה שצריך רכש" : "🧑‍🔧 נראה שצריך איש מקצוע חיצוני") + (n.cat ? ": " + catName(n.cat) : ""); }
  function wa(phone) { var d = String(phone || "").replace(/\D/g, ""); return d.replace(/^0/, "972"); }
  return { CATS: CATS, AREAS: AREAS, catName: catName, areaName: areaName, guess: guess, match: match, wa: wa, need: need, needText: needText };
})();
