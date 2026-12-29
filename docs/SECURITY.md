# Security decisions

- Spring Security is active; no global current-user field. Customer/admin identity lives in server-side PostgreSQL sessions.
- HttpOnly and SameSite=Lax cookies. Production profile forces Secure cookies. Idle expiry is 30 minutes; absolute authenticated lifetime is 12 hours.
- React fetches a session CSRF token before mutations. Spring validates it, including login/logout. Login rotates the session ID and clears the old CSRF token. No browser-storage authentication tokens.
- Passwords use Spring's PBKDF2-HMAC-SHA256 implementation with its v5.8 parameter set (310,000 iterations), random salts, 12–128 character passphrases, and no truncation. Login failures use a dummy password hash to avoid an obvious missing-account fast path.
- Signup and reset responses do not reveal account existence. Email normalization is strip/lowercase; the database enforces uniqueness. New public accounts are CUSTOMER only.
- Tokens contain 256 random bits. Only SHA-256 hashes are stored in the token table. Signup tokens expire in 30 minutes, reset tokens in 15. Token consumption locks the row and occurs in a transaction. GET links do not consume tokens. Password resets revoke JDBC sessions and other reset links.
- Email links carry the token in the URL fragment, which is not sent in the HTTP request URL. No-referrer headers limit leakage. Queued email bodies necessarily contain the link until delivery; restrict database access and backups accordingly.
- Rate limiting is database-backed, keyed by action plus IP and hashed normalized email. Signup/reset: 3 requests per email/15 minutes, one-minute resend cooldown, 30 per IP/15 minutes. Login: 10 per email and 50 per IP/15 minutes. Counts cover successful requests too. Expired counters are cleaned. The proxy does not trust client-supplied forwarded IP headers; behind the current proxy the IP limit can aggregate users. Configure trusted proxy handling deliberately before scaling.
- Every order/address access checks ownership; admin routes require ADMIN. Request records reject role/price authority through explicit binding and command logic. SQL is parameterized.
- Nginx adds CSP, nosniff, no-referrer and framing restrictions. TLS termination must be added for public deployments.
- Production requires DB and SMTP configuration, an HTTPS application URL, and disables demo seeding. No default admin password exists.

## Limits to understand

This is a portfolio implementation, not a security certification. Production needs an independent review, real SMTP delivery checks, TLS validation, monitoring, backup/restore drills, resource limits and dependency updates. The local Compose configuration intentionally exposes debugging services only on loopback. Never publish PostgreSQL or Mailpit to the internet. Sign-in revocation is tested against persisted sessions; requests already in flight may complete during a reset.

Outbox rows include email addresses and temporarily include tokens. Database administrators must be trusted. There is no MFA or account-deletion/retention workflow. Password changes invalidate sessions and require login again. Admin bootstrap bypasses email verification deliberately as an operator-only provisioning operation.

An authentication version on each user is incremented during password changes/resets and captured at login. Each authenticated request compares it with the database. This also rejects sessions restored by an in-flight save after a reset, or created by a login racing password replacement.

## Marketplace and groups

Restaurant role assignment occurs only through the verified-account application flow; it never grants admin access. Merchant authorization is checked using restaurant owner IDs in the database on every owner operation. Product IDs and order IDs are additionally constrained to that restaurant. Suspended restaurants stay suspended after settings edits. Shared restaurant locks coordinate checkout with suspension and schedule changes.

Group invitation tokens have 256 random bits and are hashed in storage. Join requires a verified authenticated account and CSRF. Group membership gates reads; member mutations derive user IDs from the session. Host-only actions reject other members. Invites, joins and edits stop at the deadline or lock. The host's address and email are not returned in participant group views. Group checkout is atomic and idempotent using a locked group row and persisted order reference. Group names/choices are deliberately shared among members.

## Role and upload changes — 29 November 2026

This section supersedes the earlier broad admin permissions and owner-on-application role assignment. ADMIN is restricted to restaurant moderation; all legacy operational admin paths are denied. Owner identity is established through owner email signup and verified token consumption, never by choosing a login tab. Login validates CUSTOMER / RESTAURANT_OWNER / ADMIN against the stored role before creating the authenticated session. Wrong-mode hints are returned only after a valid password. Operators still create admins interactively.

Only an authenticated owner may upload documents for their restaurant. Document list/download checks are enforced in the service as well as route security. Anonymous users, customers and unrelated owners cannot retrieve private uploads. Metadata does not expose storage filenames/paths or raw file contents. Approval rejects missing or stale document IDs; only a reviewer who accessed the current version can approve it. Suspension cannot be undone by an owner upload/settings change. Platform approval must not be described as official FSSAI verification.

Files are limited to PDF/JPEG/PNG, 10 MB, 20 versions per restaurant, and 16 million pixels for images. No HTML or executable file types are served. PDFs are downloaded with a restrictive CSP rather than rendered as active application content. The implementation validates signatures but does not include antivirus, full PDF structural analysis or external registry integration. An external malware scanner would be a production hardening step. Keep both the database and private upload volume in backups. The 14-digit FSSAI input check is a formatting constraint, not proof of licence validity.

## Audit corrections — 29 November 2026

Frontend private queries are keyed by account ID and session generation. Login, logout, password changes/reset and detected expiry clear the query/mutation caches and abort outstanding requests; late responses from previous generations are rejected before they can populate UI state. The session boundary also remounts account-dependent UI on identity changes. This complements, rather than replaces, backend ownership checks.

Profile review is bound to both document ID and business-profile version. Changing name, address, city or phone requires renewed platform review; all decisions reject stale versions and old document inspections cannot approve a changed identity. Decisions retain a profile snapshot. Migration cannot reconstruct identities reviewed before snapshots existed, so it records an explicitly labelled baseline only.

Authentication IP limits use `ClientAddress`: by default forwarded headers are ignored. Compose sets `CLIENT_IP_TRUSTED_PROXIES=frontend`, resolved to that container's address. Nginx overwrites X-Real-IP with its actual peer and strips incoming X-Forwarded-For/Forwarded. Only configured proxy peers may supply a single numeric address. A client sending a forged header directly to the backend does not become trusted. Clients sharing a real NAT address still legitimately share an IP bucket.

## Online payment boundary

Only test keys may enable Razorpay. Credentials remain backend environment values; the checkout receives only the publishable key ID. Amounts and ownership are server-controlled. HMAC comparisons are constant-time; webhook HMAC uses exact raw bytes with a separate secret. Provider capture and paid-order state are checked before fulfillment. Callbacks cannot supply a trusted amount/status.

Only `/api/v1/payments/webhook` is exempt from CSRF; it verifies signatures before event storage. Other payment routes enforce role, ownership, CSRF and account rate limits. Raw webhook bodies, signatures and credentials are not logged or persisted. Nginx CSP permits the specific Razorpay checkout/API origins; it does not permit arbitrary scripts. Browser-session changes close the checkout and stale callbacks are ignored.

Provider operations run outside DB transactions. Reservation/capture/cancellation locks prevent repeated stock effects; stable refund idempotency keys handle uncertain provider outcomes. No real payment acceptance, settlement splitting, payouts or production security certification is claimed. See [PAYMENTS.md](PAYMENTS.md).
