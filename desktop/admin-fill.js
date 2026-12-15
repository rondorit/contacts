// 🌐 Injected into a device's web admin page (router / switch / camera): fills the login form from the network table and presses login once.
// The same script is bundled in the Android app (assets/admin-fill.js) for its in-app browser.
(function (U, P, SUBMIT) {
  // 🌐 fills the device's login form (user + password) and, once, presses its login button
  function vis(e) { return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length); }
  function set(el, v) {
    var d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
    el.focus(); d.set.call(el, v);
    el.dispatchEvent(new Event("input", { bubbles: true })); el.dispatchEvent(new Event("change", { bubbles: true })); el.dispatchEvent(new Event("keyup", { bubbles: true }));
  }
  function fill() {
    var pws = Array.prototype.filter.call(document.querySelectorAll("input[type=password]"), vis);
    if (!pws.length) return false;
    var pw = pws[0];
    if (pw.value === P) return true;
    var ins = Array.prototype.filter.call(document.querySelectorAll("input"), function (e) { return vis(e) && /^(text|email|tel|)$/i.test(e.type || "") && !e.readOnly && !e.disabled; });
    var before = ins.filter(function (e) { return e.compareDocumentPosition(pw) & Node.DOCUMENT_POSITION_FOLLOWING; });
    var us = before.length ? before[before.length - 1] : null;
    var sel = Array.prototype.filter.call(document.querySelectorAll("select"), vis).find(function (s) { return /user|login|name|משתמש/i.test((s.name || "") + (s.id || "")); });
    if (us && U) set(us, U);
    else if (sel && U) { for (var i = 0; i < sel.options.length; i++) if (sel.options[i].value.toLowerCase() === U.toLowerCase() || sel.options[i].text.toLowerCase() === U.toLowerCase()) { sel.selectedIndex = i; sel.dispatchEvent(new Event("change", { bubbles: true })); } }
    set(pw, P);
    if (SUBMIT) setTimeout(function () {
      var root = pw.form || document;
      var b = root.querySelector("button[type=submit],input[type=submit]") ||
        Array.prototype.find.call(root.querySelectorAll("button,input[type=button],a,div[role=button],span[role=button]"), function (e) { return vis(e) && /log ?in|sign ?in|כניסה|התחבר|login|apply|ok/i.test((e.value || e.textContent || e.id || "").trim()); });
      if (b) b.click();
      else if (pw.form) { if (pw.form.requestSubmit) pw.form.requestSubmit(); else pw.form.submit(); }
      else pw.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", keyCode: 13, which: 13, bubbles: true }));
    }, 400);
    return true;
  }
  var n = 0;
  (function t() { try { if (fill()) return; } catch (e) { } if (++n < 20) setTimeout(t, 500); })();
})
