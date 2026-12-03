# Job Management Platform: Full 8-Week Build Plan

This is the master plan. It tells you **what** to build and **in what order**, and how to know each step is finished. It never gives you code: you write all of it.

- `GUIDE.md` = detailed day-by-day steps for Week 1.
- `PLAN.md` (this file) = the whole journey, Weeks 1–8, up to a live hosted API.
- `API_CONTRACTS.md` = every endpoint and event: request, response, rules, errors, who can call it.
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

1. **Daily rhythm (2–3 hours):** about 30 minutes reading, then 1.5–2 hours building, then 15 minutes on interview questions and a commit.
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

### Domain model (design it yourself, then compare)
| Entity | Key fields | Relationships |
|---|---|---|
| **User** | id, name, email (unique), passwordHash, role, createdAt | one employer has many Jobs; one candidate has many Applications |
| **Job** | id, title, description, location, salaryMin/Max, status (DRAFT/OPEN/CLOSED), createdAt, updatedAt | belongs to one employer; has many Applications |
| **Application** | id, status (APPLIED → REVIEWING → INTERVIEW → OFFERED / REJECTED), resumeKey, appliedAt | belongs to one Job and one Candidate; a candidate can apply **once** per job |
| **Notification** (Week 5) | id, userId, type, message, read, createdAt | owned by the notification service |

### API surface (the endpoints you'll build by the end)
| Area | Endpoints (method and path) |
|---|---|
| Auth | `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/refresh` |
| Jobs | `GET /api/jobs` (search, filter, page, sort), `GET /api/jobs/{id}`, `POST /api/jobs`, `PUT /api/jobs/{id}`, `PATCH /api/jobs/{id}/status`, `DELETE /api/jobs/{id}` |
| Applications | `POST /api/jobs/{id}/applications`, `GET /api/me/applications`, `GET /api/jobs/{id}/applications`, `PATCH /api/applications/{id}/status` |
| Files | `POST /api/me/resume` (upload to S3), `GET /api/applications/{id}/resume` (pre-signed download link) |
| Admin | `GET /api/admin/users`, `PATCH /api/admin/users/{id}/role` |
| Ops | `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus` |

### Final architecture (Week 8)
```
Client (Postman / a simple frontend later)
   │
   ▼
AWS Application Load Balancer
   │
   ▼
job-api (Spring Boot, ECS Fargate) ──► RDS PostgreSQL
   │          │                    └─► Redis (ElastiCache, or skip on AWS to save cost)
   │          └─► S3 (resumes)
   ▼
Kafka topic "application-events"
   │
   ▼
notification-service (Spring Boot) ──► its own DB table / email log
```

---

## 2. Milestones (tag each one in git)

| Tag | End of | What works |
|---|---|---|
| `v0.1-core-java` | Week 1 | Console app, file persistence, threads, tests |
| `v0.2-rest-api` | Week 2 | Job CRUD over HTTP, in-memory storage |
| `v0.3-postgres` | Week 3 | Real database, migrations, relationships, applications |
| `v0.4-secure` | Week 4 | JWT login, roles, caching, 30+ tests |
| `v0.5-events` | Week 5 | Second service, Kafka notifications |
| `v0.6-docker` | Week 6 | Whole system starts with one `docker compose up` |
| `v0.7-aws` | Week 7 | Live public URL on AWS |
| `v1.0` | Week 8 | Push to main → tests → deploy automatically, plus monitoring |

**Rule:** don't start the next week until the current tag works end to end. One unfinished step is fine; a broken build is not.

---

## Week 1: Core Java (follow `GUIDE.md`)

**Goal:** a console job manager built on the same layers Spring uses: model, repository, service, app.

Do Steps 1–6 in `GUIDE.md`. Setup is done; your next task is **Step 1** (`Job.java` TODOs).

**Extra for this plan:** at the end of the week, also add simple `User` and `Role` model classes (no logic yet). You'll need them in Week 3/4, and it's good practice to design them while OOP is fresh.

**Exit check:** the `GUIDE.md` checklist is fully ticked → tag `v0.1-core-java`.

---

## Week 2: Spring Boot REST API

**Goal:** turn your Week 1 service + repository into a REST API. Storage stays in memory for this week.

### Learn
IoC and Dependency Injection, beans and the application context, how auto-configuration decides what to create, the request lifecycle (DispatcherServlet → controller → service → repository), HTTP methods and status codes, REST resource naming, DTOs versus entities, Bean Validation, `@ControllerAdvice`, `application.yml` and profiles.

### Build
1. **Convert to Spring Boot.** Add the Spring Boot parent and the web starter to `pom.xml`. Turn `App` into the Spring Boot main class. Move the console menu out (or delete it). *Done when* the app starts on port 8080 and `GET /actuator/health` returns UP (add the actuator starter).
2. **Wire your existing layers as beans.** Make the repository and service Spring beans using constructor injection. Your `JobService` should need **zero** logic changes. That's the payoff of Week 1's design. *Done when* the service is injected with no `new` anywhere.
3. **Controller + DTOs.** Build `JobController` with the Jobs endpoints from section 1. Use separate request and response DTOs, never the model directly. Decide where mapping lives (a small mapper class). *Done when* full CRUD works in Postman.
4. **Validation + global errors.** Validate request DTOs (title not blank, salaryMin ≤ salaryMax, and so on). Create one global exception handler that returns a consistent error JSON (timestamp, status, message, path, field errors). Map `JobNotFoundException` → 404 and validation failures → 400. *Done when* bad input never produces a stack trace or a 500.
5. **Search, filter, paging over HTTP.** Expose your Week 1 Step 4 stream methods as query parameters on `GET /api/jobs` (`keyword`, `location`, `minSalary`, `page`, `size`, `sort`). Return a page wrapper (items, page, size, totalItems, totalPages).
6. **Profiles + docs.** Create `dev` and `prod` profiles (for example a different log level). Add springdoc-openapi so you get Swagger UI. Save a Postman collection in the repo.

### Interview questions
- What is IoC? How does Spring decide which bean to inject?
- `@Component` vs `@Service` vs `@Repository` vs `@Bean`?
- Why use DTOs instead of returning entities?
- PUT vs PATCH; 200 vs 201 vs 204; 400 vs 404 vs 409 vs 422?
- What does `@SpringBootApplication` actually do?

**Exit:** tag `v0.2-rest-api`.

---

## Week 3: PostgreSQL + Hibernate/JPA

**Goal:** real persistence with proper relationships, and add Users and Applications.

### Learn
SQL (SELECT, JOINs, GROUP BY/HAVING, subqueries), normalization (1NF–3NF), indexes (B-tree, composite, when an index is *not* used), `EXPLAIN ANALYZE`, transactions + ACID + isolation levels, JDBC basics, JPA entity lifecycle, `@OneToMany`/`@ManyToOne`, lazy vs eager loading, the N+1 problem, Flyway.

### Build
1. **SQL first, no Java.** Run PostgreSQL (in Docker: one `docker run` command; ask Claude to explain it). Design the `users`, `jobs` and `applications` tables **on paper**: keys, foreign keys, unique constraint on (job_id, candidate_id), NOT NULL, CHECKs. Write them as a Flyway migration file `V1__init.sql`. Insert sample rows by hand and practice 10 queries: jobs per employer, applications per job, top locations, and so on.
2. **(Optional but valuable) Plain JDBC.** Write one `JdbcJobRepository` with raw JDBC so you feel the pain JPA removes. Swap it in through your interface. That's the third storage implementation using the same interface.
3. **JPA entities + Spring Data.** Map the entities and replace your repository with a Spring Data `JpaRepository`. Set `ddl-auto` to `validate` so Flyway owns the schema and Hibernate only checks it. *Done when* the Week 2 API works unchanged against Postgres.
4. **Users + Applications.** Add the Applications endpoints. Enforce "apply once per job" and "can only apply to OPEN jobs" in the service, **and** with the DB constraint.
5. **Query performance.** Turn on SQL logging. Find an N+1 (for example, listing applications with their job titles), prove it from the logs, fix it with a fetch join or an entity graph. Add indexes for your search filters and show the improvement with `EXPLAIN ANALYZE` on a table seeded with 100k rows.
6. **Transactions.** Mark the service methods transactional with intent: read-only for reads. Write down which operation needs a transaction and why. Try a failure partway through a method and confirm it rolls back.

### Interview questions
- Explain the N+1 problem and two ways to fix it.
- Lazy vs eager: what is `LazyInitializationException` and why does it happen?
- What do the 4 isolation levels prevent? What is Postgres's default?
- When does an index *not* help?
- Why Flyway instead of `ddl-auto=update`?

**Exit:** tag `v0.3-postgres`.

---

## Week 4: Security, Testing, Redis

**Goal:** make the API safe, fast and trustworthy.

### Learn
The Spring Security filter chain, password hashing (BCrypt), JWT structure (header, payload, signature) plus access vs refresh tokens, stateless sessions, `@PreAuthorize`, OAuth2 concepts (just the flows, no need to build), JUnit 5, Mockito, `@WebMvcTest` vs `@DataJpaTest` vs `@SpringBootTest`, Testcontainers, cache-aside pattern, TTL, invalidation, rate limiting (token bucket).

### Build
1. **Register + login.** Hash passwords. Login returns an access token (about 15 minutes) and a refresh token. The JWT secret comes from an environment variable, never from the code or a committed file.
2. **JWT filter + roles.** Every request except register, login, health and docs needs a valid token. Apply the role rules from section 1, including **ownership**: an employer can only edit *their own* jobs. *Done when* you have a Postman test matrix showing who gets 200 vs 401 vs 403.
3. **Unit tests.** Use Mockito to test `JobService` and `ApplicationService`: every business rule, every exception.
4. **Slice + integration tests.** Controller tests with `@WebMvcTest` (including security), repository tests with `@DataJpaTest`, and one full-flow test using **Testcontainers Postgres**. *Done when* `mvn verify` runs 30+ tests green.
5. **Redis caching.** Run Redis in Docker. Cache `GET /api/jobs/{id}` and popular searches. Evict when a job changes. Prove it with logs (the second call doesn't hit the DB).
6. **Rate limiting.** Limit login attempts per IP (for example 5 per minute) using Redis or Bucket4j. Return 429.

### Interview questions
- Walk through what happens to a request inside the Spring Security filter chain.
- Where would you store a JWT on the client, and what are the risks?
- How do you log out a user when using stateless JWTs?
- Mock vs stub vs spy? When would you *not* mock?
- Cache invalidation strategies; what's a cache stampede?

**Exit:** tag `v0.4-secure`.

---

## Week 5: Microservices + Kafka

**Goal:** a second service that reacts to events asynchronously.

### Learn
Monolith vs microservices (and why you'd usually start with a monolith), sync (REST) vs async (messaging), Kafka brokers, topics, partitions, offsets, consumer groups, delivery guarantees (at-most/at-least/exactly-once), idempotency, retries plus dead-letter topics, the outbox pattern, Saga (choreography vs orchestration), API Gateway and service discovery (concepts only).

### Build
1. **Restructure into a multi-module Maven project:** `job-api`, `notification-service`, and a small `common-events` module holding shared event classes.
2. **Kafka locally** with Docker (KRaft mode, no ZooKeeper). Create topic `application-events`.
3. **Produce events.** When a candidate applies or an application's status changes, `job-api` publishes an event (eventId, type, applicationId, candidateId, jobId, timestamp). Choose the message key on purpose: which key keeps one application's events in order?
4. **Consume events.** `notification-service` stores a Notification and logs a "sent email". Expose `GET /api/me/notifications`.
5. **Make it robust.** Process each `eventId` only once (idempotent consumer). Add retries with backoff plus a dead-letter topic. Test it by forcing the consumer to fail.
6. **(Stretch) Outbox pattern.** Save the event in an `outbox` table in the same transaction as the application, and publish it from there. Explain what problem this solves.

### Interview questions
- How does Kafka guarantee ordering, and only within what scope?
- What happens when a consumer in a group dies? (rebalancing)
- How do you make a consumer idempotent?
- Why is "save to DB, then send to Kafka" unsafe without an outbox?
- When would you *not* split into microservices?

**Exit:** tag `v0.5-events`.

---

## Week 6: Linux + Docker

**Goal:** the whole system starts with one command, on any machine.

### Learn
Linux basics (filesystem layout, permissions, processes, `systemctl`, `journalctl`, `grep`/`tail`/`less`, `curl`, `ss`/`netstat`), SSH keys, networking (DNS, TCP vs UDP, ports, HTTP/HTTPS, what a load balancer does), Docker images vs containers, layers + caching, multi-stage builds, volumes, networks, Compose, health checks.

Practice Linux inside **WSL2 Ubuntu** on your machine. That's the same environment you'll be on later in EC2/containers.

### Build
1. **Dockerfile for each service.** Multi-stage: a Maven build stage, then a small JRE runtime stage. Run as a non-root user. Use the container memory settings for the JVM. *Done when* each image is under about 250 MB.
2. **docker-compose.yml** with postgres, redis, kafka, job-api and notification-service: named volumes for data, health checks, `depends_on` with conditions, and an `.env` file for secrets (already git-ignored).
3. **Externalize all config.** Every URL, password and secret comes from environment variables. Profiles: `local`, `docker`, `prod`.
4. **Debug practice.** Break things on purpose (wrong DB password, Kafka down, port clash) and fix them using only `docker logs`, `docker exec` and `docker inspect`. Write down what each failure looked like.
5. **README "Run locally" section:** clone → `docker compose up` → working API. Have a friend (or a fresh folder) try it.

### Interview questions
- Image vs container? What is a layer and why does the order of Dockerfile instructions matter?
- Why multi-stage builds?
- How do containers in Compose find each other by name?
- What happens when you type a URL into a browser? (DNS → TCP → TLS → HTTP)
- How do you find which process is using port 8080 on Linux?

**Exit:** tag `v0.6-docker`.

---

## Week 7: AWS (hosting the project)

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
1. **IAM:** users, groups, roles, policies, least privilege. Create a role for ECS tasks that can read only your secrets and your S3 bucket.
2. **EC2 (learning step):** launch an instance, SSH in, install Docker, run your image, open the port in the security group, hit it from your browser. Then **terminate** it. You've just felt what ECS automates.
3. **VPC + Security Groups:** draw your network: public subnets (ALB), private subnets (ECS tasks, RDS). Security group chain: internet → ALB:443 → app:8080 → RDS:5432. *Cost tip:* to avoid NAT Gateway charges while learning, you may place tasks in public subnets with a locked-down security group. Understand why production wouldn't do that.
4. **RDS:** create Postgres. Flyway migrates the schema on app start. Verify from the app, not by opening the DB to the internet.
5. **ECR + ECS Fargate:** push the image, create a task definition (env vars, secrets from Secrets Manager, CloudWatch logging), a service and an ALB target group with a health check on `/actuator/health`.
6. **S3:** implement resume upload/download in the app with pre-signed URLs. The bucket stays private.
7. **CloudWatch:** find your logs, create one alarm (for example 5xx count or unhealthy targets).
8. **(Optional) Domain + HTTPS:** Route 53 domain plus a free ACM certificate on the ALB.

### Interview questions
- IAM user vs role? Why do ECS tasks use a task role?
- Public vs private subnet? What does a NAT Gateway do?
- Security group vs NACL?
- ECS vs EKS vs EC2 vs Lambda: when would you pick each?
- How does your app get its DB password on AWS without it being in the image?

**Exit:** a public URL works → tag `v0.7-aws`. Record a 2–3 minute demo video, then scale the service to 0 / stop RDS if you aren't using it.

---

## Week 8: CI/CD, Monitoring, Kubernetes

**Goal:** push to `main` → tested, built and deployed automatically, and you can see what it's doing in production.

### Learn
CI vs CD, GitHub Actions (workflows, jobs, caching, secrets, environments), **OIDC from GitHub to AWS** (no long-lived keys), rolling vs blue-green vs canary, Actuator + Micrometer, structured (JSON) logs + correlation IDs, Prometheus/Grafana concepts, Kubernetes: Pods, Deployments, Services, ConfigMaps, Secrets, probes.

### Build
1. **CI workflow:** on every pull request, run Maven build + all tests (Testcontainers works on GitHub runners) and upload the test report. Protect `main` so a PR must pass CI before it can merge.
2. **CD workflow:** on merge to `main`, build the image, tag it with the git SHA, push to ECR, update the ECS service, and wait for it to be healthy. Authenticate with an OIDC role, never with access keys stored in GitHub.
3. **Rolling deploy + rollback:** deploy a deliberately broken version, watch the ALB health check stop it, and roll back. Write down the steps in a `RUNBOOK.md`.
4. **Observability:** expose Actuator metrics, add custom metrics (jobs created, applications submitted), JSON logs with a request/correlation ID passed from job-api through Kafka to notification-service. Make a CloudWatch dashboard with requests, errors, latency and JVM memory.
5. **Kubernetes fundamentals (locally, with minikube or kind):** write Deployment, Service, ConfigMap and Secret manifests for job-api + Postgres. Add liveness/readiness probes, scale to 3 replicas, kill a pod, watch it come back. (EKS is awareness-only; don't pay for it.)
6. **Production debugging drill:** simulate a slow query and a memory leak. Find them using logs, metrics, a thread dump and a heap dump.

### Interview questions
- Walk through your pipeline from `git push` to production.
- Rolling vs blue-green vs canary: trade-offs?
- Liveness vs readiness probe?
- How would you debug "the API is slow in production"?
- Deployment vs Pod vs Service in Kubernetes?

**Exit:** tag `v1.0`. 🎉

---

## 3. Portfolio finish (spread across Week 8, about 3 hours)

- **README.md:** what it is, architecture diagram, tech stack, live URL (or demo video link), how to run locally, API docs link, design decisions and trade-offs (for example "why Kafka is local-only on AWS").
- **ARCHITECTURE.md:** HLD (the diagram + data flow) and LLD (entity diagram, key class responsibilities, the event schema).
- **Resume bullet points:** quantify them, for example "reduced job-search latency from X ms to Y ms with Redis caching" and "CI/CD pipeline deploying to ECS Fargate in under N minutes".
- Pin the repo on your GitHub profile.

---

## 4. If you fall behind

Eight weeks is tight. Protect these in order and cut from the bottom:

1. **Never cut:** Weeks 1–3 (Java, Spring Boot, Postgres/JPA), security + tests from Week 4, Docker, one working AWS deploy, CI.
2. **Can shrink:** Redis to just one cached endpoint; Kafka to a single producer + consumer with no outbox; Kubernetes to reading + one minikube exercise.
3. **Can postpone until after Week 8:** OAuth2 implementation, custom domain/HTTPS, the outbox pattern, Grafana.

Use Sundays as a buffer day to catch up, not to start new topics.

---

## 5. Weekly self-check (every Sunday, about 20 minutes)

- [ ] This week's tag is pushed and everything runs from a clean clone
- [ ] I can explain every interview question without notes
- [ ] I asked Claude to "review week N" and fixed the important findings
- [ ] I wrote 3–5 lines in a `LEARNING_LOG.md`: what clicked, what's still confusing
