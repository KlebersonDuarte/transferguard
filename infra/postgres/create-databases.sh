#!/bin/sh
# Runs once, when the PostgreSQL volume is empty.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v owner_password="$ACCOUNTS_OWNER_PASSWORD" \
  -v app_password="$ACCOUNTS_APP_PASSWORD" <<'SQL'
CREATE ROLE accounts_owner LOGIN PASSWORD :'owner_password';
CREATE ROLE accounts_app LOGIN PASSWORD :'app_password';
CREATE DATABASE accounts_db OWNER accounts_owner;
REVOKE ALL ON DATABASE accounts_db FROM PUBLIC;
GRANT CONNECT ON DATABASE accounts_db TO accounts_app;
SQL
