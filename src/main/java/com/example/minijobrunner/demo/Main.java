package com.example.minijobrunner.demo;

import com.example.minijobrunner.core.MiniJobRunner;
import java.util.UUID;

public class Main {

  public static void main(String[] args) {
    var runner = new MiniJobRunner();

    UUID id1;
    UUID id2;
    UUID id3;
    UUID id4;

    try (runner) {
      id1 = runner.enqueue(() -> generateReport("report-1"));
      id2 = runner.enqueue(() -> generateReport("report-2"));
      id3 = runner.enqueue(() -> generateReport("report-3"));
      id4 = runner.enqueue(() -> generateReport("report-1"));

      System.out.println("##### Tasks submitted");

      System.out.println(
          "Current status of first job: "
              + runner.getStatus(id1)
      );
    }

    System.out.println(id1 + " = " + runner.getJob(id1));
    System.out.println(id2 + " = " + runner.getJob(id2));
    System.out.println(id3 + " = " + runner.getJob(id3));
    System.out.println(id4 + " = " + runner.getJob(id4));

    System.out.println("##### Finished APP");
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
}
