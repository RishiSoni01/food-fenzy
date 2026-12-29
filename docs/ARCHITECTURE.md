# Architecture

```mermaid
flowchart LR
 Browser[React storefront and admin] --> Proxy[Nginx / Vite proxy]
 Proxy --> API[Spring MVC and Spring Security]
 API --> Catalog[JPA catalog reads]
 API --> Commands[Transactional JDBC services]
 Catalog --> PG[(PostgreSQL)]
 Commands --> PG
 PG --> Worker[Scheduled outbox worker]
 Worker --> SMTP[Mailpit locally / TLS SMTP in production]
```

This is a modular monolith. Feature packages keep authentication, catalog, users, restaurants, groups, orders, and administration identifiable. Catalog uses a JPA entity/repository and returns DTO records. Commands use parameterized JDBC through Spring's transaction manager for explicit PostgreSQL row locking and conflict handling. No JPA entity is serialized to clients. Several list/read endpoints currently return explicit SQL projections as maps; introducing typed response records throughout is a maintainability improvement.

```mermaid
erDiagram
 users ||--o{ addresses : owns
 users ||--o{ cart_items : owns
 products ||--o{ cart_items : contains
 categories ||--o{ products : groups
 users ||--o{ orders : places
 orders ||--|{ order_items : contains
 products ||--o{ order_items : references
 orders ||--|{ order_history : records
 users ||--o{ favorites : saves
 products ||--o{ favorites : appears_in
 users ||--o{ reviews : writes
 products ||--o{ reviews : receives
 users ||--o{ audit_log : performs
```

Additional tables: hashed, expiring email tokens; database rate-limit counters; JDBC sessions/attributes; email outbox. Flyway owns schema changes. Hibernate validates its mapped schema; it does not mutate it.

## Ordering consistency

Stock means available portions. Adding to a cart does not reserve stock. Checkout locks the customer row and a shared restaurant row lock and then product rows in ascending ID order, verifies current availability, snapshots names/prices/address, subtracts portions, creates history and queues email in one transaction. Money uses NUMERIC/BigDecimal. A unique customer/idempotency-key constraint and customer lock serialize retries. Reusing a successful key returns the original order.

Customers may cancel AWAITING_PAYMENT reservations and PLACED/CONFIRMED orders. Order locks make cancellation restore stock once. Only the owning restaurant advances fulfillment; admins moderate restaurants. COD is collected by the owner after delivery. ONLINE becomes PAID only after provider verification. Payments-received metrics include confirmed payments less completed full refunds. Orders retain archived-product snapshots.

Delivery is a flat ₹39 below ₹499 and free at/above ₹499. This is a demo business rule, not a real courier integration. Tax calculation is not implemented; online payments are Razorpay test-mode only.

## Operational boundaries

Customer order/address reads enforce ownership. Favorites are unique per customer/product. Reviews require a delivered purchase and are unique per customer/product. Menu search is database-backed with a 12-item page. Owner order lists are paginated and scoped; unpaid online reservations are excluded.

The outbox worker claims rows using FOR UPDATE SKIP LOCKED. Sends happen after business transactions commit, with five attempts and exponential delays. SMTP cannot guarantee exactly-once delivery: a crash after delivery but before recording success can cause a duplicate. Exhausted messages need operational inspection. Sensitive email bodies are cleared on success and expired failures are scrubbed.

## Marketplace ownership and migration

Flyway V3 adds restaurants and backfills all original products/orders to restaurant 1, Food Fenzy Kitchen. Order restaurant names are snapshots. Existing accounts, order history and personal carts are preserved. Owner-less demo restaurants are managed by the platform; local seeding adds two sample kitchens when enabled.

A unique restaurants.owner_id allows one restaurant per owner. Verified accounts can submit applications; their role becomes RESTAURANT_OWNER, while the restaurant remains PENDING until an ADMIN approves it. The role label alone grants no merchant access: every owner endpoint checks the restaurant owner in the database and constrains products/orders to that restaurant. Pending owners can prepare a menu. Rejected applications can be edited/resubmitted; editing a suspended restaurant cannot remove its suspension. Suspension blocks new orders but permits fulfillment of existing orders.

Catalog queries expose only approved restaurants and their non-archived dishes. Opening days and times use Asia/Kolkata; overnight hours belong to the starting day. Checkout rechecks hours, approval and the accepting-orders flag under a shared row lock. Cart changes serialize on the customer row. A cross-restaurant add returns a structured conflict; replacement requires the expected old restaurant ID so an outdated confirmation cannot silently discard a different restaurant’s cart.

## Collaborative groups

`group_orders` references a host, restaurant, deadline and optional completed order. `group_members` restricts access; `group_items` stores each member’s quantities. A shared cart is separate from personal carts. Up to 30 verified accounts can join using a 256-bit invitation; only its SHA-256 hash is stored. A replacement invitation revokes the previous link. The browser keeps the invitation token in a URL fragment and sends it only in a CSRF-protected join request.

Group mutations lock the group row. Each member may edit only their own quantities, and combined quantities cannot exceed stock or 99 per dish. Only the host can lock, reopen before the deadline, cancel, or check out. Deadlines stop joins and edits even without a scheduled job. A locked group can be checked out until 24 hours after its deadline. Checkout takes the group lock, then customer/restaurant/product locks, revalidates prices and stock, and creates one order atomically. Repeated/concurrent checkout returns the stored order. Participants see names, choices and order status, but only the host can see the customer order/address. The shared page polls every three seconds; it does not claim WebSocket delivery.

Checkout supports COD or Razorpay test-mode payments with one payer. Branch management, split payments, courier dispatch, commissions and merchant payouts are outside this implementation.

## Separate roles and private document review (29 November 2026)

The platform administrator is now a restaurant moderator only. The old admin orders, sales, menu, customer, review and broad audit endpoints have been removed and their paths explicitly denied. Moderation reads only restaurant applications, private documents and restaurant review events. `OwnerDashboard.tsx` and `Admin.tsx` are independent page components; only small forms/document components are shared.

Login requires an explicit account role and validates it after checking the password. Selecting a login mode never changes the user role. Customer and owner email-verification requests use separate endpoints; the intended non-admin role is bound to the stored verification token. Existing roles are preserved. Public signup cannot request ADMIN. Owner APIs require both the owner role and restaurant ownership; nested resources must also belong to that restaurant. Unknown JSON fields are rejected.

Registration saves a DRAFT, then uploads a private FSSAI document, then explicitly submits it as PENDING. Approval requires the current document version and an administrator's recorded authenticated document access. A checklist in the UI asks the reviewer to inspect the document; the software does not claim government-registry validation. File access proves access, not that a human read every page.

`restaurant_documents` stores version metadata, uploader, number, MIME type, length, SHA-256 and an opaque storage filename. `restaurant_reviews` stores decisions with actor, document version, note and timestamp. `document_views` binds authenticated reviewer access to a document version. Files live outside the static web root in a persistent named Docker volume. Replacements never overwrite previous versions. Uploading a new version returns a restaurant to DRAFT and stops new orders until submission and approval; SUSPENDED remains SUSPENDED and only an admin can reactivate it. Editing general settings does not resubmit a rejected application.

Uploads serialize on the restaurant row, limit each restaurant to 20 versions, reject files over 10 MB and validate extension/type/signature. Images must decode and contain at most 16 million pixels. PDFs require a PDF header and EOF marker and are served as downloads; this is not a full PDF parser or malware scanner. Images can be opened through an authenticated preview endpoint. Downloads carry no-store, nosniff, attachment (PDF), restrictive CSP and safe filename headers. Failed database transactions delete their new files; a daily cleanup removes unreferenced opaque files older than 24 hours, covering interrupted processes. Never delete files that still have database references.

V4 preserves all data. Existing owner-managed approved restaurants without documents become PENDING with a completion notice; existing orders can still be fulfilled. Existing owner-less kitchens are labelled `is_demo`; their sample menus remain browseable, without invented FSSAI credentials. Platform admins cannot edit their menus or fulfill their orders. A local operator can use `scripts/assign-demo.sh` to explicitly assign one to an existing verified owner with no restaurant. The command requires confirmation, preserves dishes/orders, sets DRAFT, and requires real document submission before new orders. There is no public claim-demo endpoint or default owner credential.

## Audit correction model

V5 introduces versioned restaurant review evidence and immutable group item snapshots. Identity fields (name, address, city, phone) require review after changes; operational hours and availability do not. Review decisions compare expected profile version/document ID while holding the restaurant lock. Document inspection records the profile version under a shared restaurant lock. Existing order and restaurant rows remain intact.

Group item snapshots are written in the same transaction as checkout, using the created order lines while product locks are still held. Legacy placed groups recover prices/names from their order snapshots. The group API projects only participant-safe order totals/status, never the full host order.

Private frontend caches include identity and session generation. A central session lifecycle cancels requests, clears query/mutation caches, resets identity and rejects late responses. The API wrapper participates in that lifecycle, including multipart uploads. Shared public catalog queries are separate from scoped private query keys.

Owner history uses a paginated, consistently sorted and restaurant-scoped query with active/status/search filters. Checkout retains full availability enforcement even though reducing/removing a stale cart selection is always allowed.

## Payment subsystem (V6)

The `payments` package wraps Razorpay’s HTTP API behind `PaymentGateway`. TransactionTemplate separates provider calls from database state changes. Pending orders and their immutable snapshots reserve inventory; gateway creation, verification, event reconciliation and refunds are recoverable through database leases and persistent keys. Group reservations use PAYMENT_PENDING and a separate host-only pending order reference until capture.

The browser uses Razorpay-hosted checkout; no card/CVV/UPI PIN enters the application. Signed webhooks persist minimal identifiers and wake server-to-server reconciliation. Eight consecutive failures stop automatic retries with NEEDS_REVIEW; authenticated status checks or fresh signed events may retry. A failed provider refund retains its identity for investigation. See [PAYMENTS.md](PAYMENTS.md) for full state transitions, failure recovery, scheduling and settlement boundaries.
