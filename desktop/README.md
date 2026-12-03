# On IT for Windows

The team web app (https://rondorit.github.io/contacts/) as an installed Windows app (Electron).
Built by `.github/workflows/build-desktop.yml` on every push that changes `desktop/`, and on demand
(Actions → Build Windows app → Run workflow). The installer is attached to the release `desktop`.

Local build: `npm install && npm run dist` (on Windows) → `dist/OnIT-Setup-<version>.exe`.
