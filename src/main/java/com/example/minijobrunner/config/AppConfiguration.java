package com.example.minijobrunner.config;

import com.example.minijobrunner.handler.EmailJobHandler;
import com.example.minijobrunner.handler.ReportJobHandler;
import com.example.minijobrunner.handler.CallableTaskJobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfiguration {

  @Bean
  public ReportJobHandler reportJobHandler() {
    return new ReportJobHandler();
  }

  @Bean
  public EmailJobHandler emailJobHandler() {
    return new EmailJobHandler();
  }

  @Bean
  public CallableTaskJobHandler callableTaskHandler() {
    return new CallableTaskJobHandler();
  }
}