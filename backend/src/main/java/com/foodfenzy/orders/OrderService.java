package com.foodfenzy.orders;

import com.foodfenzy.config.Db;
import com.foodfenzy.mail.MailService;
import com.foodfenzy.restaurants.RestaurantService;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {
  private final Db db;
  private final MailService mail;
  private final RestaurantService restaurants;

  public OrderService(Db d, MailService m, RestaurantService r) {
    db = d;
    mail = m;
    restaurants = r;
  }

  public static class CartConflict extends ResponseStatusException {
    public final long restaurantId;
    public final String restaurantName;

    public CartConflict(long id, String name) {
      super(
          HttpStatus.CONFLICT,
          "Your bag contains food from "
              + name
              + ". Start a new bag to order from another restaurant.");
      restaurantId = id;
      restaurantName = name;
    }
  }

  public Object cart(String email) {
    return db.rows(
        "select"
            + " p.id,p.name,p.price,p.image_url,p.stock,p.archived,c.quantity,p.restaurant_id,r.name"
            + " as restaurant_name,r.status as restaurant_status from cart_items c join products p"
            + " on p.id=c.product_id join restaurants r on r.id=p.restaurant_id where c.user_id=?"
            + " order by p.id",
        db.user(email));
  }

  @Transactional
  public void quantity(String email, long id, int quantity) {
    quantity(email, id, quantity, null);
  }

  @Transactional
  public void quantity(String email, long id, int quantity, Long replaceRestaurantId) {
    Db.require(quantity >= 0 && quantity <= 99, "Invalid quantity");
    long uid = db.user(email);
    db.one("select id from users where id=? for update", uid);
    requireNoPendingCart(uid);
    if (quantity == 0) {
      db.jdbc.update("delete from cart_items where user_id=? and product_id=?", uid, id);
      return;
    }
    var existing =
        db.rows("select quantity from cart_items where user_id=? and product_id=?", uid, id);
    // Reducing an existing selection never reserves stock or requires a kitchen to be open.
    if (!existing.isEmpty()
        && quantity < ((Number) existing.getFirst().get("quantity")).intValue()) {
      db.jdbc.update(
          "update cart_items set quantity=? where user_id=? and product_id=?", quantity, uid, id);
      return;
    }
    var p = db.one("select * from products where id=? and not archived", id);
    long rid = ((Number) p.get("restaurant_id")).longValue();
    restaurants.available(rid);
    Db.require(quantity <= ((Number) p.get("stock")).intValue(), "Not enough portions available");
    ensureCartRestaurant(uid, rid, replaceRestaurantId);
    db.jdbc.update(
        "insert into cart_items values(?,?,?) on conflict(user_id,product_id) do update set"
            + " quantity=excluded.quantity",
        uid,
        id,
        quantity);
  }

  private void ensureCartRestaurant(long uid, long rid, Long replacement) {
    var rows =
        db.rows(
            "select distinct p.restaurant_id,r.name from cart_items c join products p on"
                + " p.id=c.product_id join restaurants r on r.id=p.restaurant_id where c.user_id=?",
            uid);
    if (!rows.isEmpty()) {
      long current = ((Number) rows.getFirst().get("restaurant_id")).longValue();
      if (current != rid) {
        if (replacement == null || replacement != current)
          throw new CartConflict(current, rows.getFirst().get("name").toString());
        db.jdbc.update("delete from cart_items where user_id=?", uid);
      }
    }
  }

  @Transactional
  public Object checkout(String email, long address, UUID key) {
    long uid = db.user(email);
    db.one("select id from users where id=? for update", uid);
    var existing =
        db.rows(
            "select id,payment_method from orders where user_id=? and idempotency_key=?", uid, key);
    if (!existing.isEmpty()) {
      Db.require(
          "COD".equals(existing.getFirst().get("payment_method")),
          "Checkout key belongs to an online payment.");
      return detail(email, (UUID) existing.getFirst().get("id"), false);
    }
    requireNoPendingCart(uid);
    var quantities =
        db.rows(
            "select c.product_id,c.quantity,p.restaurant_id from cart_items c join products p on"
                + " p.id=c.product_id where user_id=? order by product_id",
            uid);
    Db.require(!quantities.isEmpty(), "Your cart is empty");
    long rid = ((Number) quantities.getFirst().get("restaurant_id")).longValue();
    Db.require(
        quantities.stream().allMatch(i -> ((Number) i.get("restaurant_id")).longValue() == rid),
        "A bag can contain food from only one restaurant.");
    var order = place(email, address, key, rid, quantities, false, null);
    db.jdbc.update("delete from cart_items where user_id=?", uid);
    return order;
  }

  // Caller holds its group row lock. Personal carts are never modified by a group checkout.
  @Transactional
  public Map<String, Object> checkoutGroup(
      String email, long address, UUID group, long rid, List<Map<String, Object>> quantities) {
    db.one("select id from users where id=? for update", db.user(email));
    // Group retries are handled using group_orders.order_id, not a client-supplied key.
    return place(email, address, UUID.randomUUID(), rid, quantities, false, group);
  }

  public void requireNoPendingCart(long uid) {
    Db.require(
        db.rows(
                "select id from orders where user_id=? and group_id is null and"
                    + " status='AWAITING_PAYMENT'",
                uid)
            .isEmpty(),
        "Your bag is reserved for an online payment. Complete or cancel it in My orders before"
            + " changing your bag.");
  }

  @Transactional
  public Map<String, Object> reserve(String email, long address, UUID key, UUID group) {
    long uid = db.user(email);
    Map<String, Object> g = null;
    if (group != null) {
      g = db.one("select * from group_orders where id=? and host_id=? for update", group, uid);
      if (g.get("order_id") != null) return detail(email, (UUID) g.get("order_id"), false);
      if (g.get("pending_order_id") != null)
        return detail(email, (UUID) g.get("pending_order_id"), false);
      Db.require("LOCKED".equals(g.get("status")), "Lock group choices before paying.");
      Db.require(
          java.time.Instant.now()
              .isBefore(java.time.Instant.parse(g.get("deadline").toString()).plusSeconds(86400)),
          "This group has expired.");
    }
    db.one("select id from users where id=? for update", uid);
    var existing =
        db.rows(
            "select id,payment_method,group_id from orders where user_id=? and idempotency_key=?",
            uid,
            key);
    if (!existing.isEmpty()) {
      Db.require(
          "ONLINE".equals(existing.getFirst().get("payment_method"))
              && Objects.equals(group, existing.getFirst().get("group_id")),
          "Checkout key belongs to a different checkout.");
      return detail(email, (UUID) existing.getFirst().get("id"), false);
    }
    if (group == null) {
      var pending =
          db.rows(
              "select id from orders where user_id=? and group_id is null and"
                  + " status='AWAITING_PAYMENT'",
              uid);
      if (!pending.isEmpty()) return detail(email, (UUID) pending.getFirst().get("id"), false);
    }
    var lines =
        group == null
            ? db.rows(
                "select c.product_id,c.quantity,p.restaurant_id from cart_items c join products p"
                    + " on p.id=c.product_id where c.user_id=? order by c.product_id",
                uid)
            : db.rows(
                "select i.product_id,sum(i.quantity)::integer as quantity,p.restaurant_id from"
                    + " group_items i join products p on p.id=i.product_id where i.group_id=? group"
                    + " by i.product_id,p.restaurant_id order by i.product_id",
                group);
    Db.require(!lines.isEmpty(), "Add dishes before paying.");
    long rid = ((Number) lines.getFirst().get("restaurant_id")).longValue();
    Db.require(
        lines.stream().allMatch(i -> ((Number) i.get("restaurant_id")).longValue() == rid),
        "One restaurant per checkout.");
    if (g != null)
      Db.require(((Number) g.get("restaurant_id")).longValue() == rid, "Invalid group restaurant.");
    var o = place(email, address, key, rid, lines, true, group);
    long amount = ((BigDecimal) o.get("total")).movePointRight(2).longValueExact();
    db.jdbc.update("insert into payments(order_id,amount) values(?,?)", o.get("id"), amount);
    if (group != null) {
      db.jdbc.update(
          "update group_orders set status='PAYMENT_PENDING',pending_order_id=? where id=?",
          o.get("id"),
          group);
      db.jdbc.update(
          "update group_items i set"
              + " snapshot_name=o.name,snapshot_price=o.unit_price,snapshot_image_url=p.image_url"
              + " from order_items o,products p where i.group_id=? and o.order_id=? and"
              + " o.product_id=i.product_id and p.id=i.product_id",
          group,
          o.get("id"));
    }
    return detail(email, (UUID) o.get("id"), false);
  }

  private Map<String, Object> place(
      String email,
      long address,
      UUID key,
      long rid,
      List<Map<String, Object>> quantities,
      boolean online,
      UUID group) {
    long uid = db.user(email);
    var addr = db.one("select * from addresses where id=? and user_id=?", address, uid);
    var restaurant = restaurants.available(rid);
    Db.require(!quantities.isEmpty(), "Add some dishes before ordering.");
    var items = new ArrayList<Map<String, Object>>();
    BigDecimal subtotal = BigDecimal.ZERO;
    // The caller supplies quantities sorted by product ID, giving a consistent lock order.
    for (var line : quantities) {
      long pid = ((Number) line.get("product_id")).longValue();
      int q = ((Number) line.get("quantity")).intValue();
      var p = db.one("select * from products where id=? and restaurant_id=? for update", pid, rid);
      Db.require(
          q > 0
              && q <= 99
              && !((Boolean) p.get("archived"))
              && ((Number) p.get("stock")).intValue() >= q,
          "An item is unavailable or has too few portions. Please update your bag.");
      p.put("quantity", q);
      items.add(p);
      subtotal = subtotal.add(((BigDecimal) p.get("price")).multiply(BigDecimal.valueOf(q)));
    }
    BigDecimal fee =
        subtotal.compareTo(new BigDecimal("499")) >= 0 ? BigDecimal.ZERO : new BigDecimal("39");
    UUID id = UUID.randomUUID();
    String snapshot =
        addr.get("line")
            + ", "
            + addr.get("city")
            + " "
            + addr.get("pincode")
            + " | "
            + addr.get("phone");
    db.jdbc.update(
        "insert into"
            + " orders(id,user_id,idempotency_key,address_snapshot,subtotal,delivery_fee,total,status,restaurant_id,restaurant_name,payment_method,group_id)"
            + " values(?,?,?,?,?,?,?,?,?,?,?,?)",
        id,
        uid,
        key,
        snapshot,
        subtotal,
        fee,
        subtotal.add(fee),
        online ? "AWAITING_PAYMENT" : "PLACED",
        rid,
        restaurant.get("name"),
        online ? "ONLINE" : "COD",
        group);
    for (var p : items) {
      db.jdbc.update(
          "insert into order_items(order_id,product_id,name,unit_price,quantity) values(?,?,?,?,?)",
          id,
          p.get("id"),
          p.get("name"),
          p.get("price"),
          p.get("quantity"));
      db.jdbc.update(
          "update products set stock=stock-? where id=?", p.get("quantity"), p.get("id"));
    }
    db.jdbc.update(
        "insert into order_history(order_id,status) values(?,?)",
        id,
        online ? "AWAITING_PAYMENT" : "PLACED");
    if (!online)
      mail.queue(
          email,
          "Order received · Food Fenzy",
          "Order "
              + id
              + " from "
              + restaurant.get("name")
              + " is placed. Total INR "
              + subtotal.add(fee)
              + ". Cash on delivery. View progress in your account.");
    return detail(email, id, false);
  }

  public Object list(String email, boolean admin) {
    return admin
        ? db.rows(
            "select o.*,u.name as customer from orders o join users u on u.id=o.user_id order by"
                + " created_at desc limit 200")
        : db.rows("select * from orders where user_id=? order by created_at desc", db.user(email));
  }

  public Map<String, Object> detail(String email, UUID id, boolean admin) {
    var o =
        admin
            ? db.one("select * from orders where id=?", id)
            : db.one("select * from orders where id=? and user_id=?", id, db.user(email));
    if ("ONLINE".equals(o.get("payment_method"))) {
      var payment =
          db.rows(
              "select p.state,p.expires_at,p.last_error,r.state as refund_status from payments p"
                  + " left join refunds r on r.order_id=p.order_id where p.order_id=?",
              id);
      if (!payment.isEmpty()) o.put("payment", payment.getFirst());
    }
    o.put("items", db.rows("select * from order_items where order_id=? order by id", id));
    o.put(
        "history",
        db.rows("select status,created_at from order_history where order_id=? order by id", id));
    return o;
  }

  public Object ownerDetail(String email, long rid, UUID id) {
    restaurants.owned(email, rid);
    db.one(
        "select id from orders where id=? and restaurant_id=? and (payment_method='COD' or"
            + " payment_status='PAID')",
        id,
        rid);
    return detail(email, id, true);
  }

  @Transactional
  public Object ownerTransition(String email, long rid, UUID id, String next) {
    ownerDetail(email, rid, id);
    return transition(email, id, next, true);
  }

  @Transactional
  public void ownerCollect(String email, long rid, UUID id) {
    ownerDetail(email, rid, id);
    collect(email, id);
  }

  @Transactional
  public Object transition(String email, UUID id, String next, boolean admin) {
    var relation =
        db.one(
            "select group_id from orders where id=?" + (admin ? "" : " and user_id=?"),
            admin ? new Object[] {id} : new Object[] {id, db.user(email)});
    if (relation.get("group_id") != null)
      db.one("select id from group_orders where id=? for update", relation.get("group_id"));
    var o =
        admin
            ? db.one("select * from orders where id=? for update", id)
            : db.one(
                "select * from orders where id=? and user_id=? for update", id, db.user(email));
    String current = o.get("status").toString();
    if (current.equals(next)) return detail(email, id, admin);
    var seq = List.of("PLACED", "CONFIRMED", "PREPARING", "OUT_FOR_DELIVERY", "DELIVERED");
    boolean cancel =
        next.equals("CANCELLED")
            && (current.equals("PLACED")
                || current.equals("CONFIRMED")
                || (!admin && current.equals("AWAITING_PAYMENT")));
    boolean forward =
        admin
            && seq.indexOf(current) >= 0
            && seq.indexOf(current) < 4
            && seq.get(seq.indexOf(current) + 1).equals(next);
    Db.require(cancel || forward, "This status transition is not allowed");
    if (cancel)
      for (var i :
          db.rows(
              "select product_id,quantity from order_items where order_id=? order by product_id",
              id))
        db.jdbc.update(
            "update products set stock=stock+? where id=?", i.get("quantity"), i.get("product_id"));
    if (cancel && "ONLINE".equals(o.get("payment_method"))) {
      db.jdbc.update(
          "update payments set state=case when state='CAPTURED' then state else 'CANCELLED'"
              + " end,next_attempt=now(),failures=0 where order_id=?",
          id);
      db.jdbc.update(
          "insert into refunds(order_id,gateway_payment_id) select order_id,gateway_payment_id from"
              + " payment_attempts where order_id=? and status='captured' on conflict(order_id) do"
              + " nothing",
          id);
      if (current.equals("AWAITING_PAYMENT") && o.get("group_id") != null) {
        db.jdbc.update(
            "update group_orders set status='LOCKED',pending_order_id=null where id=? and"
                + " pending_order_id=?",
            o.get("group_id"),
            id);
        db.jdbc.update(
            "update group_items set snapshot_name=null,snapshot_price=null,snapshot_image_url=null"
                + " where group_id=?",
            o.get("group_id"));
      }
    }
    db.jdbc.update("update orders set status=? where id=?", next, id);
    db.jdbc.update("insert into order_history(order_id,status) values(?,?)", id, next);
    db.audit(db.user(email), "ORDER_" + next, id);
    return detail(email, id, admin);
  }

  @Transactional
  public void collect(String email, UUID id) {
    var o = db.one("select status,payment_method from orders where id=? for update", id);
    Db.require(
        "COD".equals(o.get("payment_method")), "Online payments cannot be collected as cash.");
    Db.require(o.get("status").equals("DELIVERED"), "Record collection after delivery");
    db.jdbc.update("update orders set payment_status='PAID' where id=?", id);
    db.audit(db.user(email), "PAYMENT_COLLECTED", id);
  }

  @Transactional
  public Object reorder(String email, UUID id) {
    return reorder(email, id, null);
  }

  @Transactional
  public Object reorder(String email, UUID id, Long replaceRestaurantId) {
    long uid = db.user(email);
    db.one("select id from users where id=? for update", uid);
    requireNoPendingCart(uid);
    var order = detail(email, id, false);
    ensureCartRestaurant(
        uid, ((Number) order.get("restaurant_id")).longValue(), replaceRestaurantId);
    for (var i :
        db.rows(
            "select product_id,quantity from order_items where order_id=? order by product_id",
            id)) {
      long pid = ((Number) i.get("product_id")).longValue();
      var c = db.rows("select quantity from cart_items where user_id=? and product_id=?", uid, pid);
      int q =
          ((Number) i.get("quantity")).intValue()
              + (c.isEmpty() ? 0 : ((Number) c.getFirst().get("quantity")).intValue());
      quantity(email, pid, q);
    }
    return cart(email);
  }
}
