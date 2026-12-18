#!/usr/bin/env bash
# First-time setup of a fresh Ubuntu server. Run once, from the repo root:
#   sudo bash deploy/setup-server.sh myname.duckdns.org
# Safe to run again: it never overwrites an existing .env.
set -euo pipefail

SITE="${1:?Give the web address, e.g. myname.duckdns.org}"
cd "$(dirname "$0")/.."
[ "$(id -u)" = 0 ] || { echo "Run it with sudo."; exit 1; }

if ! command -v docker >/dev/null; then
  echo "== Installing Docker"
  apt-get update -q
  apt-get install -yq docker.io docker-compose-v2 docker-buildx
fi

# Spare memory on disk, for building on a small server.
if [ ! -f /swapfile ]; then
  echo "== Adding 2 GB swap"
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

if [ ! -f .env ]; then
  echo "== Creating .env with new random secrets"
  secret() { openssl rand -hex "$1"; }
  umask 077
  cat > .env <<EOF
SITE_ADDRESS=$SITE
POSTGRES_DB=fdl
POSTGRES_USER=fdl_owner
POSTGRES_PASSWORD=$(secret 24)
DB_APP_USER=fdl_app
DB_APP_PASSWORD=$(secret 24)
JWT_SECRET=$(secret 48)
ADMIN_USERNAME=admin
ADMIN_PASSWORD=$(secret 10)
EOF
fi
chmod 600 .env

echo "== Nightly backup at 02:30"
cat > /etc/cron.d/fdl-backup <<EOF
30 2 * * * root bash $PWD/deploy/backup.sh >> /var/log/fdl-backup.log 2>&1
EOF
chmod 644 /etc/cron.d/fdl-backup

echo "== Building and starting (several minutes the first time)"
docker compose --env-file .env -f deploy/docker-compose.yml up -d --build --wait

echo
echo "Done: https://$SITE"
echo "First admin password:  sudo grep ADMIN_PASSWORD .env   (change it after logging in)"
