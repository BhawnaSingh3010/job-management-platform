# Architecture: Job Management Platform

This document describes **how the system is built**: its components, how they talk, where data lives, and why each design choice was made. It covers the system from the first REST API (Week 2) to the final deployed version (`v1.0`).

- `API_CONTRACTS.md` = *what* each endpoint and event accepts and returns.
- `PLAN.md` = *when* each part gets built.
- `ARCHITECTURE.md` (this file) = *how* the parts fit together.

Diagrams use **Mermaid** (GitHub renders them; in VS Code install "Markdown Preview Mermaid Support") plus plain ASCII where that is clearer.

---

## Contents

1. [Goals and requirements](#1-goals-and-requirements)
2. [High-level architecture (HLD)](#2-high-level-architecture-hld)
3. [How the architecture evolves, week by week](#3-how-the-architecture-evolves-week-by-week)
4. [Inside job-api: layers and packages](#4-inside-job-api-layers-and-packages)
5. [Data architecture](#5-data-architecture)
6. [Key request flows](#6-key-request-flows)
7. [Security architecture](#7-security-architecture)
8. [Caching architecture (Redis)](#8-caching-architecture-redis)
9. [Event-driven architecture (Kafka)](#9-event-driven-architecture-kafka)
10. [File storage (S3)](#10-file-storage-s3)
11. [Error handling](#11-error-handling)
12. [Configuration and environments](#12-configuration-and-environments)
13. [Deployment architecture](#13-deployment-architecture)
14. [CI/CD pipeline](#14-cicd-pipeline)
15. [Observability](#15-observability)
16. [Scalability and reliability](#16-scalability-and-reliability)
17. [Design decisions and trade-offs](#17-design-decisions-and-trade-offs)
18. [Future extensions](#18-future-extensions)

---

## 1. Goals and requirements

### Functional
| Actor | Capabilities |
|---|---|
| CANDIDATE | Register, log in, search jobs, upload a resume, apply, track applications, get notified |
| EMPLOYER | Post, edit, publish and close own jobs; review applicants; move applications through stages |
| ADMIN | Everything, plus user and role management |
| System | Notify users asynchronously when an application is submitted or changes status |

### Non-functional
| Quality | Target / approach |
|---|---|
| **Security** | Stateless JWT auth, role + ownership checks, BCrypt passwords, no secrets in code or images |
| **Consistency** | One candidate applies once per job, enforced in the service **and** by a DB unique constraint |
| **Performance** | `GET /api/jobs/{id}` p95 < 50 ms from cache; search p95 < 200 ms on 100k jobs (indexes) |
| **Availability** | Stateless app instances behind a load balancer; health checks replace failed instances |
| **Reliability** | No lost events (outbox), no duplicate notifications (idempotent consumer), failed events land in a DLT |
| **Observability** | Correlation ID across services, JSON logs, metrics, dashboards, alarms |
| **Deployability** | One command locally (`docker compose up`); push to `main` deploys automatically |
| **Cost** | Stays within a few dollars per month on AWS (see section 13) |

### Out of scope (for v1.0)
Frontend UI, real email delivery (logged instead), full-text search engine, payments, multi-tenancy, OAuth2 social login.

---

## 2. High-level architecture (HLD)

### Final system (v1.0)

```
                         ┌──────────────────────────────┐
                         │  Client (Postman / web app)  │
                         └──────────────┬───────────────┘
                                        │ HTTPS  (Authorization: Bearer <JWT>)
                                        ▼
                         ┌──────────────────────────────┐
                         │ AWS Application Load Balancer│  health check → /actuator/health
                         └──────────────┬───────────────┘
                                        │ HTTP :8080
                                        ▼
 ┌─────────────────────────────────────────────────────────────────────────┐
 │                       job-api  (Spring Boot, ECS Fargate, N tasks)      │
 │                                                                         │
 │  Security filter (JWT) → Controllers → Services → Repositories          │
 │                                           │            │                │
 │                                  Outbox relay          │                │
 └────────┬──────────────┬──────────────────┬─────────────┼────────────────┘
          │              │                  │             │
          ▼              ▼                  ▼             ▼
   ┌────────────┐ ┌────────────┐   ┌───────────────┐ ┌──────────────────┐
   │ PostgreSQL │ │   Redis    │   │      S3       │ │      Kafka       │
   │   (RDS)    │ │ cache +    │   │ private bucket│ │ application-events│
   │ users,jobs,│ │ rate limit │   │   resumes/    │ │ (+ .DLT)         │
   │ apps,outbox│ └────────────┘   └───────────────┘ └────────┬─────────┘
   └────────────┘                                             │ consume
                                                              ▼
                                         ┌─────────────────────────────────────┐
                                         │ notification-service (Spring Boot)  │
                                         │ idempotent consumer → notifications │
                                         │ GET /api/me/notifications           │
                                         └─────────────────┬───────────────────┘
                                                           ▼
                                                ┌─────────────────────┐
                                                │ PostgreSQL          │
                                                │ schema: notification│
                                                └─────────────────────┘
```

### Components and responsibilities

| Component | Responsibility | Owns data | Talks to |
|---|---|---|---|
| **job-api** | Auth, users, jobs, applications, resumes, admin. The system of record. | `users`, `jobs`, `applications`, `resumes`, `refresh_tokens`, `outbox` | Postgres, Redis, S3, Kafka (produce) |
| **notification-service** | Turns application events into user notifications; serves the notification inbox | `notifications`, `processed_events` | Kafka (consume), its own Postgres schema |
| **PostgreSQL** | Durable relational storage, constraints, transactions | | |
| **Redis** | Read cache for jobs, login rate-limit counters | Nothing authoritative: it can be wiped safely | |
| **Kafka** | Durable, ordered event log between services | Events (retention, e.g. 7 days) | |
| **S3** | Resume PDFs; clients download through pre-signed URLs | Files | |
| **ALB** | TLS termination, routing, health checks, spreading load across tasks | | |

### Architectural style
- **Modular monolith + one event-driven microservice.** `job-api` holds the core domain because jobs, applications and users change together and need transactions. Notifications are split out because they are asynchronous, can fail independently, and don't need to block the user's request.
- **Synchronous REST** for client → API calls.
- **Asynchronous events** (Kafka) for service → service communication. No service calls another service over HTTP, so a notification-service outage never breaks applying for a job.
- **Database per service**: notification-service never reads job-api's tables; everything it needs travels inside the event.

---

## 3. How the architecture evolves, week by week

Each stage keeps the **same layers and interfaces**; only the implementation behind them changes. That is the main idea of the whole project.

| Tag | Shape of the system | What gets swapped in |
|---|---|---|
| `v0.2-rest-api` | Plain-Java domain, repository and service first, then Spring Boot: `JobController` → `JobService` → in-memory repository (`ConcurrentHashMap`) | `App.main` → REST controllers + DTOs; `new` → dependency injection. (The old Week 1 console app was skipped on 2026-12-06.) |
| `v0.3-postgres` | Same, plus `User` and `Application`; Spring Data JPA → PostgreSQL; Flyway | In-memory repository → `JpaRepository` |
| `v0.4-secure` | JWT security filter, role/ownership checks, Redis cache, rate limiting, test pyramid | Security layer and cache added **around** the existing services |
| `v0.5-events` | Multi-module: `job-api`, `notification-service`, `common-events`; Kafka; outbox | New service; job-api only gains a publisher |
| `v0.6-docker` | Every component runs in Docker Compose; all config from environment variables | Hard-coded config → env vars + profiles |
| `v0.7-aws` | job-api on ECS Fargate behind ALB, RDS, S3, Secrets Manager, CloudWatch | Local disk → S3; local DB → RDS |
| `v1.0` | GitHub Actions CI/CD with OIDC, metrics, dashboards, alarms, Kubernetes manifests | Manual deploys → automated pipeline |

---

## 4. Inside job-api: layers and packages

### Layered architecture

```
 HTTP request
     │
     ▼
┌──────────────────────────────────────────────────────────────┐
│ Filters        RequestIdFilter → RateLimitFilter → JwtAuthFilter│  cross-cutting
├──────────────────────────────────────────────────────────────┤
│ Controller     parse + validate DTOs, call one service method,  │  web layer
│                map result to response DTO, choose HTTP status   │  (no business rules)
├──────────────────────────────────────────────────────────────┤
│ Service        business rules, ownership checks, transactions,  │  application layer
│                cache annotations, publishes domain events       │
├──────────────────────────────────────────────────────────────┤
│ Domain model   entities + enums that guard their own invariants │  Job.changeStatus(),
│                                                                 │  JobStatus.canTransitionTo()
├──────────────────────────────────────────────────────────────┤
│ Repository     persistence only (Spring Data JPA)               │  data access layer
├──────────────────────────────────────────────────────────────┤
│ Infrastructure S3 storage, Kafka publisher, Redis, JWT provider │  adapters behind interfaces
└──────────────────────────────────────────────────────────────┘
```

**Dependency rule:** each layer only calls the layer below it. Controllers never touch repositories. Services never see `HttpServletRequest` or DTO-specific annotations. The domain model depends on nothing.

### Package structure (package-by-feature, from Week 2 onward)

The starter code groups classes by type (`model/`, `repository/`, `service/`). Once there are several features, group by **feature** so everything about jobs lives together:

```
job-management-platform/                 (parent pom, from Week 5)
├── common-events/                       shared event classes (records), no Spring
│   └── com.jobplatform.events
│       ├── ApplicationEvent
│       └── EventType
├── job-api/
│   └── com.jobplatform
│       ├── JobApiApplication            @SpringBootApplication
│       ├── job/
│       │   ├── Job, JobStatus           domain
│       │   ├── JobRepository            Spring Data interface
│       │   ├── JobSpecifications        dynamic search filters
│       │   ├── JobService               rules, visibility, ownership, cache
│       │   ├── JobController            /api/jobs
│       │   └── dto/                     CreateJobRequest, JobResponse, JobStatusRequest, JobMapper
│       ├── application/
│       │   ├── Application, ApplicationStatus
│       │   ├── ApplicationRepository
│       │   ├── ApplicationService       apply-once, OPEN-only, transitions, writes outbox
│       │   ├── ApplicationController
│       │   └── dto/
│       ├── user/
│       │   ├── User, Role
│       │   ├── UserRepository
│       │   ├── UserService, AdminController
│       │   └── dto/
│       ├── auth/
│       │   ├── AuthController           register / login / refresh / me
│       │   ├── AuthService
│       │   ├── JwtService               create + verify tokens
│       │   ├── JwtAuthFilter
│       │   ├── RefreshToken, RefreshTokenRepository
│       │   └── SecurityConfig           filter chain, public paths
│       ├── resume/
│       │   ├── ResumeService
│       │   ├── FileStorage              interface
│       │   ├── LocalFileStorage         Weeks 3–6
│       │   └── S3FileStorage            Week 7+
│       ├── outbox/
│       │   ├── OutboxEvent, OutboxRepository
│       │   └── OutboxRelay              scheduled publisher → Kafka
│       └── common/
│           ├── error/                   GlobalExceptionHandler, ApiError, domain exceptions
│           ├── web/                     PageResponse, RequestIdFilter
│           ├── security/                CurrentUser helper, @PreAuthorize helpers
│           ├── cache/                   RedisCacheConfig
│           └── ratelimit/               LoginRateLimitFilter
└── notification-service/
    └── com.jobplatform.notification
        ├── NotificationServiceApplication
        ├── consumer/                    ApplicationEventListener, KafkaErrorConfig (retry + DLT)
        ├── Notification, NotificationRepository
        ├── ProcessedEvent, ProcessedEventRepository
        ├── NotificationService          event → message text → save
        ├── NotificationController       /api/me/notifications
        └── security/                    JwtAuthFilter (verifies only, never issues tokens)
```

### Key class responsibilities

| Class | Does | Does **not** do |
|---|---|---|
| `JobController` | Map HTTP ↔ DTO, `@Valid`, return status codes and `Location` headers | Business rules, DB access |
| `JobService` | Visibility rules, ownership check, status transitions, cache eviction | Know about HTTP or JSON |
| `Job` (entity) | Keep itself valid (`changeStatus`, `update` validating its fields) | Talk to the database |
| `JobRepository` | Queries (`findById`, specification search with paging) | Rules |
| `ApplicationService` | Apply once, only to OPEN jobs, valid transitions, write outbox row **in the same transaction** | Send to Kafka directly |
| `OutboxRelay` | Poll unpublished outbox rows, send to Kafka, mark as published | Business logic |
| `GlobalExceptionHandler` | Turn every exception into the standard error JSON | Swallow errors silently |
| `JwtAuthFilter` | Read the token, verify it, put the user id + role in the `SecurityContext` | Hit the database on every request |
| `FileStorage` | `store(userId, stream)` → key; `presignedUrl(key)` | Validate PDFs (that's `ResumeService`) |

### Domain exceptions → HTTP

Services throw **domain** exceptions; only the handler knows about HTTP.

| Exception | HTTP / `error` |
|---|---|
| `ResourceNotFoundException` | 404 `NOT_FOUND` |
| `DuplicateResourceException` | 409 `CONFLICT` |
| `InvalidStatusTransitionException` | 409 `INVALID_STATUS_TRANSITION` |
| `BusinessRuleException` | 422 `BUSINESS_RULE_VIOLATION` |
| `AccessDeniedException` (Spring) | 403 `FORBIDDEN` |
| `MethodArgumentNotValidException` | 400 `VALIDATION_FAILED` + `fieldErrors` |
| `HttpMessageNotReadableException` | 400 `MALFORMED_REQUEST` |
| `DataIntegrityViolationException` on `uq_application_job_candidate` | 409 `CONFLICT` (the race-condition backstop) |
| anything else | 500 `INTERNAL_ERROR` (generic message, full stack trace in logs only) |

---

## 5. Data architecture

### Entity-relationship diagram (job-api database)

```mermaid
erDiagram
    USERS ||--o{ JOBS : "posts (employer)"
    USERS ||--o{ APPLICATIONS : "submits (candidate)"
    JOBS ||--o{ APPLICATIONS : receives
    USERS ||--o{ RESUMES : uploads
    RESUMES ||--o{ APPLICATIONS : "attached to"
    USERS ||--o{ REFRESH_TOKENS : has

    USERS {
        bigint id PK
        varchar name
        varchar email UK "stored lower-case"
        varchar password_hash
        varchar role "CANDIDATE | EMPLOYER | ADMIN"
        timestamptz created_at
        timestamptz updated_at
    }
    JOBS {
        bigint id PK
        bigint employer_id FK
        varchar title
        text description
        varchar company
        varchar location
        bigint salary_min
        bigint salary_max
        char3 currency
        varchar status "DRAFT | OPEN | CLOSED"
        timestamptz created_at
        timestamptz updated_at
        bigint version "optimistic lock"
    }
    APPLICATIONS {
        bigint id PK
        bigint job_id FK
        bigint candidate_id FK
        bigint resume_id FK "nullable"
        varchar status
        varchar cover_letter
        timestamptz applied_at
        timestamptz updated_at
        bigint version "optimistic lock"
    }
    RESUMES {
        bigint id PK
        bigint user_id FK
        varchar storage_key "never sent to clients"
        varchar file_name
        bigint size_bytes
        boolean current
        timestamptz uploaded_at
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        timestamptz expires_at
        boolean revoked
    }
    OUTBOX {
        uuid id PK "= eventId"
        varchar aggregate_id "applicationId = Kafka key"
        varchar event_type
        jsonb payload
        timestamptz created_at
        timestamptz published_at "null = not sent yet"
    }
```

### Constraints (the database is the last line of defence)

| Table | Constraint | Why |
|---|---|---|
| `users` | `UNIQUE (email)`, `CHECK (role IN (...))` | No duplicate accounts; no invalid role |
| `jobs` | `CHECK (salary_min >= 0 AND salary_min <= salary_max)`, `CHECK (status IN (...))`, FK `employer_id → users` | Same rules as the DTO, enforced even if code has a bug |
| `applications` | `UNIQUE (job_id, candidate_id)` (`uq_application_job_candidate`) | Two simultaneous "apply" requests can both pass the service check; only one can pass this |
| `applications` | FK `job_id ON DELETE RESTRICT` | Jobs with applications are closed, never deleted |
| `resumes` | partial unique index `(user_id) WHERE current` | At most one current resume per user |

### Indexes (driven by real queries)

| Index | Serves |
|---|---|
| `jobs (status, created_at DESC)` | Default candidate search: OPEN jobs, newest first |
| `jobs (employer_id, status)` | "My jobs" for employers; ownership lookups |
| `jobs (lower(location))` | Location filter (case-insensitive exact match) |
| `jobs (salary_max)`, `jobs (salary_min)` | Salary range filters |
| `jobs` trigram GIN on `title`, `description` (`pg_trgm`) | `keyword` contains-search; prove the gain with `EXPLAIN ANALYZE` |
| `applications (candidate_id, applied_at DESC)` | `GET /api/me/applications` |
| `applications (job_id, status, applied_at)` | `GET /api/jobs/{id}/applications` |
| `outbox (created_at) WHERE published_at IS NULL` | Outbox relay polling stays fast as the table grows |

### notification-service schema (separate schema, same Postgres instance)

| Table | Columns | Notes |
|---|---|---|
| `notifications` | id, user_id, type, message, read, created_at | Index `(user_id, read, created_at DESC)` |
| `processed_events` | event_id (PK, uuid), processed_at | Primary key gives idempotency for free |

`user_id` here is just a number copied from the event. There's **no foreign key across services**. That's the price, and the point, of database-per-service.

### Migrations
- **Flyway** owns every schema change: `V1__init.sql`, `V2__applications.sql`, `V3__outbox.sql`, …
- Hibernate runs with `ddl-auto=validate`: it checks the schema but never changes it.
- Migrations run on app startup, so local, Docker, CI and AWS all end up with the same schema.
- Migrations must be **backward compatible** with the previous app version (add a column first, start using it in the next release, drop old columns later), because during a rolling deploy old and new tasks run at the same time.

### Transactions
| Operation | Transaction | Reason |
|---|---|---|
| Reads (`get`, `search`) | `@Transactional(readOnly = true)` | Consistent snapshot, Hibernate skips dirty checking |
| Apply to job | One read-write transaction: insert application **and** outbox row | Both happen or neither does |
| Change application status | One transaction: update + outbox row; `@Version` optimistic lock | Two employers clicking at once → one gets 409 instead of a lost update |
| Register | One transaction | Unique email check + insert |
| Isolation | Postgres default `READ COMMITTED` | Enough because uniqueness comes from constraints and races from optimistic locking |

---

## 6. Key request flows

### 6.1 Login and authenticated request

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant RL as RateLimitFilter
    participant A as AuthController/AuthService
    participant DB as PostgreSQL
    participant R as Redis
    C->>RL: POST /api/auth/login
    RL->>R: INCR login:{ip} (TTL 60s)
    alt more than 5 attempts
        RL-->>C: 429 + Retry-After
    end
    RL->>A: forward
    A->>DB: find user by lower(email)
    A->>A: BCrypt.matches(password, hash)
    A->>DB: store hash(refreshToken)
    A-->>C: 200 accessToken (15 min) + refreshToken (7 days)
    Note over C: later requests
    C->>A: GET /api/jobs  Authorization: Bearer ...
    Note right of A: JwtAuthFilter verifies signature + expiry,<br/>sets userId + role. No DB call.
```

### 6.2 Get a job (cache-aside)

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant S as JobService
    participant R as Redis
    participant DB as PostgreSQL
    C->>S: GET /api/jobs/42
    S->>R: GET job:42
    alt cache hit
        R-->>S: job JSON
    else cache miss
        S->>DB: SELECT ... WHERE id = 42
        S->>R: SET job:42 (TTL 10 min)
    end
    S->>S: visibility check for caller (role, owner, status)
    S-->>C: 200 Job, or 404 if not visible
```
The cache stores the **job**, not the caller's view of it. The visibility check runs after the cache, so a CANDIDATE can never see a cached DRAFT job.

### 6.3 Apply to a job → notification (outbox + Kafka)

```mermaid
sequenceDiagram
    autonumber
    actor Cand as Candidate
    participant API as ApplicationService
    participant DB as PostgreSQL
    participant Relay as OutboxRelay
    participant K as Kafka
    participant N as notification-service
    participant NDB as Notification DB
    Cand->>API: POST /api/jobs/42/applications
    API->>DB: load job (must be OPEN, visible)
    API->>DB: BEGIN
    API->>DB: INSERT application (UNIQUE job+candidate)
    API->>DB: INSERT outbox (APPLICATION_SUBMITTED)
    API->>DB: COMMIT
    API-->>Cand: 201 Created
    loop every 1 s
        Relay->>DB: SELECT unpublished outbox rows FOR UPDATE SKIP LOCKED
        Relay->>K: send(key = applicationId, payload)
        K-->>Relay: ack (acks=all)
        Relay->>DB: SET published_at = now()
    end
    K->>N: deliver event
    N->>NDB: BEGIN
    N->>NDB: INSERT processed_events(eventId)
    alt duplicate eventId
        N->>N: skip (already handled)
    else new
        N->>NDB: INSERT notification for employer
    end
    N->>NDB: COMMIT
    N->>K: commit offset
```
The user's request finishes at step 6. Everything after happens **asynchronously**, so a slow or broken Kafka never slows down applying.

### 6.4 Employer moves an application

1. `PATCH /api/applications/101/status` with `{ "status": "INTERVIEW" }`.
2. Service loads the application **with its job** (fetch join, no N+1), checks the caller owns the job (else 403).
3. `ApplicationStatus.canTransitionTo` validates the move (else 409).
4. Same transaction: update status (`@Version` guards concurrent edits) and insert an `APPLICATION_STATUS_CHANGED` outbox row.
5. Relay publishes it; notification-service tells the **candidate**.

### 6.5 Resume upload and download

```
Upload:   Client ──multipart──► job-api ──validate (PDF magic bytes, ≤ 5 MB)──► S3 PutObject
                                   └──► INSERT resumes row (current = true, old one current = false)

Download: Client ──GET /api/applications/{id}/resume──► job-api  (check: owner employer / applicant / admin)
                 ◄── { url: pre-signed, expires in 5 min } ──┘
          Client ──GET pre-signed URL──────────────────────────► S3  (file never passes through job-api)
```

---

## 7. Security architecture

### Filter chain (in order)
```
RequestIdFilter      → assigns/reuses X-Request-Id, puts it in the logging context (MDC)
LoginRateLimitFilter → only on /api/auth/login, Redis token bucket per IP
JwtAuthFilter        → verify token, build Authentication(userId, role)
AuthorizationFilter  → URL rules (public paths, /api/admin/** = ADMIN)
Controller           → @PreAuthorize for role rules
Service              → ownership checks (needs data, so it can't live in the URL rules)
```

### Three levels of authorization
| Level | Where | Example |
|---|---|---|
| **Authenticated?** | `SecurityConfig` URL rules | Everything except register, login, refresh, health, docs needs a token → else 401 |
| **Right role?** | `@PreAuthorize("hasRole('EMPLOYER') or hasRole('ADMIN')")` on controller methods | CANDIDATE creating a job → 403 |
| **Owns it?** | Service layer, after loading the resource | Employer editing another employer's job → 403; candidate reading a non-visible job → 404 |

### Tokens
| | Access token | Refresh token |
|---|---|---|
| Lifetime | 15 minutes | 7 days |
| Format | JWT signed with HS256 (secret from env var, ≥ 256 bits) | Random opaque string (or JWT); only its **hash** is stored |
| Claims | `sub` (user id), `role`, `iat`, `exp` | — |
| Checked by | Signature only, no DB call (stateless, fast) | DB lookup: exists, not revoked, not expired |
| Revocation | Wait for expiry (≤ 15 min) | Mark `revoked = true`; refresh **rotates** the token |

notification-service shares the **verification** secret and only verifies tokens; it never issues them. A later upgrade is RS256 (private key in job-api only, public key in other services).

### Other protections
- Passwords: BCrypt (cost 10–12). Same error message for unknown email and wrong password.
- Secrets: env vars locally, AWS Secrets Manager / SSM in production. Never in git, never in the image.
- Input: Bean Validation on every request DTO; JPA parameter binding (no string-built SQL).
- Files: check PDF content (magic bytes `%PDF`), not the file name; size limit; random S3 keys; private bucket.
- Transport: HTTPS at the ALB; ECS tasks and RDS in security groups that only accept traffic from the layer in front of them.
- Actuator: only `/actuator/health` is public; metrics stay internal.
- CORS: an allow-list of frontend origins once a frontend exists.

---

## 8. Caching architecture (Redis)

**Pattern:** cache-aside through Spring's `@Cacheable` / `@CacheEvict` with a Redis cache manager. Values are stored as JSON.

| Cache | Key | TTL | Invalidation |
|---|---|---|---|
| Single job | `job:{id}` | 10 min | `@CacheEvict` on update, status change and delete of that job |
| Public search | `jobs:search:{hash of normalized query params}` | 60 s | Short TTL only (evicting every search key on each job change costs more than it saves) |
| Login rate limit | `ratelimit:login:{ip}` | 60 s | Expires on its own |

Rules:
- Only cache **public** searches (OPEN jobs, the same result for every candidate). Employer "my jobs" and admin views are never cached, because they differ per user.
- Redis is **optional at runtime**: a `cache` profile turns it on. On AWS it can be off to save money (see section 17). If Redis is down, cache errors are logged and the request falls through to the DB instead of failing.
- Stampede protection for hot keys: `@Cacheable(sync = true)` so only one thread rebuilds a missing entry.

---

## 9. Event-driven architecture (Kafka)

### Topology
| Item | Value | Reason |
|---|---|---|
| Topic | `application-events` | One topic per business stream |
| Partitions | 3 | Up to 3 parallel consumers; plenty for this load |
| Key | `applicationId` | All events of one application land in one partition → **in order** |
| Producer | `acks=all`, `enable.idempotence=true` | No lost or duplicated writes on producer retry |
| Consumer group | `notification-service` | Each event handled by one instance of the group |
| Offset commit | After the DB transaction commits | At-least-once delivery |
| Retry | 3 attempts, exponential backoff (1 s, 2 s, 4 s) | Rides out short outages |
| Dead-letter topic | `application-events.DLT` with error headers | Poison messages don't block the partition |
| Retention | 7 days | Room to replay after a bug fix |

Event schema: see `API_CONTRACTS.md` section 10. Event classes live in `common-events` so producer and consumer agree on the shape, and the `version` field allows the schema to evolve.

### Delivery guarantees, end to end

| Risk | Without care | Solution here |
|---|---|---|
| App saves to DB, crashes before sending to Kafka | Event lost forever | **Transactional outbox**: event row is written in the same DB transaction |
| Relay sends, crashes before marking `published_at` | Event sent twice | Consumer is **idempotent** (`processed_events` PK on `eventId`) |
| Consumer saves notification, crashes before committing offset | Event redelivered | Same idempotency check skips it |
| One event always fails (bad data) | Partition stuck forever | Retries, then DLT; alarm on DLT size |
| Two relay instances (job-api scaled to N tasks) | Same row sent twice | `SELECT ... FOR UPDATE SKIP LOCKED`; idempotent consumer covers anything left |

Result: **effectively-once** processing (at-least-once delivery + idempotent consumer).

### Why choreography, not orchestration
There is one simple reaction ("something happened → notify someone"), so services just react to events. An orchestrator (a Saga coordinator) would only be worth it for multi-step workflows with compensations, such as "auto-reject all applications when a job closes" across several services.

---

## 10. File storage (S3)

- `FileStorage` interface with two implementations: `LocalFileStorage` (Weeks 3–6, a Docker volume) and `S3FileStorage` (Week 7+). A Spring profile picks one. Services don't change.
- Bucket: private, Block Public Access on, server-side encryption (SSE-S3), versioning optional.
- Key format: `resumes/{userId}/{uuid}.pdf`. The UUID makes keys unguessable and stops overwrites.
- Upload goes through job-api (needed for validation). Download uses a 5-minute **pre-signed GET URL**, so large files never pass through the app.
- The ECS **task role** grants only `s3:PutObject` and `s3:GetObject` on `arn:aws:s3:::<bucket>/resumes/*`.
- Lifecycle rule (optional): move non-current resumes to cheaper storage after 90 days.

---

## 11. Error handling

- One `@RestControllerAdvice` (`GlobalExceptionHandler`) produces the error JSON from `API_CONTRACTS.md` section 2 for **every** failure, including Spring Security's 401 and 403 (through a custom `AuthenticationEntryPoint` and `AccessDeniedHandler`).
- Every error response and log line carries the `X-Request-Id`, so a user's bug report can be matched to server logs.
- 4xx = the client's fault, logged at `WARN` without a stack trace. 5xx = our fault, logged at `ERROR` with the stack trace; the client only gets a generic message.
- Validation happens at the edge (DTO annotations), business rules in the domain/service, and integrity in the database. Each layer catches what the layer above might miss.

---

## 12. Configuration and environments

| Profile | Used for | Database | Redis | Kafka | Storage | Swagger |
|---|---|---|---|---|---|---|
| `dev` / `local` | Running from the IDE | Postgres in Docker | optional | Docker | local disk | on |
| `test` | `mvn verify`, CI | Testcontainers Postgres | off / Testcontainers | embedded / Testcontainers | temp dir | off |
| `docker` | `docker compose up` | `postgres` service | `redis` service | `kafka` service | volume | on |
| `prod` | AWS | RDS | off (or ElastiCache on demo days) | off on AWS (local demo) | S3 | **off** |

- **Twelve-factor config:** every URL, password, secret and feature flag comes from environment variables (`DB_URL`, `DB_PASSWORD`, `JWT_SECRET`, `S3_BUCKET`, `KAFKA_BOOTSTRAP_SERVERS`, `CACHE_ENABLED`, …). The same image runs everywhere.
- Locally these come from a git-ignored `.env`; on AWS from Secrets Manager / SSM, injected into the ECS task definition.
- Feature flags `events.enabled` and `cache.enabled` let `prod` run without Kafka and Redis. The outbox still fills up, so nothing is lost if Kafka is turned on later.

---

## 13. Deployment architecture

### 13.1 Local: Docker Compose (v0.6)

```
docker compose up
┌──────────────────────── network: jobplatform ───────────────────────────┐
│  postgres:17-alpine ◄─┬── job-api :8080 ──► redis:7-alpine              │
│   (volume: pgdata)    │       │                                         │
│                       │       └──► kafka (KRaft) ◄── notification-service :8081
│                       └──────────────────────────────┘                  │
└─────────────────────────────────────────────────────────────────────────┘
```
- Health checks on every service; `depends_on: condition: service_healthy` so the apps start only after Postgres and Kafka are ready.
- Named volumes for Postgres and Kafka data.
- Images: multi-stage builds (Maven build stage → JRE 21 runtime), non-root user, `-XX:MaxRAMPercentage=75`.

### 13.2 AWS (v0.7)

```
                         Internet
                            │  443
                 ┌──────────▼──────────┐
                 │  Route 53 + ACM     │ (optional custom domain + TLS)
                 └──────────┬──────────┘
 VPC 10.0.0.0/16            │
 ┌──────────────────────────┼─────────────────────────────────────────────┐
 │  Public subnets (2 AZs)  ▼                                             │
 │   ┌───────────────────────────────┐   SG-alb: allow 443/80 from 0.0.0.0/0
 │   │  Application Load Balancer    │                                    │
 │   └───────────────┬───────────────┘                                    │
 │                   │ 8080                                               │
 │  Private subnets (2 AZs)*                                              │
 │   ┌───────────────▼───────────────┐   SG-app: allow 8080 only from SG-alb
 │   │  ECS Fargate service: job-api │──► S3 (VPC gateway endpoint, free) │
 │   │  desired count 1–2            │──► Secrets Manager / SSM           │
 │   └───────────────┬───────────────┘──► CloudWatch Logs                 │
 │                   │ 5432                                               │
 │   ┌───────────────▼───────────────┐   SG-db: allow 5432 only from SG-app
 │   │  RDS PostgreSQL (single-AZ)   │                                    │
 │   └───────────────────────────────┘                                    │
 └────────────────────────────────────────────────────────────────────────┘
   ECR (images)    IAM: task execution role (pull image, read secrets)
                        task role (S3 resumes/*, nothing else)
```
\* To avoid NAT Gateway cost while learning, tasks may run in public subnets with `SG-app` still only accepting traffic from the ALB. In production they would sit in private subnets with a NAT Gateway or VPC endpoints.

| Concern | Choice |
|---|---|
| Compute | ECS Fargate: no servers to patch; pay per running task |
| Load balancing | ALB target group, health check `/actuator/health`, deregistration delay 30 s |
| Database | RDS PostgreSQL `db.t4g.micro`, automated backups 7 days, not publicly accessible |
| Secrets | Secrets Manager (DB password, JWT secret) injected as env vars at task start |
| Logs | `awslogs` driver → CloudWatch log group, 14-day retention |
| Kafka + notification-service | Run in Docker Compose locally for demos; MSK is too expensive to leave on (section 17) |

### 13.3 Kubernetes (v1.0, local kind/minikube)
| Object | Purpose |
|---|---|
| `Deployment job-api` (3 replicas) | Rolling updates, self-healing pods |
| `Service job-api` (ClusterIP) + port-forward/Ingress | Stable name and load balancing across pods |
| `ConfigMap` / `Secret` | Non-secret config / DB password and JWT secret |
| `StatefulSet postgres` + PVC | Database with persistent storage (local learning only) |
| Probes | liveness `/actuator/health/liveness`, readiness `/actuator/health/readiness` |
| Resources | requests/limits for CPU and memory, matched to the JVM settings |

---

## 14. CI/CD pipeline

```mermaid
flowchart LR
    PR[Pull request] --> CI
    subgraph CI [CI: every PR]
        B[mvn verify<br/>unit + slice + Testcontainers tests] --> Rep[Upload test report]
    end
    CI -->|required check passes| M[Merge to main]
    M --> CD
    subgraph CD [CD: on push to main]
        O[Assume AWS role via OIDC] --> I[docker build<br/>tag = git SHA]
        I --> E[Push to ECR]
        E --> T[New ECS task definition revision]
        T --> U[Update ECS service<br/>rolling deploy]
        U --> W[Wait for services-stable<br/>ALB health checks]
    end
    W -->|healthy| Done[Live]
    W -->|unhealthy| RB[Circuit breaker rolls back<br/>to previous revision]
```

- **No long-lived AWS keys** in GitHub: the workflow gets short-lived credentials through **OIDC**, with an IAM role trusted only for this repo's `main` branch.
- Images are tagged with the **git SHA**, so every deploy can be traced to a commit and rolled back by redeploying an older tag.
- ECS **deployment circuit breaker** with rollback on: if new tasks never become healthy, ECS returns to the last working revision on its own.
- Branch protection on `main`: PR + green CI required.
- Test pyramid in CI:
  | Level | Tool | Count (rough) |
  |---|---|---|
  | Unit | JUnit 5 + Mockito (services, domain rules) | many, milliseconds each |
  | Slice | `@WebMvcTest` (controllers + security), `@DataJpaTest` (queries) | medium |
  | Integration | `@SpringBootTest` + Testcontainers (Postgres, Kafka) | a few full flows |

---

## 15. Observability

| Signal | How |
|---|---|
| **Logs** | JSON (Logback encoder) with `timestamp, level, service, requestId, userId, message`. CloudWatch Logs on AWS, `docker logs` locally. |
| **Tracing (light)** | `X-Request-Id` → MDC → copied into the event's `correlationId` → MDC in notification-service. One search finds a user action in both services. (Upgrade path: OpenTelemetry.) |
| **Metrics** | Actuator + Micrometer: HTTP rate/latency/errors, JVM heap/GC/threads, Hikari pool, Kafka consumer lag. Custom counters `jobs.created`, `applications.submitted`, `notifications.created`. |
| **Dashboards** | CloudWatch dashboard: requests, 5xx rate, p95 latency, CPU/memory, RDS connections. (Grafana + Prometheus locally as a stretch.) |
| **Alarms** | ALB 5xx > 5 in 5 min; unhealthy target count > 0; RDS CPU > 80%; DLT has messages. |
| **Health** | `/actuator/health` includes the DB; liveness/readiness split for Kubernetes. |
| **Runbook** | `RUNBOOK.md`: how to deploy, roll back, read logs, take a thread dump and heap dump. |

---

## 16. Scalability and reliability

### Scaling path
| Pressure | Response |
|---|---|
| More API traffic | Add ECS tasks (the app is stateless: JWT, no HTTP session) and ECS auto-scaling on CPU/request count |
| Heavy job reads | Redis cache; later an RDS read replica for search |
| Slow keyword search at millions of rows | Postgres full-text search (`tsvector`), then OpenSearch fed by the same events |
| DB connections run out as tasks grow | Size HikariCP per task (e.g. 10) × tasks < RDS `max_connections`; RDS Proxy later |
| More events | More partitions + more notification-service instances in the same consumer group |
| Notification spikes | Kafka absorbs them; consumers catch up at their own pace |

### Failure modes
| Failure | Effect | Mitigation |
|---|---|---|
| One job-api task crashes | Nothing visible | ALB stops routing to it; ECS starts a new one |
| Redis down | Slower reads | Fall through to DB; rate limiter fails open (logged) |
| Kafka down | Notifications delayed, API unaffected | Outbox keeps events until Kafka is back |
| notification-service down | Notifications delayed | Consumer resumes from its last committed offset |
| Bad deploy | New tasks fail health checks | Circuit breaker rollback; old tasks keep serving meanwhile |
| Bad migration | App won't start | Migrations are reviewed and tested in CI with Testcontainers; backward compatible; RDS snapshot before risky changes |
| RDS down | API returns 5xx, health turns DOWN | Automated backups + point-in-time restore; Multi-AZ in real production |

---

## 17. Design decisions and trade-offs

| # | Decision | Alternatives | Why this one |
|---|---|---|---|
| D1 | Modular monolith for the core + one extra service | Microservice per entity | Jobs/applications/users share transactions; splitting them adds network calls and distributed consistency problems for no benefit at this size |
| D2 | Layered design with interfaces from day 1 | Logic in controllers | Storage moved memory → JDBC → JPA, and local disk → S3, without changing services |
| D3 | PostgreSQL | MongoDB | Strongly relational data, needs unique constraints, joins and transactions |
| D4 | Flyway + `ddl-auto=validate` | `ddl-auto=update` | Versioned, reviewable, repeatable schema; Hibernate never surprises production |
| D5 | Stateless JWT + stored refresh tokens | Server sessions | Scales horizontally with no shared session store; refresh tokens give a way to log out |
| D6 | Ownership checks in the service | Only URL/role rules | Ownership needs the loaded entity; one place covers every entry point |
| D7 | 404 for jobs the caller can't see | 403 | Doesn't reveal that a hidden job exists |
| D8 | Kafka + outbox | Direct HTTP call to notification-service; `@Async` | Decoupled, durable, replayable; no lost events if the app crashes after commit |
| D9 | Idempotent consumer | Exactly-once Kafka transactions | Simpler, works across the DB boundary, and is the standard industry answer |
| D10 | Cache single jobs + public searches only | Cache everything | Per-user views have low hit rates and risk leaking data between users |
| D11 | Pre-signed S3 URLs | Stream files through the API | The app stays light; S3 handles bandwidth and access expiry |
| D12 | ECS Fargate | EC2, EKS, Lambda | No servers to manage, cheaper than EKS, and a long-running Spring app suits it better than Lambda |
| D13 | Kafka and Redis off on AWS | MSK, ElastiCache always on | They bill by the hour even when idle; feature flags + the outbox keep the design intact. Shown working locally. |
| D14 | Money as whole numbers + currency | `double` | Floating point can't represent money exactly |
| D15 | Optimistic locking (`@Version`) | Pessimistic locks | Conflicts are rare; no lock waits; the loser gets a clear 409 |

---

## 18. Future extensions

- **API gateway** (Spring Cloud Gateway or AWS API Gateway) once there are several public services: one entry point, central auth and rate limiting.
- **Search service** on OpenSearch, kept in sync from `job-events` (a new topic for job created/updated/closed).
- **Real email/SMS** in notification-service via SES, with user preferences.
- **Saga** for "close job → auto-reject pending applications → notify everyone".
- **RS256 / OAuth2** with an identity provider (Cognito/Keycloak), so services only hold a public key.
- **Audit log** of every status change (who, when, from, to), also fed by events.
- **Frontend** (React) served from S3 + CloudFront, talking to the API through CORS.
