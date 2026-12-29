import { QueryObserver } from "@tanstack/react-query";
import { describe, it, expect, vi, afterEach } from "vitest";
import { api, money, paise } from "./api";
import { client, replaceSession, sessionKey } from "./session";
const user = (id: number) => ({
  id,
  name: `User ${id}`,
  email: `${id}@example.test`,
  role: "CUSTOMER" as const,
});
afterEach(() => {
  vi.unstubAllGlobals();
  replaceSession(null);
});
describe("private session boundaries", () => {
  it("notifies the already-mounted identity observer on logout and account change", () => {
    replaceSession(user(1));
    const observer = new QueryObserver(client, {
      queryKey: ["me"],
      enabled: false,
    });
    const unsubscribe = observer.subscribe(() => {});
    replaceSession(null);
    expect(observer.getCurrentResult().data).toBeNull();
    replaceSession(user(2));
    expect(observer.getCurrentResult().data).toEqual(user(2));
    unsubscribe();
  });

  it("clears every private cache and scopes keys to the new account", () => {
    replaceSession(user(1));
    const oldKey = sessionKey("addresses");
    client.setQueryData(oldKey, [{ line: "Private A" }]);
    replaceSession(user(2));
    expect(client.getQueryData(oldKey)).toBeUndefined();
    expect(sessionKey("addresses")).not.toEqual(oldKey);
    expect(client.getQueryData(sessionKey("addresses"))).toBeUndefined();
  });
  it("rejects a late response even when the transport ignores abort", async () => {
    replaceSession(user(1));
    let respond!: (r: Response) => void;
    vi.stubGlobal(
      "fetch",
      vi.fn(
        () =>
          new Promise<Response>((resolve) => {
            respond = resolve;
          }),
      ),
    );
    const result = api("/account/addresses");
    const rejection = expect(result).rejects.toThrow("session changed");
    replaceSession(user(2));
    respond(new Response(JSON.stringify([{ line: "Private A" }])));
    await rejection;
    expect(client.getQueryData(sessionKey("addresses"))).toBeUndefined();
  });
  it("a 401 from a private resource clears identity and personal data", async () => {
    replaceSession(user(1));
    const key = sessionKey("orders");
    client.setQueryData(key, [{ id: "private" }]);
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response('{"detail":"Please log in"}', { status: 401 }),
        ),
    );
    await expect(api("/orders")).rejects.toMatchObject({ status: 401 });
    expect(client.getQueryData(["me"])).toBeNull();
    expect(client.getQueryData(key)).toBeUndefined();
  });
  it("a late 401 from the previous account cannot log out the next account", async () => {
    replaceSession(user(1));
    let respond!: (r: Response) => void;
    vi.stubGlobal(
      "fetch",
      vi.fn(
        () =>
          new Promise<Response>((resolve) => {
            respond = resolve;
          }),
      ),
    );
    const result = api("/orders");
    const rejection = expect(result).rejects.toThrow("session changed");
    replaceSession(user(2));
    respond(new Response("{}", { status: 401 }));
    await rejection;
    expect(client.getQueryData(["me"])).toEqual(user(2));
  });
});
describe("paise and display precision", () => {
  it.each([
    [0.01, "₹0.01"],
    [199.5, "₹199.50"],
    [499, "₹499.00"],
  ])("formats %s exactly", (value, expected) =>
    expect(money(value)).toBe(expected),
  );
  it("adds decimal portions in paise around the delivery threshold", () => {
    expect((paise(199.5) * 2) / 100).toBe(399);
    expect(paise(249.5) * 2).toBe(49900);
    expect(paise(249.49) * 2).toBe(49898);
  });
});
