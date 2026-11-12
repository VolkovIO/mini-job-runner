package com.example.minijobrunner;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

public class Main {

  private static final Map<String, JobStatus> statuses = new ConcurrentHashMap<>();
  private static final String report1 = "report-1";
  private static final String report2 = "report-2";
  private static final String report3 = "report-3";

  public static void main(String[] args) throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {

      Callable<String> task1 = () -> runJob(report1, () -> generateReport(report1));
      Callable<String> task2 = () -> runJob(report2, () -> generateReport(report2));
      Callable<String> task3 = () -> runJob(report3, () -> generateReport(report3));
      statuses.put(report1, JobStatus.PENDING);
      statuses.put(report2, JobStatus.PENDING);
      statuses.put(report3, JobStatus.PENDING);

      var result1 = executor.submit(task1);
      var result2 = executor.submit(task2);
      var result3 = executor.submit(task3);

      System.out.println("##### " +
          Thread.currentThread().getName()
          + ": tasks sent to executor"
      );
    }

    statuses.forEach((key, value) -> System.out.println(key + " = " + value));

    System.out.println("#####   Finished APP");
  }

  private static String generateReport(String name) throws InterruptedException {
    System.out.println(Thread.currentThread().getName() + " " + name + " start");
    Thread.sleep(2_000);

    if ("report-2".equals(name)) {
      throw new IllegalStateException("Failed to generate " + name);
    }

    System.out.println(Thread.currentThread().getName() + " " + name + " finish");
    return name;
  }

  private static String runJob(String jobName, Callable<String> action) throws Exception {
    statuses.put(jobName, JobStatus.RUNNING);

    try {
      String result = action.call();

      statuses.put(jobName, JobStatus.SUCCEEDED);
      return result;
    } catch (Exception e) {
      statuses.put(jobName, JobStatus.FAILED);

      System.out.println("Job failed [" + jobName + "]: " + e);

      throw e;
    }
  }
}
