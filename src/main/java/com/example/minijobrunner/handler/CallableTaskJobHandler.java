package com.example.minijobrunner.handler;

import java.util.Locale;
import java.util.concurrent.Callable;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class CallableTaskJobHandler {

  public String handle(CallableTaskJobRequest request)
      throws Exception {

    Callable<String> action = switch (request.operation()) {

      case UPPERCASE -> () -> request.text().toUpperCase(Locale.ROOT);

      case REVERSE -> () -> new StringBuilder(request.text())
          .reverse()
          .toString();
    };

    String result = action.call();

    log.info(
        "Callable task completed: operation={}, result={}",
        request.operation(),
        result
    );

    return result;
  }
}