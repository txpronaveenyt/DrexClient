#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
dst=/opt/drex-cosmetics
test -s /etc/drex-cosmetics.env
test -x "$dst/.venv/bin/python"
if [ "$(pwd -P)" = "$(cd "$dst" && pwd -P)" ]; then
  echo "Extract the update into a separate directory first."
  exit 1
fi
"$dst/.venv/bin/python" -m unittest -v test_service
backup=$(mktemp -d /root/drex-panel-backup.XXXXXXXX)
cp -a "$dst/app.py" "$dst/templates" "$dst/static" "$dst/presets" "$backup/"
if [ -f /var/lib/drex-cosmetics/closet.db ]; then
  python3 - "$backup/closet.db" <<'PY'
import sqlite3,sys
with sqlite3.connect('/var/lib/drex-cosmetics/closet.db') as src,sqlite3.connect(sys.argv[1]) as dst:
    src.backup(dst)
PY
fi
for file in app.py test_service.py README.md; do install -m 644 "$file" "$dst/$file"; done
for dir in templates static presets; do
  install -d -m 755 "$dst/$dir"
  for file in "$dir"/*; do install -m 644 "$file" "$dst/$file"; done
done
systemctl restart drex-cosmetics
curl --retry 10 --retry-connrefused -fsS -o /dev/null -w 'Local admin HTTP %{http_code}\n' -H 'Host: panel.drexclient.fun' http://127.0.0.1:8789/admin
echo "Backup: $backup"
