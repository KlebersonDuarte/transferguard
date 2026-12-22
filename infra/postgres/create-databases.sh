#!/bin/sh
set -eu

create_service_database() {
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" --dbname postgres \
    -v owner="$1_owner" -v app="$1_app" -v database="$1_db" \
    -v owner_password="$2" -v app_password="$3" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'owner', :'owner_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner') \gexec
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'app', :'app_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'app') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'database', :'owner')
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = :'database') \gexec
REVOKE ALL ON DATABASE :"database" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"database" TO :"app";
SQL
}

create_auditor() {
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" --dbname postgres \
    -v password="$1" <<'SQL'
SELECT format('CREATE ROLE auditor LOGIN PASSWORD %L', :'password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'auditor') \gexec
GRANT CONNECT ON DATABASE accounts_db, transfers_db TO auditor;
SQL
}

create_service_database accounts "$ACCOUNTS_OWNER_PASSWORD" "$ACCOUNTS_APP_PASSWORD"
create_service_database transfers "$TRANSFERS_OWNER_PASSWORD" "$TRANSFERS_APP_PASSWORD"
create_service_database risk "$RISK_OWNER_PASSWORD" "$RISK_APP_PASSWORD"
create_auditor "$AUDITOR_PASSWORD"
