# Job Management Platform: Advanced Build Plan (v2)

This is the master plan. It says **what** to build, **in what order**, and **how to know each chunk is finished**. It never gives you code: you write all of it.

**Re-planned:** Friday 11 December 2026 · **Start:** Sunday 13 December 2026 · **Target `v1.0`:** Monday 15 March 2027 · **Buffer until:** Saturday 27 March 2027 · **Pace:** 2–3 hours a day, Sunday to Friday; Saturday is the buffer day.

> **Why v2:** the first plan was a learning path for a beginner (console app, then a monolith, then one extra service). You have 2.5 years of experience, so v2 drops the basics and treats this as a **production-style, event-driven microservices platform**. It is the kind of system you'd be asked to design in a senior interview, and you'll have actually built and run it.

### Assumptions (change them here if they're wrong)
| Assumption | Effect on the plan |
|---|---|
| 2–3 hours a day stays the pace | About 13 weeks to `v1.0`. With more hours, chunks shrink but their order stays the same |
| A small AWS budget (about $30–60 in total) | EKS is run as **spin up → work → `terraform destroy`**, never left on. See Chunk 9 |
| Laptop with 16 GB RAM or more | The full local stack is heavy. Use Docker Compose **profiles** to start only what the current chunk needs |
| You write all the code | Claude writes chunk guides, reviews PRs, gives hints and drafts docs only when you ask |

### Documents and how they relate
| File | Role | Status after this re-plan |
|---|---|---|
| `PLAN.md` (this file) | The whole journey, chunk by chunk | ✅ v2 |
| `ARCHITECTURE.md` | HLD/LLD, flows, decisions | ⚠️ **Out of date**: describes the old modular monolith. Rewritten in **Chunk 0** |
| `API_CONTRACTS.md` | Endpoints, events, rules | ⚠️ Most endpoint rules still hold; split into per-service OpenAPI + AsyncAPI specs in **Chunk 0** |
| `GUIDE.md` | Old Week 1 core-Java guide | ❌ Obsolete. Archive or delete it (your call) |
| `docs/adr/` | One file per architecture decision | 🆕 Created in Chunk 0. It replaces the D1–D15 table |

**Rule:** design first, code second. If what you build differs from the design, update the ADR/spec in the same PR.

**How to use Claude:**
- "write the detailed guide for Chunk N": a step-by-step guide for that chunk, like `GUIDE.md` but at senior level
- "give me a hint for Chunk N step M": a hint, not the answer
- "review my PR / review Chunk N": senior/staff-level review feedback
- "quiz me on Chunk N" / "mock system-design interview on this project"

---

## 0. Setup ✅ (completed 2026-12-03)

- Repo: https://github.com/BhawnaSingh3010/job-management-platform (branch `main`, `gh` logged in over HTTPS).
- Installed and verified: JDK 21.0.8, Maven 3.9.11, Git 2.48.1, GitHub CLI 2.103.3, Postman, VS Code Java/Spring/YAML/GitLens/WSL/Containers extensions, WSL2 Ubuntu, Docker Desktop 29.x, AWS CLI 2.43.2, kubectl 1.36, kind 0.33.0. Docker images pulled: `postgres:17-alpine`, `redis:7-alpine`, `apache/kafka`.

### Tools still needed (install at the start of the chunk that uses them, not before)
| Chunk | Tool |
|---|---|
| 1 | k6 (load testing) |
| 5 | (images only) OpenSearch + OpenSearch Dashboards |
| 6 | LocalStack (image) + `awslocal` |
| 8 | Helm 3, (optional) k9s |
| 9 | Terraform ≥ 1.10, tflint, checkov |
| 10 | Argo CD CLI, (optional) cosign |
| 1–10 | Trivy (image + IaC scanning) |

### Gotchas we already hit
- `wsl: command not found` means you're inside Ubuntu: use `wsl.exe` or `exit`.
- Docker "permission denied" in Ubuntu: reopen the session after enabling WSL integration (`wsl --shutdown`).
- `aws` not recognized: restart VS Code fully (stale PATH).
- Docker Desktop must be **running** before any `docker` command. Give it **≥ 10 GB RAM** in settings from Chunk 4 onward.

---

## 1. What you are building

### The product
Employers post jobs. Candidates search jobs with full-text search and facets, upload a resume, and apply. Employers move applications through a hiring pipeline. Everyone gets notified when something changes. Admins manage users. It is built as independently deployable services that talk mostly through events, runs on **Kubernetes (EKS) on AWS**, is provisioned with **Terraform**, and is deployed through **GitOps**. You can trace any request end to end.

### Roles
| Role | Can do |
|---|---|
| **CANDIDATE** | Register/login (OIDC), search jobs, upload resume, apply, withdraw, see own applications and notifications |
| **EMPLOYER** | Manage own company profile, create/edit/publish/close own jobs, review applications to own jobs, move them through stages |
| **ADMIN** | Everything, plus user and role management |

### Target architecture (v1.0)
```
                      Client (Postman/Bruno; optional frontend later)
                                   │  HTTPS, OAuth2 access token (OIDC + PKCE)
                                   ▼
                    AWS ALB  ──►  Gateway API (Envoy) in EKS
                                   │
                                   ▼
                         gateway-service (Spring Cloud Gateway)
                 routing · token check · Redis rate limit · correlation id
          ┌──────────────┬──────────┴───────┬──────────────────┬───────────────────┐
          ▼              ▼                  ▼                  ▼                   ▼
     user-service    job-service     application-service   search-service   notification-service
     (profiles,      (jobs: write    (applications,        (CQRS read side, (idempotent consumer,
      companies)      side, Redis     state machine,        OpenSearch)       email + in-app)
          │           cache)          resumes → S3)              ▲                  ▲
          ▼              ▼                  ▼                    │                  │
       user-db        job-db          application-db             │                  │
          │      (each service owns its DB; outbox table in each)│                  │
          └──────────────┴──── Debezium CDC (outbox) ───► Kafka + Schema Registry (Avro)
                                                          job.events · application.events · user.events
                                                          + retry topics + DLTs

  Keycloak (identity provider)         S3 → SQS → Lambda (resume validation)
  Observability: OpenTelemetry → Prometheus · Loki · Tempo · Grafana (SLOs, alerts)
  Delivery: GitHub Actions (CI, OIDC to AWS) → ECR → Argo CD (GitOps) → Argo Rollouts (canary)
  Infra: Terraform (VPC, EKS, RDS, S3, ECR, IAM/Pod Identity, Secrets Manager + External Secrets)
```

### Services and ownership
| Service | Owns (its own DB) | Publishes | Consumes | Talks to synchronously |
|---|---|---|---|---|
| **gateway-service** | nothing | — | — | all services (routing only) |
| **user-service** | users' profiles, companies | `user.events` | — | Keycloak Admin API |
| **job-service** | jobs | `job.events` | — | — |
| **application-service** | applications, resumes metadata, `job_snapshot` projection | `application.events` | `job.events` | job-service (fallback only, behind a circuit breaker) |
| **search-service** | OpenSearch `jobs` index | — | `job.events`, `user.events` | — |
| **notification-service** | notifications, processed_events | — | `application.events`, `job.events` | email (MailHog locally, SES on AWS) |
| **Keycloak** (off the shelf) | identities, credentials, roles | — | — | — |

**Core rule:** no service reads another service's database. Data crosses a boundary only through an API call or an event.

### Deliberate "we don't use X" decisions (each becomes an ADR, and each makes a strong interview answer)
| Not used | Instead | Why |
|---|---|---|
| Eureka / Spring Cloud Config Server | Kubernetes Services (DNS) + ConfigMaps/Secrets | The platform already provides discovery and config, so a second registry is redundant |
| Hand-rolled JWT auth service | Keycloak (OIDC) + Spring OAuth2 Resource Server | Writing your own identity provider is a security liability. This is what real teams do |
| Polling outbox relay | Debezium CDC with the Outbox Event Router | No polling load, ordering preserved, the industry-standard answer |
| JSON events without schemas | Avro + Schema Registry (BACKWARD compatibility) | Producers can't silently break consumers |
| MSK / ElastiCache always on | Strimzi Kafka + Redis inside EKS | Cost. The ADR shows when you'd switch to managed services |
| `kubectl apply` from CI | Argo CD pull-based GitOps | Git is the source of truth, CI never holds cluster credentials, drift is visible |
| Ingress-NGINX | Kubernetes Gateway API (Envoy Gateway) | Ingress-NGINX is retired. Gateway API is its successor |

### Repository layout (monorepo, multi-module Maven)
```
job-management-platform/
├── pom.xml                      parent + aggregator (Spring Boot, Spring Cloud, Testcontainers BOMs)
├── platform/
│   ├── platform-bom/            versions for everything
│   ├── common-starter/          YOUR Spring Boot starter: ProblemDetail errors, correlation id,
│   │                            security defaults, JSON logging, observability defaults
│   └── event-schemas/           Avro schemas → generated Java classes
├── services/
│   ├── gateway-service/  user-service/  job-service/
│   ├── application-service/  search-service/  notification-service/
│   └── resume-validator-lambda/
├── deploy/
│   ├── compose/                 docker-compose.yml with profiles: core, auth, events, search, obs
│   ├── keycloak/                realm export (no secrets)
│   ├── helm/                    library chart + per-service values
│   ├── k8s/kind/                kind cluster config
│   └── argocd/                  app-of-apps
├── infra/terraform/             modules/ + envs/dev/
├── load-tests/                  k6 scripts
├── docs/
│   ├── adr/  architecture/ (C4 diagrams)  api/ (OpenAPI)  events/ (AsyncAPI)
│   ├── runbooks/  postmortems/
└── .github/workflows/
```

---

## 2. Engineering standards: Definition of Done for every chunk

These apply from Chunk 0 onward. They separate a senior-level portfolio project from a tutorial project.

- [ ] Work on a **feature branch → PR → CI green → merge**. Never commit to `main` directly.
- [ ] Tests at the right level: domain unit tests, slice tests, **Testcontainers** integration tests (no H2, no mocked databases).
- [ ] Every non-obvious decision has an **ADR** (context, options, decision, consequences).
- [ ] OpenAPI / AsyncAPI / Avro specs updated in the same PR as the code.
- [ ] No secrets in git: `.env` is git-ignored, `.env.example` has placeholders only.
- [ ] Runs from a clean clone: `docker compose --profile <x> up` (later: `helm install`).
- [ ] From Chunk 7 on: every new feature ships with its metrics, logs and trace spans.
- [ ] A short entry in `LEARNING_LOG.md` (what clicked, what's still unclear) and a **measured number** wherever possible (latency, throughput, image size, deploy time). Those numbers become resume bullets.
- [ ] A git tag at the end of the chunk, after asking Claude to "review Chunk N".

---

## 3. Roadmap

### The chunks at a glance
| # | Chunk | Dates (Sat = buffer) | Days | Tag | Status |
|---|---|---|---|---|---|
| 0 | Re-baseline: design, ADRs, monorepo, CI | Sun 13 – Tue 15 Dec | 3 | `v0.1-foundation` | 🔲 |
| 1 | job-service: production-grade baseline | Wed 16 – Wed 23 Dec | 7 | `v0.2-job-service` | 🔲 |
| 2 | Identity (Keycloak), security, API gateway, user-service | Thu 24 – Thu 31 Dec ⚠️ Fri 25 off | 6 | `v0.3-secure-edge` | 🔲 |
| 3 | application-service, sync calls, resilience, contract tests | Sun 3 – Fri 8 Jan ⚠️ Fri 1 Jan off | 6 | `v0.4-resilient-sync` | 🔲 |
| 4 | Event backbone: Kafka, Avro, Debezium outbox, sagas, notifications | Sun 10 – Wed 20 Jan | 10 | `v0.5-event-driven` | 🔲 |
| 5 | CQRS search (OpenSearch) + Redis caching | Thu 21 – Wed 27 Jan | 6 | `v0.6-cqrs-search` | 🔲 |
| 6 | Files on S3 + serverless validation (LocalStack) | Thu 28 Jan – Tue 2 Feb | 5 | `v0.7-files` | 🔲 |
| 7 | Observability: OpenTelemetry, Grafana stack, SLOs | Wed 3 – Tue 9 Feb | 6 | `v0.8-observable` | 🔲 |
| 8 | Kubernetes locally: kind, Helm, operators, drills | Wed 10 – Thu 18 Feb | 8 | `v0.9-k8s` | 🔲 |
| 9 | AWS with Terraform: VPC, EKS, RDS, S3, IAM | Fri 19 Feb – Mon 1 Mar | 9 | `v0.10-aws` | 🔲 |
| 10 | CI/CD + GitOps: OIDC, Argo CD, canary releases | Tue 2 – Mon 8 Mar | 6 | `v0.11-gitops` | 🔲 |
| 11 | Hardening, performance, security, portfolio | Tue 9 – Mon 15 Mar | 6 | `v1.0` 🎉 | 🔲 |
| — | Buffer: catch-up, mock interviews | Tue 16 – Sat 27 Mar | — | — | 🔲 |

**Why this order:** each chunk creates the problem the next one solves. Chunk 3's synchronous call hurts, so Chunk 4 replaces it with events. Search on Postgres is limited, so Chunk 5 adds CQRS. Many services make debugging hard, so Chunk 7 adds tracing. Compose doesn't scale, so Chunk 8 moves to Kubernetes. Docker and CI are **not** separate chunks: every service gets a Dockerfile and a pipeline from the day it's born.

**Rule:** don't start the next chunk until the current tag works end to end from a clean clone.

### Progress log (one line a day)
| Date | Done | Next |
|---|---|---|
| Thu 3 Dec | Setup: tools installed, repo on GitHub | — |
| Sun 6 Dec | v1 `ARCHITECTURE.md` drafted; `Job` entity (Step 1) | Repository |
| Fri 11 Dec | Plain-Java repository, service and exceptions written; **plan re-written as v2 (advanced microservices)** | Chunk 0 |

---

## Chunk 0: Re-baseline: design before code (Sun 13 – Tue 15 Dec · 3 days)

**Goal:** the new architecture exists on paper with recorded decisions, and an empty multi-module build passes CI.

### Learn
DDD strategic design (bounded contexts, context maps, aggregates and consistency boundaries), the C4 model, ADRs, database-per-service and what you lose (joins, cross-entity transactions), sync vs async coupling, API-first design (OpenAPI 3.1) and AsyncAPI, monorepo vs polyrepo.

### Build
1. **Snapshot the old work.** Commit your current plain-Java code (Job, repository, service, exceptions) and tag it `v0.1-core-java`. That code moves into job-service in Chunk 1.
2. **Bounded contexts.** Write `docs/architecture/context-map.md`: each service, the data it owns, the events it publishes and consumes, and its sync dependencies (use the ownership table in section 1 as the starting point, then challenge it). Identify the aggregates (Job, Application, UserProfile) and their invariants.
3. **ADRs.** Create `docs/adr/` with a template. Migrate the still-valid decisions from `ARCHITECTURE.md` (D2–D11, D14, D15). Mark D1 (monolith), D12 (ECS) and D13 as **superseded**, and write new ADRs for every row of the "we don't use X" table plus: monorepo, Terraform vs CDK, database-per-service on one RDS instance.
4. **Rewrite the design docs.** Replace `ARCHITECTURE.md` with C4 level 1 and level 2 diagrams (Mermaid), the service table, the key flows (apply, close job, search, login) and the deployment views. Split `API_CONTRACTS.md` into `docs/api/<service>.yaml` (OpenAPI) and `docs/events/asyncapi.yaml`. Most endpoint rules carry over unchanged. *(Ask Claude to draft these if you like. You review and own every decision.)*
5. **Monorepo skeleton.** Parent POM with `dependencyManagement` (Spring Boot BOM, Spring Cloud release train, Testcontainers BOM; check start.spring.io for the current compatible versions), Maven Wrapper, Enforcer (Java version, dependency convergence, banned dependencies), a formatter (Spotless), `.editorconfig`. Empty modules for every service and library, all compiling.
6. **CI from day 1.** A GitHub Actions workflow: `./mvnw -B verify` on every PR, Maven cache, test report upload. Turn on branch protection for `main` (CI must pass).

**Done when:** an empty multi-module build is green in GitHub Actions, the ADRs are merged, and the new ARCHITECTURE.md is merged.

### Interview questions
- How did you decide the service boundaries? What would make you merge two services back together?
- Database-per-service: how do you answer a query that needs data from two services?
- Why a monorepo for microservices? What are the trade-offs?

---

## Chunk 1: job-service: production-grade baseline (Wed 16 – Wed 23 Dec · 7 days)

**Goal:** one service done *properly*. It sets the template every later service copies.

### Learn
Rich domain model vs anemic model, Spring Boot auto-configuration internals (`@Conditional…`, `@AutoConfiguration`, `@ConfigurationProperties`), ProblemDetail (RFC 9457), JPA traps (N+1, `open-in-view`, dirty checking, `@Version`), HikariCP sizing, offset vs keyset pagination, Java 21 virtual threads (and when they *don't* help), Testcontainers with `@ServiceConnection`, ArchUnit.

### Build
1. **Port the domain.** Move your `Job`/`JobStatus`/exceptions into `services/job-service`. Business rules and status transitions live **in the aggregate**, not the service. Use records for value objects (for example `SalaryRange` with `min ≤ max` and a currency) and sealed types where they fit.
2. **Persistence.** Postgres in Compose (profile `core`), Flyway, `ddl-auto=validate`, `open-in-view=false`, `@Version`, JPA auditing for `createdAt`/`updatedAt`.
3. **API (J1–J6).** Request/response DTO records + MapStruct, Bean Validation including a custom cross-field constraint, `201 + Location`, and **optimistic concurrency over HTTP**: return `ETag` from the version, require `If-Match` on PUT/PATCH, reply `412` on a mismatch.
4. **Search on Postgres (the v1 that Chunk 5 replaces).** Specifications + filters from J1, keyset (cursor) pagination for the public list, a `pg_trgm` index. Seed 100k+ rows, then capture `EXPLAIN ANALYZE` before and after the indexes. **Write down the numbers.**
5. **Build your own Spring Boot starter** (`platform/common-starter`): global ProblemDetail handler, `X-Request-Id` filter → MDC → response header, JSON structured logging defaults. Every later service gets these by adding one dependency.
6. **Scheduled work across replicas.** Auto-close jobs past their `closesAt` date with a scheduled task guarded by **ShedLock**. Run 2 replicas in Compose and prove only one executes.
7. **Tests.** Domain unit tests, `@WebMvcTest`, `@DataJpaTest` on Testcontainers Postgres, one `@SpringBootTest` end-to-end flow, and **ArchUnit** rules (controllers never touch repositories; the domain package has no Spring/JPA web imports). JaCoCo gate in CI.
8. **Container + performance baseline.** Multi-stage Dockerfile using Spring Boot layered jars, a non-root user, `MaxRAMPercentage`. Compare with Buildpacks or Jib in an ADR. Run a k6 test with virtual threads off and then on, and record the p95 and throughput for each.

**Done when:** `docker compose --profile core up` gives a working job-service, CI runs all tests, and your numbers are in `LEARNING_LOG.md`.

### Interview questions
- How does Spring Boot auto-configuration decide what to create? How did your starter use that?
- Why disable `open-in-view`? What is `LazyInitializationException` really telling you?
- ETag/`If-Match` vs `@Version`: how do they relate? Why 412 rather than 409?
- Offset vs keyset pagination: when does offset break down?
- Virtual threads: what problem do they solve, what is pinning, and how does pool sizing change?

**Resume bullet:** *"Cut job-search p95 from X ms to Y ms on 100k rows using trigram/composite indexes and keyset pagination."*

---

## Chunk 2: Identity, security and the edge (Thu 24 – Thu 31 Dec · 6 days; Fri 25 off)

**Goal:** real OAuth2/OIDC with Keycloak, a gateway in front of everything, and a second service (user-service).

### Learn
OAuth2 + OIDC flows (authorization code + PKCE, client credentials), JWT validation via JWKS and key rotation (`kid`), resource servers, token relay vs client credentials between services, Keycloak (realms, clients, roles, mappers), Spring Cloud Gateway, rate-limiting algorithms (token bucket, sliding window), CORS, defense in depth, OWASP API Top 10 (especially BOLA, broken object-level authorization).

### Build
1. **Keycloak in Compose** (profile `auth`) with a committed realm export: roles CANDIDATE/EMPLOYER/ADMIN, a public PKCE client for Postman/Bruno, and confidential clients for service-to-service calls. Client secrets come from env vars only.
2. **job-service as a resource server.** A custom `JwtAuthenticationConverter` (Keycloak roles → authorities), `@PreAuthorize` for roles, ownership checks in the domain/service, and 404 for jobs the caller can't see (old D7). Move the security defaults into `common-starter`.
3. **user-service.** Profiles + employer companies. Decide in an ADR: create the profile just-in-time on first login, or from Keycloak events. Admin endpoints U1/U2 call the Keycloak Admin API with client credentials.
4. **gateway-service.** Routes, token validation at the edge (services still validate too: defense in depth), a **Redis-backed rate limiter** keyed by user or IP, correlation-id generation, CORS, request-size limits, stripping of spoofable internal headers.
5. **Security tests.** MockMvc `jwt()` tests for every endpoint, plus an integration test with Testcontainers Keycloak. Automate the whole role matrix (old `API_CONTRACTS.md` section 12) as tests, not as a manual Postman run.

**Done when:** a user logs in through Keycloak with PKCE, calls the APIs through the gateway, and the role matrix tests are green in CI.

### Interview questions
- Why not build your own auth server? What does Keycloak give you that a JWT library doesn't?
- How does JWKS key rotation work without downtime?
- A JWT can't be revoked. How do you log a user out or ban them immediately?
- Validate at the gateway or at the service? Why did you do both?
- What is BOLA and where in your code is it prevented?

---

## Chunk 3: application-service, sync communication and resilience (Sun 3 – Fri 8 Jan · 6 days; Fri 1 off)

**Goal:** a third service that depends on another one over HTTP, and that survives when that dependency is slow or down.

### Learn
Declarative HTTP clients (`RestClient`, `@HttpExchange` interfaces), timeout budgets, Resilience4j (circuit breaker, retry with exponential backoff + jitter, bulkhead, time limiter), retry storms, idempotency keys, explicit state machines, consumer-driven contract testing, fault injection.

### Build
1. **application-service** with its own DB: an `Application` aggregate with an explicit transition table (APPLIED → REVIEWING → INTERVIEW → OFFERED / REJECTED, plus WITHDRAWN), apply-once enforced by a unique constraint, and `@Version`.
2. **Apply flow v1 (synchronous).** Check that the job is OPEN by calling job-service through an `@HttpExchange` client authenticated with client credentials. Set connect/read timeouts, retry only idempotent calls (with jitter), a circuit breaker and a bulkhead. Define the fallback deliberately: fail fast with `503 + Retry-After`, never silently accept.
3. **Idempotency-Key** on `POST /applications` (and job create): store the key, a request hash and the response. The same key returns the same response; the same key with a different body returns 422. Expire old keys.
4. **Fault injection.** In a Testcontainers test, put **Toxiproxy** between the two services. Add latency and connection resets, and prove the breaker opens, fails fast, and recovers.
5. **Contract tests.** Spring Cloud Contract (or Pact): job-service publishes stubs and application-service tests against them in CI. Renaming a field must break the build.
6. **Feel the pain.** Employer endpoints P3/P4 need the job's `employerId` on every call. Notice how much synchronous coupling you now have: this is the motivation for Chunk 4.

**Done when:** with job-service stopped, application-service answers fast and cleanly, and it recovers on its own when job-service comes back.

### Interview questions
- Why add jitter to retries? What is a retry storm?
- Explain the circuit breaker states and how you tuned the thresholds.
- How did you design idempotency keys? Where are they stored, and for how long?
- Contract tests vs integration tests vs end-to-end tests: what does each catch?

---

## Chunk 4: Event-driven backbone: Kafka, CDC outbox, sagas (Sun 10 – Wed 20 Jan · 10 days, the heaviest chunk)

**Goal:** services are coupled through **events**, not calls. No event is lost, duplicates are harmless, and schemas can evolve safely.

### Learn
Kafka internals (partitions, replication, ISR, `acks=all`, `min.insync.replicas`, the idempotent producer, transactions, consumer groups, cooperative rebalancing, lag), Avro + Schema Registry + compatibility modes, Kafka Connect + Debezium, the transactional outbox and CDC, choreography vs orchestration sagas, eventual consistency, compacted topics, poison pills.

### Build
1. **Infrastructure** in Compose (profile `events`): Kafka (KRaft), Schema Registry, Kafka Connect with Debezium, Kafka UI.
2. **Event contracts** (`platform/event-schemas`): Avro schemas for JobPublished/Updated/Closed and ApplicationSubmitted/StatusChanged, with a standard envelope (eventId, type, schema version, occurredAt, aggregateId, aggregateVersion, traceparent). The registry enforces BACKWARD compatibility, and CI checks compatibility before merge.
3. **Outbox + CDC.** job-service and application-service write an `outbox` row **in the same transaction** as the change. Debezium's Outbox Event Router publishes to `job.events` / `application.events`, keyed by aggregate id. Prove it: stop Kafka, make changes, start Kafka; every event arrives, in order per aggregate.
4. **Local projection replaces the sync call.** application-service consumes `job.events` into a `job_snapshot` table (status, employerId, title). The apply flow and the employer checks now read locally. Keep the Chunk 3 client + breaker only as a fallback for a missing snapshot (ADR: trade-offs and staleness).
5. **Choreography saga.** An employer closes a job → `JobClosed` → application-service rejects every active application (in batches, idempotently) → `ApplicationStatusChanged` → notifications. Handle the race where someone applies while the job is closing, and show how the system converges.
6. **notification-service.** An idempotent consumer (insert into `processed_events` in the same transaction), non-blocking retries with `@RetryableTopic` + DLT, email via MailHog, and N1/N2 endpoints. Optional: real-time push over SSE.
7. **Operations.** A DLT replay tool (admin endpoint or small CLI), a consumer-lag metric, a poison-message test, and a schema-evolution test (add an optional field: old consumers keep working; a breaking change is rejected).

**Done when:** you can show apply → notification, close job → auto-rejections → notifications, and replay from a DLT, all with Kafka restarted mid-flow.

### Interview questions
- What exactly does Kafka guarantee about ordering, and in what scope? How did you choose your keys?
- "Exactly once": what does it really mean, and why did you choose idempotent consumers instead?
- Polling outbox vs CDC: trade-offs? What happens if Debezium is down for an hour?
- What happens during a consumer-group rebalance? How do you avoid duplicate processing?
- Walk through a schema change that is BACKWARD compatible, and one that isn't.
- Choreography vs orchestration: when would you switch to an orchestrator?

**Resume bullet:** *"Designed an event-driven platform (Kafka, Avro, Debezium outbox) with zero lost events across broker outages and idempotent consumers."*

---

## Chunk 5: CQRS search + caching (Thu 21 – Wed 27 Jan · 6 days)

**Goal:** a dedicated read model for search, built from events, plus caching where it actually pays off.

### Learn
CQRS and read models, OpenSearch (inverted index, analyzers, mappings, BM25 relevance, aggregations, `search_after`), zero-downtime reindexing with aliases, Redis data structures, cache-aside vs write-through, stampede protection, staleness budgets.

### Build
1. **search-service** consumes `job.events` (and company names from `user.events`) → an OpenSearch index `jobs-v1` behind the alias `jobs`. Upserts are **version-aware**: ignore an event older than the stored version, so out-of-order delivery is safe.
2. **Search API:** full-text search with relevance (title boosted over description), filters (location, salary range, company, status), facets (counts per location and company), autocomplete, `search_after` pagination.
3. **Zero-downtime reindex:** create `jobs-v2` with a new mapping, rebuild it by replaying the topic with a fresh consumer group, then flip the alias. Write this up as a runbook.
4. **Routing + caching.** The gateway sends `GET /api/jobs` (search) to search-service. job-service keeps `GET /api/jobs/{id}` with a Redis cache-aside (`job:{id}`, TTL + eviction on change, falling back to the DB when Redis errors, stampede protection).
5. **Measure.** k6 search tests at 100k and 1M jobs, Postgres (Chunk 1) vs OpenSearch. Record the p95 and the cache hit ratio.

**Done when:** an employer publishes a job and it becomes searchable within seconds, and you have measured, written-down numbers.

### Interview questions
- Why CQRS here, and what does it cost? An employer publishes a job and can't find it in search yet: how do you handle that?
- How does an inverted index work? Why can't you change a field mapping in place?
- How do you invalidate caches correctly in a distributed system?

---

## Chunk 6: Files on S3 + serverless validation (Thu 28 Jan – Tue 2 Feb · 5 days)

**Goal:** resume uploads that never pass through your services, validated asynchronously by a serverless function. Everything is developed locally against LocalStack.

### Learn
S3 (pre-signed PUT/GET, SSE encryption, Block Public Access, lifecycle rules), AWS SDK v2 for Java, LocalStack, S3 → SQS → Lambda event pipelines, Lambda cold starts and SnapStart for Java.

### Build
1. **Upload:** the client asks for a pre-signed PUT URL (decide in an ADR which service owns resumes) and uploads directly to `s3://…/quarantine/{userId}/{uuid}.pdf`. The API never streams the bytes.
2. **Validation pipeline:** S3 ObjectCreated → SQS → **`resume-validator-lambda`** (Java 21, SnapStart) checks the size and the PDF magic bytes, then moves the file to `resumes/` or deletes it and reports the rejection. The owning service marks the resume `READY` or `REJECTED`.
3. **Download:** a 5-minute pre-signed GET, only for the owner or for an employer the resume was sent to (a BOLA check).
4. **Lifecycle rule:** delete quarantine objects after 1 day. All of it is tested with **Testcontainers LocalStack**.

**Done when:** upload → validation → `READY` → employer downloads, all working locally with no real AWS account involved.

---

## Chunk 7: Observability (Wed 3 – Tue 9 Feb · 6 days)

**Goal:** any request can be followed across every service and Kafka hop, and you have SLOs that page you when they're breached.

### Learn
Metrics, logs and traces (plus exemplars), OpenTelemetry and W3C `traceparent` propagation (including through Kafka headers), Micrometer, the RED and USE methods, SLIs/SLOs/error budgets and burn-rate alerts, PromQL basics, JFR, heap and thread dumps.

### Build
1. **Grafana stack** in Compose (profile `obs`): Prometheus, Loki, Tempo, Grafana (or the all-in-one `grafana/otel-lgtm` image for development).
2. **Distributed tracing** with Micrometer Tracing + OTLP. One trace must cover **gateway → application-service → outbox → Debezium → Kafka → notification-service**. Make the trace survive the CDC hop by storing `traceparent` in the outbox row.
3. **Metrics:** business counters (jobs published, applications submitted, notifications sent), consumer lag, circuit-breaker state, Hikari pool usage, JVM metrics, HTTP latency histograms.
4. **Logs:** Spring Boot structured JSON logging with `traceId`/`spanId`/`userId`, and log ↔ trace linking in Grafana.
5. **SLOs + alerts as code:** for example, 99% of searches under 300 ms and 99.5% availability on the apply path, with burn-rate alerts. Commit the dashboards as JSON.
6. **Incident drill:** inject a slow query and a memory leak, find both with traces, metrics, a **JFR** recording and a heap dump, then write a blameless **postmortem** in `docs/postmortems/`.

**Done when:** you can open one trace ID and see the whole apply → notify journey, and an injected failure fires an alert.

### Interview questions
- How does the trace context cross Kafka? What broke when you added CDC, and how did you fix it?
- "The API is slow in production": walk through your exact debugging steps using this stack.
- What is an error budget, and how would it change a team's release decisions?

---

## Chunk 8: Kubernetes locally: kind, Helm, operators (Wed 10 – Thu 18 Feb · 8 days)

**Goal:** the whole platform runs on a local multi-node cluster, deployed with Helm, and survives pod kills, node drains and rolling updates under load.

### Learn
Kubernetes architecture (API server, etcd, scheduler, kubelet), Pods/Deployments/Services/ConfigMaps/Secrets, liveness/readiness/startup probes, requests/limits and QoS classes, HPA, PodDisruptionBudgets, rolling-update settings, NetworkPolicy, the Gateway API, operators and CRDs, Helm templating, and Spring Boot on Kubernetes (graceful shutdown, probe health groups).

### Build
1. **Harden images:** a minimal or distroless JRE base, non-root user, read-only root filesystem, a clean **Trivy** scan (no criticals), and an SBOM.
2. **kind cluster** (config committed: 1 control-plane node + 2 workers) with Envoy Gateway (Gateway API) and metrics-server.
3. **Helm:** one **library chart** (`platform-service`) shared by every service: Deployment, Service, ConfigMap, Secret refs, probes, resources, HPA, PDB, ServiceAccount, and NetworkPolicy (default deny, explicit allows). Per-service values files, plus helmfile or an umbrella chart for the whole platform.
4. **Stateful dependencies through operators:** Strimzi (Kafka), CloudNativePG (Postgres), plus Keycloak, Redis, OpenSearch and the observability stack with small resource requests.
5. **Drills under k6 load:** kill pods, drain a node (the PDB is respected), do a rolling update with **zero 5xx** (graceful shutdown + readiness), and watch the HPA scale out. Record what happened in each.
6. **ADR:** why Kubernetes-native discovery and config instead of Eureka/Config Server.

**Done when:** `helmfile apply` (or `helm install`) brings up the full platform on kind, and every drill passes.

### Interview questions
- Liveness vs readiness vs startup probe: what goes wrong if you mix them up?
- Requests vs limits: what are the QoS classes, and what is an OOMKill vs CPU throttling?
- How do you get a zero-downtime rolling update with Spring Boot?
- What is an operator, and why run Kafka through Strimzi rather than a plain StatefulSet?

---

## Chunk 9: AWS with Terraform (Fri 19 Feb – Mon 1 Mar · 9 days)

**Goal:** all AWS infrastructure as code. `terraform apply` brings the platform up on EKS, and `terraform destroy` takes it down completely.

### ⚠️ Cost safety first (day 1, before anything else)
- MFA on root, an IAM Identity Center user for daily work, root never used again.
- **AWS Budgets** alerts at $10 / $25 / $50, plus Cost Anomaly Detection. Tag every resource (`project=jobplatform`).
- **Billed by the hour even when idle:** the EKS control plane (about $0.10/h), NAT Gateway, ALB, EC2 nodes and RDS. Expect very roughly **$0.25–0.50 per hour while the stack is up** (check current pricing). **Never leave it up overnight.**
- Work in sessions: `terraform apply` → work → `terraform destroy`. Keep a teardown checklist and check the billing console the next morning.

### Learn
IAM in depth (identity vs resource policies, trust policies, least privilege, permission boundaries), VPC design (subnets, route tables, NAT, VPC endpoints), EKS (managed node groups, **EKS Pod Identity** vs IRSA, the AWS Load Balancer Controller, the EBS CSI driver), RDS, Secrets Manager + **External Secrets Operator**, ECR, Terraform (remote state + locking, modules, plan/apply, drift, `for_each`), Route 53 + ACM.

### Build
1. **Terraform bootstrap:** remote state in S3 with native S3 locking, layout `infra/terraform/{modules,envs/dev}`. Use the community `terraform-aws-modules` for VPC/EKS, but be able to explain every resource they create. `fmt`, `validate`, `tflint` and `checkov` run in CI.
2. **Network:** a VPC across 2 AZs, public and private subnets, a single NAT Gateway (cost ADR), and VPC endpoints for S3 and ECR.
3. **EKS:** the cluster plus a managed node group on Spot instances. Add-ons: AWS Load Balancer Controller, External Secrets, metrics-server, EBS CSI. **Pod Identity** per service account (for example, only the resume owner service can read and write its S3 prefix).
4. **Data and storage:** RDS Postgres (`db.t4g.micro`, private, one database and one DB user per service), ECR repos with scan-on-push and lifecycle policies, and the Chunk 6 S3 + SQS + Lambda pipeline, now in Terraform.
5. **Deploy** the Chunk 8 Helm charts with `values-aws.yaml`: Kafka through Strimzi and Redis in-cluster (with an ADR on when you'd move to MSK/ElastiCache), secrets synced from Secrets Manager, and the ALB created by the Load Balancer Controller. Optional: a Route 53 domain + ACM certificate.
6. **Prove the IaC is real:** destroy everything, then `apply` from scratch and have the platform back in under ~30 minutes. Record a **demo video** while it's up.

**Done when:** a public HTTPS (or ALB) URL serves the platform, the demo is recorded, and the stack is destroyed with $0 still running.

### Interview questions
- How does EKS Pod Identity (or IRSA) give a pod AWS permissions without keys?
- EKS vs ECS vs Lambda: you chose EKS. When would ECS have been the better choice?
- Why does a NAT Gateway cost so much, and how do VPC endpoints help?
- Terraform state locking and drift: what happens if someone changes a resource in the console?
- Trace a secret from Secrets Manager to an environment variable in a pod.

---

## Chunk 10: CI/CD + GitOps (Tue 2 – Mon 8 Mar · 6 days)

**Goal:** merging to `main` ships to the cluster automatically and safely: tested, scanned, deployed progressively, and rolled back automatically.

### Learn
Monorepo pipeline design (path filters, building only affected modules), GitHub OIDC → AWS (no stored keys), supply-chain security (SBOM, image signing, provenance), GitOps with Argo CD (app-of-apps, sync waves), progressive delivery with Argo Rollouts (canary + metric analysis), environment promotion, zero-downtime database migrations (expand/contract).

### Build
1. **CI per service** (path-filtered): build → unit → integration (Testcontainers) → contract tests → quality gate (SonarCloud or equivalent) → Trivy + dependency scan + gitleaks → image tagged with the git SHA → push to ECR through an **OIDC role**. Optional: sign with cosign.
2. **GitOps CD:** CI only updates the image tag in `deploy/` (by PR or bot commit). **Argo CD** (on kind and on EKS) syncs the cluster. CI never runs `kubectl`.
3. **Canary releases:** Argo Rollouts for job-service: 10% → 50% → 100%, gated by Prometheus analysis (5xx rate, p95). Ship a deliberately broken build and watch it **roll back automatically**.
4. **Expand/contract migration:** rename a column across two releases with zero downtime. Document it in `docs/runbooks/`.
5. **Renovate or Dependabot**, semantic version tags, release notes generated from PRs.

**Done when:** a merged PR reaches the cluster with no manual step, and a bad release rolls itself back.

### Interview questions
- Walk through your pipeline from `git push` to production traffic.
- Push-based vs pull-based (GitOps) deployment: why did you choose GitOps?
- Rolling vs blue-green vs canary: trade-offs? How did your canary decide to roll back?
- How do you deploy a database schema change without downtime?

---

## Chunk 11: Hardening, performance, portfolio (Tue 9 – Mon 15 Mar · 6 days)

**Goal:** proof that it works under stress, a security review, and a portfolio that tells the story.

### Build
1. **End-to-end load test** (k6): a search-heavy scenario and an "apply spike" scenario. Find the first bottleneck, fix it, and re-measure.
2. **Chaos engineering** on kind with Chaos Mesh: pod kills, network latency to Kafka, a DB outage. Check that the SLO alerts fire and the system recovers.
3. **Security review:** go through the OWASP API Top 10 against your own API, write a one-page STRIDE threat model, and clean up the dependency/secret scan findings.
4. **Portfolio:** a README with the architecture diagram, a demo video, the tech stack, the ADR index, measured results, how to run locally (Compose) and on Kubernetes, plus the runbooks and postmortem. Pin the repo on your profile.
5. **Interview prep:** resume bullets with real numbers, then a mock system-design interview ("design a job portal") answered with *your* project, followed by a deep-dive round on each chunk.

**Exit:** tag `v1.0` 🎉

---

## 4. If you fall behind

Protect from the top and cut from the bottom:

1. **Never cut:** Chunk 1 quality bar (tests, Testcontainers, starter), Keycloak security, the Kafka outbox + idempotent consumers, Kubernetes with Helm, one real AWS deploy via Terraform, CI.
2. **Can shrink:** Avro → JSON Schema or versioned JSON (keep the ADR); Debezium → a polling outbox relay; OpenSearch → Postgres full-text search (CQRS stays as a design discussion); Lambda validation → synchronous validation; Argo Rollouts → plain rolling update + Argo CD.
3. **Can postpone until after v1.0:** contract tests, Chaos Mesh, SSE push, image signing, custom domain/HTTPS, multi-environment promotion.

If a chunk slips, push the later dates back and use the buffer (16–27 March). Update the table in section 3 so it stays honest.

### Stretch goals after v1.0 (high signal in 2027 interviews)
- **AI matching:** resume ↔ job matching with embeddings (Spring AI + pgvector), exposed as "recommended jobs".
- **Kafka Streams:** real-time analytics (applications per job, time-to-hire) into a compacted topic.
- **Orchestrated saga** (Temporal) for a multi-step hiring workflow; compare it with your choreography version.
- A small **frontend** (React/Next.js) with a BFF.

---

## 5. Weekly self-check (every Saturday, about 20 minutes)

- [ ] The current chunk's work is merged through PRs and CI is green
- [ ] Everything runs from a clean clone (Compose now, Helm from Chunk 8)
- [ ] ADRs and specs match the code
- [ ] I can answer this chunk's interview questions without notes
- [ ] I asked Claude to "review Chunk N" and fixed the important findings
- [ ] `LEARNING_LOG.md` updated, with at least one measured number
- [ ] (From Chunk 9) AWS billing console checked; nothing left running
