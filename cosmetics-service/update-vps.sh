#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")"

dst=/opt/drex-cosmetics
service=drex-cosmetics
env_file=/etc/drex-cosmetics.env
database=/var/lib/drex-cosmetics/closet.db
if [[ $EUID != 0 ]]; then
  echo "Run this update with sudo." >&2
  exit 1
fi
if ! [[ -s "$env_file" && -x "$dst/.venv/bin/python" && -f "$dst/app.py" ]]; then
  echo "This updater needs the existing Drex cosmetics installation at $dst." >&2
  exit 1
fi
if [[ "$(pwd -P)" = "$(cd "$dst" && pwd -P)" ]]; then
  echo "Extract the update into a separate directory." >&2
  exit 1
fi
exec 8>/run/lock/drex-cosmetics-update.lock
if ! flock -n 8; then
  echo "Another Drex cosmetics update is already running." >&2
  exit 1
fi

python="$dst/.venv/bin/python"
"$python" -m unittest -v test_service test_web
backup=$(mktemp -d /root/drex-web-backup.XXXXXXXX)
files=(app.py assistant.py dashboard.py partners.py test_service.py test_web.py README.md)
for directory in templates static presets; do
  for path in "$directory"/*; do
    if [[ -f "$path" ]]; then files+=("$path"); fi
  done
done
for path in "${files[@]}"; do
  if [[ -f "$dst/$path" ]]; then
    install -d "$backup/$(dirname "$path")"
    cp -a "$dst/$path" "$backup/$path"
  fi
done
if [[ -f "$database" ]]; then
  "$python" - "$database" "$backup/closet.db" <<'PY'
import sqlite3
import sys
from pathlib import Path

with sqlite3.connect(Path(sys.argv[1]).as_uri() + "?mode=ro", uri=True) as source:
    with sqlite3.connect(sys.argv[2]) as output:
        source.backup(output)
PY
fi

rollback() {
  code=$?
  trap - EXIT
  if [[ $code == 0 ]]; then return; fi
  set +e
  failed=0
  for path in "${files[@]}"; do
    if [[ -f "$backup/$path" ]]; then
      cp -a "$backup/$path" "$dst/$path" || failed=1
    else
      rm -f -- "$dst/$path" || failed=1
    fi
  done
  systemctl restart "$service" || failed=1
  if [[ $failed == 0 ]]; then
    echo "Update failed. Restored the previous service files from $backup." >&2
  else
    echo "Update failed and automatic rollback was incomplete. Backup: $backup" >&2
  fi
  exit "$code"
}
trap rollback EXIT
for path in "${files[@]}"; do
  install -D -m 644 "$path" "$dst/$path"
done

check() {
  curl --retry 7 --retry-connrefused --max-time 7 -fsS -H "Host: $1" "http://127.0.0.1:8789$2"
}
systemctl restart "$service"
check drexclient.fun / > /dev/null
check panel.drexclient.fun /admin > /dev/null
check api.drexclient.fun /v1/partner-servers | "$python" -c '
import json
import sys
data = json.load(sys.stdin)
if not isinstance(data.get("servers"), list):
    sys.exit("Partnered Servers endpoint returned an invalid directory.")
'
trap - EXIT
echo "Drex website, panel and Partnered Servers API passed local checks."
echo "Backup: $backup"
