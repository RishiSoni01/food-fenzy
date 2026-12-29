package com.foodfenzy.payments;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
  private final PaymentService payments;
  private final com.foodfenzy.auth.RateLimiter limits;

  public PaymentController(PaymentService payments, com.foodfenzy.auth.RateLimiter limits) {
    this.payments = payments;
    this.limits = limits;
  }

  private void limit(Principal p) {
    limits.check("payment:" + p.getName(), 30, 60);
  }

  public record Start(@Positive long addressId, @NotNull UUID idempotencyKey, UUID groupId) {}

  public record Verify(
      @NotBlank @Pattern(regexp = "pay_[A-Za-z0-9]{1,90}") String paymentId,
      @NotBlank @Pattern(regexp = "[a-fA-F0-9]{64}") String signature) {}

  @GetMapping("/config")
  public Object config() {
    return payments.configuration();
  }

  @PostMapping
  public Object start(Principal p, @Valid @RequestBody Start x) {
    limit(p);
    return payments.start(p.getName(), x.addressId(), x.idempotencyKey(), x.groupId());
  }

  @PostMapping("/{id}/checkout")
  public Object checkout(Principal p, @PathVariable UUID id) {
    limit(p);
    return payments.checkout(p.getName(), id);
  }

  @PostMapping("/{id}/verify")
  public Object verify(Principal p, @PathVariable UUID id, @Valid @RequestBody Verify x) {
    limit(p);
    return payments.verify(p.getName(), id, x.paymentId(), x.signature());
  }

  @PostMapping("/{id}/reconcile")
  public Object reconcile(Principal p, @PathVariable UUID id) {
    limit(p);
    return payments.reconcile(p.getName(), id);
  }

  @PostMapping("/webhook")
  public void webhook(
      @RequestBody byte[] body,
      @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
      @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String event) {
    payments.webhook(body, signature, event);
  }
}
