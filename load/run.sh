#!/usr/bin/env sh
# One measured k6 run against the app in docker compose.
#   load/run.sh 1     (then 2, then 3)
# Seeds load data (once), resets load bookings (every run), runs k6, saves the summary JSON.
set -eu
cd "$(dirname "$0")/.."

RUN="${1:?usage: load/run.sh <run-number>}"
env_value() { grep "^$1=" .env | head -1 | cut -d= -f2-; }

# A separate password for load accounts, generated once and kept in .env (git-ignored).
if [ -z "$(env_value LOAD_PASSWORD)" ]; then
  printf '\n# Password for load-test accounts (load/seed.sql)\nLOAD_PASSWORD=load-%s\n' "$(openssl rand -hex 6)" >> .env
fi
LOAD_PASSWORD="$(env_value LOAD_PASSWORD)"
APP_PORT="$(env_value APP_PORT)"; APP_PORT="${APP_PORT:-8080}"

psql_in_db() {
  docker compose exec -T postgres sh -c 'psql -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "$@"
}

psql_in_db -v pw="$LOAD_PASSWORD" -f - < load/seed.sql
psql_in_db -f - < load/reset.sql

mkdir -p load/results
echo "Run $RUN against http://127.0.0.1:$APP_PORT (about 2.5 minutes)..."
k6 run \
  -e BASE_URL="http://127.0.0.1:$APP_PORT" \
  -e LOAD_PASSWORD="$LOAD_PASSWORD" \
  --summary-export "load/results/run-$RUN.json" \
  load/booking-mix.js
echo "Summary saved to load/results/run-$RUN.json"
