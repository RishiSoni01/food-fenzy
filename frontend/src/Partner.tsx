import { sessionKey } from "./session";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { Store, Utensils, ClipboardCheck } from "lucide-react";
import { api, type Restaurant } from "./api";
import { ErrorBox, Notice, useUser } from "./App";
import OwnerDashboard from "./OwnerDashboard";
import { RestaurantForm } from "./RestaurantForms";

export default function Partner() {
  const user = useUser();
  const q = useQuery({
    queryKey: sessionKey("my-restaurants"),
    queryFn: () => api<Restaurant[]>("/owner/restaurants"),
    enabled: user?.role === "RESTAURANT_OWNER",
    refetchInterval: 15000,
  });
  const r = q.data?.[0];
  if (user && user.role !== "RESTAURANT_OWNER")
    return (
      <section className="section narrow">
        <h1>Restaurant owner access</h1>
        <Notice>
          Use a restaurant owner account to register and manage a kitchen. Your
          current account remains unchanged.
        </Notice>
        <Link className="button" to="/signup?role=RESTAURANT_OWNER">
          Register an owner account
        </Link>
      </section>
    );
  if (r)
    return (
      <>
        <section className="section partner-status">
          <span className="eyebrow">RESTAURANT PARTNER</span>
          <div className="section-top">
            <div>
              <h1>{r.name}</h1>
              <p className="muted">
                {r.city} · {r.cuisine}
              </p>
            </div>
            <span className="status">{r.status}</span>
          </div>
          {r.status !== "APPROVED" && (
            <Notice>
              {r.status === "DRAFT"
                ? "Your details are saved. Upload your FSSAI document and submit your application below."
                : r.status === "PENDING"
                  ? "Your application is awaiting approval. Prepare your menu now; customers can order after approval."
                  : r.status === "REJECTED"
                    ? "Please update your restaurant settings and resubmit your application."
                    : "Your restaurant is suspended. New orders are paused. You can still fulfil existing orders."}
              {r.review_note && (
                <p>
                  <strong>Review note:</strong> {r.review_note}
                </p>
              )}
            </Notice>
          )}
          {r.status === "APPROVED" && (
            <Link className="text-link" to={`/restaurants/${r.id}`}>
              View your restaurant
            </Link>
          )}
        </section>
        <OwnerDashboard restaurant={r} />
      </>
    );
  return (
    <section className="section narrow">
      <span className="eyebrow">GROW WITH FOOD FENZY</span>
      <h1>
        A new home for
        <br />
        your <em>good food.</em>
      </h1>
      <p className="muted">
        Reach hungry neighbours, keep your menu fresh, and run your kitchen from
        one dashboard.
      </p>
      <div className="partner-steps">
        <span>
          <Store />
          Register your kitchen
        </span>
        <span>
          <ClipboardCheck />
          Get approved
        </span>
        <span>
          <Utensils />
          Start serving
        </span>
      </div>
      <ErrorBox error={q.error} />
      {!user ? (
        <Notice>
          <Link
            className="text-link"
            to="/login?role=RESTAURANT_OWNER"
            state={{ from: "/partner" }}
          >
            Log in
          </Link>{" "}
          or{" "}
          <Link
            className="text-link"
            to="/signup?role=RESTAURANT_OWNER"
            state={{ from: "/partner" }}
          >
            verify your email and create an account
          </Link>{" "}
          to apply as a restaurant owner.
        </Notice>
      ) : q.isPending ? (
        <Notice>Loading your restaurant…</Notice>
      ) : (
        <RestaurantForm />
      )}
    </section>
  );
}
