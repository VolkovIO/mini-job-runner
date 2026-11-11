package com.example.minijobrunner;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

public class Main {

  public static void main(String[] args) throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {

      var result1 = executor.submit(() -> generateReport("report-1"));
      var result2 = executor.submit(() -> generateReport("report-2"));
      var result3 = executor.submit(() -> generateReport("report-3"));

      System.out.println("##### " +
          Thread.currentThread().getName()
          + ": tasks sent to executor"
      );

      for (var result : List.of(result1, result2, result3)) {
        try {
          System.out.println(result.get());
        } catch (ExecutionException e) {
          System.out.println("Job failed: " + e.getCause());
        }
      }

    }

    System.out.println("#####   Finished APP");
  }

  private static String generateReport(String name) throws InterruptedException {
    System.out.println(Thread.currentThread().getName() + " " + name + " start");
    Thread.sleep(2_000);

    if ("report-2".equals(name)) {
      throw new IllegalStateException(
          "Failed to generate " + name
      );
    }

    System.out.println(Thread.currentThread().getName() + " " + name + " finish");
    return name + " Generated";
  }
}
