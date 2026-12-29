# Food Fenzy

A multi-restaurant food-ordering application with separate customer, restaurant-owner and administrator workflows. Built with **React, TypeScript, Spring Boot and PostgreSQL**.

Food Fenzy connects restaurant onboarding to ordering and fulfillment: owners submit private documents for review, customers order from approved kitchens, and each owner manages only their restaurant's menu and orders.

> **Project status:** local portfolio application; Razorpay integration is **Test Mode only**. A hosted test payment and webhook delivery are recorded, but real-provider refund completion remains unresolved. No public production deployment or merchant payouts are claimed.

## Features and engineering highlights

| Role | Capabilities |
|---|---|
| Customer | Email verification and password setup/reset; restaurant discovery; cart quantities; saved addresses; COD or optional Test Mode payment; order history, favourites, delivered-purchase reviews and reorder. |
| Restaurant owner | Verified owner signup; restaurant profile and private FSSAI document submission; own menu/stock management; own order search, pagination, fulfillment and COD collection. Owners may also shop personally. |
| Administrator | Inspect current restaurant details/documents, approve or reject applications, and suspend/reactivate listings. Admin moderation is separate from restaurant fulfillment. |

- **Ownership checks:** backend authorization limits owners to their restaurant's records; a role selector does not grant permissions.
- **Transactional checkout:** server-authoritative prices, address ownership, product row locks, stock reservation and checkout idempotency.
- **Preserved history:** orders copy item names/prices and delivery details; later edits do not rewrite receipts.
- **One-restaurant carts:** switching kitchens requires confirmation. Group orders combine one kitchen's choices under one host payer; personal carts remain separate.
- **Review integrity:** approval is tied to the current document and profile version. Replaced documents or identity changes require renewed review.
- **Recovery-aware payments:** callback verification, signed webhooks, durable reconciliation, retry/backoff and full-refund state tracking.
- **Session isolation:** PostgreSQL-backed sessions, password-change revocation, CSRF protection and account-aware frontend cache clearing.

## Architecture

```mermaid
flowchart LR
    Browser[React browser] --> Nginx[Nginx: static files and API proxy]
    Nginx --> Security[Spring Security]
    Security --> App[Controllers and business services]
    App --> DB[(PostgreSQL)]
    App --> Files[Private document volume]
    DB --> Workers[Scheduled email and payment workers]
    Workers --> Mail[Mailpit locally / SMTP in production]
    Workers --> Gateway[Razorpay Test Mode API]
    App --> Gateway
    Browser --> Checkout[Razorpay hosted checkout]
    Gateway --> Webhook[Signed webhook endpoint]
    Webhook --> App
```

The backend is a modular monolith. JPA handles catalog reads; explicit transactional JDBC handles business writes and locking. PostgreSQL also stores sessions, rate limits, email outbox and payment work state. Document bytes are stored separately from their database metadata.

## Technology

| Tool | Purpose |
|---|---|
| React, TypeScript, Vite | Interactive frontend, type checking and build tooling |
| React Router, TanStack Query | Navigation and server-state fetching/cache refresh |
| React Hook Form, Zod | Form handling and client-side validation |
| Authored CSS, Tailwind tooling, Lucide | Responsive styling and icons |
| Java 21, Spring Boot, Maven wrapper | Backend APIs, application lifecycle and reproducible builds |
| Spring Security, Spring Session JDBC | Authentication, authorization, CSRF and persistent sessions |
| PostgreSQL, JdbcTemplate, JPA, Flyway | Relational storage, SQL/ORM access and versioned migrations |
| Docker Compose, Nginx | Local orchestration and same-origin frontend/API routing |
| Spring Mail, Mailpit | Queued email delivery and local email capture |
| Razorpay | Hosted Test Mode checkout and payment verification |
| JUnit/Spring tests, Testcontainers | Backend integration tests against disposable PostgreSQL |
| Vitest, Testing Library, Playwright | Frontend unit/component and browser testing |

Declared versions are in [backend/pom.xml](backend/pom.xml), [frontend/package.json](frontend/package.json), the lockfile and [compose.yml](compose.yml). No “latest version” claim is intended.

## Run locally

Requires Docker Engine with Compose or Docker Desktop with its engine running, a POSIX shell and OpenSSL. The first build requires network access. Native Java/Node installations are unnecessary for the Docker-only run.

From the repository root:

```sh
./scripts/start.sh
docker compose ps
```

The script preserves an existing `.env`; otherwise it creates one with a random local database password. It builds the images, starts services and waits for health checks.

| Service | Local address |
|---|---|
| Application | http://localhost:8088 |
| Mailpit inbox | http://localhost:8025 |
| Backend health | http://localhost:8080/actuator/health |
| PostgreSQL for local database tools | localhost:15433; database/user `foodfenzy` |

Sign up with a synthetic test email, open its message in Mailpit, follow the verification link, set your name/password, then log in. **Local email appears in Mailpit, not Gmail.** Use separate browser profiles or log out when switching roles.

### Configuration

[.env.example](.env.example) documents the local settings. Use `./scripts/setup.sh` to generate a database password rather than copying its placeholder unchanged. Edit your private `.env` only when configuring optional features. Never commit it or put private credentials in `VITE_*` variables.

Compose substitutes `.env` values. The native backend script explicitly exports that file; Spring Boot does not automatically load it. Changing runtime environment values requires recreating the affected container:

```sh
docker compose up -d --force-recreate backend
```

The `documents` and `pgdata` volumes preserve private uploads and database data. Back up both together. `docker compose down` retains named volumes; **do not add `-v` unless you intend to erase local data**.

### Create an administrator

With PostgreSQL running, execute:

```sh
./scripts/admin.sh
```

Enter a new email and password locally; password entry is hidden. There are no default administrator credentials. Use **Admin Login** afterward. Ordinary signup cannot create an administrator, and normal startup does not recreate removed accounts.

### Register a restaurant

Use Restaurant Owner Signup, verify email, save the restaurant profile, upload the required FSSAI number/document and submit for review. The admin must access the current evidence before approving it. PDF/JPG/PNG uploads are private, limited to 10 MB, with image dimension checks. This is **platform document review**, not official registry verification or malware scanning.

Ownerless demo kitchens contain sample dishes without fabricated owner credentials or licence documents. An explicit operator assignment workflow is documented in [the demo guide](docs/DEMO.md).

### Optional Test Mode payments

COD works without provider credentials. Online checkout remains unavailable until Test Mode configuration is supplied:

```sh
python3 scripts/configure-payments.py
```

This requires Python 3 and your own Razorpay Test Mode account. Follow [payment setup](docs/PAYMENTS.md) for keys, webhook secret and an explicitly started webhook relay/tunnel. Never share credentials in issues or commits. The helper's workstation-specific tunnel setup is not a dependency automatically installed by a fresh clone.

The recorded hosted payment/webhook test passed on 30 November 2026. Refund creation failed both through the API and provider dashboard with `invalid request sent`; the cause is not established. Mocked refund tests do not resolve that acceptance gap. Live keys, split settlement and restaurant payouts are outside this implementation.

## Native development

Use JDK 21 and Node.js 24; Maven is supplied by the wrapper. Stop a conflicting Compose backend before starting a native backend on port 8080.

```sh
./scripts/setup.sh
docker compose up -d db mailpit
APP_PUBLIC_URL=http://localhost:5173 ./scripts/run-backend.sh
```

In a second terminal:

```sh
cd frontend
npm ci
npm run dev
```

Vite proxies `/api` to port 8080. Ensure `.env` does not override the intended `APP_PUBLIC_URL` when the native script sources it. Compose uses the storefront origin on port 8088. If you change ports, update the public URL used for email links.

## Tests and evidence

Backend integration tests need Docker and use disposable PostgreSQL by default:

```sh
./backend/mvnw -f backend/pom.xml verify
```

**Never point `FF_TEST_DATABASE_URL` at your working database:** the optional external-test-database path resets application tables. The payment gateway is mocked in backend integration tests.

Frontend checks:

```sh
cd frontend
npm ci
npm run lint
npm run typecheck
npm test
npm run build
```

Browser acceptance creates synthetic accounts/orders. Run it against an isolated local acceptance stack with Mailpit, not a working database you need to keep clean:

```sh
cd frontend
npx playwright install --with-deps chromium
npm run e2e
```

Privileged marketplace/audit scenarios additionally require `E2E_ADMIN_BOOTSTRAP=1`; backend-restart checks use `E2E_RESTART_BACKEND=1`. Those flags provision synthetic administrators and can restart the test backend. Payment UI scenarios intercept API/provider responses and are not real-provider acceptance.

[Verification notes](docs/VERIFICATION.md) distinguish retained test results from provider acceptance and older historical checkpoints. Tests were not rerun for this documentation update. [GitHub Actions](.github/workflows/ci.yml) defines backend, frontend and browser jobs; its presence is not proof of a passing GitHub run.

## Repository and documentation

```text
backend/       Spring Boot source, migrations, tests and Maven build
frontend/      React source, browser tests and Nginx configuration
scripts/       Local setup, admin and payment operator tools
compose.yml    PostgreSQL, Mailpit, backend and frontend services
docs/          Architecture, workflows, security and learning material
```

- [Architecture and data model](docs/ARCHITECTURE.md)
- [API guide](docs/API.md) and [security boundaries](docs/SECURITY.md)
- [Demo walkthrough](docs/DEMO.md) and [payment setup](docs/PAYMENTS.md)
- [Deployment considerations](docs/DEPLOYMENT.md) and [verification history](docs/VERIFICATION.md)
- [Learning material](docs/learning/README.md) and [short interview guide](docs/learning/Food-Fenzy-Interview-Quick-Guide.md)
- [GitHub publication steps](docs/GITHUB-PUBLISHING.md) and [résumé wording](docs/RESUME-PROJECT.md)

## Limits and next steps

- Resolve real-provider refund acceptance before claiming complete payment/refund operation.
- Validate production HTTPS, real SMTP, secret management, monitoring and database/document restore; no public deployment is claimed.
- Add malware scanning/quarantine for public document submissions; the current PDF validation is limited.
- Measure database contention, connection usage and worker lag before adding caches or splitting services. Multiple backend hosts need shared/private file storage.
- Courier dispatch, GPS tracking, multi-kitchen checkout and split group payment are not implemented.

## Publication and asset rights

Six food photographs were inherited from the original archive without a clear redistribution licence. **Confirm permission or replace them before publishing the repository or deploying publicly.** See [asset provenance](docs/ASSETS.md). No project licence has been selected; dependency licences remain separate.

No screenshots are embedded in this README. Local screenshots, backups, original archived source and large generated learning files are excluded from the initial publication set. Do not treat an ignored file as proof that a previous commit or an existing remote is safe.
