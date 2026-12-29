package com.foodfenzy.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@org.springframework.core.annotation.Order(10)
public class Seed implements ApplicationRunner {
  private final Db db;
  private final boolean enabled;

  public Seed(Db d, @Value("${app.seed}") boolean e) {
    db = d;
    enabled = e;
  }

  @Transactional
  public void run(ApplicationArguments args) {
    if (!enabled || !db.rows("select id from products limit 1").isEmpty()) return;
    for (String name :
        new String[] {"Biryani & bowls", "From the tandoor", "Comfort classics", "Something sweet"})
      db.jdbc.update("insert into categories(name) values(?) on conflict do nothing", name);
    String[][] items = {
      {
        "Dum Chicken Biryani",
        "Slow-cooked basmati, fragrant whole spices, tender chicken and cooling raita.",
        "289",
        "1",
        "false",
        "biryani"
      },
      {
        "Paneer Butter Masala",
        "Golden paneer in a silky tomato gravy, finished with cream and kasuri methi.",
        "249",
        "3",
        "true",
        "paneer"
      },
      {
        "Tandoori Chicken Tikka",
        "Yogurt-marinated chicken, charred edges and bright mint chutney.",
        "279",
        "2",
        "false",
        "tikka"
      },
      {
        "Garden Veg Biryani",
        "Seasonal vegetables and saffron-scented rice, layered and cooked on dum.",
        "229",
        "1",
        "true",
        "veg"
      },
      {
        "Butter Chicken",
        "Smoky chicken in our rich tomato and butter sauce.",
        "299",
        "3",
        "false",
        "butter"
      },
      {
        "Gulab Jamun",
        "Two warm, soft dumplings in cardamom and rose syrup.",
        "89",
        "4",
        "true",
        "sweet"
      },
      {
        "Chilli Paneer Bowl",
        "Crisp paneer, peppers and tangy chilli sauce over steamed rice.",
        "259",
        "1",
        "true",
        "paneer"
      },
      {
        "Tandoori Veg Platter",
        "Smoky paneer and seasonal vegetables, with fresh chutney.",
        "319",
        "2",
        "true",
        "veg"
      }
    };
    for (var i : items)
      db.jdbc.update(
          "insert into products(name,description,price,category_id,vegetarian,image_url,stock)"
              + " values(?,?,cast(? as numeric),?,?,?,50)",
          i[0],
          i[1],
          i[2],
          Long.parseLong(i[3]),
          Boolean.parseBoolean(i[4]),
          "/images/" + i[5] + ".jpg");
  }
}
