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

## Releases
Every push to `main` builds the APK and replaces release `latest`; other branches publish to `preview`.
Bump `versionCode` / `versionName` in `ClientCallerID/app/build.gradle` for each release.

## Privacy
Client data files (Excel/Access with names and ID numbers) must never be committed — the repo is public.

## Links for the user
After every change that needs an install or a file, give the user direct links:
- Android APK (cloud branch): https://github.com/rondorit/contacts/releases/download/preview/ClientCallerID.apk
  (release page: https://github.com/rondorit/contacts/releases/tag/preview; main branch: .../releases/tag/latest)
- Web app (iPhone / computer): https://rondorit.github.io/contacts
- User guide: https://github.com/rondorit/contacts/releases/download/preview/user-guide.pdf
- Any edited file: its GitHub link, e.g. https://github.com/rondorit/contacts/blob/cloud/<path>
