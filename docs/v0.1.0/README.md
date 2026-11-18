# MiniJobRunner v0.1.0

**An in-memory background job runner with one worker and observable job outcomes.**

English | [Русский](README.ru.md)

MiniJobRunner is a learning project for understanding asynchronous execution, shared state, failure handling, and concurrency tests. This stage implements a small Java API that accepts work, assigns a job ID, runs the work in the background, and exposes its status, result, or error.

This document describes the **v0.1.0 stage**. It is a snapshot of this stage's behavior, rather than a promise about later versions. Creating the corresponding Git tag is a separate release step.

## Scope

- One `ExecutorService` created with `Executors.newSingleThreadExecutor()`.
- A new UUID for every accepted submission, including repeated submissions of the same action.
- Four states: `PENDING`, `RUNNING`, `SUCCEEDED`, and `FAILED`.
- Immutable snapshots stored in a `ConcurrentHashMap`.
- A string result on success or a string description of an ordinary exception on failure.
- Orderly shutdown through `AutoCloseable` and `try-with-resources`.
- JUnit Jupiter tests for outcomes, independent job tracking, intermediate states, and unknown IDs.

The stage uses Java 25 and Gradle. Spring, HTTP endpoints, a database, and schema migrations are outside this version.

## Requirements and commands

Use **JDK 25** for the project and the Gradle JVM. The Gradle Wrapper must use **Gradle 9.1.0 or later**, which supports running Gradle on Java 25. JUnit Jupiter is the test framework. No database or Docker container is required.

Run these commands from the **repository root**, not from `docs/v0.1.0`.

### Windows PowerShell

```powershell
java -version
.\gradlew.bat --version
.\gradlew.bat test
.\gradlew.bat test --rerun-tasks
.\gradlew.bat run
```

### Linux or macOS

```bash
java -version
./gradlew --version
./gradlew test
./gradlew test --rerun-tasks
./gradlew run
```

Use `--rerun-tasks` when you want an actual new test execution instead of an up-to-date result. The HTML test report is generated at `build/reports/tests/test/index.html`.

The `run` command requires Gradle's `application` plugin and the correct main class. The relevant configuration in `build.gradle` is:

```groovy
plugins {
    id 'application'
}

application {
    mainClass = 'com.example.minijobrunner.Main'
}
```

Keep the existing Java toolchain and JUnit configuration; this is only the application configuration excerpt, not a replacement for the whole build file.

## Project structure

| Path | Responsibility |
| --- | --- |
| `src/main/java/com/example/minijobrunner/Main.java` | Demonstration and the example report handler |
| `src/main/java/com/example/minijobrunner/MiniJobRunner.java` | Submission, execution, snapshots, and shutdown |
| `src/main/java/com/example/minijobrunner/JobStatus.java` | The four lifecycle states |
| `src/main/java/com/example/minijobrunner/JobSnapshot.java` | Immutable state and outcome of one job |
| `src/test/java/com/example/minijobrunner/MiniJobRunnerTest.java` | Tests of the public runner API |
| `docs/v0.1.0/README.md` | English documentation for this stage |
| `docs/v0.1.0/README.ru.md` | Russian documentation for the same stage |

The caller submits a `Callable<String>`. The runner stores `PENDING` before submission to the executor. The worker sets `RUNNING`, invokes the action, and replaces the snapshot with its outcome. The report handler itself does not manage job states.

There is one executor queue. The runner does not add a second queue, a polling loop, or a scheduler.

## Job lifecycle

```mermaid
stateDiagram-v2
    direction TB
    [*] --> PENDING
    PENDING --> RUNNING
    RUNNING --> SUCCEEDED
    RUNNING --> FAILED
```

These transitions describe normal execution and exceptions handled by `runJob()`; they do not cover JVM termination or every possible `Throwable`.

| State | Meaning | `result` | `error` |
| --- | --- | --- | --- |
| `PENDING` | Registered and awaiting execution | `null` | `null` |
| `RUNNING` | The action has started and has not finished | `null` | `null` |
| `SUCCEEDED` | The action returned normally | The returned string, possibly `null` | `null` |
| `FAILED` | The action threw an exception caught by the runner | `null` | `exception.toString()` |

`RUNNING` includes time spent waiting inside the action. It does not mean that the worker is continuously using the CPU. A successful `null` result is allowed: use `status`, not result presence, to determine success.

The worker can start or complete a fast job before `enqueue()` returns. A first status read is therefore not guaranteed to observe `PENDING`.

## Public API

| Method | Contract |
| --- | --- |
| `UUID enqueue(Callable<String> action)` | Accept work and return its ID without waiting for the action to finish |
| `JobSnapshot getJob(UUID jobId)` | Return the currently stored snapshot for that ID |
| `JobStatus getStatus(UUID jobId)` | Return `getJob(jobId).status()` |
| `void close()` | Delegate shutdown to the owned executor |

### Example

This method can be used in `Main`, with `java.util.UUID` imported:

```java
public static void main(String[] args) {
    var runner = new MiniJobRunner();
    UUID successfulId;
    UUID failedId;

    try (runner) {
        successfulId = runner.enqueue(() -> "Report generated");
        failedId = runner.enqueue(() -> {
            throw new IllegalStateException("Report generation failed");
        });

        // Submission does not wait for either job to finish.
        System.out.println("Jobs submitted");
    }

    // Ordinary close waits for accepted jobs; snapshots remain readable.
    System.out.println(runner.getJob(successfulId));
    System.out.println(runner.getJob(failedId));
}
```

The successful snapshot contains `SUCCEEDED`, `"Report generated"`, and no error. The failed snapshot contains `FAILED`, no result, and `"java.lang.IllegalStateException: Report generation failed"`. UUIDs vary between runs. Worker messages and caller messages may interleave.

### Validation and rejected submissions

- A `null` action or job ID causes `NullPointerException` through `Objects.requireNonNull`.
- An unknown non-null ID causes `IllegalArgumentException` with `Unknown job: <UUID>`. Both read methods use this rule.
- An executor rejection, such as submission after shutdown, causes `RejectedExecutionException`. The preliminary `PENDING` entry is removed before the exception is rethrown.

Rejection means the runner did not accept the submission. It is different from `FAILED`, which describes an accepted job whose action later threw an exception.

## Snapshots and failures

`JobSnapshot` is a record with four components: `UUID id`, `JobStatus status`, `String result`, and `String error`. All components used here are immutable values.

A state transition publishes a new snapshot by replacing one map entry. Readers obtain status and outcome from that single object. A previously returned snapshot does not change when the job progresses; call `getJob()` again to obtain a newer snapshot. This is a per-job observation, not a transaction over all jobs.

For ordinary action failures, `runJob()` records `FAILED`, prints a diagnostic containing the job ID, and rethrows the exception. Execution through `submit()` stores that failure in the internal `Future`; the runner exposes its own snapshot API rather than returning the `Future`.

An expected `Job failed [...]` line from the failure test does not itself mean the test failed. The assertions determine the test outcome.

## Shutdown

On ordinary shutdown, `close()` stops accepting new submissions and waits for submitted jobs to finish. The snapshot map remains available while the runner object is reachable.

This version delegates to `ExecutorService.close()` without a custom timeout. If the closing thread is interrupted, Java switches to shutdown-now behavior: it attempts to interrupt active work, does not execute queued work, and continues waiting for active work to stop. It restores the closing thread's interrupt status before returning. Interruption is cooperative, so an uncooperative action can still prevent termination.

The runner has no cancellation state or reconciliation for interrupted shutdown. A queued job that never starts can therefore remain `PENDING`. Normal draining guarantees should not be applied to that case.

Call `close()` from a controlling thread. Calling it from the runner's own handler makes the worker wait for its own completion.

## Tests

The stage includes these six scenarios:

| Test | Behavior checked |
| --- | --- |
| `shouldMarkSuccessfulJobAsSucceeded` | Successful state, returned result, and absence of an error |
| `shouldMarkFailedJobAndContinueWithNextJob` | Failure details and successful execution of the following job |
| `shouldAssignDifferentIdsToRepeatedAction` | Separate IDs and successful states for two submissions of one action |
| `shouldExposeRunningStatusWhileJobIsBlocked` | Observable `RUNNING` while the handler is held open |
| `shouldExposeRunningAndPendingStatuses` | A running first job and a queued second job, followed by both succeeding |
| `shouldRejectUnknownJobId` | The documented exception and message for an unknown UUID |

The intermediate-state tests use two `CountDownLatch` objects. The worker signals `started` after entering the handler. The test waits for that signal, checks states, then signals `allowFinish` so the handler can return. All assertions remain in the test thread.

An inner `finally` releases the worker before the outer resource block closes the runner, including when an assertion fails. The 5-second and 10-second waits are upper bounds, not artificial delays. Long debugger pauses can exhaust them. These tests establish a controlled ordering under those bounds; they are not exhaustive verification of every possible interleaving.

## Deliberate limitations

- Jobs, results, errors, and queued actions exist only in this JVM. Restarting the process loses them.
- The executor queue is unbounded, and completed snapshots have no eviction policy. Memory usage grows with submitted work and retained results.
- A blocked action occupies the only worker and delays every later job.
- `runJob()` catches `Exception`, not `Error`. An `Error` can leave a job recorded as `RUNNING`; this stage does not provide a comprehensive fatal-error policy.
- There are no retries, scheduling, public cancellation API, recovery, multiple workers, distributed coordination, REST API, metrics, or dashboard.
- `Callable<String>` represents executable in-process work. Closures are not persisted, serialized, or reconstructed from a job description.
- `SUCCEEDED` means the handler returned normally. The runner does not guarantee an external business effect or exactly-once execution across failures.
- Error snapshots contain a short string, not a structured error model or a stored stack trace.

## Versioned documentation and next stages

Keep this directory as the description of v0.1.0. Correct errors in its documentation when necessary, but document later behavior in a new version directory. A root README can provide the project overview and links to these stage documents.

After reviewing the code and running the tests locally, commit the stage and create the `v0.1.0` tag. This document does not imply that the tag already exists.

The next stage introduces Spring Boot and REST in a separate branch. PostgreSQL follows as a separate learning step, beginning with a simple SQL schema file and no migration framework. Persistence requires an explicit job description and a registered handler; the current closure-based API is not itself a durable queue.

## References

- [Gradle Java compatibility](https://docs.gradle.org/current/userguide/compatibility.html)
- [Java 25 Executors](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/Executors.html)
- [Java 25 ExecutorService](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ExecutorService.html)
- [Java 25 Future](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/Future.html)
- [Java 25 ConcurrentHashMap](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ConcurrentHashMap.html)
- [Java 25 Record](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/Record.html)
- [Java 25 CountDownLatch](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/CountDownLatch.html)
