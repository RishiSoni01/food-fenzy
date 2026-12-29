package com.foodfenzy.payments;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.payments.worker", havingValue = "true", matchIfMissing = true)
public class PaymentWorker {
  private final PaymentService service;

  public PaymentWorker(PaymentService service) {
    this.service = service;
  }

  @Scheduled(fixedDelay = 10000, initialDelay = 10000)
  public void work() {
    service.work();
  }
}
