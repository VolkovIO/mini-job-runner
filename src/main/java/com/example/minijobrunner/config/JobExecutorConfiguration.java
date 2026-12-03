package com.example.minijobrunner.config;

import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures a dedicated pool of up to four platform threads for background jobs.
 *
 * <p>PostgreSQL stores pending jobs. SynchronousQueue hands worker commands directly
 * to available threads without buffering them in application memory. If the pool
 * cannot accept a command, AbortPolicy throws RejectedExecutionException and the
 * poller stops submitting commands until a later polling invocation.
 *
 * <p>The bean is not a default candidate, so it does not replace Spring Boot's
 * default task executor through type-based selection. Inject this pool explicitly
 * with {@code @Qualifier("boundedJobExecutor")}.
 *
 * <p>JobPoller coordinates the bounded termination waits. The bean's destroy
 * method only requests shutdown and does not add another unbounded close() wait.
 */
@Configuration(proxyBeanMethods = false)
public class JobExecutorConfiguration {

  @Bean(defaultCandidate = false, destroyMethod = "shutdown")
  public ThreadPoolExecutor boundedJobExecutor() {

    return new ThreadPoolExecutor(
        4,
        4,
        0, // Core and maximum sizes are equal; core thread timeout remains disabled.
        TimeUnit.SECONDS,
        new SynchronousQueue<>(),
        Thread.ofPlatform().name("job-worker-", 1).factory(),
        new ThreadPoolExecutor.AbortPolicy());
  }
}
