package com.example.minijobrunner.config;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures a dedicated bounded thread pool for background job execution.
 * <p>
 * The executor is not a default candidate to avoid interfering with Spring Boot's default task
 * executor autoconfiguration.
 * <p>
 * PostgreSQL remains the primary job queue. The executor queue only buffers job execution
 * commands.
 * <p>
 * Need @Qualifier("boundedJobExecutor")
 */
@Configuration(proxyBeanMethods = false) // Разрешить сосуществование нескольких bean-компонентов
// одного типа, не мешая "основному" bean-компоненту
public class JobExecutorConfiguration {

  @Bean(defaultCandidate = false, destroyMethod = "close")
  public ThreadPoolExecutor boundedJobExecutor() {

    return new ThreadPoolExecutor(
        4,
        4,
        0, // Потому что основной и максимальный размеры совпадают,
        // а завершение основных потоков по тайм-ауту по умолчанию отключено
        TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(4),
        Thread.ofPlatform().name("job-worker-", 1).factory(),
        new ThreadPoolExecutor.AbortPolicy());
  }
}