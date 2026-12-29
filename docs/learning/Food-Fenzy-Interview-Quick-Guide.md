# 1. Introduce the project

FOOD FENZY / INTERVIEW QUICK GUIDE / 30 NOVEMBER 2026

**What it solves:** Food Fenzy brings restaurant onboarding, food ordering and fulfillment into one application, with clear separation between customers, restaurant owners and platform reviewers.

**Three roles:** Customers verify email, choose dishes, order and track their purchases. Owners submit restaurant details/documents, manage only their own menu and fulfill their restaurant's orders. Administrators review, approve, reject or suspend restaurant listings; they do not operate the kitchen's order dashboard. Owners can also place personal orders.

## Your 30-second introduction

“Food Fenzy is a multi-restaurant food-ordering application built with React, Spring Boot and PostgreSQL. Customers verify their email and order from one restaurant at a time. Restaurant owners manage their own menus and orders, while administrators review restaurant applications and private documents. The project includes group ordering, transactional stock handling and Razorpay Test Mode payments with server-side verification and recovery.”

## Your two-minute explanation

“Food Fenzy connects customers with restaurant owners while keeping their responsibilities separate. Customers verify an email address before setting a password. Owners register a restaurant and upload an FSSAI document; an administrator reviews the current document and profile before approving the listing.

The frontend uses React and TypeScript for interactive menus, carts and dashboards. A Spring Boot backend provides the APIs and enforces permissions. PostgreSQL stores accounts, restaurants, products, orders, sessions and payment state. Docker Compose runs the local services, with Nginx serving the frontend and Mailpit capturing development email.

The most important engineering work is checkout correctness. The server calculates prices, checks the customer's address, locks product rows and updates stock in a transaction. A repeated checkout key returns the existing order instead of creating a duplicate. Orders copy names, prices and addresses so later edits do not change purchase history.

Online payment is a separate confirmation step. Stock is reserved first, and the backend verifies provider information before making the order fulfillable. Signed webhooks and a background worker handle missed callbacks and retries. Group ordering lets several people choose food from one restaurant, with one host paying.

Tests cover local business rules, authorization and recovery. A real provider Test Mode payment and webhook were recorded, but refund completion remains unresolved. My next priorities are resolving that acceptance gap and validating production email, storage, HTTPS and recovery.”

**Use these as rehearsal scripts.** Adjust “I built” or “I implemented” to match your actual contribution. Be ready to open the code and explain it, rather than memorize claims you cannot defend.

**Reading map:** technology 2 / architecture 3 / decisions 4 / questions 5–7 / limitations 8 / revision sheet 9.

<!-- PAGEBREAK -->

# 2. Technologies and their jobs

The table describes the inspected implementation. “Why it fits” explains tradeoffs, not a claim about the original author's private motivation.

| Technology | Where it is used | Why it fits here |
|---|---|---|
| React + TypeScript | Browser menus, cart, account and role dashboards | Reusable interactive components; type checking catches many shape mistakes before runtime. |
| Vite + React Router | Frontend development/build and URL routing | Fast local workflow and a navigable single-page application. |
| TanStack Query | Fetching, caching and refreshing server state | Keeps cart/order screens synchronized; private keys include account/session generation. |
| React Hook Form + Zod | Forms and client validation | Clear field feedback; backend validation remains authoritative. |
| CSS + Tailwind tooling; Lucide | Styling, responsive layouts and icons | Consistent presentation; accessibility still requires testing. |
| Java + Spring Boot | HTTP APIs, dependency injection, validation and scheduled workers | Established infrastructure for typed business services and transactions. |
| Maven + wrapper | Backend dependencies, tests and executable JAR | Reproducible build entry point and a conventional lifecycle. |
| Spring Security + Session JDBC | Role checks, CSRF, login and PostgreSQL-backed sessions | Server-side revocation and shared sessions across backend instances. |
| PostgreSQL | Relational business data, job state, rate limits and sessions | Transactions, row locks, constraints, exact decimals and joins. |
| JdbcTemplate + JPA | Explicit business SQL; JPA catalog reads | SQL makes locking visible; JPA reduces mapping work for catalog queries. |
| Flyway | Versioned database migrations | Evolves the schema in a controlled, ordered way. |
| Docker Compose + Nginx | Local services; static frontend and API reverse proxy | Repeatable startup and same-origin browser/API routing. |
| Spring Mail + Mailpit | Outbox email delivery; local captured inbox | Separates queued email intent from delivery and avoids real mail during local use. |
| Razorpay Test Mode | Hosted checkout, API verification and signed webhooks | Provider handles payment collection; backend verifies payment truth. |
| JUnit/Spring tests + Testcontainers | Backend integration with disposable PostgreSQL | Tests real database behavior with controlled provider responses. |
| Vitest + Testing Library + Playwright | Unit/component and browser tests | Checks UI behavior and workflows at different levels. |

**Files are separate from rows:** private document bytes use a filesystem volume; PostgreSQL stores metadata, ownership and hashes. There is no Redis, MongoDB or message broker in this implementation.

**Repository evidence:** frontend/package.json; frontend/src/main.tsx; backend/pom.xml; compose.yml; SecurityConfig.java; application.yml. Versions are intentionally omitted from the interview script: explain responsibilities first.

<!-- PAGEBREAK -->

# 3. Explain the architecture and one order

[ARCHITECTURE]

**Say it simply:** “The browser requests an API through Nginx. Spring Security checks the session, role and CSRF where required. A controller validates input, a service checks business rules, and a database transaction stores the change. The response refreshes the React screen.”

## A customer checkout, step by step

**1. Choose food.** React sends quantities to the API. The backend keeps the cart to one restaurant and checks stock/availability. The displayed count comes from refreshed server cart state.

**2. Submit checkout.** The browser sends an address ID and stable idempotency key. The server verifies address ownership and uses current database prices, not a browser-supplied total.

**3. Commit the order safely.** A transaction locks the required product rows, checks stock, writes order/item/address snapshots and subtracts stock. A retry with the same user/key retrieves the existing compatible order.

**4. Choose the payment branch.** COD creates a placed, unpaid order. Online checkout creates an awaiting-payment reservation; verified provider capture makes it placed/paid. A browser callback alone cannot do this.

**5. Continue asynchronously.** Email is queued for a worker. Signed webhooks and payment reconciliation recover after browser loss or temporary provider errors. Cancellation/expiry restores stock under a guarded state transition; captured money needs a separate refund process.

**6. Fulfill.** Only the restaurant's owner can advance its orders through confirmation, preparation, delivery and completion. Delivered COD orders can have cash collection recorded.

## Two other flows to know

**Email verification:** request email -> random expiring token -> hashed token record plus queued email -> user opens link and sets password -> password hash stored -> login creates a server session. Mailpit receives local emails; it does not forward them to Gmail.

**Restaurant approval:** owner profile -> private document upload -> submit for review -> admin accesses current document -> server verifies document/profile version and inspection before approval. Replacing evidence or changing identity details requires renewed review. This records platform review, not official government verification.

**Evidence:** OrderService.java:103–291; AuthService.java:50–129; RestaurantService.java:212–269; DocumentService.java:188–208. Paths are under backend/src/main/java/com/foodfenzy in their feature packages.

<!-- PAGEBREAK -->

# 4. Decisions worth defending

## Why these core technologies?

**React:** interactive menus, quantities, forms and dashboards suit components and state. Server-rendered templates could simplify a less interactive product; React does not replace backend validation.

**Spring Boot:** supplies web, validation, security and transaction integration around Java services. Another framework could implement the same invariants; the value is the enforced rules, not the framework name alone.

**Maven:** a declarative build and wrapper make dependencies and test/package steps straightforward. Gradle is a reasonable alternative; changing build tools would not by itself improve order correctness.

**PostgreSQL:** users, restaurants, products and orders have relationships that benefit from constraints and transactions. Exact decimal amounts, stock row locks and checkout uniqueness fit one relational system.

## Why not add another database now?

PostgreSQL also stores shared sessions, rate limits and durable work state. Redis could help if measurements justify high-volume caching or expiring state; a search engine could help richer search. Each adds synchronization, security and recovery work. Object storage would help private files on multiple hosts, but it complements PostgreSQL metadata rather than replacing the database.

## Six implementation choices

**Sessions rather than JWT:** a cookie identifies server-side state, with password-change revocation and authentication-version checks. JWT is useful in some distributed/API settings, but revocation and browser storage require a separate design.

**Role plus ownership:** “owner” grants access to owner features; a database ownership check proves that this restaurant belongs to this owner. Hiding another restaurant's button is insufficient.

**Transactions plus locks:** order rows, stock and history commit together; row locks coordinate competing purchases. Network/provider actions are not rolled back by a database transaction.

**Checkout idempotency:** a stable user/key pair identifies one intended checkout. Retrying it is different from submitting a fresh purchase; database uniqueness backs up the service rule.

**Historical snapshots:** order names, prices and delivery details are copied at purchase time. Updating a menu or address should not rewrite an old receipt.

**One restaurant and one group payer:** one kitchen means one fulfillment boundary. Multi-kitchen or split-payment checkout needs suborders, separate fees, partial failures and refund allocation; it is not just a new frontend filter.

**Evidence:** SecurityConfig.java; OrderService.java; GroupService.java; V1__schema.sql; V3__marketplace.sql; V6__online_payments.sql. These are tradeoffs you can explain, not proof that alternatives are wrong.

<!-- PAGEBREAK -->

# 5. Questions 1–5: identity and data

## 1. How does email-verified signup work?

The server generates a random, expiring token and stores its hash, purpose and intended signup role. A queued email carries the link; completing it creates the account with an encoded password and consumes the token. Signup is not an automatic login, and generic messages reduce disclosure of registered addresses.

**Follow-up: Why hash the token?** A leaked token table should not directly reveal usable verification links; queued email bodies temporarily still contain the delivery link.

## 2. How are passwords stored and reset?

Passwords use Spring Security's salted PBKDF2 encoder, not plaintext or reversible encryption. Reset requires a valid one-time token, updates the password hash, increments auth_version and invalidates existing sessions. Random tokens use SHA-256, which is a different job from password hashing.

**Follow-up: Why not SHA-256 for passwords?** Human passwords are guessable, so they need an intentionally expensive password-hashing scheme.

## 3. What prevents an owner reading another restaurant's orders?

Spring Security restricts owner routes by role. Service/query checks then bind the restaurant and order to the authenticated owner's identity. Changing a URL ID or sending a crafted request must not bypass those checks.

**Follow-up: Can an administrator fulfill orders?** The application separates admin restaurant moderation from owner order fulfillment.

## 4. Why do you need CSRF protection?

Browsers automatically send eligible session cookies, including with some requests initiated by another site. Ordinary mutations require a session-linked CSRF token as well as authentication. The provider webhook instead authenticates its raw body using HMAC and is explicitly exempt from browser CSRF.

**Follow-up: Does CORS replace this?** No; browser cross-origin read policy and authorization/request-forgery protection solve different problems.

## 5. How is the data related and stored?

Users own addresses, restaurants own products, and orders contain item snapshots linked to products. Foreign keys keep references valid; unique constraints prevent identities such as duplicate emails or repeated checkout keys. PostgreSQL stores metadata while private document bytes live in a separate volume.

**Follow-up: Why copy item names/prices?** Historical receipts must survive later menu edits unchanged.

**Source anchors:** AuthService.java:40–147; SecurityConfig.java:39–94; RestaurantService.java:64; OrderService.java:334–356; migrations V1–V6.

<!-- PAGEBREAK -->

# 6. Questions 6–10: correctness and payments

## 6. How do you prevent overselling?

Checkout validates and subtracts stock while holding product row locks inside a transaction. Competing checkouts cannot safely act on the same old stock value at once. Online checkout reserves stock before capture; cancellation or expiry restores it through a guarded transition.

**Follow-up: Is disabling the button enough?** No; concurrent tabs and crafted requests require server/database enforcement.

## 7. How do you prevent duplicate orders on retries?

The browser sends a stable idempotency key for one intended checkout. The server checks the user's existing order for that key, and a database uniqueness constraint protects the pair. A retry returns the existing compatible order instead of repeating stock deduction.

**Follow-up: Why not create a new key after every timeout?** The first request may already have committed, so a new key can represent an unintended second purchase.

## 8. Why is the JavaScript payment-success callback insufficient?

The browser is not a trusted payment authority. The backend verifies the callback signature and fetches provider state, checking the stored provider order association, amount, currency and capture status. It uses server-calculated totals before marking the local order paid and fulfillable.

**Follow-up: Does an authorized payment mean paid?** No; this implementation requires verified capture/appropriate provider order state.

## 9. Why use both webhooks and a background worker?

A customer may close the browser or lose the callback response. Signed webhooks notify the backend, and durable reconciliation checks the provider independently. Event ID/body-hash deduplication and guarded state transitions handle retries without trusting an event payload alone to mark payment complete.

**Follow-up: What happens after backend restart?** Persisted work state and expiring leases allow reconciliation to resume rather than losing in-memory progress.

## 10. What if cancellation is followed by a late payment?

Cancellation/expiry restores the reservation once, so a later capture must not automatically recreate stock or fulfillment. The application queues a full refund and tracks requested, processing, completed or failed states. A refund is complete only after provider confirmation; recorded real-provider refund acceptance remains unresolved.

**Follow-up: Can you promise exactly once?** Only specific guarded local effects have that guarantee under stated assumptions; external operations require idempotency and reconciliation.

**Source anchors:** OrderService.java:103–291,360–420; PaymentService.java:90–177,215–303,318–477; V6__online_payments.sql.

<!-- PAGEBREAK -->

# 7. Questions 11–15: operations and judgment

## 11. How do you protect uploaded FSSAI documents?

The backend checks ownership, file size/type/signatures and image dimensions, then stores bytes under an opaque private filename. Reads require owner/admin authorization, and approval checks the current document/profile version. Basic validation does not provide malware scanning or verify the licence against a government registry.

**Follow-up: Why is choosing a file not enough?** Browser selection must be followed by a successful upload and committed metadata before the server has evidence to review.

## 12. What do your tests prove, and what do they not prove?

Backend integration tests use disposable PostgreSQL for transactions, ownership and recovery behavior, with controlled payment-provider responses. Unit/component and browser tests cover other layers; payment UI browser tests mock provider/API responses. Mocked success cannot prove real-provider compatibility, real refunds or production readiness.

**Follow-up: What separate evidence exists?** Retained notes record hosted Razorpay Test Mode payment/webhook success and an unresolved refund error, not live transactions.

## 13. How is Docker used, and what remains for deployment?

Compose runs PostgreSQL, backend, frontend/Nginx and Mailpit locally. Named volumes preserve database and private-document data across ordinary container replacement. Public production operation still needs verified HTTPS, secrets, real email, persistent storage, backups, monitoring and release/restore testing.

**Follow-up: Does docker compose restart load changed environment values?** No; recreate the affected container to load its new runtime environment.

## 14. What would you change as traffic grows?

First measure latency, connection-pool waits, query/lock time and worker backlog. Sessions and rate limits are already shared through PostgreSQL, but multiple hosts need shared/private document storage and a connection budget. Add pagination, indexes, caching or worker capacity where measurements identify a bottleneck, without assuming extra databases or microservices are necessary.

**Follow-up: How many users can it support?** No measured capacity claim is available; that requires a representative load test.

## 15. Why one restaurant per cart and one group payer?

That keeps stock, delivery fee, fulfillment and cancellation tied to one kitchen. Group members contribute choices, and the host locks the group and pays once. Multi-restaurant or split-payment ordering introduces separate suborders and partial payment/refund failures that the current implementation does not model.

**Follow-up: When is stock reserved for a group?** At checkout, not when each participant first selects a dish.

**Source anchors:** DocumentService.java:52–208; GroupService.java; compose.yml; IntegrationTest.java; frontend/e2e/payments.spec.ts; docs/VERIFICATION.md.

<!-- PAGEBREAK -->

# 8. Discuss limitations honestly

## Separate three levels of readiness

**Implemented locally:** customer/owner authentication, restaurant moderation, private uploads, ordering, group ordering, sessions, stock/checkout controls and payment recovery logic. Local mail goes to Mailpit. This guide verifies code paths, not current running-service health.

**Recorded Test Mode evidence:** docs/VERIFICATION.md reports a hosted Razorpay netbanking payment and matching provider webhooks on 30 November 2026. Cancellation restored stock. These are retained observations; no transactions or acceptance tests were repeated to create this guide.

**Not established:** a public production deployment, live charging, merchant payouts, production SMTP/TLS/backup acceptance or successful real-provider refund completion. Do not describe Test Mode as live online-payment operation.

## The refund limitation: the exact honest answer

“Local automated tests exercise refund handling with a provider double. In the recorded provider test, refund creation returned HTTP 400 / BAD_REQUEST_ERROR / 'invalid request sent', and no provider refund was created. The provider's own dashboard returned the same error. That makes an application-only explanation insufficient, but it does not establish the root cause. I would resolve it with provider diagnostics/support and repeat end-to-end refund acceptance before claiming it works in production.”

**Next step:** retain the same durable refund identity, investigate rather than fabricate success, and verify a provider-confirmed completed refund plus the application's final state. Never fix acceptance evidence by manually setting a database status to completed.

## Four practical improvements

**Private uploads:** add quarantine/malware scanning and strengthen document handling before broad public submissions. Current PDF checks are basic; platform review is not an official licence verification service.

**Email reliability:** MailWorker sends SMTP while holding its database transaction. Measure connection/lock time, then consider a short claim/lease transaction with network sending outside it; duplicates after uncertain delivery still require a policy.

**Scaling and operations:** introduce shared storage when deploying multiple hosts, bound growing lists, monitor failed jobs/refunds, and test database-plus-file restore. A backup file is not proof of successful recovery.

**Product scope:** live settlements, split group payments, multi-kitchen checkout and courier/GPS dispatch are outside the current implementation. Explain them as future designs, not features hidden behind an unfinished configuration switch.

**A useful closing sentence:** “I can explain the invariants this implementation enforces, the evidence I have, and the next acceptance checks I would run.”

**Evidence boundary:** source inspection plus retained verification notes. No new application tests, database mutations, provider transactions or deployment occurred for this document.

<!-- PAGEBREAK -->

# 9. Last-minute revision sheet

## Remember these six ideas

**Identity is not ownership.** Role checks allow a feature; ownership checks restrict its records.

**The server owns prices and state.** Browser checks guide users; they do not secure transactions.

**Locks + transaction + constraints.** These work together to protect stock and order writes.

**Stable keys make retries safe.** A timeout does not prove the previous request failed.

**Payment, fulfillment and refund differ.** Capture must be verified; cancellation does not mean refunded.

**Evidence has boundaries.** Mocked tests, real Test Mode acceptance and public production are different claims.

## Three résumé bullets to adapt to your contribution


- Developed a React/TypeScript and Spring Boot food marketplace with PostgreSQL, email-verified authentication and role-scoped restaurant management.

- Implemented transactional stock reservation, idempotent checkout, private restaurant-document review and single-restaurant group ordering.

- Integrated Razorpay Test Mode checkout and signed webhooks with durable reconciliation; tested local behavior using disposable PostgreSQL and browser scenarios.

## Five claims to avoid


1. “It is production-ready and publicly deployed.” Public deployment acceptance is not established.

2. “Payments and refunds are fully verified.” Real-provider refund completion is unresolved.

3. “It supports thousands of concurrent users.” No measured capacity evidence exists.

4. “The platform officially verifies FSSAI licences.” It performs private document review.

5. “It uses JWT and guarantees exactly-once delivery everywhere.” It uses database-backed sessions and scoped retry/idempotency controls.

## Five files to review before the interview

Paths below are relative to /home/rishis/Documents/FoodFenzy.

**frontend/src/api.ts** - Follow JSON requests, CSRF acquisition, errors and session-change handling.

**backend/src/main/java/com/foodfenzy/config/SecurityConfig.java** - Explain role boundaries, CSRF, password encoder and session freshness checks.

**backend/src/main/java/com/foodfenzy/auth/AuthService.java** - Explain verification/reset tokens, password storage and revocation.

**backend/src/main/java/com/foodfenzy/orders/OrderService.java** - Walk through stock locking, idempotency, snapshots and cancellation.

**backend/src/main/java/com/foodfenzy/payments/PaymentService.java** - Explain verification, webhooks, leases, uncertain responses and refunds.

**Final rehearsal:** give the 30-second pitch, trace one checkout, explain one failure and state one limitation without overstating the evidence.
