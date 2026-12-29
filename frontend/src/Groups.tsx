import { PaymentChoice } from "./Payment";
import { sessionKey } from "./session";
import { useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Users, Clock, Link as LinkIcon, LockKeyhole } from "lucide-react";
import { api, money, paise, type Group, type Address, type Order } from "./api";
import {
  AddressForm,
  ErrorBox,
  MenuPage,
  Notice,
  useAction,
  useUser,
} from "./App";

export default function Groups() {
  const q = useQuery({
    queryKey: sessionKey("groups"),
    queryFn: () => api<Group[]>("/groups"),
    refetchInterval: 10000,
  });
  return (
    <section className="section narrow">
      <span className="eyebrow">A TABLE FOR EVERYONE</span>
      <h1>
        Good food.
        <br />
        <em>Great company.</em>
      </h1>
      <p className="muted">
        One restaurant. Everyone’s favourites. One order, paid by the host.
      </p>
      <Link to="/restaurants" className="button">
        <Users size={18} />
        Choose a restaurant
      </Link>
      <h2 className="group-list-title">Your group orders</h2>
      <ErrorBox error={q.error} />
      {q.isPending && <Notice>Loading your groups…</Notice>}
      {q.data?.length === 0 && (
        <Notice>
          No groups yet. Open a restaurant and choose “Start a group order”, or
          join through a friend’s invitation.
        </Notice>
      )}
      {q.data?.map((g) => (
        <Link className="group-list-card" key={g.id} to={`/groups/${g.id}`}>
          <div>
            <h3>{g.name}</h3>
            <p>{g.restaurant_name}</p>
            <small>Choices close {new Date(g.deadline).toLocaleString()}</small>
          </div>
          <span className="status">{g.status}</span>
        </Link>
      ))}
    </section>
  );
}
export function JoinGroup() {
  const loc = useLocation();
  const nav = useNavigate();
  const a = useAction();
  const user = useUser();
  const token = new URLSearchParams(loc.hash.slice(1)).get("token");
  return (
    <section className="section narrow">
      <span className="eyebrow">YOU’RE INVITED</span>
      <h1>
        There’s a place
        <br />
        at the <em>table.</em>
      </h1>
      <p>
        Join your friend’s group, add your favourite dishes, and let the host
        take care of checkout.
      </p>
      <p className="muted">
        Your name and dish choices will be visible to the group. Your delivery
        address and email stay private.
      </p>
      {!token ? (
        <Notice>
          This invitation is missing its link. Ask your host for a fresh
          invitation.
        </Notice>
      ) : !user ? (
        <Notice>
          <Link
            to="/login"
            state={{ from: loc.pathname + loc.hash }}
            className="text-link"
          >
            Log in to join
          </Link>
          . If you’re new, verify your email and create an account, then reopen
          this invitation.
        </Notice>
      ) : (
        <button
          className="button"
          disabled={a.busy}
          onClick={() =>
            a.run(async () => {
              const g = await api<{ id: string }>("/groups/join", "POST", {
                token,
              });
              nav(`/groups/${g.id}`, { replace: true });
            })
          }
        >
          Join group order
        </button>
      )}
      <ErrorBox error={a.error} />
    </section>
  );
}
export function GroupPage() {
  const { id } = useParams();
  const user = useUser()!;
  const a = useAction();
  const nav = useNavigate();
  const [paymentMethod, setPaymentMethod] = useState("COD");
  const [paymentKey] = useState(() => crypto.randomUUID());
  const [invite, setInvite] = useState("");
  const [copied, setCopied] = useState(false);
  const [address, setAddress] = useState("");
  const q = useQuery({
    queryKey: sessionKey("group", id),
    queryFn: () => api<Group>("/groups/" + id),
    refetchInterval: 3000,
  });
  const g = q.data;
  const addresses = useQuery({
    queryKey: sessionKey("addresses"),
    queryFn: () => api<Address[]>("/account/addresses"),
    enabled: !!g?.is_host,
  });
  const subtotal =
    g?.subtotal ??
    (g?.items.reduce((n, i) => n + paise(i.price) * i.quantity, 0) || 0) / 100;
  const fee = g?.delivery_fee ?? (subtotal >= 499 ? 0 : 39);
  return (
    <>
      <section className="section group-page">
        <Link className="text-link" to="/groups">
          Your groups
        </Link>
        <ErrorBox error={q.error || a.error} />
        {q.isPending && <Notice>Gathering your group…</Notice>}
        {g && (
          <>
            <div className="section-top group-title">
              <div>
                <span className="eyebrow">THE MORE, THE TASTIER</span>
                <h1>{g.name}</h1>
                <Link
                  className="text-link"
                  to={`/restaurants/${g.restaurant_id}`}
                >
                  {g.restaurant_name}
                </Link>
              </div>
              <span className="status">
                {g.status === "OPEN" && !g.can_edit
                  ? "DEADLINE REACHED"
                  : g.status.replaceAll("_", " ")}
              </span>
            </div>
            <div className="group-info">
              <span>
                <Users size={18} />
                {g.members.length} / 30 people
              </span>
              <span>
                <Clock size={18} />
                Choices close {new Date(g.deadline).toLocaleString()}
              </span>
              <span>
                <LockKeyhole size={18} />
                {g.is_host
                  ? "You’re the host · you pay for the group"
                  : "The host places and pays for the order"}
              </span>
            </div>
            <div className="member-chips">
              {g.members.map((m) => (
                <span key={m.id}>
                  {m.name}
                  {m.id === user.id ? " (you)" : ""}
                </span>
              ))}
            </div>
            {g.is_host && g.can_edit && (
              <div className="invite-panel">
                <div>
                  <h3>Bring your people.</h3>
                  <p>
                    Share an invitation with friends. Creating a new link
                    replaces the previous one.
                  </p>
                </div>
                <button
                  className="secondary"
                  disabled={a.busy}
                  onClick={() =>
                    a.run(async () => {
                      const result = await api<{ token: string }>(
                        `/groups/${id}/invite`,
                        "POST",
                      );
                      setInvite(
                        `${location.origin}/groups/join#token=${result.token}`,
                      );
                      setCopied(false);
                    })
                  }
                >
                  <LinkIcon size={17} />
                  {invite ? "Replace invite link" : "Create invite link"}
                </button>
                {invite && (
                  <div className="invite-link">
                    <label>
                      Invitation link
                      <input
                        value={invite}
                        readOnly
                        onFocus={(e) => e.target.select()}
                      />
                    </label>
                    <button
                      className="button"
                      onClick={() =>
                        a.run(async () => {
                          await navigator.clipboard.writeText(invite);
                          setCopied(true);
                        })
                      }
                    >
                      {copied ? "Copied" : "Copy link"}
                    </button>
                  </div>
                )}
              </div>
            )}
            {g.status === "ORDERED" && (
              <Notice>
                Your group order has been placed. Current status:{" "}
                <strong>{g.order_status?.replaceAll("_", " ")}</strong>.
                {g.is_host && (
                  <p>
                    <Link className="text-link" to={`/orders/${g.order_id}`}>
                      View delivery and order details
                    </Link>
                  </p>
                )}
              </Notice>
            )}
            {g.status === "PAYMENT_PENDING" && (
              <Notice>
                The host is completing payment. Choices remain locked until
                payment finishes or the reservation is cancelled.
                {g.is_host && g.pending_order_id && (
                  <p>
                    <Link
                      className="text-link"
                      to={`/orders/${g.pending_order_id}`}
                    >
                      Continue payment or cancel reservation
                    </Link>
                  </p>
                )}
              </Notice>
            )}
            {g.status === "CANCELLED" && (
              <Notice>This group was cancelled. No order was placed.</Notice>
            )}
            {!g.can_edit &&
              !["ORDERED", "CANCELLED", "PAYMENT_PENDING"].includes(
                g.status,
              ) && (
                <Notice>
                  {g.status === "LOCKED"
                    ? "Choices are locked. The host can now place the order."
                    : "The deadline has passed. Choices are closed; the host can lock and place the order."}
                </Notice>
              )}
            <div className="checkout-grid">
              <div>
                <h2>Everyone’s picks</h2>
                {!g.items.length && (
                  <Notice>
                    The table is empty. Add your first dish from the menu below.
                  </Notice>
                )}
                {g.members
                  .filter((m) => g.items.some((i) => i.user_id === m.id))
                  .map((m) => (
                    <div className="group-member-items" key={m.id}>
                      <h3>
                        {m.name}
                        {m.id === user.id ? " · Your picks" : ""}
                      </h3>
                      {g.items
                        .filter((i) => i.user_id === m.id)
                        .map((i) => (
                          <div className="group-item" key={i.product_id}>
                            <span>
                              {i.quantity} × {i.name}
                              {i.archived && (
                                <small className="field-error">
                                  This dish is unavailable
                                </small>
                              )}
                            </span>
                            <strong>
                              {money((paise(i.price) * i.quantity) / 100)}
                            </strong>
                            {m.id === user.id && g.can_edit && (
                              <button
                                className="text-link"
                                disabled={a.busy}
                                onClick={() =>
                                  a.run(() =>
                                    api(
                                      `/groups/${id}/items/${i.product_id}`,
                                      "PUT",
                                      { quantity: 0 },
                                    ),
                                  )
                                }
                                aria-label={`Remove ${i.name} from group`}
                              >
                                Remove
                              </button>
                            )}
                          </div>
                        ))}
                    </div>
                  ))}
              </div>
              <aside className="order-summary">
                <h2>One delicious order.</h2>
                <div>
                  <span>Food subtotal</span>
                  <strong>{money(subtotal)}</strong>
                </div>
                <div>
                  <span>Delivery</span>
                  <span>
                    {subtotal === 0 ? "—" : fee ? money(fee) : "On us"}
                  </span>
                </div>
                <div className="total">
                  <strong>Total</strong>
                  <strong>
                    {money(g?.total ?? subtotal + (subtotal ? fee : 0))}
                  </strong>
                </div>
                <p>One payment · paid by the host</p>
                <small>
                  Prices and stock are checked at checkout. Adding dishes does
                  not reserve portions. Your personal bag stays separate.
                </small>
                {g.is_host && ["OPEN", "LOCKED"].includes(g.status) && (
                  <>
                    <div className="actions">
                      {g.status === "OPEN" ? (
                        <button
                          className="button full"
                          disabled={a.busy || !g.items.length}
                          onClick={() =>
                            a.run(() =>
                              api(`/groups/${id}/status`, "POST", {
                                status: "LOCKED",
                              }),
                            )
                          }
                        >
                          Lock choices
                        </button>
                      ) : g.can_edit ||
                        new Date(g.deadline).getTime() > Date.now() ? (
                        <button
                          className="secondary full"
                          disabled={a.busy}
                          onClick={() =>
                            a.run(() =>
                              api(`/groups/${id}/status`, "POST", {
                                status: "OPEN",
                              }),
                            )
                          }
                        >
                          Reopen choices
                        </button>
                      ) : null}
                    </div>
                    {g.status === "LOCKED" && (
                      <>
                        <ErrorBox error={addresses.error} />
                        <label>
                          Delivery address
                          <select
                            value={
                              address ||
                              String(
                                addresses.data?.find((x) => x.is_default)?.id ||
                                  "",
                              )
                            }
                            onChange={(e) => setAddress(e.target.value)}
                          >
                            <option value="">Select an address</option>
                            {addresses.data?.map((x) => (
                              <option key={x.id} value={x.id}>
                                {x.label} · {x.line}, {x.city}
                              </option>
                            ))}
                          </select>
                        </label>
                        <PaymentChoice
                          value={paymentMethod}
                          onChange={setPaymentMethod}
                          disabled={a.busy}
                        />
                        <button
                          className="button full"
                          disabled={a.busy || !g.items.length}
                          onClick={() =>
                            a.run(async () => {
                              const addressId = Number(
                                address ||
                                  addresses.data?.find((x) => x.is_default)?.id,
                              );
                              if (!addressId)
                                throw new Error(
                                  "Add and select a delivery address first.",
                                );
                              const o = await api<Order>(
                                paymentMethod === "ONLINE"
                                  ? "/payments"
                                  : `/groups/${id}/checkout`,
                                "POST",
                                paymentMethod === "ONLINE"
                                  ? {
                                      addressId,
                                      groupId: id,
                                      idempotencyKey: paymentKey,
                                    }
                                  : { addressId },
                              );
                              nav(`/orders/${o.id}`);
                            })
                          }
                        >
                          {paymentMethod === "ONLINE"
                            ? "Continue to group payment"
                            : "Place group order"}
                        </button>
                      </>
                    )}
                    <details>
                      <summary>Cancel this group</summary>
                      <p>
                        Everyone’s choices will close. No order will be placed.
                      </p>
                      <button
                        className="secondary"
                        disabled={a.busy}
                        onClick={() =>
                          a.run(() =>
                            api(`/groups/${id}/status`, "POST", {
                              status: "CANCELLED",
                            }),
                          )
                        }
                      >
                        Confirm group cancellation
                      </button>
                    </details>
                  </>
                )}
              </aside>
            </div>
            {g.is_host && g.status === "LOCKED" && (
              <div className="narrow">
                <AddressForm />
              </div>
            )}
          </>
        )}
      </section>
      {g?.can_edit && <MenuPage restaurantId={g.restaurant_id} group={g} />}
    </>
  );
}
