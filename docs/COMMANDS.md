# BarberBook command guide

Every command you need, from a brand-new Mac to running tests and load tests. Run everything from the repo root
(`~/barberbook` or wherever you cloned it) unless a step says `cd` somewhere else.

| I want to... | Go to |
|---|---|
| Set up a new machine | [1. Install the tools](#1-install-the-tools-once-per-machine) |
| Just run the demo | [2. Run BarberBook](#2-run-barberbook) |
| Demo it to someone | [3. Demo script](#3-demo-script-about-3-minutes) |
| Start, stop, reset | [4. Everyday Docker commands](#4-everyday-docker-commands) |
| Run the tests | [5. Backend tests](#5-backend-tests) |
| Change the website | [6. Frontend development](#6-frontend-development) |
| Run the backend from source | [7. Run the backend without Docker](#7-run-the-backend-without-docker) |
| Look inside the database or Redis | [8. Database and Redis](#8-database-and-redis) |
| Call the API by hand | [9. API by hand](#9-api-by-hand-curl) |
| Run the load test | [10. Load test (k6)](#10-load-test-k6) |
| Save my work | [11. Git](#11-git) |
| Fix a problem | [12. Troubleshooting](#12-troubleshooting) |

---

## 1. Install the tools (once per machine)

**To just run the demo you only need Git and Docker.** Java and Node run inside Docker.
Java 21, Node 24 and k6 are only for running tests, editing the website and load testing.

```sh
# Homebrew, the Mac package installer (skip if `brew --version` works)
/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"

brew install git
```

**Docker: pick one.**

```sh
# Option 1: Docker Desktop (simplest; free for personal use)
brew install --cask docker
open -a Docker                  # wait until the whale icon stops animating

# Option 2: Colima (a lightweight Docker engine)
brew install colima docker docker-compose docker-buildx
mkdir -p ~/.docker
echo '{ "cliPluginsExtraDirs": ["/opt/homebrew/lib/docker/cli-plugins"] }' > ~/.docker/config.json
colima start --cpu 4 --memory 8
```

Check that Docker works:

```sh
docker compose version
docker run --rm hello-world
```

**Optional, for development:**

```sh
brew install --cask corretto@21          # Java 21 (any JDK 21 works)
brew install mise                        # reads mise.toml and installs Node 24 for frontend/
brew install k6                          # load testing
```

---

## 2. Run BarberBook

```sh
git clone https://github.com/diinkarsharma/barberbook.git
cd barberbook

sh scripts/init-env.sh          # creates .env with random passwords (never overwrites an existing one)
docker compose up -d --build    # builds and starts postgres, redis, app, web
docker compose ps               # repeat until all four say (healthy)
```

The first build downloads everything and takes several minutes. Later starts take seconds.

```sh
grep DEMO_PASSWORD .env         # the password for every demo account
open http://127.0.0.1:3000      # the website
```

| URL | What |
|---|---|
| http://127.0.0.1:3000 | Website |
| http://127.0.0.1:8080/api/v1 | API |
| http://127.0.0.1:8080/swagger-ui.html | Swagger UI (try every endpoint) |
| http://127.0.0.1:8080/v3/api-docs | OpenAPI JSON |
| http://127.0.0.1:8080/actuator/health | Health check |

Every port is bound to `127.0.0.1`, so only this machine can open them.

**Demo accounts** (password = `DEMO_PASSWORD`):

| Email | Role |
|---|---|
| `ravi@barberbook.local`, `priya@barberbook.local` | Customers |
| `meera@barberbook.local` | Owner of Fade Factory |
| `arjun@barberbook.local` | Barber at Fade Factory |
| `<first name>@barberbook.local` | Every other barber and owner in `backend/src/main/java/com/barberbook/dev/DemoCatalog.java` |

The demo data (16 shops, 45 barbers) is created on the first start. To start with no demo data, set `APP_PROFILE=`
(empty) in `.env`.

---

## 3. Demo script (about 3 minutes)

1. Log in as **Ravi** → Explore → Noida → a shop → pick a service, barber and time → **Hold**. Show the 5-minute
   countdown → **Confirm**.
2. As Ravi, open Fade Factory → **Walk-in queue** → **Join the queue**.
3. Open a private window (⇧⌘N), log in as **Arjun** → **Dashboard**. Ravi appears straight away. Click **Take**:
   Ravi's screen changes by itself.
4. Dashboard → **Queue TV** for the big-screen board.
5. Show Swagger UI and [RESULTS.md](../RESULTS.md): 1,000 simultaneous requests for one slot, exactly 1 booking.

---

## 4. Everyday Docker commands

```sh
docker compose up -d                 # start (after the first build)
docker compose up -d --build         # rebuild after changing code, then start
docker compose up -d --build app     # rebuild only the backend
docker compose up -d --build web     # rebuild only the website
docker compose ps                    # status of each service
docker compose logs -f app           # follow backend logs (Ctrl+C to stop following)
docker compose logs --tail 100 web   # last 100 lines of the website (nginx) logs
docker compose restart app           # restart the backend
docker compose stop                  # stop, keep containers and data
docker compose down                  # stop and remove containers, KEEP the data
docker compose down -v               # stop and DELETE the database (fresh demo data next start)
colima stop                          # stop the Colima VM (Colima users)
colima start --cpu 4 --memory 8      # start it again
```

---

## 5. Backend tests

Needs Java 21 and a running Docker: the tests start real PostgreSQL and Redis with Testcontainers.

```sh
cd backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)

./mvnw verify                                        # all tests (about 210+) and the build
./mvnw test -Dtest=ShopApiTest                       # one test class
./mvnw test -Dtest='ShopApiTest#getsOneShop'         # one test method
./mvnw test -Dtest='*Hold*'                          # every class matching a pattern
./mvnw test -Dtest=ConcurrentHoldTest                # 1,000 parallel holds on one slot
./mvnw test -Dtest=CheckThenInsertRaceTest           # why check-then-insert double-books
./mvnw -B verify > /tmp/build.log 2>&1; tail -30 /tmp/build.log   # quiet run, read the end
```

Test reports land in `backend/target/surefire-reports/`.

**Colima only:** Testcontainers must find Colima's Docker socket. Run once:

```sh
echo "docker.host=unix://$HOME/.colima/default/docker.sock" >> ~/.testcontainers.properties
echo 'export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock' >> ~/.zshrc
source ~/.zshrc
```

---

## 6. Frontend development

Live-reloading dev server. The backend must be running on `127.0.0.1:8080` (via Docker is fine).

```sh
cd frontend
mise install                 # installs Node 24 from mise.toml (once)
mise exec -- npm ci          # install packages (once, and after package.json changes)
mise exec -- npm run dev     # http://127.0.0.1:5173, reloads on every save
mise exec -- npm run lint    # lint (oxlint)
mise exec -- npm run build   # type-check + production build into frontend/dist
```

The dev server forwards `/api` and `/ws` to the backend, so no CORS setup is needed.
When you're done, rebuild the Docker website so :3000 shows your changes:

```sh
docker compose up -d --build web
```

---

## 7. Run the backend without Docker

Useful for debugging in an IDE. Databases still run in Docker.

```sh
docker compose stop app                  # free port 8080
docker compose up -d postgres redis
cd backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
set -a; source ../.env; set +a           # load the passwords from .env into this shell
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Stop with Ctrl+C. Then `docker compose up -d app` to go back to the Docker backend.

---

## 8. Database and Redis

```sh
# SQL shell inside the database
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Useful queries inside psql:

```sql
\dt                                                        -- list tables
SELECT id, name, city, area FROM shops ORDER BY city, name;
SELECT b.id, s.name AS shop, b.display_name, b.specialty FROM barbers b JOIN shops s ON s.id = b.shop_id;
SELECT id, status, start_at, end_at FROM bookings ORDER BY start_at DESC LIMIT 20;
SELECT * FROM flyway_schema_history;                       -- which migrations ran
\q                                                         -- quit
```

```sh
# Redis shell (hold timers live here). The password comes from .env on your machine.
set -a; source .env; set +a
docker compose exec redis redis-cli -a "$REDIS_PASSWORD" --no-auth-warning
#   KEYS *          list keys          TTL <key>   seconds left on a hold timer
```

Remove only the test bookings and queue entries, keeping shops and accounts:

```sh
docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
TRUNCATE bookings, waitlist_entries, walkin_queue, idempotency_keys;
SQL
```

---

## 9. API by hand (curl)

```sh
set -a; source .env; set +a
API=http://127.0.0.1:8080/api/v1

# Log in and keep the token
TOKEN=$(curl -s -X POST $API/auth/login -H 'Content-Type: application/json' \
  -d "{\"email\":\"ravi@barberbook.local\",\"password\":\"$DEMO_PASSWORD\"}" \
  | python3 -c 'import sys,json;print(json.load(sys.stdin)["accessToken"])')

curl -s $API/shops -H "Authorization: Bearer $TOKEN" | python3 -m json.tool | head -40
curl -s $API/shops/3/services -H "Authorization: Bearer $TOKEN"
curl -s "$API/barbers/3/slots?serviceId=3&date=$(date +%F)" -H "Authorization: Bearer $TOKEN"

# Hold a slot (paste a "start" value from the slots answer), then confirm it
curl -s -X POST $API/holds -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $(uuidgen)" -d '{"barberId":3,"serviceId":3,"start":"<start from slots>"}'
curl -s -X POST $API/bookings/<bookingId>/confirm -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: $(uuidgen)"

curl -s $API/bookings/me -H "Authorization: Bearer $TOKEN"
```

Swagger UI (http://127.0.0.1:8080/swagger-ui.html) does the same in the browser: click **Authorize** and paste the
token.

---

## 10. Load test (k6)

Needs `brew install k6` and the stack running (`docker compose up -d`). Each run takes about 2.5 minutes.

```sh
sh load/run.sh 1             # seeds load data once, resets load bookings, runs k6
sh load/run.sh 2
sh load/run.sh 3
python3 load/summarize.py    # p50 / p95 / p99 and req/s table, plus the median of the runs

# Remove all load-test data afterwards (demo data is not touched)
docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < load/cleanup.sql
```

Raw results go to `load/results/` (not committed). Method and recorded numbers: [RESULTS.md](../RESULTS.md).

---

## 11. Git

```sh
git status                          # what changed (.env must never appear)
git add -A
git commit -m "feat: describe the change"
git push
git pull                            # get changes from GitHub
git log --oneline -10               # recent commits
```

`.env` is in `.gitignore` on purpose: it holds real passwords. A new machine makes its own with
`scripts/init-env.sh`.

---

## 12. Troubleshooting

| Problem | Fix |
|---|---|
| `Cannot connect to the Docker daemon` | Docker isn't running: open Docker Desktop, or `colima start` |
| `port is already allocated` | Something else uses 3000, 8080, 5432 or 6379. Change `WEB_PORT`, `APP_PORT`, `POSTGRES_PORT` or `REDIS_PORT` in `.env`, then `docker compose up -d` |
| `set ... in .env` error on `up` | `.env` is missing: run `sh scripts/init-env.sh` |
| `app` never becomes healthy | `docker compose logs --tail 80 app` and read the first error |
| Login fails | Copy the password again with `grep DEMO_PASSWORD .env`. It's different on every machine |
| Website shows old UI after a change | `docker compose up -d --build web`, then hard-refresh (⇧⌘R) |
| Live updates show "Reconnecting…" | Check `docker compose ps` for `app`; the page reconnects by itself |
| Tests fail with Docker / Testcontainers errors | Docker must be running; Colima users need the two settings in section 5 |
| `JAVA_HOME` errors | `export JAVA_HOME=$(/usr/libexec/java_home -v 21)` |
| Want a completely fresh start | `docker compose down -v`, then `docker compose up -d --build` |
