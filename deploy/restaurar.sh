#!/bin/sh
# Na pasta deploy: sh restaurar.sh vksport-AAAAMMDDTHHMMSSZ.dump
# O banco atual não é apagado: fica guardado como vksport_antes_<data>.
set -eu
arquivo=${1:?informe o nome de um arquivo de backups/}
antigo=vksport_antes_$(date -u +%Y%m%d%H%M%S)

docker compose exec -T backup dropdb --if-exists vksport_novo
docker compose exec -T backup createdb --owner=vksport_app vksport_novo
# Se a restauração falhar, o banco em uso continua como estava.
if ! docker compose exec -T backup pg_restore --exit-on-error --dbname=vksport_novo "/backups/$arquivo"; then
  docker compose exec -T backup dropdb vksport_novo
  exit 1
fi

docker compose stop backend
# O backend volta mesmo que a troca falhe.
trap 'docker compose start backend' EXIT
docker compose exec -T backup psql --dbname=postgres --set=ON_ERROR_STOP=1 --command="
  BEGIN;
  ALTER DATABASE vksport RENAME TO $antigo;
  ALTER DATABASE vksport_novo RENAME TO vksport;
  COMMIT;"
echo "restaurado de $arquivo; o banco anterior é $antigo"
