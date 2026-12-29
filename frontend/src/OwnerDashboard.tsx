import { sessionKey } from "./session";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api, money, type Restaurant, type Order, type Category } from "./api";
import { ErrorBox, Notice, useAction } from "./App";
import { RestaurantForm } from "./RestaurantForms";
import { DocumentsPanel } from "./DocumentsPanel";
interface OwnerProduct {
  restaurant_id: number;
  restaurant_name?: string;
  id: number;
  name: string;
  description: string;
  price: number;
  category_id: number;
  image_url: string;
  vegetarian: boolean;
  stock: number;
  archived: boolean;
}

export default function OwnerDashboard({
  restaurant,
}: {
  restaurant: Restaurant;
}) {
  const base = `/owner/restaurants/${restaurant.id}`;
  const [tab, setTab] = useState(
      restaurant.status === "DRAFT" ||
        restaurant.status === "REJECTED" ||
        !restaurant.current_document_id
        ? "Documents"
        : "Orders",
    ),
    [selected, setSelected] = useState("");
  const [editing, setEditing] = useState<OwnerProduct | null>(null),
    [showForm, setShowForm] = useState(false);
  const [orderPage, setOrderPage] = useState(0);
  const [orderStatus, setOrderStatus] = useState("ALL");
  const [orderSearch, setOrderSearch] = useState("");
  const a = useAction();
  const metrics = useQuery({
    queryKey: sessionKey("owner-metrics", base),
    queryFn: () => api<Record<string, number>>(base + "/metrics"),
    refetchInterval: 15000,
  });
  const orders = useQuery({
    queryKey: sessionKey(
      "owner-orders",
      base,
      orderPage,
      orderStatus,
      orderSearch,
    ),
    queryFn: () =>
      api<{ items: Order[]; total: number; pages: number }>(
        base +
          `/orders?page=${orderPage}&size=25&status=${orderStatus}&search=${encodeURIComponent(orderSearch)}`,
      ),
    refetchInterval: 15000,
  });
  const products = useQuery({
    queryKey: sessionKey("owner-products", base),
    queryFn: () => api<OwnerProduct[]>(base + "/products"),
  });
  const cats = useQuery({
    queryKey: ["categories"],
    queryFn: () => api<Category[]>("/catalog/categories"),
  });
  const detail = useQuery({
    queryKey: sessionKey("owner-order", base, selected),
    queryFn: () => api<Order>(base + "/orders/" + selected),
    enabled: !!selected,
    refetchInterval: 15000,
  });
  return (
    <section className="section owner-dashboard">
      <span className="eyebrow">YOUR RESTAURANT, YOUR WORKSPACE</span>
      <h2>Manage your kitchen.</h2>
      <div className="metrics">
        {["orders", "active", "collected", "pending"].map((k) => (
          <div key={k}>
            <span>
              {
                {
                  orders: "Total orders",
                  active: "Active orders",
                  collected: "Payments received",
                  pending: "Unpaid orders",
                }[k]
              }
            </span>
            <strong>
              {metrics.data
                ? k === "collected" || k === "pending"
                  ? money(metrics.data[k])
                  : metrics.data[k]
                : "—"}
            </strong>
          </div>
        ))}
      </div>
      <div className="chips">
        {["Orders", "Menu", "Documents", "Settings"].map((t) => (
          <button
            key={t}
            className={tab === t ? "active" : ""}
            onClick={() => setTab(t)}
          >
            {t}
          </button>
        ))}
      </div>
      <ErrorBox
        error={
          a.error ||
          metrics.error ||
          orders.error ||
          products.error ||
          detail.error ||
          cats.error
        }
      />
      {tab === "Documents" && <DocumentsPanel restaurant={restaurant} />}
      {tab === "Settings" && <RestaurantForm restaurant={restaurant} />}
      {tab === "Orders" && (
        <>
          <div className="filters">
            <label>
              Order status
              <select
                value={orderStatus}
                onChange={(e) => {
                  setOrderStatus(e.target.value);
                  setOrderPage(0);
                }}
              >
                {[
                  "ALL",
                  "ACTIVE",
                  "PLACED",
                  "CONFIRMED",
                  "PREPARING",
                  "OUT_FOR_DELIVERY",
                  "DELIVERED",
                  "CANCELLED",
                ].map((status) => (
                  <option key={status} value={status}>
                    {status.replaceAll("_", " ")}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Search orders
              <input
                maxLength={100}
                placeholder="Order ID or customer name"
                value={orderSearch}
                onChange={(e) => {
                  setOrderSearch(e.target.value);
                  setOrderPage(0);
                }}
              />
            </label>
          </div>
          {orders.isPending && <Notice>Loading orders…</Notice>}
          {orders.data && <p>{orders.data.total} matching orders</p>}
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Order</th>
                  <th>Customer</th>
                  <th>Status</th>
                  <th>Total</th>
                  <th>Payment</th>
                  <th>Details</th>
                </tr>
              </thead>
              <tbody>
                {orders.data?.items.map((o) => (
                  <tr key={o.id}>
                    <td>#{o.id.slice(0, 8)}</td>
                    <td>
                      {o.customer}
                      <small className="table-caption">
                        {o.restaurant_name}
                      </small>
                    </td>
                    <td>{o.status}</td>
                    <td>{money(o.total)}</td>
                    <td>
                      {o.payment_method === "ONLINE" ? "Online" : "COD"} ·{" "}
                      {o.payment_status}
                    </td>
                    <td>
                      <button
                        className="text-link"
                        onClick={() => setSelected(o.id)}
                      >
                        Open
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {orders.data?.items.length === 0 && (
            <Notice>No orders yet. New orders will appear here.</Notice>
          )}
          <div className="pagination">
            <button
              disabled={orderPage === 0 || orders.isFetching}
              onClick={() => setOrderPage((p) => p - 1)}
            >
              Previous orders
            </button>
            <span>
              Page {orderPage + 1} of {Math.max(1, orders.data?.pages ?? 1)}
            </span>
            <button
              disabled={
                orders.isFetching ||
                !orders.data ||
                orderPage + 1 >= orders.data.pages
              }
              onClick={() => setOrderPage((p) => p + 1)}
            >
              Next orders
            </button>
          </div>
          {detail.data && (
            <div className="admin-panel">
              <h2>Order #{selected.slice(0, 8)}</h2>
              <p>{detail.data.address_snapshot}</p>
              <p>
                {detail.data.payment_method === "ONLINE"
                  ? "Online payment"
                  : "Cash on Delivery"}{" "}
                · {detail.data.payment_status}
              </p>
              {detail.data.payment?.refund_status && (
                <p>Refund: {detail.data.payment.refund_status}</p>
              )}
              {detail.data.items?.map((i, n) => (
                <p key={n}>
                  {i.quantity} × {i.name} · {money(i.unit_price * i.quantity)}
                </p>
              ))}
              <div className="actions">
                {[
                  "CONFIRMED",
                  "PREPARING",
                  "OUT_FOR_DELIVERY",
                  "DELIVERED",
                  "CANCELLED",
                ]
                  .filter((s) =>
                    s === "CANCELLED"
                      ? ["PLACED", "CONFIRMED"].includes(detail.data!.status)
                      : [
                          "PLACED",
                          "CONFIRMED",
                          "PREPARING",
                          "OUT_FOR_DELIVERY",
                        ].indexOf(detail.data!.status) ===
                        [
                          "CONFIRMED",
                          "PREPARING",
                          "OUT_FOR_DELIVERY",
                          "DELIVERED",
                        ].indexOf(s),
                  )
                  .map((s) => (
                    <button
                      key={s}
                      className="secondary"
                      disabled={a.busy}
                      onClick={() =>
                        a.run(() =>
                          api(
                            base + "/orders/" + selected + "/status",
                            "POST",
                            {
                              status: s,
                            },
                          ),
                        )
                      }
                    >
                      {restaurant && s === "CONFIRMED"
                        ? "Accept order"
                        : restaurant && s === "CANCELLED"
                          ? "Reject / cancel order"
                          : s.replaceAll("_", " ")}
                    </button>
                  ))}
                {detail.data.payment_method === "COD" &&
                  detail.data.status === "DELIVERED" &&
                  detail.data.payment_status !== "PAID" && (
                    <button
                      className="button"
                      onClick={() =>
                        a.run(() =>
                          api(
                            base + "/orders/" + selected + "/collect",
                            "POST",
                          ),
                        )
                      }
                    >
                      Record cash collected
                    </button>
                  )}
              </div>
            </div>
          )}
        </>
      )}
      {tab === "Menu" && (
        <>
          <button
            className="button"
            onClick={() => {
              setEditing(null);
              setShowForm(true);
            }}
          >
            Add a dish
          </button>
          {showForm && (
            <form
              key={editing?.id || "new"}
              className="admin-panel"
              onSubmit={(e) => {
                e.preventDefault();
                const f = new FormData(e.currentTarget);
                a.run(async () => {
                  await api(
                    base + "/products" + (editing ? "/" + editing.id : ""),
                    editing ? "PUT" : "POST",
                    {
                      name: f.get("name"),
                      description: f.get("description"),
                      price: Number(f.get("price")),
                      categoryId: Number(f.get("categoryId")),
                      imageUrl: f.get("imageUrl"),
                      vegetarian: f.get("vegetarian") === "on",
                      stock: Number(f.get("stock")),
                      archived: f.get("archived") === "on",
                    },
                  );
                  setShowForm(false);
                });
              }}
            >
              <h2>{editing ? "Edit dish" : "New dish"}</h2>
              <div className="form-grid">
                <label>
                  Name
                  <input
                    name="name"
                    defaultValue={editing?.name}
                    required
                    maxLength={120}
                  />
                </label>
                <label>
                  Category
                  <select name="categoryId" defaultValue={editing?.category_id}>
                    {cats.data?.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Price (INR)
                  <input
                    name="price"
                    type="number"
                    min="0.01"
                    step="0.01"
                    required
                    defaultValue={editing?.price}
                  />
                </label>
                <label>
                  Available portions
                  <input
                    name="stock"
                    type="number"
                    min="0"
                    required
                    defaultValue={editing?.stock || 0}
                  />
                </label>
                <label className="wide">
                  Description
                  <textarea
                    name="description"
                    required
                    maxLength={3000}
                    defaultValue={editing?.description}
                  />
                </label>
                <label className="wide">
                  Image URL
                  <input
                    name="imageUrl"
                    required
                    defaultValue={editing?.image_url || "/images/biryani.jpg"}
                  />
                </label>
              </div>
              <label className="check-label">
                <input
                  type="checkbox"
                  name="vegetarian"
                  defaultChecked={editing?.vegetarian}
                />{" "}
                Vegetarian
              </label>
              <label className="check-label">
                <input
                  type="checkbox"
                  name="archived"
                  defaultChecked={editing?.archived}
                />{" "}
                Archived (hidden from menu)
              </label>
              <div className="actions">
                <button className="button" disabled={a.busy}>
                  Save dish
                </button>
                <button
                  type="button"
                  className="secondary"
                  onClick={() => setShowForm(false)}
                >
                  Close editor
                </button>
              </div>
            </form>
          )}
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Dish</th>
                  <th>Price</th>
                  <th>Portions</th>
                  <th>Visibility</th>
                  <th>Edit</th>
                </tr>
              </thead>
              <tbody>
                {products.data?.map((p) => (
                  <tr key={p.id}>
                    <td>
                      {p.name}
                      <small className="table-caption">
                        {p.restaurant_name}
                      </small>
                    </td>
                    <td>{money(p.price)}</td>
                    <td>{p.stock}</td>
                    <td>{p.archived ? "Archived" : "Published"}</td>
                    <td>
                      <button
                        className="text-link"
                        onClick={() => {
                          setEditing(p);
                          setShowForm(true);
                        }}
                      >
                        Edit
                      </button>
                      {!p.archived && (
                        <button
                          className="text-link archive-dish"
                          disabled={a.busy}
                          onClick={() => {
                            if (
                              window.confirm(
                                `Remove ${p.name} from the menu? Past orders will be kept.`,
                              )
                            )
                              a.run(() =>
                                api(base + "/products/" + p.id, "DELETE"),
                              );
                          }}
                        >
                          Delete dish
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}
