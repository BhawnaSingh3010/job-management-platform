# Week 1 Build Guide: Core Java (learn by implementing)

## How to use this guide

For every step:

1. **Read the concept** (15–30 min). Use the links or ask Claude: "explain X with an example".
2. **Implement it yourself.** Don't copy-paste solutions. Getting stuck is where the learning happens.
3. **Run it** from the project folder:
   ```
   mvn -q compile
   java -cp target/classes com.jobplatform.App
   ```
4. **Ask for a review**: tell Claude "review step N". You'll get feedback like a senior dev would give on a PR.
5. **Answer the interview questions** at the end of the step out loud or in notes.

### Rules for yourself
- Stuck for more than 20 minutes? Ask for a **hint**, not the answer.
- Every step must compile and run before you move on.
- Commit after each step (`git commit -m "Step N: ..."`). Your commit history becomes your progress log.

---

## Target design for Week 1

We use the same layers Spring Boot uses, so in Week 2 you only swap the plumbing, not the design.

```
com.jobplatform
├── App.java                    -> console menu (later: Spring Boot main class)
├── model/                      -> data: Job, JobStatus, User, Role
├── exception/                  -> custom exceptions
├── repository/                 -> storing/loading data (HashMap, later: file, later: PostgreSQL)
└── service/                    -> business rules (validation, search, filtering)
```

**Golden rule:** `App` talks only to `service`. `service` talks to `repository`. Nobody skips a layer.

---

## Step 1 (Day 1): The `Job` class: OOP and encapsulation

**Concepts:** classes vs objects, encapsulation, constructors, `equals`/`hashCode`, immutability, `LocalDateTime`, enums.

**Build:** complete the TODOs in `src/main/java/com/jobplatform/model/Job.java`. Read `JobStatus.java` first; it's a finished example.

**Done when:** in `App.main` you can create a Job, print it, move it DRAFT → OPEN → CLOSED, and trying CLOSED → OPEN throws an exception.

**Interview questions**
- What is encapsulation, and how does your `Job` class enforce it?
- Why override `equals()` and `hashCode()` together? What breaks in a `HashMap` if you don't?
- Why is `status` changed through a method (`changeStatus`) and not a plain setter?

---

## Step 2 (Day 2): Repository: Collections and HashMap

**Concepts:** `List` vs `Set` vs `Map`, `ArrayList` vs `LinkedList`, **HashMap internals** (buckets, hashing, collisions, treeification at 8, resize at 0.75 load factor), `Optional`, interfaces.

**Build:**
1. `repository/JobRepository.java`, an **interface** with:
   `Job save(Job job)`, `Optional<Job> findById(Long id)`, `List<Job> findAll()`, `boolean deleteById(Long id)`
2. `repository/InMemoryJobRepository.java` implements it using `Map<Long, Job>`.
   - It generates ids (1, 2, 3…). Think about how the id gets into the `Job` (package-private setter? constructor?).

**Done when:** you can save 3 jobs, find one by id, list all, delete one.

**Interview questions**
- Walk through what happens inside `HashMap.put()`.
- Why return `Optional<Job>` instead of `null`?
- Why program to the `JobRepository` interface instead of the class? (This is the "D" in SOLID, and it's exactly how Spring works.)

---

## Step 3 (Day 3): Service layer: exceptions and generics

**Concepts:** checked vs unchecked exceptions, custom exceptions, try/catch/finally, try-with-resources, generics (`<T>`, bounded types `<T extends ...>`), SOLID (Single Responsibility).

**Build:**
1. `exception/JobNotFoundException.java`, which extends `RuntimeException`.
2. `service/JobService.java`, which receives a `JobRepository` **through its constructor** (this is manual dependency injection; Spring automates it in Week 2).
   - `createJob(...)`, `getJob(id)` (throws `JobNotFoundException`), `publishJob(id)`, `closeJob(id)`, `deleteJob(id)`
3. Bonus (generics): turn the repository into `Repository<T, ID>` so it could store any entity. Compare it with Spring's `JpaRepository<T, ID>` signature.

**Interview questions**
- Checked vs unchecked exceptions: when would you use each?
- Why does `JobService` take the repository in its constructor instead of doing `new InMemoryJobRepository()` itself?

---

## Step 4 (Day 4): Search and filtering: Streams and lambdas

**Concepts:** lambdas, functional interfaces (`Predicate`, `Function`, `Comparator`), Stream API (`filter`, `map`, `sorted`, `collect`, `groupingBy`), method references.

**Build:** in `JobService`, add:
- `searchByTitle(String keyword)`: case-insensitive contains
- `filterByLocation(String location)`
- `filterBySalaryRange(double min, double max)`
- `getJobsSortedBy(String field, boolean ascending)`: salary or createdAt
- `countJobsByStatus()` returns `Map<JobStatus, Long>` (use `Collectors.groupingBy`)
- `getPage(int page, int size)` (pagination with `skip` / `limit`; you'll build this again with real SQL in Week 3)

**Interview questions**
- Difference between `map` and `flatMap`?
- Are streams lazy? What does that mean?
- Intermediate vs terminal operations?

---

## Step 5 (Day 5): File persistence and the console menu

**Concepts:** `java.nio.file.Files`, `Path`, reading/writing text, try-with-resources, `Scanner`, input validation.

**Build:**
1. `repository/FileJobRepository.java` implements `JobRepository` and saves jobs to `data/jobs.csv`.
   Swap it into `App` by changing **one line**. That's the payoff of the interface from Step 2.
2. A console menu in `App`: 1) Create job 2) List 3) Search 4) Publish/Close 5) Delete 0) Exit.
   Bad input (letters instead of numbers, unknown id) must print an error, **not crash**.

**Interview questions**
- What is try-with-resources and what interface does a resource need to implement?
- What happens to your data if the program crashes halfway through writing the file? How might you prevent that?

---

## Step 6 (Day 6): Concurrency, JVM and tests

**Concepts:** threads, `ExecutorService`, race conditions, `synchronized`, `ConcurrentHashMap`, `AtomicLong`; JVM memory (heap vs stack, GC basics); JUnit 5.

**Build:**
1. Write a small test harness: 10 threads each creating 100 jobs at the same time in `InMemoryJobRepository`.
   - First run it as-is. Do you get 1000 jobs? Duplicate ids? (You'll likely see bugs; that's the point.)
   - Fix with `ConcurrentHashMap` + `AtomicLong`. Explain why it now works.
2. Add JUnit 5 to `pom.xml` (ask Claude to help) and write tests for `JobService`:
   create, status transitions, not-found exception, search.

**Interview questions**
- What is a race condition? Show the one you found.
- `HashMap` vs `ConcurrentHashMap` vs `Collections.synchronizedMap`?
- Where do objects live vs local variables? When is an object eligible for GC?

---

## End of Week 1 checklist
- [ ] All 6 steps compile and run
- [ ] App survives bad input without crashing
- [ ] Jobs persist across restarts (file)
- [ ] Concurrency bug reproduced **and** fixed
- [ ] At least 8 passing JUnit tests
- [ ] You can answer every interview question above without notes

**Next:** Week 2 turns `JobService` + `JobRepository` into a Spring Boot REST API, and most of your code moves over almost unchanged.
