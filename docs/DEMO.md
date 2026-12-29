# Demo walkthrough

Open http://localhost:8088/login. Use separate browser profiles for the three roles, or log out between accounts. Local emails arrive in Mailpit at http://localhost:8025, not in real inboxes.

## Register a restaurant owner

1. Choose **Register Your Restaurant**. Use a new email for the owner account; existing customer accounts are not automatically converted.
2. Open its verification email in Mailpit. Complete the name/password form, then choose **Restaurant Owner Login**.
3. At `/partner`, save the restaurant name, description, cuisine, image, address, city, phone and opening schedule. This creates a draft.
4. In **Documents**, enter the FSSAI number and upload the restaurant's actual PDF/JPEG/PNG document, up to 10 MB. Check the selected file, progress and upload result. Use clearly marked synthetic fixtures only for testing; never present them as real licences.
5. Click **Submit for review**. Check the PENDING status. Prepare dishes with images, descriptions, categories, prices and stock in **Menu**. Customers cannot order from the restaurant before approval.

## Review as platform admin

1. Choose **Admin Login** and use your existing administrator credentials. If you have no administrator, run `./scripts/admin.sh` from the project directory and follow its prompts. There is no public admin signup or default password.
2. Login opens `/admin`, with restaurant status counts, search and filtering. Select PENDING to find the new application.
3. Inspect the restaurant/contact details and FSSAI number. Download or preview the current document, inspect it, then acknowledge inspection and approve. Approval without access to the current document is blocked by the backend too.
4. To reject a pending application, enter a reason and reject it. The owner sees that feedback and can replace the document and resubmit.
5. To suspend an approved restaurant, enter a reason and suspend it. New orders stop; existing orders remain available for owner fulfillment. Eligible suspended restaurants can be reactivated after their current document is reviewed.
6. Confirm there are no order tables, sales totals, customer lists or menu-editing controls. Admin operational API routes are denied too.

Approval records a platform review, not verification against a government registry. Document versions and moderation decisions remain in the application history.

## Order as a customer

1. Choose **Customer Signup**, verify through Mailpit, set a name/password, then use **Customer Login**.
2. Find the approved restaurant. Add a dish and confirm its cart quantity changes. Add an address and place a cash-on-delivery order.
3. Check the order's price/address snapshots, UNPAID status and PLACED timeline. Open the confirmation email in Mailpit.
4. Try adding a dish from another restaurant: keep the existing cart or explicitly replace it. One cart contains one restaurant.
5. Request a reset through **Forgot password?** and complete it from Mailpit. Confirm the old password/session no longer works.

## Fulfill as the restaurant owner

1. Return to Restaurant Owner Login and `/partner`.
2. In **Orders**, view and accept the customer's order, advance through allowed preparation/delivery statuses, and record cash collection after delivery. Orders and sales statistics belong only to this restaurant.
3. Check the customer's timeline updates. The customer can submit a verified-purchase review.
4. In **Menu**, edit a dish, then archive it using Delete. It disappears from new ordering while old order details remain intact.
5. In **Settings**, pause/resume orders and edit opening hours independently of platform approval status.
6. Upload a replacement document in **Documents**. An approved restaurant returns to DRAFT and stops new orders until resubmission and approval. A suspended restaurant stays suspended. Old document versions and decisions remain available.

## Group ordering

1. From an approved, available restaurant, create a group and share its invitation with another verified customer in a separate browser profile.
2. Both members choose dishes from that restaurant. Personal carts remain separate.
3. The host locks choices, selects an address and places the group order. Other members see status without seeing the host's delivery address.
4. The owner fulfills it like another restaurant order. Groups support up to 30 members, an expiry deadline and one host checkout; split payments are not implemented.

## Existing data and demo kitchens

Existing accounts, dishes and orders are retained. Previously approved owned restaurants without documents are PENDING and need their actual document before reapproval. Owner-less sample kitchens are labelled **Demo kitchen** and have read-only sample menus. No FSSAI documents or owners were fabricated.

To deliberately assign a demo kitchen to an existing verified owner who has no restaurant, the operator can run `./scripts/assign-demo.sh`, select its ID, enter the owner's email and confirm ASSIGN. The restaurant keeps its products/orders, becomes a non-demo DRAFT, and must complete document review. This is an operator-only operation, not a public claim feature.

## Interview guide

Explain session cookies and CSRF; backend role and resource ownership checks; document review history; private files versus public images; server-authoritative pricing; decimal currency; stock locks and checkout idempotency; the mail outbox; and group membership/address privacy.

Potential resume bullets, supported by the checks in VERIFICATION.md:

- Built a React/TypeScript and Spring Boot multi-restaurant marketplace with PostgreSQL, Maven, Flyway and Docker.
- Implemented verified email signup, password recovery, session authentication, role-specific portals and restaurant-scoped authorization.
- Added private document uploads, versioned restaurant approval workflows and a dedicated owner dashboard for menus and fulfillment.
- Designed transactional checkout and collaborative group ordering with automated integration and browser tests.

Do not invent customer counts, revenue, performance improvements, uptime or coverage percentages. Production SMTP/HTTPS, antivirus scanning and official licence-registry verification are not implemented by this local walkthrough. COD works locally; optional Razorpay test payments require configuration. Real charges and merchant payouts are not implemented.

## Optional online-payment demonstration

Follow [PAYMENTS.md](PAYMENTS.md) to configure test credentials and a signed webhook. Demonstrate a customer payment, refresh persistence, a failed/dismissed checkout, a group host payment, owner visibility after capture and a cancellation with confirmed refund. Distinguish provider test-mode acceptance from mocked automated tests. No real card/UPI transaction is needed.
