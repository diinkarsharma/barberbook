# BarberBook results

Only measured numbers go in this file. Each entry says how it was measured and on what machine.

## Machine

| | |
|---|---|
| CPU | Apple M4 Pro, 14 cores |
| RAM | 48 GB |
| OS | macOS |
| Containers | Colima VM: 4 CPUs, 8 GB RAM, Docker 29.5.2 |
| Database / cache | PostgreSQL 16.16 (alpine), Redis 7.4 (alpine), via Testcontainers |
| JDK | Amazon Corretto 21.0.11 |
| App | Spring Boot 4.1.3, embedded Tomcat, HikariCP pool of 10 connections |

## 1. Double bookings under concurrency

**Test:** `backend/src/test/java/com/barberbook/concurrency/ConcurrentHoldTest.java`

1,000 different customers send `POST /api/v1/holds` for the same barber and the same start time.
All requests are released at once (a `CountDownLatch` starting gun, one Java 21 virtual thread each) and go
over real HTTP to a real Tomcat, against a real PostgreSQL 16 with the `no_overlap` exclusion constraint.

| Run | 201 Created | 409 SLOT_TAKEN | Other responses | Active bookings in DB | Overlapping pairs in DB | Wall time |
|---|---|---|---|---|---|---|
| 1 | 1 | 999 | 0 | 1 | 0 | 3,070 ms |
| 2 | 1 | 999 | 0 | 1 | 0 | 2,068 ms |
| 3 | 1 | 999 | 0 | 1 | 0 | 2,420 ms |
| 4 | 1 | 999 | 0 | 1 | 0 | 2,413 ms |
| 5 | 1 | 999 | 0 | 1 | 0 | 2,530 ms |

**Result: 0 double bookings in 5,000 concurrent attempts (5 runs x 1,000).**

"Wall time" is how long the whole burst of 1,000 requests took inside the test, on one laptop, including the
test client itself. It is not a latency benchmark; booking latency is measured separately with k6 (section 2).

### What the first run found (before the fix)

The first version of the hold code relied on the exclusion constraint alone. The same test then gave:

- 566 `40P01 deadlock detected` errors. Two transactions inserting clashing rows at the same instant each wait
  for the other's uncommitted index entry inside the exclusion check; Postgres aborts one after
  `deadlock_timeout` (1 s).
- Connection pool exhaustion: `Connection is not available, request timed out after 30000ms (active=10, waiting=186)`.
- Hundreds of HTTP 500s and client timeouts.
- Still **no double booking**: the constraint never let a second row in.

Fix: a per-barber Postgres advisory lock (`pg_advisory_xact_lock`) taken just before the insert, so writers for
the same barber take turns. The constraint stays the guarantee. After the fix: 0 deadlocks, 0 pool timeouts,
0 server errors in all five runs.

### The naive approach, for comparison

**Test:** `backend/src/test/java/com/barberbook/concurrency/CheckThenInsertRaceTest.java`

8 transactions forced into the worst timing with a barrier (all run "is it free?", then all insert):

| Table | Bookings created for one slot |
|---|---|
| Plain table, check-then-insert, no constraint | 8 |
| `bookings` with the `no_overlap` exclusion constraint | 1 (7 refused with `23P01`) |

## 1b. Idempotent retries

**Test:** `backend/src/test/java/com/barberbook/idempotency/IdempotencyTest.java`

| Scenario | Result |
|---|---|
| Same key sent 100 times, one after another | 1 booking; 100 x `201` with identical body and `Location`; 99 marked `Idempotent-Replayed: true` |
| Same key, different body | `422 IDEMPOTENCY_KEY_REUSED`, still 1 booking |
| 50 concurrent requests, same key (released together) | 1 x `201`, 49 x `409 REQUEST_IN_PROGRESS`, 1 booking |

## 2. Booking latency (k6)

**Script:** `load/booking-mix.js`, run with `load/run.sh <n>`; numbers extracted with `python3 load/summarize.py`.

**Setup**
- Target: the app container from `docker compose` (`127.0.0.1:8080`), Postgres 16 and Redis 7.4 containers,
  all inside the Colima VM (4 CPUs, 8 GB). k6 v2.4.0 runs on the same Mac, outside the VM.
- Load data (`load/seed.sql`): 10 shops x 5 barbers (09:00-21:00 daily), 200 customers. Bookings from earlier
  runs are deleted before each run (`load/reset.sql`), so every run starts from an empty calendar.
- Traffic: each iteration does `GET /barbers/{id}/slots` for a random barber and a random day in the next 30 days;
  1 in 5 iterations also `POST /holds` on one of the returned slots and, if granted, `POST /bookings/{id}/confirm`.
  `409` (slot just taken) counts as a correct answer, not a failure.
- Load: 20 s warm-up at 50 iterations/s (excluded), then **120 s at a constant 100 iterations/s** (measured).
  Logins happen in k6's setup phase and are excluded.
- Reported: latency over all measured requests (p50, p95, p99), and req/s = measured requests / 120 s.

**Results** (3 runs; the median is the number to quote). Output of `python3 load/summarize.py`, measured 120 s only:

| Run | p50 ms | p95 ms | p99 ms | req/s | Requests | Failed % | slots p95 ms | hold p95 ms | confirm p95 ms |
|---|---|---|---|---|---|---|---|---|---|
| 1 | 3.14 | 5.90 | 7.39 | 138.8 | 16,657 | 0.00 | 4.16 | 7.30 | 6.32 |
| 2 | 2.49 | 4.80 | 5.97 | 140.4 | 16,849 | 0.00 | 3.28 | 5.97 | 4.68 |
| 3 | 2.15 | 4.02 | 5.05 | 140.1 | 16,808 | 0.00 | 2.69 | 5.13 | 3.70 |
| **Median** | **2.49** | **4.80** | **5.97** | **140.1** | 16,808 | **0.00** | 3.28 | 5.97 | 4.68 |

k6 checks (`slots 200`, `hold 201 or 409`, `confirm 200`): 100% passed in all three runs
(18,022 / 18,268 / 18,208 checks, including warm-up).

**How to read these numbers**
- **req/s is the load we chose, not a maximum.** The arrival rate was fixed at 100 iterations/s (about 1.4 requests
  per iteration), and the system kept up with no errors. Its saturation point was not measured; a ramping-rate test
  would find it.
- **p99 of about 85 ms in k6's "TOTAL" line is not the measured figure.** That line includes the `setup()` phase:
  200 logins, each running BCrypt on purpose. The measured steady-state p99 is 5-7 ms (table above).
- Runs got slightly faster from 1 to 3 (JIT and caches warming further between runs); the median (run 2) is quoted.
- Everything ran on one laptop (k6, the app, Postgres and Redis competing for the same CPU), so this shows the
  design is fast at this load; it is not a production capacity figure.

**Resume line (all measured):** p95 latency 4.8 ms and p99 6.0 ms at a sustained ~140 req/s of mixed slot-lookup
and hold/confirm traffic with 0% errors (median of 3 k6 runs; Spring Boot app, PostgreSQL and Redis in Docker on one
Apple M4 Pro laptop).
