# Project notes

**Language: always write to the user in Hebrew** — every reply, question, status line and summary, in every session.

Android app "On IT" (formerly "לקוחות ושירות"; project ClientCallerID). Java, no AndroidX in app code, programmatic UI.
Source files are ASCII only: write Hebrew as \uXXXX escapes (helper: esc.py-style conversion).

## User guide — keep it current
The user asked that the user guide be updated with **every** change to the app.
- Source: `docs/guide/user-guide.html` (Hebrew, RTL). It is bundled into the app (assets) and
  attached to the GitHub release together with `user-guide.pdf`.
- On every feature change: update the relevant section, the version badge/footer, and the
  "מה חדש" table; then run `docs/guide/build-pdf.sh` and commit both files.

## Pre-pilot tests (in the app)
`docs/qa/checklist.json` is the test list the app's "🧪 בדיקות לפני פיילוט" screen loads (from GitHub, bundled as fallback).
When a feature is added or changed, add / update its test there (stable `id`). A test marked failed in the app becomes a
GitHub issue labelled `qa-fail` in the **private** repo `rondorit/onit-qa` (function `qaIssue`); fix it, reply on the issue, and close it when the fix is released.
The first pilot has no monitoring and no invoicing: their tests are kept in `docs/qa/checklist-later.json` (the app does not load it).
A new test of those modules goes there, until the user brings them into a pilot.

## Releases
Every push to `main` builds the APK and replaces release `latest`; other branches publish to `preview`.
Bump `versionCode` / `versionName` in `ClientCallerID/app/build.gradle` for each release.

## Web app (GitHub Pages)
The site https://rondorit.github.io/contacts is served from the `gh-pages` branch (a copy of `web/`; the Windows app loads `desk.js` from there too).
The workflow `.github/workflows/pages.yml` copies `web/` to `gh-pages` after every push to `cloud` that changes `web/` - do not copy by hand.
(A change on another branch reaches the site when it is merged into `cloud`.)

## Security tests
`cloud/test/rules.test.mjs` tests the database rules on the Firestore emulator; `functions/test/security.test.js` tests the server's
pure decisions (`functions/gates.js`). Both run in the workflow `security-tests.yml` on every push that touches `cloud/` or `functions/`.
When a rule or a limit changes, add / update its test there.
A test named `[checklist-id] …` covers the cloud side of that pre-pilot check; such a check is marked 🤖 in `docs/qa/checklist.json`
(its `how` says what is tested automatically and what is left for the screen). Keep the two in step.

## Privacy
Client data files (Excel/Access with names and ID numbers) must never be committed — the repo is public.

## Links for the user
After every change that needs an install or a file, give the user direct links:
- Android APK (cloud branch): https://github.com/rondorit/contacts/releases/download/preview/ClientCallerID.apk
  (release page: https://github.com/rondorit/contacts/releases/tag/preview; main branch: .../releases/tag/latest)
- Web app (iPhone / computer): https://rondorit.github.io/contacts
- User guide: https://github.com/rondorit/contacts/releases/download/preview/user-guide.pdf
- Any edited file: its GitHub link, e.g. https://github.com/rondorit/contacts/blob/cloud/<path>

## Caught errors
Never leave a `catch` empty: call `Err.log(e)` in it (Java and Kotlin). `Err` counts swallowed errors per place in the code; the
crash dialog and a failed pre-pilot test show them. An error that is truly expected (e.g. `InterruptedException` in a sleep) gets a comment instead.

## Translations
Texts are written in Hebrew in the code (`T.t("…")` / `t("…")`) and translated from `assets/i18n/<code>.json`.
After adding texts, run the workflow "Translate app texts (AI)" with `en,ru,ar` (`tools/i18n-fill.mjs`): `en` first picks up the new
Hebrew texts from the code, then the other languages. `SCAN_ONLY=1 node tools/i18n-fill.mjs ru` only counts what is missing.

## Customers' secrets
The Morning API secret of each organisation (`acctKeys/{org}.secret`) is sealed with `functions/secret-box.js` when the GitHub secret
`ACCT_SECRET_KEY` is set (written to `functions/.env` at deploy). Never change that key once set - every customer would have to connect again.

## Modules
A part of the app that a customer can go without is a module: its key is in `Modules.java` (phone), `MODS` / `PLAN_MODS` in `web/index.html`,
`web/a.html`, `web/pkg.js`, and `PLAN_MODS` in `functions/gates.js`. A module closed in the plan (`orgs/{org}.allowed.{key} == false`) must be
closed in three places: the screens (`Modules.gate` / `modOn`), the database rules (`inPlan(o, key)` on create / update) and the server
(`planOff(org, key)`). The monitoring (`monitor`) is such a module - new monitoring screens, collections and functions follow the same three.
