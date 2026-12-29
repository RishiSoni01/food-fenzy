package com.foodfenzy;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.foodfenzy.auth.AuthService;
import com.foodfenzy.config.Db;
import com.foodfenzy.orders.OrderService;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class IntegrationTest {
  static PostgreSQLContainer pg;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    if (System.getenv("FF_TEST_DATABASE_URL") == null) {
      pg = new PostgreSQLContainer("postgres:18.7-alpine");
      pg.start();
      r.add("spring.datasource.url", pg::getJdbcUrl);
      r.add("spring.datasource.username", pg::getUsername);
      r.add("spring.datasource.password", pg::getPassword);
    } else {
      r.add("spring.datasource.url", () -> System.getenv("FF_TEST_DATABASE_URL"));
      r.add("spring.datasource.username", () -> "foodfenzy_test");
      r.add("spring.datasource.password", () -> System.getenv("FF_TEST_DATABASE_PASSWORD"));
    }
    r.add("spring.mail.port", () -> 1);
    r.add("app.seed", () -> false);
    r.add("app.payments.enabled", () -> true);
    r.add("app.payments.key-id", () -> "rzp_test_fixture");
    r.add("app.payments.key-secret", () -> "test-secret");
    r.add("app.payments.webhook-secret", () -> "webhook-secret");
    r.add("app.payments.worker", () -> false);
    r.add(
        "app.upload-dir",
        () ->
            System.getProperty("java.io.tmpdir")
                + "/foodfenzy-doc-tests-"
                + ProcessHandle.current().pid());
  }

  @AfterAll
  static void stop() {
    if (pg != null) pg.stop();
  }

  @Autowired Db db;
  @Autowired AuthService auth;
  @Autowired OrderService orders;
  @Autowired PasswordEncoder passwords;
  @Autowired MockMvc mvc;
  @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
  @Autowired com.foodfenzy.restaurants.DocumentService documents;
  @Autowired com.foodfenzy.restaurants.RestaurantService restaurants;
  @Autowired com.foodfenzy.groups.GroupService groups;
  final String pass = "a long testing passphrase";

  @BeforeEach
  void reset() {
    db.jdbc.execute(
        "truncate"
            + " users,categories,products,email_tokens,rate_limits,mail_outbox,audit_log,spring_session"
            + " cascade");
    db.jdbc.update(
        "insert into"
            + " restaurants(id,name,description,cuisine,city,address,phone,image_url,status,all_day)"
            + " values(1,'Original Kitchen','Original','Indian','Pune','1"
            + " Road','9876543210','/images/biryani.jpg','APPROVED',true)");
    db.jdbc.update("insert into categories(id,name) values(1,'Bowls')");
    db.jdbc.update(
        "insert into products(id,category_id,name,description,price,image_url,vegetarian,stock)"
            + " values(1,1,'Biryani','Fresh',289,'/images/biryani.jpg',false,5)");
  }

  long account(String email) {
    return ((Number)
            db.one(
                    "insert into users(email,name,password_hash,role) values(?,'Test',?,'CUSTOMER')"
                        + " returning id",
                    email,
                    passwords.encode(pass))
                .get("id"))
        .longValue();
  }

  long address(long uid) {
    return ((Number)
            db.one(
                    "insert into addresses(user_id,label,line,city,pincode,phone,is_default)"
                        + " values(?,'Home','1 Test Road','Pune','411001','9876543210',true)"
                        + " returning id",
                    uid)
                .get("id"))
        .longValue();
  }

  String token(String email, String purpose) {
    auth.request(email, purpose);
    String body =
        db.one("select body from mail_outbox where recipient=? order by id desc limit 1", email)
            .get("body")
            .toString();
    return body.split("#token=")[1].split("\\s")[0];
  }

  @Test
  void verificationIsSingleUseAndPurposeBound() {
    String t = token("one@example.test", "SIGNUP");
    assertThrows(Exception.class, () -> auth.complete(t, "RESET", null, pass));
    auth.complete(t, "SIGNUP", "One", pass);
    assertEquals(1, db.rows("select id from users").size());
    assertThrows(Exception.class, () -> auth.complete(t, "SIGNUP", "One", pass));
    assertTrue(
        passwords.matches(
            pass, db.one("select password_hash from users").get("password_hash").toString()));
  }

  @Test
  void expiredAndInvalidTokensFail() {
    String t = token("one@example.test", "SIGNUP");
    db.jdbc.update("update email_tokens set expires_at=now()-interval '1 minute'");
    assertThrows(Exception.class, () -> auth.complete(t, "SIGNUP", "One", pass));
    assertThrows(Exception.class, () -> auth.complete("bad", "SIGNUP", "One", pass));
  }

  @Test
  void repeatSignupCannotReplacePassword() {
    account("one@example.test");
    auth.request("one@example.test", "SIGNUP");
    assertTrue(db.rows("select * from email_tokens").isEmpty());
  }

  @Test
  void securityAndCsrf() throws Exception {
    mvc.perform(get("/api/v1/cart")).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType("application/json")
                .content("{\"email\":\"x@example.test\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/admin/products").with(user("one@example.test").roles("CUSTOMER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void loginLogoutAndReset() throws Exception {
    String email = "one@example.test";
    account(email);
    var response =
        mvc.perform(
                post("/api/v1/auth/login")
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        "{\"email\":\""
                            + email
                            + "\",\"password\":\""
                            + pass
                            + "\",\"role\":\"CUSTOMER\"}"))
            .andExpect(status().isOk())
            .andReturn();
    var cookie = response.getResponse().getCookie("SESSION");
    assertNotNull(cookie);
    mvc.perform(get("/api/v1/auth/me").cookie(cookie)).andExpect(status().isOk());
    String t = token(email, "RESET");
    String replacement = "a different secure passphrase";
    auth.complete(t, "RESET", null, replacement);
    assertTrue(db.rows("select * from spring_session where principal_name=?", email).isEmpty());
    mvc.perform(get("/api/v1/auth/me").cookie(cookie)).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\""
                        + pass
                        + "\",\"role\":\"CUSTOMER\"}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\""
                        + replacement
                        + "\",\"role\":\"CUSTOMER\"}"))
        .andExpect(status().isOk());
    mvc.perform(post("/api/v1/auth/logout").cookie(cookie).with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  void authoritativeTotalsIdempotencyOwnershipCancellation() {
    long uid = account("one@example.test"), other = account("two@example.test");
    long addr = address(uid);
    address(other);
    orders.quantity("one@example.test", 1, 2);
    UUID key = UUID.randomUUID();
    var order = (Map<?, ?>) orders.checkout("one@example.test", addr, key);
    assertEquals(new BigDecimal("578.00"), order.get("total"));
    UUID id = (UUID) order.get("id");
    assertEquals(id, ((Map<?, ?>) orders.checkout("one@example.test", addr, key)).get("id"));
    assertEquals(
        3, ((Number) db.one("select stock from products where id=1").get("stock")).intValue());
    assertThrows(Exception.class, () -> orders.detail("two@example.test", id, false));
    assertThrows(
        Exception.class, () -> orders.transition("one@example.test", id, "DELIVERED", false));
    orders.transition("one@example.test", id, "CANCELLED", false);
    orders.transition("one@example.test", id, "CANCELLED", false);
    assertEquals(
        5, ((Number) db.one("select stock from products where id=1").get("stock")).intValue());
  }

  @Test
  void concurrentOrdersCannotOversell() throws Exception {
    long a = address(account("one@example.test")), b = address(account("two@example.test"));
    orders.quantity("one@example.test", 1, 4);
    orders.quantity("two@example.test", 1, 4);
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var f1 =
          pool.submit(
              () -> {
                start.await();
                try {
                  orders.checkout("one@example.test", a, UUID.randomUUID());
                  return true;
                } catch (Exception e) {
                  return false;
                }
              });
      var f2 =
          pool.submit(
              () -> {
                start.await();
                try {
                  orders.checkout("two@example.test", b, UUID.randomUUID());
                  return true;
                } catch (Exception e) {
                  return false;
                }
              });
      start.countDown();
      assertNotEquals(f1.get(30, TimeUnit.SECONDS), f2.get(30, TimeUnit.SECONDS));
    }
    assertEquals(
        1, ((Number) db.one("select stock from products where id=1").get("stock")).intValue());
  }

  @Test
  void lifecycleAndMoneyCollection() {
    long a = address(account("one@example.test"));
    orders.quantity("one@example.test", 1, 1);
    UUID id =
        (UUID) ((Map<?, ?>) orders.checkout("one@example.test", a, UUID.randomUUID())).get("id");
    assertThrows(Exception.class, () -> orders.collect("one@example.test", id));
    for (String s : List.of("CONFIRMED", "PREPARING", "OUT_FOR_DELIVERY", "DELIVERED"))
      orders.transition("one@example.test", id, s, true);
    orders.collect("one@example.test", id);
    assertEquals("PAID", orders.detail("one@example.test", id, false).get("payment_status"));
    assertThrows(
        Exception.class, () -> orders.transition("one@example.test", id, "CANCELLED", true));
  }

  @Test
  void quantityAndForeignAddressRejected() {
    long uid = account("one@example.test");
    long foreign = address(account("two@example.test"));
    address(uid);
    assertThrows(Exception.class, () -> orders.quantity("one@example.test", 1, -1));
    orders.quantity("one@example.test", 1, 1);
    assertThrows(
        Exception.class, () -> orders.checkout("one@example.test", foreign, UUID.randomUUID()));
  }

  @Test
  void concurrentVerificationOnlyCreatesOneAccount() throws Exception {
    String t = token("concurrent@example.test", "SIGNUP");
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<Boolean> finish =
          () -> {
            start.await();
            try {
              auth.complete(t, "SIGNUP", "Concurrent", pass);
              return true;
            } catch (Exception e) {
              return false;
            }
          };
      var one = pool.submit(finish);
      var two = pool.submit(finish);
      start.countDown();
      assertNotEquals(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
    }
    assertEquals(1, db.rows("select id from users").size());
  }

  @Test
  void sessionVersionRevokesEvenWithoutDeletingTheSession() throws Exception {
    String email = "version@example.test";
    account(email);
    var result =
        mvc.perform(
                post("/api/v1/auth/login")
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        "{\"email\":\""
                            + email
                            + "\",\"password\":\""
                            + pass
                            + "\",\"role\":\"CUSTOMER\"}"))
            .andExpect(status().isOk())
            .andReturn();
    var cookie = result.getResponse().getCookie("SESSION");
    assertNotNull(cookie);
    db.jdbc.update("update users set auth_version=auth_version+1 where email=?", email);
    mvc.perform(get("/api/v1/auth/me").cookie(cookie)).andExpect(status().isUnauthorized());
  }

  @Test
  void resendCooldownIsEnforced() throws Exception {
    String json = "{\"email\":\"cooldown@example.test\"}";
    mvc.perform(
            post("/api/v1/auth/signup").with(csrf()).contentType("application/json").content(json))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/v1/auth/signup").with(csrf()).contentType("application/json").content(json))
        .andExpect(status().isTooManyRequests());
  }

  long restaurant(String email, String name) {
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where email=?", email);
    var profile =
        new com.foodfenzy.restaurants.RestaurantService.Profile(
            name,
            "Fresh local food",
            "Indian",
            "Pune",
            "42 Kitchen Road",
            "9876543210",
            "/images/paneer.jpg",
            java.time.LocalTime.of(10, 0),
            java.time.LocalTime.of(23, 0),
            true,
            "1,2,3,4,5,6,7",
            true);
    return ((Number) ((Map<?, ?>) restaurants.apply(email, profile)).get("id")).longValue();
  }

  long secondKitchen() {
    account("owner@example.test");
    long rid = restaurant("owner@example.test", "Second Kitchen");
    approveFixture(rid, "owner@example.test");
    db.jdbc.update(
        "insert into"
            + " products(id,category_id,restaurant_id,name,description,price,image_url,vegetarian,stock)"
            + " values(2,1,?,'Paneer','Fresh',100,'/images/paneer.jpg',true,10)",
        rid);
    return rid;
  }

  UUID group(String email, long rid) {
    return (UUID) ((Map<?, ?>) groups.create(email, rid, "Lunch crew", 30)).get("id");
  }

  String invite(String email, UUID id) {
    return ((Map<?, ?>) groups.invite(email, id)).get("token").toString();
  }

  @Test
  void restaurantApprovalAndOwnershipAreEnforcedAtTheApi() throws Exception {
    account("owner@example.test");
    account("outsider@example.test");
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where email='outsider@example.test'");
    long rid = restaurant("owner@example.test", "Pending Kitchen");
    db.jdbc.update(
        "insert into"
            + " products(id,category_id,restaurant_id,name,description,price,image_url,vegetarian,stock)"
            + " values(2,1,?,'Pending dish','Fresh',100,'/images/paneer.jpg',true,10)",
        rid);
    mvc.perform(get("/api/v1/catalog/restaurants/" + rid)).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/catalog/products/2")).andExpect(status().isNotFound());
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/products")
                .with(user("outsider@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/admin/restaurants/" + rid + "/review")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"profileVersion\":1,\"status\":\"APPROVED\",\"note\":\"\"}"))
        .andExpect(status().isForbidden());
    approveFixture(rid, "owner@example.test");
    mvc.perform(get("/api/v1/catalog/products?restaurant=" + rid))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].restaurantName").value("Pending Kitchen"));
    assertThrows(Exception.class, () -> restaurant("owner@example.test", "Duplicate"));
    assertThrows(
        Exception.class, () -> restaurants.saveProduct("outsider@example.test", rid, 2L, null));
    restaurants.review(
        "reviewer@example.test", rid, "SUSPENDED", "Review needed", currentDocument(rid), 1L);
    mvc.perform(get("/api/v1/catalog/products/2")).andExpect(status().isNotFound());
  }

  @Test
  void cartSwitchRequiresConfirmationAndKeepsExistingItemsOnFailure() {
    long rid = secondKitchen();
    account("customer@example.test");
    orders.quantity("customer@example.test", 1, 2);
    var conflict =
        assertThrows(
            OrderService.CartConflict.class, () -> orders.quantity("customer@example.test", 2, 1));
    assertEquals(1, conflict.restaurantId);
    assertThrows(Exception.class, () -> orders.quantity("customer@example.test", 2, 99, 1L));
    assertEquals(1, db.rows("select * from cart_items").size());
    assertEquals(
        1L, ((Number) db.one("select product_id from cart_items").get("product_id")).longValue());
    orders.quantity("customer@example.test", 2, 1, 1L);
    assertThrows(
        OrderService.CartConflict.class, () -> orders.quantity("customer@example.test", 1, 1, 1L));
    assertEquals(
        2L, ((Number) db.one("select product_id from cart_items").get("product_id")).longValue());
    orders.quantity("customer@example.test", 1, 1, rid);
    assertEquals(
        1L, ((Number) db.one("select product_id from cart_items").get("product_id")).longValue());
  }

  @Test
  void concurrentAddsCannotMixRestaurants() throws Exception {
    secondKitchen();
    account("customer@example.test");
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var one =
          pool.submit(
              () -> {
                start.await();
                try {
                  orders.quantity("customer@example.test", 1, 1);
                  return true;
                } catch (Exception e) {
                  return false;
                }
              });
      var two =
          pool.submit(
              () -> {
                start.await();
                try {
                  orders.quantity("customer@example.test", 2, 1);
                  return true;
                } catch (Exception e) {
                  return false;
                }
              });
      start.countDown();
      assertNotEquals(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
    }
    assertEquals(
        1,
        db.rows(
                "select distinct restaurant_id from cart_items c join products p on"
                    + " p.id=c.product_id")
            .size());
  }

  @Test
  void closedKitchenBlocksCheckoutAndForeignOwnerCannotReadOrders() throws Exception {
    long rid = secondKitchen();
    long addr = address(account("customer@example.test"));
    account("foreign@example.test");
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where email='foreign@example.test'");
    orders.quantity("customer@example.test", 2, 2);
    db.jdbc.update("update restaurants set accepting_orders=false where id=?", rid);
    assertThrows(
        Exception.class, () -> orders.checkout("customer@example.test", addr, UUID.randomUUID()));
    assertEquals(
        10, ((Number) db.one("select stock from products where id=2").get("stock")).intValue());
    db.jdbc.update("update restaurants set accepting_orders=true where id=?", rid);
    UUID oid =
        (UUID)
            ((Map<?, ?>) orders.checkout("customer@example.test", addr, UUID.randomUUID()))
                .get("id");
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders/" + oid)
                .with(user("foreign@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    assertThrows(
        Exception.class,
        () -> orders.ownerTransition("foreign@example.test", rid, oid, "CONFIRMED"));
    orders.ownerTransition("owner@example.test", rid, oid, "CONFIRMED");
    orders.ownerTransition("owner@example.test", rid, oid, "CANCELLED");
    assertEquals(
        10, ((Number) db.one("select stock from products where id=2").get("stock")).intValue());
  }

  @Test
  void groupCheckoutCombinesMembersIsIdempotentAndLeavesPersonalCartUntouched() {
    long rid = secondKitchen();
    long uid = account("host@example.test"), addr = address(uid);
    account("friend@example.test");
    orders.quantity("host@example.test", 1, 1);
    UUID gid = group("host@example.test", rid);
    groups.join("friend@example.test", invite("host@example.test", gid));
    groups.quantity("host@example.test", gid, 2, 2);
    groups.quantity("friend@example.test", gid, 2, 3);
    assertThrows(Exception.class, () -> groups.checkout("host@example.test", gid, addr));
    groups.state("host@example.test", gid, "LOCKED");
    assertThrows(Exception.class, () -> groups.quantity("friend@example.test", gid, 2, 1));
    var order = (Map<?, ?>) groups.checkout("host@example.test", gid, addr);
    assertEquals(new BigDecimal("500.00"), order.get("total"));
    assertEquals(rid, ((Number) order.get("restaurant_id")).longValue());
    assertEquals(
        order.get("id"), ((Map<?, ?>) groups.checkout("host@example.test", gid, addr)).get("id"));
    assertEquals(
        5, ((Number) db.one("select stock from products where id=2").get("stock")).intValue());
    assertEquals(1, db.rows("select * from cart_items where user_id=?", uid).size());
    assertEquals("ORDERED", groups.detail("friend@example.test", gid).get("status"));
    assertFalse(groups.detail("friend@example.test", gid).containsKey("address_snapshot"));
    assertThrows(
        Exception.class, () -> orders.detail("friend@example.test", (UUID) order.get("id"), false));
  }

  @Test
  void groupMembershipInvitesDeadlineAndHostPermissionsAreEnforced() throws Exception {
    account("host@example.test");
    account("friend@example.test");
    account("stranger@example.test");
    UUID gid = group("host@example.test", 1);
    String old = invite("host@example.test", gid), current = invite("host@example.test", gid);
    assertThrows(Exception.class, () -> groups.join("friend@example.test", old));
    groups.join("friend@example.test", current);
    mvc.perform(get("/api/v1/groups/" + gid).with(user("stranger@example.test").roles("CUSTOMER")))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/groups/" + gid + "/status")
                .with(user("friend@example.test").roles("CUSTOMER"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"status\":\"LOCKED\"}"))
        .andExpect(status().isForbidden());
    assertThrows(Exception.class, () -> groups.invite("friend@example.test", gid));
    groups.quantity("friend@example.test", gid, 1, 2);
    assertThrows(Exception.class, () -> groups.quantity("host@example.test", gid, 1, 4));
    assertThrows(Exception.class, () -> groups.quantity("stranger@example.test", gid, 1, 1));
    assertFalse(groups.detail("friend@example.test", gid).containsKey("invite_hash"));
    db.jdbc.update("update group_orders set deadline=now()-interval '1 second' where id=?", gid);
    assertThrows(Exception.class, () -> groups.join("stranger@example.test", current));
    assertThrows(Exception.class, () -> groups.quantity("friend@example.test", gid, 1, 1));
    groups.state("host@example.test", gid, "LOCKED");
    assertThrows(Exception.class, () -> groups.state("host@example.test", gid, "OPEN"));
  }

  @Test
  void concurrentGroupCheckoutsPlaceExactlyOneOrder() throws Exception {
    long addr = address(account("host@example.test"));
    UUID gid = group("host@example.test", 1);
    groups.quantity("host@example.test", gid, 1, 2);
    groups.state("host@example.test", gid, "LOCKED");
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<Object> place =
          () -> {
            start.await();
            return ((Map<?, ?>) groups.checkout("host@example.test", gid, addr)).get("id");
          };
      var one = pool.submit(place);
      var two = pool.submit(place);
      start.countDown();
      assertEquals(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
    }
    assertEquals(1, db.rows("select * from orders").size());
    assertEquals(
        3, ((Number) db.one("select stock from products where id=1").get("stock")).intValue());
  }

  @Test
  void groupCannotAddFoodFromAnotherRestaurantOrUseForeignAddress() {
    long rid = secondKitchen();
    long hostAddr = address(account("host@example.test"));
    long foreignAddr = address(account("friend@example.test"));
    UUID gid = group("host@example.test", rid);
    assertThrows(Exception.class, () -> groups.quantity("host@example.test", gid, 1, 1));
    groups.quantity("host@example.test", gid, 2, 1);
    groups.state("host@example.test", gid, "LOCKED");
    assertThrows(Exception.class, () -> groups.checkout("host@example.test", gid, foreignAddr));
    assertEquals("LOCKED", groups.detail("host@example.test", gid).get("status"));
    restaurants.review(
        "reviewer@example.test", rid, "SUSPENDED", "Paused", currentDocument(rid), 1L);
    assertThrows(Exception.class, () -> groups.checkout("host@example.test", gid, hostAddr));
    assertTrue(db.rows("select * from orders").isEmpty());
  }

  @Test
  void openingHoursHandleOvernightDaysAndPause() {
    var r = db.one("select * from restaurants where id=1");
    r.put("all_day", false);
    r.put("open_days", "1");
    r.put("opening_time", "22:00");
    r.put("closing_time", "02:00");
    var monday =
        java.time.ZonedDateTime.of(2026, 11, 23, 23, 0, 0, 0, java.time.ZoneId.of("Asia/Kolkata"));
    assertTrue(com.foodfenzy.restaurants.RestaurantService.isOpen(r, monday));
    assertTrue(com.foodfenzy.restaurants.RestaurantService.isOpen(r, monday.plusHours(2)));
    assertFalse(com.foodfenzy.restaurants.RestaurantService.isOpen(r, monday.plusHours(3)));
    assertFalse(com.foodfenzy.restaurants.RestaurantService.isOpen(r, monday.plusDays(1)));
    r.put("accepting_orders", false);
    assertFalse(com.foodfenzy.restaurants.RestaurantService.isOpen(r, monday));
  }

  org.springframework.mock.web.MockMultipartFile sampleDocument() {
    return new org.springframework.mock.web.MockMultipartFile(
        "file",
        "test-fixture.pdf",
        "application/pdf",
        "%PDF-1.4\n% Synthetic test fixture, not a licence\n%%EOF"
            .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  }

  UUID currentDocument(long rid) {
    return (UUID)
        db.one("select current_document_id from restaurants where id=?", rid)
            .get("current_document_id");
  }

  void reviewer() {
    if (db.rows("select id from users where email='reviewer@example.test'").isEmpty())
      account("reviewer@example.test");
    db.jdbc.update("update users set role='ADMIN' where email='reviewer@example.test'");
  }

  UUID upload(long rid, String owner) {
    try {
      return (UUID)
          ((Map<?, ?>) documents.upload(owner, rid, "12345678901234", sampleDocument())).get("id");
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  void approveFixture(long rid, String owner) {
    reviewer();
    UUID doc = upload(rid, owner);
    restaurants.submit(owner, rid);
    try {
      documents.read("reviewer@example.test", doc, false);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
    restaurants.review("reviewer@example.test", rid, "APPROVED", "Test fixture review", doc, 1L);
  }

  @Test
  void loginSelectionDoesNotGrantRoles() throws Exception {
    account("login@example.test");
    mvc.perform(
            post("/api/v1/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(
                    "{\"email\":\"login@example.test\",\"password\":\""
                        + pass
                        + "\",\"role\":\"ADMIN\"}"))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.detail")
                .value("This account uses Customer Login. Choose that login option."));
    assertEquals(
        "CUSTOMER", db.one("select role from users where email='login@example.test'").get("role"));
    for (String role : List.of("CUSTOMER", "RESTAURANT_OWNER", "ADMIN")) {
      db.jdbc.update("update users set role=? where email='login@example.test'", role);
      mvc.perform(
              post("/api/v1/auth/login")
                  .with(csrf())
                  .contentType("application/json")
                  .content(
                      "{\"email\":\"login@example.test\",\"password\":\""
                          + pass
                          + "\",\"role\":\""
                          + role
                          + "\"}"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.role").value(role));
    }
  }

  @Test
  void ownerVerificationOnlyCreatesOwnerAndCustomerCannotChooseAdmin() throws Exception {
    auth.requestOwner("newowner@example.test");
    String body =
        db.one("select body from mail_outbox where recipient='newowner@example.test'")
            .get("body")
            .toString();
    auth.complete(body.split("#token=")[1].split("\\s")[0], "SIGNUP", "Owner", pass);
    assertEquals(
        "RESTAURANT_OWNER",
        db.one("select role from users where email='newowner@example.test'").get("role"));
    mvc.perform(
            post("/api/v1/auth/signup")
                .with(csrf())
                .contentType("application/json")
                .content("{\"email\":\"tampered@example.test\",\"role\":\"ADMIN\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void privateDocumentsRequireOwnerOrAdminAndCannotApproveWithoutReview() throws Exception {
    account("owner@example.test");
    account("other@example.test");
    reviewer();
    long rid = restaurant("owner@example.test", "Secure Kitchen");
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where email='other@example.test'");
    assertThrows(Exception.class, () -> restaurants.submit("owner@example.test", rid));
    UUID doc = upload(rid, "owner@example.test");
    restaurants.submit("owner@example.test", rid);
    assertThrows(
        Exception.class,
        () -> restaurants.review("reviewer@example.test", rid, "APPROVED", "", doc, 1L));
    mvc.perform(get("/api/v1/documents/" + doc)).andExpect(status().isUnauthorized());
    mvc.perform(
            get("/api/v1/documents/" + doc)
                .with(user("other@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/v1/documents/" + doc)
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store, private"));
    documents.read("reviewer@example.test", doc, false);
    restaurants.review("reviewer@example.test", rid, "APPROVED", "Reviewed", doc, 1L);
    UUID replacement = upload(rid, "owner@example.test");
    assertNotEquals(doc, replacement);
    assertEquals("DRAFT", restaurants.owned("owner@example.test", rid).get("status"));
    assertEquals(2, documents.list("owner@example.test", rid).size());
    restaurants.submit("owner@example.test", rid);
    assertThrows(
        Exception.class,
        () -> restaurants.review("reviewer@example.test", rid, "APPROVED", "", doc, 1L));
    documents.read("reviewer@example.test", replacement, false);
    restaurants.review("reviewer@example.test", rid, "APPROVED", "Reviewed", replacement, 1L);
    restaurants.review(
        "reviewer@example.test", rid, "SUSPENDED", "Needs review", currentDocument(rid), 1L);
    upload(rid, "owner@example.test");
    assertEquals("SUSPENDED", restaurants.owned("owner@example.test", rid).get("status"));
    assertThrows(Exception.class, () -> restaurants.submit("owner@example.test", rid));
  }

  @Test
  void invalidUploadsAreRejectedAndAdminHasNoOperationalEndpoints() throws Exception {
    account("owner@example.test");
    reviewer();
    long rid = restaurant("owner@example.test", "Upload Kitchen");
    for (var file :
        List.of(
            new org.springframework.mock.web.MockMultipartFile(
                "file", "bad.html", "text/html", "<script>bad</script>".getBytes()),
            new org.springframework.mock.web.MockMultipartFile(
                "file", "bad.pdf", "application/pdf", "not a pdf".getBytes()),
            new org.springframework.mock.web.MockMultipartFile(
                "file", "empty.png", "image/png", new byte[0]),
            new org.springframework.mock.web.MockMultipartFile(
                "file", "big.pdf", "application/pdf", new byte[10485761]),
            new org.springframework.mock.web.MockMultipartFile(
                "file", "fake.jpg", "application/pdf", "%PDF-1.4\n%%EOF".getBytes()))) {
      assertThrows(
          Exception.class,
          () -> documents.upload("owner@example.test", rid, "12345678901234", file));
    }
    assertTrue(documents.list("owner@example.test", rid).isEmpty());
    for (String path :
        List.of(
            "/admin/orders",
            "/admin/metrics",
            "/admin/products",
            "/admin/customers",
            "/admin/audit",
            "/admin/reviews",
            "/owner/restaurants/" + rid + "/orders",
            "/orders",
            "/cart"))
      mvc.perform(get("/api/v1" + path).with(user("reviewer@example.test").roles("ADMIN")))
          .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/admin/products")
                .with(user("reviewer@example.test").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void archivedDishPreservesHistoryAndOtherOwnerCannotEdit() {
    long rid = secondKitchen();
    long addr = address(account("customer@example.test"));
    account("other@example.test");
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where email='other@example.test'");
    orders.quantity("customer@example.test", 2, 1);
    UUID oid =
        (UUID)
            ((Map<?, ?>) orders.checkout("customer@example.test", addr, UUID.randomUUID()))
                .get("id");
    assertThrows(Exception.class, () -> restaurants.archive("other@example.test", rid, 2));
    restaurants.archive("owner@example.test", rid, 2);
    assertFalse(
        ((List<?>) orders.detail("customer@example.test", oid, false).get("items")).isEmpty());
    assertThrows(Exception.class, () -> orders.quantity("customer@example.test", 2, 1));
    assertThrows(
        Exception.class,
        () ->
            restaurants.saveProduct(
                "owner@example.test",
                rid,
                1L,
                new com.foodfenzy.restaurants.ProductInput(
                    "Changed",
                    "Fresh",
                    new BigDecimal("100"),
                    1,
                    "/images/paneer.jpg",
                    true,
                    10,
                    false)));
  }

  @Test
  void imageUploadsDecodeAndUseSafePreviewHeaders() throws Exception {
    account("owner@example.test");
    long rid = restaurant("owner@example.test", "Image Kitchen");
    var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(
        new java.awt.image.BufferedImage(20, 20, java.awt.image.BufferedImage.TYPE_INT_RGB),
        "png",
        out);
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "../private-scan.png", "image/png", out.toByteArray());
    UUID doc =
        (UUID)
            ((Map<?, ?>) documents.upload("owner@example.test", rid, "12345678901234", file))
                .get("id");
    var response = documents.read("owner@example.test", doc, true);
    assertArrayEquals(out.toByteArray(), response.getBody());
    assertTrue(response.getHeaders().getFirst("Content-Disposition").startsWith("inline;"));
    assertTrue(response.getHeaders().getFirst("Content-Security-Policy").contains("sandbox"));
    assertFalse(documents.list("owner@example.test", rid).getFirst().containsKey("storage_name"));
    assertEquals(
        "private-scan.png",
        documents.list("owner@example.test", rid).getFirst().get("original_name"));
  }

  @Test
  void rolledBackUploadRemovesItsFileAndMetadata() {
    account("owner@example.test");
    long rid = restaurant("owner@example.test", "Rollback Kitchen");
    var file = new java.util.concurrent.atomic.AtomicReference<String>();
    var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    assertThrows(
        RuntimeException.class,
        () ->
            tx.executeWithoutResult(
                status -> {
                  UUID id = upload(rid, "owner@example.test");
                  file.set(
                      db.one("select storage_name from restaurant_documents where id=?", id)
                          .get("storage_name")
                          .toString());
                  throw new RuntimeException("Simulated failed transaction");
                }));
    assertTrue(documents.list("owner@example.test", rid).isEmpty());
    assertFalse(
        java.nio.file.Files.exists(
            java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"),
                "foodfenzy-doc-tests-" + ProcessHandle.current().pid(),
                file.get())));
  }

  com.foodfenzy.restaurants.RestaurantService.Profile auditProfile(
      String name, String address, boolean accepting) {
    return new com.foodfenzy.restaurants.RestaurantService.Profile(
        name,
        "Fresh local food",
        "Indian",
        "Pune",
        address,
        "9876543210",
        "/images/paneer.jpg",
        java.time.LocalTime.of(10, 0),
        java.time.LocalTime.of(23, 0),
        true,
        "1,2,3,4,5,6,7",
        accepting);
  }

  @Test
  void unavailableCartItemsCanAlwaysBeReducedOrRemoved() {
    long rid = secondKitchen();
    account("buyer@example.test");
    orders.quantity("buyer@example.test", 2, 5);
    restaurants.archive("owner@example.test", rid, 2);
    orders.quantity("buyer@example.test", 2, 4);
    assertEquals(4, db.one("select quantity from cart_items where product_id=2").get("quantity"));
    var increase =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> orders.quantity("buyer@example.test", 2, 5));
    assertEquals(404, increase.getStatusCode().value());
    db.jdbc.update("update products set archived=false,stock=0 where id=2");
    db.jdbc.update("update restaurants set status='SUSPENDED' where id=?", rid);
    orders.quantity("buyer@example.test", 2, 3);
    orders.quantity("buyer@example.test", 2, 0);
    assertTrue(((List<?>) orders.cart("buyer@example.test")).isEmpty());
    assertEquals(0, db.one("select stock from products where id=2").get("stock"));
  }

  @Test
  void identityChangesRequireVersionedReviewButAvailabilityDoesNot() throws Exception {
    long rid = secondKitchen();
    UUID doc = currentDocument(rid);
    restaurants.update(
        "owner@example.test", rid, auditProfile("Second Kitchen", "42 Kitchen Road", false));
    assertEquals("APPROVED", restaurants.owned("owner@example.test", rid).get("status"));
    assertEquals(1L, restaurants.owned("owner@example.test", rid).get("profile_version"));
    restaurants.update(
        "owner@example.test", rid, auditProfile("New Business", "New Address", true));
    assertEquals("DRAFT", restaurants.owned("owner@example.test", rid).get("status"));
    assertEquals(2L, restaurants.owned("owner@example.test", rid).get("profile_version"));
    mvc.perform(get("/api/v1/catalog/restaurants/" + rid)).andExpect(status().isNotFound());
    restaurants.submit("owner@example.test", rid);
    var stale =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> restaurants.review("reviewer@example.test", rid, "APPROVED", "", doc, 1L));
    assertEquals(400, stale.getStatusCode().value());
    // Knowing the new version alone does not reuse a document inspection for the old identity.
    var uninspected =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> restaurants.review("reviewer@example.test", rid, "APPROVED", "", doc, 2L));
    assertEquals(400, uninspected.getStatusCode().value());
    documents.read("reviewer@example.test", doc, false);
    restaurants.review("reviewer@example.test", rid, "APPROVED", "Reviewed new identity", doc, 2L);
    assertEquals(
        "Second Kitchen",
        db.one(
                "select profile_snapshot->>'name' as name from restaurant_reviews where"
                    + " restaurant_id=? and action='APPROVED' and profile_version=1",
                rid)
            .get("name"));
    assertEquals(
        "New Business",
        db.one(
                "select profile_snapshot->>'name' as name from restaurant_reviews where"
                    + " restaurant_id=? and action='APPROVED' and profile_version=2",
                rid)
            .get("name"));
    restaurants.review("reviewer@example.test", rid, "SUSPENDED", "Check identity", doc, 2L);
    restaurants.update(
        "owner@example.test", rid, auditProfile("Another Name", "New Address", true));
    assertEquals("SUSPENDED", restaurants.owned("owner@example.test", rid).get("status"));
  }

  @Test
  void staleRejectionsCannotReviewAnotherDocumentVersion() throws Exception {
    long rid = secondKitchen();
    UUID previous = currentDocument(rid);
    UUID current = upload(rid, "owner@example.test");
    restaurants.submit("owner@example.test", rid);
    var stale =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () ->
                restaurants.review(
                    "reviewer@example.test", rid, "REJECTED", "Old document", previous, 1L));
    assertEquals(400, stale.getStatusCode().value());
    restaurants.review("reviewer@example.test", rid, "REJECTED", "Current document", current, 1L);
    assertEquals(
        current,
        db.one(
                "select document_id from restaurant_reviews where restaurant_id=? and"
                    + " action='REJECTED'",
                rid)
            .get("document_id"));
  }

  @Test
  void orderedGroupUsesImmutablePricesNamesAndTotalsWithoutAddress() {
    long rid = secondKitchen();
    long addr = address(account("host@example.test"));
    account("friend@example.test");
    db.jdbc.update("update products set price=199.50 where id=2");
    UUID gid = group("host@example.test", rid);
    groups.join("friend@example.test", invite("host@example.test", gid));
    groups.quantity("host@example.test", gid, 2, 1);
    groups.quantity("friend@example.test", gid, 2, 1);
    groups.state("host@example.test", gid, "LOCKED");
    groups.checkout("host@example.test", gid, addr);
    db.jdbc.update("update products set name='Changed',price=999.99,archived=true where id=2");
    var view = groups.detail("friend@example.test", gid);
    for (var item : (List<Map<String, Object>>) view.get("items")) {
      assertEquals("Paneer", item.get("name"));
      assertEquals(new BigDecimal("199.50"), item.get("price"));
    }
    assertEquals(new BigDecimal("399.00"), view.get("subtotal"));
    assertEquals(new BigDecimal("39.00"), view.get("delivery_fee"));
    assertEquals(new BigDecimal("438.00"), view.get("total"));
    assertFalse(view.containsKey("address_snapshot"));
    assertFalse(view.containsKey("email"));
  }

  @Test
  void ownerPaginationFindsOldActiveOrdersAndKeepsTenantIsolation() throws Exception {
    long rid = secondKitchen();
    long buyer = account("buyer@example.test");
    account("another-owner@example.test");
    restaurant("another-owner@example.test", "Other Kitchen");
    db.jdbc.update(
        "insert into"
            + " orders(id,user_id,idempotency_key,address_snapshot,subtotal,delivery_fee,total,status,restaurant_id,restaurant_name,created_at)"
            + " select gen_random_uuid(),?,gen_random_uuid(),'Test',100,39,139,case when n=201 then"
            + " 'PLACED' else 'DELIVERED' end,?,'Second Kitchen',now()-n*interval '1 second' from"
            + " generate_series(1,201) n",
        buyer,
        rid);
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?page=0&size=25")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(201))
        .andExpect(jsonPath("$.pages").value(9))
        .andExpect(jsonPath("$.items.length()").value(25));
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?page=8&size=25")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].status").value("PLACED"));
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?status=ACTIVE")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1));
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?search=NoSuchCustomer")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(0));
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?page=8")
                .with(user("another-owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/v1/owner/restaurants/" + rid + "/orders?size=99999")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void productPricesRejectSubPaiseValues() throws Exception {
    long rid = secondKitchen();
    mvc.perform(
            post("/api/v1/owner/restaurants/" + rid + "/products")
                .with(user("owner@example.test").roles("RESTAURANT_OWNER"))
                .with(csrf())
                .contentType("application/json")
                .content(
                    "{\"name\":\"Test\",\"description\":\"Test"
                        + " dish\",\"price\":1.001,\"categoryId\":1,\"imageUrl\":\"/images/paneer.jpg\",\"vegetarian\":true,\"stock\":10,\"archived\":false}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void forwardedClientAddressRequiresTrustedPeerAndSingleLiteral() {
    var resolver = new com.foodfenzy.auth.ClientAddress("192.0.2.10");
    var request = new org.springframework.mock.web.MockHttpServletRequest();
    request.setRemoteAddr("192.0.2.10");
    request.addHeader("X-Real-IP", "198.51.100.1");
    assertEquals("198.51.100.1", resolver.resolve(request));
    request.removeHeader("X-Real-IP");
    request.addHeader("X-Real-IP", "198.51.100.2");
    assertEquals("198.51.100.2", resolver.resolve(request));
    request.setRemoteAddr("203.0.113.9");
    assertEquals("203.0.113.9", resolver.resolve(request));
    request.setRemoteAddr("192.0.2.10");
    request.removeHeader("X-Real-IP");
    request.addHeader("X-Real-IP", "198.51.100.1, 198.51.100.2");
    assertEquals("192.0.2.10", resolver.resolve(request));
    request.removeHeader("X-Real-IP");
    request.addHeader("X-Real-IP", "attacker.example");
    assertEquals("192.0.2.10", resolver.resolve(request));
    assertEquals("192.0.2.10", new com.foodfenzy.auth.ClientAddress("").resolve(request));
  }

  @Autowired com.foodfenzy.payments.PaymentService payments;

  @org.springframework.test.context.bean.override.mockito.MockitoBean
  com.foodfenzy.payments.PaymentGateway gateway;

  final Map<String, com.foodfenzy.payments.PaymentGateway.GatewayOrder> remoteOrders =
      new ConcurrentHashMap<>();
  final Map<String, com.foodfenzy.payments.PaymentGateway.Payment> remotePayments =
      new ConcurrentHashMap<>();
  final Map<UUID, com.foodfenzy.payments.PaymentGateway.Refund> remoteRefunds =
      new ConcurrentHashMap<>();

  void gatewaySetup() {
    remoteOrders.clear();
    remotePayments.clear();
    remoteRefunds.clear();
    org.mockito.Mockito.when(gateway.refunds(org.mockito.ArgumentMatchers.anyString()))
        .thenAnswer(
            a ->
                remoteRefunds.values().stream()
                    .filter(r -> r.paymentId().equals(a.getArgument(0)))
                    .toList());
    org.mockito.Mockito.doAnswer(
            a -> {
              assertFalse(
                  org.springframework.transaction.support.TransactionSynchronizationManager
                      .isActualTransactionActive());
              UUID id = a.getArgument(0);
              long amount = a.getArgument(1);
              var r =
                  new com.foodfenzy.payments.PaymentGateway.GatewayOrder(
                      "order_" + id.toString().replace("-", ""),
                      amount,
                      "INR",
                      "created",
                      id.toString());
              remoteOrders.put(r.id(), r);
              return r;
            })
        .when(gateway)
        .create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong());
    org.mockito.Mockito.when(gateway.find(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(
            a ->
                remoteOrders.values().stream()
                    .filter(r -> r.receipt().equals(a.getArgument(0).toString()))
                    .toList());
    org.mockito.Mockito.when(gateway.order(org.mockito.ArgumentMatchers.anyString()))
        .thenAnswer(a -> remoteOrders.get(a.getArgument(0)));
    org.mockito.Mockito.when(gateway.payments(org.mockito.ArgumentMatchers.anyString()))
        .thenAnswer(
            a ->
                remotePayments.values().stream()
                    .filter(r -> r.orderId().equals(a.getArgument(0)))
                    .toList());
    org.mockito.Mockito.when(gateway.payment(org.mockito.ArgumentMatchers.anyString()))
        .thenAnswer(a -> remotePayments.get(a.getArgument(0)));
    org.mockito.Mockito.doAnswer(
            a -> {
              assertFalse(
                  org.springframework.transaction.support.TransactionSynchronizationManager
                      .isActualTransactionActive());
              String payment = a.getArgument(0);
              long amount = a.getArgument(1);
              UUID key = a.getArgument(2);
              return remoteRefunds.computeIfAbsent(
                  key,
                  k ->
                      new com.foodfenzy.payments.PaymentGateway.Refund(
                          "rfnd_" + k.toString().replace("-", ""), payment, amount, "pending"));
            })
        .when(gateway)
        .refund(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyLong(),
            org.mockito.ArgumentMatchers.any());
    org.mockito.Mockito.when(gateway.refundStatus(org.mockito.ArgumentMatchers.anyString()))
        .thenAnswer(
            a ->
                remoteRefunds.values().stream()
                    .filter(r -> r.id().equals(a.getArgument(0)))
                    .findFirst()
                    .orElseThrow());
  }

  UUID online() {
    gatewaySetup();
    long uid = account("payer@example.test"), addr = address(uid);
    orders.quantity("payer@example.test", 1, 2);
    return (UUID)
        ((Map<?, ?>) payments.start("payer@example.test", addr, UUID.randomUUID(), null)).get("id");
  }

  com.foodfenzy.payments.PaymentGateway.Payment captured(UUID id) {
    String go =
        db.one("select gateway_order_id from payments where order_id=?", id)
            .get("gateway_order_id")
            .toString();
    var old = remoteOrders.get(go);
    remoteOrders.put(
        go,
        new com.foodfenzy.payments.PaymentGateway.GatewayOrder(
            go, old.amount(), "INR", "paid", id.toString()));
    var p =
        new com.foodfenzy.payments.PaymentGateway.Payment(
            "pay_" + id.toString().replace("-", ""), go, old.amount(), "INR", "captured");
    remotePayments.put(p.id(), p);
    return p;
  }

  String sign(String value, String secret) throws Exception {
    var mac = javax.crypto.Mac.getInstance("HmacSHA256");
    mac.init(
        new javax.crypto.spec.SecretKeySpec(
            secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
    return HexFormat.of()
        .formatHex(mac.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  void due(UUID id) {
    db.jdbc.update("update payments set next_attempt=now(),lease_until=null where order_id=?", id);
  }

  int stock() {
    return ((Number) db.one("select stock from products where id=1").get("stock")).intValue();
  }

  Object orderStatus(UUID id) {
    return orders.detail("payer@example.test", id, false).get("status");
  }

  Object paid(UUID id) {
    return orders.detail("payer@example.test", id, false).get("payment_status");
  }

  Object refundState(UUID id) {
    return db.one("select state from refunds where order_id=?", id).get("state");
  }

  @Test
  void paymentReservationAndConcurrentCaptureAreExactlyOnce() throws Exception {
    UUID id = online();
    assertEquals(3, stock());
    assertEquals(1, db.rows("select * from cart_items").size());
    assertEquals("AWAITING_PAYMENT", orderStatus(id));
    assertThrows(Exception.class, () -> orders.quantity("payer@example.test", 1, 0));
    long addr = ((Number) db.one("select id from addresses").get("id")).longValue();
    assertThrows(
        Exception.class, () -> orders.checkout("payer@example.test", addr, UUID.randomUUID()));
    assertEquals(
        id,
        ((Map<?, ?>) payments.start("payer@example.test", addr, UUID.randomUUID(), null))
            .get("id"));
    var p = captured(id);
    String signature = sign(p.orderId() + "|" + p.id(), "test-secret");
    try (var pool = Executors.newFixedThreadPool(2)) {
      var a = pool.submit(() -> payments.verify("payer@example.test", id, p.id(), signature));
      var b = pool.submit(() -> payments.verify("payer@example.test", id, p.id(), signature));
      a.get(10, TimeUnit.SECONDS);
      b.get(10, TimeUnit.SECONDS);
    }
    assertEquals(3, stock());
    assertTrue(db.rows("select * from cart_items").isEmpty());
    assertEquals("PLACED", orderStatus(id));
    assertEquals("PAID", paid(id));
    assertEquals(
        1, db.rows("select * from order_history where order_id=? and status='PLACED'", id).size());
    org.mockito.Mockito.verify(gateway, org.mockito.Mockito.times(1))
        .create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong());
  }

  @Test
  void paymentSignatureAmountOwnershipRolesAndCsrfAreEnforced() throws Exception {
    UUID id = online();
    account("stranger@example.test");
    var p = captured(id);
    assertThrows(Exception.class, () -> payments.checkout("stranger@example.test", id));
    assertThrows(
        Exception.class, () -> payments.verify("payer@example.test", id, p.id(), "0".repeat(64)));
    remotePayments.put(
        p.id(),
        new com.foodfenzy.payments.PaymentGateway.Payment(
            p.id(), p.orderId(), 1, "INR", "captured"));
    assertThrows(
        Exception.class,
        () ->
            payments.verify(
                "payer@example.test", id, p.id(), sign(p.orderId() + "|" + p.id(), "test-secret")));
    assertEquals("UNPAID", paid(id));
    assertEquals(3, stock());
    mvc.perform(
            post("/api/v1/payments/" + id + "/checkout")
                .with(user("stranger@example.test").roles("CUSTOMER"))
                .with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/payments/" + id + "/checkout")
                .with(user("payer@example.test").roles("ADMIN"))
                .with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/payments/" + id + "/checkout")
                .with(user("payer@example.test").roles("CUSTOMER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void authorizedAndFailedPaymentAttemptsAllowRetryWithoutFulfillment() throws Exception {
    UUID id = online();
    var p = captured(id);
    remotePayments.put(
        p.id(),
        new com.foodfenzy.payments.PaymentGateway.Payment(
            p.id(), p.orderId(), p.amount(), "INR", "authorized"));
    payments.verify(
        "payer@example.test", id, p.id(), sign(p.orderId() + "|" + p.id(), "test-secret"));
    assertEquals("UNPAID", paid(id));
    remotePayments.put(
        p.id(),
        new com.foodfenzy.payments.PaymentGateway.Payment(
            p.id(), p.orderId(), p.amount(), "INR", "failed"));
    due(id);
    payments.process(id);
    assertEquals("FAILED", db.one("select state from payments where order_id=?", id).get("state"));
    remotePayments.put(
        "pay_retry",
        new com.foodfenzy.payments.PaymentGateway.Payment(
            "pay_retry", p.orderId(), p.amount(), "INR", "captured"));
    due(id);
    payments.process(id);
    assertEquals("PAID", paid(id));
    assertEquals(3, stock());
  }

  @Test
  void expiredReservationReleasesOnceAndLatePaymentRefunds() {
    UUID id = online();
    db.jdbc.update("update payments set expires_at=now()-interval '1 second' where order_id=?", id);
    payments.expireReservations();
    payments.expireReservations();
    assertEquals(5, stock());
    captured(id);
    due(id);
    payments.process(id);
    assertEquals("CANCELLED", orderStatus(id));
    assertEquals(5, stock());
    assertEquals("PROCESSING", refundState(id));
    assertEquals(1, db.rows("select * from cart_items").size());
    remoteRefunds.replaceAll(
        (k, r) ->
            new com.foodfenzy.payments.PaymentGateway.Refund(
                r.id(), r.paymentId(), r.amount(), "processed"));
    due(id);
    payments.process(id);
    due(id);
    payments.process(id);
    assertEquals("COMPLETED", refundState(id));
    assertEquals(1, remoteRefunds.size());
  }

  @Test
  void prepaidCancellationCannotCollectCashAndRefundTimeoutIsIdempotent() {
    UUID id = online();
    captured(id);
    due(id);
    payments.process(id);
    assertThrows(Exception.class, () -> orders.collect("payer@example.test", id));
    orders.transition("payer@example.test", id, "CANCELLED", false);
    orders.transition("payer@example.test", id, "CANCELLED", false);
    assertEquals(5, stock());
    assertEquals("REQUESTED", refundState(id));
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    org.mockito.Mockito.doAnswer(
            a -> {
              UUID key = a.getArgument(2);
              String pid = a.getArgument(0);
              long amount = a.getArgument(1);
              var r =
                  remoteRefunds.computeIfAbsent(
                      key,
                      k ->
                          new com.foodfenzy.payments.PaymentGateway.Refund(
                              "rfnd_timeout", pid, amount, "processed"));
              if (calls.getAndIncrement() == 0) throw new IllegalStateException("timeout");
              return r;
            })
        .when(gateway)
        .refund(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyLong(),
            org.mockito.ArgumentMatchers.any());
    due(id);
    payments.process(id);
    assertEquals("PROCESSING", refundState(id));
    due(id);
    payments.process(id);
    assertEquals("COMPLETED", refundState(id));
    assertEquals(1, remoteRefunds.size());
  }

  @Test
  void uncertainGatewayCreationReconcilesReceiptWithoutDuplicateCreate() {
    gatewaySetup();
    org.mockito.Mockito.doAnswer(
            a -> {
              UUID id = a.getArgument(0);
              long amount = a.getArgument(1);
              remoteOrders.put(
                  "order_uncertain",
                  new com.foodfenzy.payments.PaymentGateway.GatewayOrder(
                      "order_uncertain", amount, "INR", "created", id.toString()));
              throw new IllegalStateException("timeout");
            })
        .when(gateway)
        .create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong());
    long uid = account("payer@example.test"), addr = address(uid);
    orders.quantity("payer@example.test", 1, 1);
    UUID id =
        (UUID)
            ((Map<?, ?>) payments.start("payer@example.test", addr, UUID.randomUUID(), null))
                .get("id");
    assertNull(
        db.one("select gateway_order_id from payments where order_id=?", id)
            .get("gateway_order_id"));
    due(id);
    payments.process(id);
    assertEquals(
        "order_uncertain",
        db.one("select gateway_order_id from payments where order_id=?", id)
            .get("gateway_order_id"));
    org.mockito.Mockito.verify(gateway, org.mockito.Mockito.times(1))
        .create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong());
  }

  @Test
  void rawSignedWebhooksDeduplicateAndRecoverWithoutBrowser() throws Exception {
    UUID id = online();
    var p = captured(id);
    String body =
        "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\""
            + p.id()
            + "\",\"order_id\":\""
            + p.orderId()
            + "\"}}}}";
    mvc.perform(
            post("/api/v1/payments/webhook")
                .contentType("application/json")
                .content(body)
                .header("X-Razorpay-Signature", "0".repeat(64)))
        .andExpect(status().isBadRequest());
    for (int i = 0; i < 2; i++)
      mvc.perform(
              post("/api/v1/payments/webhook")
                  .contentType("application/json")
                  .content(body)
                  .header("X-Razorpay-Signature", sign(body, "webhook-secret"))
                  .header("X-Razorpay-Event-Id", "evt_test"))
          .andExpect(status().isOk());
    assertEquals(1, db.rows("select * from payment_webhooks").size());
    assertEquals("UNPAID", paid(id));
    payments.work();
    assertEquals("PAID", paid(id));
    assertNotNull(db.one("select processed_at from payment_webhooks").get("processed_at"));
    String old = body.replace("payment.captured", "payment.failed");
    payments.webhook(
        old.getBytes(java.nio.charset.StandardCharsets.UTF_8),
        sign(old, "webhook-secret"),
        "evt_old");
    payments.work();
    assertEquals("PAID", paid(id));
    assertThrows(
        Exception.class,
        () ->
            payments.webhook(
                old.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                sign(old, "webhook-secret"),
                "evt_test"));
  }

  @Test
  void groupPaymentHostOnlyLocksChoicesAndRetainsSnapshots() {
    gatewaySetup();
    long host = account("payer@example.test"),
        member = account("member@example.test"),
        addr = address(host);
    UUID gid =
        (UUID) ((Map<?, ?>) groups.create("payer@example.test", 1, "Pay together", 30)).get("id");
    db.jdbc.update("insert into group_members(group_id,user_id) values(?,?)", gid, member);
    groups.quantity("payer@example.test", gid, 1, 1);
    groups.quantity("member@example.test", gid, 1, 1);
    groups.state("payer@example.test", gid, "LOCKED");
    assertThrows(
        Exception.class, () -> payments.start("member@example.test", addr, UUID.randomUUID(), gid));
    UUID id =
        (UUID)
            ((Map<?, ?>) payments.start("payer@example.test", addr, UUID.randomUUID(), gid))
                .get("id");
    assertEquals("PAYMENT_PENDING", groups.detail("payer@example.test", gid).get("status"));
    assertFalse(groups.detail("member@example.test", gid).containsKey("pending_order_id"));
    assertThrows(Exception.class, () -> groups.state("payer@example.test", gid, "OPEN"));
    assertThrows(Exception.class, () -> groups.checkout("payer@example.test", gid, addr));
    assertThrows(Exception.class, () -> payments.checkout("member@example.test", id));
    db.jdbc.update("update products set name='New name',price=999 where id=1");
    captured(id);
    due(id);
    payments.process(id);
    var g = groups.detail("member@example.test", gid);
    assertEquals("ORDERED", g.get("status"));
    assertEquals(new BigDecimal("578.00"), g.get("subtotal"));
    assertFalse(g.containsKey("payment"));
    assertFalse(g.containsKey("address_snapshot"));
    assertEquals("Biryani", ((Map<?, ?>) ((List<?>) g.get("items")).getFirst()).get("name"));
  }

  @Test
  void cancelledGroupPaymentCannotReplaceLaterCodOrder() {
    gatewaySetup();
    long host = account("payer@example.test"), addr = address(host);
    UUID gid =
        (UUID) ((Map<?, ?>) groups.create("payer@example.test", 1, "Retry group", 30)).get("id");
    groups.quantity("payer@example.test", gid, 1, 1);
    groups.state("payer@example.test", gid, "LOCKED");
    UUID old =
        (UUID)
            ((Map<?, ?>) payments.start("payer@example.test", addr, UUID.randomUUID(), gid))
                .get("id");
    orders.transition("payer@example.test", old, "CANCELLED", false);
    assertEquals(5, stock());
    assertEquals("LOCKED", groups.detail("payer@example.test", gid).get("status"));
    UUID next = (UUID) ((Map<?, ?>) groups.checkout("payer@example.test", gid, addr)).get("id");
    captured(old);
    due(old);
    payments.process(old);
    assertEquals(next, groups.detail("payer@example.test", gid).get("order_id"));
    assertEquals(4, stock());
    assertEquals("PROCESSING", refundState(old));
  }

  @Test
  void providerBackoffStopsAndExpiredLeaseRecovers() {
    UUID id = online();
    org.mockito.Mockito.doThrow(new IllegalStateException("offline"))
        .when(gateway)
        .order(org.mockito.ArgumentMatchers.anyString());
    for (int i = 0; i < 9; i++) {
      due(id);
      payments.process(id);
    }
    assertEquals(
        8,
        ((Number) db.one("select failures from payments where order_id=?", id).get("failures"))
            .intValue());
    assertEquals(
        "NEEDS_REVIEW",
        db.one("select last_error from payments where order_id=?", id).get("last_error"));
    org.mockito.Mockito.doAnswer(a -> remoteOrders.get(a.getArgument(0)))
        .when(gateway)
        .order(org.mockito.ArgumentMatchers.anyString());
    db.jdbc.update(
        "update payments set failures=0,lease_until=now()-interval '1 minute',next_attempt=now()"
            + " where order_id=?",
        id);
    payments.process(id);
    assertEquals(
        0,
        ((Number) db.one("select failures from payments where order_id=?", id).get("failures"))
            .intValue());
  }

  @Test
  void restaurantSuspensionDuringPaymentRefundsInsteadOfFulfilling() {
    UUID id = online();
    db.jdbc.update("update restaurants set status='SUSPENDED' where id=1");
    captured(id);
    due(id);
    payments.process(id);
    assertEquals("CANCELLED", orderStatus(id));
    assertEquals(5, stock());
    assertEquals("PROCESSING", refundState(id));
  }

  @Test
  void paymentSettingsDisableMissingKeysAndRejectLiveMode() {
    assertFalse(new com.foodfenzy.payments.PaymentSettings(true, "", "", "").available());
    assertFalse(
        new com.foodfenzy.payments.PaymentSettings(false, "rzp_test_example", "secret", "hook")
            .available());
    assertThrows(
        IllegalStateException.class,
        () ->
            new com.foodfenzy.payments.PaymentSettings(true, "rzp_live_example", "secret", "hook"));
  }

  @Test
  void ownerQueuesHideUnpaidOrdersAndRemainRestaurantScoped() throws Exception {
    UUID id = online();
    long owner = account("ownerpay@example.test"), foreign = account("otherowner@example.test");
    db.jdbc.update("update users set role='RESTAURANT_OWNER' where id in (?,?)", owner, foreign);
    db.jdbc.update("update restaurants set owner_id=? where id=1", owner);
    mvc.perform(
            get("/api/v1/owner/restaurants/1/orders")
                .with(user("ownerpay@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(0));
    mvc.perform(
            get("/api/v1/owner/restaurants/1/orders/" + id)
                .with(user("ownerpay@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    captured(id);
    due(id);
    payments.process(id);
    mvc.perform(
            get("/api/v1/owner/restaurants/1/orders")
                .with(user("ownerpay@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1));
    mvc.perform(
            get("/api/v1/owner/restaurants/1/orders/" + id)
                .with(user("otherowner@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isNotFound());
    orders.transition("payer@example.test", id, "CANCELLED", false);
    due(id);
    payments.process(id);
    remoteRefunds.replaceAll(
        (k, r) ->
            new com.foodfenzy.payments.PaymentGateway.Refund(
                r.id(), r.paymentId(), r.amount(), "processed"));
    due(id);
    payments.process(id);
    mvc.perform(
            get("/api/v1/owner/restaurants/1/metrics")
                .with(user("ownerpay@example.test").roles("RESTAURANT_OWNER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.collected").value(0));
  }

  @Test
  void failedRefundIsNotCompletedOrResubmittedAsNewRefund() {
    UUID id = online();
    captured(id);
    due(id);
    payments.process(id);
    orders.transition("payer@example.test", id, "CANCELLED", false);
    due(id);
    payments.process(id);
    remoteRefunds.replaceAll(
        (k, r) ->
            new com.foodfenzy.payments.PaymentGateway.Refund(
                r.id(), r.paymentId(), r.amount(), "failed"));
    due(id);
    payments.process(id);
    assertEquals("FAILED", refundState(id));
    due(id);
    payments.process(id);
    assertEquals("FAILED", refundState(id));
    assertEquals(1, remoteRefunds.size());
    org.mockito.Mockito.verify(gateway, org.mockito.Mockito.times(1))
        .refund(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyLong(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void parallelOnlineReservationsCannotOversellOrCreateTwoPendingCarts() throws Exception {
    gatewaySetup();
    long uid = account("payer@example.test"), addr = address(uid);
    orders.quantity("payer@example.test", 1, 4);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(() -> payments.start("payer@example.test", addr, UUID.randomUUID(), null));
      var b =
          pool.submit(() -> payments.start("payer@example.test", addr, UUID.randomUUID(), null));
      assertEquals(
          ((Map<?, ?>) a.get(10, TimeUnit.SECONDS)).get("id"),
          ((Map<?, ?>) b.get(10, TimeUnit.SECONDS)).get("id"));
    }
    assertEquals(1, stock());
    assertEquals(1, db.rows("select * from orders").size());
    long second = account("secondpayer@example.test"), secondAddress = address(second);
    db.jdbc.update("insert into cart_items values(?,1,2)", second);
    assertThrows(
        Exception.class,
        () -> payments.start("secondpayer@example.test", secondAddress, UUID.randomUUID(), null));
    assertEquals(1, stock());
  }

  @Test
  void alreadyRefundedProviderPaymentDoesNotIssueAnotherRefund() {
    UUID id = online();
    var p = captured(id);
    remotePayments.put(
        p.id(),
        new com.foodfenzy.payments.PaymentGateway.Payment(
            p.id(), p.orderId(), p.amount(), "INR", "refunded"));
    remoteRefunds.put(
        UUID.randomUUID(),
        new com.foodfenzy.payments.PaymentGateway.Refund(
            "rfnd_existing", p.id(), p.amount(), "processed"));
    due(id);
    payments.process(id);
    assertEquals("CANCELLED", orderStatus(id));
    assertEquals(5, stock());
    assertEquals("COMPLETED", refundState(id));
    org.mockito.Mockito.verify(gateway, org.mockito.Mockito.never())
        .refund(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyLong(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void pendingGroupPaymentsCountTowardActiveGroupLimit() {
    gatewaySetup();
    long host = account("payer@example.test"), addr = address(host);
    UUID gid =
        (UUID) ((Map<?, ?>) groups.create("payer@example.test", 1, "Reserved", 30)).get("id");
    groups.quantity("payer@example.test", gid, 1, 1);
    groups.state("payer@example.test", gid, "LOCKED");
    payments.start("payer@example.test", addr, UUID.randomUUID(), gid);
    for (int i = 0; i < 9; i++) groups.create("payer@example.test", 1, "Other group", 30);
    assertThrows(Exception.class, () -> groups.create("payer@example.test", 1, "Too many", 30));
  }

  @Test
  void callbackProviderTimeoutRemainsPendingAndReconciliationRecovers() throws Exception {
    UUID id = online();
    var p = captured(id);
    org.mockito.Mockito.doThrow(new IllegalStateException("timeout")).when(gateway).payment(p.id());
    var error =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () ->
                payments.verify(
                    "payer@example.test",
                    id,
                    p.id(),
                    sign(p.orderId() + "|" + p.id(), "test-secret")));
    assertEquals(503, error.getStatusCode().value());
    assertEquals("UNPAID", paid(id));
    payments.work();
    assertEquals("PAID", paid(id));
    assertEquals(3, stock());
  }
}
