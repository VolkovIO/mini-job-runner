package com.example.minijobrunner;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RunnerConfiguration {

  @Bean(destroyMethod = "close")
  public MiniJobRunner miniJobRunner() {
    return new MiniJobRunner();
  }
}