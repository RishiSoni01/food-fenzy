package com.foodfenzy.catalog;

import com.foodfenzy.config.Db;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog")
public class CatalogController {
  private final ProductRepository products;
  private final Db db;

  public CatalogController(ProductRepository p, Db d) {
    products = p;
    db = d;
  }

  @GetMapping("/categories")
  public Object categories() {
    return db.rows("select * from categories order by name");
  }

  @GetMapping("/products")
  public Object list(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) Long category,
      @RequestParam(required = false) Long restaurant,
      @RequestParam(defaultValue = "false") boolean vegetarian,
      @RequestParam(defaultValue = "name") String sort,
      @RequestParam(defaultValue = "0") int page) {
    Specification<Product> spec =
        (r, q, b) -> {
          var ps = new ArrayList<jakarta.persistence.criteria.Predicate>();
          ps.add(b.isFalse(r.get("archived")));
          ps.add(b.equal(r.get("restaurant").get("status"), "APPROVED"));
          if (restaurant != null) ps.add(b.equal(r.get("restaurantId"), restaurant));
          if (!search.isBlank())
            ps.add(b.like(b.lower(r.get("name")), "%" + search.toLowerCase(Locale.ROOT) + "%"));
          if (category != null) ps.add(b.equal(r.get("categoryId"), category));
          if (vegetarian) ps.add(b.isTrue(r.get("vegetarian")));
          return b.and(ps.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    var order =
        sort.equals("price-desc")
            ? Sort.by("price").descending()
            : Sort.by(sort.equals("price") ? "price" : "name");
    var result = products.findAll(spec, PageRequest.of(Math.max(0, page), 12, order));
    return Map.of(
        "items",
        result.getContent().stream().map(Product::view).toList(),
        "pages",
        result.getTotalPages(),
        "total",
        result.getTotalElements());
  }

  @GetMapping("/products/{id}")
  public Object detail(@PathVariable long id) {
    return products
        .findById(id)
        .filter(x -> !x.archived && "APPROVED".equals(x.restaurant.status))
        .orElseThrow(
            () ->
                new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND))
        .view();
  }

  @GetMapping("/products/{id}/reviews")
  public Object reviews(@PathVariable long id) {
    return db.rows(
        "select r.id,r.rating,r.body,r.created_at,u.name from reviews r join users u on"
            + " u.id=r.user_id where product_id=? and hidden=false order by r.created_at desc",
        id);
  }
}
