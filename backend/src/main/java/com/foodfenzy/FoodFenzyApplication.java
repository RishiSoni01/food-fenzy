package com.foodfenzy;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FoodFenzyApplication {
  public static void main(String[] args) {
    SpringApplication.run(FoodFenzyApplication.class, args);
  }
}
