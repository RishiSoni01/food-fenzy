package com.foodfenzy.payments;

import java.util.List;
import java.util.UUID;

/** No credentials, card data or provider response bodies cross this boundary. */
public interface PaymentGateway {
  record GatewayOrder(String id, long amount, String currency, String status, String receipt) {}

  record Payment(String id, String orderId, long amount, String currency, String status) {}

  record Refund(String id, String paymentId, long amount, String status) {}

  GatewayOrder create(UUID receipt, long amount);

  List<GatewayOrder> find(UUID receipt);

  GatewayOrder order(String id);

  List<Payment> payments(String orderId);

  Payment payment(String id);

  Refund refund(String paymentId, long amount, UUID key);

  Refund refundStatus(String id);

  List<Refund> refunds(String paymentId);
}
