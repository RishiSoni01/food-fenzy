package com.foodfenzy.groups;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/groups")
public class GroupController {
  private final GroupService groups;

  public GroupController(GroupService g) {
    groups = g;
  }

  public record Create(
      @Positive long restaurantId,
      @NotBlank @Size(max = 100) String name,
      @Min(5) @Max(1440) int minutes) {}

  public record Join(@NotBlank @Size(min = 43, max = 43) String token) {}

  public record Quantity(@Min(0) @Max(99) int quantity) {}

  public record State(@NotBlank String status) {}

  public record Checkout(@Positive long addressId) {}

  @GetMapping
  public Object list(Principal p) {
    return groups.list(p.getName());
  }

  @PostMapping
  public Object create(Principal p, @Valid @RequestBody Create x) {
    return groups.create(p.getName(), x.restaurantId(), x.name(), x.minutes());
  }

  @PostMapping("/join")
  public Object join(Principal p, @Valid @RequestBody Join x) {
    return groups.join(p.getName(), x.token());
  }

  @GetMapping("/{id}")
  public Object detail(Principal p, @PathVariable UUID id) {
    return groups.detail(p.getName(), id);
  }

  @PostMapping("/{id}/invite")
  public Object invite(Principal p, @PathVariable UUID id) {
    return groups.invite(p.getName(), id);
  }

  @PutMapping("/{id}/items/{pid}")
  public void quantity(
      Principal p, @PathVariable UUID id, @PathVariable long pid, @Valid @RequestBody Quantity x) {
    groups.quantity(p.getName(), id, pid, x.quantity());
  }

  @PostMapping("/{id}/status")
  public void state(Principal p, @PathVariable UUID id, @Valid @RequestBody State x) {
    groups.state(p.getName(), id, x.status());
  }

  @PostMapping("/{id}/checkout")
  public Object checkout(Principal p, @PathVariable UUID id, @Valid @RequestBody Checkout x) {
    return groups.checkout(p.getName(), id, x.addressId());
  }
}
