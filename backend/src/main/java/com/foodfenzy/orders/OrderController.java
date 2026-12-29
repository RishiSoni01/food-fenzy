package com.foodfenzy.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class OrderController {
  private final OrderService orders;

  public OrderController(OrderService o) {
    orders = o;
  }

  public record Quantity(@Min(0) @Max(99) int quantity, @Positive Long replaceRestaurantId) {}

  public record Checkout(@Positive long addressId, @NotNull UUID idempotencyKey) {}

  @GetMapping("/cart")
  public Object cart(Principal p) {
    return orders.cart(p.getName());
  }

  @PutMapping("/cart/{id}")
  public void quantity(@PathVariable long id, @Valid @RequestBody Quantity q, Principal p) {
    orders.quantity(p.getName(), id, q.quantity(), q.replaceRestaurantId());
  }

  @PostMapping("/orders")
  public Object checkout(@Valid @RequestBody Checkout c, Principal p) {
    return orders.checkout(p.getName(), c.addressId(), c.idempotencyKey());
  }

  @GetMapping("/orders")
  public Object list(Principal p) {
    return orders.list(p.getName(), false);
  }

  @GetMapping("/orders/{id}")
  public Object detail(@PathVariable UUID id, Principal p) {
    return orders.detail(p.getName(), id, false);
  }

  @PostMapping("/orders/{id}/cancel")
  public Object cancel(@PathVariable UUID id, Principal p) {
    return orders.transition(p.getName(), id, "CANCELLED", false);
  }

  @PostMapping("/orders/{id}/reorder")
  public Object reorder(
      @PathVariable UUID id,
      @RequestParam(required = false) Long replaceRestaurantId,
      Principal p) {
    return orders.reorder(p.getName(), id, replaceRestaurantId);
  }
}
