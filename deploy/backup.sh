#!/bin/sh
# Um dump por dia em /backups, guardado por 14 dias.
set -eu
# Os dumps têm dados pessoais e hash de senha.
umask 077
chmod 700 /backups
# Sobra de um dump interrompido.
rm -f /backups/*.parcial

# Na primeira subida o banco fica vazio até o backend aplicar as migrações.
until [ "$(psql -Atc "SELECT to_regclass('espaco') IS NOT NULL")" = t ]; do sleep 5; done

while true; do
  arquivo=/backups/vksport-$(date -u +%Y%m%dT%H%M%SZ).dump
  if pg_dump --format=custom --file="$arquivo.parcial"; then
    mv "$arquivo.parcial" "$arquivo"
    echo "backup: $arquivo"
    # Só apaga os antigos depois de um dump que deu certo.
    find /backups -name 'vksport-*.dump' -mtime +14 -delete
    sleep 86400
  else
    rm -f "$arquivo.parcial"
    echo "backup: FALHOU; tento de novo em 5 minutos" >&2
    sleep 300
  fi
done
