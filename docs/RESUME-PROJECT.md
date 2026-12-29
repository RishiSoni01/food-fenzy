# Food Fenzy résumé entry

Use the wording below only for work you can explain and contributions you actually made. If the project involved substantial assistance, do not imply independent authorship of every line. No dates or outcome metrics are invented here.

## Recommended entry

**Food Fenzy | Multi-Restaurant Ordering Application**  
**Java, Spring Boot, React, TypeScript, PostgreSQL, Docker, Maven**  
**GitHub:** https://github.com/YOUR_USERNAME/food-fenzy

- Developed customer, restaurant-owner and administrator workflows with email-verified authentication, ownership checks and private restaurant-document review.
- Implemented transactional stock reservation, idempotent checkout and historical order snapshots, with single-restaurant group ordering under one host payer.
- Integrated Razorpay Test Mode checkout, signed webhooks and durable payment reconciliation; tested local behavior using disposable PostgreSQL and browser scenarios.

The third bullet describes implemented logic and test approaches, not successful real-provider refund acceptance. Be explicit about the refund limitation when discussing payments. Change “Developed”/“Implemented” to “Extended” or “Contributed to” where that better matches your work.

## Two-bullet version

- Developed a React and Spring Boot food marketplace with PostgreSQL, email verification, role/ownership-based access and private restaurant-document approval.
- Added transactional stock handling, idempotent checkout, group ordering and Razorpay Test Mode reconciliation, with database integration and browser tests.

## Formatting in a résumé

Place this under **Projects**. Link the project title or a short **GitHub** label rather than printing a long raw URL if your résumé editor supports links. Use dates only if you know the actual period of your contribution.

```text
Food Fenzy - Multi-Restaurant Ordering Application                 GitHub
Java | Spring Boot | React | TypeScript | PostgreSQL | Docker
• [Two or three selected bullets above]
```

An optional **Live demo** label belongs beside GitHub only after public deployment is working and reviewed. It is currently omitted: localhost, Mailpit and a webhook tunnel are not public application demos. Check the PDF export of your résumé to ensure links remain clickable.

## 30-second explanation

“Food Fenzy is a multi-restaurant ordering app built with React, Spring Boot and PostgreSQL. Customers verify email and order from one kitchen at a time. Owners manage their own menus and orders, while admins review restaurant documents. The main engineering focus is checkout correctness: stock locking, idempotency and preserved purchase history. It also has group ordering and Razorpay Test Mode payment reconciliation. Real-provider refund completion remains an unresolved acceptance gap.”

## Be ready to explain these details

| Topic | Concrete explanation to prepare |
|---|---|
| Role versus ownership | A restaurant-owner role permits owner features; the backend still checks that the requested restaurant belongs to that user. |
| Sessions and passwords | Spring Session stores sessions in PostgreSQL; password reset revokes sessions using deletion/version checks. Passwords use PBKDF2, not plain SHA-256. |
| Concurrency | Product row locks and one transaction protect stock/order writes; browser disabled buttons cannot prevent concurrent purchases. |
| Idempotency | A stable checkout key is scoped to the user and backed by uniqueness; network timeout does not prove the first request failed. |
| Snapshots | Order names, unit prices, restaurant name and address preserve the original purchase even after catalog/profile edits. |
| Payments | Verify signature plus provider amount/currency/order/capture; webhooks wake reconciliation rather than trusting the browser. |
| Groups | Choices belong to members, but one host locks and pays; one kitchen and one fulfillment boundary. |
| Evidence | Backend payment tests use a provider double; browser payment cases intercept API/provider behavior. Separate retained evidence covers a real hosted Test Mode payment/webhooks, not a completed real-provider refund. |
| Scaling | Shared sessions/rate limits already use PostgreSQL; measure lock/pool/query/worker pressure and add shared storage before multiple hosts. |

Useful reading: [architecture](ARCHITECTURE.md), [security](SECURITY.md), [payments](PAYMENTS.md), [verification](VERIFICATION.md) and [interview quick guide](learning/Food-Fenzy-Interview-Quick-Guide.md).

## Claims to avoid

- Public production deployment, real customers, measured throughput/latency or revenue without evidence.
- “Fully working live payments and automatic refunds”: only Test Mode is supported; the recorded refund API and dashboard both failed, with no established root cause.
- Restaurant payouts, split settlement, split group payments, courier/GPS dispatch or multi-kitchen checkout.
- Official government verification of FSSAI licences; the implementation is platform document review.
- JWT authentication, Redis, Kafka or microservices; these are not the current architecture.
- “Exactly once everywhere,” “completely secure” or “all tests passed on GitHub” without the relevant evidence.
- A claim that you independently authored or fully understand every component if that is not true.

**Best improvement to discuss:** resolve real-provider refund acceptance, then validate production SMTP, HTTPS, private storage, monitoring and restore before public operation. These are proposed next steps, not completed features.
