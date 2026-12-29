# Online payments (test mode)

Food Fenzy supports COD and Razorpay Standard Checkout for one platform test account. The group host pays the full group total. There is no split bill, commission, restaurant payout or settlement-routing implementation. Only `rzp_test_` credentials are accepted when payments are enabled; live keys fail startup. Test checkout simulates a payment and does not move real money.

Without configuration, online checkout is visibly unavailable and COD works normally. Automated tests use a provider double; the actual app has no mock-success switch or fake-payment endpoint.

## Configure your test account

1. Sign in to the [Razorpay Dashboard](https://dashboard.razorpay.com/) and select **Test Mode**. Under **Account & Settings → Website and app settings → API Keys**, generate a test key pair. Save the secret privately; it is not displayed again. Follow the [official API-key instructions](https://github.com/razorpay/markdown-docs/blob/master/payments/dashboard/account-settings/api-keys.md) if the dashboard layout changes.
2. In a terminal, run:

   ```sh
   cd /home/rishis/Documents/FoodFenzy
   python3 scripts/configure-payments.py
   ```

   Enter the test key ID and secret locally. Secret entry is hidden. The script preserves your database configuration, creates a separate webhook secret if absent, and saves `.env` with owner-only permissions. Do not paste these values in chat, commit `.env`, or put the key secret into React/Vite variables.
3. In the Razorpay test dashboard, configure automatic capture for payments using the payment-capture settings. The app fulfills only server-confirmed captured payments; authorization alone is insufficient. See [Razorpay’s checkout practices](https://github.com/razorpay/markdown-docs/blob/master/payments/payment-gateway/web-integration/standard/best-practices.md).
4. Configure the webhook below, then restart the backend:

   ```sh
   docker compose up -d --force-recreate backend
   curl -fsS http://localhost:8088/api/v1/payments/config
   ```

   The configuration response should contain `"enabled":true,"mode":"TEST"` (field order can differ). Refresh your browser. Changing `.env` requires recreating the container; `docker compose restart` alone does not load new environment values. An enabled response checks that configuration is present, not that the provider has authenticated those credentials.

The settings are:

```dotenv
PAYMENTS_ENABLED=true
RAZORPAY_KEY_ID=rzp_test_YOUR_KEY_ID
RAZORPAY_KEY_SECRET=YOUR_PRIVATE_TEST_SECRET
RAZORPAY_WEBHOOK_SECRET=YOUR_SEPARATE_RANDOM_SECRET
```

## Prepared Cloudflare webhook tunnel

The local webhook connection is now prepared with the official cloudflared 2026.11.2 binary (release checksum verified), stored under ignored `.tooling/`. It exposes only the Python relay on 127.0.0.1:8099; all other application routes are rejected. No Cloudflare account is required for this temporary development tunnel. See [Cloudflare Quick Tunnels](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/).

Use these commands from the project directory:

```sh
python3 scripts/webhook-tunnel.py status
python3 scripts/webhook-tunnel.py stop
python3 scripts/webhook-tunnel.py start
```

`status` prints the current webhook URL while running. `start` reuses a running tunnel; a newly started tunnel gets a new hostname, which must be updated in Razorpay. The computer, Docker backend, relay and tunnel must stay running. State and logs are in ignored `.tooling/payment-webhook-*`; neither API secrets nor raw webhook bodies are included there.

The user has now registered the current tunnel URL in Razorpay Test Mode; the dashboard shows Enabled with all six payment/refund events listed below. For a new tunnel hostname, update that existing subscription and retain the matching `RAZORPAY_WEBHOOK_SECRET` from `.env`. Actual payment webhook delivery was verified on 30 November 2026 with a hosted Test Mode netbanking payment. Refund verification is blocked: both the refund API and Razorpay dashboard reject the synthetic full refund with `invalid request sent`; see VERIFICATION.md. The ngrok method below is an alternative; do not run both relays on port 8099.

## Receive test webhooks on localhost

No tunnel is started automatically. These commands deliberately expose only a webhook relay when you choose to run them; the website, database and Mailpit stay local.

1. Keep Food Fenzy running. Start the local relay in one terminal:

   ```sh
   cd /home/rishis/Documents/FoodFenzy
   python3 scripts/payment-webhook-relay.py
   ```

   It listens on `127.0.0.1:8099` and forwards only POST requests to `/api/v1/payments/webhook`. The backend still verifies each signature. GET and unrelated paths are rejected.
2. Install and authenticate ngrok following its [official setup guide](https://ngrok.com/docs/start). Run `ngrok config add-authtoken YOUR_NGROK_TOKEN` locally. Treat the token as private. Start the public relay in another terminal:

   ```sh
   ngrok http 8099
   ```

3. Copy the displayed HTTPS URL. In **Razorpay Test Mode → Account & Settings → Webhooks**, add:

   ```text
   https://YOUR-TUNNEL-HOST/api/v1/payments/webhook
   ```

   Open `.env` locally and copy only the value of `RAZORPAY_WEBHOOK_SECRET` into the webhook Secret field. This secret is distinct from the API key secret. Register `payment.captured`, `payment.failed`, `order.paid`, `refund.created`, `refund.processed` and `refund.failed`. Use your own alert email if requested. Follow the [official webhook setup](https://github.com/razorpay/markdown-docs/blob/master/payments/dashboard/account-settings/webhooks.md) and [refund event list](https://github.com/razorpay/markdown-docs/blob/master/webhooks/refunds.md).
4. Keep the relay and ngrok running during acceptance testing. If the tunnel hostname changes, update the dashboard webhook URL. Stop both terminals with Ctrl+C afterward. Do not expose ports 8080, 15433 or 8025 as tunnels.

The relay and tunnel are development tools. Production needs an HTTPS webhook endpoint on the deployed application, operational monitoring and a reviewed deployment configuration.

## Customer acceptance walkthrough

1. Sign in as a customer. Choose an approved/open restaurant, add dishes and select a delivery address.
2. Select **Pay Online · Razorpay test mode**, then **Continue to payment**. The order page shows a 15-minute reservation. The personal bag remains intact and is locked against changes while this reservation is pending.
3. Select **Pay securely · test mode**. Razorpay provides the available payment-method UI. Use only the [official test payment details](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/test-integration/), never a real card or UPI transfer. A currently documented domestic test Visa is `4111 1111 1111 1111`; follow the provider’s current instructions for expiry, CVV and authentication. UPI availability and test simulation depend on the provider account and current checkout support.
4. Verify that the app shows paid only after backend confirmation. The restaurant owner should then see the order; another owner cannot access it. Refresh the page to confirm persistence.
5. Cancel while the order is PLACED or CONFIRMED. Expect a refund to move through REQUESTED/PROCESSING to COMPLETED only after the provider confirms it. Verify the refund in the Razorpay test dashboard. A failed refund must remain FAILED, not be shown as completed.
6. Repeat with the provider’s failure option and with checkout dismissal. A dismissal leaves the reservation pending; retry/check status or cancel explicitly. No paid order should be fabricated. Failed attempts may be retried against the same gateway order until reservation expiry.
7. For a group, have members add dishes, lock choices, and pay as host. Members must not see payment controls or private payment details. A cancelled/expired reservation returns the group to LOCKED without placing it; a successful payment changes it to ORDERED.
8. Test browser closure after payment and backend restart before confirmation. Signed webhooks and server reconciliation should recover the state. Do not start another payment merely because a browser callback was interrupted.

If the gateway creation response is uncertain, the app searches by the persisted receipt. It never blindly creates another provider order. If no matching provider order can be established, the reservation can be cancelled/expired and a fresh checkout started. All failures have bounded backoff and a visible NEEDS_REVIEW state; a customer status check or a new signed event can trigger another reconciliation cycle. A provider-declared failed refund is checked again using the same refund ID, not recreated under a new key. Review unresolved failures in the provider dashboard; do not edit payment statuses in SQL.

## State and recovery design

- `orders.payment_method`: COD or ONLINE. Existing rows migrate as COD. Fulfillment states stay separate from payment state; ONLINE initially uses AWAITING_PAYMENT.
- `payments`: immutable expected INR amount in paise, one gateway order per food order, reservation deadline, creation uncertainty, durable work lease, backoff and safe error codes.
- `payment_attempts`: provider-confirmed attempts bound to that order. Failed/authorized attempts do not mark it paid. Signatures, payment amount/currency/order and provider capture/paid status are checked.
- `refunds`: one full refund per order with a persistent provider idempotency key. REQUESTED, PROCESSING, COMPLETED and FAILED are distinct. Refund request timeouts reuse exactly the same key and payload. If the provider has already fully refunded a payment, reconciliation adopts that existing full refund instead of requesting another. Partial refunds are outside this implementation.
- `payment_webhooks`: event ID, body hash and provider identifiers only; raw sensitive payloads are not retained. HMAC is checked on exact raw bytes before persistence. Duplicate IDs with mismatched bodies fail. Events wake server reconciliation rather than overwriting payment state from an event payload.
- Reservation uses sorted product locks and subtracts available portions in the same transaction as the pending order. Capture consumes that reservation without subtracting again. Cancellation/expiry restores portions once, guarded by the order status/lock. Provider calls occur outside transactions; short-lived database leases coordinate workers.
- Worker wakes every 10 seconds, processes up to 10 due orders and expires up to 100 reservations. Ordinary pending polling is every 30 seconds. Failed calls back off from 30 seconds, doubling, with eight automatic failures before review. Cancelled/expired gateway orders are still reconciled hourly for late capture; signed events wake them earlier.
- A late captured payment, a restaurant that can no longer accept the order, or expired reservation cancels fulfillment and queues a full refund. A later group checkout is not replaced by an old payment.
- Owners see only their restaurant's COD orders or captured online orders. Unpaid reservations are excluded from metrics and fulfillment. Payments-received metrics subtract completed full refunds; pending refunds are not treated as completed. Admin remains restaurant moderation only.

## Before live use

This implementation deliberately rejects live keys. Real marketplace payments require a separate deployment and business review: account activation, supported merchant settlement/linked-account design, payout ownership, commissions, refund funding, production HTTPS/SMTP, secrets management, reconciliation alerts, backups and monitoring. None of those are claimed by the portfolio test integration. No restaurant payouts, live charges or public site deployment were performed.

## If the credential check returns HTTP 401

Razorpay did not authenticate the saved key pair. In Test Mode, use the API Key ID and its matching API Key Secret from the same generated pair. The webhook secret is a separate value and cannot replace the API Key Secret. If the original secret is unavailable, generate a new test pair and rerun `python3 scripts/configure-payments.py`; this re-enables configuration and preserves the existing webhook secret. Recreate the backend after saving, then repeat the read-only credential check before testing checkout. Do not paste either secret into chat.

## Current test-account refund blocker — 30 November 2026

The synthetic ₹128 payment completed and actual payment webhooks reached the app. Cancellation restored stock, but refund creation returns HTTP 400 / BAD_REQUEST_ERROR / `invalid request sent`. The same action in Razorpay's Test Mode dashboard returns the same error. The dashboard shows no issued refund. This is not a completed refund, and its cause has not been established.

Contact Razorpay support from the test payment detail page and report that both the API and dashboard fail to issue a full refund. Include the test payment reference shown on that page and the error; never send API secrets or the webhook secret. After the provider resolves the issue, open the cancelled synthetic order in Food Fenzy, select **Check payment status**, and verify that refund state becomes COMPLETED and that refund webhooks arrive. The worker reuses its persisted refund idempotency key. Do not remove idempotency protection or edit payment status in SQL to bypass the error.
