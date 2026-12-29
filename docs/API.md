# API guide

Base URL `/api/v1`. Cookies carry the session; APIs do not accept browser JWTs.
Before each mutation fetch `GET /auth/csrf`, then send the returned `headerName`/`token` pair. Include same-origin cookies. CSRF changes after login/logout. OpenAPI JSON is available to admins at `/api/v1/openapi`; interactive documentation is `/api/v1/docs`.

## Authentication

| Method/path | Body | Result |
|---|---|---|
| POST /auth/signup or /auth/resend | email | Generic acknowledgement; queued verification email |
| POST /auth/verify | token, name, password | Verified CUSTOMER account |
| POST /auth/login | email, password | Session cookie and safe user fields |
| GET /auth/me | — | id, email, name, role |
| POST /auth/logout | — | Invalidated session |
| POST /auth/forgot-password | email | Generic acknowledgement |
| POST /auth/reset-password | token, password | Updated password; old sessions revoked |
| POST /auth/change-password | currentPassword, password | Password updated, sessions revoked |

Passwords: 12–128 characters when setting/changing. Verification tokens are taken from the email URL fragment. Clients must not log these bodies. Signup and password reset do not automatically log users in.

## Catalog and account

- GET /catalog/categories
- GET /catalog/products?search=&restaurant=&category=&vegetarian=false&sort=name&page=0 (sort: name, price, price-desc)
- GET /catalog/products/{id}
- GET /catalog/products/{id}/reviews
- PATCH /account: name
- GET/POST /account/addresses: label, line, city, pincode, phone, isDefault
- POST /account/addresses/{id}/default; DELETE /account/addresses/{id}
- GET /account/favorites; PUT/DELETE /account/favorites/{productId}
- POST /account/reviews/{productId}: rating, body (delivered purchases only)

## Ordering

- GET /cart
- PUT /cart/{productId}: quantity (0 removes; otherwise 1–99), optional replaceRestaurantId after a CART_RESTAURANT_CONFLICT response
- POST /orders (COD): addressId and idempotencyKey (UUID). Never send an authoritative price.
- GET /orders; GET /orders/{uuid}
- POST /orders/{uuid}/cancel (AWAITING_PAYMENT, PLACED or CONFIRMED)
- POST /orders/{uuid}/reorder (revalidates availability/current catalog)

## Fulfillment and roles

Restaurant owners advance their own orders through PLACED → CONFIRMED → PREPARING → OUT_FOR_DELIVERY → DELIVERED. COD collection is restricted to delivered COD orders. Admins moderate restaurants and cannot operate customer orders/payments or owner fulfillment.

Errors include a `detail` message. Typical responses: 400 invalid business input, 401 unauthenticated/invalid credentials, 403 CSRF or permission failure, 404 missing or not-owned resource, 409 database uniqueness/conflict, 429 rate limit. The application never exposes password hashes through user APIs.

## Restaurants

- GET /catalog/restaurants?search=&city=; GET /catalog/restaurants/{id}
- GET/POST /owner/restaurants; PUT /owner/restaurants/{id}
- Profile body: name, description, cuisine, city, address, phone, imageUrl, openingTime, closingTime, allDay, openDays (comma-separated ISO weekdays 1–7), acceptingOrders.
- GET /owner/restaurants/{id}/metrics, /products, /orders, /orders/{uuid}
- POST /owner/restaurants/{id}/products; PUT /owner/restaurants/{id}/products/{productId}
- POST /owner/restaurants/{id}/orders/{uuid}/status: status; POST .../collect
- GET /admin/restaurants; POST /admin/restaurants/{id}/review: status (APPROVED/REJECTED/SUSPENDED), note (required for rejection/suspension).

Owner routes authenticate the user and verify database ownership, including nested product/order ownership. Public lists omit owner email and application notes. Product DTOs include restaurantId/restaurantName. Orders and cart rows include restaurant_id/restaurant_name.

Cart restaurant conflicts return HTTP 409 with code CART_RESTAURANT_CONFLICT, restaurantId and restaurantName. Confirm replacement by repeating the add with replaceRestaurantId. Reorders accept the same confirmation as a query parameter.

## Group orders

- GET /groups; POST /groups: restaurantId, name, minutes (5–1440)
- POST /groups/{uuid}/invite: creates/replaces invitation; returns token to host only
- POST /groups/join: token
- GET /groups/{uuid}: member-visible details, choices, is_host, can_edit and order_status
- PUT /groups/{uuid}/items/{productId}: quantity for the authenticated member only
- POST /groups/{uuid}/status: LOCKED, OPEN (before deadline), or CANCELLED; host only
- POST /groups/{uuid}/checkout: addressId; host only, requires LOCKED. Repeating this request returns the same completed order.

## Current role/document API — supersedes earlier admin operations

- POST /auth/login now requires email, password and role: CUSTOMER, RESTAURANT_OWNER or ADMIN. The chosen role must match the account; it never changes permissions.
- POST /auth/owner-signup accepts email and sends a verification link bound to RESTAURANT_OWNER. Customer /auth/signup remains CUSTOMER-only. ADMIN cannot be selected at signup.
- Old /admin/orders, /admin/metrics, /admin/products, /admin/customers, /admin/categories, /admin/reviews and /admin/audit operations are unavailable (403). Admins cannot call owner operations or customer cart/order/group APIs.
- POST /owner/restaurants saves a DRAFT. Profile updates cannot set ownership, role, approval or document fields. Unknown fields are rejected.
- POST /owner/restaurants/{id}/documents consumes multipart/form-data: `file` and `fssaiNumber` (14 digits). Requires owner role and ownership. Maximum file size 10 MB; PDF/JPEG/PNG only. Returns the new document UUID.
- GET /owner/restaurants/{id}/documents and GET /admin/restaurants/{id}/documents return safe version metadata.
- GET /documents/{uuid} returns an authenticated download. `?preview=true` permits inline images; PDFs always download. No public static upload URL exists.
- POST /owner/restaurants/{id}/submit submits the current document for review. Missing documents and owner attempts to override suspension are rejected.
- POST /admin/restaurants/{id}/review accepts status, note and documentId. APPROVED requires the current document, prior authenticated reviewer access, and PENDING or SUSPENDED status. Rejection and suspension require notes.
- GET /owner/restaurants/{id}/history and GET /admin/restaurants/{id}/history return restaurant/document moderation events only.
- DELETE /owner/restaurants/{id}/products/{productId} archives an owned dish, removes it from public ordering and preserves its order snapshots.
- Owner product input: name, description, price, categoryId, imageUrl, vegetarian, stock, archived. Restaurant identity comes exclusively from the checked URL/session relationship.

New error cases include 413 for oversized uploads, 400 for invalid content/fields or missing review steps, and 403/404 for incorrect role/ownership. A wrong-role login identifies the correct login option only after password verification succeeds.

## Audit corrections — 29 November 2026

Restaurant moderation requests now require `profileVersion` (positive integer) and the current `documentId` in addition to status/note. These values are returned by the admin restaurant list. All decisions reject stale versions. Approval additionally requires document inspection at that profile version. Name, address, city or phone changes increment `profile_version` and return a restaurant to DRAFT (SUSPENDED stays suspended); owners explicitly resubmit. Hours/availability do not trigger review. History includes `profile_version` and a JSON-encoded `profile_snapshot`; pre-migration historical values are explicitly unknown, with a current-profile baseline recorded by V5.

`GET /owner/restaurants/{id}/orders` now returns `{items,total,page,pages}`. Query parameters: `page` (zero-based, default 0), `size` (1–100, default 25), `status` (`ALL`, `ACTIVE`, or an individual order status), and `search` (up to 100 characters; order ID/customer name). Every page/filter is scoped to the authenticated owner's restaurant. Ordering is stable by creation time and UUID descending.

An existing cart line may be reduced or removed when archived, out of stock or from a closed/suspended kitchen. Increases and checkout still validate availability. Setting quantity 0 removes the complete line.

ORDERED groups now return immutable item names/prices and order `subtotal`, `delivery_fee`, `total`, without exposing the host's address or email. V5 recovers existing placed-group name/price snapshots from order_items. New dish prices allow at most two decimal places.

## Online payments (Razorpay test mode)

| Method/path | Request | Result |
|---|---|---|
| GET /payments/config | Public | `{enabled, mode:"TEST"}`; no secrets |
| POST /payments | addressId, idempotencyKey UUID, optional groupId UUID | Owned ONLINE order with AWAITING_PAYMENT and reservation; group host only |
| POST /payments/{orderId}/checkout | CSRF, owner session | Public key ID, gatewayOrderId, immutable integer amount in paise, INR, TEST; only for an unexpired reservation |
| POST /payments/{orderId}/verify | paymentId, signature | Owned order after server signature/provider verification; no client status/amount accepted |
| POST /payments/{orderId}/reconcile | CSRF, owner session | Current owned order after eligible reconciliation; per-order manual cooldown |
| POST /payments/webhook | Raw JSON, X-Razorpay-Signature, optional X-Razorpay-Event-Id | Signature-checked durable event; no session/CSRF required for this exact route |

Customer/owner personal payment operations require the CUSTOMER or RESTAURANT_OWNER role plus order ownership; ADMIN is denied. Mutations are limited per authenticated account. A group member cannot use the host’s payment endpoints. Missing configuration returns 503; COD continues to work.

Order detail adds `payment_method` (COD/ONLINE) and, for ONLINE, `payment: {state, expires_at, last_error, refund_status}`. Only safe status fields are returned to restaurant owners. Group members receive no payment details; only the host receives pending_order_id while PAYMENT_PENDING.

Cancel through the existing order endpoint. Captured online cancellations queue a full refund; payment_status remains historical PAID while refund_status tracks REQUESTED/PROCESSING/COMPLETED/FAILED independently. Only confirmed provider completion means refunded. Existing collection endpoints reject ONLINE. Owner lists/metrics omit unpaid online reservations.

Cart changes are blocked while a personal payment reservation exists; complete/cancel it from My orders first. Otherwise the unavailable-item reduction/removal behavior above remains supported. Group reservations leave personal carts unchanged.
