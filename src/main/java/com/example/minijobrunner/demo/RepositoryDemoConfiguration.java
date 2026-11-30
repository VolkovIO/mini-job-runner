package com.example.minijobrunner.demo;

import com.example.minijobrunner.core.Job;
import com.example.minijobrunner.core.JobType;
import com.example.minijobrunner.repository.JobRepository;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class RepositoryDemoConfiguration {

  @Bean
  @ConditionalOnProperty(
      prefix = "mini-job-runner.demo",
      name = "repository-enabled",
      havingValue = "true",
      matchIfMissing = false
  )
  public ApplicationRunner repositoryDemo(JobRepository repository) {
    return args -> {
      UUID id = UUID.randomUUID();

      repository.insert(
          id,
          JobType.REPORT,
          """
              {"name": "sales"}
              """
      );

      Job job = repository.findById(id).orElseThrow();

      log.info("Stored job: {}", job);
    };
  }
}