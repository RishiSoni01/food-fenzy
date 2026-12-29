import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Clock, MapPin, Search, Users, Store } from "lucide-react";
import { api, type Restaurant, type Group } from "./api";
import {
  ErrorBox,
  FoodImage,
  MenuPage,
  Notice,
  useAction,
  useUser,
} from "./App";

const days = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
export function hours(r: Restaurant) {
  const schedule = r.all_day
    ? "Open all day"
    : `${r.opening_time.slice(0, 5)}–${r.closing_time.slice(0, 5)} IST`;
  return (
    schedule +
    " · " +
    (r.open_days === "1,2,3,4,5,6,7"
      ? "Every day"
      : r.open_days
          .split(",")
          .map((d) => days[Number(d) - 1])
          .join(", "))
  );
}
function RestaurantCard({ restaurant: r }: { restaurant: Restaurant }) {
  return (
    <Link to={`/restaurants/${r.id}`} className="restaurant-card">
      <div className="restaurant-photo">
        <FoodImage src={r.image_url} alt={r.name} />
        <span className={`restaurant-badge ${r.open_now ? "" : "closed"}`}>
          {r.open_now ? "Taking orders" : "Closed for now"}
        </span>
      </div>
      <div className="restaurant-copy">
        <span className="eyebrow">
          {r.cuisine}
          {r.is_demo ? " · Demo kitchen" : ""}
        </span>
        <h2>{r.name}</h2>
        <p>{r.description}</p>
        <div className="restaurant-meta">
          <span>
            <MapPin size={15} />
            {r.city}
          </span>
          <span>
            <Clock size={15} />
            {r.all_day
              ? "All day"
              : `${r.opening_time.slice(0, 5)}–${r.closing_time.slice(0, 5)}`}
          </span>
        </div>
      </div>
    </Link>
  );
}
export function RestaurantSpotlight() {
  const q = useQuery({
    queryKey: ["restaurant-spotlight"],
    queryFn: () => api<Restaurant[]>("/catalog/restaurants"),
  });
  return (
    <section className="section restaurant-spotlight">
      <div className="section-top">
        <div>
          <span className="eyebrow">LOCAL KITCHENS. BIG FLAVOURS.</span>
          <h2>Find your kind of kitchen.</h2>
        </div>
        <Link to="/restaurants" className="text-link">
          Explore restaurants
        </Link>
      </div>
      <ErrorBox error={q.error} />
      <div className="restaurant-grid">
        {q.data?.slice(0, 3).map((r) => (
          <RestaurantCard key={r.id} restaurant={r} />
        ))}
      </div>
    </section>
  );
}
export default function Restaurants() {
  const [search, setSearch] = useState("");
  const [city, setCity] = useState("");
  const [open, setOpen] = useState(false);
  const q = useQuery({
    queryKey: ["restaurants", search, city],
    queryFn: () =>
      api<Restaurant[]>(
        `/catalog/restaurants?search=${encodeURIComponent(search)}&city=${encodeURIComponent(city)}`,
      ),
  });
  const items = q.data?.filter((r) => !open || r.open_now);
  return (
    <section className="section">
      <div className="market-heading">
        <div>
          <span className="eyebrow">YOUR NEXT FAVOURITE IS LOCAL</span>
          <h1>
            Many kitchens.
            <br />
            One <em>happy table.</em>
          </h1>
          <p className="muted">
            Find a restaurant, choose your favourites, and make a meal of it.
          </p>
        </div>
        <div className="market-stamp">
          <Store size={34} />
          <span>
            Good food.
            <br />
            Closer to you.
          </span>
        </div>
      </div>
      <div className="filters">
        <label className="search">
          <Search size={18} />
          <input
            aria-label="Search restaurants"
            placeholder="Restaurant or cuisine…"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </label>
        <label className="search">
          <MapPin size={18} />
          <input
            aria-label="Filter by city"
            placeholder="City"
            value={city}
            onChange={(e) => setCity(e.target.value)}
          />
        </label>
        <label className="check-label">
          <input
            type="checkbox"
            checked={open}
            onChange={(e) => setOpen(e.target.checked)}
          />
          Taking orders now
        </label>
      </div>
      <ErrorBox error={q.error} />
      {q.isPending && <Notice>Finding good food…</Notice>}
      {items?.length === 0 && (
        <Notice>No restaurants match. Try a different city or cuisine.</Notice>
      )}
      <div className="restaurant-grid">
        {items?.map((r) => (
          <RestaurantCard key={r.id} restaurant={r} />
        ))}
      </div>
      <div className="partner-banner">
        <div>
          <span className="eyebrow">A PLACE AT OUR TABLE</span>
          <h2>Your kitchen. A whole new crowd.</h2>
          <p>
            Bring your restaurant to Food Fenzy and manage your menu and orders
            in one place.
          </p>
        </div>
        <Link to="/partner" className="button light">
          Register your restaurant
        </Link>
      </div>
    </section>
  );
}
export function RestaurantPage() {
  const { id } = useParams();
  const user = useUser();
  const nav = useNavigate();
  const a = useAction();
  const [show, setShow] = useState(false);
  const q = useQuery({
    queryKey: ["restaurant", id],
    queryFn: () => api<Restaurant>("/catalog/restaurants/" + id),
    refetchInterval: 30000,
  });
  const r = q.data;
  return (
    <>
      <section className="section restaurant-page">
        <Link to="/restaurants" className="text-link">
          All restaurants
        </Link>
        <ErrorBox error={q.error} />
        {q.isPending && <Notice>Opening the kitchen…</Notice>}
        {r && (
          <>
            <div className="restaurant-hero">
              <FoodImage src={r.image_url} alt={r.name} />
              <div>
                <span className="eyebrow">
                  {r.cuisine}
                  {r.is_demo ? " · Demo kitchen" : ""}
                </span>
                <h1>{r.name}</h1>
                <p>{r.description}</p>
                <p className="restaurant-meta">
                  <MapPin size={16} />
                  {r.city} · {r.address}
                </p>
                <p className="muted">
                  <Clock size={15} /> {hours(r)}
                </p>
                <div className="actions">
                  <span className={`status ${r.open_now ? "" : "closed"}`}>
                    {r.open_now ? "Taking orders" : "Closed for now"}
                  </span>
                  <button
                    className="secondary"
                    disabled={!r.open_now}
                    onClick={() =>
                      user
                        ? setShow(!show)
                        : nav("/login", {
                            state: { from: `/restaurants/${id}` },
                          })
                    }
                  >
                    <Users size={18} />
                    Start a group order
                  </button>
                </div>
              </div>
            </div>
            {!r.open_now && (
              <Notice>
                You can browse the menu. Ordering is available during this
                restaurant’s opening hours when its kitchen is accepting orders.
              </Notice>
            )}
            {show && (
              <form
                className="group-start admin-panel"
                onSubmit={(e) => {
                  e.preventDefault();
                  const f = new FormData(e.currentTarget);
                  a.run(async () => {
                    const g = await api<Group>("/groups", "POST", {
                      restaurantId: r.id,
                      name: f.get("name"),
                      minutes: Number(f.get("minutes")),
                    });
                    nav("/groups/" + g.id);
                  });
                }}
              >
                <h2>Good food is better together.</h2>
                <p>
                  Invite up to 30 people. Everyone picks their dishes; you place
                  one order and pay cash on delivery.
                </p>
                <div className="form-grid">
                  <label>
                    Group name
                    <input
                      name="name"
                      required
                      maxLength={100}
                      placeholder="Friday lunch crew"
                    />
                  </label>
                  <label>
                    Time to choose
                    <select name="minutes" defaultValue="30">
                      <option value="15">15 minutes</option>
                      <option value="30">30 minutes</option>
                      <option value="60">1 hour</option>
                      <option value="120">2 hours</option>
                    </select>
                  </label>
                </div>
                <ErrorBox error={a.error} />
                <button className="button" disabled={a.busy}>
                  Create group
                </button>
              </form>
            )}
          </>
        )}
      </section>
      {r && <MenuPage key={r.id} restaurantId={r.id} />}
    </>
  );
}
