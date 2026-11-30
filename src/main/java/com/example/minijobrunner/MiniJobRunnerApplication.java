package com.example.minijobrunner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class MiniJobRunnerApplication {

  public static void main(String[] args) {
    SpringApplication.run(MiniJobRunnerApplication.class, args);
  }
}