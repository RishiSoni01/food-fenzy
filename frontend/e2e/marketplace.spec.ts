import {
  test,
  expect,
  type APIRequestContext,
  type BrowserContext,
} from "@playwright/test";
import { execFileSync } from "node:child_process";

const password = "Local marketplace test passphrase 2026";
async function change(
  request: APIRequestContext,
  path: string,
  data?: unknown,
  method = "POST",
) {
  if (
    /^\/admin\/restaurants\/\d+\/review$/.test(path) &&
    data &&
    typeof data === "object"
  ) {
    const response = await request.get("/api/v1/admin/restaurants");
    if (response.ok()) {
      const current = (await response.json()).find(
        (r: { id: number }) => r.id === Number(path.split("/")[3]),
      );
      data = {
        profileVersion: current.profile_version,
        documentId: current.current_document_id,
        ...data,
      };
    }
  }
  const csrf = await (await request.get("/api/v1/auth/csrf")).json();
  return request.fetch("/api/v1" + path, {
    method,
    data,
    headers: { [csrf.headerName]: csrf.token },
  });
}
async function account(
  context: BrowserContext,
  email: string,
  name: string,
  role = "CUSTOMER",
) {
  expect(
    (
      await change(
        context.request,
        role === "RESTAURANT_OWNER" ? "/auth/owner-signup" : "/auth/signup",
        { email },
      )
    ).ok(),
  ).toBe(true);
  let messageId = "";
  const mailpit = process.env.MAILPIT_URL || "http://localhost:8025";
  await expect
    .poll(
      async () => {
        const inbox = await (
          await context.request.get(mailpit + "/api/v1/messages")
        ).json();
        messageId =
          inbox.messages?.find((m: { ID: string; To: { Address: string }[] }) =>
            m.To.some((t) => t.Address === email),
          )?.ID || "";
        return !!messageId;
      },
      { timeout: 40000 },
    )
    .toBe(true);
  const message = await (
    await context.request.get(mailpit + "/api/v1/message/" + messageId)
  ).json();
  const token = new URL(message.Text.match(/http[^\s]+/)[0]).hash.split(
    "token=",
  )[1];
  expect(
    (
      await change(context.request, "/auth/verify", { token, name, password })
    ).ok(),
  ).toBe(true);
  expect(
    (
      await change(context.request, "/auth/login", { email, password, role })
    ).ok(),
  ).toBe(true);
}
function sql(statement: string) {
  if (process.env.E2E_PSQL_URI)
    execFileSync(
      "psql",
      [process.env.E2E_PSQL_URI, "-v", "ON_ERROR_STOP=1", "-c", statement],
      { stdio: "pipe" },
    );
  else
    execFileSync(
      "docker",
      [
        "compose",
        "-f",
        "../compose.yml",
        "exec",
        "-T",
        "db",
        "psql",
        "-U",
        "foodfenzy",
        "-d",
        "foodfenzy",
        "-v",
        "ON_ERROR_STOP=1",
        "-c",
        statement,
      ],
      { stdio: "pipe" },
    );
}

test("restaurant onboarding, isolated owner dashboard, cart switching and a shared group order", async ({
  browser,
}) => {
  test.skip(
    process.env.E2E_ADMIN_BOOTSTRAP !== "1",
    "Requires explicit operator opt-in for a synthetic platform admin.",
  );
  test.setTimeout(180000);
  const stamp = Date.now();
  const name = `Campus Kitchen ${stamp}`,
    dish = `Campus Paneer Bowl ${stamp}`;
  const contexts = await Promise.all([
    browser.newContext(),
    browser.newContext(),
    browser.newContext(),
    browser.newContext(),
  ]);
  const [ownerContext, adminContext, hostContext, friendContext] = contexts;
  const adminEmail = `market-admin-${stamp}@example.test`;
  let rid = 0;
  let orderId = "";
  try {
    // Real email-verification flows. Only the synthetic admin gets operator provisioning.
    await account(
      ownerContext,
      `market-owner-${stamp}@example.test`,
      "Kitchen Owner",
      "RESTAURANT_OWNER",
    );
    await account(adminContext, adminEmail, "Platform Reviewer");
    await account(
      hostContext,
      `market-host-${stamp}@example.test`,
      "Lunch Host",
    );
    await account(
      friendContext,
      `market-friend-${stamp}@example.test`,
      "Lunch Friend",
    );
    sql(`UPDATE users SET role='ADMIN' WHERE email='${adminEmail}'`);
    expect(
      (
        await change(adminContext.request, "/auth/login", {
          email: adminEmail,
          password,
          role: "ADMIN",
        })
      ).ok(),
    ).toBe(true);
    const owner = await ownerContext.newPage(),
      admin = await adminContext.newPage(),
      host = await hostContext.newPage(),
      friend = await friendContext.newPage();
    const errors: string[] = [];
    for (const p of [owner, admin, host, friend])
      p.on("pageerror", (e) => errors.push(e.message));
    await owner.goto("/login?role=RESTAURANT_OWNER");
    await owner
      .getByLabel("Email address")
      .fill(`market-owner-${stamp}@example.test`);
    await owner.getByLabel("Password", { exact: true }).fill(password);
    await owner.getByRole("button", { name: "Log in", exact: true }).click();
    await expect(owner).toHaveURL(/\/partner$/);
    await owner.getByLabel("Restaurant name", { exact: true }).fill(name);
    await owner
      .getByLabel("Cuisine", { exact: true })
      .fill("Indian · Student lunches");
    await owner
      .getByLabel("About your restaurant")
      .fill("Fresh lunches for a happy campus table.");
    await owner.getByLabel("City", { exact: true }).fill("Pune");
    await owner.getByLabel("Restaurant phone").fill("9876543210");
    await owner.getByLabel("Restaurant address").fill("12 Campus Lane");
    await owner.getByLabel("Open 24 hours on selected days").check();
    await owner
      .getByRole("button", { name: "Save restaurant details" })
      .click();
    await expect(owner.getByText("DRAFT", { exact: true })).toBeVisible();
    rid = (
      await (await ownerContext.request.get("/api/v1/owner/restaurants")).json()
    )[0].id;
    expect(
      (
        await hostContext.request.get(`/api/v1/catalog/restaurants/${rid}`)
      ).status(),
    ).toBe(404);
    await expect(
      owner.getByRole("button", { name: "Submit for review", exact: true }),
    ).toBeDisabled();
    await owner
      .getByLabel("FSSAI registration/licence number")
      .fill("12345678901234");
    await owner.getByLabel("Upload FSSAI document").setInputFiles({
      name: "synthetic-review-fixture.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from(
        "%PDF-1.4\n% Synthetic browser test fixture, not a licence\n%%EOF",
      ),
    });
    await owner
      .getByRole("button", { name: "Upload document", exact: true })
      .click();
    await expect(
      owner.getByRole("link", { name: "Download document", exact: true }),
    ).toBeVisible();
    await owner
      .getByRole("button", { name: "Submit for review", exact: true })
      .click();
    await expect(owner.getByText("PENDING", { exact: true })).toBeVisible();
    const documentId = (
      await (
        await ownerContext.request.get(
          `/api/v1/owner/restaurants/${rid}/documents`,
        )
      ).json()
    )[0].id;
    expect(
      (
        await hostContext.request.get(`/api/v1/documents/${documentId}`)
      ).status(),
    ).toBe(403);
    await owner.getByRole("button", { name: "Menu", exact: true }).click();
    await owner.getByRole("button", { name: "Add a dish" }).click();
    await owner.getByLabel("Name", { exact: true }).fill(dish);
    await owner.getByLabel("Price (INR)").fill("199");
    await owner.getByLabel("Available portions").fill("20");
    await owner
      .getByLabel("Description", { exact: true })
      .fill("Paneer and rice, made for sharing.");
    await owner.getByLabel("Vegetarian", { exact: true }).check();
    await owner.getByRole("button", { name: "Save dish", exact: true }).click();
    await expect(
      owner.getByRole("cell", { name: dish, exact: true }),
    ).toBeVisible();
    const pid = (
      await (
        await ownerContext.request.get(
          `/api/v1/owner/restaurants/${rid}/products`,
        )
      ).json()
    )[0].id;
    expect(
      (
        await hostContext.request.get(
          `/api/v1/owner/restaurants/${rid}/products`,
        )
      ).status(),
    ).toBe(403);
    expect(
      (
        await change(hostContext.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "",
        })
      ).status(),
    ).toBe(403);
    await admin.goto("/login");
    await admin.getByLabel("Email address").fill(adminEmail);
    await admin.getByLabel("Password", { exact: true }).fill(password);
    await admin.getByRole("button", { name: "Log in", exact: true }).click();
    await expect(admin.getByRole("alert")).toContainText("Admin Login");
    await admin.getByRole("link", { name: "Admin Login", exact: true }).click();
    await admin.getByRole("button", { name: "Log in", exact: true }).click();
    await expect(admin).toHaveURL(/\/admin$/);
    await expect(
      admin.getByRole("heading", { name: "Restaurants & applications" }),
    ).toBeVisible();
    await expect(
      admin.getByRole("button", { name: "Orders", exact: true }),
    ).toHaveCount(0);
    for (const path of [
      "/admin/orders",
      "/admin/metrics",
      "/admin/products",
      "/admin/customers",
    ])
      expect((await adminContext.request.get("/api/v1" + path)).status()).toBe(
        403,
      );
    await admin.getByLabel("Search applications").fill(name);
    const application = admin
      .locator(".application")
      .filter({ has: admin.getByRole("heading", { name, exact: true }) });
    await expect(
      application.getByRole("button", { name: "Approve restaurant" }),
    ).toBeDisabled();
    const downloaded = admin.waitForEvent("download");
    await application
      .getByRole("link", { name: "Download document", exact: true })
      .click();
    await downloaded;
    await application.getByRole("checkbox").check();
    await admin.screenshot({
      path: "test-results/moderation-desktop.png",
      fullPage: true,
    });
    await admin.setViewportSize({ width: 390, height: 844 });
    await admin.screenshot({
      path: "test-results/moderation-mobile.png",
      fullPage: true,
    });
    expect(
      await admin.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    ).toBe(true);
    await admin.setViewportSize({ width: 1280, height: 720 });
    await application
      .getByRole("button", { name: "Approve restaurant" })
      .click();
    await expect(application).toHaveCount(0);

    await owner.reload();
    await expect(owner.getByText("APPROVED", { exact: true })).toBeVisible();
    await owner.screenshot({
      path: "test-results/partner-desktop.png",
      fullPage: true,
    });

    await host.goto("/menu");
    await host
      .getByRole("button", { name: "Add Dum Chicken Biryani", exact: true })
      .click();
    await expect(
      host.getByLabel("Dum Chicken Biryani quantity", { exact: true }),
    ).toHaveText("1");
    await host.goto(`/restaurants/${rid}`);
    await host
      .getByRole("button", { name: `Add ${dish}`, exact: true })
      .click();
    await expect(host.getByRole("dialog")).toBeVisible();
    await host.getByRole("button", { name: "Keep current bag" }).click();
    await expect(
      host.getByRole("link", { name: "Bag with 1 items" }),
    ).toBeVisible();
    await host
      .getByRole("button", { name: `Add ${dish}`, exact: true })
      .click();
    await host
      .getByRole("button", { name: "Start new bag", exact: true })
      .click();
    await expect(
      host.getByLabel(`${dish} quantity`, { exact: true }),
    ).toHaveText("1");
    const cart = await (await hostContext.request.get("/api/v1/cart")).json();
    expect(cart).toHaveLength(1);
    expect(cart[0].restaurant_id).toBe(rid);
    await host.goto("/menu");
    await host
      .getByRole("button", { name: "Add Dum Chicken Biryani", exact: true })
      .click();
    await host
      .getByRole("button", { name: "Start new bag", exact: true })
      .click();
    await expect(
      host.getByLabel("Dum Chicken Biryani quantity", { exact: true }),
    ).toHaveText("1");

    await host.goto(`/restaurants/${rid}`);
    await host.getByRole("button", { name: "Start a group order" }).click();
    await host.getByLabel("Group name").fill("Friday lunch crew");
    await host
      .getByRole("button", { name: "Create group", exact: true })
      .click();
    await expect(host).toHaveURL(/\/groups\/[a-f0-9-]+$/);
    const groupUrl = host.url();
    const gid = groupUrl.split("/").pop();
    await host.getByRole("button", { name: "Create invite link" }).click();
    const invitation = await host.getByLabel("Invitation link").inputValue();
    await friend.goto(invitation);
    await friend
      .getByRole("button", { name: "Join group order", exact: true })
      .click();
    await expect(friend).toHaveURL(groupUrl);
    await friend
      .getByRole("button", { name: `Add ${dish}`, exact: true })
      .click();
    await expect(
      friend.getByLabel(`${dish} quantity`, { exact: true }),
    ).toHaveText("1");
    await friend
      .getByRole("button", { name: `Increase ${dish} quantity` })
      .click();
    await expect(
      friend.getByLabel(`${dish} quantity`, { exact: true }),
    ).toHaveText("2");
    await host
      .getByRole("button", { name: `Add ${dish}`, exact: true })
      .click();
    await expect(
      host.getByLabel(`${dish} quantity`, { exact: true }),
    ).toHaveText("1");
    await expect(
      host.locator(".group-member-items").filter({ hasText: "Lunch Friend" }),
    ).toContainText(`2 × ${dish}`);
    expect(
      (
        await change(friendContext.request, `/groups/${gid}/status`, {
          status: "LOCKED",
        })
      ).status(),
    ).toBe(403);
    expect(
      (await ownerContext.request.get(`/api/v1/groups/${gid}`)).status(),
    ).toBe(404);
    await host.screenshot({
      path: "test-results/group-desktop.png",
      fullPage: true,
    });
    await friend.setViewportSize({ width: 390, height: 844 });
    await friend.screenshot({
      path: "test-results/group-mobile.png",
      fullPage: true,
    });
    expect(
      await friend.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    ).toBe(true);
    await host
      .getByRole("button", { name: "Lock choices", exact: true })
      .click();
    await expect(
      friend.getByText("Choices are locked.", { exact: false }),
    ).toBeVisible();
    expect(
      (
        await change(
          friendContext.request,
          `/groups/${gid}/items/${pid}`,
          { quantity: 1 },
          "PUT",
        )
      ).status(),
    ).toBe(400);
    await host.getByLabel("Label", { exact: true }).fill("Campus");
    await host.getByLabel("Mobile number").fill("9876543210");
    await host.getByLabel("Street and apartment").fill("8 Hostel Lane");
    await host.getByLabel("City", { exact: true }).fill("Pune");
    await host.getByLabel("PIN code").fill("411001");
    await host
      .getByRole("button", { name: "Save address", exact: true })
      .click();
    await expect(
      host.getByRole("combobox", { name: "Delivery address", exact: true }),
    ).not.toHaveValue("");
    await host
      .getByRole("button", { name: "Place group order", exact: true })
      .click();
    await expect(host).toHaveURL(/\/orders\/[a-f0-9-]+$/);
    orderId = host.url().split("/").pop()!;
    await expect(host.getByText(`3 × ${dish}`, { exact: true })).toBeVisible();
    await expect(host.getByText("₹597.00", { exact: true })).toHaveCount(2);
    await expect(
      host.getByRole("link", { name: "Bag with 1 items" }),
    ).toBeVisible();
    expect(
      (await friendContext.request.get(`/api/v1/orders/${orderId}`)).status(),
    ).toBe(404);
    const g = await (
      await friendContext.request.get(`/api/v1/groups/${gid}`)
    ).json();
    expect(g.status).toBe("ORDERED");
    expect(g.address_snapshot).toBeUndefined();
    await owner.goto("/partner");
    await owner
      .getByRole("button", { name: "Open", exact: true })
      .first()
      .click();
    await owner
      .getByRole("button", { name: "Accept order", exact: true })
      .click();
    for (const status of ["PREPARING", "OUT FOR DELIVERY", "DELIVERED"])
      await owner.getByRole("button", { name: status, exact: true }).click();
    await owner
      .getByRole("button", { name: "Record cash collected", exact: true })
      .click();
    await expect
      .poll(
        async () =>
          (
            await (
              await hostContext.request.get(`/api/v1/orders/${orderId}`)
            ).json()
          ).payment_status,
      )
      .toBe("PAID");
    await friend.goto(groupUrl);
    await expect(friend.getByText("DELIVERED", { exact: true })).toBeVisible();
    await host.goto(`/menu/${pid}`);
    await host.getByRole("button", { name: "Save favourite" }).click();
    await host
      .getByLabel("Your review")
      .fill("A completed group order from this restaurant.");
    await host
      .getByRole("button", { name: "Submit verified-purchase review" })
      .click();
    await expect(host.getByRole("status")).toContainText("Review submitted");
    await owner.getByRole("button", { name: "Documents", exact: true }).click();
    await owner.getByLabel("Upload FSSAI document").setInputFiles({
      name: "replacement-fixture.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from(
        "%PDF-1.4\n% Synthetic replacement test fixture\n%%EOF",
      ),
    });
    await owner
      .getByRole("button", { name: "Upload replacement document" })
      .click();
    await expect(owner.getByText("DRAFT", { exact: true })).toBeVisible();
    expect(
      (
        await hostContext.request.get(`/api/v1/catalog/restaurants/${rid}`)
      ).status(),
    ).toBe(404);
    const versions = await (
      await ownerContext.request.get(
        `/api/v1/owner/restaurants/${rid}/documents`,
      )
    ).json();
    expect(versions).toHaveLength(2);
    await owner
      .getByRole("button", { name: "Submit for review", exact: true })
      .click();
    await expect(owner.getByText("PENDING", { exact: true })).toBeVisible();
    expect(
      (
        await change(adminContext.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "",
          documentId,
        })
      ).status(),
    ).toBe(400);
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
              return (
                await ownerContext.request.get(
                  `/api/v1/documents/${versions[0].id}`,
                )
              ).status();
            } catch {
              return 0;
            }
          },
          { timeout: 60000 },
        )
        .toBe(200);
    }
    expect(
      (
        await adminContext.request.get(`/api/v1/documents/${versions[0].id}`)
      ).status(),
    ).toBe(200);
    expect(
      (
        await change(adminContext.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "Replacement reviewed",
          documentId: versions[0].id,
        })
      ).ok(),
    ).toBe(true);
    await owner.reload();
    await owner.getByRole("button", { name: "Menu", exact: true }).click();
    owner.once("dialog", (d) => d.accept());
    await owner
      .getByRole("button", { name: "Delete dish", exact: true })
      .click();
    await expect(
      owner.getByRole("cell", { name: "Archived", exact: true }),
    ).toBeVisible();
    expect(
      (
        await hostContext.request.get(`/api/v1/catalog/products/${pid}`)
      ).status(),
    ).toBe(404);
    expect(
      (await hostContext.request.get(`/api/v1/orders/${orderId}`)).ok(),
    ).toBe(true);
    expect(errors).toEqual([]);
  } finally {
    // Remove the synthetic merchant from public discovery; never touch real users or restaurants.
    if (rid)
      await change(adminContext.request, `/admin/restaurants/${rid}/review`, {
        status: "SUSPENDED",
        note: "Synthetic browser verification completed.",
      });
    sql(
      `UPDATE users SET role='CUSTOMER',auth_version=auth_version+1 WHERE email='${adminEmail}'; DELETE FROM spring_session WHERE principal_name='${adminEmail}'`,
    );
    await Promise.all(contexts.map((c) => c.close()));
  }
});

test("restaurant discovery works on desktop and mobile", async ({ page }) => {
  await page.goto("/restaurants");
  await expect(
    page.getByRole("heading", { name: "Many kitchens. One happy table." }),
  ).toBeVisible();
  await expect(
    page.locator(".restaurant-card").filter({ hasText: "Food Fenzy Kitchen" }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/restaurants-desktop.png",
    fullPage: true,
  });
  await page.getByLabel("Search restaurants").fill("Green Bowl Studio");
  await expect(page.locator(".restaurant-card")).toHaveCount(1);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByLabel("Search restaurants").fill("");
  await expect(
    page.locator(".restaurant-card").filter({ hasText: "Food Fenzy Kitchen" }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/restaurants-mobile.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.getByLabel("Filter by city").fill("NoSuchCity");
  await expect(page.getByRole("status")).toContainText("No restaurants match");
});

test("login modes are distinct and responsive", async ({ page }) => {
  await page.goto("/login");
  await expect(
    page.getByRole("heading", { name: "Customer Login", exact: true }),
  ).toBeVisible();
  await page
    .getByRole("link", { name: "Restaurant Owner Login", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: "Restaurant Owner Login", exact: true }),
  ).toBeVisible();
  await page.getByRole("link", { name: "Admin Login", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Admin Login", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Admin Signup", exact: true }),
  ).toHaveCount(0);
  await page.screenshot({
    path: "test-results/login-roles-desktop.png",
    fullPage: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({
    path: "test-results/login-roles-mobile.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page
    .getByRole("link", { name: "Register Your Restaurant", exact: true })
    .click();
  await expect(page).toHaveURL(/signup\?role=RESTAURANT_OWNER$/);
});
