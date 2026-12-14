#!/bin/sh
# Creates the API's login role. It is not the owner of any table and has no
# BYPASSRLS, so PostgreSQL row-level security applies to every query it runs.
# Flyway migrations run as the owner ($POSTGRES_USER) and grant table access.
set -eu
: "${APP_DB_USER:=wasla_app}"
: "${APP_DB_PASSWORD:?APP_DB_PASSWORD must be set}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v app_user="$APP_DB_USER" -v app_password="$APP_DB_PASSWORD" <<'EOSQL'
CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT CONNECT ON DATABASE :"DBNAME" TO :"app_user";
EOSQL
