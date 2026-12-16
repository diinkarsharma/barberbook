# BarberBook study notes

Simple explanations of everything we have built, with the real technical words kept in
**bold** so you can use them in an interview. This file grows after every step.

How to use it:
1. Read the story for each part.
2. Cover the answers in Part 4 and say them out loud.
3. If you can explain it to a friend in your own words, you know it.

---

## Part 0: The big picture in one picture

Think of BarberBook as a **restaurant**.

| Restaurant | BarberBook | Real name |
|---|---|---|
| The big order book where every confirmed order is written in pen | Where bookings live forever | **PostgreSQL** (a database) |
| A whiteboard with kitchen timers: "table 4 reserved for 5 minutes" | Short-lived slot holds | **Redis** (an in-memory store) |
| The kitchen manager who sets up the stations and hands the cooks their tools | Runs our Java code and wires it together | **Spring Boot** |
| The shopping list and the recipe for building the kitchen | Lists libraries and how to build | **Maven** + `pom.xml` |
| Food packed in sealed lunchboxes so it is the same everywhere | Postgres and Redis packed to run anywhere | **Docker** |

```
Customer's browser
      │  HTTP request ("show me free slots")
      ▼
Spring Boot app (our Java code)  ── reads/writes ──►  PostgreSQL  (the truth, in pen)
      │
      └── sets timers ──►  Redis  (sticky notes that disappear on their own)
```

---

## Part 1: Step B1, the tools and the two databases

### JDK 21
- **What:** the **Java Development Kit**. It has `javac` (turns your `.java` text into
  **bytecode**) and the **JVM** (the machine that runs bytecode).
- **Kid version:** `javac` is a translator that turns your English story into a language
  the computer reads. The JVM is the reader.
- **21** is an **LTS** (Long-Term Support) version: it gets fixes for years, like a car
  model the company promises to service for a long time.

### Maven
- **What:** Java's **build tool**. It reads `pom.xml`, downloads **dependencies**
  (libraries other people wrote), compiles, runs tests and packages a `.jar`.
- **Kid version:** you give Maven a shopping list and a recipe. It goes to the shop
  (**Maven Central**), buys the ingredients, cooks, tastes (tests) and puts the meal in a box (the jar).

### Docker
- **Image** = a frozen ready-meal packet ("Postgres 16, ready to run").
- **Container** = that meal heated up and on the table (a running copy).
- You can heat many meals from the same packet. Throwing a meal away does not delete the packet.
- **Why we use it:** no installing Postgres or Redis on your Mac. Same versions for everyone.

### Colima
- Docker containers are **Linux** programs. Your Mac runs **macOS**, not Linux.
- Colima starts a small hidden **Linux virtual machine (VM)** and runs the **Docker engine** inside it.
- The `docker` command on your Mac is just a **client**: a TV remote that sends
  button presses to the engine through a **socket** file (`~/.colima/default/docker.sock`).

### Docker Compose
- One file (`docker-compose.yml`) that says "start Postgres AND Redis like this".
- **Kid version:** instead of telling each musician when to play, you hand the band one sheet of music.

### Volume
- Storage that survives when a container is deleted.
- **Kid version:** the container is a hotel room; the volume is your locker in the lobby.
  You can change rooms and your stuff is still in the locker.

### Port publishing and `127.0.0.1`
- A container has its own private network. A **port** is a numbered door (Postgres uses door 5432).
- `127.0.0.1:5432:5432` means: "open door 5432, but **only from inside my own house** (my Mac)".
- Writing only `5432:5432` opens the door to the **whole street** (anyone on the same Wi-Fi).
- `127.0.0.1` is called **loopback** or **localhost**: "this computer, talking to itself".

### Healthcheck
- A small command Docker runs every few seconds: "are you OK?"
- **Started** = the shop's lights are on. **Healthy** = someone actually answers the phone.

### Environment variables, `.env`, `.env.example`, `.gitignore`
- **Environment variable** = a setting given to a program from outside, not written in the code.
- `.env` = your real passwords, kept in a **locked drawer**. Git ignores it.
- `.env.example` = a **blank form** showing which settings exist, with fake values. Safe to share.
- `.gitignore` = a list of things Git must never pick up.
- **Rule:** secrets never go in code, because code gets shared (GitHub, screenshots, interviews).

### Redis TTL and keyspace notifications
- **TTL (Time To Live)** = a key that deletes itself after a time. `SET hold:42 ... EX 300`
  means "forget this after 300 seconds".
- **Kid version:** a sticky note that vanishes by itself after 5 minutes.
- **Keyspace notifications** = Redis shouts "hold:42 just vanished!" on a channel.
  We turned on only the "expired" shouts with the flag `Ex`
  (`E` = **keyevent** channel, `x` = **expired** events).
- **Pub/sub** (publish/subscribe) = a radio station. Redis broadcasts; anyone tuned in hears it.
  **If you are not listening at that moment, you miss it forever.** Nothing is recorded.

### Why we also need a sweeper (preview of B15)
- The vanishing-note shout can be **late** (Redis cleans up expired keys lazily or in a background loop)
  and can be **missed** (our app was restarting).
- So every 30 seconds a **sweeper** walks around and checks the order book (Postgres):
  "any reservation past its time? Mark it expired."
- **Kid version:** the kitchen timer rings, but if you were in the bathroom you missed it,
  so you also look at the clock every 30 seconds.

### Redis persistence turned off
- Redis can save its memory to disk. We turned that off (`--save ""`, `--appendonly no`).
- Holds are only reminders. The real truth is in Postgres. If Redis forgets everything,
  the sweeper fixes the database within 30 seconds.

### Git: `init`, `commit`, `push`
- `git init` = start a diary for this folder (hidden `.git` folder).
- `git commit` = write today's page in the diary. **Only on your laptop.**
- `git push` = post the diary pages online (GitHub). You do this yourself, later.

---

## Part 2: Step B2, the Spring Boot skeleton

### What Spring Boot does
- **Spring** is a framework: a big set of ready-made parts for building backends.
- **Spring Boot** is Spring with **auto-configuration**: it looks at what you added and sets things up.
- **Kid version:** a smart home. You plug in a TV and it sets up the remote by itself.
  You add the Postgres driver and a URL, and Boot builds the **connection pool** for you.

### Beans and dependency injection
- A **bean** = an object that Spring creates and looks after (for example the Redis client).
- **Dependency injection (DI)** = you don't build your own tools; Spring hands them to you.
- **Constructor injection** = you list what you need in the constructor and Spring passes it in.
- **Kid version:** a new cook doesn't forge their own knife. They say "I need a knife"
  and the manager hands one over. Easy to swap a real knife for a toy one in tests.

### `pom.xml`
- The project's **shopping list** (dependencies) + **recipe** (plugins, Java version).

### Starter
- One dependency that brings a **whole kit** of libraries that work together.
- `spring-boot-starter-webmvc` = Spring MVC + **Tomcat** (web server) + **Jackson** (JSON).
- **Kid version:** a LEGO set for one model. You don't buy 300 bricks one by one.

### BOM (Bill of Materials)
- A list of library **versions tested together** by the Spring team.
- That is why most dependencies in our `pom.xml` have **no `<version>`**.
- **Kid version:** buying the phone, charger and cable from the same brand, all known to fit.
- We get it through the **parent POM** `spring-boot-starter-parent` 4.1.3.

### Dependency scopes
| Scope | Kid version | Example |
|---|---|---|
| default (compile) | Needed to build and to run | Spring MVC |
| `runtime` | Not needed to build, only to run | Postgres driver (our code only talks to the JDBC "plug") |
| `test` | Only for practice matches, not the real game | Testcontainers |
| `optional` | A tool you use, but don't hand on to others | configuration processor |

### Maven lifecycle and `mvn verify`
- Maven runs stages in order: **compile → test → package → verify**.
- `./mvnw verify` = "do everything and prove it all works". Our quality bar.
- **Maven Wrapper** (`./mvnw`) = a recipe that brings its own oven. Anyone can build
  without installing Maven; it downloads the exact version (3.10.3).

### Enforcer plugin
- A **bouncer** checking ID: the build stops unless it's Java 21 and Maven 3.9+.
- Needed because Homebrew installed Java 27 too.

### Annotations
- A label on code (`@Something`) that tells Spring what to do with it.
- `@SpringBootApplication` = three labels in one:
  - `@Configuration`: this class can define beans.
  - `@EnableAutoConfiguration`: switch on the smart home.
  - `@ComponentScan`: look in this package and below for our classes.

### `application.yml`
- The **settings panel** of the app.
- `${POSTGRES_PASSWORD:}` = "use this environment variable; if missing, use empty".
- `spring.config.import: optional:file:../.env[.properties]` = "also read the `.env`
  drawer if it exists". Real environment variables still win.

### `@ConfigurationProperties` record (`BarberBookProperties`)
- Turns the `barberbook.*` settings into a **typed Java object**.
- `@Validated` + `@NotNull`, `@Min(1)` = a form checker. If a setting is wrong
  (for example 0 holds allowed), the app **refuses to start** and tells you which one.
- **Fail fast:** better to fail when starting than at 3 a.m. under real traffic.
- A **record** is **immutable** (can't change after creation), which is right for settings.
- `5m`, `30s`, `24h` become `java.time.Duration` automatically.

### JPA and Hibernate
- **JPA** = the rulebook for mapping Java objects to database tables.
- **Hibernate** = the translator that follows that rulebook.
- **Kid version:** you speak Java ("a Booking object"); the database speaks SQL ("a row").
  Hibernate translates both ways.

### Flyway and `ddl-auto: validate`
- **Flyway** = numbered renovation plans for the database (`V1__create_tables.sql`, `V2__...`).
  It keeps a logbook (a history table) of which plans were already done, and runs each once, in order.
- `ddl-auto: validate` = Hibernate is only an **inspector**: it checks the house matches the
  drawings and complains if not. It never changes anything.
- `ddl-auto: update` = letting a robot **remodel your house** by guessing from a sketch.
  No review, no history, and it can't build special things like our no-overlap rule.

### `open-in-view: false`
- With it on, the database session stays open for the whole web request.
- **Kid version:** a library book. With it off, you must finish reading and return the
  book at the desk before you leave (inside the service method). With it on, you carry
  it around the whole building and hold up other readers.
- Off prevents hidden extra queries (the **N+1 problem**) and holds connections for less time.

### Actuator and `/actuator/health`
- **Actuator** adds "check-up" endpoints to the app.
- `/actuator/health` = a **pulse check**: "db: UP, redis: UP".
- We expose **only** health, because other Actuator endpoints can leak secrets.
  Like showing your temperature, not your whole medical file.

### `server.address: 127.0.0.1`
- The app's own door (port 8080) only opens from your own Mac, same idea as the Docker ports.

### Testing words
- **Unit test** = test one small part alone (like testing only the oven).
- **Integration test** = test parts working together (oven + fridge + cook).
- **JUnit** = the tool that runs tests (`@Test`). Boot 4 ships JUnit 6; same `@Test` as JUnit 5.
- **AssertJ** = readable checks: `assertThat(x).isEqualTo(5)`.
- **MockMvc / MockMvcTester** = sending a pretend web request straight to the cook, without
  using the front door (no real network). Fast.
- `@SpringBootTest` = start the whole app inside the test.

### Testcontainers
- Starts a **real, throwaway** Postgres and Redis in Docker for each test run, then deletes them.
- **Kid version:** practising in a real kitchen that is rebuilt fresh for every practice and
  bulldozed afterwards, instead of a **toy kitchen**.
- **H2** (an in-memory database) is the toy kitchen: it doesn't have `tstzrange`, GiST or
  exclusion constraints, the exact things we need to prove.
- `@ServiceConnection` = "connect the app to this test container" (random port, user, password).
- **Ryuk** = the cleaner who removes leftover containers even if your test crashes.
- **Context caching** = Spring keeps the started test app and containers and reuses them
  for other tests, so they start only once.

### The two errors we hit in B2 (and why)
1. **"Could not find a valid Docker environment."** Testcontainers looked for Docker's
   **socket** (the TV-remote cable) at the usual place, `/var/run/docker.sock`. Colima keeps it
   at `~/.colima/default/docker.sock`. Fix: `~/.testcontainers.properties` says where it is.
2. **Ryuk failed to mount the socket.** Ryuk runs inside the Linux VM. Testcontainers gave it
   the **Mac** address of the socket, which doesn't exist inside the VM (two houses, two
   addresses). Fix: `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`, the address
   inside the VM.

---

## Part 2b: Step B3, the database schema and the no-double-booking rule

### Flyway migration `V1__initial_schema.sql`
- The **first numbered building plan** for the database. It creates all 11 tables.
- Name rule: `V` + number + two underscores + description. Flyway runs `V1`, then `V2`, ... once each,
  and writes them in its logbook table `flyway_schema_history`.
- **Never edit a migration that already ran.** Flyway stores a **checksum** (a fingerprint) of each file;
  if the file changes later, the app refuses to start. To change the schema, add `V2__...`.

### `timestamptz`
- "Timestamp with time zone". Postgres stores the **exact moment** in UTC.
- **Kid version:** one moment in history. 10:00 in Mumbai and 04:30 in London are the **same moment**;
  Postgres writes it down once, as 04:30 UTC, and shows it in any time zone you ask for.
- In the demo, `10:00+05:30` came back as `04:30:00+00`. Same moment, written in UTC.

### Ranges and `tstzrange`
- A **range** is "from here to there" as **one value**.
- `tstzrange` = a range of `timestamptz` moments: `[10:00, 10:30)`.
- **Bounds:** `[` = includes the start, `)` = excludes the end. **Half-open** interval.
- **Kid version:** a 10:00-10:30 haircut owns the chair from 10:00 up to, but not including, 10:30.
  So the next haircut can start at exactly 10:30. They **touch** but don't **overlap**.

### Generated column
- A column Postgres **calculates by itself** from other columns.
- `slot TSTZRANGE GENERATED ALWAYS AS (tstzrange(start_at, end_at, '[)')) STORED`
- **Kid version:** you write the start and end time on the form; the clerk staples a ready-made
  "time ribbon" to it. You can't write on the ribbon yourself.
- **Why:** Java (Hibernate) has no built-in support for range types. Java writes two simple
  `Instant` columns; Postgres builds the range. No extra library needed.

### The `&&` operator
- Means **"do these two ranges overlap?"**. Answer: true or false.
- `[10:00,10:30) && [10:15,10:45)` = **true** (they share 10:15-10:30).
- `[10:00,10:30) && [10:30,11:00)` = **false** (they only touch).

### Constraints (database rules)
| Kind | Rule | Kid version |
|---|---|---|
| `NOT NULL` | Must have a value | The form field can't be blank |
| `CHECK` | Value must pass a test (`start_at < end_at`) | "Age must be a number above 0" |
| `UNIQUE` | No two rows with the same value | Two kids can't have the same roll number |
| `PRIMARY KEY` | Unique id of each row | Your roll number |
| `REFERENCES` (**foreign key**) | Must point to a row that exists | You can't book a barber who doesn't exist |
| `EXCLUDE` (**exclusion constraint**) | No two rows may "clash" by your own definition | No two kids can sit on the same chair at the same time |

### Exclusion constraint (the star of the project)
```sql
ALTER TABLE bookings ADD CONSTRAINT no_overlap
  EXCLUDE USING gist (barber_id WITH =, slot WITH &&)
  WHERE (status IN ('HELD', 'CONFIRMED'));
```
Read it like a sentence:
> "Refuse any new or changed row if **another row** has the **same barber** (`barber_id WITH =`)
> **and** an **overlapping time** (`slot WITH &&`), counting only **HELD or CONFIRMED** rows."

- `UNIQUE` can only say "no two rows **equal**". Overlap isn't equality: 10:15-10:45 isn't equal to
  10:00-10:30, but they clash. An exclusion constraint is UNIQUE's big brother:
  **you choose the clash test per column.**
- `WHERE (...)` makes it a **partial** constraint: cancelled and expired bookings are ignored,
  so they free the time again.
- It works on **UPDATE too**: turning an old cancelled booking back to CONFIRMED is refused if
  someone else has that time now.
- **Kid version:** a librarian who checks **every** new booking card against the drawer of active cards
  and refuses any card that clashes. It doesn't matter how many people rush to the desk at once.

### GiST index and `btree_gist`
- An **index** is the **index at the back of a textbook**: it lets the database find rows without reading every page.
- A normal (**B-tree**) index is great for "equal / bigger / smaller", like a dictionary in A-Z order.
  It can't answer "which time ranges overlap 10:15-10:45?".
- **GiST** (Generalized Search Tree) is an index that groups things by **"rough area"**, like
  boxes labelled "morning", "afternoon". To find overlaps, it only opens boxes that could overlap.
- The exclusion constraint **needs** an index to check clashes fast. GiST understands `&&`.
- **`btree_gist`** is an add-on (**extension**) that teaches GiST plain equality (`=`) for numbers
  like `barber_id`, so one index can do both "same barber" and "overlapping time".

### Why the database rule beats Java checks (preview of B11)
- Java check: "is the slot free? yes -> insert". Two customers can both hear "yes" at the same moment,
  then both insert. That's a **race condition**.
- The exclusion constraint is checked **inside the database, at insert time**, with locking,
  so the second insert is refused even if both arrived in the same millisecond.
- **Kid version:** two kids both look, see the swing is empty, and both run to it. Only a grown-up
  holding the swing (the database) can make sure only one gets on.

### Other design choices in V1
- **Status as `TEXT` + `CHECK`** instead of a Postgres `ENUM` type: easy to add values later and maps
  directly to a Java enum with `@Enumerated(EnumType.STRING)`.
- **`BIGINT GENERATED ALWAYS AS IDENTITY`**: the database hands out ids 1, 2, 3, ...
  (modern version of `SERIAL`). Ids are **not** reused after a rollback; gaps are normal.
- **Email unique on `lower(email)`**: `Ravi@x.com` and `ravi@x.com` can't be two accounts.
- **`day_of_week` 1-7, Monday = 1**: same numbering as Java's `DayOfWeek`, so no translation bugs.
- **`NULLS NOT DISTINCT`** on the waitlist unique index: normally two `NULL`s count as different;
  here two "any barber" (`NULL`) entries for the same thing count as duplicates.
- **Partial indexes** (`... WHERE status = 'HELD'`): a small index containing only the rows a query needs.
  The sweeper's index has only HELD rows, so it stays tiny.
- **`idempotency_keys` primary key `(user_id, key)`**: keys are per user, so one user can't collide with
  or replay another's key. `response_status IS NULL` means "first request still running".

### Small additions to the spec (on purpose)
| Addition | Why |
|---|---|
| `start_at`, `end_at` on bookings and time off | Java maps them easily; `slot`/`period` are generated from them |
| `waitlist_entries.wait_date` (spec said `date`) | `date` is a type name in SQL and query languages; a clearer name avoids quoting bugs |
| `waitlist_entries.offered_booking_id` | To know which waitlist entry an expiring offer belongs to, so we can move to the next one |
| `walkin_queue.barber_id`, `started_at` | Needed for "when will the earliest barber be free?" |
| `UNIQUE (shop_id, position)` | Database safety net so two walk-ins never get the same ticket number |

### Testing the rule: `BookingOverlapConstraintTest`
- Uses plain SQL through `JdbcTemplate`, **no business logic**, to prove the database alone protects us.
- `@Transactional` on a test class = each test runs inside a transaction that is **rolled back** at the end,
  so tests don't see each other's data. Like playing with sand and smoothing it after every game.
- Postgres error codes (**SQLState**): `23P01` = exclusion violation, `23514` = check violation.
  We check the exact code so the test fails if the database refuses for a **different** reason.
- `@IntegrationTest` is our own **meta-annotation** (one label that stands for three).
  Every test class uses the exact same setup, so Spring reuses **one** app and **one** set of containers.

---

## Part 2c: Step B4, Java classes that match the tables (entities)

### Entity
- A Java class that **mirrors one table**. One object = one row.
- `@Entity` = "Hibernate, this class is a table". `@Table(name = "bookings")` = which table.
- `@Id` = the primary key. `@GeneratedValue(strategy = IDENTITY)` = "the database picks the id".
- `@Column(name = "start_at", nullable = false, updatable = false)` = which column, can't be empty,
  never changed after insert.
- **Kid version:** the table is a form printed on paper; the entity is the same form as a Java object.
  Hibernate copies the boxes back and forth.

### Why a `protected` empty constructor
- Hibernate makes an **empty** object first, then fills the fields from the row. It needs a constructor
  with no arguments. `protected` hides it from our own code so we can't create a half-filled booking.
- Our code uses **factory methods** instead: `Booking.hold(...)`, `UserAccount.create(...)`.
  They check the rules (start before end) so a broken object can never exist.

### No public setters; "intention" methods instead
- No `setStatus(...)`. Instead `confirm(now)`, `cancel()`, `expire()`.
- Each method checks the move is allowed (HELD -> CONFIRMED only if not expired).
- **Kid version:** a traffic light can't jump from green to red to green any way it likes;
  it only follows its allowed steps.
- This is a **state machine**. All the rules live in one class, so they can't be forgotten elsewhere.

### `@Enumerated(EnumType.STRING)`
- Saves the enum's **name** (`"HELD"`), not its position number.
- With numbers, adding a new value in the middle of the enum would silently change the meaning of old rows.

### Converters (`AttributeConverter`)
- A tiny translator between a Java type and a column type.
- `DayOfWeekConverter`: Java's `MONDAY` <-> `1` in the database. Without it, JPA would store the enum's
  position, where Monday = **0**: every day off by one. A classic bug.
- `ZoneIdConverter`: `ZoneId.of("Asia/Kolkata")` <-> the text `"Asia/Kolkata"`.

### `@MappedSuperclass`
- Shifts and breaks have the same columns. `WeeklyTimeBlock` holds them once; `BarberShift` and
  `BarberBreak` extend it. It is **not** a table itself; each child has its own table.
- **Kid version:** one stencil used to paint two different signs.

### IDs instead of object links
- `Booking` stores `barberId` (a number), not a `Barber` object.
- **Why:** simpler, no hidden extra queries (**lazy loading**), no **N+1** problem, and with
  `open-in-view` off we'd crash if we followed a link outside a transaction.
- **Trade-off:** no `booking.getBarber().getName()`; we fetch the barber ourselves when we need it.

### Repository (Spring Data JPA)
- An **interface** you write; Spring writes the class for you at startup.
- `extends JpaRepository<Booking, Long>` gives `save`, `findById`, `findAll`, `delete` for free.
- **Derived queries:** Spring reads the method **name** and builds the query.
  `findByShopIdAndActiveTrueOrderByDisplayNameAsc` = "WHERE shop_id = ? AND active = true ORDER BY display_name".
- **Native query** (`@Query(nativeQuery = true)`): raw SQL, used when JPA's language (**JPQL**) doesn't
  know a Postgres feature, here the range type and `&&`. It also lets Postgres use the GiST index.
- **Kid version:** you write a wish on a card ("find active barbers of shop 1, sorted by name")
  and Spring turns it into SQL.

### Persistence context, flush and clear
- **Persistence context** = Hibernate's short-term memory (a **first-level cache**) of objects loaded
  in this transaction. Change an object and Hibernate notices (**dirty checking**) and writes an UPDATE
  at the end. No `save()` call needed for loaded objects.
- `flush()` = "send pending SQL to the database now".
- `clear()` = "forget everything in memory".
- Tests use **flush + clear** so the next read really comes from Postgres, not from memory.

### `@Version` and optimistic locking
- The problem: **lost update**. The customer and the sweeper both read the booking (version 0).
  The customer confirms and saves. The sweeper, still holding its old copy, marks it EXPIRED and saves,
  silently wiping out the confirmation.
- The fix: a `version` number on every row. Hibernate writes
  `UPDATE bookings SET status=?, version=1 WHERE id=? AND version=0`.
  If someone else already changed it (now version 1), the update can't match, and Hibernate throws
  `ObjectOptimisticLockingFailureException` instead of overwriting.
- **"Optimistic"** = assume clashes are rare; don't lock while reading; just check at save time.
- **"Pessimistic"** (`SELECT ... FOR UPDATE`) = lock the row while you work so others wait. Used later for
  walk-in ticket numbers.
- **Kid version:** a shared Google Doc that says "someone edited this since you opened it, reload
  before saving" instead of letting you overwrite their work.

### Unit test vs integration test (both in B4)
- `BookingTest`: **unit test**. No Spring, no database. Checks the state machine in milliseconds.
- `EntityMappingTest`, `OptimisticLockingTest`: **integration tests** against real Postgres.
- `TransactionTemplate`: runs a piece of code in its **own real transaction**. Used to simulate
  two separate requests.
- `DatabaseCleaner`: tests that commit real data empty the tables afterwards.

### The app's own check: `ddl-auto: validate`
- When the test app started, Hibernate compared every entity to the real tables. If a column
  name or type were wrong, the app would refuse to start. So "all tests pass" also proves the mapping matches.

---

## Part 2d: Step B5, one error format and request validation

### Why one error format
- Without it, every kind of failure looks different: Spring's own HTML page, a stack trace, random JSON.
  The frontend would need a different `if` for each.
- **Kid version:** every hospital in the country uses the **same patient form**. Any doctor can read any form.

### ProblemDetail (RFC 9457)
- An **official internet standard** for error responses. Content type `application/problem+json`.
- Fields:
  | Field | Meaning | Example |
  |---|---|---|
  | `type` | A link describing the error kind (`about:blank` = "just use the status") | `about:blank` |
  | `title` | Short name of the HTTP status | `Conflict` |
  | `status` | HTTP status number | `409` |
  | `detail` | Human-readable sentence, safe to show | `That time slot is no longer available.` |
  | `instance` | Which URL failed | `/api/v1/holds` |
  | `code` (ours) | **Stable machine code** the frontend switches on | `SLOT_TAKEN` |
  | `errors` (ours) | List of bad fields for validation errors | `[{"field":"email","message":"must be a well-formed email address"}]` |
- **Why `code` too?** `detail` text may change ("slot" -> "time"); code `SLOT_TAKEN` never changes.
  Programs read the code; people read the detail.

### HTTP status codes we use
| Code | Name | When |
|---|---|---|
| 400 | Bad Request | The request itself is wrong (bad JSON, failed validation) |
| 401 | Unauthorized | Not logged in (B6) |
| 403 | Forbidden | Logged in but not allowed (B6) |
| 404 | Not Found | The thing doesn't exist |
| 405 | Method Not Allowed | Wrong verb, like DELETE on a read-only URL |
| 409 | Conflict | Clashes with current state: slot taken, wrong booking status, concurrent edit |
| 422 | Unprocessable Content | Same idempotency key, different body (B13) |
| 500 | Internal Server Error | Our bug. Never reveals internals |
- **Kid version:** 4xx = "you did something wrong", 5xx = "we did something wrong".

### `@RestControllerAdvice` and `@ExceptionHandler`
- `@RestControllerAdvice` = a class that watches **every controller**. When any controller throws,
  Spring looks here for a matching `@ExceptionHandler` method.
- **Most specific wins:** `NotFoundException` goes to the `ApiException` handler, not the `Exception` one.
- **Kid version:** one complaints desk for the whole mall. Each shop doesn't need its own.
- `ResponseEntityExceptionHandler` = Spring's ready-made base class that already turns Spring's own
  errors (404, 405, bad JSON) into ProblemDetail. We extend it and add our `code` to each.

### Our exception types
- `ApiException`: an **expected** error with status + code + safe message.
- `NotFoundException`: `new NotFoundException("Booking", 42)` -> 404 "Booking 42 not found".
- Mapped from elsewhere:
  - `InvalidBookingStateException` (from B4) -> 409 `BOOKING_STATE_CONFLICT`
  - `ObjectOptimisticLockingFailureException` (`@Version`) -> 409 `CONCURRENT_UPDATE`
  - `DataIntegrityViolationException` with SQLState `23P01` (the `no_overlap` rule) -> 409 `SLOT_TAKEN`
  - any other database rule -> 409 `DATA_CONFLICT`, **without** the constraint name
  - anything unexpected -> 500 `INTERNAL_ERROR` with a generic sentence; full details go to **our log** only

### Never leak internals
- Stack traces, class names, constraint names and SQL tell an attacker how the system is built.
- The test throws `"secret internal detail: password=hunter2"` and checks none of it reaches the client.
- **Kid version:** the waiter says "sorry, that dish isn't available", not "the chef dropped it because
  the fridge on shelf 3 is broken".

### Validation with `@Valid`
- **DTO** (Data Transfer Object) = a small class describing a request or response body. We use **records**.
- Annotations on fields describe rules:
  | Annotation | Rule |
  |---|---|
  | `@NotNull` | must be present |
  | `@NotBlank` | text must have at least one non-space character |
  | `@Email` | must look like an email |
  | `@Min(1)`, `@Max(480)` | number range |
  | `@Size(max = 100)` | text length |
  | `@Future` | time must be in the future |
- `@Valid @RequestBody` on a controller parameter = "check the rules **before** my method runs".
  If any fail, the method never runs and the client gets 400 `VALIDATION_FAILED` with **every** bad field.
- The library doing the checking is **Hibernate Validator** (the **Bean Validation** standard), brought by
  `spring-boot-starter-validation`.
- **Kid version:** the security guard at the door checks your ticket before you reach the seats.
- Rules on query parameters (`@RequestParam @Min(1) int count`) give the same format.

### Validation in layers (defence in depth)
1. **`@Valid` on the request**: catches obvious mistakes early with friendly messages.
2. **Factory methods in entities** (B4): an invalid object can't be created in Java.
3. **Database constraints** (B3): the final guarantee, even if Java has a bug.

### Web slice test (`@WebMvcTest`)
- Starts **only the web layer** (controllers, JSON, error handler). No database, no Redis.
  12 tests run in about 0.2 seconds.
- The test-only controller is **nested inside the test class**. Spring Boot's test filter skips nested test
  classes during normal scanning, so it can't leak into other tests; this test adds it with `@Import`.

### The bug we hit in B5 (and why)
- 404 and 405 responses had no `code`. Our code added `code` **before** calling Spring's base method,
  but for those errors Spring creates the body **inside** that base method. There was no body yet to add to.
- Fix: call the base method first, then add `code` to the body it built.

---

## Part 2e: Step B6, register, login, JWT and roles

### Authentication vs authorization
- **Authentication** = "**who are you?**" (prove it with a password or a token). Fails with **401**.
- **Authorization** = "**what are you allowed to do?**" (customers book, barbers edit shifts). Fails with **403**.
- **Kid version:** authentication is showing your school ID at the gate. Authorization is the rule that
  only teachers may enter the staff room, even though students are inside the school too.

### Storing passwords: hashing with BCrypt
- We **never** store the password. We store a **hash**: a one-way scramble.
  `correct-horse-battery` -> `{bcrypt}$2a$10$Xy...`. You can't turn the hash back into the password.
- At login we hash what the user typed and compare.
- **Salt** = a random value mixed into every hash, stored inside it. Two users with the same password get
  **different** hashes, so attackers can't use pre-computed tables (**rainbow tables**).
- **Slow on purpose:** BCrypt's **cost factor** (`$10$` = 2^10 rounds) makes each guess take a noticeable
  fraction of a second. Fine for one login; painful for an attacker trying billions of guesses.
- `{bcrypt}` prefix = which algorithm made it. Lets us switch to a stronger one later without breaking old passwords.
- **BCrypt only reads the first 72 bytes** of a password, so we cap passwords at 64 characters.
- **Kid version:** a meat grinder. You can turn a steak into mince, never mince back into a steak.
  To check, grind the new steak and compare the mince.

### Not leaking who has an account
- Wrong password and unknown email give the **same** answer: "Email or password is incorrect."
- Unknown emails still run one BCrypt check against a dummy hash, so both answers take the **same time**.
  Otherwise an attacker could time responses to learn which emails exist (**timing attack**, **user enumeration**).

### JWT (JSON Web Token)
- A token is a **signed note** the server gives you after login. You send it with every request:
  `Authorization: Bearer eyJ...`.
- Three parts separated by dots: **header . payload . signature**.
  | Part | Contains | Our example |
  |---|---|---|
  | Header | Which signing algorithm | `{"alg":"HS256"}` |
  | Payload (**claims**) | Facts about the user | `{"iss":"barberbook","sub":"7","roles":["CUSTOMER"],"exp":...}` |
  | Signature | Proof the first two parts weren't changed | 32 bytes from HMAC-SHA256 |
- Header and payload are only **Base64url-encoded**, not encrypted. **Anyone can read them.** Never put
  secrets in a token.
- **Claims we use:** `iss` (issuer: who made it), `sub` (subject: user id), `iat` (issued at),
  `exp` (expires at), `roles`, `name`.
- **Kid version:** a concert wristband with a special stamp. Anyone can read what's printed on the band,
  but only the venue's stamp machine makes a stamp that the guards accept. Change the printed text,
  and the stamp no longer matches.

### Signing with HS256
- **HMAC-SHA256**: the server mixes the header + payload with a **secret key** to make the signature.
  To check a token, it recomputes the signature with the same key and compares.
- Change one letter in the payload (`CUSTOMER` -> `OWNER`) and the signature no longer matches -> **401**.
- **Symmetric**: one key both signs and checks. Fine because only this one service makes and checks tokens.
  (With many services, you'd use **RS256**: a private key signs, a public key checks.)
- The key is **32 random bytes** from the `JWT_SECRET` env var. The app **refuses to start** without one.

### What Spring Security checks on every request (our `JwtDecoder`)
1. Signature is valid with our key.
2. Algorithm is exactly HS256 (rejects the `alg: none` trick: an "unsigned" token).
3. `exp` is in the future (with 60 seconds of allowed clock difference).
4. `iss` is `barberbook`.
Then our converter turns `roles: ["BARBER"]` into Spring's authority `ROLE_BARBER`.

### Stateless
- The server keeps **no session**. Each request carries its own proof (the token).
- Good: any app instance can check any token, so scaling out is easy.
- Trade-off: you **can't easily cancel** a token before it expires. That's why tokens last only **1 hour**.
  (Bigger systems add short access tokens + **refresh tokens**, or a deny-list.)

### The Spring Security filter chain
- **Filters** run **before** the controller, like checkpoints in a line.
- `SecurityConfig` says:
  - public: `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /actuator/health`
  - **everything else requires a valid token** (default deny: a new endpoint is protected automatically)
- **CSRF** protection is off because we use **no cookies**. CSRF tricks a browser into sending cookies
  automatically; a malicious site can't make the browser add our `Authorization` header.
- Errors in the filters never reach the controller advice, so we have two small classes
  (`ProblemAuthenticationEntryPoint` for 401, `ProblemAccessDeniedHandler` for 403) that write the
  **same JSON shape** as B5.

### Roles and `@PreAuthorize`
- `@EnableMethodSecurity` turns on annotations like
  `@PreAuthorize("hasAnyRole('BARBER', 'OWNER')")` on a method: checked **before** the method runs.
- **Kid version:** a sign on the staff room door: "teachers only".
- Roles are the **first** gate. The **second** gate (B8) is ownership: a barber may edit **their own**
  shifts, not another barber's. Checking only the role would let any barber edit everyone's schedule.

### Never trust identity from the request body
- The user id always comes from the **verified token** (`CurrentUser.from(jwt)`), never from a field the
  caller sends. Register has **no role field**: anyone could otherwise make themselves an OWNER.
- The test sends `"role": "OWNER"` on purpose and checks the account is still a CUSTOMER.

### Keeping secrets out of logs
- Java records print all fields in `toString()`. Our request records override it to print `password=***`,
  and the token record prints `value=***`. A token in a log file is as good as a password.

### Honest limitation (goes in the README)
- We built login and token issuing ourselves because the spec asks for it, using Spring Security's
  maintained JWT code, not hand-written crypto. A production system would usually hand login to an
  **identity provider** (OIDC: Cognito, Auth0, Keycloak) and the API would only **check** its tokens.
  With our setup that change is small: the API side (`oauth2ResourceServer().jwt()`) stays the same.

### What we saw in the live demo
- The token payload, decoded: `{"iss":"barberbook","name":"Demo","sub":"7","exp":...,"roles":["CUSTOMER"]}`.
- Payload changed to `OWNER` with the original signature: **401**.
- **Surprise:** changing only the **last** character of the signature sometimes still worked (200).
  Why: the signature is 32 bytes = 256 bits; Base64url writes 6 bits per character, so 43 characters
  hold 258 bits. The last character's lowest 2 bits are **padding** and are thrown away. Changing it
  from `A` to `B` changed only padding, so the **decoded signature was identical**. Changing any
  character that carries real bits (first character, or `s` -> `A`) gave 401. Not a security hole:
  the bytes being checked never changed.

### Two errors we hit in B6 (and why)
1. **Compile error** `UnsupportedEncodingException`: an older Java method declares a *checked* exception
   that must be caught or declared. Fix: read the bytes and build the String ourselves.
2. **`No qualifying bean of type BarberBookProperties`** in `RoleAccessTest`: a web slice test
   (`@WebMvcTest`) skips `@ConfigurationPropertiesScan`, so our settings record was never created. Fix:
   `@EnableConfigurationProperties(BarberBookProperties.class)` on that test.

---

## Part 2f: Step B7, browsing shops and demo data

### The layers of a request (now complete for the first time)
```
HTTP GET /api/v1/shops/3/barbers
   │
   ▼  Security filters: valid token? (B6)
ShopController        ← web layer: URL -> Java method, Java -> JSON
   │
   ▼
ShopQueryService      ← business layer: rules ("unknown shop = 404"), transaction
   │
   ▼
BarberRepository      ← data layer: SQL
   │
   ▼
PostgreSQL
```
- **Kid version:** a restaurant. The **waiter** (controller) takes your order and brings food; the **chef**
  (service) decides how to cook it; the **storeroom** (repository) fetches ingredients. The waiter never
  cooks, and the chef never talks to customers.
- **Why layers:** each part has one job, is easy to test, and can change without breaking the others.

### Controller annotations
| Annotation | Meaning |
|---|---|
| `@RestController` | This class answers HTTP requests; return values become JSON |
| `@RequestMapping("/api/v1/shops")` | Common URL start for all methods in the class |
| `@GetMapping("/{shopId}")` | This method answers `GET /api/v1/shops/{shopId}` |
| `@PathVariable long shopId` | Take `{shopId}` from the URL and convert it to a number |
- `/api/v1/shops/abc` gives **400**: "abc" can't become a number. Spring checks this before our code runs.
- **`/v1`** = **API versioning**: if we ever change responses in a breaking way, we add `/v2` and old
  apps keep working on `/v1`.

### DTOs (`ShopView`, `BarberView`, `ServiceView`) instead of returning entities
- The API returns small **records**, never the entity objects themselves.
- **Why:** entities have internal fields (`UserAccount.passwordHash`, `Barber.userId`). Returning entities
  would leak them, and every database change would change the API. The view is a **contract**.
- **Kid version:** the menu shows "Paneer Tikka, Rs 250", not the supplier's name and the fridge temperature.

### `@Transactional(readOnly = true)`
- The whole service class runs its methods in **read-only transactions**.
- Hibernate skips **dirty checking** (no need to look for changes), and Postgres is told no writes are expected.
- Small speed-up and a safety net: an accidental write in a read method fails.

### 404 vs empty list
- `GET /shops/999/barbers` -> **404** "Shop 999 not found", not `[]`.
- An empty list would mean "this shop has no barbers", which is a lie when the shop doesn't exist.

### Seed data (`DevDataSeeder`)
- Creates demo data: 2 shops, 3 barbers with shifts and breaks, 6 services, 7 accounts.
- **Profiles:** `@Profile("dev")` means the class exists **only** when the `dev` profile is active.
  Start with `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`. Production never runs it.
  `application-dev.yml` holds settings that apply only in that profile.
- **Idempotent:** if any shop exists, it does nothing. Restarting never creates duplicates.
  (Same word as the idempotency keys coming in B13: "doing it twice has the same effect as once".)
- **`ApplicationRunner`** = code Spring runs once, right after the app has started.
- **No password in code:** all demo accounts use `DEMO_PASSWORD` from `.env`. Without it, the seeder
  refuses to run.
- `@Value("${barberbook.seed.password:}")` reads one setting directly. We used it instead of a
  `@ConfigurationProperties` record because this setting exists only in the dev profile; a record would
  be validated (and fail) in every profile.

### Demo accounts (password = `DEMO_PASSWORD` in `.env`)
| Email | Role | Notes |
|---|---|---|
| `meera@barberbook.local` | OWNER | Owns Fade Factory |
| `kiran@barberbook.local` | OWNER | Owns Kings Cuts |
| `arjun@barberbook.local` | BARBER | Fade Factory, Mon-Sat 10:00-19:00, break 13:30-14:15 |
| `bala@barberbook.local` | BARBER | Fade Factory, Tue-Sun 11:00-20:00, break 15:00-15:30 |
| `chetan@barberbook.local` | BARBER | Kings Cuts, every day 09:00-17:00, break 12:00-12:30 |
| `ravi@barberbook.local` | CUSTOMER | |
| `priya@barberbook.local` | CUSTOMER | |
- Arjun's break of 13:30-14:15 is deliberately not on a 15-minute boundary, to test the slot engine in B9.

### The test bug we hit in B7: tests polluting each other
- **What happened:** `BookingOverlapConstraintTest` failed with "duplicate key" on `owner@test.local`.
  It passed on its own.
- **Root cause:** `ShopApiTest` commits real rows and cleaned the database only **before** each test.
  When it ran just before the overlap test, its last test's rows were still there, and the overlap test
  (which rolls back and never cleans) tried to insert the same email.
- **Fix and rule:** every test class that commits real data cleans **before AND after** each test.
  Test order is not guaranteed; a test must never depend on, or break, another test.
- **Kid version:** wipe the whiteboard when you leave the classroom, not only when you arrive.

---

## Part 2g: Step B8, schedule editor and the ownership gate

### Two gates
| Gate | Question | Where | Fails with |
|---|---|---|---|
| 1. Role | "Are you a barber or an owner?" | `@PreAuthorize("hasAnyRole('BARBER','OWNER')")` on `ScheduleController` | 403 |
| 2. Ownership | "Is **this** barber's schedule yours?" | `BarberAccessPolicy.requireCanManage(...)` | 403 (or 404 if the barber doesn't exist) |
- **Kid version:** gate 1 is "staff only" on the corridor. Gate 2 is your **own locker key**: being staff
  doesn't let you open someone else's locker.
- With gate 1 only, **any** barber could edit **every** barber's shifts. That bug has a name:
  **IDOR** (Insecure Direct Object Reference) or **broken object-level authorization**, #1 on the
  OWASP API Security Top 10.

### The ownership rules
- **BARBER**: only their own barber record (`barbers.user_id` = caller id).
- **OWNER**: any barber in a shop they own (`shops.owner_id` = caller id).
- **CUSTOMER**: never.
- **Where each side of the comparison comes from:**
  - caller id -> the **verified token** (the caller can't forge it)
  - owner -> **looked up in the database** from the barber id (the caller can't change it)
- Never compare two values that both came from the request: an attacker sets both.

### The child-id trick (and why 404)
- Arjun calls `PUT /barbers/{arjun}/shifts/{balasShiftId}`. Gate 2 passes (the URL says Arjun), but the
  shift belongs to Bala. So the service also checks `shift.barberId == barberId from the URL`.
- It answers **404**, not 403: we don't confirm to Arjun that shift id X exists for someone else.

### REST verbs and status codes for CRUD
| Action | Verb + URL | Success |
|---|---|---|
| List | `GET /barbers/3/shifts` | 200 + list |
| Create | `POST /barbers/3/shifts` | **201 Created** + `Location: /barbers/3/shifts/20` + body |
| Replace | `PUT /barbers/3/shifts/20` | 200 + updated body |
| Delete | `DELETE /barbers/3/shifts/20` | **204 No Content** (no body) |
- **CRUD** = Create, Read, Update, Delete.
- `Location` header = "here's the address of the thing I just made".
- **PUT** sends the whole object (all fields). **PATCH** would send only changed fields; we don't need it.
- Deleting again gives 404: it's gone.

### Cross-field validation: `@AssertTrue`
- `@NotNull` checks one field. "start before end" needs **two** fields, so the record has a method
  `isTimeRangeValid()` with `@AssertTrue`. If it returns false, validation fails with field `timeRangeValid`.
- It returns `true` when a field is null, so you get **one** clear error ("must not be null") instead of two.

### Overlap check for shifts and breaks
- Same formula as the database `&&`, written in Java: **`a.start < b.end && b.start < a.end`**.
- 09:00-13:00 and 13:00-18:00: `13:00 < 13:00` is false, so **no overlap** (touching is fine).
- When updating, the shift is ignored when comparing against itself.
- **Honest trade-off:** this is an app-level "check then save", so two simultaneous edits could race.
  We accept that here (only the barber and owner edit one schedule, and overlapping shifts would just
  merge in the slot engine). Bookings are different: real money and real customers, so they got the
  database exclusion constraint.

### `@NoRepositoryBean` and generics
- Shifts and breaks have identical queries, so `WeeklyTimeBlockRepository<T>` holds them once.
- `@NoRepositoryBean` tells Spring: "don't build a repository for this generic parent, only for its children".
- `ScheduleService` uses one generic `add/update/delete` for both. Less code, same rules in both places.

### Dirty checking in an update
- `updateShift` loads the shift, calls `block.change(...)`, and returns. No `save()`.
- The entity is **managed** inside the transaction; at commit Hibernate sees the changed fields and writes
  the UPDATE itself.

### JSON formats for time
| Java type | JSON example | Meaning |
|---|---|---|
| `DayOfWeek` | `"MONDAY"` | Enum name |
| `LocalTime` | `"09:00"` in, `"09:00:00"` out | Wall-clock time, no date, no zone |
| `Instant` | `"2030-01-20T04:30:00Z"` | Exact moment; `Z` = UTC |
- Shifts use `LocalTime` because "9 a.m. every Monday" is shop-local wall-clock time.
  Time off uses `Instant` because a holiday is a real span of time.

### Live demo results
| Who | Action | Result |
|---|---|---|
| Arjun | read own shifts | 200 |
| Arjun | read Bala's shifts | **403** |
| Ravi (customer) | read Arjun's shifts | **403** |
| Meera (owner, same shop) | read Bala's shifts | 200 |
| Kiran (owner, other shop) | read Bala's shifts | **403** |
| Arjun | add Sunday 10-14 | **201**, `Location: /api/v1/barbers/3/shifts/20` |
| Arjun | add overlapping Sunday 12-16 | **409** `SCHEDULE_OVERLAP` |

---

## Part 2h: Step B9, the slot engine

### The problem
Arjun works 10:00-19:00, lunches 13:30-14:15, and has bookings. A customer wants a 45-minute
"Haircut + Beard". Which start times can we offer?

### The method: colour in a timeline
```
Shift      |==================================================|  10:00-19:00
Busy       |XXX|   |XXXXXX|        |XXXX|              |XXXXXX|  bookings + lunch (merged)
Free           |   |      |========|    |==============|
               10:30-11:00 12:00-13:30   14:15-17:30
               (30 min:    (fits 4      (fits 13 starts of 45 min)
                too short)  starts)
```
1. **Shifts -> real moments.** "10:00 on Monday 14 Jan in Asia/Kolkata" becomes `04:30Z`.
2. **Collect everything busy**: breaks, time off, HELD/CONFIRMED bookings.
3. **Sort and merge** busy blocks that overlap or touch.
4. **Subtract**: walk the shift once; the gaps between busy blocks are free.
5. **Offer start times**: in each gap, every 15-minute mark where the service ends by the gap's end.

### Merge intervals (the classic interview algorithm)
- Sort by start. Walk once. If the next block starts **at or before** the last one's end, stretch the last
  one; otherwise start a new block.
- `[10:00,10:30) [10:30,11:00) [10:45,11:15)` -> `[10:00,11:15)`.
- **Kid version:** sort your homework by start time; if two pieces overlap, staple them together.
- **Time:** `O(n log n)` for the sort + `O(n)` for the walk.

### Subtract (a two-pointer sweep)
- Both lists are sorted, so one pointer walks the busy list **once across all shifts** and never moves back.
- **Time:** `O(s + n)` (s shifts, n busy blocks).
- **Kid version:** walking down a street with one finger on your list of closed shops; you never go back.

### Generating start times
- **Grid anchored at local midnight**: starts are on :00, :15, :30, :45, because that's what customers expect.
- A gap starting at 14:10 offers its first slot at **14:15** (`alignUp` = round up to the next grid mark).
- The service must **finish by the end of the gap**: `start + duration <= gap.end`.
- **No past slots**: the earliest candidate is `max(gap.start, now)`, rounded up. A slot starting exactly
  now is still offered.
- **Trade-off:** after a 20-minute service ending 10:20, the next slot is 10:30, so 10 minutes are unused.
  A tidier grid vs maximum use of the chair. We chose the tidy grid.

### Complexity (interview answer)
- `n` = busy blocks that day, `k` = slots returned.
- **Ours:** `O(n log n + k)`. In practice n is tiny (a barber has maybe 20 bookings a day).
- **Naive:** for each of ~36 candidates, check every busy block: `O(c * n)`. Fine for one barber, but the
  sweep is the right idea when the numbers grow (a whole shop, a week view, many services at once).
- **Space:** `O(n + k)`.
- The real cost in production is the **database query** to load the busy blocks, so B10 loads them in
  one query per kind, using the GiST index.

### Pure function, so easy to test
- `SlotCalculator` has **no database, no Spring, no clock**: everything, including `now`, is passed in.
  Same input -> same output, every time.
- 27 tests run in **0.08 seconds**. This is how you make tricky logic safe: pull it out into a pure
  function and test every edge.

### Time zones and daylight saving (DST)
- Shifts are **wall-clock** times (`LocalTime`); bookings and time off are **real moments** (`Instant`).
  `ZonedDateTime.of(date, time, zone).toInstant()` converts between them.
- **DST:** on 31 March 2030 UK clocks jump from 01:00 to 02:00. A 09:00 shift that day is **08:00 UTC**
  (not 09:00 UTC like in winter). `ZonedDateTime` handles it; adding hours by hand wouldn't.
- India has no DST, but the code stays correct for shops anywhere.
- Limitation: shifts can't cross midnight (a 22:00-02:00 shift must be two shifts).

### What the tests cover
| Spec requirement | Test |
|---|---|
| Breaks | `breakBlocksOverlappingSlotsButTouchingIsAllowed`, `breakEndingOffTheGridResumesAtNextQuarterHour` |
| Time off | `timeOffCoveringTheDayRemovesEverything`, `partialTimeOff...`, `timeOffSpanningSeveralDays...` |
| Booking edges (touching OK, overlap not) | `bookingEdgesTouchingIsOkOverlappingIsNot` |
| Service too long for the gap | `serviceTooLongForTheGapIsNotOffered`, `variableServiceDurationsGiveDifferentSlots` |
| Past times excluded | `pastTimesAreExcluded...`, `slotStartingExactlyNowIsStillOffered`, `wholeDayInThePast...` |
| Extra | merging overlapping inputs, split shifts, off-grid shift start, time zones, DST, a full busy day |

---

## Part 2i: Step B10, the slots endpoint

### The request
`GET /api/v1/barbers/3/slots?serviceId=5&date=2026-12-21`
- `barberId` in the path, `serviceId` and `date` as **query parameters** (`@RequestParam`).
- `date` is the **shop-local calendar day** in ISO format `yyyy-MM-dd`. `@DateTimeFormat(iso = DATE)` tells
  Spring how to read it; `14-01-2030` is rejected with 400.
- Missing parameters -> 400, unknown/inactive barber -> 404, service from another shop -> 404,
  no token -> 401.

### What `SlotService` loads (I/O here, maths in the engine)
1. Barber (must exist and be active).
2. Service (must belong to the barber's shop).
3. Shop, for its **time zone**.
4. The shop-local day as real instants: `[local midnight, next local midnight)`.
5. That weekday's shifts and breaks.
6. Time off and HELD/CONFIRMED bookings that **overlap the day** (native `&&` queries from B4).
7. `Clock.instant()` as "now", so tests can control time.
Then `SlotCalculator.availableStarts(...)` and map each start to `{start, end}`.
- **Kid version:** the shopkeeper collects all the paper diaries for that day onto one desk, then the
  calculator does the sums.

### The response
```json
{"barberId":3,"serviceId":5,"date":"2026-12-21","timezone":"Asia/Kolkata","durationMinutes":45,
 "slots":[{"start":"2026-12-21T04:30:00Z","end":"2026-12-21T05:15:00Z"}, ...]}
```
- Times are **UTC instants** (unambiguous). The `timezone` lets the frontend show them as shop-local
  time (`04:30Z` -> `10:00` in India).

### Live demo: Arjun, Haircut + Beard (45 min), Monday 21 Dec 2026
- 29 slots: `10:00 ... 12:45` then `14:15 ... 18:15`.
- 12:45 + 45 min = 13:30 = lunch start (touching, allowed). Lunch ends 14:15. 18:15 + 45 = 19:00 = shift end.
- A few single calls from curl took about 15 ms each on this laptop. That is **not** a benchmark (one
  user, warm cache); real numbers come from k6 in B20.

### Config: `barberbook.slots.step: 15m`
- The grid size is a setting in `BarberBookProperties`, not a number buried in code.

### A testing gotcha we hit in B10
- The first run said **111 tests** instead of 122: the new test file hadn't been compiled because the build
  started while the files were still being written. Lesson: if a test count doesn't change after adding
  tests, the new tests didn't run. Always read the count, not just "BUILD SUCCESS".

---

## Part 3a: Step B11, holding a slot (Day 2 starts here)

### Transactions in one minute
- A **transaction** = a group of database changes that happen **all together or not at all**
  (`BEGIN ... COMMIT`, or `ROLLBACK` to undo everything).
- **ACID**: **A**tomic (all or nothing), **C**onsistent (rules hold), **I**solated (transactions don't see each
  other's half-finished work), **D**urable (once committed, it survives a crash).
- In Spring, `@Transactional` on a method = "start a transaction before, commit after, roll back on exception".

### Isolation levels (how much transactions see of each other)
| Level | What a query sees | Postgres default? |
|---|---|---|
| READ UNCOMMITTED | (Postgres treats it as READ COMMITTED) | |
| **READ COMMITTED** | Only data **committed before this query started** | **Yes** |
| REPEATABLE READ | Only data committed before the **transaction** started | |
| SERIALIZABLE | As if transactions ran one after another; conflicts fail with error `40001` and must be retried | |
- **Kid version:** READ COMMITTED = you only see homework your classmates have **handed in**, never what's
  still on their desks.

### Why "check if free, then insert" fails under load
```
time   Ravi                                   Priya
 t1    SELECT ... free at 10:00?  -> YES
 t2                                           SELECT ... free at 10:00?  -> YES   (Ravi not committed yet)
 t3    INSERT 10:00, COMMIT
 t4                                           INSERT 10:00, COMMIT                -> DOUBLE BOOKED
```
- Each `SELECT` is correct **at the moment it runs**, but the answer is stale by the time of the `INSERT`.
  This is a **race condition** (a **time-of-check to time-of-use**, TOCTOU, bug).
- More app servers, more threads or a faster CPU make it **more** likely, not less.
- Fixes that **don't** work well: `synchronized` in Java (only one JVM; we may run several instances),
  "check twice" (still a gap).
- Fixes that **do** work: a database rule (our **exclusion constraint**), a lock, or SERIALIZABLE + retry.
  We use the constraint: simplest, can't be bypassed, no retries needed.

### What Postgres does when two inserts clash
- Priya's `INSERT` overlaps Ravi's **uncommitted** row -> Postgres makes Priya's transaction **wait**.
- Ravi **commits** -> Priya's insert fails with `23P01` -> we return **409 SLOT_TAKEN**.
- Ravi **rolls back** -> Priya's insert goes through. Nobody loses a slot by accident.
- **Kid version:** two kids grab for the same swing; the teacher holds the second one back until the first
  one is either sitting down (second kid told "taken") or walks away (second kid gets it).

### Our design: Java checks the schedule, Postgres decides "free?"
| Question | Who answers | Can it race? |
|---|---|---|
| Inside a shift, not a break, not time off, on the 15-min grid, not past? | Java (`SlotService.requireBookableStart`) | No: schedules don't change in milliseconds |
| Already taken by another booking? | Postgres `no_overlap` at INSERT | No: the database serialises it |
- We **deliberately do not** query "is it free?" before inserting. That query would only give a friendlier
  answer in the easy case and a false sense of safety in the hard case.

### Hold flow (`HoldService.placeHold`)
1. Schedule check -> `409 SLOT_UNAVAILABLE` if the start isn't a bookable time.
2. `SELECT ... FOR UPDATE` on the **customer's own user row** (pessimistic lock).
3. Count the customer's active holds (HELD and not past expiry) -> `409 HOLD_LIMIT_REACHED` at 2.
4. `INSERT` the HELD booking with `hold_expires_at = now + 5 min` -> `409 SLOT_TAKEN` if it clashes.
5. **After commit**: Redis `SET hold:{id} {id} EX 300`.
6. `201 Created`, `Location: /api/v1/bookings/{id}`.

### Why lock the user row for the hold cap
- "Count my holds, then add one" is **also** check-then-insert. A customer double-clicking could get 3 holds.
- `SELECT ... FOR UPDATE` on that customer's row makes their second request **wait** until the first commits.
  Then the count is correct.
- It only locks **one customer's** row, so other customers are never slowed down.
- This is **pessimistic locking** (B4 Q22) used where conflicts are likely (same person, same moment).

### Redis timer after commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`)
- The service **publishes an event** (`HoldPlaced`) inside the transaction. Spring holds it and calls the
  listener **only if the transaction commits**.
- **Why:** if the insert failed (slot taken), there must be no timer for a booking that doesn't exist.
  The test `failedHoldLeavesNoRedisTimerBehind` proves it.
- **If Redis is down:** the listener logs a warning and the hold still succeeds. The database row is the truth;
  the sweeper (B15) expires it. Redis is a **speed-up, not a dependency**.
- Redis timeouts are set to **500 ms** (default 60 s), so a dead Redis costs half a second, not a minute.

### Live demo (real output)
| Step | Result |
|---|---|
| Ravi holds Arjun, Mon 21 Dec 10:00 | `201`, `HELD`, 0.13 s; Redis `hold:7 ttl=294s` |
| Priya, same slot | `409 SLOT_TAKEN` |
| Priya, 10:07 (off grid) | `409 SLOT_UNAVAILABLE` |
| **Redis stopped**, Priya holds 11:00 | `201`, 0.53 s (the 500 ms Redis timeout), log: "Could not set Redis hold timer for booking 9; the sweeper will expire it" |
| Rows in Postgres | booking 7 (10:00) and 9 (11:00), both HELD. **Id 8** was used by Priya's failed insert (token machine, Q20). |

### Health: readiness ignores Redis
- With Redis down, `/actuator/health` said **DOWN** overall. If Docker or Render used that, they'd restart a
  perfectly working app.
- Fix: the **readiness** group (`/actuator/health/readiness`) includes only `db`. Redis stays visible in
  `/actuator/health` for information.
- **Liveness** = "is the process stuck? restart me". **Readiness** = "can I serve requests? send me traffic".

### Error codes for holds
| Code | Status | Meaning |
|---|---|---|
| `SLOT_TAKEN` | 409 | Someone else holds or booked an overlapping time (database rule) |
| `SLOT_UNAVAILABLE` | 409 | Not a bookable start (outside shift, break, time off, off-grid, past) |
| `HOLD_LIMIT_REACHED` | 409 | Already 2 active holds |
| `FORBIDDEN` | 403 | Only customers hold |
| `BAD_REQUEST` / `VALIDATION_FAILED` | 400 | Missing `Idempotency-Key` header, missing fields |

### The bug we hit in B11: validation errors named "request"
- Adding `@NotBlank` to the `Idempotency-Key` **header** switched Spring to **whole-method validation**.
  It then reported the body's errors under the **parameter** name (`request`), not the field names.
- Fix in `GlobalExceptionHandler`: for a body parameter, unpack its field errors. A new B5 test keeps it fixed.

### Mockito (first use)
- `HoldTimerWriterTest` uses **mocks**: fake objects whose answers the test scripts
  (`when(redis.opsForValue()).thenReturn(values)`, `doThrow(...)`). We fake "Redis is down" without stopping it.
- `verify(values).set("hold:42", "42", Duration.ofMinutes(5))` checks the exact call was made.

---

## Part 3b: Step B12, 1,000 parallel holds (the headline test)

### The test
- 1,000 **different** customers, the **same** barber and **same** time, over **real HTTP** to a **real Tomcat**
  and **real Postgres**.
- **Starting gun:** each request has its own **virtual thread** (Java 21: very cheap threads, so 1,000 is fine).
  All wait on a `CountDownLatch`; one `countDown()` releases them together.
- Checks: exactly 1 x `201`, 999 x `409 SLOT_TAKEN`, nothing else; 1 active row; **0 overlapping pairs**
  (an independent SQL self-join with `&&`); 1 Redis key.
- `@IntegrationTest` now uses `webEnvironment = RANDOM_PORT`: a real server on a free port, so we can send
  real HTTP. MockMvc still works for the other tests.

### What happened on the first run (a real production lesson)
| Seen | Meaning |
|---|---|
| 350 x `23P01` | Expected "slot taken" |
| **566 x `40P01 deadlock detected`** | Two clashing inserts waited **for each other** inside the constraint check |
| ~600 x `Connection is not available ... active=10, waiting=186` | Pool of 10 connections exhausted |
| 642 x HTTP 500 + client timeouts | Unexpected errors |
| **0 double bookings** | The constraint held |
- **Deadlock** = A waits for B while B waits for A. Nobody can move. Postgres checks for this after
  `deadlock_timeout` (1 s) and kills one transaction (`40P01`).
- **Why here:** an exclusion constraint inserts the new index entry first, then looks for clashes. Two
  transactions doing that at the same instant each find the other's **unfinished** entry and wait on it.
  (Ordinary unique indexes have special handling that avoids this; exclusion constraints don't.)
- **Why it got so bad:** each deadlock held 2 of our 10 connections for a full second; the other ~990
  requests queued for a connection, waited 30 s (Hikari's `connectionTimeout`) and failed.
- **Kid version:** two kids reach for the same swing from opposite sides and both freeze, each waiting for
  the other to let go. A grown-up waits one second, then sends one of them away.

### The fix: take turns per barber (advisory lock)
- `BookingLocks.lockBarberForBooking(barberId)` runs `SELECT pg_advisory_xact_lock(1, barberId)` right
  before the insert.
- **Advisory lock** = a named lock in Postgres that protects nothing by itself; **we** decide what it means
  ("I'm writing a booking for barber 3"). `_xact_` = released automatically at commit/rollback, so it can't leak.
- Same-barber writers now go **one at a time** (a few ms each). Different barbers never wait for each other.
- **The constraint is still the guarantee.** The lock only removes deadlocks and stalls. Code that forgets the
  lock still can't double-book; it would just fail slower. That's **defence in depth**.
- **Lock order is fixed** (customer row first, then barber lock), everywhere. Always taking locks in the same
  order is the classic rule for avoiding deadlocks.
- Safety net: any `40P01` or lock failure becomes **409 CONCURRENT_UPDATE** ("try again"), never a 500.

### After the fix (5 runs)
| Run | 201 | 409 SLOT_TAKEN | Other | Overlaps | Wall time |
|---|---|---|---|---|---|
| 1-5 | 1 | 999 | 0 | 0 | 2.1-3.1 s |
- **0 double bookings in 5,000 concurrent attempts.** Recorded in `RESULTS.md`.
- Wall time is the whole burst inside the test on one laptop. It is **not** a latency number; k6 measures that.

### The naive version, side by side (`CheckThenInsertRaceTest`)
- A `CyclicBarrier` forces the worst timing every time: all 8 transactions run "is it free?", wait at the
  barrier, then all insert.
- **No constraint: 8 bookings for one slot.** With `no_overlap`: **1 booking**, 7 refused.
- **CyclicBarrier** = "nobody continues until all N have arrived". **CountDownLatch** = "wait until the count
  reaches zero" (one-shot starting gun).
- This raw-SQL test has no advisory lock, so a run can occasionally show a `40P01` victim. The test accepts
  either refusal, because the point is "never a second row".

### Resume line (measured, not invented)
"Proved zero double bookings under 1,000 concurrent hold requests for one slot, enforced by a
PostgreSQL exclusion constraint (5 runs); found and fixed constraint-level deadlocks with per-barber advisory locks."

---

## Part 3c: Step B13, idempotency keys

### The problem: retries
- Ravi taps "Hold" on a train. The server **creates the hold**, but the **answer is lost** in a tunnel.
  The phone retries. Without protection: a **second hold**.
- Networks fail **after** the server did the work all the time: timeouts, dropped Wi-Fi, a load balancer
  giving up, a user double-tapping.
- **Idempotent** = doing it twice has the same effect as doing it once. `GET`, `PUT` and `DELETE` are
  idempotent by design; **`POST` is not**, so we add keys.

### The idea: a receipt number
- The client makes up **one random id per user action** (a UUID like `CA50B6A5-...`) and sends it as
  `Idempotency-Key` on the request **and on every retry of that same action**.
- The server keeps a **receipt notebook**: table `idempotency_keys`, primary key `(user_id, key)`.
- **Kid version:** a cloakroom ticket. Hand in ticket 42 twice and you get the same coat, not two coats.

### The four outcomes
| Arrives | Server does | Response |
|---|---|---|
| New key | Write "in progress", run the request, save status + body + headers | The real response |
| Same key, same request, finished | Don't run anything | **The saved response**, plus `Idempotent-Replayed: true` |
| Same key, **different** request | Refuse | **422** `IDEMPOTENCY_KEY_REUSED` |
| Same key, first still running | Refuse for now | **409** `REQUEST_IN_PROGRESS` (retry shortly) |
- "Same request" = same **SHA-256 hash** of method + path + body. A **hash** is a fixed-size fingerprint of data:
  change one character and the fingerprint changes completely.
- Note: the hash covers the **raw bytes**, so the same JSON with different spacing counts as different. Real
  clients resend the exact same bytes on retry, so that's fine.

### Two requests with the same key at the same time
- Both run `INSERT ... ON CONFLICT (user_id, key) DO NOTHING`.
- The **primary key lets exactly one row in**. The winner sees "1 row inserted" and does the work; the loser
  sees "0 rows", reads the row, finds "in progress" and answers **409 REQUEST_IN_PROGRESS**.
- Same pattern as B3 and B11: **the database decides**, not Java. The "retry" from the spec is the client's:
  after a 409 it tries again and gets the replayed answer.
- Each notebook statement **commits on its own** (no surrounding transaction), so the claim is visible to the
  parallel request immediately.
- Measured: **50 concurrent requests, same key -> 1 x 201, 49 x 409 REQUEST_IN_PROGRESS, 1 booking.**

### What gets saved, and what gets released
| Outcome | Saved? | Why |
|---|---|---|
| 2xx | Yes | The work happened |
| 4xx like `SLOT_TAKEN`, `NOT_FOUND` | Yes | Retrying the same request won't change the answer |
| 409 `CONCURRENT_UPDATE` / `REQUEST_IN_PROGRESS` | **No, released** | "Try again" answers; a retry should really try again |
| 5xx | **No, released** | Our fault; the client may retry with the same key |
- **Same key = same result**, even if the world changed: if Priya's key got `SLOT_TAKEN` and the slot frees later,
  replaying **that key** still says `SLOT_TAKEN`. A new tap = a new key = a new attempt. (Stripe works the same way.)

### Cleaning up
- Keys live **24 hours** (`retention`). A scheduled job deletes older ones every hour (`@Scheduled`, turned
  on by `@EnableScheduling`). Expired keys are also ignored on arrival.
- **Abandoned "in progress"** (the app crashed mid-request): treated as gone after **1 minute**
  (`in-progress-timeout`), so the client isn't stuck with 409 forever.

### Why a servlet filter
- A **filter** wraps the whole request: it runs before the controller and sees the **final** response,
  including error bodies written by `GlobalExceptionHandler`. So it can save and replay **any** outcome.
- **Order matters:** it runs **after Spring Security** (so it knows the user) and **before Spring MVC**.
  Registered with a `FilterRegistrationBean` and an explicit order.
- Reading the body twice: a request body is a stream you can read **once**. `CachedBodyRequest` keeps the
  bytes so we can hash them and still give them to the controller. `ContentCachingResponseWrapper` keeps the
  response bytes so we can save them before sending.
- Body size capped at **64 KB** (413) so nobody can make us hash or store huge bodies.
- Applies to `POST /api/v1/holds` now and `POST /api/v1/bookings/{id}/confirm` in B14.

### Sealed interface + switch (Java 21)
- `Claim` is a **sealed interface**: only `Acquired`, `Mismatch`, `InProgress` and `Replay` may implement it.
- A `switch` over it with **pattern matching** must handle all four; forget one and it **won't compile**.

### Live demo (real output)
| Try | Result |
|---|---|
| 1) First try | `201`, `Location: /api/v1/bookings/10` |
| 2) Same key again (phone retry) | `201`, **same body**, same Location, `Idempotent-Replayed: true` |
| 3) Same key, different time | `422 IDEMPOTENCY_KEY_REUSED` |
| Database | **1 booking**, 1 key row with `status=201` |
- Flyway also applied `V2__idempotency_response_headers.sql` (new columns for the saved Content-Type and Location).
  The **first** migration was **not edited**: schema changes are always a new numbered file.

---

## Part 3d: Step B14, confirm, cancel, my bookings, day view

### The endpoints
| Endpoint | Who | Rule | Errors |
|---|---|---|---|
| `POST /bookings/{id}/confirm` | owning customer | HELD -> CONFIRMED before `hold_expires_at`; needs `Idempotency-Key` | 409 `HOLD_EXPIRED`, 409 `BOOKING_STATE_CONFLICT`, 409 `CONCURRENT_UPDATE`, 404 |
| `POST /bookings/{id}/cancel` | owning customer | CONFIRMED -> CANCELLED | 409 `BOOKING_STATE_CONFLICT`, 404 |
| `GET /bookings/me` | customer | Own bookings, newest first, max 100, with names | |
| `GET /barbers/{id}/bookings?date=` | that barber / shop owner | Day's HELD + CONFIRMED bookings, with customer names | 403 |

### "An expired hold can't be confirmed" (spec)
- `Booking.confirm(now)` checks `now < hold_expires_at` itself. So even if neither the Redis event nor the
  sweeper has marked the hold EXPIRED yet, a confirm one second late is refused with **`HOLD_EXPIRED`**.
- The **database clock of truth** is `hold_expires_at`, not whether a Redis key still exists.
- `HoldExpiredException` extends `InvalidBookingStateException`; Spring's error handler picks the **most specific**
  handler, so the client gets the more helpful code.

### `@Version` in action: 10 simultaneous confirms (measured)
`[200, 409 CONCURRENT_UPDATE x 9]`
- All 10 read the booking at **version 0**. The first `UPDATE ... SET version = 1 WHERE id = ? AND version = 0`
  matches 1 row. The other nine find version 1, match **0 rows**, and Hibernate throws -> 409 `CONCURRENT_UPDATE`.
- A request that reads **after** the winner committed sees CONFIRMED and gets `BOOKING_STATE_CONFLICT` instead.
  Both are correct refusals; the test accepts either.
- Final row: CONFIRMED, **version 1**. The same mechanism protects confirm against the sweeper's expire (B15).
- `saveAndFlush` sends the UPDATE **inside** the service method, so the version check happens there (not later at commit).

### Idempotent confirm
- The filter from B13 protects `/bookings/{id}/confirm` too. A phone retrying the confirm with the same key gets the
  saved **200** (`Idempotent-Replayed: true`), not a confusing "409 already confirmed".

### Redis timer removed after confirm
- `BookingEvents.Confirmed` is published in the transaction; `HoldTimerWriter.onConfirmed` deletes `hold:{id}`
  **after commit**. Live demo: `redis: hold:11` before, `[]` after.
- If that delete fails, it's harmless: the expiry listener (B15) only expires bookings that are **still HELD**.

### Events for what's coming
- Cancel publishes `BookingEvents.SlotFreed`. Nothing listens yet; the **waitlist** (B17) will, to offer the freed
  time to the next customer. Publishing events keeps the booking code from knowing about the waitlist
  (**loose coupling**).

### Loading names without N+1
- "My bookings" needs barber, service and shop names. Loading them **per booking** would be 1 + 3N queries
  (the **N+1 problem**). We collect the ids and load each kind **once** with `findAllById`: **4 queries total**,
  whatever N is.
- **Kid version:** go to the shop once with the full list, not once per item.

### Privacy in the day view
- The day view shows **customer names** (personal data). It's guarded by the same ownership gate as schedules:
  only that barber or the owner of that shop. Bala gets 403 for Arjun's day.

### Live demo (real output)
| Step | Result |
|---|---|
| Ravi holds 10:00 | booking 11, Redis `hold:11` |
| Ravi confirms | `CONFIRMED`, names filled in, Redis key gone |
| Arjun's day view | `{"customerName":"Ravi","status":"CONFIRMED",...}` |
| Bala opens Arjun's day | 403 |
| Ravi cancels / cancels again | `CANCELLED` / 409 `BOOKING_STATE_CONFLICT` |

---

## Part 3e: Step B15, hold expiry (Redis events + sweeper)

### Two paths, one safe method
```
 Redis "hold:42 expired" (~instant) ──┐
                                      ├──► HoldExpiryService.expireIfDue(42)
 Sweeper every 30 s, asks the DB  ────┘      still HELD?  past hold_expires_at?  -> EXPIRED + SlotFreed event
```
| | Redis event path | Sweeper path |
|---|---|---|
| Speed | About 1 second after the TTL | Up to 30 s (`barberbook.holds.sweep-interval`) |
| Source | Redis pub/sub broadcast | The **database** (source of truth) |
| Can miss things? | **Yes**: app restarting, Redis down, timer never set | No: it reads every due row |
| Role | Fast path | **Safety net** |
- **Kid version:** the kitchen timer rings (Redis). If nobody heard it, the manager still walks round every
  30 seconds and checks the clock on each order (sweeper).

### Why `expireIfDue` is safe to call from both
1. Booking not HELD (confirmed, already expired, gone) -> **do nothing**.
2. Not past `hold_expires_at` **by the database's record** -> do nothing (e.g. Redis fired early).
3. Otherwise HELD -> EXPIRED with `@Version`. If the customer confirms at the same moment, or the other path
   expires it first, the second update matches 0 rows and is skipped.
- Doing it twice = doing it once: **idempotent** again.
- On success it publishes `SlotFreed`, so the waitlist (B17) can offer the time to someone else.

### The Redis listener
- `RedisMessageListenerContainer` subscribes to the pattern `__keyevent@*__:expired` (every Redis database).
  The message body is the **key name**, e.g. `hold:14`.
- We **don't** use Spring's `KeyExpirationEventMessageListener`: it runs `CONFIG SET notify-keyspace-events`
  at startup, which managed Redis services (like Upstash) often forbid. Our Redis is **started** with
  `notify-keyspace-events Ex` instead (compose file and Testcontainers).
- If Redis is down, the container keeps retrying the subscription in the background; the app still runs.

### The sweeper
- `@Scheduled(fixedDelayString = "${barberbook.holds.sweep-interval}")` = run, wait 30 s **after it finishes**,
  run again. (`fixedRate` would start every 30 s even if a run was still going.)
- Runs **once at startup** too, so anything that expired while the app was down is cleaned at once.
- Asks for due ids in **batches of 100** (`Limit`), expires each in **its own transaction**, so one failure can't
  block the rest. Uses the partial index `bookings_held_expiry_idx` from B3, so it stays fast.
- **Turned off in tests** (`barberbook.holds.sweeper.enabled=false`): tests call `sweep()` themselves, so a
  background run can never change rows in the middle of a test (that would make tests **flaky**).

### Live demo (holds shortened to 15 s just for the demo)
| Time | Event |
|---|---|
| 01:40:00 | Hold 14 placed: HELD, Redis TTL 15 s |
| 01:40:15 | Log: **"Expired hold 14 (noticed by REDIS_EVENT)"** |
| 01:40:18 | Hold 15 placed, then the **app is stopped** |
| 01:40:38 | Redis key gone (expired while nobody listened); database still **HELD** |
| 01:40:44 | App starts; log: **"Expired hold 15 (noticed by SWEEPER)"**, status EXPIRED |
- Part B is exactly the spec's point: **Redis events can be missed; the sweeper catches them.**

### What the tests prove (`HoldExpiryTest`, 8 tests)
| Spec requirement | Test |
|---|---|
| Redis event path marks EXPIRED | `redisExpiryEventMarksTheHoldExpired` (real Redis, TTL cut to 1 s) |
| Sweeper path marks EXPIRED | `sweeperExpiresHoldsWhoseRedisEventWasMissed` (+ checks the `SlotFreed` event) |
| Expired hold can't be confirmed | `expiredHoldCannotBeConfirmedAndTheSlotIsFreeAgain` |
| Extra | early Redis event ignored; event after confirm ignored; not-due and confirmed rows left alone; 250 due holds in batches; sweeping twice is harmless |
- `@RecordApplicationEvents` + `ApplicationEvents` (Spring test feature): records events published during a test, so
  we can assert "a SlotFreed event was published".

---

## Part 3f: Step B16, WebSockets and STOMP

### HTTP vs WebSocket
| | HTTP | WebSocket |
|---|---|---|
| Kid version | Letters: you ask, they answer | A phone call: the line stays open |
| Who can start talking | Only the client | **Either side, any time** |
| Good for | Requests: book, cancel, list | **Live pushes**: "your hold expired", queue changed |
- The browser starts with a normal HTTP request asking to **upgrade** (the **handshake**). If the server agrees,
  the same TCP connection becomes a two-way WebSocket.
- **Polling** (asking "anything new?" every few seconds) is the alternative: simpler, but slower and wasteful.

### STOMP: radio channels on top of the phone call
- **STOMP** (Simple Text Oriented Messaging Protocol) is a small set of text frames:
  | Frame | Meaning |
  |---|---|
  | `CONNECT` | "Hello, here's my ID" (our JWT) |
  | `CONNECTED` | "Welcome" |
  | `SUBSCRIBE destination:/topic/shops/3/queue` | "Tune me in" |
  | `MESSAGE` | Server pushes something on a channel |
  | `SEND` | Client sends something (we refuse it) |
  | `ERROR` | Something went wrong; the server then hangs up |
- **Broker** = the switchboard that knows who's tuned in to which channel. We use Spring's **simple in-memory broker**.

### Our channels
| Destination | Kind | Who hears it |
|---|---|---|
| `/topic/shops/{id}/queue` | **Topic** (broadcast) | Everyone subscribed (B18 walk-in queue) |
| `/user/queue/bookings` | **User destination** (private) | Only the logged-in user, all their tabs |
| `/user/queue/waitlist` | Private | Waitlist offers (B17) |
- `/user/...` is magic: Spring rewrites it to a hidden per-session queue (like `/queue/bookings-user3751b9f6`), so
  `convertAndSendToUser("7", "/queue/bookings", ...)` reaches **only user 7**.

### Authentication: the JWT goes in the CONNECT frame
- Browsers can't add an `Authorization` header to the WebSocket handshake. So the handshake (`GET /ws`) is
  permitted, and the **STOMP CONNECT frame** carries `Authorization: Bearer <jwt>`.
- `StompAuthInterceptor` checks it with the **same `JwtDecoder`** as the REST API (signature, algorithm, expiry,
  issuer) and the same converter (roles -> `ROLE_*`). No valid token -> `ERROR UNAUTHORIZED` and the socket closes.

### Authorization: an allow-list, default deny
- **SUBSCRIBE** only to `/user/queue/<name>` or `/topic/shops/<number>/queue`. Anything else -> `ERROR FORBIDDEN`.
  This also blocks subscribing directly to someone's hidden per-session queue.
- **SEND** is always refused: clients only listen; all changes go through the REST API with its validation and checks.
- **Origin check**: only pages from our own web app (`barberbook.web.allowed-origins`) may open the socket. A page on
  `https://evil.example` gets **403** at the handshake. (Browsers always send `Origin` on WebSocket handshakes.)
- Errors never carry exception text: `StompErrorHandler` sends just `UNAUTHORIZED` or `FORBIDDEN`.

### First real push: "your hold expired"
- `BookingNotifier` listens for `SlotFreed` with status EXPIRED (after commit) and pushes
  `{"bookingId": 42, "status": "EXPIRED"}` to that customer on `/user/queue/bookings`.
- The React countdown page (B21) will use it to say "your hold expired" without polling.
- `LiveUpdates` logs and swallows push failures: a push is a **courtesy**; the REST API is the truth. A client that
  missed a push reloads.

### Scaling limit (say this in interviews)
- The simple broker lives **inside one app instance**. With 2+ instances behind a load balancer, a push made on
  instance A doesn't reach users connected to instance B.
- Fixes: an external broker (**RabbitMQ** with the STOMP plugin, via `enableStompBrokerRelay`) or fan-out between
  instances with **Redis pub/sub**. Also **sticky sessions** aren't enough, because events can happen on any instance.

### What the tests prove (`WebSocketTest`, 6 tests, real STOMP client over a real socket)
| Test | Result |
|---|---|
| CONNECT without a token | `ERROR UNAUTHORIZED`, not connected |
| CONNECT with a forged token | `ERROR UNAUTHORIZED` |
| Handshake from `https://evil.example` | HTTP **403**, no upgrade |
| SUBSCRIBE to `/queue/bookings` (hidden internal queue) | `ERROR FORBIDDEN` |
| SEND anything | `ERROR FORBIDDEN` |
| Ravi's hold expires (sweeper) | **Ravi** receives `{"bookingId":..., "status":"EXPIRED"}`; **Priya receives nothing** |

### The test bug we hit in B16
- The client tried to read the ERROR frame's plain-text body `UNAUTHORIZED` as **JSON** and crashed
  ("Unrecognized token 'UNAUTHORIZED'"). The server was right; the **test client** was configured for JSON only.
  Fix: a `CompositeMessageConverter` (raw bytes for ERROR frames, JSON for MESSAGE frames).

---

## Part 3g: Step B17, the waitlist

### The idea
- A sold-out show's queue: join the waitlist for a **barber (or any barber)**, a **service** and a **date**.
- When a slot frees up (cancel **or** expiry), the **oldest matching** customer automatically gets a
  **10-minute HELD booking** and a live message. Confirm in time -> BOOKED. Miss it -> the **next** person gets it.

### The flow
```
cancel / expiry  -> SlotFreed event (after commit)
  WaitlistListener (catches everything: the cancel already succeeded)
    1. lapseOfferIfAny   : if the freed booking was someone's offer -> their entry CANCELLED   (own transaction)
    2. offerFreedSlot    : (own transaction)
         lockNextCandidate  -- oldest WAITING, same date, this barber or "any barber" in the shop,
                               service fits the freed minutes, not the person who freed it
                               SELECT ... FOR UPDATE SKIP LOCKED
         requireBookableStart -- still inside their shift? not in the past?
         barber advisory lock + INSERT HELD booking (10 min)   -- no_overlap still decides
         entry OFFERED
         after commit: Redis timer (HoldPlaced) + live push on /user/queue/waitlist
```
- **The chain is free**: the offered hold expires through the B15 paths (Redis or sweeper), which publish
  `SlotFreed` again, which offers it to the next person. **No new timer code.**

### `FOR UPDATE SKIP LOCKED`
- `FOR UPDATE` = lock the row I picked until my transaction ends.
- `SKIP LOCKED` = if another transaction already locked a candidate, **skip it** instead of waiting.
- So two slots freeing at the same moment never offer to the **same** person, and neither waits on the other.
- **Kid version:** two teachers picking the next kid from the line; if one teacher already has a hand on a
  kid's shoulder, the other teacher picks the next kid.
- It's the classic way to build a **job queue** on top of Postgres.

### Why REQUIRES_NEW and why catch everything
- The listener runs **after** the cancel/expiry committed. Its work needs **its own transaction**
  (`Propagation.REQUIRES_NEW`; Spring requires that for transactional work in an AFTER_COMMIT listener).
- An exception thrown after commit would still reach the **caller** (the cancel request would look failed even
  though it worked). So the listener catches and logs everything.
- Lapsing and offering are **separate** transactions: if offering fails, the lapse is still saved.

### Matching rules
| Rule | Example |
|---|---|
| Same shop-local date | Monday 14 Jan |
| Same barber, or "any barber" (`barber_id IS NULL`) in that barber's shop | Sam ("any") qualifies for Arjun's slot |
| Service fits the freed time | Uma's 60-min colour does **not** fit a 30-min gap; **does** fit a 60-min one |
| Oldest first (`created_at`) | Priya joined before Sam -> Priya first |
| Not the person who freed it | Ravi cancels; Ravi isn't offered his own slot |

### Design decisions (documented trade-offs)
| Decision | Alternative |
|---|---|
| Freed gap = the freed booking's own time | Merge with neighbouring free time to fit longer services |
| Missed offer -> entry CANCELLED (line moves on) | Send them to the back of the line |
| Offers bypass the 2-hold cap (system-made) | Skip customers already at the cap |
| Can't leave while an offer is pending (409) | Leaving expires the offer and moves on |
| Offer runs in the request thread after commit | Do it asynchronously (a queue / `@Async`) so cancel returns faster |
| Joining doesn't check for already-free slots | Offer immediately if a slot is free right now |

### What the tests prove (`WaitlistTest`, 8 tests)
| Spec / behaviour | Result |
|---|---|
| **A cancel offers the slot to the right customer** | Uma skipped (too long), **Priya OFFERED**, Sam and Tara still WAITING; HELD booking for Priya at 10:00, ~10-minute expiry, Redis timer set, **live STOMP message received** |
| **An expired offer moves to the next entry** | Priya CANCELLED -> **Sam OFFERED** -> Sam expires -> nobody matches (Tara wants Bala, Uma too long) -> slot free |
| Confirming an offer | Entry BOOKED |
| Longer freed slot | 60-min cancellation goes to Uma (60-min service), who joined first |
| Join / leave | Duplicates refused (also "any barber" twice, thanks to `NULLS NOT DISTINCT`); past date 400; barber from another shop 404; barbers can't join 403; leave only own, only once; leave with pending offer 409 |

---

## Part 3h: Step B18, the walk-in queue

### What it does
- Customers join a shop's queue: `POST /api/v1/shops/{id}/queue {"serviceId": 3}` -> ticket number + current queue.
- Staff of **that** shop move people along: `POST /api/v1/shops/{id}/queue/{entryId}/status`
  `{"status": "IN_CHAIR" | "DONE" | "LEFT", "barberId": ...}`.
- Everyone watching `/topic/shops/{id}/queue` gets the **whole queue with fresh wait times** on every change.

### The wait-time formula (spec)
```
wait = (time until the earliest barber is free) + (minutes of everyone ahead of you) / (active barbers)
```
| Ticket | Ahead (minutes) | 2 barbers, one free now |
|---|---|---|
| #1 haircut | 0 | 0 + 0/2 = **0** |
| #2 beard | 30 | 0 + 30/2 = **15** |
| #3 haircut | 45 | 0 + 45/2 = 22.5 -> **23** |
| #4 haircut | 75 | 0 + 75/2 = 37.5 -> **38** |
- **Kid version:** "the first chair to open, plus everyone ahead of you shared out evenly between the barbers".
- **Active barbers** = marked active **and** on shift right now **and** not on a break (shop-local time).
  Nobody on shift -> estimate `null` ("closed"), never a made-up number.
- **Barber free at** = now, or when their current customer's service should end (started_at + duration).
  Running late -> treated as free now (wait can't go negative).
- It's a pure function (`WaitEstimator`), tested with these exact numbers.
- **Limits:** it spreads the work ahead **evenly**, so it can be a few minutes off; and it **ignores booked appointments**.
  More exact: simulate the queue, giving each person to whichever barber frees up first (a min-heap of free times).

### Locking: one shop's queue changes one at a time
- Every change starts with `SELECT ... FOR UPDATE` on the **shop row** (`ShopRepository.lockById`).
- That makes "next ticket = max + 1" safe: measured, **20 simultaneous joins -> tickets 1..20, no duplicates**.
  This is the R7 risk from the very first plan, now proven.
- Database safety nets (V3 migration): one active entry per customer per shop; **one IN_CHAIR person per barber**
  (partial unique index on `barber_id WHERE status = 'IN_CHAIR'`).
- Other shops are never blocked. This is **pessimistic locking** chosen on purpose: queue changes are rare and
  must be strictly ordered.

### Who may do what
| Action | Allowed |
|---|---|
| View the queue | Any logged-in user |
| Join | Customers (name from their account) |
| IN_CHAIR / DONE / LEFT | A barber **of this shop** (always seats people at their own chair), or the **owner of this shop** (must name the barber) |
| Anyone else | 403 |
- Same two-gate pattern as B8: role on the controller, shop membership in the service, both sides from trusted
  sources (token user id, database rows).

### Privacy on a public screen
- The topic is seen by everyone in the shop, so names are shortened: **"Ravi Kumar" -> "Ravi K."**.
- Customer and user ids are never broadcast. The join response gives **your** entry id and ticket so the app can
  highlight you.

### Full-state broadcasts
- After each change, `QueueBroadcaster` sends the **complete** queue, not "ticket 7 changed".
- **Why:** a client that missed a message is fixed by the next one; it can never drift out of step. The list is
  small (one shop), so sending all of it is cheap.
- Wait times also age as time passes without changes; the screen can re-`GET` every minute (documented limitation).

### What the tests prove (`QueueApiTest` 11, `WaitEstimatorTest` 6)
| Test | Result |
|---|---|
| Three joins, two barbers free | Tickets 1-3, names "Ravi K.", "Priya S.", "Sam", waits **0, 15, 23** |
| Arjun seats #1 | IN_CHAIR with "Arjun"; Bala free -> waits **0, 8** |
| Arjun tries to seat a second person | 409 `BARBER_BUSY`; Bala seats them; Sam waits **15** (Bala frees first) |
| DONE / LEFT | They disappear from the queue |
| DONE while WAITING, or WAITING as a target | 409 / 400 |
| Join twice / come back after DONE | 409 `ALREADY_IN_QUEUE` / ticket 2 |
| Customer, other shop's barber or owner changes status | 403; owner without barberId -> 400 |
| Nobody on shift | `barbersOnShift: 0`, estimate `null` |
| Live STOMP screen | Gets a full queue after the join and again after seating |
| **20 simultaneous joins** | Tickets **1..20**, no duplicates |
- Test note: the barbers work 00:00-23:59 every day because the queue uses the **real clock**; a test run in the
  single minute before midnight would see nobody on shift.

---

## Part 3i: Step B19, API docs, Docker image, full `docker compose up`

### springdoc / Swagger UI
- **OpenAPI** = a standard JSON format describing an API: every path, parameter, body and response.
- **springdoc** builds that document **at runtime by reading our controllers**: `/v3/api-docs`.
- **Swagger UI** = a web page on top of it where you can **try** every endpoint: `/swagger-ui.html`.
  Press **Authorize**, paste an access token from `/api/v1/auth/login`, and calls carry the JWT.
- `OpenApiConfig` adds the title, a description (error format, idempotency header, WebSocket) and the
  **bearer JWT security scheme**. The confirm endpoint documents its `Idempotency-Key` header with `@Parameter`
  because the filter, not the controller, reads it.
- Version: springdoc **3.2.0**, built on Spring Boot 4.1.2, so it matches our 4.1.3.
- The docs are **public** on purpose (they describe the API and contain no data). In a real deployment they can
  be switched off with `SPRINGDOC_API_DOCS_ENABLED=false`.

### The Dockerfile: a two-stage recipe
```
Stage 1 build:  eclipse-temurin:21-jdk-alpine   copy pom + wrapper -> download deps -> copy src -> package jar
Stage 2 run:    eclipse-temurin:21-jre-alpine   copy ONLY app.jar, run as non-root user "app"
```
- **Multi-stage build** = use a big image to build, then copy just the result into a small image. The final image has
  **no compiler, no source, no Maven**. Smaller, and less for an attacker to use.
- **Layer caching:** Docker reuses a step's result if its inputs didn't change. Copying `pom.xml` **before** `src/`
  means "download all dependencies" is reused until the pom changes; code changes rebuild fast.
  `RUN --mount=type=cache,target=/root/.m2` also keeps Maven's download cache between builds (needs **BuildKit**,
  which is why we installed `docker-buildx`).
- **Non-root:** `adduser` + `USER app`. If someone breaks into the app, they aren't root in the container.
  Checked: `id -un` inside the container says `app`.
- `SERVER_ADDRESS=0.0.0.0` **inside** the container: the app must accept connections on the container's network
  so Docker can forward to it. **Who can reach it** is decided by compose's `ports: "127.0.0.1:8080:8080"`.
- `-XX:MaxRAMPercentage=75`: size the heap from the **container's** memory limit, not the host's.
- Tests are skipped inside the build (`-DskipTests`) because Testcontainers needs Docker, which an image build
  doesn't have. `./mvnw verify` runs them outside.

### docker-compose: the whole stack
| Service | Reachable from your Mac | Inside Docker's network |
|---|---|---|
| `app` | `127.0.0.1:8080` | `app:8080` |
| `postgres` | `127.0.0.1:5432` | `postgres:5432` |
| `redis` | `127.0.0.1:6379` | `redis:6379` |
- `depends_on: condition: service_healthy`: the app starts only when Postgres and Redis report **healthy**.
- The app's **healthcheck** calls `/actuator/health/readiness` (database only, B11), so a Redis blip doesn't mark
  the app unhealthy.
- Secrets come from `.env` with `${VAR:?message}`: compose **refuses to start** if `JWT_SECRET` is missing.
- `APP_PROFILE` (default `dev`) seeds demo data; set it empty for a clean start.
- `scripts/init-env.sh` creates `.env` from `.env.example` with **random** secrets and never overwrites an existing one.

### Fresh-clone check (what a stranger cloning the repo would do)
```bash
./scripts/init-env.sh
docker compose up -d --build
```
- Simulated with a copy of exactly the files Git would commit (no `.env`, no `target/`), on other ports:
  all three services **healthy**, "Successfully applied **3 migrations**", "Demo data created", demo login **200**.
  Then removed (`down -v`).
- Your running stack: app healthy, readiness `UP`, Swagger UI 200, 24 API paths documented, demo login works,
  31 slots for Arjun next Monday. Listeners on the Mac: only `127.0.0.1:5432`, `:6379`, `:8080`.
- Image size: `docker image ls` shows **444 MB** for `barberbook-app`. A slimmer image (custom JRE with `jlink`, or
  a distroless base) would be a next step.

### Day-to-day note
- With the `app` container running, port 8080 is taken. To run the app from your IDE / `./mvnw spring-boot:run`
  instead: `docker compose stop app`.

---

## Part 3j: Step B20, load testing with k6

### What k6 is
- A **load-testing tool**: you write in JavaScript what **one** user does; k6 runs many of them and records how long
  every request took.
- **Kid version:** a robot crowd walking into the shop at a set pace, with a stopwatch on every robot.

### Our test (`load/booking-mix.js`)
- **Mixed traffic:** every iteration looks up free slots (random barber, random day in the next 30); 1 in 5 also
  **holds** a returned slot and, if granted, **confirms** it.
- **Constant arrival rate** (`constant-arrival-rate`): exactly 100 new iterations per second, whatever the server
  does. That's an **open model**: like real users, arrivals don't wait for the server. (A **closed model**, "N users
  in a loop as fast as possible", just measures the point where the laptop saturates.)
- **Warm-up excluded:** 20 s at half the rate first. The JVM's **JIT compiler** turns hot code into machine code
  while running, so early requests are slower; we don't want those in the result.
- **Logins in `setup()`:** BCrypt is slow on purpose (B6); logging in is a one-off, not part of booking traffic.
- **409 is not a failure:** `http.expectedStatuses(200, 201, 409)`. Under contention, "slot just taken" is the
  correct answer.
- **Fair runs:** `load/reset.sql` deletes the previous run's load bookings, so all 3 runs start from an empty calendar.
- **Separate load data** (`load/seed.sql`): 10 shops x 5 barbers, 200 customers, password from `.env`. BCrypt hash made
  in SQL with `pgcrypto`'s `crypt()` (extension removed again afterwards). Demo data is untouched.

### Reading the numbers
| Number | Meaning |
|---|---|
| p50 (median) | Half the requests were faster than this |
| **p95** | 95% were faster. The usual "almost everyone" figure for resumes |
| p99 | The slow tail: 1 request in 100 is slower |
| req/s | Requests completed per second in the measured 120 s |
| failed % | Responses outside 200/201/409, or errors |
- **Why percentiles, not the average:** a few very slow requests hide inside an average. p95/p99 show what users
  actually feel.
- **Why 3 runs and the median:** one run can be unlucky (a background task, a GC pause). The median of 3 ignores one
  outlier in either direction.
- **Honest limits** (go in RESULTS.md and the README): one laptop runs k6, the app, Postgres and Redis together; they
  compete for CPU. Numbers show the system works well at this load; they are not a production capacity figure.

### Smoke run vs measured run
- `SMOKE=1` runs a few seconds at a tiny rate **only to check the script works**. Its numbers are never recorded.

### Your measured results (3 runs, median quoted)
| | p50 | p95 | p99 | req/s | failed |
|---|---|---|---|---|---|
| **Median** | **2.49 ms** | **4.80 ms** | **5.97 ms** | **140.1** | **0.00%** |
| By endpoint (p95) | slots 3.28 ms | hold 5.97 ms | confirm 4.68 ms | | |
- **140 req/s is the load we set**, not the maximum: the arrival rate was fixed, and the app kept up with 0 errors.
  The breaking point wasn't measured (that's a ramping test). Say "at a sustained ~140 req/s", not "handles 140 req/s max".
- k6's **TOTAL** p99 (~85 ms) includes the 200 BCrypt logins in `setup()`. The **measured** p99 is ~6 ms.
- Holds are slower than slot lookups because they write: the customer row lock, the barber advisory lock, an INSERT
  checked by the GiST exclusion constraint, the idempotency key rows, and the Redis timer after commit.
- **Resume line:** "p95 4.8 ms / p99 6.0 ms at a sustained ~140 req/s of mixed slot-lookup and hold/confirm traffic,
  0% errors (median of 3 k6 runs, app + PostgreSQL + Redis in Docker on one laptop)."

---

## Part 3k: Step B21, the React app (part 1)

### The tools
| Tool | What it is |
|---|---|
| **React 19** | A library for building UIs from **components**: functions that return what the screen should show |
| **TypeScript 7** | JavaScript with types; catches mistakes like a wrong field name before the code runs |
| **Vite 8** | Dev server (instant reloads) and production builder (`npm run build` -> `dist/`) |
| **oxlint** | Fast linter: flags risky patterns (it caught two, see below) |
- Created with the official template: `npm create vite@latest frontend -- --template react-ts`.
- No router or UI library: a 20-line **hash router** (`#/shops/3`) and plain CSS. Fewer dependencies to explain.

### React in five ideas
1. **Component** = a function returning JSX (HTML-like syntax): `function ShopsPage() { return <h1>Shops</h1> }`.
2. **State** (`useState`) = values that, when changed, make React redraw the component.
3. **Effect** (`useEffect`) = code that syncs with the outside world after drawing: fetch data, start a timer,
   listen to the URL. Cleanup functions stop timers and listeners.
4. **Context** (`AuthContext`) = share one value (the logged-in session) with every component, without passing it
   through every level.
5. **Rendering must be pure**: no side effects while drawing. My first `App` changed the URL during render; it was
   moved into an effect.

### The dev proxy (why there's no CORS)
- The browser only talks to `http://127.0.0.1:5173` (Vite). Vite forwards `/api/*` and `/ws` to Spring Boot on `:8080`.
- To the browser everything is the **same origin**, so no **CORS** setup is needed. (CORS = browser rules about
  calling a different origin.)
- Vite also binds to `127.0.0.1` only, like every other port in the project.

### The API client (`src/api/client.ts`)
- One `api()` function: adds the JWT, the `Idempotency-Key` when given, sends JSON, and turns any non-2xx answer
  into an `ApiError` with the backend's **stable `code`** (B5 pays off: the UI checks `e.code === 'SLOT_TAKEN'`, not
  message text).
- **`withOneRetry`**: if the **network** fails (no answer at all), wait 1 s and resend **with the same idempotency
  key**. The server does the work at most once; the retry gets the saved answer. If the server **answered** (even
  with an error), it doesn't retry.
- A 401 on a logged-in call = token expired -> log out.

### The shop page flow
```
pick barber, service, date  ->  GET slots  ->  tap 10:30  ->  POST /holds (new key per tap)
   201 -> HoldPanel: countdown to holdExpiresAt, Confirm button (one key per confirm, reused on retry/double-click)
          confirm 200 -> "Booked!"      409 HOLD_EXPIRED -> "Hold expired, pick again"
   409 SLOT_TAKEN -> "Someone just took that time" + reload slots
```
- Times are shown in the **shop's** time zone (`Intl.DateTimeFormat` with `timeZone`), using the `timezone` the API
  sends. A customer abroad sees the shop's clock.
- The countdown is a **courtesy**: the server decides. If the phone's clock is off, a late confirm gets
  `HOLD_EXPIRED` and the UI shows that.

### Where the token lives (a trade-off to explain)
- `sessionStorage`: survives a refresh, cleared when the tab closes.
- Risk: any script on the page could read it (**XSS**). An **httpOnly cookie** would hide it from scripts, but the
  browser then sends it automatically, so **CSRF** protection would be needed again (B6, Q38).
- React escapes text by default, which blocks the most common XSS; we never use `dangerouslySetInnerHTML`.

### What the linter caught
1. `only-export-components` in `auth.tsx`: the file exported a component **and** a hook. Vite's **fast refresh**
   (keeping state while you edit) only works when a file exports just components. Fix: hook and context moved to
   `authContext.ts`.
2. `set-state-in-effect` in `ShopPage`: calling a function that sets state inside an effect. Here it's a real data
   fetch (state is set after the response arrives), so the rule is silenced on that one line with a comment saying why.

### Checked end to end (through the Vite proxy into the Docker backend)
| Step | Result |
|---|---|
| Page served | `<title>BarberBook</title>`, listener `127.0.0.1:5173` |
| Login, shops | Works |
| Hold a slot | `HELD` |
| Confirm | `CONFIRMED` |
| Confirm again with the same key | `200` + `idempotent-replayed: true` |
| WebSocket upgrade through the proxy | `101 Switching Protocols` |

---

## Part 3l: Step B22, the React app (part 2) and live updates in the browser

### New pages
| Page | URL | Who | What |
|---|---|---|---|
| My bookings | `#/bookings` | Customer | Bookings (confirm a HELD offer, cancel a future CONFIRMED one) + waitlist entries (leave) |
| Waitlist button | on the shop page | Customer | "Join waitlist" for this day, this barber or **any barber** |
| Live queue | `#/shops/{id}/queue` | Anyone logged in | Live list with wait times; customers join; "you" highlighted |
| Dashboard | `#/dashboard` | Barber / owner | Day's bookings, weekly shift editor, queue controls (Take / Left / Done) |

### Two small backend additions (both tested)
- `GET /api/v1/staff/me`: "which barber am I / which shops do I own?" for the dashboard. The caller comes **only from
  the token**; customers get 403.
- Waitlist entries now include **shop, barber and service names** ("Haircut with Arjun"), loaded in one query per kind
  (no N+1).

### One live connection per tab (`live.tsx`)
- `@stomp/stompjs` (the standard STOMP client) connects to `/ws` with `Authorization: Bearer <jwt>` in the **CONNECT**
  frame, the same way the B16 tests did.
- **Reconnects by itself** every 5 s if the connection drops; after each reconnect, every active subscription is
  **subscribed again** (a reconnected socket is a brand-new STOMP session that knows nothing about old subscriptions).
- Pages use one hook: `useSubscription('/topic/shops/3/queue', body => setQueue(body))`. It subscribes when the
  component appears and unsubscribes when it disappears.
- **Pushes are hints, REST is the truth**: pages load over REST first; a push either **is** the full new state (queue
  snapshot) or just means "reload" (booking expired, waitlist offer).
- The header shows **● live** or **○ offline**.

### Live paths, checked end to end through the Vite proxy
| Step | Result |
|---|---|
| `GET /staff/me` as Arjun | barber Arjun, shop Fade Factory |
| STOMP CONNECT with JWT via proxy | connected |
| Ravi joins the queue | Priya's screen gets `#1 Ravi WAITING wait=0` (2 barbers on shift) |
| Arjun seats him | screen gets `#1 IN_CHAIR with Arjun` |
| Priya joins the waitlist | "Haircut with Arjun at Fade Factory on 2026-12-21 (WAITING)" |
| Ravi cancels his confirmed 10:00 | **private** push to Priya: booking offered, hold for 10 minutes |
| Priya's My bookings | "Haircut with Arjun, HELD" with a Confirm button |

### React lessons from the linter (B22)
- **Refs in cleanup:** reading `ref.current` inside an effect's cleanup may see a **different** object than the effect
  set up. Fix: copy it into a local variable at the start of the effect.
- **Purity:** `Date.now()` during render gives a different answer every render. Fix: keep "now" in state and update
  it from a timer in an effect.

### A dev-tool hiccup (and why)
- Vite was started earlier with the terminal attached; when that terminal went away, the process was **suspended**
  (status `T`) and stopped answering. A new Vite then refused to start because Vite's **lock record** still named the
  old process. Fix: stop the old process, remove its stale lock record, start Vite with `< /dev/null` so it never waits
  for keyboard input.

---

## Part 3m: Step B23, the frontend in Docker, README, final checks

### What was added
| File | What |
|---|---|
| `frontend/Dockerfile` | Stage 1 `node:24-alpine` runs `npm ci` + `npm run build`. Stage 2 `nginxinc/nginx-unprivileged:alpine` serves `dist/` as user `nginx` (uid 101) on port 8080 |
| `frontend/nginx.conf` | Static files, `try_files $uri /index.html`, proxies `/api/` and `/ws` (with the WebSocket `Upgrade` headers) to `app:8080`, long cache for hashed `/assets/`, `server_tokens off` |
| `frontend/security-headers.conf` | CSP, `nosniff`, `X-Frame-Options: DENY`, `no-referrer`. A separate file so every block can `include` it |
| `docker-compose.yml` `web` | Waits for `app` to be healthy, publishes `127.0.0.1:${WEB_PORT:-3000}:8080`, health check fetches the page |
| `README.md` | Architecture and booking-flow diagrams, quick start, demo accounts, design decisions, results, limitations, scaling plan |

### Checks (all passed)
| Check | Result |
|---|---|
| `docker compose ps` | postgres, redis, app, web all `(healthy)` |
| `GET :3000/` | `<title>BarberBook</title>`, 4 security headers, `Server: nginx` (no version) |
| Hashed asset | `Cache-Control: public, max-age=31536000, immutable` **and** the security headers |
| Login + `GET /api/v1/shops` through nginx | token issued, both shops returned |
| WebSocket upgrade through nginx | `101 Switching Protocols` |
| `id` inside web container | `uid=101(nginx)`, not root |
| Listening sockets on the Mac | 3000, 8080, 5432, 6379, 5173 all on `127.0.0.1` |
| `./mvnw verify` | 210 tests, 0 failures |
| `npm run lint`, `npm run build` | clean |

### The nginx `add_header` trap (found in this step)
nginx **inherits** `add_header` lines from the outer block **only if the inner block has none of its own**. The
`/assets/` block added `Cache-Control`, so it silently lost the CSP and the frame header. Fix: put the security
headers in one file and `include` it in the server block **and** in every location that adds its own header.

### Why the CSP doesn't break the app
The Vite build puts all JS in `/assets/*.js` and all CSS in `/assets/*.css` (checked: `index.html` has no inline
`<script>` or `<style>`, and the code uses no `style=` attributes). So `script-src 'self'` and `style-src 'self'` are
enough, with no `'unsafe-inline'`.

---

## Part 3n: The premium UI and a fuller demo catalogue

### Data
- **16 fictional shops** across Noida (Sectors 18, 50, 62, 93, 137, 150), Delhi (Hauz Khas, CP, Saket, Rajouri Garden,
  Lajpat Nagar) and Gurugram (Cyber Hub, Golf Course Road, Sector 29, Sohna Road, DLF Phase 4): **45 barbers**,
  **126 services** in three price tiers, varied weekly shifts (some open till 22:00, one closed on Tuesdays).
- Migration **V4** adds `shops.city/area/address/tagline` and `barbers.specialty` (all nullable).
- The catalogue lives in `dev/DemoCatalog.java`. The seeder **adds what's missing and never overwrites**: shop by name,
  account by email, barber by account, service by name. Your old database was upgraded in place (Fade Factory kept id 3).
- `GET /shops` now returns a **ShopSummary**: barber and service counts, cheapest price, barbers on shift **now**, and
  today's hours. It is built with a fixed number of queries (barbers, services, then shifts and breaks per distinct
  "today"), not a few queries per shop.

### UI (plain CSS + React, no new libraries)
| Page | What's new |
|---|---|
| Landing (logged out) | Hero, login/sign-up card with demo-account buttons, how it works, cities, features |
| Home | Greeting + search, your next appointment, shops open now, browse by city |
| Explore | Search (name, area, sector), city filter, "Open now", sort by price; filters kept in the URL |
| Shop | Cover header, 3-step booking (service cards, barber cards, 14-day date strip, slots grouped morning/afternoon/evening), sticky summary with total, countdown ring, receipt screen, waitlist card, team section |
| My bookings | Tabs (upcoming / past / waitlist), date blocks, status pills |
| Walk-in queue | Stats, "your ticket" card with position, live list; **TV mode** (`#/shops/{id}/queue/tv`) with full screen |
| Dashboard | Stats, day agenda with prev/next day, queue controls, weekly hours grid |
| Everywhere | Dark/light toggle, toasts, skeleton loaders, empty states, mobile layout |

### Lessons
- **CSP vs inline styles:** with `style-src 'self'` we never write `style="..."`. Per-shop colours are classes
  (`hue-0` ... `hue-7`) picked from the id; the countdown ring uses SVG **attributes**, not styles.
- **CSS custom-property trap:** `.cover { --a: ... }` written *after* `.hue-3 { --a: ... }` with the same specificity
  wins, so every cover was the same colour. Fix: no default on `.cover`, use `var(--a, fallback)` instead.
- **Grid overflow on phones:** `1fr` means `minmax(auto, 1fr)`, so a wide child (the date strip) stretches the column
  past the screen. `minmax(0, 1fr)` lets it shrink and the strip scrolls instead.
- **Hash router vs `#section` links:** `href="#how"` would change the *route*. In-page jumps use `scrollIntoView`.
- **Checked with real screenshots:** headless Chrome driven over the DevTools protocol (a throwaway script outside the
  repo), on desktop and at 390 px, and against the nginx build to confirm the CSP blocks nothing.

---

## Part 2z: End of Day 1 summary

### What we built
| Step | What | Proves |
|---|---|---|
| B1 | Docker Compose: Postgres 16 + Redis 7, loopback-only, passwords from `.env` | Live Redis expiry event |
| B2 | Spring Boot 4.1.3 skeleton, typed config, health, Testcontainers | Real DB + Redis in tests |
| B3 | Flyway schema with the **no_overlap exclusion constraint** | Postgres itself refuses double bookings |
| B4 | JPA entities, booking state machine, `@Version` | Lost updates are rejected |
| B5 | One error format (ProblemDetail + `code`), `@Valid` | Every error has the same shape; no leaks |
| B6 | Register/login, BCrypt, JWT, roles, 401/403 | Forged, expired, foreign tokens rejected |
| B7 | Shops/barbers/services API, dev seed data | Demo accounts for every role |
| B8 | Schedule CRUD with **role + ownership** gates | Customer can't edit shifts; barber can (own only) |
| B9 | **Slot engine**: merge + sweep, O(n log n + k) | 27 edge-case tests in 0.08 s |
| B10 | Slots endpoint wired to the DB | Real slots for real barbers |
- **122 tests**, all green. `./mvnw verify` passes.

### Concepts you should now be able to explain (cover the right column)
| Concept | One-line answer |
|---|---|
| Image vs container | Frozen template vs running copy |
| Why bind to 127.0.0.1 | Only this machine can connect |
| Redis TTL + keyspace notifications | Keys that delete themselves + a broadcast when they do |
| Why a sweeper too | Broadcasts can be late or missed; the DB is the truth |
| Starter / BOM | A kit of libraries / versions tested together |
| Auto-configuration, DI | Boot wires beans from what it finds; Spring hands objects what they need |
| `@ConfigurationProperties` | Typed, validated settings; fail fast |
| Testcontainers | Real throwaway Postgres/Redis for tests |
| Flyway, `ddl-auto: validate` | Versioned migrations; Hibernate only checks |
| `timestamptz`, `tstzrange`, `[)` | Exact moments; a range; start in, end out |
| Exclusion constraint, GiST, `&&` | "No two clashing rows"; overlap-aware index; overlap operator |
| Entity, repository, native query | Table as class; Spring writes the queries; raw SQL for Postgres features |
| `@Version` | Version number checked on update; stops lost updates |
| ProblemDetail + `code` | Standard error JSON + stable machine code |
| BCrypt, salt | Slow one-way hash; random value so equal passwords differ |
| JWT, HS256, claims | Signed readable token; HMAC with shared key; facts inside |
| 401 vs 403 | Who are you? vs you may not |
| Role vs ownership (IDOR) | Kind of user vs this specific object |
| Merge intervals, sweep, complexity | Sort + join; one pass; O(n log n + k) |
| Pure function | No I/O; deterministic; easy to test |
| Time zones and DST | Store UTC; convert local times with `ZonedDateTime` |

### Day 2 preview
Holds with Redis TTL and 409 on clash, the **1,000-parallel-requests test**, idempotency keys, confirm/cancel,
expiry (Redis events + sweeper), waitlist, WebSockets and the walk-in queue, k6 measurements, React UI, README.

---

## Part 3: Glossary (one line each)

| Word | Meaning |
|---|---|
| Backend | The server part that stores data and applies the rules |
| API | The list of requests the backend accepts (`GET /slots`) |
| HTTP | The language browsers and servers use to talk |
| JSON | Text format for data: `{"name": "Ravi"}` |
| Database | Organised permanent storage of data |
| SQL | The language to ask a database questions |
| Table / row / column | Spreadsheet / one line / one field |
| Library / dependency | Code someone else wrote that you reuse |
| Framework | A big library that calls your code (Spring) |
| Bean | An object Spring creates and manages |
| Dependency injection | Spring hands objects what they need |
| Auto-configuration | Spring Boot sets things up based on what it finds |
| Starter | One dependency that brings a working kit |
| BOM | List of versions tested together |
| Connection pool | A few reusable database connections shared by all requests (Hikari) |
| JPA / Hibernate | Map Java objects to tables / the tool that does it |
| Migration | A numbered script that changes the database schema |
| Schema | The shape of the database: tables, columns, rules |
| TTL | Time before a key deletes itself |
| Pub/sub | Broadcast messages; only current listeners hear them |
| Container / image | Running copy / frozen packet |
| VM | A pretend computer inside your computer |
| Socket | A connection point programs use to talk |
| Loopback / 127.0.0.1 | "This same computer" |
| LTS | Long-term support version |
| Fail fast | Stop immediately and loudly when something is wrong |
| timestamptz | An exact moment, stored in UTC |
| Range / tstzrange | "From A to B" as one value / range of timestamptz |
| Half-open `[)` | Start included, end excluded |
| `&&` | "Do these ranges overlap?" |
| Generated column | A column the database computes from other columns |
| Constraint | A rule the database enforces on every insert/update |
| Foreign key | A column that must point to an existing row in another table |
| Exclusion constraint | "No two rows may clash", where you define the clash |
| Index | The book's index: find rows fast without reading everything |
| B-tree | Normal index for equal/greater/less |
| GiST | Index that can answer "overlaps?" for ranges |
| Extension | An add-on installed into Postgres (`btree_gist`) |
| Partial index / constraint | Applies only to rows matching a `WHERE` |
| SQLState | Standard 5-character error code from the database |
| Race condition | Two things happen at the same time and the result depends on luck |
| Rollback | Undo everything done in the transaction |
| Checksum | A fingerprint of a file; changes if the file changes |
| Entity | Java class that mirrors a table |
| ORM | Object-Relational Mapping: objects <-> rows (Hibernate) |
| Factory method | A static method that creates a valid object (`Booking.hold`) |
| State machine | An object that can only move between allowed states |
| AttributeConverter | Translates one field between a Java type and a column type |
| Repository | Interface for loading/saving entities; Spring writes the code |
| Derived query | Query built from a method name |
| JPQL | JPA's query language, written against entities, not tables |
| Native query | Raw SQL in a repository |
| Persistence context | Hibernate's memory of loaded objects in this transaction |
| Dirty checking | Hibernate notices changed fields and writes the UPDATE itself |
| Flush / clear | Send SQL now / forget objects in memory |
| Lost update | A second save silently overwrites a first one |
| Optimistic locking | Check a version number at save time; fail if it changed |
| Pessimistic locking | Lock the row while working so others wait |
| N+1 problem | 1 query for a list, then 1 more for each item: slow |
| Lazy loading | Fetching linked data only when you touch it |
| ProblemDetail | Standard JSON error shape (RFC 9457) |
| RFC | An official internet standard document |
| HTTP status code | 3-digit result number: 2xx ok, 4xx client error, 5xx server error |
| DTO | Small object describing a request or response body |
| Bean Validation | Standard for rules like `@NotNull`, implemented by Hibernate Validator |
| `@Valid` | "Check this object's rules before running my method" |
| Controller advice | One class that handles errors for every controller |
| Web slice test | Test that starts only the web layer |
| Defence in depth | Several independent layers of protection |
| Authentication | Proving who you are (401 if it fails) |
| Authorization | Deciding what you may do (403 if it fails) |
| Hash | One-way scramble of data |
| Salt | Random value mixed into each hash so equal passwords differ |
| BCrypt | Slow, salted password hashing algorithm |
| JWT | Signed token: header.payload.signature |
| Claim | One fact inside a JWT (`sub`, `exp`, `roles`) |
| Base64url | Text encoding for bytes; readable by anyone, not encryption |
| HMAC / HS256 | Signature made with a shared secret key |
| RS256 | Signature with a private key, checked with a public key |
| Bearer token | "Whoever holds this token is allowed" |
| Stateless | Server keeps no session; each request proves itself |
| Filter chain | Checks that run before the controller |
| CSRF | Attack that abuses cookies a browser sends automatically |
| `@PreAuthorize` | Role/permission check before a method runs |
| Timing attack | Learning secrets from how long responses take |
| User enumeration | Discovering which accounts exist |
| OIDC / identity provider | A separate service that handles login and issues tokens |
| Layered architecture | Controller -> service -> repository, each with one job |
| Path variable | A value inside the URL (`/shops/{shopId}`) |
| API versioning | `/v1` in URLs so breaking changes can go to `/v2` |
| Profile | Named set of config and beans (`dev`) switched on at startup |
| Seed data | Demo data inserted automatically for development |
| Idempotent | Doing it twice has the same effect as doing it once |
| Test isolation | Each test starts from a known state and leaves no mess |
| CRUD | Create, Read, Update, Delete |
| IDOR / BOLA | Accessing someone else's object by changing an id; broken object-level authorization |
| OWASP | Open security project; publishes "Top 10" lists of common risks |
| Ownership check | Comparing a resource's real owner (from the DB) with the caller (from the token) |
| `Location` header | URL of the resource just created |
| 201 / 204 | Created / success with no body |
| PUT vs PATCH | Replace whole object / change some fields |
| `@AssertTrue` | Validation rule written as a boolean method, for rules across fields |
| `@NoRepositoryBean` | Marks a shared repository parent Spring must not instantiate |
| Managed entity | Object Hibernate is tracking inside the current transaction |
| Interval | A span from start to end |
| Merge intervals | Sort, then join overlapping/touching spans |
| Sweep / two pointers | Walk sorted lists once, never going back |
| Big-O | How work grows with input size: O(n), O(n log n), ... |
| Pure function | Output depends only on input; no database, clock or side effects |
| Wall-clock time | Time on the shop's clock (`LocalTime`), no zone |
| DST | Daylight saving time: clocks jump forward or back once a year |
| Grid | Fixed start marks (:00, :15, :30, :45) |
| Query parameter | `?serviceId=5&date=...` part of a URL |
| `@RequestParam` | Reads a query parameter into a method argument |
| Snapshot | A view that may be out of date a moment later |
| Transaction | Changes that succeed or fail together |
| ACID | Atomic, Consistent, Isolated, Durable |
| Isolation level | How much concurrent transactions see of each other |
| READ COMMITTED | Each query sees only already-committed data (Postgres default) |
| SERIALIZABLE | Strongest level; conflicting transactions fail and must retry |
| Race condition / TOCTOU | Result depends on timing; checked state changed before use |
| `SELECT ... FOR UPDATE` | Lock rows until the transaction ends; others wait |
| Transactional event listener | Code that runs only after commit (or rollback) |
| Mock | Fake object with scripted answers, for unit tests |
| Liveness / readiness | "Restart me if stuck" / "Send me traffic only if I can serve it" |
| Deadlock | Transactions waiting on each other forever; DB aborts one (40P01) |
| Advisory lock | Named lock in Postgres whose meaning the app defines |
| Lock ordering | Always take locks in the same order to avoid deadlocks |
| Connection pool exhaustion | All pooled DB connections busy; new requests wait and time out |
| Virtual thread | Very lightweight Java 21 thread; thousands are cheap |
| CountDownLatch | One-shot gate: threads wait until a count reaches zero |
| CyclicBarrier | Threads wait until all N arrive, then all continue |
| Idempotent | Doing it twice has the same effect as once |
| Idempotency key | Client-made id per action, reused on retries |
| UUID | 128-bit random id, practically never repeats |
| Hash / SHA-256 | Fixed-size fingerprint of data |
| `ON CONFLICT DO NOTHING` | Insert, or do nothing if the unique key already exists |
| Servlet filter | Code that wraps every request, before and after the controller |
| Replay | Sending back a saved response instead of redoing the work |
| Sealed interface | Interface with a fixed list of implementations |
| `@Scheduled` | Run a method on a timer |
| Domain event | A record of something that happened, published for listeners |
| Loose coupling | Parts work together without knowing each other's details |
| `saveAndFlush` | Save and send the SQL now, not at commit |
| Keyspace notification | Redis pub/sub message when something happens to a key |
| Sweeper | Scheduled job that finds and fixes due rows from the database |
| Safety net | A slower path that catches what the fast path missed |
| fixedDelay / fixedRate | Wait after each run / start on a fixed clock |
| Flaky test | A test that sometimes passes and sometimes fails for timing reasons |
| WebSocket | A long-lived two-way connection between browser and server |
| Handshake / upgrade | The HTTP request that turns into a WebSocket |
| STOMP | Text protocol for pub/sub over WebSocket: CONNECT, SUBSCRIBE, MESSAGE, ERROR |
| Broker | The switchboard routing messages to subscribers |
| Topic | Broadcast channel |
| User destination | Private channel for one user (`/user/queue/...`) |
| Channel interceptor | Code that checks every incoming STOMP frame |
| Origin header | Which website a browser request comes from |
| Polling | Asking repeatedly "anything new?" |
| Waitlist offer | A system-made HELD booking for the next person in line |
| `FOR UPDATE SKIP LOCKED` | Lock the picked row; skip rows others locked |
| REQUIRES_NEW | Start a brand-new transaction, separate from any current one |
| Lapse | An offer that ran out unconfirmed |
| Walk-in queue | First-come line for customers without a booking |
| Ticket number | Increasing number per shop (`position`) |
| Snapshot broadcast | Sending the full current state, not a change |
| Min-heap | Structure that always gives the smallest item first (e.g. earliest free barber) |
| OpenAPI | Standard JSON description of an HTTP API |
| Swagger UI | Web page to browse and try an OpenAPI-described API |
| Dockerfile | Recipe to build a container image |
| Multi-stage build | Build in one image, copy the result into a smaller one |
| Layer cache | Docker reuses unchanged build steps |
| BuildKit / buildx | Docker's modern builder (cache mounts, faster builds) |
| Non-root container | App runs as an ordinary user inside the container |
| Healthcheck | Command Docker runs to decide if a container is healthy |
| k6 | Load-testing tool; scripts in JavaScript |
| Percentile (p95) | Value that 95% of measurements are below |
| Throughput (req/s) | Requests completed per second |
| Open / closed model | Arrivals at a set rate / fixed users looping |
| Warm-up | Initial period excluded while the JVM optimises itself |
| JIT compiler | Turns frequently run Java code into fast machine code at runtime |
| React component | Function that returns what the screen shows |
| JSX | HTML-like syntax inside JavaScript/TypeScript |
| State / effect | Values that redraw the UI / code that syncs with the outside world |
| Context | Shares one value with all components below it |
| Vite | Dev server and build tool for the frontend |
| Dev proxy | Dev server forwarding API calls to the backend (same origin) |
| CORS | Browser rules for calling a different origin |
| XSS | Attacker's script running in your page |
| Hash router | Pages selected by the `#/...` part of the URL |
| Linter | Tool that flags risky or wrong code patterns |
| Custom hook | Reusable function starting with `use` that bundles React state/effects (`useSubscription`) |
| Ref | A value React keeps between renders without redrawing (`useRef`) |
| Reconnect / resubscribe | Open a new connection and register subscriptions again |

---

## Part 4: Interview questions so far

Each has a **say this** answer (for the interview) and a **kid version** (to remember it).

### Q1. Why bind Docker ports to `127.0.0.1`?
**Say this:** A bare `5432:5432` listens on every network interface, so anyone on the same
network can try to reach the database. On Linux, Docker's own firewall rules can even skip
the host firewall. Binding to `127.0.0.1` makes it reachable only from my own machine.
Other containers still reach it through Compose's private network.

**Kid version:** keep the back door open only to people already inside the house.

### Q2. Why is Redis persistence turned off?
**Say this:** Redis holds only short-lived hold timers. The source of truth is the HELD row in
Postgres with `hold_expires_at`. If Redis loses everything, the sweeper fixes the database
within 30 seconds, so saving Redis to disk would cost I/O and promise durability we don't use.

**Kid version:** sticky notes don't need a safe. The real order book is in pen.

### Q3. Why can't Redis expiry events be the only way holds expire?
**Say this:** Pub/sub delivers each message at most once and stores nothing. If the app is
disconnected when the event fires, it is lost. Events can also be late, because Redis removes
expired keys lazily or in a background cycle, and a Redis restart drops keys with no event at
all. So a scheduled sweeper re-checks the database every 30 seconds as the safety net.

**Kid version:** the timer rings, but if you were out of the room you missed it, so you also
check the clock regularly.

### Q4. What do a starter and the BOM give you?
**Say this:** A starter is one dependency that brings a set of libraries that work together,
like `spring-boot-starter-webmvc` bringing Spring MVC, Tomcat and Jackson. The BOM pins
versions the Spring team has tested together, so I don't write versions myself and avoid
mismatched libraries. Upgrading Spring Boot upgrades the whole set in one go.

**Kid version:** a LEGO kit (starter) and a list of parts guaranteed to fit (BOM).

### Q5. Why `ddl-auto: validate` with Flyway instead of `ddl-auto: update`?
**Say this:** Schema changes should be reviewed, versioned and repeatable on every
environment. Flyway applies numbered SQL files in order and records them in a history table.
`update` lets Hibernate guess changes from Java classes: it can't express things like an
exclusion constraint and never removes or renames safely. `validate` makes the app refuse to
start if the code and the schema disagree.

**Kid version:** numbered renovation plans with a logbook, plus an inspector,
instead of a robot remodelling the house by guessing.

### Q6. Why Testcontainers instead of H2 for tests?
**Say this:** The guarantees we test depend on PostgreSQL features: `tstzrange`, GiST indexes,
exclusion constraints and real transaction behaviour. H2 doesn't have them, so tests could
pass on H2 and fail in production. Testcontainers runs the same Postgres version as
production for a few seconds of startup, and Spring reuses the containers across tests.

**Kid version:** practise in a real kitchen, not a toy one that has no oven.

### Q7. Why turn off `open-in-view`?
**Say this:** With it on, the database session stays open for the whole HTTP request, so lazy
loading can happen in controllers. That hides N+1 query problems and holds connections longer,
which hurts under load. With it off, each service method loads what it needs inside its own
transaction.

**Kid version:** return the library book at the desk; don't carry it around the building.

### Q8. Why `@ConfigurationProperties` records instead of `@Value` everywhere?
**Say this:** All settings live in one typed, immutable object. Names are checked, values are
validated at startup with `@Validated` so bad config fails fast, and the object is easy to
inject and to build in tests.

**Kid version:** one checked form instead of scraps of paper all over the house.

### Q9. What is dependency injection, and why constructor injection?
**Say this:** Spring creates objects (beans) and passes them to the classes that need them,
instead of each class creating its own. With constructor injection the dependencies are
`final`, the object is never half-built, and in a unit test I can pass fakes through the
constructor without starting Spring.

**Kid version:** the manager hands the cook a knife; in practice you can hand over a toy knife.

### Q10. Docker image vs container?
**Say this:** An image is a read-only template: filesystem plus start command. A container is
a running instance of an image with its own process and network. Deleting a container
doesn't delete the image, and data that must survive lives in a volume.

**Kid version:** frozen meal packet vs the meal heated up on your plate.

### Q11. Why are secrets in environment variables and not in code?
**Say this:** Code is shared through Git, reviews and screenshots, so any secret in it leaks.
Environment variables are set per environment (my laptop, Render), can be changed without a
code change, and `.env` is in `.gitignore`. `.env.example` documents which settings exist
without real values.

**Kid version:** keep the house key in your pocket, not taped to the front door.

### Q12. What does the Actuator health endpoint do, and why expose only that?
**Say this:** `/actuator/health` reports whether the app and its dependencies (database,
Redis) are up. Load balancers and Docker use it to decide whether to send traffic. Other
Actuator endpoints such as `env` or `heapdump` can reveal secrets, so we expose only health
and hide its details.

**Kid version:** show your temperature, not your whole medical file.

### Q13. Why is the exclusion constraint the real guarantee against double booking?
**Say this:** The rule lives in the database and is checked on every insert and update, at the moment
the row is written. Any code path, a bug in my service, a second app instance, or someone running SQL
by hand, still goes through it. Concurrent inserts that clash are serialised by the constraint's index,
so only one wins and the other gets error `23P01`, which I turn into HTTP 409. App-level checks can
race; the constraint can't be skipped.

**Kid version:** the grown-up holding the swing, not kids promising to take turns.

### Q14. What do the GiST index and `&&` do?
**Say this:** `&&` is PostgreSQL's range-overlap operator: true if two ranges share any point.
A B-tree index only handles ordering and equality, so it can't answer "what overlaps this range".
GiST is a tree that stores bounding ranges, so a search only visits branches that could overlap.
The exclusion constraint uses that GiST index to find a clashing row quickly. `btree_gist` adds
equality support for `barber_id`, so one index covers "same barber AND overlapping time".

**Kid version:** `&&` asks "do these clash?"; GiST is a set of labelled boxes so you only open the
boxes that might clash.

### Q15. Why half-open ranges `[start, end)`?
**Say this:** With the end excluded, back-to-back bookings like 10:00-10:30 and 10:30-11:00 don't
overlap, which is what a barber's calendar needs. Half-open intervals also join without gaps or
double-counting, and the duration is simply end minus start.

**Kid version:** you leave the chair at 10:30 and the next person sits at 10:30.

### Q16. Why `timestamptz` and not `timestamp`?
**Say this:** `timestamptz` stores an absolute instant in UTC, so there's no confusion about which
time zone a value was in, and comparisons across shops in different zones are correct. Shop-local
things like "9 a.m. shift on Monday" are converted in Java using the shop's time zone.

**Kid version:** write the moment once in world time; translate to local time only when showing it.

### Q17. Why is the constraint partial (`WHERE status IN ('HELD','CONFIRMED')`)?
**Say this:** Cancelled, expired and completed bookings must not block the time. A partial
constraint only compares active rows, so a cancelled booking frees the slot immediately, without
deleting history.

**Kid version:** only kids currently on the swing count; kids who left don't block it.

### Q18. Why generate the `slot` column instead of mapping `tstzrange` in Java?
**Say this:** Hibernate has no built-in range type, and the usual fix is an extra library. Storing
`start_at` and `end_at` as plain `timestamptz` and generating `slot` in the database keeps the Java
mapping simple, guarantees the range always matches the two columns, and still lets the exclusion
constraint use a real range.

**Kid version:** you fill in two boxes; the database makes the ribbon, so it can never be wrong.

### Q19. What happens if you edit a Flyway migration that already ran?
**Say this:** Flyway stores a checksum for each applied migration and validates it on startup. A
changed file fails validation and the app doesn't start. Migrations are append-only: to change the
schema I add a new versioned file.

**Kid version:** you can't rewrite yesterday's diary page; you write a new page.

### Q20. Why do IDs have gaps (4, 5 instead of 1, 2) after a rollback?
**Say this:** Identity columns use a sequence, and sequences are deliberately not transactional.
A value handed out is never returned, even if the insert fails or the transaction rolls back.
If sequences waited for transactions to finish, every concurrent insert would queue behind one
lock. So IDs are unique and increasing but not gap-free; never use them where gaps matter,
like invoice numbers.

**Kid version:** a bakery token machine. If you take token 3 and leave, the next person gets token 4.

### Q21. What is optimistic locking with `@Version`, and what problem does it solve?
**Say this:** It prevents lost updates. Each row has a version number. Hibernate's UPDATE includes
`WHERE id = ? AND version = ?` and increments the version. If another transaction changed the row
first, the version no longer matches, no row is updated, and Hibernate throws
`ObjectOptimisticLockingFailureException`. In BarberBook this protects races like "customer confirms"
versus "sweeper expires" on the same booking: one wins, the other gets an error instead of silently
overwriting.

**Kid version:** "someone edited this doc since you opened it; reload before saving".

### Q22. Optimistic vs pessimistic locking: when do you use which?
**Say this:** Optimistic locking takes no locks while reading and checks at write time, so it's cheap
when conflicts are rare, like two actors touching the same booking. Pessimistic locking
(`SELECT ... FOR UPDATE`) locks the row so others wait; it's better when conflicts are frequent or a
retry is expensive, like assigning the next walk-in ticket number in a busy shop.

**Kid version:** optimistic = "let's both write, and check at the end"; pessimistic = "wait your turn
for the pen".

### Q23. If `@Version` exists, why do we still need the exclusion constraint?
**Say this:** They protect different things. `@Version` protects **one existing row** from conflicting
updates. Two customers holding the same slot create **two new rows**: there is no shared row to
version, so `@Version` can't see the clash. Only a rule across rows, the exclusion constraint, can stop
two inserts from overlapping.

**Kid version:** a lock on one diary page can't stop two people writing on two new pages for the same time.

### Q24. Why store foreign-key IDs in entities instead of `@ManyToOne` object links?
**Say this:** It keeps entities small and avoids lazy-loading surprises, N+1 queries and
`LazyInitializationException` with open-in-view off. Each service loads exactly what it needs with
explicit queries. The trade-off is less convenient navigation, which is fine for a service with simple
relationships.

**Kid version:** write down a friend's phone number instead of carrying the friend around.

### Q25. Why no public setters on entities?
**Say this:** Setters let any code put an object into an invalid state, like a CONFIRMED booking with
an expired hold. Intention-revealing methods (`confirm`, `cancel`, `expire`) enforce the allowed state
transitions in one place, and factory methods make sure every new object starts valid.

**Kid version:** you press the lift button; you don't move the lift by hand.

### Q26. When do you use a native query instead of JPQL?
**Say this:** When I need a database feature JPQL doesn't support. Here the `tstzrange` type and the
`&&` overlap operator. Writing the condition the same way as the GiST index's definition lets Postgres
use that index. Native queries tie the code to PostgreSQL, which is acceptable because the whole design
already depends on PostgreSQL features.

**Kid version:** speak the local language when the phrasebook doesn't have the word.

### Q27. How do you handle errors consistently in a Spring API?
**Say this:** One `@RestControllerAdvice` that extends `ResponseEntityExceptionHandler`. Every error,
ours or Spring's, becomes an RFC 9457 ProblemDetail with `application/problem+json`, plus a stable
`code` field the client switches on and an `errors` list for validation. Expected errors are typed
exceptions carrying status and code; unexpected ones are logged in full and returned as a generic 500.

**Kid version:** one complaints desk for the whole mall, and every complaint uses the same form.

### Q28. Why add a `code` when there's already a status and a `detail`?
**Say this:** Status is too coarse: 409 can mean slot taken, wrong booking state or a concurrent edit,
and the UI reacts differently to each. `detail` is for humans and may be reworded or translated.
A stable code like `SLOT_TAKEN` is a contract the frontend and tests can rely on.

**Kid version:** a doctor's diagnosis code, not just "you're sick".

### Q29. Why must a 500 response hide the exception message?
**Say this:** Exception messages and stack traces can contain SQL, table and constraint names, file
paths or even data, which helps attackers map the system. The client gets a generic message; the full
exception goes to server logs where only we can see it. The test checks that a secret in the exception
message never appears in the response.

**Kid version:** tell the customer "sorry", tell the manager what really broke.

### Q30. Where should validation happen: controller, entity or database?
**Say this:** All three, for different reasons. `@Valid` at the boundary rejects bad input early with
clear messages. Entity factory methods keep invariants in Java, so services can't build invalid
objects. Database constraints are the final guarantee that holds even when code has bugs or multiple
services write to the same table. That's defence in depth.

**Kid version:** a ticket check at the gate, a seat number on your ticket, and a seat that physically
fits only one person.

### Q31. 400 vs 409 vs 422?
**Say this:** 400 means the request is malformed or breaks field rules. 409 means the request is valid
but conflicts with the current state, like a slot already taken. 422 means the request is well-formed
but can't be processed as sent; we use it when an idempotency key is reused with a different body.

**Kid version:** 400 = form filled wrongly; 409 = form fine but the seat is gone; 422 = same receipt
number used for a different order.

### Q32. How does JWT authentication work in your app?
**Say this:** At login the server checks the BCrypt hash and issues a JWT signed with HS256, containing
`iss`, `sub` (user id), `iat`, `exp` (1 hour) and `roles`. The client sends it as
`Authorization: Bearer <token>`. Spring Security's resource-server filter verifies the signature,
algorithm, expiry and issuer on every request, then turns `roles` into `ROLE_*` authorities. The server
stores no session, so any instance can verify any token.

**Kid version:** a stamped wristband the guards check at every door.

### Q33. Is a JWT encrypted? Can a user change their role in it?
**Say this:** A signed JWT (JWS) is only Base64url-encoded, so anyone can read the payload, which is why
no secrets go in it. Users can't change it: the signature is an HMAC over header and payload with a
server secret, so any change breaks verification and the request gets 401. In the demo, changing
`CUSTOMER` to `OWNER` gave 401.

**Kid version:** anyone can read the wristband; nobody can fake the stamp.

### Q34. Why BCrypt and not SHA-256 for passwords?
**Say this:** SHA-256 is designed to be fast, so an attacker with a leaked database can try billions of
guesses per second. BCrypt is deliberately slow with a tunable cost factor and has a built-in random salt,
so equal passwords produce different hashes and pre-computed tables don't work. The `{bcrypt}` prefix
from Spring's delegating encoder lets us upgrade algorithms later.

**Kid version:** a lock that takes one second to try each key: fine for you, hopeless for a thief with a
million keys.

### Q35. 401 vs 403?
**Say this:** 401 Unauthorized really means "unauthenticated": no token, or a bad, expired or foreign one.
It comes with a `WWW-Authenticate: Bearer` header. 403 Forbidden means the caller is identified but not
allowed, like a customer calling a barber-only endpoint.

**Kid version:** 401 = "show me your ID"; 403 = "I know who you are, and you can't come in".

### Q36. How do you stop someone registering as an OWNER?
**Say this:** The register request has no role field; the service always creates a CUSTOMER. Unknown JSON
fields are ignored, and a test sends `"role": "OWNER"` to prove the account is still a CUSTOMER.
Identity and role always come from the verified token, never from request data. Barber and owner
accounts are created by seed data or by an owner.

**Kid version:** you can't write "teacher" on your own ID card.

### Q37. What are the downsides of stateless JWTs, and how would you handle logout?
**Say this:** A JWT stays valid until it expires, so you can't instantly revoke it. We keep access tokens
short (1 hour). In production I'd add refresh tokens that are stored server-side and can be revoked,
or a small deny-list of token IDs in Redis checked on each request. Logout on the client just deletes
the token.

**Kid version:** a day pass can't be torn up remotely, so make the pass last only an hour.

### Q38. Why is CSRF protection disabled?
**Say this:** CSRF abuses credentials that the browser attaches automatically, like session cookies.
Our API uses no cookies: the client must put the token in the `Authorization` header itself, and another
website can't make the browser do that. If we ever moved the token into a cookie, CSRF protection would
have to come back.

**Kid version:** a trick that only works on doors that open by themselves; ours need a key you hand over
each time.

### Q39. How do you prevent user enumeration on login?
**Say this:** Wrong password and unknown email return the same 401 and the same message. For unknown
emails we still run one BCrypt check against a dummy hash, so the response time is the same and timing
doesn't reveal which emails have accounts.

**Kid version:** the guard says "sorry, can't let you in" in the same voice and the same time,
whether you're not on the list or gave the wrong password.

### Q40. Why separate controller, service and repository?
**Say this:** Each layer has one responsibility. The controller handles HTTP: URLs, validation, status
codes and JSON. The service holds business rules and transaction boundaries. The repository talks to the
database. That keeps rules out of controllers, lets me unit-test services without HTTP, and lets the
same service be called from a controller, a scheduler or a message listener.

**Kid version:** waiter, chef, storeroom.

### Q41. Why return DTOs instead of entities from the API?
**Say this:** Entities carry internal fields, like the password hash or the barber's user id, and their
shape follows the database. DTOs are an explicit contract: I choose exactly what's exposed, the API stays
stable when the schema changes, and there's no risk of lazy-loading or accidental leaks during JSON
serialisation.

**Kid version:** the menu, not the kitchen inventory.

### Q42. How do you seed demo data safely?
**Say this:** A seeder that runs only under the `dev` profile, so it never runs in production. It's
idempotent: it does nothing if data already exists. Demo passwords come from an environment variable and
are BCrypt-hashed like real ones; nothing secret is in code.

**Kid version:** set up the practice pitch only on practice days, never twice, and don't write the
locker code on the wall.

### Q43. A test passes alone but fails when run with others. What do you check?
**Say this:** Shared state between tests. Usually data one test committed and didn't clean, a static
or cached value, or a shared clock. Tests that commit must clean before and after themselves; tests that
roll back must not assume other tests cleaned up. I reproduce by running the suite in the failing order
and look at which test ran just before.

**Kid version:** someone left their toys on the table before you came in.

### Q44. Role checks vs ownership checks: why do you need both?
**Say this:** The role check answers "may this kind of user call this operation", so customers can't edit
schedules at all. It says nothing about which barber. Without an ownership check, any barber could edit
every barber's schedule by changing the id in the URL. That's IDOR, or broken object-level authorization,
the top OWASP API risk. My policy looks up the barber's real owner in the database and compares it with
the user id from the verified token: barbers only themselves, owners only barbers in shops they own.

**Kid version:** "staff only" on the corridor, plus a personal key for each locker.

### Q45. Why do you return 404 instead of 403 when a shift belongs to another barber?
**Say this:** Arjun passed the ownership check for his own barber id, but the shift id in the URL belongs
to Bala. Saying 403 would confirm that the shift exists. 404 treats it as "not found under your barber",
which leaks nothing. For the barber itself I return 403, because barbers are public in the shop listing
anyway.

**Kid version:** "there's no such locker in your row", not "that's Bala's locker".

### Q46. Where do the two sides of an authorization comparison come from?
**Say this:** One side from a source the caller can't influence, the verified JWT subject, and the other
from an authoritative lookup, the barber and shop rows in the database. Comparing two values from the
request, like a `userId` field and a `barberId` path, proves nothing, because the attacker controls both.

**Kid version:** check the ID card against the school's own list, not against a note the student wrote.

### Q47. What HTTP status and headers do you return for create, update and delete?
**Say this:** POST returns 201 Created with a `Location` header pointing at the new resource and the
created body. PUT returns 200 with the updated body. DELETE returns 204 No Content, and deleting again
returns 404. Validation errors are 400, overlap conflicts are 409.

**Kid version:** "made it, here's where it lives", "changed it", "it's gone".

### Q48. Your shift-overlap check is "check then save". Isn't that the race you warned about?
**Say this:** Yes, it can race in theory. I accepted it for schedules because only one barber and their
owner edit a given schedule, concurrent edits are rare, and the worst case is two overlapping shifts that
the slot engine merges anyway. Bookings are many customers competing for the same slot, so they're
protected by the database exclusion constraint. Choosing where to pay for a strong guarantee is a design
decision.

**Kid version:** a lock on the front door, not on the biscuit tin.

### Q49. How does the slot engine work, and what's its complexity? (spec question)
**Say this:** For one barber and day, I convert the shifts to instants in the shop's time zone, collect
breaks, time off and active bookings as busy intervals, sort and merge them, then subtract them from the
shifts in a single two-pointer sweep to get free gaps. In each gap I emit every 15-minute grid point where
start plus service duration still fits, skipping anything before now. Sorting is O(n log n), merge and
sweep are O(n), and emitting is O(k) for k slots, so O(n log n + k) overall, versus O(c times n) for
checking every candidate against every busy block.

**Kid version:** colour in the busy parts of a timeline, then read off the empty stretches.

### Q50. How does it stay fast in production?
**Say this:** The algorithm is near-linear in the number of busy blocks, which is small per barber per day.
The real cost is I/O, so I load each kind of busy data for the day once, with indexed range queries: the
bookings query matches the GiST index behind the exclusion constraint. If needed at scale, I'd cache the
computed slot list for a few seconds per barber, day and service, and invalidate on booking changes.

**Kid version:** fetch everything you need from the shop in one trip, then do the maths on the kitchen table.

### Q51. Why is the calculator a pure function?
**Say this:** It takes everything as input, including the current time, and touches no database, clock or
framework. That makes it deterministic and fast to test: 27 edge-case tests run in under a tenth of a
second. The service layer does the I/O and calls it. It's also easy to reuse, for example for the waitlist.

**Kid version:** a calculator doesn't need to know what day it is unless you type it in.

### Q52. How do you handle time zones and daylight saving?
**Say this:** Bookings are stored as UTC instants. Shifts are wall-clock local times, because "9 a.m.
every Monday" is local. I convert with `ZonedDateTime.of(date, time, shopZone)`, which applies the right
offset for that date, including DST jumps. A test checks that a 09:00 London shift on the DST-change day
becomes 08:00 UTC.

**Kid version:** keep one world clock for the records, and translate to the shop's clock only when you
need its local hours.

### Q53. Why the "touching is OK" rule everywhere?
**Say this:** All intervals are half-open, `[start, end)`. A booking ending at 10:30 and one starting at
10:30 don't share any moment, so back-to-back appointments work. The same rule holds in Java
(`a.start < b.end && b.start < a.end`) and in Postgres (`tstzrange '[)'` with `&&`), so the slot engine
and the exclusion constraint always agree.

**Kid version:** one person stands up at 10:30 and the next sits down at 10:30.

### Q54. Walk me through what happens when a customer asks for free slots.
**Say this:** The request `GET /barbers/{id}/slots?serviceId&date` passes the JWT filter. The service
loads the active barber, checks the service belongs to the barber's shop, reads the shop's time zone,
turns the local date into a UTC window from local midnight to the next local midnight, and loads that
weekday's shifts and breaks plus any time off and HELD or CONFIRMED bookings overlapping the window,
using range queries. A pure calculator merges the busy blocks, sweeps the shifts and returns 15-minute
starts where the service fits. The response is UTC instants plus the shop's time zone for display.

**Kid version:** collect the diaries, do the sums, send back the list.

### Q55. Why return UTC instants and a time zone, not local times?
**Say this:** UTC instants are unambiguous: they mean the same moment for every client and match what's
stored and what the hold endpoint will accept. The time zone tells the UI how to display them in the
shop's local time. Sending only local strings would break for a customer in another time zone, and on
DST days some local times occur twice or not at all.

**Kid version:** send the world-clock time and the shop's city; anyone can work out the shop clock.

### Q56. Isn't showing slots and then booking them a race?
**Say this:** Yes, the slot list is only a snapshot; another customer can take a slot a second later.
That's fine because the list is a hint, not a guarantee. The guarantee is at write time: the hold insert
hits the exclusion constraint and the loser gets a 409 `SLOT_TAKEN`, and the UI refreshes the slots.

**Kid version:** the cinema website shows free seats, but the seat is only yours when the ticket prints.

### Q57. Why doesn't "check if the slot is free, then insert" work under load? (spec question)
**Say this:** Under Postgres's default READ COMMITTED isolation, each query sees only committed data. Two
requests can both run the "is it free?" SELECT before either has committed its INSERT, both see "free",
and both insert. The check was true when it ran but stale when it was used: a time-of-check to
time-of-use race. More servers and threads make it more likely. A Java `synchronized` block doesn't help
across multiple instances. The fix has to be at the database: here an exclusion constraint, so the second
insert waits for the first and then fails with 23P01, which we return as 409.

**Kid version:** two kids both see the swing is empty and both run for it.

### Q58. What happens inside Postgres when two overlapping inserts arrive together?
**Say this:** The exclusion constraint's GiST index finds the other transaction's uncommitted row and the
second insert blocks until the first transaction finishes. If the first commits, the second gets an
exclusion violation; if it rolls back, the second succeeds. So exactly one wins, with no retries and no
lost slots.

**Kid version:** the teacher holds the second kid back until the first sits down or walks away.

### Q59. Couldn't you just use SERIALIZABLE isolation instead?
**Say this:** SERIALIZABLE would detect the conflict, but by failing one transaction with a serialization
error (40001) that the app must catch and retry, and it adds overhead to every transaction. It also only
protects code paths that run at that level. The exclusion constraint states the actual business rule
once, in the schema, for every writer, and fails immediately with a clear error.

**Kid version:** instead of replaying the whole game when two moves clash, just have one rule nobody can break.

### Q60. Why set the Redis key after commit, and what if Redis is down?
**Say this:** The key is published from a `@TransactionalEventListener(AFTER_COMMIT)`, so a rolled-back
insert never leaves a timer behind. If Redis is down, the listener logs a warning and the hold still
succeeds, because the database row with `hold_expires_at` is the source of truth and the sweeper will
expire it. Short Redis timeouts (500 ms) keep that failure cheap, and the readiness health check ignores
Redis so the platform doesn't restart a working app.

**Kid version:** only set the kitchen timer once the order is really written in the book; if the timer is
broken, the manager still checks the clock.

### Q61. How do you enforce "max 2 active holds per customer" safely?
**Say this:** Counting and then inserting is another check-then-act race, for example a double-click.
So inside the transaction I lock the customer's own row with `SELECT ... FOR UPDATE` first. A second
request from the same customer waits until the first commits, then counts correctly. It only serialises
one customer's requests, never other customers'. Expired-but-not-yet-swept holds don't count.

**Kid version:** one person at a time at your own locker.

### Q62. Why does a failed hold "use up" a booking id?
**Say this:** The INSERT takes the next value from the identity sequence before the constraint rejects it,
and sequences never give values back on rollback. Gaps in ids are normal and harmless.

**Kid version:** the token machine again.

### Q63. How did you prove there are no double bookings under concurrency?
**Say this:** An integration test with Testcontainers sends 1,000 hold requests from 1,000 different
customers for the same barber and time, each on its own virtual thread, released together by a latch,
over real HTTP to the running app and a real Postgres. It asserts exactly one 201 and 999 409 SLOT_TAKEN,
one active row, and zero overlapping pairs using an independent SQL self-join with `&&`. It passed five
runs out of five: zero double bookings in 5,000 attempts.

**Kid version:** a thousand kids run for one swing at the same second; check exactly one is on it.

### Q64. Tell me about a bug you found under load. (behavioural question)
**Say this:** My first 1,000-request run never double-booked, but it produced hundreds of 500s. The logs
showed `40P01 deadlock detected`: concurrent clashing inserts deadlock inside the exclusion constraint
check, because each waits on the other's uncommitted index entry. Each deadlock took a second to resolve
and held connections, so the pool of 10 drained and requests timed out. I fixed it with a per-barber
transaction-scoped advisory lock before the insert, so same-barber writers take turns, kept the constraint
as the real guarantee, and mapped any remaining lock failures to a retryable 409. After that: zero
deadlocks and zero errors across five runs.

**Kid version:** the lock on the door worked, but people jammed in the doorway; I added a queue.

### Q65. What is a deadlock and how do you avoid one?
**Say this:** Two or more transactions each wait for a lock the other holds, so none can proceed. The
database detects it and aborts one. You avoid it by taking locks in a consistent order, keeping
transactions short, and serialising known hot spots explicitly. Here, holds always take the customer row
lock first and then the barber advisory lock.

**Kid version:** two cars at a narrow bridge, each waiting for the other to back up.

### Q66. Doesn't the advisory lock make the exclusion constraint pointless?
**Say this:** No. The lock is an app convention: only code that remembers to take it is serialised. The
constraint is enforced by the database on every write from every path, including SQL run by hand. The
lock fixes how we fail (fast and clean instead of deadlocks); the constraint guarantees that we never fail
wrong (no double booking).

**Kid version:** the queue keeps the doorway tidy; the lock on the door is what actually keeps people out.

### Q67. Why virtual threads and a latch in the test?
**Say this:** Virtual threads are cheap, so each of the 1,000 requests gets its own thread without a
large pool. The CountDownLatch acts as a starting gun: every thread builds its request and waits, then one
countDown releases all of them together, maximising contention. A separate `ready` latch makes sure all
threads are waiting before the gun fires.

**Kid version:** everyone on the start line, then one whistle.

### Q68. How do idempotency keys make retries safe? (spec question)
**Say this:** The client sends a unique `Idempotency-Key` per user action and reuses it on retries. A filter
stores the key per user with a SHA-256 hash of method, path and body. The first request does the work and
saves the status, body and headers; a retry with the same key and hash gets the saved response replayed
without running anything. The same key with a different hash is 422, because it's a client bug. Final
outcomes, including 4xx like slot taken, are saved; 5xx and retryable conflicts release the key so a retry
really retries. Keys expire after 24 hours. My test replays one key 100 times and gets one booking and 100
identical responses.

**Kid version:** a cloakroom ticket: hand it in twice, get the same coat once.

### Q69. What happens if two requests with the same key arrive at the same time? (spec question)
**Say this:** Both try `INSERT ... ON CONFLICT DO NOTHING` on the `(user_id, key)` primary key. The
database lets exactly one in. The winner processes the request; the loser reads the row, sees it's still in
progress and returns 409 REQUEST_IN_PROGRESS, and the client retries and then gets the replayed result.
The claim commits immediately so it's visible to the other request. In my test 50 concurrent requests with
one key produced exactly one 201, 49 in-progress responses and one booking.

**Kid version:** two people grab the same ticket number; the machine only prints one ticket.

### Q70. Why does the key belong to a user, and what's in the hash?
**Say this:** Keys are scoped per user so one user can't replay, block or read another user's response by
guessing their key. The hash covers method, path and raw body, so reusing a key for a different endpoint or
different data is detected and rejected with 422 instead of silently returning the wrong response.

**Kid version:** your ticket only works at your own coat hook, and only for the coat you handed in.

### Q71. What if the server crashes in the middle of a request?
**Say this:** The key row stays "in progress" with no response. If the transaction didn't commit, no booking
exists either. After a one-minute in-progress timeout the row counts as abandoned and the next retry
reclaims the key and runs the request. If the work did commit before the crash, the booking exists but no
response was saved; the retry would then hit the exclusion constraint and get 409. That's safe, because
there's still no double booking. A fully exact answer would need the saved response written in the same
transaction as the work.

**Kid version:** if the cloakroom attendant faints mid-ticket, a new attendant takes over after a minute.

### Q72. Why a servlet filter and not code inside the service?
**Say this:** The filter sees the final HTTP response, status, headers and body, including error responses
from the exception handler, so it can store and replay any outcome byte for byte. It's reusable: protecting
another endpoint is one line in its path list. It runs after Spring Security so the user is known, and
before Spring MVC. The downside is it works at HTTP level, so a non-HTTP caller (a message consumer) would
need its own deduplication.

**Kid version:** the cloakroom sits at the door, so it sees everyone coming and going.

### Q73. How do you make sure an expired hold can't be confirmed?
**Say this:** The rule is in the entity: `confirm(now)` requires status HELD and `now` before
`hold_expires_at`, and the database row is the source of truth. So it works even if the Redis expiry event
and the sweeper haven't run yet; a confirm one second late gets 409 HOLD_EXPIRED. If the sweeper expires the
hold at the same moment the customer confirms, `@Version` makes one of the two updates fail, so the booking
ends up in exactly one state.

**Kid version:** the ticket says "valid until 10:05"; the guard reads the clock, not whether the alarm rang.

### Q74. Show me optimistic locking working.
**Say this:** I fired 10 confirms for one hold at the same moment with different idempotency keys. All read
version 0; the first UPDATE with `WHERE version = 0` succeeded and set version 1; the other nine matched no
rows, Hibernate raised an optimistic-lock exception, and the API returned 409 CONCURRENT_UPDATE. The row ended
CONFIRMED at version 1. Late readers that saw CONFIRMED got BOOKING_STATE_CONFLICT instead.

**Kid version:** ten people edit the same doc; only the first save goes through, the rest are told to reload.

### Q75. How do you avoid N+1 queries when listing bookings with names?
**Say this:** Entities store foreign-key ids, so I collect the distinct barber, service and shop ids from the
page of bookings and load each kind with one `findAllById`, then join in memory with maps. That's a fixed four
queries regardless of how many bookings, instead of one per booking per relation. A JOIN query or a projection
would also work; this keeps the entities simple.

**Kid version:** one shopping trip with a list, not a trip per item.

### Q76. Why publish events instead of calling the waitlist directly from cancel?
**Say this:** Cancel shouldn't depend on every feature that cares about a freed slot. Publishing `SlotFreed`
keeps booking code unaware of the waitlist and later the WebSocket notifier. With `@TransactionalEventListener
(AFTER_COMMIT)` listeners only react to changes that really committed, and a failure in a listener can't roll
back the cancel.

**Kid version:** ring a bell when a chair is free; whoever cares comes running.

### Q77. Why have both Redis expiry events and a sweeper? (spec question)
**Say this:** Redis keyspace notifications are pub/sub: fire-and-forget, at most once, not stored. If the app
is restarting or disconnected when the key expires, or Redis restarts and drops keys, or the timer was never
set, that event is gone forever. The database row with `hold_expires_at` is the source of truth, so a sweeper
every 30 seconds queries HELD rows past expiry and expires them. Redis gives about one-second freshness; the
sweeper guarantees correctness within 30 seconds. Both call one idempotent method that re-checks the database,
so running both is safe. I demoed it: with the app stopped, the key expired unheard, and on restart the
sweeper expired the hold immediately.

**Kid version:** the timer rings, but someone also checks the clock regularly.

### Q78. What happens if Redis goes down? (spec question)
**Say this:** Nothing breaks. Holds are still created because the Redis timer is set after commit and failures
are only logged, with 500 ms timeouts. Expiry still happens because the sweeper reads the database. Readiness
ignores Redis, so the platform doesn't restart the app. We only lose speed: holds expire within 30 seconds
instead of about one. When Redis returns, the listener container resubscribes by itself.

**Kid version:** the timer breaks, the manager keeps checking the clock.

### Q79. How do you stop the two paths, or a confirm, from fighting?
**Say this:** Everything goes through `expireIfDue`, which reloads the booking and only acts if it is still
HELD and past `hold_expires_at` by the database's record. The update uses `@Version`, so if a confirm or the
other path changed the row first, our update matches zero rows and we skip it. Each booking is expired in its
own short transaction.

**Kid version:** before you clear a table, look again: maybe someone already sat down.

### Q80. fixedDelay vs fixedRate, and why turn the sweeper off in tests?
**Say this:** fixedDelay waits the interval after a run finishes, so runs never overlap even if one is slow;
fixedRate starts on a fixed clock and can pile up. In tests a background sweep could flip rows mid-test and
make results depend on timing, so tests disable the schedule with a property and call `sweep()` themselves at a
known moment.

**Kid version:** rest 30 seconds after each lap, not "start a lap every 30 seconds whatever happens".

### Q81. Why WebSockets with STOMP instead of polling?
**Say this:** The queue and waitlist need the server to tell clients about changes as they happen. Polling
means every client asks every few seconds, which is slower to notice changes and wastes requests when nothing
changed. A WebSocket keeps one connection open so the server can push. STOMP on top gives simple
publish/subscribe semantics, topics for broadcasts and user destinations for private messages, which Spring
supports out of the box. Server-Sent Events would also work for one-way pushes; STOMP gives us both kinds of
channel with one setup.

**Kid version:** a phone call instead of sending a letter every five seconds asking "anything new?".

### Q82. How do you authenticate a WebSocket connection?
**Say this:** The browser WebSocket API can't set an Authorization header on the handshake, so the handshake
URL is open and the JWT goes in the STOMP CONNECT frame. A channel interceptor verifies it with the same
JwtDecoder as the REST API and attaches the user as the session principal. Every later frame is checked: only
allow-listed subscriptions, no client SEND. The handshake also checks the Origin header so only our web app can
connect. Putting the token in the URL query string is the other common option, but it ends up in logs.

**Kid version:** you show your ID card when you start the call, not on the envelope.

### Q83. How do private messages reach only one user?
**Say this:** The principal's name is the user id from the JWT. `convertAndSendToUser(userId, "/queue/bookings",
...)` goes through Spring's user destination resolver, which maps it to that user's per-session queues. Clients
subscribe to `/user/queue/bookings`, which resolves to their own session only, and the interceptor forbids
subscribing to the internal queues directly. A test checks that Priya never receives Ravi's update.

**Kid version:** a letterbox with your name on it; the post office won't let others open it.

### Q84. How would live updates work with several app instances?
**Say this:** Spring's simple broker is in-memory per instance, so a push on one instance doesn't reach clients
on another. I'd switch to a broker relay to RabbitMQ or ActiveMQ with STOMP, or publish events on Redis pub/sub
and have every instance forward them to its local subscribers. Clients reconnect automatically and reload state
over REST, because pushes are best-effort, not the source of truth.

**Kid version:** one switchboard per building can't connect calls to another building; you need a shared exchange.

### Q85. How does the waitlist work?
**Say this:** Cancels and expiries publish a SlotFreed event. After commit, a listener finds the oldest WAITING
entry for that date whose barber choice matches (this barber or any barber in the shop) and whose service fits
the freed time, locking it with FOR UPDATE SKIP LOCKED. It checks the time still fits the barber's schedule,
takes the per-barber lock and inserts a HELD booking with a 10-minute expiry, so the exclusion constraint still
guards it, then marks the entry OFFERED and pushes a WebSocket message after commit. If the customer confirms,
the entry becomes BOOKED. If not, the hold expires through the normal Redis or sweeper path, which publishes
SlotFreed again, the entry lapses and the next person gets the offer.

**Kid version:** when a seat frees up, the usher calls the next person in line who fits; if they don't come
within ten minutes, the usher calls the next one.

### Q86. What does FOR UPDATE SKIP LOCKED do and why use it here?
**Say this:** It locks the selected row for my transaction, but rows another transaction already locked are
skipped instead of waited for. If two slots free at the same moment, the two offer transactions each pick a
different customer and neither blocks. It's the standard way to build a work queue in Postgres.

**Kid version:** if someone's already holding a kid's hand, pick the next kid.

### Q87. Why does the waitlist run in its own transaction, and why catch all exceptions?
**Say this:** It reacts after the cancel or expiry committed, so it can't be part of that transaction; Spring
requires REQUIRES_NEW for transactional work in an after-commit listener. If the offer fails, for example
because someone grabbed the slot first, the cancel must still succeed for its caller, and an exception thrown
after commit would surface to the caller. So the listener logs and swallows failures, and the lapse and the
offer are separate transactions so one can't undo the other.

**Kid version:** the cancellation is already written in pen; trouble finding the next person mustn't erase it.

### Q88. Could the waitlist offer clash with someone booking the same slot normally?
**Say this:** Yes, both race for the same time. The offer takes the same per-barber advisory lock and inserts
through the same exclusion constraint, so exactly one wins. If the normal customer wins, the offer insert fails
with 23P01, the listener logs "slot was taken" and nothing is offered. No double booking either way.

**Kid version:** the usher and a walk-up customer both reach for the seat; the seat lock decides.

### Q89. How do you estimate walk-in wait times?
**Say this:** For each waiting customer: the time until the earliest on-shift barber is free, plus the total
service minutes of everyone ahead of them divided by the number of active barbers, rounded up to minutes.
A barber's free time is now, or when their current customer's service should end. Example: two barbers, one free
now, queue of 30, 15, 30 minutes gives 0, 15 and 23 minutes. It's an estimate: it assumes work spreads evenly and
ignores booked appointments. A more exact version would simulate the queue with a min-heap of barber free times.

**Kid version:** first open chair, plus everyone ahead shared between the barbers.

### Q90. How do you make sure two walk-ins never get the same ticket number?
**Say this:** Every queue change first locks the shop row with SELECT ... FOR UPDATE, so "max ticket + 1" is
computed by one transaction at a time for that shop, and a unique index on (shop_id, position) is the safety net.
A test fires 20 joins at once and gets tickets 1 to 20 with no duplicates. Pessimistic locking fits here: changes
per shop are infrequent and must be strictly ordered, and other shops are never blocked.

**Kid version:** one ticket machine per shop, and only one person can press it at a time.

### Q91. Why broadcast the whole queue instead of just the change?
**Say this:** Pushes are best-effort; a client can miss one or join late. With full snapshots the latest message
is always the complete truth, so clients never drift and need no merge logic. A shop's queue is small, so the
payload is cheap. For large datasets you'd send deltas with sequence numbers and let clients resync on gaps.

**Kid version:** send a photo of the whole board, not "move token 7 one place".

### Q92. What personal data is exposed on the queue topic?
**Say this:** Only what a shop's waiting-room screen needs: ticket, shortened name like "Ravi K.", service, status,
barber name and estimated wait. No user ids or full names. Subscribing still requires a logged-in user, and the
allow-list only permits shop queue topics and your own private queue.

**Kid version:** the screen says "Ravi K., ticket 3", not Ravi's phone number.

### Q93. Walk me through your Dockerfile.
**Say this:** It's a multi-stage build. The build stage uses a JDK image, copies the pom and Maven wrapper first
and downloads dependencies, so that layer is cached until the pom changes, then copies the source and packages the
jar with a BuildKit cache mount for Maven. The runtime stage is a JRE-only Alpine image that copies just the jar,
creates and switches to a non-root user, listens on all interfaces inside the container, and sizes the heap from
the container memory limit. Tests run outside the image build because they need Docker.

**Kid version:** cook in the big kitchen, serve only the plate.

### Q94. How do the containers find each other, and what's exposed?
**Say this:** Compose puts all services on a private network where they resolve each other by service name, so
the app connects to `postgres:5432` and `redis:6379`. Only ports listed under `ports:` are published, and every one
is bound to 127.0.0.1, so nothing is reachable from other machines. The app waits for healthy databases with
`depends_on: condition: service_healthy`, and its own healthcheck uses the readiness endpoint.

**Kid version:** the rooms talk through inside doors; the only outside doors open to your own house.

### Q95. Why run as a non-root user in the container?
**Say this:** If the app is compromised, the attacker gets the app user's permissions, not root, which limits what
they can do inside the container and makes escaping it harder. The app needs nothing that requires root: it
listens on port 8080 and only reads its jar.

**Kid version:** give the visitor a guest pass, not the master key.

### Q96. How does a new developer start the project?
**Say this:** Clone, run `scripts/init-env.sh` to create `.env` with random secrets, then `docker compose up -d
--build`. Flyway migrates the empty database and the dev profile seeds demo shops and accounts. I verified this
from a clean copy containing only committed files: everything became healthy and the demo login worked.

**Kid version:** two commands and the shop opens.

### Q97. How did you load test it, and what do p95 and p99 mean?
**Say this:** With k6, mixed traffic: slot lookups across 50 barbers and 30 days, with one in five iterations
holding and confirming a slot. A constant arrival rate of 100 iterations per second for two minutes after a
20-second warm-up, against the Docker Compose stack, three runs, reporting the median. p95 is the latency that 95%
of requests beat; p99 is the slow tail. I report percentiles rather than averages because averages hide slow
requests. Median of three runs: p50 2.5 ms, p95 4.8 ms, p99 6.0 ms at a sustained ~140 requests per second with
zero errors; holds are the slowest at about 6 ms p95 because they take two locks and write through the exclusion
constraint. That rate is the load I applied, not a measured maximum, and everything ran on one laptop.

**Kid version:** a robot crowd at a steady pace, and you report how long almost everyone waited.

### Q98. Open vs closed load model?
**Say this:** In a closed model, a fixed number of virtual users loop as fast as the server answers, so when the
server slows down the load drops too, which hides problems. In an open model, like k6's constant-arrival-rate, new
requests arrive at a set rate regardless, as real traffic does, so you see queueing and latency honestly at a known
throughput.

**Kid version:** customers arrive at the door on their schedule, not only when a chair frees up.

### Q99. How does the frontend use idempotency keys?
**Say this:** Each user action gets one UUID: one per tap on a slot, one per Confirm press, kept in component state.
If the network fails with no response, the client retries once with the same key, and a double-click reuses it too,
so the server performs the action at most once and the retry receives the saved response. If the server did answer,
even with an error, the client doesn't retry blindly; it reacts to the error code.

**Kid version:** the same cloakroom ticket, whether you ask once or twice.

### Q100. Why a dev proxy instead of enabling CORS?
**Say this:** The Vite dev server forwards /api and /ws to the backend, so the browser sees one origin and no CORS
rules apply. In production the same is done by serving the built files and proxying the API from one host. That
keeps the backend's security config smaller: no allowed-origins list for REST, only the WebSocket origin check.

**Kid version:** one front desk that passes your request to the back office.

### Q101. Where do you keep the JWT in the browser, and what are the risks?
**Say this:** In sessionStorage, so it survives a refresh and disappears when the tab closes. The risk is XSS, since
page scripts can read it; React escapes output by default and we never inject raw HTML. The alternative, an httpOnly
cookie, hides the token from scripts but is sent automatically, which brings back CSRF and needs CSRF tokens.
Short-lived tokens (one hour) limit the damage either way.

**Kid version:** keep the key in your pocket for today only, and don't let strangers into your pocket.

### Q102. How does the browser get live updates, and what happens if the connection drops?
**Say this:** One STOMP-over-WebSocket connection per tab using @stomp/stompjs, with the JWT in the CONNECT frame.
Components subscribe through a hook that unsubscribes on unmount. The client reconnects automatically and
re-subscribes every active destination after each reconnect, because a new session has no memory of old
subscriptions. Pages always load state over REST, and the queue topic sends full snapshots, so a missed message is
repaired by the next one or by a reload.

**Kid version:** if the phone line drops, redial and tell the switchboard again which channels you listen to.

### Q103. Why did you add a /staff/me endpoint instead of letting the dashboard send a barber id?
**Say this:** The dashboard needs to know which barber or shops belong to the logged-in user. Deriving that on the
server from the token's user id means the client never chooses whose data it gets, which is the same trusted-source
rule as the ownership checks. Every dashboard call is still authorised again on the server anyway.

**Kid version:** ask the office "which locker is mine?", don't pick one and hope.

### Q104. How would you scale this to 10,000 shops?
**Say this:** First measure: a ramping-arrival load test to find the saturation point and which resource gives out
first. The app is stateless (JWT), so run several instances behind a load balancer, and switch the in-memory STOMP
broker to a broker relay such as RabbitMQ so pushes reach every instance. Slot lists are read far more than written,
so cache them briefly per barber and day, evict on any booking change, and serve reads from replicas. Writes stay on
the primary because that's where the exclusion constraint lives. Contention doesn't grow with shop count, since the
advisory lock is per barber. If one primary isn't enough, partition or shard bookings by shop id: every booking
query already includes the barber, so none needs to cross shards. Archive old bookings so the GiST index stays small.
**Kid version:** more shops means more cashiers (app instances) and a notice board everyone can read (cache and
replicas), but each barber still keeps one appointment book, so they never fight over pages.

### Q105. Why put nginx in front of the React app instead of letting Spring Boot serve it?
**Say this:** nginx is built for static files (caching, compression, many idle connections) and gives the browser
a single origin: it serves `/` and forwards `/api/` and `/ws` to the app. One origin means no CORS, and the
frontend and backend can be built, deployed and scaled separately. Serving the files from Spring Boot would also
work and is simpler, but it couples the two release cycles and spends app threads on static files.
**Kid version:** a receptionist at the front door hands out leaflets and walks real questions back to the office.

### Q106. What does your Content-Security-Policy do?
**Say this:** It tells the browser which sources it may load from. `script-src 'self'` means only scripts from our
own origin run, so injected inline scripts are blocked. That's the main defence for a token kept in sessionStorage.
`connect-src 'self' ws: wss:` allows fetch and WebSocket calls to us. `frame-ancestors 'none'` (plus
`X-Frame-Options: DENY`) stops other sites from framing us for clickjacking. It works without `'unsafe-inline'`
because the Vite build emits only external JS and CSS files.
**Kid version:** a guest list at the door: only people from our house may come in and talk.

### Q107. You added a Cache-Control header to one location and lost your security headers. Why?
**Say this:** nginx `add_header` directives are inherited from the outer level only when the current level
defines none. Adding any `add_header` in a location replaces the whole inherited set. The fix is a shared snippet
that is included at the server level and in every location that adds its own headers, and then checking the
headers on a real asset response rather than only on `/`.
**Kid version:** if you write your own rules on your page, the teacher's rules on the front page stop applying
to you, unless you copy them in.

### Q108. Why does the web container listen on 8080 and not 80?
**Say this:** It runs as the unprivileged `nginx` user. On Linux, ports below 1024 need root (or a capability), so
a non-root server uses a high port. Compose maps host `127.0.0.1:3000` to container 8080. Running as non-root means
a bug in nginx gives an attacker an ordinary user inside the container, not root.
**Kid version:** the small doors (low numbers) are only for grown-ups; the helper uses a big-number door.

### Q109. Your shop list shows "open now" and prices for every shop. How do you avoid N+1 queries?
**Say this:** Load all shops, then fetch their barbers and services with one `IN (...)` query each, and today's shifts
and breaks with one query per distinct shop-local weekday (usually one). Group the rows in memory by shop and barber.
That is a constant 5 to 6 queries whether there are 2 shops or 2,000, instead of several per shop.
**Kid version:** ask the office for everyone's timetable at once, instead of phoning each shop.

### Q110. How did you add 14 shops to a database that already had 2, without breaking anything?
**Say this:** The seeder is idempotent and additive: it matches existing rows by natural keys (shop name, email,
barber's account, service name within a shop) and only inserts what's missing, filling empty details but never
overwriting. Schema changes go through a Flyway migration with nullable columns, so old rows stay valid.
Existing ids and bookings are untouched, and a test proves the upgrade path.
**Kid version:** add the missing stickers to the album; never peel off the ones already there.

### Q111. How do you give each shop its own colour under a strict CSP?
**Say this:** The CSP forbids inline styles, so the colour is a CSS class chosen from the shop id (`id % 8`), with
the gradient defined in the stylesheet. Dynamic SVG values (the countdown) use attributes, which CSP doesn't treat
as inline styles.
**Kid version:** instead of painting each door by hand, give each door a numbered paint tin.

---

## Part 5: Coming up (answers added as we build them)

These are the big questions from the project spec. Each gets its own answer when we reach its step.

- ~~Why doesn't "check if the slot is free, then insert" work under load?~~ Answered: Q57, Q58
- ~~What happens if Redis goes down?~~ Answered: Q60 (holds), Q78 (expiry)
- ~~Why is the exclusion constraint the real guarantee? What do the GiST index and `&&` do?~~ Answered: Q13, Q14
- ~~How do idempotency keys make retries safe? What if two requests with the same key arrive together?~~ Answered: Q68, Q69
- ~~Why have both Redis expiry events and a sweeper?~~ Answered: Q77
- ~~How does the slot engine stay fast? What's its complexity?~~ Answered: Q49, Q50
- ~~How would you scale this to 10,000 shops?~~ Answered: Q104
