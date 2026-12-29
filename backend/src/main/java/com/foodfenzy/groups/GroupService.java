package com.foodfenzy.groups;

import com.foodfenzy.auth.AuthService;
import com.foodfenzy.config.Db;
import com.foodfenzy.orders.OrderService;
import com.foodfenzy.restaurants.RestaurantService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupService {
  private final Db db;
  private final RestaurantService restaurants;
  private final OrderService orders;

  public GroupService(Db d, RestaurantService r, OrderService o) {
    db = d;
    restaurants = r;
    orders = o;
  }

  private Map<String, Object> member(String email, UUID id, boolean lock) {
    long uid = db.user(email);
    return db.one(
        "select g.* from group_orders g where g.id=? and exists(select 1 from group_members m where"
            + " m.group_id=g.id and m.user_id=?)"
            + (lock ? " for update" : ""),
        id,
        uid);
  }

  private void host(String email, Map<String, Object> g) {
    if (((Number) g.get("host_id")).longValue() != db.user(email))
      throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.FORBIDDEN, "Only the group host can do that.");
  }

  private boolean beforeDeadline(Map<String, Object> g) {
    return Instant.parse(g.get("deadline").toString()).isAfter(Instant.now());
  }

  private void editable(Map<String, Object> g) {
    Db.require(
        "OPEN".equals(g.get("status")) && beforeDeadline(g),
        "This group is locked or its deadline has passed.");
  }

  public Object list(String email) {
    return db.rows(
        "select g.id,g.name,g.status,g.deadline,g.host_id,g.restaurant_id,r.name as restaurant_name"
            + " from group_orders g join restaurants r on r.id=g.restaurant_id join group_members m"
            + " on m.group_id=g.id where m.user_id=? order by g.created_at desc limit 100",
        db.user(email));
  }

  public Map<String, Object> detail(String email, UUID id) {
    var g = member(email, id, false);
    g.remove("invite_hash");
    if (((Number) g.get("host_id")).longValue() != db.user(email)) g.remove("pending_order_id");
    g.put("is_host", ((Number) g.get("host_id")).longValue() == db.user(email));
    g.put("can_edit", "OPEN".equals(g.get("status")) && beforeDeadline(g));
    g.put(
        "restaurant_name",
        db.one("select name from restaurants where id=?", g.get("restaurant_id")).get("name"));
    g.put(
        "members",
        db.rows(
            "select u.id,u.name from group_members m join users u on u.id=m.user_id where"
                + " group_id=? order by m.joined_at,u.id",
            id));
    g.put(
        "items",
        db.rows(
            "select i.user_id,u.name as"
                + " member_name,i.product_id,i.quantity,coalesce(i.snapshot_name,p.name) as"
                + " name,coalesce(i.snapshot_price,p.price) as"
                + " price,coalesce(i.snapshot_image_url,p.image_url) as"
                + " image_url,p.stock,p.archived from group_items i join products p on"
                + " p.id=i.product_id join users u on u.id=i.user_id where group_id=? order by"
                + " i.user_id,i.product_id",
            id));
    if (g.get("order_id") != null) {
      var order =
          db.one(
              "select status,subtotal,delivery_fee,total from orders where id=?",
              g.get("order_id"));
      g.put("order_status", order.get("status"));
      g.put("subtotal", order.get("subtotal"));
      g.put("delivery_fee", order.get("delivery_fee"));
      g.put("total", order.get("total"));
    }
    return g;
  }

  @Transactional
  public Object create(String email, long rid, String name, int minutes) {
    Db.require(
        minutes >= 5 && minutes <= 1440, "Choose a deadline between 5 minutes and 24 hours.");
    long uid = db.user(email);
    db.one("select id from users where id=? for update", uid);
    Db.require(
        ((Number)
                    db.one(
                            "select count(*) as n from group_orders where host_id=? and status in"
                                + " ('OPEN','LOCKED','PAYMENT_PENDING') and deadline>now()-interval"
                                + " '24 hours'",
                            uid)
                        .get("n"))
                .intValue()
            < 10,
        "You already have 10 active groups. Cancel an unused group first.");
    restaurants.available(rid);
    UUID id = UUID.randomUUID();
    db.jdbc.update(
        "insert into group_orders(id,host_id,restaurant_id,name,deadline) values(?,?,?,?,?)",
        id,
        uid,
        rid,
        name.trim(),
        java.sql.Timestamp.from(Instant.now().plusSeconds(minutes * 60L)));
    db.jdbc.update("insert into group_members(group_id,user_id) values(?,?)", id, uid);
    db.audit(uid, "GROUP_CREATE", id);
    return detail(email, id);
  }

  @Transactional
  public Object invite(String email, UUID id) {
    var g = member(email, id, true);
    host(email, g);
    editable(g);
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    db.jdbc.update("update group_orders set invite_hash=? where id=?", AuthService.hash(token), id);
    return Map.of("token", token);
  }

  @Transactional
  public Object join(String email, String token) {
    var g =
        db.one(
            "select * from group_orders where invite_hash=? for update", AuthService.hash(token));
    editable(g);
    UUID id = (UUID) g.get("id");
    long uid = db.user(email);
    if (db.rows("select 1 from group_members where group_id=? and user_id=?", id, uid).isEmpty()) {
      Db.require(
          ((Number) db.one("select count(*) as n from group_members where group_id=?", id).get("n"))
                  .intValue()
              < 30,
          "This group has reached its limit of 30 people.");
      db.jdbc.update("insert into group_members(group_id,user_id) values(?,?)", id, uid);
    }
    return Map.of("id", id);
  }

  @Transactional
  public void quantity(String email, UUID id, long pid, int quantity) {
    var g = member(email, id, true);
    editable(g);
    long uid = db.user(email);
    Db.require(quantity >= 0 && quantity <= 99, "Invalid quantity");
    if (quantity == 0) {
      db.jdbc.update(
          "delete from group_items where group_id=? and user_id=? and product_id=?", id, uid, pid);
      return;
    }
    restaurants.available(((Number) g.get("restaurant_id")).longValue());
    var p =
        db.one(
            "select * from products where id=? and restaurant_id=? and not archived",
            pid,
            g.get("restaurant_id"));
    long other =
        ((Number)
                db.one(
                        "select coalesce(sum(quantity),0) as n from group_items where group_id=?"
                            + " and product_id=? and user_id!=?",
                        id,
                        pid,
                        uid)
                    .get("n"))
            .longValue();
    Db.require(
        other + quantity <= Math.min(((Number) p.get("stock")).intValue(), 99),
        "Not enough portions for the whole group. Reduce the quantity.");
    db.jdbc.update(
        "insert into group_items(group_id,user_id,product_id,quantity) values(?,?,?,?) on"
            + " conflict(group_id,user_id,product_id) do update set quantity=excluded.quantity",
        id,
        uid,
        pid,
        quantity);
  }

  @Transactional
  public void state(String email, UUID id, String next) {
    var g = member(email, id, true);
    host(email, g);
    String current = g.get("status").toString();
    boolean allowed =
        next.equals("LOCKED") && current.equals("OPEN")
            || next.equals("OPEN") && current.equals("LOCKED") && beforeDeadline(g)
            || next.equals("CANCELLED") && List.of("OPEN", "LOCKED").contains(current);
    Db.require(allowed, "This group status change is not allowed.");
    db.jdbc.update("update group_orders set status=? where id=?", next, id);
    db.audit(db.user(email), "GROUP_" + next, id);
  }

  @Transactional
  public Object checkout(String email, UUID id, long address) {
    var g = member(email, id, true);
    host(email, g);
    if (g.get("order_id") != null) return orders.detail(email, (UUID) g.get("order_id"), false);
    Db.require(
        g.get("status").equals("LOCKED"),
        "Lock the group before checkout so everyone’s choices are final.");
    Db.require(
        Instant.now().isBefore(Instant.parse(g.get("deadline").toString()).plusSeconds(86400)),
        "This group has expired. Start a new group.");
    var items =
        db.rows(
            "select product_id,sum(quantity)::integer as quantity from group_items where group_id=?"
                + " group by product_id order by product_id",
            id);
    var o =
        orders.checkoutGroup(
            email, address, id, ((Number) g.get("restaurant_id")).longValue(), items);
    db.jdbc.update(
        "update group_items i set"
            + " snapshot_name=o.name,snapshot_price=o.unit_price,snapshot_image_url=p.image_url"
            + " from order_items o,products p where i.group_id=? and o.order_id=? and"
            + " o.product_id=i.product_id and p.id=i.product_id",
        id,
        o.get("id"));
    db.jdbc.update(
        "update group_orders set status='ORDERED',order_id=?,invite_hash=null where id=?",
        o.get("id"),
        id);
    db.audit(db.user(email), "GROUP_CHECKOUT", id);
    return o;
  }
}
