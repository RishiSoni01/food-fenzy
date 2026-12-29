package com.foodfenzy.catalog;

import jakarta.persistence.*;

@Entity
@Table(name = "restaurants")
public class RestaurantRecord {
  @Id public Long id;
  public String name;
  public String status;

  public RestaurantRecord() {}
}
