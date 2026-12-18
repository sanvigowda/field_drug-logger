#!/usr/bin/env bash
# Saves the database (records and photos) and the signing key. Keeps 14 days.
# Runs every night (setup-server.sh); by hand: sudo bash deploy/backup.sh
#
# These files are on the same server: copy them to the laptop too (step-8.md).
set -euo pipefail
umask 077 # only root may read them: they hold evidence and the private key
cd "$(dirname "$0")/.."

DIR="${BACKUP_DIR:-/var/backups/fdl}"
NOW="$(date -u +%Y%m%d-%H%M%S)"
compose() { docker compose --env-file "${ENV_FILE:-.env}" -f deploy/docker-compose.yml "$@"; }
mkdir -p "$DIR"

# Written under a temporary name first, so a broken backup never looks complete.
compose exec -T postgres sh -c 'pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$DIR/db.part"
compose exec -T postgres pg_restore --list < "$DIR/db.part" > /dev/null
mv "$DIR/db.part" "$DIR/db-$NOW.dump"
compose exec -T backend tar -C /keys -cf - . > "$DIR/keys.part"
mv "$DIR/keys.part" "$DIR/keys-$NOW.tar"

find "$DIR" -type f \( -name 'db-*.dump' -o -name 'keys-*.tar' \) -mtime +14 -delete
echo "$NOW saved: $(du -h "$DIR/db-$NOW.dump" | cut -f1) database, signing key"
