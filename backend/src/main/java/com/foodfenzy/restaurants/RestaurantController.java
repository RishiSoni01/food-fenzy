package com.foodfenzy.restaurants;

import com.foodfenzy.config.Db;
import com.foodfenzy.orders.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RestaurantController {
  private final Db db;
  private final RestaurantService restaurants;
  private final OrderService orders;

  public RestaurantController(Db d, RestaurantService r, OrderService o) {
    db = d;
    restaurants = r;
    orders = o;
  }

  public record Review(
      @NotBlank String status,
      @NotNull @Size(max = 500) String note,
      UUID documentId,
      @NotNull @Positive Long profileVersion) {}

  public record Status(@NotBlank String status) {}

  @GetMapping("/catalog/restaurants")
  public Object list(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "") String city) {
    return restaurants.publicList(search, city);
  }

  @GetMapping("/catalog/restaurants/{id}")
  public Object detail(@PathVariable long id) {
    return restaurants.publicDetail(id);
  }

  @GetMapping("/owner/restaurants")
  public Object mine(Principal p) {
    return restaurants.mine(p.getName());
  }

  @PostMapping("/owner/restaurants")
  public Object apply(Principal p, @Valid @RequestBody RestaurantService.Profile x) {
    return restaurants.apply(p.getName(), x);
  }

  @PutMapping("/owner/restaurants/{id}")
  public void update(
      Principal p, @PathVariable long id, @Valid @RequestBody RestaurantService.Profile x) {
    restaurants.update(p.getName(), id, x);
  }

  @GetMapping("/owner/restaurants/{id}/products")
  public Object products(Principal p, @PathVariable long id) {
    restaurants.owned(p.getName(), id);
    return db.rows("select * from products where restaurant_id=? order by id", id);
  }

  @PostMapping("/owner/restaurants/{id}/products")
  public Object addProduct(Principal p, @PathVariable long id, @Valid @RequestBody ProductInput x) {
    return restaurants.saveProduct(p.getName(), id, null, x);
  }

  @PutMapping("/owner/restaurants/{id}/products/{productId}")
  public Object editProduct(
      Principal p,
      @PathVariable long id,
      @PathVariable long productId,
      @Valid @RequestBody ProductInput x) {
    return restaurants.saveProduct(p.getName(), id, productId, x);
  }

  @PostMapping("/owner/restaurants/{id}/submit")
  public void submit(Principal p, @PathVariable long id) {
    restaurants.submit(p.getName(), id);
  }

  @DeleteMapping("/owner/restaurants/{id}/products/{productId}")
  public void archive(Principal p, @PathVariable long id, @PathVariable long productId) {
    restaurants.archive(p.getName(), id, productId);
  }

  @GetMapping("/owner/restaurants/{id}/history")
  public Object ownerHistory(Principal p, @PathVariable long id) {
    restaurants.owned(p.getName(), id);
    return history(id);
  }

  @GetMapping("/admin/restaurants/{id}/history")
  public Object history(@PathVariable long id) {
    return db.rows(
        "select"
            + " h.action,h.note,h.created_at,h.document_id,h.profile_version,h.profile_snapshot::text"
            + " as profile_snapshot,u.name as reviewer from restaurant_reviews h left join users u"
            + " on u.id=h.actor_id where restaurant_id=? order by h.id desc",
        id);
  }

  @GetMapping("/owner/restaurants/{id}/metrics")
  public Object metrics(Principal p, @PathVariable long id) {
    restaurants.owned(p.getName(), id);
    return db.one(
        "select count(*) as orders,count(*) filter(where status not in ('DELIVERED','CANCELLED'))"
            + " as active,coalesce(sum(total) filter(where payment_status='PAID' and not"
            + " exists(select 1 from refunds r where r.order_id=orders.id and"
            + " r.state='COMPLETED')),0) as collected,coalesce(sum(total) filter(where"
            + " status!='CANCELLED' and payment_status='UNPAID'),0) as pending from orders where"
            + " restaurant_id=? and (payment_method='COD' or payment_status='PAID')",
        id);
  }

  @GetMapping("/owner/restaurants/{id}/orders")
  public Object orders(
      Principal p,
      @PathVariable long id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(defaultValue = "ALL") String status,
      @RequestParam(defaultValue = "") String search) {
    restaurants.owned(p.getName(), id);
    Db.require(
        page >= 0 && page <= 1000000 && size >= 1 && size <= 100, "Invalid page size or number");
    Db.require(
        List.of(
                "ALL",
                "ACTIVE",
                "PLACED",
                "CONFIRMED",
                "PREPARING",
                "OUT_FOR_DELIVERY",
                "DELIVERED",
                "CANCELLED")
            .contains(status),
        "Invalid order filter");
    Db.require(search.length() <= 100, "Search must be at most 100 characters");
    String where =
        " from orders o join users u on u.id=o.user_id where o.restaurant_id=? and"
            + " (o.payment_method='COD' or o.payment_status='PAID') and (?='ALL' or (?='ACTIVE' and"
            + " o.status not in ('DELIVERED','CANCELLED')) or o.status=?) and (o.id::text ilike ?"
            + " or u.name ilike ?)";
    String pattern = "%" + search.strip() + "%";
    long total =
        ((Number)
                db.one("select count(*) as n" + where, id, status, status, status, pattern, pattern)
                    .get("n"))
            .longValue();
    var items =
        db.rows(
            "select o.*,u.name as customer"
                + where
                + " order by o.created_at desc,o.id desc limit ? offset ?",
            id,
            status,
            status,
            status,
            pattern,
            pattern,
            size,
            (long) page * size);
    return Map.of("items", items, "total", total, "page", page, "pages", (total + size - 1) / size);
  }

  @GetMapping("/owner/restaurants/{id}/orders/{orderId}")
  public Object order(Principal p, @PathVariable long id, @PathVariable UUID orderId) {
    return orders.ownerDetail(p.getName(), id, orderId);
  }

  @PostMapping("/owner/restaurants/{id}/orders/{orderId}/status")
  public Object status(
      Principal p,
      @PathVariable long id,
      @PathVariable UUID orderId,
      @Valid @RequestBody Status x) {
    return orders.ownerTransition(p.getName(), id, orderId, x.status());
  }

  @PostMapping("/owner/restaurants/{id}/orders/{orderId}/collect")
  public void collect(Principal p, @PathVariable long id, @PathVariable UUID orderId) {
    orders.ownerCollect(p.getName(), id, orderId);
  }

  @GetMapping("/admin/restaurants")
  public Object applications() {
    return db.rows(
        "select r.*,u.name as owner_name,u.email as owner_email from restaurants r left join users"
            + " u on u.id=r.owner_id order by case when status='PENDING' then 0 else 1 end,r.id"
            + " desc");
  }

  @PostMapping("/admin/restaurants/{id}/review")
  public void review(Principal p, @PathVariable long id, @Valid @RequestBody Review x) {
    restaurants.review(p.getName(), id, x.status(), x.note(), x.documentId(), x.profileVersion());
  }
}
