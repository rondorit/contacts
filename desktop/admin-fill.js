// 🌐 Injected into a device's web admin page (router / switch / camera): fills the login form from the network table and presses login once.
// The same script is bundled in the Android app (assets/admin-fill.js) for its in-app browser.
// 10.406: also inside frames of the same page (routers whose login is in a frame / iframe), a password field that is a text field
// until it is focused (type swapped by the page), and a form drawn by the page's script after loading (tries for ~15 s).
(function (U, P, SUBMIT) {
  function vis(e) { return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length); }
  // this document and every same-origin frame inside it
  function docs() {
    var out = [];
    (function walk(d, depth) {
      if (!d || depth > 4) return;
      out.push(d);
      var fr = d.querySelectorAll("iframe,frame");
      for (var i = 0; i < fr.length; i++) { try { walk(fr[i].contentDocument, depth + 1); } catch (e) { } }
    })(document, 0);
    return out;
  }
  function set(el, v) {
    var w = el.ownerDocument.defaultView || window;
    var d = Object.getOwnPropertyDescriptor(w.HTMLInputElement.prototype, "value");
    try { el.focus(); } catch (e) { }
    if (el.readOnly) el.removeAttribute("readonly");
    d.set.call(el, v);
    ["input", "change", "keyup", "blur"].forEach(function (t) { el.dispatchEvent(new w.Event(t, { bubbles: true })); });
  }
  var PWNAME = /pass|pwd|psw|secret|סיסמ/i;
  function pwFields(d) {
    var a = Array.prototype.filter.call(d.querySelectorAll("input[type=password]"), vis);
    if (a.length) return a;
    // a text field that becomes a password field only on focus (named / labelled password)
    return Array.prototype.filter.call(d.querySelectorAll("input"), function (e) {
      return vis(e) && /^(text|)$/i.test(e.type || "") && PWNAME.test((e.name || "") + " " + (e.id || "") + " " + (e.placeholder || "") + " " + (e.getAttribute("aria-label") || ""));
    });
  }
  function fillIn(d) {
    var pws = pwFields(d);
    if (!pws.length) return false;
    var pw = pws[0];
    if (pw.value === P) return true;
    // a read-only field that the page unlocks on focus (against browser autofill) counts too
    var ins = Array.prototype.filter.call(d.querySelectorAll("input"), function (e) { return e !== pw && vis(e) && /^(text|email|tel|)$/i.test(e.type || "") && !e.disabled; });
    var before = ins.filter(function (e) { return e.compareDocumentPosition(pw) & 4; });
    var us = before.length ? before[before.length - 1] : null;
    var sel = Array.prototype.filter.call(d.querySelectorAll("select"), vis).find(function (s) { return /user|login|name|משתמש/i.test((s.name || "") + (s.id || "")); });
    if (us && U) set(us, U);
    else if (sel && U) { for (var i = 0; i < sel.options.length; i++) if (sel.options[i].value.toLowerCase() === U.toLowerCase() || sel.options[i].text.toLowerCase() === U.toLowerCase()) { sel.selectedIndex = i; sel.dispatchEvent(new Event("change", { bubbles: true })); } }
    set(pw, P);
    if (SUBMIT) setTimeout(function () {
      var root = pw.form || d;
      var b = root.querySelector("button[type=submit],input[type=submit],input[type=image]") ||
        Array.prototype.find.call(root.querySelectorAll("button,input[type=button],a,div[role=button],span[role=button],div,span,td"), function (e) {
          return vis(e) && e.children.length < 3 && /^\s*(log ?in|sign ?in|כניסה|התחבר|login|apply|ok|submit|enter)\s*$/i.test((e.value || e.textContent || "").trim());
        }) ||
        Array.prototype.find.call(root.querySelectorAll("button,input[type=button],a"), function (e) { return vis(e) && /log ?in|sign ?in|כניסה|התחבר/i.test((e.value || e.textContent || e.id || "")); });
      if (b) b.click();
      else if (pw.form) { if (pw.form.requestSubmit) pw.form.requestSubmit(); else pw.form.submit(); }
      else pw.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", keyCode: 13, which: 13, bubbles: true }));
    }, 400);
    return true;
  }
  function fill() { var ds = docs(); for (var i = 0; i < ds.length; i++) { try { if (fillIn(ds[i])) return true; } catch (e) { } } return false; }
  var n = 0;
  (function t() { try { if (fill()) return; } catch (e) { } if (++n < 30) setTimeout(t, 500); })();
})
