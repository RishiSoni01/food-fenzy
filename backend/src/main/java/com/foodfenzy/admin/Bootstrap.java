package com.foodfenzy.admin;

import com.foodfenzy.auth.AuthService;
import com.foodfenzy.config.Db;
import org.springframework.boot.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class Bootstrap implements ApplicationRunner {
  private final Db db;
  private final PasswordEncoder encoder;

  public Bootstrap(Db d, PasswordEncoder e) {
    db = d;
    encoder = e;
  }

  public void run(ApplicationArguments args) {
    if (!args.containsOption("bootstrap-admin")) return;
    var console = System.console();
    if (console == null)
      throw new IllegalStateException("Run bootstrap interactively with a terminal.");
    String email = AuthService.normalize(console.readLine("Admin email: "));
    char[] chars = console.readPassword("Admin password (12+ characters): ");
    String password = new String(chars);
    java.util.Arrays.fill(chars, '\0');
    Db.require(email.contains("@") && email.length() <= 254, "Invalid email");
    Db.require(
        password.length() >= 12 && password.length() <= 128,
        "Password must have 12–128 characters");
    db.jdbc.update(
        "insert into users(email,name,password_hash,role) values(?,'Administrator',?,'ADMIN')",
        email,
        encoder.encode(password));
    System.out.println("Administrator created.");
    System.exit(0);
  }
}
