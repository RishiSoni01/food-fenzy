# Implementation checklist
- [x] Inspect legacy application and tooling; preserve original source
- [x] Write Docker/PostgreSQL/Mailpit stack, generate local .env, validate Compose
- [x] Verified authentication, sessions, CSRF, recovery
- [x] Catalog, addresses, cart, transactional checkout
- [x] Admin, audit trail, status lifecycle
- [x] React customer/admin UI
- [x] Favorites, verified reviews, reorder
- [x] Native PostgreSQL integration tests and Chrome/Mailpit browser acceptance
- [x] Setup, deployment, architecture and interview documentation
- [x] Full Docker startup, container builds, PostgreSQL 18.7 Testcontainers suite, Nginx browser checks and backend-restart persistence
- [x] Restaurant onboarding/approval, isolated owner dashboards and opening hours
- [x] Restaurant-specific carts with explicit switching confirmation
- [x] Group invitations, member choices, deadlines and host checkout
- [x] Three role-validated login modes and separate moderation/owner dashboards
- [x] Private versioned FSSAI uploads, submission, reviewer access and re-review workflow
- [ ] Production SMTP/HTTPS and public deployment: intentionally not configured or authorized

See VERIFICATION.md for precise evidence and limitations.
