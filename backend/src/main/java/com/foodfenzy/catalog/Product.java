package com.foodfenzy.catalog;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "products")
public class Product {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;

  @Column(name = "category_id")
  public Long categoryId;

  @Column(name = "restaurant_id")
  public Long restaurantId;

  @ManyToOne(fetch = FetchType.EAGER)
  @JoinColumn(name = "restaurant_id", insertable = false, updatable = false)
  public RestaurantRecord restaurant;

  public String name;
  public String description;
  public BigDecimal price;

  @Column(name = "image_url")
  public String imageUrl;

  public boolean vegetarian;
  public int stock;
  public boolean archived;

  public Product() {}

  public ProductView view() {
    return new ProductView(
        id,
        categoryId,
        name,
        description,
        price,
        imageUrl,
        vegetarian,
        stock,
        restaurantId,
        restaurant.name);
  }

  public record ProductView(
      Long id,
      Long categoryId,
      String name,
      String description,
      BigDecimal price,
      String imageUrl,
      boolean vegetarian,
      int stock,
      Long restaurantId,
      String restaurantName) {}
}
