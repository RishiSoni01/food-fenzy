# Current verification

## Razorpay test-payment integration — 29 November 2026

- Final Maven verify: **53 integration tests passed**, zero failures/errors/skips, on disposable PostgreSQL 18.7 Docker Testcontainers. The provider is mocked; no real gateway credentials or charges are used by these tests.
- Frontend: **14 unit tests passed**; ESLint, TypeScript checking and production build passed. The new payment flow is additionally exercised by browser tests.
- Full browser run: **nine scenarios passed** through Docker/Nginx (1.4 minutes): six existing real-backend acceptance scenarios and three payment UI scenarios with explicitly intercepted API/provider responses. After refining the synthetic cart-clearing fixture, all three payment UI scenarios passed again (2.3 seconds). The final mobile payment screenshot was visually inspected.
- New backend cases cover reservation/capture idempotency, concurrent callbacks and reservations, overselling prevention, signature/amount tampering, role/ownership/CSRF restrictions, authorized/failed attempts, callback timeouts, expiry/late capture, suspension, host-only group payment, pending-group limits, versioned snapshots, webhook signature/replay/out-of-order notifications, restart leases/backoff, full refunds, refund failures/timeouts and already-refunded provider payments.
- The final backend-only refinements (existing provider refund recovery, pending-group limits and callback timeout messaging) were covered by the final 53-test run and rebuilt into Docker. The six existing browser scenarios had passed against the preceding payment build; no claim is made that those exercise a real provider.
- Before V6, database and private documents were backed up under ignored `.tooling/backups/pre-payments/` with restrictive permissions. Baseline counts matched immediately before/after migration: **60 users, 15 restaurants, 22 orders, 24 products, 16 documents**. Existing volumes were retained; browser acceptance subsequently added its own synthetic records.
- Docker was initially unavailable after restart. A separate temporary native PostgreSQL 16 database was used to diagnose the group-status width and test-role issues; final verification used Docker/PostgreSQL 18.7. The fallback server was stopped. No existing database was used for destructive integration tests.

Final local health check: backend reports UP; PostgreSQL, backend and Mailpit are healthy, and the frontend is running at http://localhost:8088. After the user replaced the test key pair, a read-only Razorpay request returned HTTP 200 and the backend was recreated to load it. The final configuration check reports `enabled:true, mode:TEST`, and backend health is UP. V6 is recorded successful. At that checkpoint, the local database contained no online-payment orders/reservations, and no synthetic test administrators retained admin privileges. The provider acceptance below subsequently added one synthetic online order.

**Actual Razorpay test payment and webhook acceptance passed on 30 November 2026. Refund completion is blocked by a provider error.** The replacement test credentials authenticated successfully, and the user registered the webhook. A synthetic customer completed a ₹128 netbanking payment through Razorpay's hosted Test Mode checkout and demo bank Success screen. Food Fenzy displayed PLACED / PAID / CAPTURED, cleared the bag, and persisted two matching provider webhook events. This validates the registered secret and actual provider delivery, beyond the earlier synthetic probes.

Cancelling the test order restored the demo dish stock from 49 to its original 50. The refund remains PROCESSING, with bounded retries: the official refund API returns HTTP 400 / BAD_REQUEST_ERROR / `invalid request sent`, and no provider refund has been created. A diagnostic retry used the same stored idempotency key and payload. Razorpay's own Test Mode dashboard Issue Full refund action independently returns the identical error. The cause is not established; do not claim automatic refunds or refund webhook delivery have passed with this account. Resolve this provider-side error through Razorpay support, then use Check payment status to retry reconciliation and verify completion. No payment/refund state was manually changed in SQL.

No real money was charged or refunded, no live-mode settings were changed, and the application has not been publicly deployed. Only the webhook-only relay is exposed by the authorized temporary HTTPS tunnel. Payment configuration defaults to disabled; the local environment is currently enabled in TEST mode. See [PAYMENTS.md](PAYMENTS.md) for setup and recovery. Live keys, restaurant payouts and split settlement remain outside scope.

Evidence: `.tooling/payments-backend-docker.log`, `.tooling/payments-e2e.log`, `.tooling/payments-ui-final.log`, Maven reports, and `docs/screenshots/payment-confirmation-mobile.png`. The screenshot is clearly labelled TEST MODE and uses synthetic data.

## Audit corrections — 29 November 2026

These results supersede the test counts below. All eight audit findings are addressed; see [AUDIT_FIXES.md](AUDIT_FIXES.md) for the changes and local walkthrough.

- **35 backend integration tests passed**, zero failures/errors/skips, using Maven verify and disposable PostgreSQL Testcontainers.
- **14 frontend tests passed** across three files. ESLint, TypeScript checking and production build passed.
- **Six browser scenarios passed** through the Docker/Nginx app: the five existing acceptance scenarios passed during the suite run; the additional audit-regression scenario passed in its final targeted run (21 seconds). This is combined evidence from those runs, not a claim that the earlier full run had no failures.
- The new browser scenario verifies archived-cart reduction/removal, decimal INR display, immutable ordered-group prices/names/totals, identity-change re-review and document reinspection, owner filters/mobile layout, group invitation preservation across role selection, account switching with a failed address request, and owner logout removing the dashboard.
- During implementation, regression tests exposed a missing group snapshot write, an identity-query observer issue and mobile filter overflow. These were corrected. Two browser-test assumptions were also corrected: select lookup and the expected return to the account page after login. Only final passing checks are counted above.
- Live proxy checks confirmed that spoofed forwarding headers do not create attacker-selected rate-limit keys through Nginx or direct backend access. Backend cases verify distinct trusted client addresses and malformed/untrusted headers.
- Final Docker health: PostgreSQL, backend and Mailpit healthy; backend reports **UP**. Frontend and Mailpit return HTTP 200. The app remains available at http://localhost:8088.
- Final database checks found **zero** synthetic test administrators still privileged, **zero** public synthetic FIX kitchens, **zero** active FIX orders, and **zero** ordered-group name/price snapshot mismatches with their order records.

The additive V5 migration preserved baseline counts: 35 users, 9 restaurants, 15 orders, 18 products and 9 private documents. Both PostgreSQL and private uploads were backed up before migration; existing volumes were retained. Tests subsequently added their own synthetic records. Interrupted test fixtures were explicitly cleaned up without deleting existing customer records.

Final mobile owner and failed-refresh account-isolation screenshots were visually inspected and retained as `docs/screenshots/fixed-owner-mobile.png` and `docs/screenshots/fixed-account-isolation.png`. The error shown in the account screenshot is deliberately injected by the privacy test; the previous account's address is absent. Raw backend/browser logs are in ignored `.tooling/fix-backend.log`, `.tooling/fix-e2e.log` and `.tooling/fix-e2e-regressions.log`.

No additional local configuration is needed. Deployment recommendations and optional integrations from the audit remain separate work; no public deployment was performed.

## Role separation and private documents — 29 November 2026

These results supersede the earlier test counts and broad admin operations described below.

- Maven verify: **28 integration tests passed**, zero failures/errors/skips, against a disposable PostgreSQL Testcontainer.
- Frontend lint, TypeScript production build and Vite build passed; **5 Vitest tests passed**.
- Docker/Nginx browser acceptance: **5 Playwright scenarios passed** with operator test-admin provisioning and backend restart checks enabled.
- Browser coverage includes verified owner signup, wrong-role login rejection, required private document upload, admin inspection/approval, owner menu/order management, cart switching, collaborative group checkout, document replacement/re-review, archived-dish history, customer password reset/session revocation, and persistence after backend restart.
- Backend cases cover missing/invalid/oversized uploads, image decoding and private response headers, upload rollback cleanup, cross-owner access restrictions, admin operations denied, stale-document approval, suspension preservation and role injection rejection.
- Desktop/mobile login and moderation screenshots were visually inspected; browser checks also exercised responsive restaurant/menu/group pages.
- Compose services remain running. PostgreSQL, Mailpit and backend health checks passed; backend reports UP at localhost:8080/actuator/health. Frontend is available at localhost:8088.

Before migration, a private local database backup was written under ignored `.tooling/backups/pre-documents.dump`. Baseline counts were 16 users, 5 restaurants, 8 orders and 14 products. Immediately after migration those restaurant/order/product counts were unchanged; the user count was 17 because a synthetic signup had begun. Browser tests subsequently added unique synthetic records. Synthetic test admins are demoted and sessions revoked on cleanup; synthetic test restaurants are suspended. Existing user data was not deleted.

Migration deliberately places owned approved restaurants without documents into PENDING. Demo kitchens are explicitly labelled and remain separate from real reviewed applications. No real licence documents were invented. The operator demo-assignment command is documented, but was not exercised against an existing user's restaurant during acceptance testing.

Private documents persisted across the backend container restart. The document volume and database must be backed up together. File validation is not antivirus scanning or official FSSAI verification; PDF checks cover signatures and basic boundaries, not full structural parsing. Production SMTP, public HTTPS, live payments and external registry integration remain outside this local implementation. No public deployment was performed.

See [DEMO.md](DEMO.md) for exact customer, owner and administrator walkthroughs. Screenshots are retained in `docs/screenshots`; raw reports/logs remain in ignored build/test directories.

## Earlier verification history

# Marketplace verification — 28 November 2026

The multi-restaurant and group-order upgrade is running locally through Docker/Nginx at http://localhost:8088.

- **21 backend integration tests passed** on a disposable PostgreSQL 18.7 Testcontainer. New cases cover approval/public visibility, owner isolation, cross-restaurant cart confirmation, concurrent adds, paused kitchens, foreign-order access, group membership and host permissions, rotated invitations, deadlines, group quantity/restaurant restrictions, foreign addresses, concurrent/idempotent group checkout, preserved personal carts and overnight opening hours.
- **5 frontend unit tests passed**, plus ESLint, strict TypeScript and the Vite production build.
- **4 browser scenarios passed** in installed Chrome through the Docker frontend with `E2E_ADMIN_BOOTSTRAP=1 E2E_RESTART_BACKEND=1`: restaurant application/menu preparation/admin approval, owner restrictions, cart switching/cancellation, two-user group ordering, locking/address selection/checkout, owner fulfillment and cash collection; responsive restaurant discovery; the existing signup/order/review/reset/session-persistence flow; public menu and guest restrictions.
- Inspected desktop restaurant/group screens and mobile restaurant/group screens. Browser assertions checked mobile overflow. Fixed overlapping search icons and a login redirect race discovered during verification.
- The migration preserved the original 8 dishes, 3 orders and existing personal cart at upgrade time. A restricted local PostgreSQL backup is saved at `.tooling/backups/pre-marketplace.dump`. Browser tests subsequently added synthetic accounts/orders; no original account or order was deleted.
- Local seeding adds two sample kitchens and four sample dishes. Synthetic test merchants were suspended after verification and synthetic admin privileges/sessions were revoked.
- Backend/frontend images were rebuilt and the existing PostgreSQL volume retained. No new external account/configuration or public deployment was needed.

Evidence: `backend/target/surefire-reports`, `frontend/playwright-report`, and `docs/screenshots/`. Test/build logs and the database backup are ignored under `.tooling/`.

The earlier verification below documents the original application and Docker setup. The counts above supersede the older suite counts. Live payments, merchant payouts, courier dispatch, real SMTP and public HTTPS hosting are not implemented by this upgrade. The CI workflow includes these tests but has not been executed on GitHub.

---

# Observed verification — 27 November 2026

## Passed

- Java 21 / Spring Boot 4.2.0 compilation and executable Maven JAR build.
- Twelve backend integration tests against an isolated real PostgreSQL 16.15 database: migration startup, verification/reset tokens, concurrency, role/ownership checks, CSRF, password changes, session invalidation/version checks, quantity rules, checkout idempotency, stock locking, status transitions, cancellation restoration, cash collection and resend cooldown.
- React strict TypeScript checking, ESLint, Vite production build.
- Five Vitest tests for CSRF API handling, error propagation, currency formatting and accessible feedback.
- Two Playwright scenarios in installed Google Chrome, using real backend APIs and Mailpit: signup, verification, login, addresses, multi-item checkout, order history, admin lifecycle/payment collection, favorites, delivered-purchase reviews, password recovery, old-password/session rejection, menu filtering and guest admin redirect.
- Desktop (1280px) and mobile (390px) screenshots inspected. No horizontal overflow, broken loaded images, or browser page errors in the public-page scenario.
- Interactive admin bootstrap was exercised in a terminal; the temporary account was removed afterward.
- Docker Compose configuration parses successfully.
- Backend restarted successfully on the isolated demo database; earlier customer/order records remained present.

Commands used for backend verification:

```sh
FF_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:15432/postgres \
FF_TEST_DATABASE_PASSWORD=unused \
MAVEN_USER_HOME="$PWD/.tooling/maven" \
./backend/mvnw -f backend/pom.xml \
  -Dmaven.repo.local="$PWD/.tooling/repository" verify
```

The external test URL is a fallback specifically for a disposable database: tests truncate its application tables. Never point it at a real customer database. Without that variable, the suite uses a PostgreSQL 18.7 Testcontainer.

Frontend checks: `npm run lint`, `npm run typecheck`, `npm test`, `npm run build`.

Native-stack browser command (from frontend):

```sh
E2E_BASE_URL=http://localhost:5173 \
MAILPIT_URL=http://localhost:18025 \
PLAYWRIGHT_CHROME=/usr/bin/google-chrome \
E2E_ADMIN_BOOTSTRAP=1 \
E2E_PSQL_URI=postgresql://foodfenzy_test@127.0.0.1:15432/foodfenzy_demo \
npm run e2e
```

The optional admin test flag promotes only the unique synthetic test account through an operator database connection, then demotes it and revokes its sessions in a finally block. This is test provisioning, not an application feature or public admin-creation endpoint.

## Docker recovery and verification completed

The initial Docker Desktop engine stalled starting new containers, including hello-world. After the user authorized a restart, restarting Docker Desktop and starting its user service restored operation. The hello-world check passed. Both application images built successfully, and the full Compose stack started.

- PostgreSQL 18.7 and Mailpit 1.29.2 are healthy.
- The backend health endpoint returns UP; the frontend returns HTTP 200 through Nginx.
- All 12 backend tests passed using a PostgreSQL 18.7 Testcontainer (no native fallback).
- Both Playwright browser scenarios passed through the Docker/Nginx deployment, with admin provisioning and backend-restart checks enabled.
- Swagger UI rendered for an authenticated administrator and its OpenAPI document included the order endpoints.
- The customer retained their session and could read their order after restarting the backend container.
- Other pre-existing projects' containers were confirmed running after the Docker restart.

Docker acceptance command (from frontend):

```sh
PLAYWRIGHT_CHROME=/usr/bin/google-chrome \
E2E_ADMIN_BOOTSTRAP=1 E2E_RESTART_BACKEND=1 npm run e2e
```

The native PostgreSQL 16.15 checks described above were an earlier fallback. Docker/PostgreSQL 18.7 checks now supersede that environment limitation. The GitHub Actions workflow has not been run on GitHub, and production SMTP/public HTTPS deployment remains intentionally unconfigured.

## Remaining external steps

- Create your own administrator using the operator bootstrap command.
- Configure verified production SMTP and test real inbox delivery before public deployment.
- Configure HTTPS, production secrets, backups and monitoring.
- Replace or confirm redistribution rights for archive-provided food photography.
- No live payment gateway, courier integration or GPS tracking is claimed.

Evidence: Maven reports in backend/target/surefire-reports, Playwright report in frontend/playwright-report, and retained screenshots in docs/screenshots. Build outputs and logs are ignored; screenshot artifacts are retained for review.

Temporary native test servers were stopped after verification; their data remains under ignored `.tooling/`. No public deployment was performed. Docker restart was explicitly authorized and completed. The full local Compose application is left running at http://localhost:8088 with Mailpit at http://localhost:8025.

## Local webhook connection preparation — 29 November 2026

Installed the official cloudflared 2026.11.2 binary into ignored tooling and verified its published release checksum. A temporary public HTTPS tunnel forwards only to the local webhook-only relay. An unrelated POST route returned 404, an unsigned webhook returned 400, and a correctly signed synthetic connection event plus replay returned 200. Database verification confirmed one persisted event after the two signed deliveries. No payment/order was created by these probes.

This verifies transport and signature handling, not delivery from Razorpay. The user completed registration in Test Mode; their dashboard screenshot confirms the matching tunnel URL is Enabled with six subscribed events (payment.captured, payment.failed, order.paid, refund.created, refund.processed and refund.failed). The running tunnel and enabled TEST configuration were rechecked afterward. The subsequent 30 November acceptance above confirmed actual payment webhook delivery and the matching dashboard secret. Refund webhook delivery remains unverified because Razorpay rejects refund creation, including through its own dashboard. No live-mode changes were made. Use `python3 scripts/webhook-tunnel.py status` for the current URL and `stop` to close it. Restarting creates a different hostname.
