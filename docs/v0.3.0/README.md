# MiniJobRunner v0.3.0 — Concurrent JobRunner

**A persistent background job queue with Spring Boot, PostgreSQL and a bounded pool of concurrent workers.**

English | [Русский](README.ru.md) | [Project overview](../../README.md) | [v0.2.0](../v0.2.0/README.md)

This stage develops the sequential PostgreSQL-backed runner into a concurrent application. The learning goals are thread-pool admission, backpressure, competing SQL claims and cooperative shutdown. This document describes the v0.3.0 implementation and its deliberate limits.

## 1. Scope and changes

- Execute jobs through a dedicated pool of up to four platform threads.
- Separate scheduled submission in `JobPoller` from database claiming and execution in `JobWorker`.
- Keep pending jobs in PostgreSQL and avoid an additional executor backlog in application memory.
- Handle rejected submissions without claiming or losing a database job.
- Preserve conditional SQL state transitions when several workers choose the same candidate.
- Stop submissions, wait for workers and request interruption after a grace period.
- Add focused concurrency tests and retain standalone thread-pool and shutdown demonstrations.

The REST contract, three job types and database schema continue from v0.2.0. Virtual threads are outside this release; no virtual-thread implementation or demonstration is included. Automatic retries, recovery of abandoned `RUNNING` jobs and a complete distributed worker protocol are also outside its scope.

## 2. Technology stack

| Component | Implementation |
| --- | --- |
| Java | JDK 25; Gradle toolchain |
| Build | Gradle Wrapper, Groovy DSL |
| Application | Spring Boot 4, Spring MVC, embedded Tomcat |
| Persistence | Local PostgreSQL, pgJDBC, `JdbcTemplate`, HikariCP |
| JSON | Jackson 3, `tools.jackson.*` |
| Scheduling | Spring `@EnableScheduling` and `@Scheduled` |
| Concurrency | `ThreadPoolExecutor`, `SynchronousQueue`, `AbortPolicy`, platform threads |
| API documentation | Springdoc / Swagger UI |
| Logging | Lombok `@Slf4j`, SLF4J / Logback |
| Tests | JUnit Jupiter, Mockito, MockMvc, Awaitility, `CountDownLatch` |

The exact dependency versions belong to `build.gradle` and the Gradle wrapper configuration. The Spring Boot BOM manages supported dependency versions. The project uses manual SQL setup without Docker, Testcontainers, Flyway or Liquibase.

## 3. Local setup

Run commands from the repository root with JDK 25 and a local PostgreSQL server. The development setup uses separate application and test databases. Create them from an administrative connection, running each statement outside an explicit transaction and only if the database does not already exist:

```sql
CREATE DATABASE mini_job_runner;
CREATE DATABASE mini_job_runner_test;
```

Apply the existing [`schema.sql`](../../src/main/resources/db/schema.sql) once to each empty database. The schema contains the `jobs` table, its status constraint and the partial index for pending jobs. v0.3.0 does not require a schema change from v0.2.0.

```bash
psql -h localhost -p 5432 -U postgres -d mini_job_runner -v ON_ERROR_STOP=1 -f src/main/resources/db/schema.sql
psql -h localhost -p 5432 -U postgres -d mini_job_runner_test -v ON_ERROR_STOP=1 -f src/main/resources/db/schema.sql
```

The same script can be run in a graphical SQL client. It is not a repeatable migration: review existing objects instead of rerunning it against an initialized database.

| Setting | Default | Meaning |
| --- | --- | --- |
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/mini_job_runner` | Application database |
| `spring.datasource.username` | `${DB_USERNAME:postgres}` | Database account |
| `spring.datasource.password` | `${DB_PASSWORD:postgres}` | Database password |
| `spring.sql.init.mode` | `never` | Schema initialization is manual |
| `mini-job-runner.poll-interval-ms` | `1000` | Delay after a polling invocation returns |
| `mini-job-runner.demo.repository-enabled` | `false` | Optional repository demonstration |
| `logging.level.com.example.minijobrunner` | `DEBUG` | Application diagnostics |

`src/test/resources/application-test.yml` selects `mini_job_runner_test` and inherits the remaining configuration. Use environment variables for your actual credentials.

### Windows PowerShell

```powershell
java -version
.\gradlew.bat --version
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "your_local_password"
.\gradlew.bat bootRun
```

### Linux / macOS

```bash
java -version
./gradlew --version
export DB_USERNAME=postgres
export DB_PASSWORD='your_local_password'
./gradlew bootRun
```

Use `chmod +x gradlew` if the wrapper needs execution permission. To build the executable application, run `.\gradlew.bat bootJar` on Windows or `./gradlew bootJar` on Linux/macOS. The JAR is written to `build/libs`; its filename follows the project version in `build.gradle`. Run that file with `java -jar <path-to-jar>`.

Swagger UI: <http://localhost:8080/swagger-ui/index.html>  
OpenAPI JSON: <http://localhost:8080/v3/api-docs>  
OpenAPI YAML: <http://localhost:8080/v3/api-docs.yaml>

Running `MiniJobRunnerApplication` directly in IntelliJ IDEA is also suitable for the manual experiments. Configure its JDK and database environment variables in the run configuration.

## 4. Architecture and responsibilities

```mermaid
flowchart TD
    C[Client / Swagger UI] --> A[JobController]
    A --> S[JobService]
    S --> R[JobRepository / JdbcTemplate]
    R <--> D[(PostgreSQL jobs)]
    SCH[Spring Scheduler] --> P[JobPoller]
    P --> E[ThreadPoolExecutor]
    E --> W[JobWorker]
    W --> R
    W --> H[Job handlers]
    H -. result or exception .-> W
```

| Component | Responsibility |
| --- | --- |
| `JobController` | Expose POST and GET endpoints |
| `JobService` | Validate and serialize payloads, persist submissions and read snapshots |
| `JobRepository` | Execute SQL and enforce conditional state transitions |
| `JobExecutorConfiguration` | Configure the dedicated worker executor |
| `JobPoller` | Submit a bounded number of worker commands and coordinate executor shutdown |
| `JobWorker` | Find one candidate, attempt its claim, deserialize, execute and persist its outcome |
| Handler / request pairs | Validate typed input and perform the demonstration operations |

The scheduler performs short submissions. Handler work runs on `job-worker-*` threads. A submitted command means “try to process one pending job”; it does not carry an already claimed job ID. Database selection and claim therefore happen only after a worker starts the command.

`JobWorker` and the handlers are shared Spring beans. Per-job data stays in method-local variables, and handlers do not store mutable state for a current job. A `Job` record is an immutable snapshot; changing the database does not update a previously read record.

## 5. Executor, polling and backpressure

The dedicated `boundedJobExecutor` has the following configuration:

| Parameter | Value | Effect |
| --- | --- | --- |
| `corePoolSize` | `4` | Workers are created on demand up to this size |
| `maximumPoolSize` | `4` | At most four pool commands execute concurrently |
| `keepAliveTime` | `0`; core timeout disabled | Core workers are retained while the executor runs |
| Work queue | `SynchronousQueue<Runnable>` | Direct handoff with no internal task buffer |
| Rejection handler | `ThreadPoolExecutor.AbortPolicy` | Failed admission throws `RejectedExecutionException` |
| Thread names | `job-worker-*` | Worker activity is identifiable in logs |

The bean is selected explicitly with `@Qualifier("boundedJobExecutor")`. Its `defaultCandidate = false` setting keeps this dedicated pool separate from Boot's default task-execution selection. `destroyMethod = "shutdown"` complements the custom shutdown procedure described below.

The poller uses:

```java
@Scheduled(fixedDelayString = "${mini-job-runner.poll-interval-ms:1000}")
```

Each invocation first checks whether the executor is shutting down, then makes at most four `execute(jobWorker::runNextJob)` attempts. On the first `RejectedExecutionException`, it logs at DEBUG and breaks the submission loop. The one-second delay is measured after `poll()` returns; it does not wait for the submitted jobs to finish.

`SynchronousQueue` is a `BlockingQueue` implementation, but the executor's admission attempt does not wait for a busy worker to become available. If no direct handoff is possible and the pool cannot grow, `AbortPolicy` rejects the command. No business job has been selected by that rejected command, so no database rollback or replacement job is needed. A later poll can submit another command.

Rejection is also possible during shutdown or in a small handoff race: a worker may have finished its previous command but not yet reached the queue to receive another one. Neither a rejection log nor an `activeCount` snapshot proves that all four handlers are busy. The initial `isShutdown()` check is only an optimization; the executor can shut down between that check and `execute()`, so the catch remains necessary.

This is backpressure between the poller and its executor. It bounds work admitted into the process. It does not impose an HTTP submission limit or cap the number of `PENDING` database rows. Four submission attempts are also not a promise of four distinct jobs: claim contention can reduce useful work in a polling cycle.

## 6. Job states, SQL claims and transaction boundaries

The existing table stores `id`, `type`, JSONB `payload`, `status`, `result`, `error` and `created_at`. The public snapshot exposes only the ID, status, result and error.

| State | Meaning |
| --- | --- |
| `PENDING` | Persisted and available for a claim |
| `RUNNING` | Claimed; handler execution may not have started yet |
| `SUCCEEDED` | Handler returned and the result was saved |
| `FAILED` | A handled execution/deserialization failure or interruption was saved |

Within `runNextJob()`, a worker selects a candidate and then tries to claim it:

```sql
SELECT id, type, payload, status, result, error, created_at
FROM jobs
WHERE status = 'PENDING'
ORDER BY created_at, id
LIMIT 1;

UPDATE jobs
SET status = 'RUNNING'
WHERE id = ? AND status = 'PENDING';
```

Only an update affecting one row authorizes execution. If no row changes, the worker returns without executing the handler. The final implementation does not log a separate claim-loss message. There is no immediate selection retry within that invocation.

Several workers can read the same pending row before any claim commits. At PostgreSQL's default `READ COMMITTED` isolation, the conditional update prevents two successful `PENDING -> RUNNING` transitions for that row while no reset to `PENDING` occurs. Losing a claim is an expected race outcome. It can leave some workers idle even when more jobs exist. Selection and claim remain separate statements; this release does not implement `FOR UPDATE SKIP LOCKED` or an atomic claim-next query.

Final updates require `status = 'RUNNING'` and validate that exactly one row changed. Success saves the result and clears the error; failure saves an exception description and clears the result. A stored unknown type is converted inside the worker's failure-handling block, so it can become `FAILED` rather than repeatedly failing before claim.

With JDBC auto-commit and no enclosing transaction, each SQL operation has its own short transaction. Handler execution does not retain a database connection or an open claim transaction. Do not wrap the complete background execution in a single `@Transactional` method.

The successful outcome write is outside the catch for handler/deserialization failures. A database failure after a handler succeeds is a persistence failure; it must not be reclassified as a handler failure. If an outcome cannot be saved, or the process crashes after claiming, the row can remain `RUNNING`. No recovery mechanism changes it automatically in this release.

## 7. REST API

| Method | Path | Success | Client errors |
| --- | --- | --- | --- |
| POST | `/jobs` | `202 Accepted` with `jobId` | `400` for invalid type, request or payload |
| GET | `/jobs/{id}` | `200 OK` with snapshot | `400` for malformed UUID; `404` for unknown UUID |

POST accepts a `type` and a JSON object `payload` with `Content-Type: application/json`.

### REPORT

```json
{
  "type": "REPORT",
  "payload": { "name": "sales" }
}
```

`name` must be non-blank. The normal demonstration handler waits five seconds and returns `Report generated: sales`. This handler delay is separate from the polling interval.

### SEND_EMAIL

```json
{
  "type": "SEND_EMAIL",
  "payload": {
    "to": "user@example.com",
    "subject": "Report",
    "body": "Report is ready"
  }
}
```

All three fields must be non-blank. The handler logs a simulated email and returns `Email simulated for user@example.com`. It does not validate the address format or deliver mail through SMTP.

### CALL_TASK

```json
{
  "type": "CALL_TASK",
  "payload": {
    "operation": "UPPERCASE",
    "text": "hello world"
  }
}
```

`operation` must be `UPPERCASE` or `REVERSE`; `text` must be non-null, and may be empty. This example returns `HELLO WORLD`. The handler constructs an allowlisted `Callable<String>` and invokes `call()` in the current worker thread. The persisted value describes an operation; it is not a serialized lambda or arbitrary executable code.

An example POST response is:

```json
{"jobId":"ec07d352-7726-4815-bd31-92f11b091baf"}
```

GET for that ID can later return the existing snapshot format:

```json
{
  "id": "ec07d352-7726-4815-bd31-92f11b091baf",
  "status": "SUCCEEDED",
  "result": "Report generated: sales",
  "error": null
}
```

`202` confirms that the job was stored. It does not promise a successful outcome. GET returns `200` for any existing job, including a `FAILED` job, because the lookup succeeded. Invalid request payloads are rejected before insertion; unexpected database failures do not produce a successful submission response.

## 8. Graceful shutdown and interruption

Shutdown has two application steps. A `ContextClosedEvent` listener in `JobPoller` logs `Stopping job submissions` and calls `shutdown()`. Its job is to close executor admission promptly. A separate `@PreDestroy` method performs the waits:

1. Call `shutdown()` again as a fallback and wait up to 10 seconds for termination.
2. If workers remain, log the grace-period timeout and call `shutdownNow()`.
3. Wait up to five more seconds for termination after the interruption request.
4. If that wait expires, log that workers did not terminate and return. Log `Job workers terminated` only when termination was actually observed.

If the thread performing the wait is itself interrupted, it requests `shutdownNow()` and restores its own interrupt flag. This path does not confirm that the workers terminated. The executor bean uses `destroyMethod = "shutdown"`; using `close()` there would introduce another potentially unbounded wait after the explicit shutdown procedure.

`shutdown()` rejects new commands but allows accepted commands to finish. A command admitted immediately before the shutdown boundary can still start and claim a job afterward. The contract is therefore “stop accepting new commands,” not “no handler can start after the first shutdown log.”

`shutdownNow()` requests interruption; tasks must cooperate. In `JobWorker`, `InterruptedException` is handled before the general exception catch. The worker logs the interruption, tries to store `FAILED`, restores the interrupt flag in a `finally` block and exits that execution path. The database write is attempted before restoring the flag, and restoration still happens if that write fails. The interrupted job cannot then fall through to `markSucceeded()`.

For this release, interruption is a terminal failure. A handler might already have produced an external side effect, so automatically returning its row to `PENDING` would need an explicit retry and idempotency design. A `FAILED` row does not imply that every external side effect was rolled back.

The dependency chain from `JobPoller` through `JobWorker`, `JobRepository` and `JdbcTemplate` keeps the data source available during normal worker shutdown. In the observed runs, workers finished before HikariCP closed. That ordering does not guarantee persistence if the database fails or a worker continues beyond both waits; bean destruction can then proceed while work remains.

The 10- and five-second values bound the two explicit executor waits. They do not bound total Spring context or JVM shutdown time. The web server has its own graceful-shutdown processing, and an uncooperative platform thread may remain alive. An abrupt process kill does not provide these cleanup guarantees.

## 9. Tests and their contracts

Prepare the separate test database and its schema before running the suite:

```powershell
.\gradlew.bat test --rerun-tasks
```

```bash
./gradlew test --rerun-tasks
```

The HTML report is `build/reports/tests/test/index.html`. Use the Gradle result and report to assess a particular run; the coverage described below does not replace execution of the suite.

| Test group | Contract exercised | Boundary of the evidence |
| --- | --- | --- |
| `JobRepositoryConcurrencyTest` | Four threads attempt the same pending row; exactly one claim succeeds and the row becomes `RUNNING` | Uses real PostgreSQL in a minimal context without the scheduler; does not execute a real handler |
| `JobPollerConcurrencyTest` | Four accepted commands can run concurrently; another poll while they are blocked adds no buffered command or extra invocation | Uses the real executor and poller with a mocked worker; does not test SQL or HTTP |
| `JobControllerTest` | POST/GET behavior for supported jobs and invalid requests | Uses MockMvc, real persistence and background processing; requires the test database |
| Validation and earlier in-memory tests | Existing request rules and the retained v0.1.0 exercise | Supplement the persistent runner tests |

The repository concurrency test uses a readiness latch and a start latch to bring competing claims close together. It collects each `Future` with a timeout and counts successful claims. The latches encourage contention; they do not prove that the database statements ran at precisely the same instant.

The poller test keeps its mocked worker calls blocked with a latch. This establishes that all four slots are occupied before the next polling attempt. Cleanup releases the latch before waiting for executor termination, and assertions check the final invocation count. Queue size alone would be insufficient evidence because a `SynchronousQueue` always has no stored elements.

MockMvc integration tests use Awaitility to observe a persisted final state rather than assume that submission immediately completes. Do not surround an asynchronous integration test with a transaction whose uncommitted records are invisible to worker threads. Keep cleanup scoped to each test's UUID. A timeout can leave records behind, so inspect the test database after failures and avoid running unrelated work against it.

These tests support separate claims about SQL ownership, executor admission and the API. They do not establish crash recovery, exactly-once external effects, full shutdown coverage or performance under production load.

## 10. Standalone concurrency demonstrations

Run the existing classes in `demo.concurrency` directly from the IDE. They explain Java behavior independently of Spring and PostgreSQL; their settings deliberately serve different experiments.

| Demonstration | Experiment |
| --- | --- |
| `ThreadPoolDemo` | Two core threads, four maximum threads and an `ArrayBlockingQueue` of capacity two; a latch holds tasks so the seventh submission demonstrates rejection |
| `ShutdownDemo` | Request orderly shutdown, wait, request interruption after timeout and observe whether termination actually occurs |

`ThreadPoolDemo` shows the admission order: create core workers, fill the queue, grow toward the maximum, then reject. Its buffered queue is an educational example; the application executor uses `SynchronousQueue`.

`ShutdownDemo` separates setting the interrupt flag from leaving a task's execution path. A task catches `InterruptedException`, restores the flag and finishes without continuing the interrupted operation. Run short and longer tasks to compare normal completion with timeout-driven interruption. Detailed comments in the demonstrations explain the synchronization and expected observations.

## 11. Manual observations and reproduction

The development logs supplied during this stage showed the following outcomes:

| Scenario | Observed outcome |
| --- | --- |
| Several pending reports | Work ran on `job-worker-1` through `job-worker-4` with overlapping execution |
| Concurrent selection | Temporary diagnostic logs showed one successful claim and competing workers losing the claim for the same UUID |
| Normal shutdown | Running reports completed, worker termination was logged and HikariCP then closed |
| Shutdown after the grace period expired | Two active reports received interruption; both database rows became `FAILED`; other rows remained `PENDING` |
| Restart | A job created in an earlier run was later picked up from the database |

These are observations of those runs, not a substitute for checking the final source and test report. Two interrupted jobs mean that two jobs were active in that experiment; a four-thread maximum does not imply four active handlers at every instant.

For a normal shutdown check, submit several reports, wait for `Job started` and stop the application gracefully. The ordinary report simulation is five seconds. To exercise interruption deliberately, use a temporary report delay longer than the 10-second grace period and stop after execution begins. Restore the normal five-second delay before release.

IntelliJ's console is sufficient when it shows the shutdown hook and worker messages. Saving logs to a file is optional. The essential observations are the actual shutdown messages and the corresponding database states. Check the same UUIDs before and after restart rather than infer persistence only from a log line.

## 12. Guarantees and limits

| Property | Release behavior and limit |
| --- | --- |
| Persistent backlog | Successfully stored pending rows survive application restarts; PostgreSQL remains the source of truth |
| Bounded execution | The dedicated pool runs at most four commands concurrently and stores no waiting commands in its queue |
| Exclusive claim | The conditional update permits one winner for a pending row; losing commands return |
| Ordering | Candidate selection uses `created_at, id`; concurrent starts and completions have no strict FIFO guarantee |
| Load handling | Executor saturation defers future attempts; HTTP admission and database backlog size are not bounded here |
| Efficiency | Workers can contend for the same row; polling may leave capacity unused until a later invocation |
| Failure handling | Handled failures become `FAILED` when the outcome write succeeds; a crash or failed write can leave `RUNNING` |
| Shutdown | Cooperative work can finish or respond to interruption; forced termination of arbitrary Java code is not provided |
| External effects | No exactly-once guarantee, automatic retry or rollback of effects outside PostgreSQL |
| Deployment scope | Conditional SQL is useful under contention, but this release is not a complete multi-instance recovery or coordination design |

## 13. Primary references

Project sources: [worker classes](../../src/main/java/com/example/minijobrunner/worker), [configuration](../../src/main/java/com/example/minijobrunner/config), [repository](../../src/main/java/com/example/minijobrunner/repository) and [tests](../../src/test/java/com/example/minijobrunner).

- [Java 25: ThreadPoolExecutor](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html) — pool sizing, queue admission and rejection.
- [Java 25: SynchronousQueue](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/SynchronousQueue.html) — direct handoff without internal capacity.
- [Java 25: ExecutorService](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ExecutorService.html) — shutdown, termination waits, interruption and `close()`.
- [Java 25: CountDownLatch](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/CountDownLatch.html) — synchronization used by concurrency tests and demonstrations.
- [Spring: Scheduled](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/scheduling/annotation/Scheduled.html) — fixed-delay scheduling semantics.
- [Spring Framework 7.0: Bean lifecycle callbacks](https://docs.spring.io/spring-framework/reference/7.0/core/beans/factory-nature.html) — lifecycle and destruction callbacks.
- [Spring Boot: Task execution and scheduling](https://docs.spring.io/spring-boot/reference/features/task-execution-and-scheduling.html) — dedicated executors and Boot configuration.
- [Spring Boot 4.0: Graceful shutdown](https://docs.spring.io/spring-boot/4.0/reference/web/graceful-shutdown.html) — the web server's separate shutdown phase.
- [PostgreSQL 17: Transaction isolation](https://www.postgresql.org/docs/17/transaction-iso.html) — competing updates under `READ COMMITTED`.
