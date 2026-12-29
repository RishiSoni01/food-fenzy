package com.foodfenzy.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(20)
public class MarketplaceSeed implements ApplicationRunner {
  private final Db db;
  private final boolean enabled;

  public MarketplaceSeed(Db d, @Value("${app.seed}") boolean enabled) {
    db = d;
    this.enabled = enabled;
  }

  @Transactional
  public void run(ApplicationArguments args) {
    if (!enabled) return;
    add(
        "Green Bowl Studio",
        "Bright bowls, crisp vegetables and generous vegetarian lunches. Fresh favourites for your"
            + " everyday table.",
        "Vegetarian · Bowls",
        "/images/veg.jpg",
        new String[][] {
          {
            "Green Garden Rice Bowl",
            "Seasonal vegetables, fragrant rice and a fresh herb dressing.",
            "199",
            "/images/veg.jpg"
          },
          {
            "Paneer Lunch Bowl",
            "Golden paneer, steamed rice and our comforting tomato sauce.",
            "239",
            "/images/paneer.jpg"
          }
        });
    add(
        "Tandoor & Co.",
        "Smoky tandoor favourites, bold spices and generous plates made for sharing with good"
            + " company.",
        "North Indian · Tandoor",
        "/images/tikka.jpg",
        new String[][] {
          {
            "Smoky Paneer Platter",
            "Charred paneer and seasonal vegetables with mint chutney.",
            "279",
            "/images/veg.jpg"
          },
          {
            "Tandoor Chicken Feast",
            "Yogurt-marinated chicken tikka with smoky spices and fresh chutney.",
            "329",
            "/images/tikka.jpg"
          }
        });
  }

  private void add(
      String name, String description, String cuisine, String image, String[][] dishes) {
    if (!db.rows("select id from restaurants where name=? and owner_id is null", name).isEmpty())
      return;
    long rid =
        ((Number)
                db.one(
                        "insert into"
                            + " restaurants(name,description,cuisine,city,address,phone,image_url,status,all_day,is_demo)"
                            + " values(?,?,?,'Pune','Demo kitchen,"
                            + " Pune','9876543210',?,'APPROVED',true,true) returning id",
                        name,
                        description,
                        cuisine,
                        image)
                    .get("id"))
            .longValue();
    Object category = db.one("select id from categories order by id limit 1").get("id");
    for (var dish : dishes)
      db.jdbc.update(
          "insert into"
              + " products(restaurant_id,category_id,name,description,price,image_url,vegetarian,stock)"
              + " values(?,?,?,?,cast(? as numeric),?,?,50)",
          rid,
          category,
          dish[0],
          dish[1],
          dish[2],
          dish[3],
          !dish[0].contains("Chicken"));
  }
}
