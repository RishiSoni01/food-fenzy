import { useEffect, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api, money, type Order } from "./api";
import { sessionGeneration } from "./session";

type Options = {
  key: string;
  order_id: string;
  amount: number;
  currency: string;
  name: string;
  description: string;
  handler: (response: {
    razorpay_payment_id: string;
    razorpay_signature: string;
  }) => void;
  modal: { ondismiss: () => void };
  theme: { color: string };
};
type Checkout = {
  open: () => void;
  close: () => void;
  on: (event: string, callback: () => void) => void;
};
declare global {
  interface Window {
    Razorpay?: new (options: Options) => Checkout;
  }
}
let script: Promise<void> | undefined;
export function loadCheckout() {
  if (window.Razorpay) return Promise.resolve();
  if (script) return script;
  script = new Promise<void>((resolve, reject) => {
    const tag = document.createElement("script");
    tag.src = "https://checkout.razorpay.com/v1/checkout.js";
    tag.async = true;
    const timer = window.setTimeout(fail, 15000);
    function fail() {
      window.clearTimeout(timer);
      tag.remove();
      script = undefined;
      reject(
        new Error(
          "Payment checkout could not load. Check your connection and retry, or cancel this reservation.",
        ),
      );
    }
    tag.onerror = fail;
    tag.onload = () => {
      if (!window.Razorpay) {
        fail();
        return;
      }
      window.clearTimeout(timer);
      resolve();
    };
    document.head.appendChild(tag);
  });
  return script;
}
export function PaymentChoice({
  value,
  onChange,
  disabled = false,
}: {
  value: string;
  onChange: (v: string) => void;
  disabled?: boolean;
}) {
  const q = useQuery({
    queryKey: ["payment-config"],
    queryFn: () => api<{ enabled: boolean; mode: string }>("/payments/config"),
  });
  return (
    <fieldset className="payment-choice" disabled={disabled}>
      <legend>Payment method</legend>
      <label className="check-label">
        <input
          type="radio"
          name="payment-method"
          checked={value === "COD"}
          onChange={() => onChange("COD")}
        />{" "}
        Cash on Delivery
      </label>
      <label className="check-label">
        <input
          type="radio"
          name="payment-method"
          checked={value === "ONLINE"}
          disabled={!q.data?.enabled}
          onChange={() => onChange("ONLINE")}
        />{" "}
        Pay Online · Razorpay test mode
      </label>
      <small>
        {q.data?.enabled
          ? "Simulated payments only. Choose an available method in Razorpay; no real money is charged."
          : "Online payments are currently unavailable. Cash on Delivery is available."}
      </small>
    </fieldset>
  );
}
export function PaymentPanel({ order }: { order: Order }) {
  const client = useQueryClient();
  const [busy, setBusy] = useState(false),
    [message, setMessage] = useState("");
  const active = useRef<Checkout | null>(null);
  const mounted = useRef(true);
  const generation = sessionGeneration();
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      active.current?.close();
    };
  }, []);
  const current = () => mounted.current && generation === sessionGeneration();
  async function refresh() {
    if (current()) await client.invalidateQueries();
  }
  async function pay() {
    if (busy) return;
    setBusy(true);
    setMessage("");
    try {
      await loadCheckout();
      if (!current()) return;
      const config = await api<{
        keyId: string;
        gatewayOrderId: string;
        amount: number;
        currency: string;
      }>(`/payments/${order.id}/checkout`, "POST");
      if (!current()) return;
      const checkout = new window.Razorpay!({
        key: config.keyId,
        order_id: config.gatewayOrderId,
        amount: config.amount,
        currency: config.currency,
        name: "Food Fenzy",
        description: "TEST PAYMENT · No real money",
        theme: { color: "#c74b24" },
        handler: async (response) => {
          if (!current()) return;
          try {
            setMessage("Confirming your payment securely…");
            const result = await api<Order>(
              `/payments/${order.id}/verify`,
              "POST",
              {
                paymentId: response.razorpay_payment_id,
                signature: response.razorpay_signature,
              },
            );
            if (current())
              setMessage(
                result.payment_status === "PAID"
                  ? "Payment verified. Order status is shown below."
                  : "Payment is being confirmed. Check status shortly; do not pay again while confirmation is pending.",
              );
          } catch (e) {
            if (current())
              setMessage(
                e instanceof Error
                  ? e.message
                  : "Payment verification is pending. Check status shortly.",
              );
          } finally {
            if (current()) {
              setBusy(false);
              await refresh();
            }
          }
        },
        modal: {
          ondismiss: () => {
            if (current()) {
              setBusy(false);
              setMessage(
                "Checkout closed. Your reservation remains until its expiry. Check status before retrying, or cancel it to release your bag.",
              );
              void refresh();
            }
          },
        },
      });
      checkout.on("payment.failed", () => {
        if (current())
          setMessage(
            "The payment attempt failed. You can retry in checkout or close it and check status.",
          );
      });
      active.current = checkout;
      checkout.open();
    } catch (e) {
      if (current()) {
        setMessage(
          e instanceof Error ? e.message : "Could not open payment checkout.",
        );
        setBusy(false);
      }
    }
  }
  async function check() {
    setBusy(true);
    setMessage("");
    try {
      await api(`/payments/${order.id}/reconcile`, "POST");
      if (current())
        setMessage(
          "Status checked. Pending confirmations and refunds may take a little longer.",
        );
      await refresh();
    } catch (e) {
      if (current())
        setMessage(e instanceof Error ? e.message : "Unable to check status.");
    } finally {
      if (current()) setBusy(false);
    }
  }
  if (order.payment_method !== "ONLINE") return null;
  const awaiting = order.status === "AWAITING_PAYMENT";
  return (
    <div className="payment-panel">
      <span className="eyebrow">RAZORPAY · TEST MODE</span>
      <h2>
        {order.payment_status === "PAID"
          ? "Payment received"
          : awaiting
            ? "Complete your payment"
            : "Payment reservation closed"}
      </h2>
      <p>{money(order.total)} · Simulated payment. No real money is charged.</p>
      <p>
        Payment:{" "}
        <strong>
          {order.payment?.state.replaceAll("_", " ") ?? "Pending"}
        </strong>
      </p>
      {order.payment?.refund_status && (
        <p>
          Refund: <strong>{order.payment.refund_status}</strong>
          {order.payment.refund_status !== "COMPLETED" &&
            " · This is not yet a completed refund."}
        </p>
      )}
      {awaiting && (
        <p>
          Portions reserved until{" "}
          {new Date(order.payment!.expires_at).toLocaleTimeString()}. The
          kitchen starts only after payment is confirmed. Cancel below to
          release your reservation.
        </p>
      )}
      {order.payment?.last_error === "NEEDS_REVIEW" && (
        <p role="alert">
          We could not confirm the provider status after several attempts. Check
          status again later. Do not make another payment if money appears
          deducted; keep this order ID for support.
        </p>
      )}
      <div className="actions">
        {awaiting && (
          <button className="button" disabled={busy} onClick={() => void pay()}>
            {busy ? "Please wait…" : "Pay securely · test mode"}
          </button>
        )}
        <button
          className="secondary"
          disabled={busy}
          onClick={() => void check()}
        >
          Check payment status
        </button>
      </div>
      {message && (
        <p role="status" aria-live="polite">
          {message}
        </p>
      )}
    </div>
  );
}
