# Job Management Platform: Build Plan (7 weeks + 1 buffer week)

This is the master plan. It tells you **what** to build and **in what order**, and how to know each step is finished. It never gives you code: you write all of it.

**Started:** Sunday 6 December 2026 · **Target `v1.0`:** Saturday 23 January 2027 · **Buffer week until:** Saturday 30 January 2027 · **Pace:** 2–3 hours a day.

> **Why there is no Week 1 any more:** the original Week 1 was a core-Java console app (console menu, CSV file storage, a thread-safety exercise). On 2026-12-06 we decided to skip it and start the real project straight away. The parts the real project needs (entity, repository, service, exceptions, JUnit) are folded into **Week 2**, and the Java theory becomes reading + interview questions. Week numbers 2–8 are kept as they were so `ARCHITECTURE.md` and `API_CONTRACTS.md` still match.

- `GUIDE.md` = the old Week 1 guide. Only its **Steps 1–3** are still used (in Week 2, days 1–2); ignore Steps 4–6.
- `PLAN.md` (this file) = the whole journey, Weeks 2–8, up to a live hosted API.
- `API_CONTRACTS.md` = every endpoint and event: request, response, rules, errors, who can call it.
- `ARCHITECTURE.md` = how the parts fit together: components, layers, packages, tables, flows, security, caching, events, deployment, and the design decisions (D1–D15). Each week below names the sections it builds.
- **Keep the three in sync:** if what you build differs from the design, change `ARCHITECTURE.md` / `API_CONTRACTS.md` first, then the code.
- At the start of each new week, ask Claude: **"write the detailed guide for Week N"** to get a `GUIDE.md`-style breakdown for that week.

---

## 0. Setup ✅ (completed 2026-12-03)

### Repository
- Local git repo on branch `main`, first commit `143e8cd`.
- GitHub (public): https://github.com/BhawnaSingh3010/job-management-platform
- Logged in with `gh` over HTTPS, so `git push` needs no password.
- Daily save: `git add .` → `git commit -m "..."` → `git push`.

### Tools installed and verified
| Week | Tool | Version / status |
|---|---|---|
| 1 | JDK | 21.0.8 ✅ |
| 1 | Maven | 3.9.11 ✅ |
| 1 | Git + GitHub CLI | 2.48.1 / 2.103.3 ✅ |
| 2 | Postman (app + VS Code extension) | ✅ |
| 2 | VS Code: Java pack, Spring Boot pack, YAML, GitLens | ✅ |
| 3 | PostgreSQL | Docker image `postgres:17-alpine` ✅ (test-ran `SELECT version();`) |
| 3 | SQLTools + PostgreSQL driver (VS Code) | ✅ |
| 4 | Redis | Docker image `redis:7-alpine` ✅ |
| 5 | Kafka | Docker image `apache/kafka:latest` ✅ |
| 6 | WSL2 + Ubuntu (user `bhawnasingh`) | ✅ |
| 6 | Docker Desktop (WSL integration on for Ubuntu) | 29.x ✅ |
| 6 | VS Code: WSL, Containers | ✅ |
| 7 | AWS CLI | 2.43.2 ✅ (**create the AWS account in Week 7, not before**) |
| 8 | kubectl / kind | 1.36 / 0.33.0 ✅ |

### Useful commands you learned today
| Command | What it does |
|---|---|
| `gh auth status` | Am I logged in to GitHub? |
| `git config --global --list` | Show my git name, email, default branch |
| `docker ps` / `docker ps -a` | Running containers / all containers |
| `docker images` | Downloaded images |
| `docker run -d --name X -e VAR=val -p 5432:5432 image` | Start a container in the background |
| `docker exec -it X psql -U postgres` | Open a SQL prompt inside the Postgres container |
| `docker stop X` / `docker rm X` | Stop / delete a container (the image stays) |

### Gotchas we hit (and fixes)
- **`wsl: command not found`**: you were inside Ubuntu. Use `wsl.exe ...`, or `exit` back to PowerShell.
- **Docker "permission denied" in Ubuntu**: the session was opened before WSL integration. `exit`, then `wsl` again (or `wsl --shutdown`).
- **`aws` not recognized after install**: VS Code keeps the old PATH. Restart VS Code fully.
- Docker Desktop must be **running** (Engine running) before any `docker` command works.

1. **Daily rhythm (2–3 hours, Sunday to Friday):** about 30 minutes reading, then 1.5–2 hours building, then 15 minutes on interview questions and a commit. **Saturday** is the buffer day: finish what slipped, ask Claude to review the week, tag the milestone. No new topics on Saturday.
2. **How to use Claude while learning:**
   - "explain X with an example" when you're learning a concept
   - "give me a hint for step N" when you're stuck for more than 20 minutes. Ask for a hint, not the answer.
   - "review step N" when you're done, to get senior-developer feedback on your code
   - "quiz me on week N" at the end of each week

---

## 1. What you are building

### The product, in one paragraph
Employers post jobs. Candidates search jobs, upload a resume, and apply. Employers review applications and move them through stages. Candidates get notified when something changes. Admins manage users. Everything runs as a secured REST API, deployed on AWS, and redeploys automatically on every push.

### Roles
| Role | Can do |
|---|---|
| **CANDIDATE** | Register, search/filter jobs, upload resume, apply, see own applications |
| **EMPLOYER** | Create/edit/publish/close own jobs, see applications to own jobs, change application status |
| **ADMIN** | Everything, plus manage users |

### Domain model (design it yourself, then compare with `ARCHITECTURE.md` section 5)
| Entity | Key fields | Relationships | Week |
|---|---|---|---|
| **User** | id, name, email (unique, lower-case), passwordHash, role, createdAt, updatedAt | one employer has many Jobs; one candidate has many Applications | 3 |
| **Job** | id, employerId, title, description, company, location, salaryMin/Max (whole numbers), currency, status (DRAFT/OPEN/CLOSED), createdAt, updatedAt, version | belongs to one employer; has many Applications | 2 → 3 |
| **Application** | id, jobId, candidateId, resumeId, status (APPLIED → REVIEWING → INTERVIEW → OFFERED / REJECTED), coverLetter, appliedAt, updatedAt, version | belongs to one Job and one Candidate; a candidate can apply **once** per job | 3 |
| **Resume** | id, userId, storageKey, fileName, sizeBytes, current, uploadedAt | one user has many; at most one `current`; an application keeps the one it was sent with | 3 (local disk), 7 (S3) |
| **RefreshToken** | id, userId, tokenHash, expiresAt, revoked | one user has many | 4 |
| **OutboxEvent** | id (= eventId), aggregateId, eventType, payload (jsonb), createdAt, publishedAt | written in the same transaction as the application change | 5 |
| **Notification** | id, userId, type, message, read, createdAt | owned by notification-service (own schema, no cross-service FK) | 5 |
| **ProcessedEvent** | eventId (PK), processedAt | makes the consumer idempotent | 5 |

### API surface (the endpoints you'll build by the end)
| Area | Endpoints (method and path) |
|---|---|
| Auth | `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/refresh`, `GET /api/me` |
| Jobs | `GET /api/jobs` (search, filter, page, sort), `GET /api/jobs/{id}`, `POST /api/jobs`, `PUT /api/jobs/{id}`, `PATCH /api/jobs/{id}/status`, `DELETE /api/jobs/{id}` |
| Applications | `POST /api/jobs/{id}/applications`, `GET /api/me/applications`, `GET /api/jobs/{id}/applications`, `PATCH /api/applications/{id}/status` |
| Files | `POST /api/me/resume` (local disk, then S3), `GET /api/applications/{id}/resume` (pre-signed download link) |
| Admin | `GET /api/admin/users`, `PATCH /api/admin/users/{id}/role` |
| Notifications | `GET /api/me/notifications`, `PATCH /api/me/notifications/{id}/read` (notification-service) |
| Ops | `/actuator/health` (+ `/liveness`, `/readiness`), `/actuator/metrics`, `/actuator/prometheus` |

### Final architecture (Week 8)
Full detail, diagrams and reasons are in **`ARCHITECTURE.md`**. In short:
```
Client (Postman / a simple frontend later)
   │ HTTPS + JWT
   ▼
AWS Application Load Balancer
   │
   ▼
job-api (Spring Boot, ECS Fargate)
   filters → controllers → services → repositories
   │            │              │              │
   ▼            ▼              ▼              ▼
RDS Postgres   Redis          S3            outbox table ──(relay)──► Kafka "application-events"
(users, jobs,  (cache, rate   (resumes,                                    │   (+ .DLT)
 applications,  limit; off     pre-signed                                 ▼
 outbox)        on AWS)        URLs)                notification-service (idempotent consumer)
                                                           └─► Postgres schema "notification"
```
**Style:** a modular monolith (job-api) plus one event-driven service. Services never call each other over HTTP; they only exchange Kafka events (`ARCHITECTURE.md` D1, D8).

---

## 2. Schedule, milestones and progress

### Calendar (weeks run Sunday → Saturday; Saturday = buffer day)
| Week | Dates | Focus | Tag at the end | Status |
|---|---|---|---|---|
| 2 | Sun 6 Dec – Sat 12 Dec 2026 | Java essentials + Spring Boot REST API | `v0.2-rest-api` | 🟡 in progress |
| 3 | Sun 13 Dec – Sat 19 Dec | PostgreSQL, JPA, users, applications, resumes on disk | `v0.3-postgres` | 🔲 |
| 4 | Sun 20 Dec – Sat 26 Dec ⚠️ Fri 25 = Christmas | Security (JWT), tests, Redis | `v0.4-secure` | 🔲 |
| 5 | Sun 27 Dec – Sat 2 Jan 2027 ⚠️ Fri 1 = New Year | Kafka, outbox, notification-service | `v0.5-events` | 🔲 |
| 6 | Sun 3 Jan – Sat 9 Jan | Linux + Docker Compose | `v0.6-docker` | 🔲 |
| 7 | Sun 10 Jan – Sat 16 Jan | AWS (live URL) | `v0.7-aws` | 🔲 |
| 8 | Sun 17 Jan – Sat 23 Jan | CI/CD, monitoring, Kubernetes | `v1.0` 🎉 | 🔲 |
| Buffer | Sun 24 Jan – Sat 30 Jan | Catch up, README, portfolio, demo video, mock interviews | — | 🔲 |

Weeks 4 and 5 are the heaviest and each loses a day to a holiday. If they slip, use the buffer week rather than rushing them: security and tests are on the "never cut" list (section 4).

### What works at each tag
| Tag | What works |
|---|---|
| `v0.2-rest-api` | Job CRUD + status changes over HTTP, validation, standard errors, in-memory storage, unit tests |
| `v0.3-postgres` | Real database, migrations, relationships, applications, search with indexes, resume upload to disk |
| `v0.4-secure` | JWT login, roles + ownership, caching, rate limiting, 30+ tests |
| `v0.5-events` | Second service, outbox + Kafka notifications |
| `v0.6-docker` | Whole system starts with one `docker compose up` |
| `v0.7-aws` | Live public URL on AWS |
| `v1.0` | Push to main → tests → deploy automatically, plus monitoring |

**Rule:** don't start the next week until the current tag works end to end. One unfinished step is fine; a broken build is not.

### Progress log
Update this at the end of each day (one line).
| Date | Done | Next |
|---|---|---|
| Thu 3 Dec | Setup: tools installed, repo on GitHub | — |
| Sun 6 Dec | `ARCHITECTURE.md` drafted; plan re-scheduled to skip Week 1; `Job` entity written (Step 1) | Week 2, Day 1 |

---

## Week 2: Java essentials + Spring Boot REST API (Sun 6 – Sat 12 Dec)

**Goal:** a running Spring Boot API for jobs: create, read, update, publish/close, delete, list, with validation and clean errors. Storage stays in memory this week. The domain, repository and service are built in plain Java first (days 1–2) so you understand what Spring automates (days 3–6).

### Skipped from the old Week 1, and where the idea still shows up
| Skipped | Where you still meet it |
|---|---|
| Console menu (`Scanner`) | Replaced by REST endpoints + Postman |
| CSV file storage (`FileJobRepository`) | Same "swap the implementation" idea: in-memory → JPA (Week 3), `LocalFileStorage` → `S3FileStorage` (Weeks 3 → 7) |
| 10-thread race-condition harness | `InMemoryJobRepository` uses `ConcurrentHashMap` + `AtomicLong` from day 1 (know *why*); concurrent edits come back as `@Version` in Week 3 |
| Stream-based search methods | Search is built once, properly, as a database query in Week 3 |

### Learn
- **Java essentials (read + interview questions, nothing to build separately):** encapsulation, `equals`/`hashCode` contract, HashMap internals (buckets, collisions, resize, treeify), `HashMap` vs `ConcurrentHashMap`, `AtomicLong`, `Optional`, checked vs unchecked exceptions, Streams (lazy, intermediate vs terminal), `Instant` vs `LocalDateTime`, heap vs stack and GC basics.
- **Spring:** IoC and Dependency Injection, beans and the application context, how auto-configuration decides what to create, the request lifecycle (DispatcherServlet → controller → service → repository), HTTP methods and status codes, REST resource naming, DTOs versus entities, Bean Validation, `@ControllerAdvice`, `application.yml` and profiles.

### Day by day
| Day | Date | Build | Done when |
|---|---|---|---|
| 1 | **Sun 6 Dec (today)** | Steps 1–2 | `Job` fixes committed; repository saves, finds, lists and deletes jobs |
| 2 | Mon 7 Dec | Step 3 | `JobService` + exceptions work; first JUnit tests green with `mvn test` |
| 3 | Tue 8 Dec | Step 4 | App starts on 8080; `/actuator/health` is UP; no `new` for services |
| 4 | Wed 9 Dec | Steps 5–6 | Job matches the contract; CRUD works in Postman |
| 5 | Thu 10 Dec | Step 7 | Bad input → 400 JSON, unknown id → 404, CLOSED → OPEN → 409; never a 500 |
| 6 | Fri 11 Dec | Steps 8–9 | Paged list works; Swagger UI opens; Postman collection committed |
| 7 | Sat 12 Dec | Buffer | Review, interview questions, `README` stub, tag `v0.2-rest-api` |

### Build
*Architecture sections: 4 (layers, packages, exceptions), 11 (errors), 12 (profiles).*

1. **Finish the Job entity (GUIDE.md Step 1 ✅).** Apply the Step 1 review: validate `location` like `title` and `company`, and remove the unused `badJob` variable in `App`. Commit: `Step 1: Job entity`.
2. **Repository (GUIDE.md Step 2).** `JobRepository` interface (`save`, `findById` returning `Optional`, `findAll`, `deleteById`) and `InMemoryJobRepository` using `ConcurrentHashMap<Long, Job>` + `AtomicLong` for ids. Decide how the id gets into a `Job` (package-private setter, or a method only the repository uses). Prove it from `App.main`, then commit.
3. **Service + exceptions + first tests (GUIDE.md Step 3).** `JobService` takes the repository through its constructor: `createJob`, `getJob`, `listJobs`, `publishJob`, `closeJob`, `deleteJob`. Create the domain exceptions from `ARCHITECTURE.md` section 4 now (`ResourceNotFoundException`, `InvalidStatusTransitionException`, `BusinessRuleException`; all unchecked) and use them instead of `IllegalStateException` for business failures. Add JUnit 5 to `pom.xml` and write tests: create, valid transitions, CLOSED → OPEN rejected, unknown id → not found.
4. **Convert to Spring Boot + package by feature.** Add the Spring Boot parent, the web, validation and actuator starters to `pom.xml`. Replace `App` with `JobApiApplication`. Move to the feature packages in `ARCHITECTURE.md` section 4: `job/` (entity, repository, service, controller, `dto/`) and `common/` (`error/`, `web/`). Make the repository and service beans with constructor injection. `JobService` needs **zero** logic changes. *Done when* the app starts on port 8080, `GET /actuator/health` returns UP, and there's no `new` for services anywhere.
5. **Match the Job contract.** Replace `salary` with `salaryMin`/`salaryMax` as whole numbers (`long`) plus `currency` (default `INR`) (D14). Switch `createdAt` to `Instant` and add `updatedAt`. Add an `update(...)` method on `Job` that re-validates (salaryMin ≤ salaryMax too), for PUT. Update the tests.
6. **Controller + DTOs.** Build `JobController` with J2–J6 from `API_CONTRACTS.md` section 5 (no security yet). Separate request and response DTOs (Java records work well), never the entity. Mapping lives in a small `JobMapper`. Return `201` + `Location` on create and `204` on delete. *Done when* full CRUD + status change works in Postman.
7. **Validation + global errors.** Bean Validation on request DTOs (`API_CONTRACTS.md` J3 rules). One `GlobalExceptionHandler` producing the standard error JSON, using the mapping table in `ARCHITECTURE.md` section 4 (including `MALFORMED_REQUEST` for broken JSON and a generic 500 that logs the stack trace). *Done when* bad input never produces a stack trace or a 500.
8. **List endpoint + page wrapper.** `GET /api/jobs` with `page`, `size` (1–100) and `sort=createdAt,desc`, returning the shared `PageResponse` from `common/web`. Filters (`keyword`, `location`, salary, …) are **not** built this week; they arrive as a real database query in Week 3.
9. **Profiles + docs.** `application.yml` with `dev` and `prod` profiles (for example a different log level; Swagger off in `prod`). Add springdoc-openapi for Swagger UI. Save a Postman collection under `postman/` in the repo.

### Interview questions
- Why override `equals()` and `hashCode()` together? What breaks in a `HashMap` if you don't? Why use only the id?
- Walk through `HashMap.put()`. `HashMap` vs `ConcurrentHashMap` vs `Collections.synchronizedMap`? Why `AtomicLong` for ids?
- Checked vs unchecked exceptions: which did you choose for domain errors, and why?
- Are streams lazy? Intermediate vs terminal operations?
- What is IoC? How does Spring decide which bean to inject? Why constructor injection?
- `@Component` vs `@Service` vs `@Repository` vs `@Bean`?
- Why use DTOs instead of returning entities?
- PUT vs PATCH; 200 vs 201 vs 204; 400 vs 404 vs 409 vs 422?
- What does `@SpringBootApplication` actually do?

**Exit:** tag `v0.2-rest-api` (Sat 12 Dec).

---

## Week 3: PostgreSQL + Hibernate/JPA (Sun 13 – Sat 19 Dec)

**Goal:** real persistence with proper relationships, and add Users and Applications.

### Learn
SQL (SELECT, JOINs, GROUP BY/HAVING, subqueries), normalization (1NF–3NF), indexes (B-tree, composite, when an index is *not* used), `EXPLAIN ANALYZE`, transactions + ACID + isolation levels, JDBC basics, JPA entity lifecycle, `@OneToMany`/`@ManyToOne`, lazy vs eager loading, the N+1 problem, Flyway.

### Build
*Architecture sections: 5 (tables, constraints, indexes, transactions, migrations), 6.4, 10 (FileStorage).*

1. **SQL first, no Java.** Run PostgreSQL (in Docker: one `docker run` command; ask Claude to explain it). Design the `users`, `jobs`, `applications` and `resumes` tables **on paper** first, then compare with the ER diagram in `ARCHITECTURE.md` section 5: keys, foreign keys, `UNIQUE (job_id, candidate_id)`, NOT NULL, the CHECKs from the constraints table, and `version` columns for optimistic locking. Write them as Flyway migrations (`V1__init.sql`, then `V2__...` for every later change; never edit a migration that has already run). Insert sample rows by hand and practice 10 queries: jobs per employer, applications per job, top locations, and so on.
2. **(Optional but valuable) Plain JDBC.** Write one `JdbcJobRepository` with raw JDBC so you feel the pain JPA removes. Swap it in through your interface. That's the third storage implementation using the same interface.
3. **JPA entities + Spring Data.** Map the entities and replace your repository with a Spring Data `JpaRepository`. Set `ddl-auto` to `validate` so Flyway owns the schema and Hibernate only checks it (D4). Build search for the first time: all `GET /api/jobs` filters from `API_CONTRACTS.md` J1 (`keyword`, `location`, `company`, `minSalary`, `maxSalary`, plus allowed sort fields) as `JobSpecifications` + `Pageable`, returning the Week 2 `PageResponse`. *Done when* the Week 2 API works unchanged against Postgres and every filter works in Postman.
4. **Users + Applications.** Add the `user/` and `application/` packages and the Applications endpoints (`API_CONTRACTS.md` section 6). Enforce "apply once per job" and "can only apply to OPEN jobs" in the service, **and** with the DB constraint; map the constraint's `DataIntegrityViolationException` to 409. Add `@Version` so two simultaneous status changes give one 409 instead of a lost update (D15). Until Week 4, pass the user id as a temporary header or parameter.
5. **Resume upload on local disk.** Create the `resume/` package with a `FileStorage` interface and `LocalFileStorage`. Build `POST /api/me/resume` (PDF magic-byte check, 5 MB limit, `resumes` row with `current` flag) and attach the current resume to new applications. Week 7 only adds `S3FileStorage` (section 10).
6. **Query performance.** Turn on SQL logging. Find an N+1 (for example, listing applications with their job titles), prove it from the logs, fix it with a fetch join or an entity graph. Create the indexes from `ARCHITECTURE.md` section 5 (including `pg_trgm` for keyword search) and show the improvement with `EXPLAIN ANALYZE` on a table seeded with 100k rows. Write the before/after numbers down: they become a resume bullet.
7. **Transactions.** Mark the service methods transactional with intent: read-only for reads. Check your choices against the transactions table in section 5. Try a failure partway through a method and confirm it rolls back.

### Interview questions
- Explain the N+1 problem and two ways to fix it.
- Lazy vs eager: what is `LazyInitializationException` and why does it happen?
- What do the 4 isolation levels prevent? What is Postgres's default?
- When does an index *not* help?
- Why Flyway instead of `ddl-auto=update`?

**Exit:** tag `v0.3-postgres` (Sat 19 Dec).

---

## Week 4: Security, Testing, Redis (Sun 20 – Sat 26 Dec; Fri 25 is Christmas)

**Goal:** make the API safe, fast and trustworthy.

### Learn
The Spring Security filter chain, password hashing (BCrypt), JWT structure (header, payload, signature) plus access vs refresh tokens, stateless sessions, `@PreAuthorize`, OAuth2 concepts (just the flows, no need to build), JUnit 5, Mockito, `@WebMvcTest` vs `@DataJpaTest` vs `@SpringBootTest`, Testcontainers, cache-aside pattern, TTL, invalidation, rate limiting (token bucket).

### Build
*Architecture sections: 6.1, 6.2, 7 (security), 8 (caching), 14 (test pyramid).*

1. **Register + login + refresh.** Create the `auth/` package. Hash passwords with BCrypt. Login returns an access token (15 minutes, claims `sub`, `role`, `iat`, `exp`) and a refresh token. Store only the refresh token's **hash** in a `refresh_tokens` table (new Flyway migration); `/refresh` checks it, revokes it and issues a new one (rotation). The JWT secret comes from an environment variable, never from the code or a committed file. Add `GET /api/me`.
2. **Security filter chain.** First create `RequestIdFilter` (moved here from Week 2): reuse the incoming `X-Request-Id` or generate one, put it in the logging context (MDC) and the response header. Then build the chain in the order of `ARCHITECTURE.md` section 7: `RequestIdFilter` → `LoginRateLimitFilter` → `JwtAuthFilter` → URL rules. The JWT filter must **not** query the database. Add a custom `AuthenticationEntryPoint` and `AccessDeniedHandler` so 401 and 403 use the standard error JSON.
3. **Three levels of authorization.** Authenticated? (URL rules) → right role? (`@PreAuthorize`) → owns it? (service layer). Apply the visibility rules: a job the caller can't see returns 404, not 403 (D7). Replace the temporary Week 3 user-id header with the logged-in user. Create the first ADMIN through a migration or startup check that reads the email from an env var. *Done when* the Postman collection checks every cell of `API_CONTRACTS.md` section 12.
4. **Unit tests.** Use Mockito to test `JobService` and `ApplicationService`: every business rule, every exception, every ownership check.
5. **Slice + integration tests.** Controller tests with `@WebMvcTest` (including security), repository tests with `@DataJpaTest`, and one full-flow test using **Testcontainers Postgres**. *Done when* `mvn verify` runs 30+ tests green.
6. **Redis caching.** Run Redis in Docker. Follow the cache table in `ARCHITECTURE.md` section 8: `job:{id}` (10 min, evicted on change) and **public** searches only (60 s TTL). Run the visibility check *after* the cache. Use `sync = true` against stampedes, put caching behind a `cache.enabled` flag, and make Redis errors fall through to the DB. Prove it with logs (the second call doesn't hit the DB) and measure latency before/after.
7. **Rate limiting.** Limit login attempts per IP (5 per minute) using Redis or Bucket4j. Return 429 with `Retry-After`.

### Interview questions
- Walk through what happens to a request inside the Spring Security filter chain.
- Where would you store a JWT on the client, and what are the risks?
- How do you log out a user when using stateless JWTs?
- Mock vs stub vs spy? When would you *not* mock?
- Cache invalidation strategies; what's a cache stampede?

**Exit:** tag `v0.4-secure` (Sat 26 Dec; may spill into the buffer week).

---

## Week 5: Microservices + Kafka (Sun 27 Dec – Sat 2 Jan; Fri 1 is New Year)

**Goal:** a second service that reacts to events asynchronously.

### Learn
Monolith vs microservices (and why you'd usually start with a monolith), sync (REST) vs async (messaging), Kafka brokers, topics, partitions, offsets, consumer groups, delivery guarantees (at-most/at-least/exactly-once), idempotency, retries plus dead-letter topics, the outbox pattern, Saga (choreography vs orchestration), API Gateway and service discovery (concepts only).

### Build
*Architecture sections: 2 (components), 6.3, 9 (events), 5 (notification schema).*

1. **Restructure into a multi-module Maven project:** a parent `pom.xml` with `common-events` (plain Java event records, no Spring), `job-api` (everything so far) and `notification-service`. Follow the package tree in `ARCHITECTURE.md` section 4.
2. **Kafka locally** with Docker (KRaft mode, no ZooKeeper). Create topic `application-events` with **3 partitions**, plus `application-events.DLT`.
3. **Outbox in job-api.** When a candidate applies or an application's status changes, `ApplicationService` inserts an `outbox` row (event JSON from `API_CONTRACTS.md` section 10, including `correlationId` = the request ID) **in the same transaction** as the change (new Flyway migration). It never calls Kafka directly.
4. **Outbox relay → Kafka.** A scheduled `OutboxRelay` reads unpublished rows with `FOR UPDATE SKIP LOCKED`, sends them with key = `applicationId`, `acks=all` and idempotence on, then sets `published_at`. Put it behind an `events.enabled` flag. *Done when* stopping Kafka, applying, then starting Kafka still delivers the event.
5. **Consume events.** `notification-service` gets its own Postgres schema `notification` (its own Flyway) with `notifications` and `processed_events`. In one transaction it inserts the `eventId` into `processed_events` (duplicates are skipped) and saves the Notification, then logs a "sent email". Expose `GET /api/me/notifications` and `PATCH /api/me/notifications/{id}/read`, verifying the same JWT (verify only, never issue).
6. **Make it robust.** Retries with backoff (1 s, 2 s, 4 s), then the dead-letter topic with the error in headers. Test it by forcing the consumer to fail, and by sending the same event twice. Walk through the failure table in `ARCHITECTURE.md` section 9 and prove each row.

### Interview questions
- How does Kafka guarantee ordering, and only within what scope?
- What happens when a consumer in a group dies? (rebalancing)
- How do you make a consumer idempotent?
- Why is "save to DB, then send to Kafka" unsafe without an outbox?
- When would you *not* split into microservices?

**Exit:** tag `v0.5-events` (Sat 2 Jan; may spill into the buffer week).

---

## Week 6: Linux + Docker (Sun 3 – Sat 9 Jan)

**Goal:** the whole system starts with one command, on any machine.

### Learn
Linux basics (filesystem layout, permissions, processes, `systemctl`, `journalctl`, `grep`/`tail`/`less`, `curl`, `ss`/`netstat`), SSH keys, networking (DNS, TCP vs UDP, ports, HTTP/HTTPS, what a load balancer does), Docker images vs containers, layers + caching, multi-stage builds, volumes, networks, Compose, health checks.

Practice Linux inside **WSL2 Ubuntu** on your machine. That's the same environment you'll be on later in EC2/containers.

### Build
*Architecture sections: 12 (configuration), 13.1 (Docker Compose).*

1. **Dockerfile for each service.** Multi-stage: a Maven build stage, then a small JRE 21 runtime stage. Run as a non-root user. Use `-XX:MaxRAMPercentage=75` so the JVM respects the container's memory limit. *Done when* each image is under about 250 MB.
2. **docker-compose.yml** matching `ARCHITECTURE.md` section 13.1: postgres, redis, kafka, job-api and notification-service on one network, named volumes for Postgres and Kafka data, health checks on every service, `depends_on: condition: service_healthy`, a resume volume for `LocalFileStorage`, and an `.env` file for secrets (already git-ignored). Commit an `.env.example` with placeholder values only.
3. **Externalize all config.** Every URL, password, secret and feature flag comes from environment variables (`DB_URL`, `DB_PASSWORD`, `JWT_SECRET`, `KAFKA_BOOTSTRAP_SERVERS`, `CACHE_ENABLED`, `EVENTS_ENABLED`, …). Profiles: `local`, `test`, `docker`, `prod`, as in the table in section 12. *Done when* the same image runs in every environment with only env vars changing.
4. **Debug practice.** Break things on purpose (wrong DB password, Kafka down, port clash) and fix them using only `docker logs`, `docker exec` and `docker inspect`. Write down what each failure looked like.
5. **README "Run locally" section:** clone → `docker compose up` → working API. Have a friend (or a fresh folder) try it.

### Interview questions
- Image vs container? What is a layer and why does the order of Dockerfile instructions matter?
- Why multi-stage builds?
- How do containers in Compose find each other by name?
- What happens when you type a URL into a browser? (DNS → TCP → TLS → HTTP)
- How do you find which process is using port 8080 on Linux?

**Exit:** tag `v0.6-docker` (Sat 9 Jan).

---

## Week 7: AWS, hosting the project (Sun 10 – Sat 16 Jan)

**Goal:** a live public URL for your API.

### ⚠️ Cost safety first (Day 1, before anything else)
- Turn on **MFA** for the root user, then create an **IAM user/role** for daily work. Never use root again.
- Create an **AWS Budget** with email alerts at $5, $10 and $20.
- Be careful: **NAT Gateway, ALB, ElastiCache, MSK (managed Kafka) and RDS Multi-AZ all bill by the hour**, even when idle. Free tier doesn't cover most of them.
- Stop or delete the stack when you aren't using it, and write a **teardown checklist** for yourself.

### Hosting strategy (cheapest path that still teaches the roadmap)
| Component | On AWS | Notes |
|---|---|---|
| job-api | **ECS Fargate** behind an **ALB** | the main roadmap goal |
| PostgreSQL | **RDS** db.t4g.micro / t3.micro, single-AZ | free tier eligible for 12 months on new accounts; check your account's offer |
| Docker images | **ECR** | |
| Resumes | **S3** (private bucket, pre-signed URLs) | very cheap |
| Secrets | **Secrets Manager** or SSM Parameter Store | Parameter Store is free |
| Logs | **CloudWatch Logs** | |
| Redis | turn caching **off** via a profile on AWS, *or* ElastiCache only for a demo day | saves money |
| Kafka + notification-service | keep in **Docker locally** for demos; MSK is too expensive to leave running | explain this trade-off in interviews; it's a good answer |

**Cheaper alternative if the budget is tight:** run everything with Docker Compose on a single **EC2 t3.micro/t4g.small**, or use Render/Railway for the API plus Neon/Supabase for Postgres. You lose some AWS learning, so do the ECS path at least once, record a demo, then tear it down.

### Learn and build, in this order
*Architecture sections: 10 (S3), 13.2 (AWS network diagram), 17 (D12, D13).*

1. **IAM:** users, groups, roles, policies, least privilege. Create the two ECS roles from section 13.2: a **task execution role** (pull from ECR, read your secrets) and a **task role** (only `s3:PutObject`/`s3:GetObject` on `resumes/*`).
2. **EC2 (learning step):** launch an instance, SSH in, install Docker, run your image, open the port in the security group, hit it from your browser. Then **terminate** it. You've just felt what ECS automates.
3. **VPC + Security Groups:** build the network in `ARCHITECTURE.md` section 13.2: public subnets in 2 AZs (ALB), private subnets (ECS tasks, RDS), and the chain `SG-alb` (443 from internet) → `SG-app` (8080 from SG-alb only) → `SG-db` (5432 from SG-app only). Add a free **S3 gateway endpoint**. *Cost tip:* to avoid NAT Gateway charges while learning, you may place tasks in public subnets with `SG-app` still locked down. Understand why production wouldn't do that.
4. **RDS:** create Postgres (`db.t4g.micro`, single-AZ, not publicly accessible, 7-day backups). Flyway migrates the schema on app start. Verify from the app, not by opening the DB to the internet.
5. **ECR + ECS Fargate:** push the image, create a task definition (env vars, `DB_PASSWORD` and `JWT_SECRET` from Secrets Manager / SSM, `awslogs` to CloudWatch with 14-day retention, `prod` profile with `CACHE_ENABLED=false` and `EVENTS_ENABLED=false`), a service with the **deployment circuit breaker + rollback** on, and an ALB target group with a health check on `/actuator/health`.
6. **S3:** add `S3FileStorage` next to `LocalFileStorage` and pick it with the `prod` profile. Private bucket, Block Public Access, SSE-S3 encryption, keys `resumes/{userId}/{uuid}.pdf`. Build `GET /api/applications/{id}/resume` returning a 5-minute pre-signed URL.
7. **CloudWatch:** find your logs (search by `X-Request-Id`), create one alarm (ALB 5xx count or unhealthy targets).
8. **(Optional) Domain + HTTPS:** Route 53 domain plus a free ACM certificate on the ALB.

### Interview questions
- IAM user vs role? Why do ECS tasks use a task role?
- Public vs private subnet? What does a NAT Gateway do?
- Security group vs NACL?
- ECS vs EKS vs EC2 vs Lambda: when would you pick each?
- How does your app get its DB password on AWS without it being in the image?

**Exit:** a public URL works → tag `v0.7-aws` (Sat 16 Jan). Record a 2–3 minute demo video, then scale the service to 0 / stop RDS if you aren't using it.

---

## Week 8: CI/CD, Monitoring, Kubernetes (Sun 17 – Sat 23 Jan)

**Goal:** push to `main` → tested, built and deployed automatically, and you can see what it's doing in production.

### Learn
CI vs CD, GitHub Actions (workflows, jobs, caching, secrets, environments), **OIDC from GitHub to AWS** (no long-lived keys), rolling vs blue-green vs canary, Actuator + Micrometer, structured (JSON) logs + correlation IDs, Prometheus/Grafana concepts, Kubernetes: Pods, Deployments, Services, ConfigMaps, Secrets, probes.

### Build
*Architecture sections: 13.3 (Kubernetes), 14 (CI/CD), 15 (observability), 16 (failure modes).*

1. **CI workflow:** on every pull request, run Maven build + all tests for every module (Testcontainers works on GitHub runners) and upload the test report. Protect `main` so a PR must pass CI before it can merge.
2. **CD workflow:** follow the pipeline diagram in `ARCHITECTURE.md` section 14. On merge to `main`, build the image, tag it with the git SHA, push to ECR, register a new task definition revision, update the ECS service, and wait for `services-stable`. Authenticate with an OIDC role trusted only for this repo's `main` branch, never with access keys stored in GitHub.
3. **Rolling deploy + rollback:** deploy a deliberately broken version, watch the ALB health check and the circuit breaker stop it and roll back. Also practise a manual rollback by redeploying an older SHA tag. Write down the steps in a `RUNBOOK.md`.
4. **Observability:** expose Actuator metrics, add custom counters (`jobs.created`, `applications.submitted`, `notifications.created`), JSON logs with `requestId`/`userId`, and the correlation ID passed from job-api through the event to notification-service. Split health into `liveness`/`readiness`. Make a CloudWatch dashboard (requests, 5xx, p95 latency, CPU/memory, RDS connections) and the alarms from section 15.
5. **Kubernetes fundamentals (locally, with minikube or kind):** write the objects in `ARCHITECTURE.md` section 13.3: Deployment (3 replicas, resource requests/limits), Service, ConfigMap, Secret, and a Postgres StatefulSet with a PVC. Add liveness/readiness probes, kill a pod, watch it come back. (EKS is awareness-only; don't pay for it.)
6. **Production debugging drill:** simulate a slow query and a memory leak. Find them using logs, metrics, a thread dump and a heap dump.

### Interview questions
- Walk through your pipeline from `git push` to production.
- Rolling vs blue-green vs canary: trade-offs?
- Liveness vs readiness probe?
- How would you debug "the API is slow in production"?
- Deployment vs Pod vs Service in Kubernetes?

**Exit:** tag `v1.0` (Sat 23 Jan). 🎉

---

## 3. Portfolio finish (buffer week, Sun 24 – Sat 30 Jan)

- **README.md:** what it is, architecture diagram, tech stack, live URL (or demo video link), how to run locally, API docs link, design decisions and trade-offs (for example "why Kafka is local-only on AWS").
- **ARCHITECTURE.md:** ✅ drafted on 2026-12-06 (HLD, LLD, flows, decisions). In Week 8, update it to match what you actually built, fill in real numbers (latency, image size, deploy time), and add a screenshot of the CloudWatch dashboard.
- **Resume bullet points:** quantify them, for example "reduced job-search latency from X ms to Y ms with Redis caching" and "CI/CD pipeline deploying to ECS Fargate in under N minutes".
- Pin the repo on your GitHub profile.

---

## 4. If you fall behind

Eight weeks is tight. Protect these in order and cut from the bottom:

1. **Never cut:** Weeks 2–3 (Java essentials, Spring Boot, Postgres/JPA), security + tests from Week 4, Docker, one working AWS deploy, CI.
2. **Can shrink:** Redis to just one cached endpoint (`job:{id}`); the outbox relay to publishing straight after commit (note the risk in `ARCHITECTURE.md` section 9); resume upload to local disk only; Kubernetes to reading + one minikube exercise.
3. **Can postpone until after Week 8:** OAuth2 / RS256, refresh-token rotation, custom domain/HTTPS, `pg_trgm` keyword index, Grafana, everything in `ARCHITECTURE.md` section 18.

Use Saturdays as a buffer day to catch up, not to start new topics. If a whole week slips, push the later weeks back and eat into the buffer week (24–30 Jan); update the calendar in section 2 so it stays honest.

---

## 5. Weekly self-check (every Saturday, about 20 minutes)

- [ ] This week's tag is pushed and everything runs from a clean clone
- [ ] I can explain every interview question without notes
- [ ] I asked Claude to "review week N" and fixed the important findings
- [ ] I wrote 3–5 lines in a `LEARNING_LOG.md`: what clicked, what's still confusing
