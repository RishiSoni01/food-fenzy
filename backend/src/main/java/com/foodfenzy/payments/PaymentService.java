package com.foodfenzy.payments;

import com.foodfenzy.config.Db;
import com.foodfenzy.mail.MailService;
import com.foodfenzy.orders.OrderService;
import com.foodfenzy.restaurants.RestaurantService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** All provider calls occur outside transactions. Database leases survive process restarts. */
@Service
public class PaymentService {
  private final Db db;
  private final OrderService orders;
  private final RestaurantService restaurants;
  private final MailService mail;
  private final PaymentGateway gateway;
  private final PaymentSettings settings;
  private final TransactionTemplate tx;

  public PaymentService(
      Db db,
      OrderService orders,
      RestaurantService restaurants,
      MailService mail,
      PaymentGateway gateway,
      PaymentSettings settings,
      PlatformTransactionManager manager) {
    this.db = db;
    this.orders = orders;
    this.restaurants = restaurants;
    this.mail = mail;
    this.gateway = gateway;
    this.settings = settings;
    this.tx = new TransactionTemplate(manager);
  }

  public Object configuration() {
    return Map.of("enabled", settings.available(), "mode", "TEST");
  }

  private void enabled() {
    if (!settings.available())
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Online payments are unavailable. Choose cash on delivery.");
  }

  public Object start(String email, long address, UUID key, UUID group) {
    enabled();
    var order = orders.reserve(email, address, key, group);
    UUID id = (UUID) order.get("id");
    process(id);
    return orders.detail(email, id, false);
  }

  public Object checkout(String email, UUID id) {
    enabled();
    var o = orders.detail(email, id, false);
    Db.require(
        "AWAITING_PAYMENT".equals(o.get("status")), "This order is no longer awaiting payment.");
    var p = db.one("select * from payments where order_id=?", id);
    Db.require(
        Instant.parse(p.get("expires_at").toString()).isAfter(Instant.now()),
        "The payment reservation expired. Start a new checkout.");
    Db.require(
        p.get("gateway_order_id") != null,
        "Payment setup is being confirmed. Check status shortly; do not create another payment.");
    return Map.of(
        "keyId",
        settings.keyId(),
        "gatewayOrderId",
        p.get("gateway_order_id"),
        "amount",
        p.get("amount"),
        "currency",
        "INR",
        "mode",
        "TEST");
  }

  public Object verify(String email, UUID id, String paymentId, String signature) {
    enabled();
    orders.detail(email, id, false);
    var p = db.one("select * from payments where order_id=?", id);
    Db.require(p.get("gateway_order_id") != null, "Payment setup is incomplete.");
    verifySignature(
        (p.get("gateway_order_id") + "|" + paymentId).getBytes(StandardCharsets.UTF_8),
        signature,
        settings.keySecret());
    // Verification is safe even when a callback arrives after cancellation or expiry.
    PaymentGateway.Payment payment;
    PaymentGateway.GatewayOrder order;
    try {
      payment = gateway.payment(paymentId);
      order = gateway.order(p.get("gateway_order_id").toString());
    } catch (RuntimeException unavailable) {
      db.jdbc.update(
          "update payments set next_attempt=now(),last_error='RETRYING' where order_id=?", id);
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Payment confirmation is pending. Check status shortly; do not pay again while"
              + " confirmation is pending.");
    }
    accept(id, order, payment);
    db.jdbc.update("update payments set next_attempt=now(),failures=0 where order_id=?", id);
    return orders.detail(email, id, false);
  }

  public Object reconcile(String email, UUID id) {
    enabled();
    orders.detail(email, id, false);
    // The lease and a server-side cooldown bound customer retries. Never trust a browser status.
    db.jdbc.update(
        "update payments set next_attempt=now(),failures=0,last_manual_check=now() where order_id=?"
            + " and (last_manual_check is null or last_manual_check<now()-interval '30 seconds')",
        id);
    process(id);
    return orders.detail(email, id, false);
  }

  public static void verifySignature(byte[] body, String signature, String secret) {
    try {
      if (signature == null || !signature.matches("[a-fA-F0-9]{64}") || secret.isBlank())
        throw new IllegalArgumentException();
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      if (!MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature)))
        throw new IllegalArgumentException();
    } catch (Exception e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment signature.");
    }
  }

  public void webhook(byte[] body, String signature, String eventId) {
    enabled();
    Db.require(body.length <= 131072, "Webhook payload too large.");
    verifySignature(body, signature, settings.webhookSecret());
    try {
      String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
      String eid = eventId == null ? hash : eventId;
      Db.require(eid.matches("[a-zA-Z0-9_-]{1,150}"), "Invalid webhook event identifier.");
      var payload = new JsonMapper().readTree(body).path("payload");
      String go = payload.path("payment").path("entity").path("order_id").asText("");
      if (go.isBlank()) go = payload.path("order").path("entity").path("id").asText("");
      String gp = payload.path("payment").path("entity").path("id").asText("");
      if (gp.isBlank()) gp = payload.path("refund").path("entity").path("payment_id").asText("");
      String orderId = go, paymentId = gp;
      tx.executeWithoutResult(
          s -> {
            int inserted =
                db.jdbc.update(
                    "insert into"
                        + " payment_webhooks(event_id,body_hash,gateway_order_id,gateway_payment_id)"
                        + " values(?,?,?,?) on conflict(event_id) do nothing",
                    eid,
                    hash,
                    orderId,
                    paymentId);
            Db.require(
                hash.equals(
                    db.one("select body_hash from payment_webhooks where event_id=?", eid)
                        .get("body_hash")),
                "Webhook identifier mismatch.");
            if (inserted == 1)
              db.jdbc.update(
                  "update payments set next_attempt=now(),failures=0 where gateway_order_id=? or"
                      + " order_id in (select order_id from payment_attempts where"
                      + " gateway_payment_id=?)",
                  orderId,
                  paymentId);
          });
    } catch (ResponseStatusException e) {
      throw e;
    } catch (Exception e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid webhook payload.");
    }
  }

  public void expireReservations() {
    for (var row :
        db.rows(
            "select o.id,u.email from orders o join payments p on p.order_id=o.id join users u on"
                + " u.id=o.user_id where o.status='AWAITING_PAYMENT' and p.expires_at<=now() order"
                + " by p.expires_at limit 100")) {
      UUID id = (UUID) row.get("id");
      tx.executeWithoutResult(
          s -> {
            var o = lock(id);
            if ("AWAITING_PAYMENT".equals(o.get("status"))) {
              orders.transition(row.get("email").toString(), id, "CANCELLED", false);
              db.jdbc.update("update payments set state='EXPIRED' where order_id=?", id);
            }
          });
    }
  }

  private Map<String, Object> lock(UUID id) {
    var ref = db.one("select group_id,user_id from orders where id=?", id);
    if (ref.get("group_id") != null)
      db.one("select id from group_orders where id=? for update", ref.get("group_id"));
    db.one("select id from users where id=? for update", ref.get("user_id"));
    return db.one("select * from orders where id=? for update", id);
  }

  public void work() {
    expireReservations();
    if (!settings.available()) return;
    for (var p :
        db.rows(
            "select order_id from payments where next_attempt<=now() and failures<8 and"
                + " (lease_until is null or lease_until<now()) order by next_attempt limit 10"))
      process((UUID) p.get("order_id"));
  }

  public void process(UUID id) {
    if (!settings.available()) return;
    var claimed =
        db.rows(
            "update payments set lease_until=now()+interval '2 minutes' where order_id=? and"
                + " next_attempt<=now() and failures<8 and (lease_until is null or"
                + " lease_until<now()) returning *",
            id);
    if (claimed.isEmpty()) return;
    var p = claimed.getFirst();
    try {
      PaymentGateway.GatewayOrder remote;
      if (p.get("gateway_order_id") == null) {
        if (Boolean.TRUE.equals(p.get("creation_started"))) {
          var found =
              gateway.find(id).stream().filter(o -> id.toString().equals(o.receipt())).toList();
          if (found.size() != 1)
            throw new IllegalStateException("Creation outcome requires reconciliation");
          remote = found.getFirst();
        } else {
          var order = db.one("select status from orders where id=?", id);
          if (!"AWAITING_PAYMENT".equals(order.get("status"))) {
            db.jdbc.update(
                "update payments set next_attempt=now()+interval '100 years',lease_until=null where"
                    + " order_id=?",
                id);
            return;
          }
          // Persist uncertainty BEFORE the side effect. Never blindly repeat create after a crash.
          db.jdbc.update(
              "update payments set creation_started=true,state='CREATING' where order_id=?", id);
          remote = gateway.create(id, ((Number) p.get("amount")).longValue());
        }
        matchOrder(p, id, remote);
        db.jdbc.update(
            "update payments set gateway_order_id=?,state=case when state in ('NEW','CREATING')"
                + " then 'READY' else state end where order_id=?",
            remote.id(),
            id);
      } else remote = gateway.order(p.get("gateway_order_id").toString());
      matchOrder(p, id, remote);
      for (var payment : gateway.payments(remote.id())) {
        accept(id, remote, payment);
        if ("refunded".equals(payment.status())) recoverProviderRefund(id, payment);
      }
      handleRefund(id);
      tx.executeWithoutResult(
          s -> {
            db.jdbc.update(
                "update payments set"
                    + " failures=0,last_error=null,lease_until=null,next_attempt=now()+interval '30"
                    + " seconds' where order_id=?",
                id);
            // Finished captures/refunds need no polling; a later signed event can wake
            // reconciliation.
            db.jdbc.update(
                "update payments p set next_attempt=now()+interval '100 years' where p.order_id=?"
                    + " and p.state='CAPTURED' and (not exists(select 1 from refunds r where"
                    + " r.order_id=p.order_id) or exists(select 1 from refunds r where"
                    + " r.order_id=p.order_id and r.state='COMPLETED'))",
                id);
            // Expired/cancelled gateway orders may capture late. Keep low-frequency reconciliation.
            db.jdbc.update(
                "update payments set next_attempt=now()+interval '1 hour' where order_id=? and"
                    + " state in ('EXPIRED','CANCELLED')",
                id);
            db.jdbc.update(
                "update payment_webhooks set processed_at=now() where processed_at is null and"
                    + " (gateway_order_id=? or gateway_payment_id in(select gateway_payment_id from"
                    + " payment_attempts where order_id=?))",
                remote.id(),
                id);
          });
    } catch (Exception e) {
      db.jdbc.update(
          "update payments set failures=failures+1,lease_until=null,last_error=case when"
              + " failures>=7 then 'NEEDS_REVIEW' else 'RETRYING' end,next_attempt=now()+interval"
              + " '30 seconds'*power(2,least(failures,7)) where order_id=?",
          id);
      // Deliberately omit raw provider bodies, credentials and personal data from logs.
    }
  }

  private void matchOrder(Map<String, Object> p, UUID id, PaymentGateway.GatewayOrder o) {
    Db.require(
        o.id() != null
            && o.id().matches("order_[A-Za-z0-9]+")
            && id.toString().equals(o.receipt())
            && o.amount() == ((Number) p.get("amount")).longValue()
            && "INR".equals(o.currency()),
        "Gateway order does not match this checkout.");
    if (p.get("gateway_order_id") != null)
      Db.require(p.get("gateway_order_id").equals(o.id()), "Gateway order mismatch.");
  }

  private void accept(UUID id, PaymentGateway.GatewayOrder remote, PaymentGateway.Payment payment) {
    tx.executeWithoutResult(
        s -> {
          var o = lock(id);
          var p = db.one("select * from payments where order_id=? for update", id);
          matchOrder(p, id, remote);
          Db.require(
              payment.orderId().equals(remote.id())
                  && payment.amount() == ((Number) p.get("amount")).longValue()
                  && "INR".equals(payment.currency()),
              "Payment does not match this checkout.");
          Db.require(payment.id().matches("pay_[A-Za-z0-9]+"), "Invalid payment identifier.");
          var previous =
              db.rows(
                  "select order_id from payment_attempts where gateway_payment_id=?", payment.id());
          Db.require(
              previous.isEmpty() || id.equals(previous.getFirst().get("order_id")),
              "Payment already belongs to another checkout.");
          db.jdbc.update(
              "insert into payment_attempts(gateway_payment_id,order_id,status,amount,currency)"
                  + " values(?,?,?,?,?) on conflict(gateway_payment_id) do update set status=case"
                  + " when payment_attempts.status in ('captured','refunded') then"
                  + " payment_attempts.status else excluded.status end,updated_at=now()",
              payment.id(),
              id,
              payment.status(),
              payment.amount(),
              payment.currency());
          if (!"captured".equals(payment.status()) && !"refunded".equals(payment.status())) {
            db.jdbc.update(
                "update payments set state=? where order_id=? and state in"
                    + " ('READY','PENDING','FAILED')",
                "failed".equals(payment.status()) ? "FAILED" : "PENDING",
                id);
            return;
          }
          Db.require("paid".equals(remote.status()), "Gateway has not confirmed the order paid.");
          if ("PAID".equals(o.get("payment_status"))) return;
          String email =
              db.one("select email from users where id=?", o.get("user_id"))
                  .get("email")
                  .toString();
          boolean fulfill =
              "AWAITING_PAYMENT".equals(o.get("status"))
                  && Instant.parse(p.get("expires_at").toString()).isAfter(Instant.now())
                  && !"refunded".equals(payment.status());
          if (fulfill) {
            try {
              restaurants.available(((Number) o.get("restaurant_id")).longValue());
            } catch (ResponseStatusException unavailable) {
              fulfill = false;
            }
          }
          if (!fulfill && "AWAITING_PAYMENT".equals(o.get("status")))
            orders.transition(email, id, "CANCELLED", false);
          db.jdbc.update("update orders set payment_status='PAID' where id=?", id);
          db.jdbc.update("update payments set state='CAPTURED' where order_id=?", id);
          if (fulfill) {
            db.jdbc.update("update orders set status='PLACED' where id=?", id);
            db.jdbc.update("insert into order_history(order_id,status) values(?,'PLACED')", id);
            if (o.get("group_id") == null)
              db.jdbc.update("delete from cart_items where user_id=?", o.get("user_id"));
            else
              db.jdbc.update(
                  "update group_orders set"
                      + " status='ORDERED',order_id=?,pending_order_id=null,invite_hash=null where"
                      + " id=? and pending_order_id=?",
                  id,
                  o.get("group_id"),
                  id);
            mail.queue(
                email,
                "Payment confirmed · Food Fenzy",
                "Test payment confirmed for order "
                    + id
                    + ". Your order has been placed. No real money was charged.");
          } else {
            db.jdbc.update(
                "insert into refunds(order_id,gateway_payment_id) values(?,?) on conflict(order_id)"
                    + " do nothing",
                id,
                payment.id());
          }
          db.audit(((Number) o.get("user_id")).longValue(), "ONLINE_PAYMENT_CAPTURED", id);
        });
  }

  private void recoverProviderRefund(UUID id, PaymentGateway.Payment payment) {
    // A provider may already have completed a full refund before our callback was received.
    // Bind that existing refund rather than submitting another refund request.
    var full =
        gateway.refunds(payment.id()).stream()
            .filter(
                r ->
                    r.paymentId().equals(payment.id())
                        && r.amount() == payment.amount()
                        && r.id().matches("rfnd_[A-Za-z0-9]+"))
            .toList();
    Db.require(full.size() == 1, "Provider refund needs reconciliation.");
    var refund = full.getFirst();
    tx.executeWithoutResult(
        s -> {
          var order = lock(id);
          if (List.of("PLACED", "CONFIRMED").contains(order.get("status"))) {
            var email =
                db.one("select email from users where id=?", order.get("user_id"))
                    .get("email")
                    .toString();
            orders.transition(email, id, "CANCELLED", false);
          }
          db.jdbc.update(
              "insert into refunds(order_id,gateway_payment_id,gateway_refund_id) values(?,?,?) on"
                  + " conflict(order_id) do update set"
                  + " gateway_refund_id=coalesce(refunds.gateway_refund_id,excluded.gateway_refund_id)",
              id,
              payment.id(),
              refund.id());
        });
  }

  private void handleRefund(UUID id) {
    var rows =
        db.rows(
            "select r.*,p.amount from refunds r join payments p on p.order_id=r.order_id where"
                + " r.order_id=? and r.state!='COMPLETED'",
            id);
    if (rows.isEmpty()) return;
    var r = rows.getFirst();
    long amount = ((Number) r.get("amount")).longValue();
    PaymentGateway.Refund result;
    if (r.get("gateway_refund_id") == null) {
      db.jdbc.update("update refunds set state='PROCESSING',updated_at=now() where order_id=?", id);
      result =
          gateway.refund(
              r.get("gateway_payment_id").toString(), amount, (UUID) r.get("idempotency_key"));
    } else result = gateway.refundStatus(r.get("gateway_refund_id").toString());
    Db.require(
        result.amount() == amount
            && r.get("gateway_payment_id").equals(result.paymentId())
            && result.id().matches("rfnd_[A-Za-z0-9]+"),
        "Refund does not match payment.");
    String state =
        switch (result.status()) {
          case "processed" -> "COMPLETED";
          case "failed" -> "FAILED";
          default -> "PROCESSING";
        };
    db.jdbc.update(
        "update refunds set gateway_refund_id=?,state=?,updated_at=now() where order_id=? and"
            + " state!='COMPLETED'",
        result.id(),
        state,
        id);
    if ("FAILED".equals(state))
      throw new IllegalStateException("Provider refund failed; reconciliation required");
  }
}
