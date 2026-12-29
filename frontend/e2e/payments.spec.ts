import { test, expect, type Page } from "@playwright/test";

// UI-only provider double. Production has no fake payment endpoint or mock-success mode.
async function fixture(page: Page, enabled = true, dismiss = false) {
  const id = "10000000-0000-4000-8000-000000000001";
  const order = {
    id,
    restaurant_id: 1,
    restaurant_name: "Payment Test Kitchen",
    payment_method: "ONLINE",
    payment_status: "UNPAID",
    status: "AWAITING_PAYMENT",
    total: 438,
    subtotal: 399,
    delivery_fee: 39,
    address_snapshot: "Synthetic test address",
    created_at: new Date().toISOString(),
    payment: {
      state: "READY",
      expires_at: new Date(Date.now() + 900000).toISOString(),
    },
    items: [
      { product_id: 1, name: "Test bowl", unit_price: 199.5, quantity: 2 },
    ],
    history: [
      { status: "AWAITING_PAYMENT", created_at: new Date().toISOString() },
    ],
  };
  let verification: unknown;
  const requests: { path: string; body: unknown }[] = [];
  await page.route("**/api/v1/**", async (route) => {
    const path = new URL(route.request().url()).pathname.replace("/api/v1", "");
    const method = route.request().method();
    let data: unknown;
    if (method !== "GET")
      requests.push({ path, body: route.request().postDataJSON() });
    if (path === "/auth/me")
      data = {
        id: 9001,
        name: "Payment Tester",
        email: "payment@example.test",
        role: "CUSTOMER",
      };
    else if (path === "/auth/csrf")
      data = { headerName: "X-CSRF-TOKEN", token: "test-csrf" };
    else if (path === "/payments/config") data = { enabled, mode: "TEST" };
    else if (path === "/cart")
      data =
        order.payment_status === "PAID"
          ? []
          : [
              {
                id: 1,
                name: "Test bowl",
                price: 199.5,
                quantity: 2,
                stock: 10,
                archived: false,
                image_url: "/images/biryani.jpg",
                restaurant_id: 1,
                restaurant_name: "Payment Test Kitchen",
                restaurant_status: "APPROVED",
              },
            ];
    else if (path === "/account/addresses")
      data = [
        {
          id: 1,
          label: "Home",
          line: "Synthetic test address",
          city: "Pune",
          pincode: "411001",
          phone: "9876543210",
          is_default: true,
        },
      ];
    else if (path === "/payments") data = order;
    else if (path === `/payments/${id}/checkout`)
      data = {
        keyId: "rzp_test_fixture",
        gatewayOrderId: "order_fixture",
        amount: 43800,
        currency: "INR",
        mode: "TEST",
      };
    else if (path === `/payments/${id}/verify`) {
      verification = route.request().postDataJSON();
      order.status = "PLACED";
      order.payment_status = "PAID";
      order.payment.state = "CAPTURED";
      order.history.push({
        status: "PLACED",
        created_at: new Date().toISOString(),
      });
      data = order;
    } else if (path === `/payments/${id}/reconcile` || path === `/orders/${id}`)
      data = order;
    else if (path === "/orders") data = [order];
    else if (path === `/orders/${id}/cancel`) {
      order.status = "CANCELLED";
      order.payment.state = "CANCELLED";
      data = order;
    } else data = [];
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify(data),
    });
  });
  await page.route("https://checkout.razorpay.com/v1/checkout.js", (route) =>
    route.fulfill({
      contentType: "application/javascript",
      body: `window.Razorpay=class { constructor(options){this.options=options;} on(){} close(){} open(){${dismiss ? "this.options.modal.ondismiss();" : 'this.options.handler({razorpay_payment_id:"pay_fixture",razorpay_signature:"' + "a".repeat(64) + '"});'}} };`,
    }),
  );
  return { id, requests, verified: () => verification };
}
test("online checkout uses provider UI then server confirmation; refresh preserves status", async ({
  page,
}) => {
  const f = await fixture(page);
  await page.goto("/cart");
  await page.getByRole("radio", { name: "Pay Online", exact: false }).check();
  await page
    .getByRole("button", { name: "Continue to payment", exact: true })
    .click();
  await expect(page).toHaveURL(new RegExp(`/orders/${f.id}$`));
  await expect(
    page.getByRole("heading", { name: "Your payment is pending." }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Pay securely · test mode", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: "Payment received", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Bag with 0 items", exact: true }),
  ).toBeVisible();
  expect(f.verified()).toEqual({
    paymentId: "pay_fixture",
    signature: "a".repeat(64),
  });
  expect(f.requests.find((r) => r.path === "/payments")?.body).toEqual({
    addressId: 1,
    idempotencyKey: expect.any(String),
  });
  await page.reload();
  await expect(
    page.getByRole("heading", { name: "Payment received", exact: true }),
  ).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/payment-confirmation-mobile.png",
    fullPage: true,
  });
});
test("unconfigured online payments leave COD usable", async ({ page }) => {
  await fixture(page, false);
  await page.goto("/cart");
  await expect(
    page.getByRole("radio", { name: "Pay Online", exact: false }),
  ).toBeDisabled();
  await expect(
    page.getByRole("radio", { name: "Cash on Delivery", exact: true }),
  ).toBeChecked();
  await expect(
    page.getByRole("button", { name: "Place order", exact: true }),
  ).toBeEnabled();
});
test("dismissing provider checkout does not mark paid and permits cancellation", async ({
  page,
}) => {
  const f = await fixture(page, true, true);
  await page.goto(`/orders/${f.id}`);
  await page
    .getByRole("button", { name: "Pay securely · test mode", exact: true })
    .click();
  await expect(page.getByRole("status")).toContainText("Checkout closed");
  expect(f.verified()).toBeUndefined();
  await expect(
    page.getByRole("heading", { name: "Your payment is pending." }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Cancel order", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Order cancelled.", exact: true }),
  ).toBeVisible();
});
