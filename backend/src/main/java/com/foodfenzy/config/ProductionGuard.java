package com.foodfenzy.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class ProductionGuard implements InitializingBean {
  private final Environment env;

  public ProductionGuard(Environment e) {
    env = e;
  }

  public void afterPropertiesSet() {
    for (String key :
        new String[] {
          "DATABASE_URL",
          "DATABASE_USER",
          "DATABASE_PASSWORD",
          "MAIL_HOST",
          "MAIL_PORT",
          "MAIL_USERNAME",
          "MAIL_PASSWORD",
          "MAIL_FROM",
          "APP_PUBLIC_URL"
        }) {
      if (env.getProperty(key, "").isBlank())
        throw new IllegalStateException("Missing required production configuration: " + key);
    }
    if (!env.getProperty("APP_PUBLIC_URL", "").startsWith("https://"))
      throw new IllegalStateException("Production public URL must use HTTPS");
  }
}
