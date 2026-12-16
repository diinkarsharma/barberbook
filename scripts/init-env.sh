#!/usr/bin/env sh
# Creates .env from .env.example with fresh random secrets, so a fresh clone can run `docker compose up`.
# Never overwrites an existing .env. Prints no secret values.
set -eu

cd "$(dirname "$0")/.."

if [ -e .env ]; then
  echo ".env already exists; leaving it unchanged."
  exit 0
fi

rand_hex() { openssl rand -hex "$1"; }

umask 077
sed \
  -e "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(rand_hex 24)|" \
  -e "s|^REDIS_PASSWORD=.*|REDIS_PASSWORD=$(rand_hex 24)|" \
  -e "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 32)|" \
  -e "s|^DEMO_PASSWORD=.*|DEMO_PASSWORD=demo-$(rand_hex 6)|" \
  .env.example > .env

echo "Created .env with random passwords and a JWT secret."
echo "Demo accounts (dev profile) use DEMO_PASSWORD; see it with: grep DEMO_PASSWORD .env"
