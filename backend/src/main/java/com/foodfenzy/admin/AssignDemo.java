package com.foodfenzy.admin;

import com.foodfenzy.auth.AuthService;
import com.foodfenzy.config.Db;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class AssignDemo implements ApplicationRunner {
  private final Db db;
  private final TransactionTemplate tx;

  public AssignDemo(Db db, PlatformTransactionManager manager) {
    this.db = db;
    tx = new TransactionTemplate(manager);
  }

  public void run(ApplicationArguments args) {
    if (!args.containsOption("assign-demo")) return;
    var console = System.console();
    if (console == null) throw new IllegalStateException("Run interactively in a terminal.");
    for (var r :
        db.rows(
            "select id,name from restaurants where is_demo=true and owner_id is null order by id"))
      console.printf("%s: %s%n", r.get("id"), r.get("name"));
    long id = Long.parseLong(console.readLine("Demo restaurant ID: "));
    String email =
        AuthService.normalize(console.readLine("Existing verified restaurant owner email: "));
    console.printf(
        "This assigns the demo to that owner, pauses new orders, and requires an FSSAI upload and"
            + " approval. Existing dishes and orders stay intact.%n");
    Db.require("ASSIGN".equals(console.readLine("Type ASSIGN to continue: ")), "Cancelled");
    tx.executeWithoutResult(
        status -> {
          var u =
              db.one(
                  "select id from users where email=? and role='RESTAURANT_OWNER' for update",
                  email);
          db.one(
              "select id from restaurants where id=? and is_demo=true and owner_id is null for"
                  + " update",
              id);
          Db.require(
              db.rows("select id from restaurants where owner_id=?", u.get("id")).isEmpty(),
              "This account already owns a restaurant.");
          db.jdbc.update(
              "update restaurants set owner_id=?,is_demo=false,status='DRAFT',review_note='Assigned"
                  + " by local operator. Upload FSSAI document and submit for review.' where id=?",
              u.get("id"),
              id);
          db.jdbc.update(
              "insert into restaurant_reviews(restaurant_id,action,note)"
                  + " values(?,'OPERATOR_ASSIGNMENT','Demo assigned to an existing verified owner"
                  + " by the local operator; document review required.')",
              id);
        });
    console.printf(
        "Assigned. The owner can now finish registration from Restaurant Owner Login.%n");
    System.exit(0);
  }
}
