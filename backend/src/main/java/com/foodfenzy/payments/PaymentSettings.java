package com.foodfenzy.payments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record PaymentSettings(
    @Value("${app.payments.enabled:false}") boolean enabled,
    @Value("${app.payments.key-id:}") String keyId,
    @Value("${app.payments.key-secret:}") String keySecret,
    @Value("${app.payments.webhook-secret:}") String webhookSecret) {
  public PaymentSettings {
    if (enabled && !keyId.isBlank() && !keyId.startsWith("rzp_test_"))
      throw new IllegalStateException(
          "Only Razorpay test credentials are supported. Live payments are disabled.");
  }

  public boolean available() {
    return enabled
        && keyId.startsWith("rzp_test_")
        && !keySecret.isBlank()
        && !webhookSecret.isBlank();
  }

  @Override
  public String toString() {
    return "PaymentSettings[secrets redacted]";
  }
}
