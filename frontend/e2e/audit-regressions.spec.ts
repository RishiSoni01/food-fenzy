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

test("audit regressions: account isolation, cart recovery, versioned profiles, group snapshots and role return paths", async ({
  browser,
}) => {
  test.skip(
    process.env.E2E_ADMIN_BOOTSTRAP !== "1",
    "Requires synthetic admin provisioning",
  );
  test.setTimeout(180000);
  const stamp = Date.now();
  const contexts = await Promise.all(
    Array.from({ length: 5 }, () => browser.newContext()),
  );
  const [owner, admin, customer, second, guest] = contexts;
  const ownerEmail = `fix-owner-${stamp}@example.test`,
    adminEmail = `fix-admin-${stamp}@example.test`,
    secondEmail = `fix-second-${stamp}@example.test`;
  let rid = 0,
    orderId = "";
  try {
    await account(owner, ownerEmail, "Fix Owner", "RESTAURANT_OWNER");
    await account(admin, adminEmail, "Fix Reviewer");
    await account(
      customer,
      `fix-customer-${stamp}@example.test`,
      "Fix Customer",
    );
    await account(second, secondEmail, "Fix Second");
    sql(`UPDATE users SET role='ADMIN' WHERE email='${adminEmail}'`);
    expect(
      (
        await change(admin.request, "/auth/login", {
          email: adminEmail,
          password,
          role: "ADMIN",
        })
      ).ok(),
    ).toBe(true);
    const profile = {
      name: `FIX Kitchen ${stamp}`,
      description: "Synthetic regression kitchen",
      cuisine: "Indian",
      city: "Pune",
      address: "42 Test Street",
      phone: "9876543210",
      imageUrl: "/images/biryani.jpg",
      openingTime: "10:00",
      closingTime: "23:00",
      allDay: true,
      openDays: "1,2,3,4,5,6,7",
      acceptingOrders: true,
    };
    const created = await change(owner.request, "/owner/restaurants", profile);
    expect(created.ok()).toBe(true);
    rid = (await created.json()).id;
    const csrf = await (await owner.request.get("/api/v1/auth/csrf")).json();
    const uploaded = await owner.request.post(
      `/api/v1/owner/restaurants/${rid}/documents`,
      {
        headers: { [csrf.headerName]: csrf.token },
        multipart: {
          fssaiNumber: "12345678901234",
          file: {
            name: "SYNTHETIC-regression-not-a-licence.pdf",
            mimeType: "application/pdf",
            buffer: Buffer.from("%PDF-1.4\n% SYNTHETIC TEST ONLY\n%%EOF"),
          },
        },
      },
    );
    expect(uploaded.ok()).toBe(true);
    const doc = (await uploaded.json()).id;
    expect(
      (await change(owner.request, `/owner/restaurants/${rid}/submit`)).ok(),
    ).toBe(true);
    expect((await admin.request.get(`/api/v1/documents/${doc}`)).ok()).toBe(
      true,
    );
    expect(
      (
        await change(admin.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "Synthetic review",
        })
      ).ok(),
    ).toBe(true);
    const category = (
      await (await customer.request.get("/api/v1/catalog/categories")).json()
    )[0].id;
    const dish = {
      name: `FIX Dish ${stamp}`,
      description: "Regression portions",
      categoryId: category,
      imageUrl: "/images/paneer.jpg",
      price: 199.5,
      stock: 20,
      vegetarian: true,
      archived: false,
    };
    const pid = (
      await (
        await change(owner.request, `/owner/restaurants/${rid}/products`, dish)
      ).json()
    ).id;
    const address = (
      await (
        await change(customer.request, "/account/addresses", {
          label: "Private A",
          line: `PRIVATE ADDRESS A ${stamp}`,
          city: "Pune",
          pincode: "411001",
          phone: "9876543210",
          isDefault: true,
        })
      ).json()
    ).id;
    expect(
      (
        await change(customer.request, `/cart/${pid}`, { quantity: 2 }, "PUT")
      ).ok(),
    ).toBe(true);
    const page = await customer.newPage();
    await page.goto("/cart");
    await expect(page.getByText("₹199.50 each", { exact: true })).toBeVisible();
    await expect(page.locator(".cart-row > strong")).toHaveText("₹399.00");
    expect(
      (
        await change(
          owner.request,
          `/owner/restaurants/${rid}/products/${pid}`,
          undefined,
          "DELETE",
        )
      ).ok(),
    ).toBe(true);
    await page.reload();
    await page
      .getByRole("button", { name: `Remove one ${dish.name}`, exact: true })
      .click();
    await expect(
      page.getByRole("link", { name: "Bag with 1 items" }),
    ).toBeVisible();
    await page
      .getByRole("button", {
        name: `Remove ${dish.name} from bag`,
        exact: true,
      })
      .click();
    await expect(
      page.getByRole("link", { name: "Bag with 0 items" }),
    ).toBeVisible();
    expect(
      (
        await change(
          owner.request,
          `/owner/restaurants/${rid}/products/${pid}`,
          dish,
          "PUT",
        )
      ).ok(),
    ).toBe(true);
    const gid = (
      await (
        await change(customer.request, "/groups", {
          restaurantId: rid,
          name: `FIX Group ${stamp}`,
          minutes: 30,
        })
      ).json()
    ).id;
    expect(
      (
        await change(
          customer.request,
          `/groups/${gid}/items/${pid}`,
          { quantity: 2 },
          "PUT",
        )
      ).ok(),
    ).toBe(true);
    expect(
      (
        await change(customer.request, `/groups/${gid}/status`, {
          status: "LOCKED",
        })
      ).ok(),
    ).toBe(true);
    const order = await change(customer.request, `/groups/${gid}/checkout`, {
      addressId: address,
    });
    expect(order.ok()).toBe(true);
    orderId = (await order.json()).id;
    expect(
      (
        await change(
          owner.request,
          `/owner/restaurants/${rid}/products/${pid}`,
          { ...dish, name: "Repriced dish", price: 299.5 },
          "PUT",
        )
      ).ok(),
    ).toBe(true);
    await page.goto(`/groups/${gid}`);
    await expect(
      page.getByText(`2 × ${dish.name}`, { exact: true }),
    ).toBeVisible();
    await expect(page.getByText("₹438.00", { exact: true })).toBeVisible();
    const before = (
      await (await owner.request.get("/api/v1/owner/restaurants")).json()
    )[0];
    expect(
      (
        await change(
          owner.request,
          `/owner/restaurants/${rid}`,
          {
            ...profile,
            name: `FIX Renamed Kitchen ${stamp}`,
            address: "New business location",
          },
          "PUT",
        )
      ).ok(),
    ).toBe(true);
    expect(
      (
        await customer.request.get(`/api/v1/catalog/restaurants/${rid}`)
      ).status(),
    ).toBe(404);
    expect(
      (await change(owner.request, `/owner/restaurants/${rid}/submit`)).ok(),
    ).toBe(true);
    expect(
      (
        await change(admin.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "Stale",
          profileVersion: before.profile_version,
        })
      ).status(),
    ).toBe(400);
    expect(
      (
        await change(admin.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "Not inspected new identity",
        })
      ).status(),
    ).toBe(400);
    await admin.request.get(`/api/v1/documents/${doc}`);
    expect(
      (
        await change(admin.request, `/admin/restaurants/${rid}/review`, {
          status: "APPROVED",
          note: "New identity reviewed",
        })
      ).ok(),
    ).toBe(true);
    const ownerPage = await owner.newPage();
    await ownerPage.goto("/partner");
    await ownerPage
      .getByRole("combobox", { name: "Order status", exact: true })
      .selectOption("ACTIVE");
    await expect(
      ownerPage.getByText("1 matching orders", { exact: true }),
    ).toBeVisible();
    await ownerPage
      .getByLabel("Search orders", { exact: true })
      .fill("no-match");
    await expect(
      ownerPage.getByText("0 matching orders", { exact: true }),
    ).toBeVisible();
    await ownerPage.setViewportSize({ width: 390, height: 844 });
    await ownerPage.screenshot({
      path: "test-results/fixed-owner-mobile.png",
      fullPage: true,
    });
    expect(
      await ownerPage.evaluate(() => ({
        width: document.documentElement.scrollWidth,
        viewport: innerWidth,
      })),
    ).toEqual({ width: 390, viewport: 390 });
    // Valid invitation survives selecting the owner role.
    const openGroup = (
      await (
        await change(customer.request, "/groups", {
          restaurantId: rid,
          name: `FIX Invite ${stamp}`,
          minutes: 30,
        })
      ).json()
    ).id;
    const token = (
      await (
        await change(customer.request, `/groups/${openGroup}/invite`)
      ).json()
    ).token;
    const invited = await guest.newPage();
    await invited.goto(`/groups/join#token=${token}`);
    await invited.getByRole("link", { name: "Log in to join" }).click();
    await invited
      .getByRole("link", { name: "Restaurant Owner Login", exact: true })
      .click();
    await invited.getByLabel("Email address").fill(ownerEmail);
    await invited.getByLabel("Password", { exact: true }).fill(password);
    await invited.getByRole("button", { name: "Log in", exact: true }).click();
    await expect(invited).toHaveURL(new RegExp(`/groups/join#token=${token}$`));
    await invited
      .getByRole("button", { name: "Join group order", exact: true })
      .click();
    await expect(invited).toHaveURL(new RegExp(`/groups/${openGroup}$`));
    // Same SPA and failed address refresh: B must never render A's address.
    await page.goto("/account");
    await expect(
      page.getByText(`PRIVATE ADDRESS A ${stamp}`, { exact: false }),
    ).toBeVisible();
    await page.getByRole("button", { name: "Log out", exact: true }).click();
    await expect(page).toHaveURL(/\/login$/);
    await page.getByLabel("Email address").fill(secondEmail);
    await page.getByLabel("Password", { exact: true }).fill(password);
    await page.route("**/api/v1/account/addresses", (route) =>
      route.abort("failed"),
    );
    await page.getByRole("button", { name: "Log in", exact: true }).click();
    await expect(page).toHaveURL(/\/account$/);
    await expect(page.getByRole("alert")).toContainText("Failed to fetch");
    await expect(
      page.getByText(`PRIVATE ADDRESS A ${stamp}`, { exact: false }),
    ).toHaveCount(0);
    await page.screenshot({
      path: "test-results/fixed-account-isolation.png",
      fullPage: true,
    });
    // An owner logout cannot leave a cached dashboard visible to a guest.
    await ownerPage.locator(".account-link").click();
    await ownerPage
      .getByRole("button", { name: "Log out", exact: true })
      .click();
    await ownerPage
      .getByRole("link", { name: "Restaurant partners", exact: true })
      .click();
    await expect(
      ownerPage.getByRole("heading", { name: "Manage your kitchen." }),
    ).toHaveCount(0);
  } finally {
    sql(
      `UPDATE users SET role='CUSTOMER',auth_version=auth_version+1 WHERE email='${adminEmail}'; DELETE FROM spring_session WHERE principal_name='${adminEmail}'`,
    );
    if (rid) {
      // UI owner logout ends that session; only mutate this test fixture through the operator connection.
      sql(
        `UPDATE restaurants SET status='SUSPENDED',review_note='Synthetic regression completed' WHERE id=${rid} AND name LIKE 'FIX %'`,
      );
    }
    if (orderId) {
      // Restore only the synthetic owner's session so its synthetic order can be cancelled normally.
      await change(owner.request, "/auth/login", {
        email: ownerEmail,
        password,
        role: "RESTAURANT_OWNER",
      });
      await change(
        owner.request,
        `/owner/restaurants/${rid}/orders/${orderId}/status`,
        { status: "CANCELLED" },
      );
    }

    await Promise.all(contexts.map((c) => c.close()));
  }
});
