# Configuration stages

1. Local: `scripts/setup.sh` creates a random DB password. No provider/domain credentials needed. Docker engine must run.
2. Real email testing: configure an SMTP provider, verified sending domain, and credentials. Leave secrets in local ignored files or a deployment secret store.
3. Public hosting: use an HTTPS reverse proxy, private PostgreSQL connectivity, restricted admin access, backups and the prod profile. Do not deploy the local Compose file unchanged.

## Production environment contract

| Variable | Value |
|---|---|
| SPRING_PROFILES_ACTIVE | prod |
| DATABASE_URL | jdbc:postgresql://private-host:5432/foodfenzy?sslmode=verify-full (with trusted CA configuration) |
| DATABASE_USER | dedicated application database role |
| DATABASE_PASSWORD | database password |
| APP_PUBLIC_URL | https://your-hostname, no trailing slash |
| MAIL_HOST | authenticated SMTP hostname |
| MAIL_PORT | STARTTLS port, typically 587 |
| MAIL_USERNAME | provider username |
| MAIL_PASSWORD | provider credential/API key |
| MAIL_FROM | Food Fenzy <noreply@verified-domain> |

Resend example: smtp.resend.com, port 587, username resend, API key as password. Verify your domain in its dashboard and add the DNS records it supplies. Disable click tracking for authentication messages. Other SMTP providers can use the same interface.

Production profile requires all values, enables authenticated required STARTTLS and Secure session cookies. Configure HTTPS on your ingress and serve React/API under one origin. Keep database, actuator internals and Mailpit private; do not run Mailpit in production. Include only /actuator/health in public health checks. Test verification links and expired/reused tokens on the actual HTTPS domain before sharing the site.

The UI currently uses archive-supplied imagery with unverified redistribution rights. Replace it with licensed assets before public publication.

## Backup and restore

For a local backup:

```sh
mkdir -p backups
docker compose exec -T db pg_dump -U foodfenzy -d foodfenzy -Fc > backups/foodfenzy.dump
```

Store backups encrypted and outside source control; they contain personal information and session data. In production use scheduled provider backups and retention. Test restore into a separate database, never over the active database without a reviewed recovery plan. Verify orders and account counts after restore. Invalidate restored sessions and reset tokens if their confidentiality is uncertain.

Flyway migrations are forward-only versioned changes. Back up before applying a new version. Container tags are pinned but should be refreshed and retested for security patches.

## Private document storage

The backend uses `UPLOAD_DIR=/data/uploads` in Compose and the `documents` named volume. Its non-root app user owns the directory. Native development defaults to `.tooling/uploads` relative to the backend working directory; set UPLOAD_DIR to an absolute private directory when needed. Never map this path into Nginx/static hosting.

Back up the PostgreSQL database and document volume together during a maintenance window. A database-only restore cannot restore uploaded documents. Preserve file permissions and the configured backend path. `docker compose down` retains both volumes; `down -v` destroys both and must not be used to troubleshoot.

Nginx allows 11 MB requests; Spring allows 10 MB files and 11 MB multipart requests. The service independently enforces a 10 MB document limit. Keep these limits aligned behind additional proxies. Public deployment still requires HTTPS, real SMTP, monitoring, backup/restore verification and security review; PDF malware scanning and official FSSAI verification are not provided.

## Trusted edge configuration

The local Compose setup configures `CLIENT_IP_TRUSTED_PROXIES=frontend` automatically; no user configuration is needed. Native backend development defaults to no trusted proxies. For a different deployment, set the variable to a comma-separated list of trusted proxy IP addresses or internal DNS names and restrict backend ingress to that edge. Configure the edge to overwrite `X-Real-IP` with its verified client peer, never pass through a client-supplied value. When adding another proxy/CDN, design and test its trust chain explicitly rather than trusting arbitrary forwarded headers. Do not expose local PostgreSQL/Mailpit publicly.

## Optional test payments

Compose passes PAYMENTS_ENABLED, RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET only to the backend. Defaults keep online checkout disabled. Use the local hidden-input helper and [PAYMENTS.md](PAYMENTS.md) for exact setup. Recreate the backend after changing environment values. Do not add secret VITE variables. V6 adds payment state without changing old COD orders.

The optional Python relay exposes only the webhook on localhost:8099. Starting a public tunnel is an explicit operator action; it is not part of Docker startup. Live mode is intentionally rejected. A real multi-merchant launch needs a reviewed provider-supported settlement model and operational reconciliation before any live-key integration is introduced.
