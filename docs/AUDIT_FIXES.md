# Audit corrections

This change addresses the eight findings in the 29 November 2026 audit. The original audit is retained as historical evidence; optional features and production-hardening recommendations are separate work.

| Finding | Correction | Regression evidence |
|---|---|---|
| H1: previous account's private cache | Private keys include user ID/session generation. Session transitions cancel outstanding requests, remove cached data and mutations, update the existing identity observer, and reject late responses. Account-dependent UI remounts on identity changes. | Frontend tests cover active identity observers, account changes, failed requests, stale responses and stale 401s. Browser regression switches A to B with a failed address refresh and checks owner logout to guest. |
| H2: unavailable items stuck in cart | Reductions/removal work independently of stock, archival and kitchen availability. Bag has an explicit Remove button. Increases and checkout still validate availability. | Backend tests cover archival, zero stock and suspension; browser regression reduces quantity 2 then removes the whole archived line. |
| H3: approved identity could change | Name/address/city/phone changes increment profile version and require renewed review; suspension persists. Review actions compare profile version/document ID. Document inspection is tied to the profile version and decisions retain snapshots. | Tests cover hours/pause changes, identity edits, stale approval/rejection, required reinspection, old snapshots and suspension. |
| M1: group history repriced | Group checkout snapshots names, prices and images in its transaction. Ordered groups return actual order totals without delivery details. | Backend/browser regressions edit the catalog after checkout and verify unchanged group values and participant privacy. |
| M2: money rounded inconsistently | Consistent two-decimal INR display, integer-paise cart/group arithmetic and backend price precision validation. | Frontend tests include ₹0.01, ₹199.50 and the delivery threshold; backend rejects sub-paise input; browser checks ₹199.50 × 2 = ₹399.00. |
| M3: invitation lost during role selection | Login role links preserve navigation state. Existing role-based redirect restrictions remain. | Browser regression follows a valid invitation through Restaurant Owner Login and joins the original group. |
| M4: proxy-wide IP attribution | Nginx overwrites X-Real-IP, strips untrusted forwarding headers, and the backend accepts a single literal client address only from configured proxy peers. Native development trusts none by default. | Backend tests cover separate trusted client addresses and malformed/untrusted headers. Live probes verify spoofed headers do not create attacker-selected rate-limit keys through Nginx or direct backend access. |
| M5: owner history truncated | Paginated owner history with active/status/search filters and deterministic sorting. All queries remain owner-scoped. | Backend creates 201 orders and verifies the last page, old active order, filters, page-size validation and foreign-owner rejection. Browser exercises filters on mobile. |

## Data and migration

V5 is additive. Before applying it, the database and private uploads were backed up under ignored `.tooling/backups/audit-fixes/`. Counts immediately before and after migration matched: **35 users, 9 restaurants, 15 orders, 18 products, 9 documents**. Subsequent tests added their own clearly labelled synthetic records.

Historical group prices/names are recovered from order_items, not today's catalog. New group snapshots are captured during checkout. For restaurant review history, old reviewed identity values cannot be reconstructed honestly: V5 records a labelled current-profile baseline and leaves earlier snapshots unknown. New decisions preserve the reviewed identity.

Existing accounts, orders, documents and Docker volumes were retained. Synthetic admin access created for testing is revoked; synthetic kitchens are suspended after testing. The desktop update interrupted one browser run, whose temporary administrator and order were explicitly cleaned up.

## Behavior to check locally

1. Open http://localhost:8088 and refresh the tab to load the new frontend.
2. As an owner, edit only opening hours: approval stays unchanged. Edit the restaurant name/address/city/phone: status becomes DRAFT unless already suspended. Submit for review; the admin must inspect the current document against the new details before approval.
3. Put two portions in a customer bag, archive the dish as owner, then reduce or remove it from the customer bag.
4. Place a group order and then edit the dish's price/name. Reopen the group: the original names, prices and totals remain.
5. Use owner Orders filters, search and Previous/Next controls. Active orders can be found independently of how old they are.
6. Log out and log in with another account. Previous addresses, carts, orders and merchant data must not appear, including when requests fail.

No additional configuration is required locally. Compose already configures the trusted frontend proxy. For a different deployment, see DEPLOYMENT.md and configure its actual trusted edge explicitly.

## Verification

Final checks: **35 backend tests, 14 frontend tests, and six browser scenarios passed** (five existing scenarios plus the targeted audit regression). Lint, TypeScript checking and production build passed. Docker services are running; backend health is UP and frontend/Mailpit return HTTP 200. Final database checks found no remaining synthetic admin privileges, public FIX kitchens, active FIX orders or ordered-group snapshot mismatches. See [VERIFICATION.md](VERIFICATION.md) for run boundaries, regression corrections and retained evidence.

## Remaining boundaries

This change does not add online payments, courier/GPS integration, official FSSAI registry verification, antivirus scanning, production SMTP/HTTPS or a full accessibility certification. Clients sharing a real NAT address still share an IP bucket. The application remains a local portfolio project; deployment hardening recommendations from the audit still apply.
