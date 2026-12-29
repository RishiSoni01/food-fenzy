import {
  test,
  expect,
  type Page,
  type APIRequestContext,
} from "@playwright/test";
import { execFileSync } from "node:child_process";
async function emailLink(
  request: APIRequestContext,
  email: string,
  subject: string,
) {
  let id = "";
  await expect
    .poll(
      async () => {
        const inbox = await request.get(
          (process.env.MAILPIT_URL || "http://localhost:8025") +
            "/api/v1/messages",
        );
        const data = await inbox.json();
        const m = data.messages?.find(
          (m: { ID: string; Subject: string; To: { Address: string }[] }) =>
            m.Subject.includes(subject) &&
            m.To.some((t) => t.Address === email),
        );
        id = m?.ID || "";
        return !!id;
      },
      { timeout: 40000 },
    )
    .toBe(true);
  const message = await (
    await request.get(
      (process.env.MAILPIT_URL || "http://localhost:8025") +
        "/api/v1/message/" +
        id,
    )
  ).json();
  const link = message.Text.match(/http[^\s]+/)[0];
  expect(message.HTML).toContain(`href="${link}"`);
  return link.replace(
    "http://localhost:8088",
    process.env.E2E_BASE_URL || "http://localhost:8088",
  );
}
async function login(page: Page, email: string, password: string) {
  await page.goto("/login");
  await page.evaluate(() => history.replaceState({}, "", "/login"));
  await page.reload();
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Log in", exact: true }).click();
  await expect(page).toHaveURL(/\/menu$/);
}
test("verified signup, checkout, history and password reset revoke the old session", async ({
  page,
  request,
  browser,
}) => {
  const email = `customer-${Date.now()}@example.test`,
    password = "Fresh food secure passphrase 2026",
    next = "A new secure food passphrase 2026";
  await page.goto("/signup");
  await page.getByLabel("Email address").fill(email);
  await page.getByRole("button", { name: "Send verification email" }).click();
  await expect(page.getByRole("status")).toContainText("link will arrive");
  const verify = await emailLink(request, email, "Finish");
  await page.goto(verify);
  await page.getByLabel("Your name").fill("Demo Customer");
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByLabel("Confirm password").fill(password);
  await page.getByRole("button", { name: "Set password" }).click();
  await expect(page.getByRole("status")).toContainText("verified");
  await login(page, email, password);
  await page
    .getByRole("button", { name: "Add Dum Chicken Biryani", exact: true })
    .click();
  const biryaniQuantity = page.getByLabel("Dum Chicken Biryani quantity", {
    exact: true,
  });
  await expect(biryaniQuantity).toHaveText("1");
  await page
    .getByRole("button", { name: "Increase Dum Chicken Biryani quantity" })
    .click();
  await expect(biryaniQuantity).toHaveText("2");
  await expect(
    page.getByRole("link", { name: "Bag with 2 items" }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Decrease Dum Chicken Biryani quantity" })
    .click();
  await expect(biryaniQuantity).toHaveText("1");
  await page
    .getByRole("button", { name: "Decrease Dum Chicken Biryani quantity" })
    .click();
  await expect(
    page.getByRole("button", { name: "Add Dum Chicken Biryani", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Bag with 0 items" }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Add Dum Chicken Biryani", exact: true })
    .click();
  await expect(biryaniQuantity).toHaveText("1");
  await page
    .getByRole("button", { name: "Increase Dum Chicken Biryani quantity" })
    .click();
  await expect(biryaniQuantity).toHaveText("2");
  await page.reload();
  await expect(biryaniQuantity).toHaveText("2");
  await page.goto("/");
  await expect(biryaniQuantity).toHaveText("2");
  await page.goto("/menu");
  await expect(biryaniQuantity).toHaveText("2");
  const biryaniCard = page.locator(".food-card").filter({
    has: page.getByRole("heading", {
      name: "Dum Chicken Biryani",
      exact: true,
    }),
  });
  await biryaniCard.screenshot({
    path: "test-results/menu-cart-count-desktop.png",
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await biryaniCard.screenshot({
    path: "test-results/menu-cart-count-mobile.png",
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.setViewportSize({ width: 1280, height: 720 });
  await page
    .getByRole("button", { name: "Add Paneer Butter Masala", exact: true })
    .click();
  await expect(
    page.getByLabel("Paneer Butter Masala quantity", { exact: true }),
  ).toHaveText("1");
  await expect(
    page.getByRole("link", { name: "Bag with 3 items" }),
  ).toBeVisible();
  await page.goto("/cart");
  await page
    .getByRole("button", { name: "Remove one Dum Chicken Biryani" })
    .click();
  await expect(
    page.getByRole("link", { name: "Bag with 2 items" }),
  ).toBeVisible();
  await page.goto("/menu");
  await expect(biryaniQuantity).toHaveText("1");
  await page.goto("/cart");
  await expect(
    page.getByRole("heading", { name: "Paneer Butter Masala", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "Dum Chicken Biryani", exact: true }),
  ).toBeVisible();
  await page.getByLabel("Label", { exact: true }).fill("Home");
  await page.getByLabel("Mobile number").fill("9876543210");
  await page.getByLabel("Street and apartment").fill("42 Demo Lane");
  await page.getByLabel("City", { exact: true }).fill("Pune");
  await page.getByLabel("PIN code").fill("411001");
  await page.getByRole("button", { name: "Save address" }).click();
  await expect(page.getByRole("radio", { name: /Home/ })).toBeChecked();
  await page.getByRole("button", { name: "Place order", exact: true }).click();
  await expect(page).toHaveURL(/\/orders\/[a-f0-9-]+$/);
  await expect(page.getByText("PLACED", { exact: true })).toBeVisible();
  await expect(
    page.getByText("Cash on delivery, unpaid", { exact: false }),
  ).toBeVisible();
  const orderUrl = page.url();
  const second = await browser.newContext();
  const reset = await second.newPage();
  await reset.goto("/forgot-password");
  await reset.getByLabel("Email address").fill(email);
  await reset.getByRole("button", { name: "Send reset link" }).click();
  await expect(reset.getByRole("status")).toContainText("link will arrive");
  await reset.goto(await emailLink(request, email, "Reset"));
  await reset.getByLabel("Password", { exact: true }).fill(next);
  await reset.getByLabel("Confirm password").fill(next);
  await reset.getByRole("button", { name: "Set password" }).click();
  await expect(reset.getByRole("status")).toContainText("Password reset");
  await page.goto("/account");
  await expect(page).toHaveURL(/\/login$/);
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Log in", exact: true }).click();
  await expect(page.getByRole("alert")).toContainText(
    "Invalid email or password",
  );
  await login(page, email, next);
  await page.goto(orderUrl);
  await expect(page.getByText("42 Demo Lane", { exact: false })).toBeVisible();
  if (process.env.E2E_RESTART_BACKEND === "1") {
    execFileSync(
      "docker",
      ["compose", "-f", "../compose.yml", "restart", "backend"],
      { stdio: "pipe" },
    );
    await expect
      .poll(
        async () => {
          try {
            return (await request.get("/api/v1/catalog/categories")).status();
          } catch {
            return 0;
          }
        },
        { timeout: 60000 },
      )
      .toBe(200);
    await page.goto(orderUrl);
    await expect(page).toHaveURL(orderUrl);
    await expect(
      page.getByText("42 Demo Lane", { exact: false }),
    ).toBeVisible();
  }
  await second.close();
});
test("public menu is responsive, images load and guest admin access is blocked", async ({
  page,
}) => {
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.goto("/");
  await expect(
    page.getByRole("heading", { name: "Good food. Better moments." }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/home-desktop.png",
    fullPage: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({
    path: "test-results/home-mobile.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  expect(
    await page
      .locator("img")
      .evaluateAll((imgs) =>
        imgs.every(
          (i) =>
            (i as HTMLImageElement).complete &&
            (i as HTMLImageElement).naturalWidth > 0,
        ),
      ),
  ).toBe(true);
  await page.goto("/menu");
  await page.getByRole("checkbox", { name: "Vegetarian only" }).check();
  await expect(
    page.getByRole("heading", { name: "Paneer Butter Masala" }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "Dum Chicken Biryani" }),
  ).toHaveCount(0);
  await page.goto("/admin");
  await expect(page).toHaveURL(/\/login$/);
  expect(errors).toEqual([]);
});
