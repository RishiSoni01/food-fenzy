package com.foodfenzy.users;

import com.foodfenzy.config.Db;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/account")
public class AccountController {
  private final Db db;

  public AccountController(Db db) {
    this.db = db;
  }

  public record Profile(@NotBlank @Size(max = 100) String name) {}

  public record Address(
      @NotBlank @Size(max = 40) String label,
      @NotBlank @Size(max = 250) String line,
      @NotBlank @Size(max = 100) String city,
      @NotBlank @Pattern(regexp = "[1-9][0-9]{5}") String pincode,
      @NotBlank @Pattern(regexp = "[6-9][0-9]{9}") String phone,
      boolean isDefault) {}

  public record Review(@Min(1) @Max(5) int rating, @NotBlank @Size(max = 1000) String body) {}

  @PatchMapping
  public Object profile(@Valid @RequestBody Profile p, Principal a) {
    db.jdbc.update("update users set name=? where email=?", p.name(), a.getName());
    return Map.of("message", "Profile updated");
  }

  @GetMapping("/addresses")
  public Object addresses(Principal a) {
    return db.rows(
        "select * from addresses where user_id=? order by is_default desc,id",
        db.user(a.getName()));
  }

  @PostMapping("/addresses")
  @Transactional
  public Object addAddress(@Valid @RequestBody Address x, Principal a) {
    long uid = db.user(a.getName());
    db.one("select id from users where id=? for update", uid);
    boolean first = db.rows("select id from addresses where user_id=?", uid).isEmpty();
    if (x.isDefault() || first)
      db.jdbc.update("update addresses set is_default=false where user_id=?", uid);
    return db.one(
        "insert into addresses(user_id,label,line,city,pincode,phone,is_default)"
            + " values(?,?,?,?,?,?,?) returning *",
        uid,
        x.label(),
        x.line(),
        x.city(),
        x.pincode(),
        x.phone(),
        x.isDefault() || first);
  }

  @PostMapping("/addresses/{id}/default")
  @Transactional
  public Object defaultAddress(@PathVariable long id, Principal a) {
    long uid = db.user(a.getName());
    db.one("select id from users where id=? for update", uid);
    db.one("select id from addresses where id=? and user_id=?", id, uid);
    db.jdbc.update("update addresses set is_default=false where user_id=?", uid);
    db.jdbc.update("update addresses set is_default=true where id=?", id);
    return Map.of("message", "Default address updated");
  }

  @DeleteMapping("/addresses/{id}")
  @Transactional
  public void deleteAddress(@PathVariable long id, Principal a) {
    long uid = db.user(a.getName());
    db.one("select id from users where id=? for update", uid);
    db.jdbc.update("delete from addresses where id=? and user_id=?", id, uid);
    db.jdbc.update(
        "update addresses set is_default=true where id=(select min(id) from addresses where"
            + " user_id=?) and not exists(select 1 from addresses where user_id=? and is_default)",
        uid,
        uid);
  }

  @GetMapping("/favorites")
  public Object favorites(Principal a) {
    return db.rows(
        "select p.id,p.name,p.price,p.image_url from favorites f join products p on"
            + " p.id=f.product_id where f.user_id=? and not p.archived",
        db.user(a.getName()));
  }

  @PutMapping("/favorites/{id}")
  public void favorite(@PathVariable long id, Principal a) {
    db.one("select id from products where id=? and not archived", id);
    db.jdbc.update(
        "insert into favorites values(?,?) on conflict do nothing", db.user(a.getName()), id);
  }

  @DeleteMapping("/favorites/{id}")
  public void unfavorite(@PathVariable long id, Principal a) {
    db.jdbc.update(
        "delete from favorites where user_id=? and product_id=?", db.user(a.getName()), id);
  }

  @PostMapping("/reviews/{id}")
  public Object review(@PathVariable long id, @Valid @RequestBody Review r, Principal a) {
    long uid = db.user(a.getName());
    Db.require(
        !db.rows(
                "select o.id from orders o join order_items i on i.order_id=o.id where o.user_id=?"
                    + " and o.status='DELIVERED' and i.product_id=?",
                uid,
                id)
            .isEmpty(),
        "Reviews are available after delivery.");
    db.jdbc.update(
        "insert into reviews(user_id,product_id,rating,body) values(?,?,?,?)",
        uid,
        id,
        r.rating(),
        r.body());
    return Map.of("message", "Thank you for your review");
  }
}
