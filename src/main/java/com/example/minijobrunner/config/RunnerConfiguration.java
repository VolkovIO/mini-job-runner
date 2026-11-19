package com.example.minijobrunner.config;

import com.example.minijobrunner.core.MiniJobRunner;
import com.example.minijobrunner.report.ReportJobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RunnerConfiguration {

  @Bean(destroyMethod = "close")
  public MiniJobRunner miniJobRunner() {
    return new MiniJobRunner();
  }

  @Bean
  public ReportJobHandler reportJobHandler() {
    return new ReportJobHandler();
  }
}