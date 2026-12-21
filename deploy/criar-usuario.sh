#!/bin/sh
# Roda só na primeira subida. A aplicação é dona do banco, mas não é superusuário.
psql --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" --set=ON_ERROR_STOP=1 \
  --set=senha="$DATABASE_APP_PASSWORD" <<'SQL'
CREATE ROLE vksport_app LOGIN PASSWORD :'senha';
ALTER DATABASE vksport OWNER TO vksport_app;
SQL
