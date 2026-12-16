# BarberBook

A booking platform for barbershops. Customers pick a barber, service and time slot, hold it for 5 minutes and
confirm it. Barbers manage their shifts, breaks and time off. Shops run a live walk-in queue, and freed slots are
offered to a waitlist automatically.

The core promise is **no double booking, even under heavy concurrency**: in 5 runs of 1,000 simultaneous requests
for the same slot, exactly 1 succeeded each time (details in [RESULTS.md](RESULTS.md)).

**Stack:** Java 21, Spring Boot 4.1.3 (Web MVC, Security with JWT resource server, Data JPA, WebSocket/STOMP),
PostgreSQL 16, Redis 7.4, Flyway, React 19 + TypeScript (Vite), nginx, Docker Compose, Testcontainers, k6.

## Architecture

```mermaid
flowchart LR
    B[Browser<br/>React SPA] -- "HTTP: /, /api/*, /ws" --> N[nginx<br/>static files + reverse proxy]
    N -- "/api/v1/* (REST, JWT)" --> A[Spring Boot app]
    N -- "/ws (STOMP over WebSocket)" --> A
    A -- "JPA / JDBC<br/>exclusion constraint, advisory locks" --> P[(PostgreSQL 16)]
    A -- "hold timers (TTL keys)" --> R[(Redis 7.4)]
    R -. "keyevent: expired" .-> A
    A -. "@Scheduled sweeper (30 s)" .-> P
```

- **One origin.** nginx serves the built React files and forwards `/api/` and `/ws` to the app, so the browser
  never makes a cross-origin call and no CORS configuration is needed. In development the Vite dev server does the
  same job with its proxy.
- **PostgreSQL is the source of truth.** Every booking, hold, queue entry and waitlist entry lives there.
- **Redis only holds timers.** A hold writes a key with a 5-minute TTL (10 minutes for a waitlist offer). When Redis reports the key expired, the
  app releases the hold. If Redis is down, a sweeper finds overdue holds in Postgres every 30 s, so nothing is lost.
- **Live updates** use STOMP over WebSocket with a simple in-memory broker:
  - `/topic/shops/{id}/queue` gets a full queue snapshot on every change.
  - `/user/queue/*` carries private messages ("your hold expired", "a slot was offered to you").

### Booking flow

```mermaid
sequenceDiagram
    participant C as Customer
    participant A as App
    participant P as PostgreSQL
    participant R as Redis
    C->>A: POST /holds (Idempotency-Key)
    A->>P: check schedule, lock customer row (cap: 2 holds)
    A->>P: pg_advisory_xact_lock(barber), INSERT booking HELD
    P-->>A: ok, or 23P01 exclusion violation -> 409 SLOT_TAKEN
    A->>R: after commit: SET hold key, TTL 5 min
    A-->>C: 201 Created
    C->>A: POST /bookings/{id}/confirm
    A->>P: HELD -> CONFIRMED
    Note over R,A: if not confirmed in time
    R-->>A: key expired event (or the sweeper finds it)
    A->>P: HELD -> EXPIRED, offer the gap to the waitlist
    A-->>C: STOMP push to the next waitlisted customer
```

## Quick start

Needs Docker with Compose (tested with Colima on macOS) and `openssl`.

```sh
scripts/init-env.sh             # creates .env with random secrets (never overwrites an existing one)
docker compose up -d --build    # postgres, redis, app, web
docker compose ps               # wait until all four say (healthy)
```

Open **http://127.0.0.1:3000**. Every port is published on `127.0.0.1` only, so nothing is reachable from other
machines.

| What | URL |
|---|---|
| Web app | http://127.0.0.1:3000 |
| API | http://127.0.0.1:8080/api/v1 |
| Swagger UI | http://127.0.0.1:8080/swagger-ui.html |
| OpenAPI JSON | http://127.0.0.1:8080/v3/api-docs |

### Demo accounts

The `dev` profile (the default in Compose) seeds 16 fictional shops in Noida, Delhi and Gurugram (45 barbers) on start, adding only what is missing (`backend/src/main/java/com/barberbook/dev/DemoCatalog.java`). All accounts use the password
`DEMO_PASSWORD` from your `.env` (`grep DEMO_PASSWORD .env`).

| Email | Role |
|---|---|
| `ravi@barberbook.local`, `priya@barberbook.local` | Customers |
| `meera@barberbook.local` | Owner of Fade Factory |
| `<first name>@barberbook.local` | Every other barber and owner in `DemoCatalog` (e.g. `kabir`, `rohan`) |
| `kiran@barberbook.local` | Owner of Kings Cuts |
| `arjun@barberbook.local`, `bala@barberbook.local` | Barbers at Fade Factory |
| `chetan@barberbook.local` | Barber at Kings Cuts |

Set `APP_PROFILE=` (empty) in `.env` to start without demo data.

A good two-window demo: log in as Ravi in one window and Priya in another (a private window), both on the Fade Factory
live queue. Ravi joins, Priya sees it appear. Then log in as Arjun and seat him from the dashboard.

## Features

| Area | What it does |
|---|---|
| Auth | Register and log in. BCrypt passwords. HS256 JWT checked by Spring's OAuth2 resource server. Roles: customer, barber, owner. |
| Shops | Shops, their barbers and services. |
| Schedules | Weekly shifts, breaks and time off per barber. A barber edits only their own; an owner edits any barber in their shops. Customers never. |
| Slots | `GET /barbers/{id}/slots?serviceId&date` lists free start times: shift minus breaks, time off and existing bookings, in the shop's time zone. |
| Holds | `POST /holds` reserves a slot for 5 minutes (waitlist offers: 10). At most 2 active holds per customer. |
| Bookings | Confirm, cancel, my bookings, a barber's day view. |
| Idempotency | `Idempotency-Key` header on writes: retries return the original response, never a second booking. |
| Expiry | Unconfirmed holds expire through Redis key events, with a Postgres sweeper as the backup. |
| Waitlist | Join for a day (one barber or any). A freed slot is offered to the first matching customer as a hold. |
| Walk-in queue | Ticket numbers, estimated wait, live updates to every screen watching the shop. |
| Errors | RFC 9457 `application/problem+json` with a stable `code` field (`SLOT_TAKEN`, `HOLD_LIMIT_REACHED`, ...). |

## Design decisions and trade-offs

### 1. The database guarantees "no double booking", not Java code
"Check if the slot is free, then insert" has a gap between the check and the insert. Under load, many requests pass
the check together. A forced-timing test created **8 bookings for one slot** that way
(`CheckThenInsertRaceTest`).

Instead, `bookings` has a PostgreSQL **exclusion constraint**:
`EXCLUDE USING gist (barber_id WITH =, slot WITH &&) WHERE (status IN ('HELD','CONFIRMED'))`. `slot` is a `tstzrange`
column generated from `start_at`/`end_at`, so Java only works with plain timestamps. Postgres checks for overlap
inside the insert itself, so no timing can sneak past it. Java still checks the *schedule* (is the barber working
then?), because that is a business rule rather than a race.

**Trade-off:** this ties the design to PostgreSQL (btree_gist plus range types). That was an acceptable cost for a
guarantee that is enforced in one place.

### 2. Advisory lock per barber: fixing a deadlock the constraint caused
The first 1,000-request test showed **566 deadlocks (40P01)** and pool exhaustion. There were still zero double
bookings, but there were hundreds of 500s. Two inserts that clash each wait for the other's uncommitted index entry.

The fix is `pg_advisory_xact_lock(1, barberId)` just before the insert, so writers for *one barber* take turns while
different barbers stay fully parallel. After the fix: 0 deadlocks and 0 errors in 5 × 1,000 requests. The
constraint is still the guarantee. The lock only makes the losers fail cleanly with `409 SLOT_TAKEN`.

### 3. Redis timers plus a sweeper for hold expiry
Redis key-expiry events are fast but "fire and forget": if the app is down when a key expires, the event is lost. A
`@Scheduled` sweeper scans Postgres every 30 s for overdue holds. Both paths call the same idempotent
`expireIfDue`, so running both is safe.

The Redis key is written **after commit**, and Redis errors are only logged. Redis being down delays expiry by up
to 30 s but never blocks a booking. The readiness check depends on the database only, for the same reason.

### 4. Idempotency keys as a servlet filter
The primary key is `(user_id, key)`, and the request fingerprint is SHA-256 of method + path + body.

| Case | Response |
|---|---|
| Same key, same fingerprint, finished | The stored response is replayed with `Idempotent-Replayed: true` |
| Same key, different body | `422` |
| Same key, still running | `409 REQUEST_IN_PROGRESS` |

5xx responses and retryable 409s release the key so the client can try again. Keys are kept for 24 h. A request
that crashed mid-way leaves an "in progress" row that is reclaimed after 1 minute.

### 5. Concurrency inside one customer, one shop
- **2-hold cap:** the customer row is locked with `SELECT ... FOR UPDATE` before counting, so two parallel holds
  can't both see "1 active".
- **Queue ticket numbers:** the shop row is locked, so numbers are unique and in order.
- **Waitlist offers:** entries are picked with `FOR UPDATE SKIP LOCKED`, so two freed slots never go to the same
  person.

### 6. JWT: where it lives and how WebSockets use it
- **Signing:** tokens are HS256, signed and checked by the app (Nimbus via Spring Security), with no extra JWT
  library.
- **Browser storage:** the token is in `sessionStorage`. That avoids CSRF, since nothing is sent automatically, at
  the cost of being readable by any XSS. The strict CSP (`script-src 'self'`) reduces that risk.
- **WebSockets:** the token travels in the STOMP **CONNECT** frame, because browsers can't set headers on a
  WebSocket upgrade.
- **Subscriptions:** they are checked against an allow-list (`/user/queue/...`, `/topic/shops/{id}/queue`), and
  client SENDs are refused.

### 7. Hardening by default
- **Containers:** every one runs as a non-root user and publishes only on `127.0.0.1`.
- **Secrets:** they come from `.env` (git-ignored) through fail-fast `${VAR:?}` references. The repo contains no
  real secret.
- **nginx headers:** a CSP, `X-Frame-Options: DENY`, `nosniff` and `no-referrer`, and the version is not
  advertised.

## Results

Measured on an Apple M4 Pro laptop with everything in Docker. Full method and raw tables are in
[RESULTS.md](RESULTS.md).

| Measure | Result |
|---|---|
| Double bookings, 5 runs × 1,000 concurrent holds on one slot | **0** (exactly 1 × 201 and 999 × 409 each run) |
| Naive check-then-insert, 8 racing transactions | 8 bookings (with the constraint: 1) |
| Same idempotency key sent 100 times | 1 booking |
| Same key, 50 concurrent requests | 1 × 201, 49 × 409 `REQUEST_IN_PROGRESS` |
| k6 mixed traffic at ~140 req/s (median of 3 runs) | p50 2.49 ms, p95 4.80 ms, p99 5.97 ms, 0.00% failed |

The 140 req/s figure is the load that was applied, not a measured maximum.

## Running the tests

```sh
cd backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS; any JDK 21 works
./mvnw verify        # 210 tests; Testcontainers starts real Postgres and Redis
```

The integration tests use real PostgreSQL and Redis through Testcontainers, so Docker must be running.

**Colima note:** Testcontainers needs to find Colima's socket and mount it into its cleanup container (Ryuk):

```sh
echo "docker.host=unix://$HOME/.colima/default/docker.sock" >> ~/.testcontainers.properties
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

Frontend checks:

```sh
cd frontend
npm ci
npm run lint
npm run build
npm run dev          # http://127.0.0.1:5173, proxies /api and /ws to the app on :8080
```

### Load test (k6)

```sh
docker compose up -d --build
load/run.sh 1 && load/run.sh 2 && load/run.sh 3   # seeds load data, resets bookings, runs k6
python3 load/summarize.py                         # the table used in RESULTS.md
docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < load/cleanup.sql
```

## Project layout

```
backend/     Spring Boot app: one package per feature (auth, shop, schedule, slot, hold, booking,
             idempotency, waitlist, queue, live, security, common, config, dev)
             src/main/resources/db/migration: Flyway SQL (V1 schema ... V4 shop details)
frontend/    React + TypeScript (Vite); Dockerfile + nginx.conf for the production image
load/        k6 script, seed/reset/cleanup SQL, run and summary scripts
scripts/     init-env.sh
docs/        STUDY_NOTES.md: every concept and interview question from building this
RESULTS.md   measured numbers only
```

## Known limitations

- **Walk-in wait times ignore upcoming bookings.** The estimate uses only who is on shift and who is queued ahead.
- **Single instance for live updates.** The in-memory STOMP broker only reaches clients connected to the same app
  instance. Two app instances would need a broker relay (RabbitMQ or ActiveMQ).
- **Shifts can't cross midnight.** A 22:00–02:00 shift must be entered as two shifts.
- **Schedule overlap checks are check-then-save in Java.** Two owners editing the same barber's shifts at the same
  moment could create overlapping shifts. Bookings are not affected, because they have the constraint. A
  constraint on shifts would close this.
- **Idempotency crash edge case.** If the app dies after committing the booking but before storing the response, a
  retry after the 1-minute reclaim runs again and gets `409 SLOT_TAKEN` instead of a replay. Still no duplicate.
- **Waitlist offers only the freed booking's exact time,** not a larger merged gap.
- **Self-issued HS256 tokens.** Fine for one service. A real product would use an identity provider (OIDC) with
  asymmetric keys, refresh tokens and revocation.
- **"My bookings" returns at most 100 entries** (no paging yet).
- **The app image is 444 MB** (full JRE). A `jlink` custom runtime or a distroless base would shrink it.
- **No TLS in the Compose setup.** It is local-only. A deployment needs TLS at the edge, which also makes the CSP's
  `ws:` unnecessary (`wss:` only).

## Next steps: scaling to 10,000 shops

The data is naturally split by shop and barber, and every hot query is per barber per day. That shapes the plan:

1. **Measure first:** run a ramping-arrival k6 test to find the real saturation point and which resource gives out
   first (DB CPU, pool, or app CPU).
2. **Stateless app, several instances** behind a load balancer: the app keeps no session state (JWT). Switch the
   STOMP broker to a relay (RabbitMQ) so pushes reach every instance.
3. **Read path:** slot lists are read far more than they are written. Cache them briefly per barber and day, and
   evict on any booking change for that barber. Send reads to read replicas where staleness of a second is fine.
   The hold insert still goes to the primary, where the constraint lives.
4. **Write path:** the advisory lock is per barber, so contention doesn't grow with shop count. If one primary
   isn't enough, partition `bookings` by shop (or shard by shop id). Every booking query already includes the
   barber, so no query needs to cross shards.
5. **Housekeeping:** archive old bookings and expired idempotency rows so the GiST index stays small.
6. **Smaller image:** use `jlink`/distroless for faster scale-out.
