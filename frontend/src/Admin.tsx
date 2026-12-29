import { sessionKey } from "./session";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api, type Restaurant } from "./api";
import { ErrorBox, Notice, useAction } from "./App";
import { DocumentsPanel } from "./DocumentsPanel";
import { hours } from "./Marketplace";
function Application({ restaurant: r }: { restaurant: Restaurant }) {
  const a = useAction();
  const [note, setNote] = useState("");
  const [viewed, setViewed] = useState("");
  const [checked, setChecked] = useState(false);
  return (
    <article className="admin-panel application">
      <div className="section-top">
        <div>
          <span className="eyebrow">
            {r.cuisine} · {r.city}
          </span>
          <h2>{r.name}</h2>
        </div>
        <span className="status">{r.status}</span>
      </div>
      <p>{r.description}</p>
      <dl className="restaurant-facts">
        <div>
          <dt>Owner</dt>
          <dd>{r.owner_name || "Unassigned demo kitchen"}</dd>
        </div>
        <div>
          <dt>Owner email</dt>
          <dd>{r.owner_email || "—"}</dd>
        </div>
        <div>
          <dt>Restaurant phone</dt>
          <dd>{r.phone}</dd>
        </div>
        <div>
          <dt>Address</dt>
          <dd>{r.address}</dd>
        </div>
        <div>
          <dt>Opening hours</dt>
          <dd>{hours(r)}</dd>
        </div>
        <div>
          <dt>Kitchen availability</dt>
          <dd>
            {r.accepting_orders
              ? "Accepting during opening hours"
              : "Paused by owner"}
          </dd>
        </div>
      </dl>
      <DocumentsPanel restaurant={r} admin onViewed={setViewed} />
      {r.review_note && <Notice>Latest review note: {r.review_note}</Notice>}
      <label>
        Review note
        <textarea
          maxLength={500}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Explain your decision to the restaurant owner."
        />
      </label>
      {["PENDING", "SUSPENDED"].includes(r.status) && !r.is_demo && (
        <label className="check-label">
          <input
            type="checkbox"
            checked={checked}
            onChange={(e) => setChecked(e.target.checked)}
            disabled={
              !r.current_document_id || viewed !== r.current_document_id
            }
          />
          I inspected the current FSSAI document and restaurant details.
        </label>
      )}
      <ErrorBox error={a.error} />
      <div className="actions">
        {["PENDING", "SUSPENDED"].includes(r.status) && (
          <button
            className="button"
            disabled={
              a.busy ||
              r.is_demo ||
              !checked ||
              viewed !== r.current_document_id
            }
            onClick={() =>
              a.run(() =>
                api(`/admin/restaurants/${r.id}/review`, "POST", {
                  status: "APPROVED",
                  note,
                  documentId: r.current_document_id,
                  profileVersion: r.profile_version,
                }),
              )
            }
          >
            {r.status === "SUSPENDED"
              ? "Reactivate restaurant"
              : "Approve restaurant"}
          </button>
        )}
        {r.status === "PENDING" && (
          <button
            className="secondary"
            disabled={a.busy || !note.trim()}
            onClick={() =>
              a.run(() =>
                api(`/admin/restaurants/${r.id}/review`, "POST", {
                  status: "REJECTED",
                  note,
                  documentId: r.current_document_id,
                  profileVersion: r.profile_version,
                }),
              )
            }
          >
            Reject application
          </button>
        )}
        {r.status === "APPROVED" && (
          <button
            className="secondary"
            disabled={a.busy || !note.trim()}
            onClick={() =>
              a.run(() =>
                api(`/admin/restaurants/${r.id}/review`, "POST", {
                  status: "SUSPENDED",
                  note,
                  documentId: r.current_document_id,
                  profileVersion: r.profile_version,
                }),
              )
            }
          >
            Suspend restaurant
          </button>
        )}
      </div>
    </article>
  );
}
export default function Admin() {
  const [search, setSearch] = useState(""),
    [status, setStatus] = useState("PENDING");
  const q = useQuery({
    queryKey: sessionKey("admin-restaurants"),
    queryFn: () => api<Restaurant[]>("/admin/restaurants"),
    refetchInterval: 15000,
  });
  const list = q.data?.filter(
    (r) =>
      (!status || r.status === status) &&
      `${r.name} ${r.city} ${r.owner_name || ""}`
        .toLowerCase()
        .includes(search.toLowerCase()),
  );
  return (
    <section className="section moderation-dashboard">
      <span className="eyebrow">PLATFORM MODERATION</span>
      <h1>Restaurants & applications</h1>
      <p className="muted">
        Review restaurant details and FSSAI documents. Approve applications and
        manage listing status.
      </p>
      <div className="metrics">
        {["PENDING", "APPROVED", "REJECTED", "SUSPENDED"].map((s) => (
          <div key={s}>
            <span>{s.charAt(0) + s.slice(1).toLowerCase()} restaurants</span>
            <strong>
              {q.data?.filter((r) => r.status === s).length ?? "—"}
            </strong>
          </div>
        ))}
      </div>
      <div className="filters">
        <input
          aria-label="Search applications"
          placeholder="Restaurant, owner or city…"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        <select
          aria-label="Application status"
          value={status}
          onChange={(e) => setStatus(e.target.value)}
        >
          <option value="">All restaurants</option>
          {["PENDING", "APPROVED", "REJECTED", "SUSPENDED", "DRAFT"].map(
            (s) => (
              <option key={s}>{s}</option>
            ),
          )}
        </select>
      </div>
      <ErrorBox error={q.error} />
      {q.isPending && <Notice>Loading restaurant applications…</Notice>}
      {list?.length === 0 && <Notice>No restaurants match this filter.</Notice>}
      {list?.map((r) => (
        <Application
          key={`${r.id}-${r.status}-${r.current_document_id}-${r.profile_version}`}
          restaurant={r}
        />
      ))}
    </section>
  );
}
