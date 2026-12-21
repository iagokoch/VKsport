#!/bin/sh
# Um dump por dia em /backups, guardado por 14 dias.
set -eu

while true; do
  arquivo=/backups/vksport-$(date -u +%Y%m%dT%H%M%SZ).dump
  if pg_dump --format=custom --file="$arquivo.parcial"; then
    mv "$arquivo.parcial" "$arquivo"
    echo "backup: $arquivo"
  else
    rm -f "$arquivo.parcial"
    echo "backup: FALHOU" >&2
  fi
  find /backups -name 'vksport-*.dump' -mtime +14 -delete
  sleep 86400
done
