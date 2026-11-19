package com.example.minijobrunner.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.minijobrunner.core.MiniJobRunner;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

public class RunnerConfigurationTest {

  @Test
  void shouldCloseRunnerWhenContextCloses() {
    try (var context = new AnnotationConfigApplicationContext(RunnerConfiguration.class);
        var runner = context.getBean(MiniJobRunner.class)) {

      context.close();

      assertThrows(RejectedExecutionException.class,
          () -> runner.enqueue(() -> "Report generated"));
    }
  }

}
