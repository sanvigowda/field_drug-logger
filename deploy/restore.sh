#!/usr/bin/env bash
# Puts a backup back. REPLACES the database and signing key of this server.
#   sudo bash deploy/restore.sh db-20261224-023000.dump keys-20261224-023000.tar
# The system must have been started once (so the database logins exist).
set -euo pipefail
DUMP="$(realpath "${1:?Give the db-….dump file}")"
KEYS="$(realpath "${2:?Give the keys-….tar file}")"
cd "$(dirname "$0")/.."
compose() { docker compose --env-file "${ENV_FILE:-.env}" -f deploy/docker-compose.yml "$@"; }

echo "This replaces ALL records on this server with the backup $(basename "$DUMP")."
read -r -p "Type REPLACE to go on: " answer
[ "$answer" = REPLACE ] || { echo "Nothing changed."; exit 1; }

compose exec -T postgres pg_restore --list < "$DUMP" > /dev/null # readable?
compose exec -T backend sh -c 'cd /keys && tar -xf -' < "$KEYS"
compose stop backend
compose exec -T postgres sh -c 'dropdb --force -U "$POSTGRES_USER" "$POSTGRES_DB" && createdb -U "$POSTGRES_USER" "$POSTGRES_DB"'
compose exec -T postgres sh -c 'pg_restore --exit-on-error -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$DUMP"
compose up -d --wait backend
echo "Restored. Log in and run Verify records."
