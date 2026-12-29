package com.foodfenzy.payments;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class RazorpayGateway implements PaymentGateway {
  private final PaymentSettings settings;
  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  private final JsonMapper json = new JsonMapper();

  public RazorpayGateway(PaymentSettings settings) {
    this.settings = settings;
  }

  private JsonNode call(String method, String path, Map<String, Object> body, UUID key) {
    try {
      var auth =
          Base64.getEncoder()
              .encodeToString(
                  (settings.keyId() + ":" + settings.keySecret()).getBytes(StandardCharsets.UTF_8));
      var request =
          HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1/" + path))
              .timeout(Duration.ofSeconds(12))
              .header("Authorization", "Basic " + auth)
              .header("Content-Type", "application/json");
      if (key != null) request.header("X-Refund-Idempotency", key.toString());
      request.method(
          method,
          body == null
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
      var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() < 200 || response.statusCode() >= 300)
        throw new IllegalStateException("Payment provider request unsuccessful");
      return json.readTree(response.body());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Payment provider request interrupted");
    } catch (Exception e) {
      throw new IllegalStateException("Payment provider unavailable; status will be reconciled");
    }
  }

  private String id(String id) {
    if (id == null || !id.matches("[A-Za-z0-9_]{1,100}"))
      throw new IllegalArgumentException("Invalid provider identifier");
    return id;
  }

  private GatewayOrder asOrder(JsonNode n) {
    return new GatewayOrder(
        n.path("id").asText(),
        n.path("amount").asLong(),
        n.path("currency").asText(),
        n.path("status").asText(),
        n.path("receipt").asText());
  }

  private Payment asPayment(JsonNode n) {
    return new Payment(
        n.path("id").asText(),
        n.path("order_id").asText(),
        n.path("amount").asLong(),
        n.path("currency").asText(),
        n.path("status").asText());
  }

  private Refund asRefund(JsonNode n) {
    return new Refund(
        n.path("id").asText(),
        n.path("payment_id").asText(),
        n.path("amount").asLong(),
        n.path("status").asText());
  }

  public GatewayOrder create(UUID receipt, long amount) {
    return asOrder(
        call(
            "POST",
            "orders",
            Map.of(
                "amount",
                amount,
                "currency",
                "INR",
                "receipt",
                receipt.toString(),
                "partial_payment",
                false),
            null));
  }

  public List<GatewayOrder> find(UUID receipt) {
    var out = new ArrayList<GatewayOrder>();
    call("GET", "orders?receipt=" + receipt + "&count=100", null, null)
        .path("items")
        .forEach(n -> out.add(asOrder(n)));
    return out;
  }

  public GatewayOrder order(String orderId) {
    return asOrder(call("GET", "orders/" + id(orderId), null, null));
  }

  public Payment payment(String paymentId) {
    return asPayment(call("GET", "payments/" + id(paymentId), null, null));
  }

  public List<Payment> payments(String orderId) {
    var out = new ArrayList<Payment>();
    // Orders bind all attempts; a successful capture makes the gateway order unpayable again.
    call("GET", "orders/" + id(orderId) + "/payments", null, null)
        .path("items")
        .forEach(n -> out.add(asPayment(n)));
    return out;
  }

  public Refund refund(String paymentId, long amount, UUID key) {
    return asRefund(
        call(
            "POST",
            "payments/" + id(paymentId) + "/refund",
            Map.of("amount", amount, "speed", "normal"),
            key));
  }

  public Refund refundStatus(String refundId) {
    return asRefund(call("GET", "refunds/" + id(refundId), null, null));
  }

  public List<Refund> refunds(String paymentId) {
    var out = new ArrayList<Refund>();
    call("GET", "payments/" + id(paymentId) + "/refunds?count=100", null, null)
        .path("items")
        .forEach(n -> out.add(asRefund(n)));
    return out;
  }
}
