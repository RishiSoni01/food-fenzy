import { describe, it, expect, vi, afterEach } from "vitest";
import { api, ApiError, money } from "./api";
afterEach(() => vi.unstubAllGlobals());
describe("API security boundary", () => {
  it("gets CSRF before a mutation and includes the header", async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ token: "test-csrf", headerName: "X-CSRF-TOKEN" }),
        ),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ id: 1 })));
    vi.stubGlobal("fetch", fetch);
    await api("/orders", "POST", { addressId: 1 });
    expect(fetch.mock.calls[1][1].headers["X-CSRF-TOKEN"]).toBe("test-csrf");
    expect(fetch.mock.calls[1][1].credentials).toBe("same-origin");
  });
  it("surfaces server validation errors", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ detail: "Not found" }), {
          status: 404,
        }),
      ),
    );
    await expect(api("/orders/missing")).rejects.toEqual(
      new ApiError(404, "Not found"),
    );
  });
  it("formats rupees", () => expect(money(289)).toContain("289"));
});
