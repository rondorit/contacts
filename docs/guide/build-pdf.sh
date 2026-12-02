#!/bin/sh
# Regenerates user-guide.pdf and voice-guide.pdf from their HTML (headless Chrome).
cd "$(dirname "$0")" || exit 1
for g in user-guide voice-guide; do
  google-chrome --headless --no-sandbox --disable-gpu --no-pdf-header-footer \
    --print-to-pdf=$g.pdf "file://$PWD/$g.html"
done
