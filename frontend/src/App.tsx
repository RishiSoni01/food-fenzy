import { PaymentChoice, PaymentPanel } from "./Payment";
import { sessionKey, sessionGeneration } from "./session";
import { useState, createContext, useContext, type ReactNode } from "react";
import {
  Routes,
  Route,
  Link,
  NavLink,
  useNavigate,
  Navigate,
  useParams,
  useLocation,
} from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ShoppingBag,
  Plus,
  Minus,
  Heart,
  Leaf,
  Utensils,
  CookingPot,
  Search,
  Menu as MenuIcon,
  X,
  Check,
  Clock,
  ShieldCheck,
  MapPin,
} from "lucide-react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import {
  api,
  ApiError,
  money,
  paise,
  type User,
  type Product,
  type Category,
  type CartItem,
  type Address,
  type Order,
  type Group,
} from "./api";
import Admin from "./Admin";
import Restaurants, {
  RestaurantPage,
  RestaurantSpotlight,
} from "./Marketplace";
import Partner from "./Partner";
import Groups, { GroupPage, JoinGroup } from "./Groups";
import { useCartChange, CartSwitchDialog } from "./CartSwitch";
const Session = createContext<User | undefined>(undefined);
export const useUser = () => useContext(Session);
export function Notice({ children }: { children: ReactNode }) {
  return (
    <div className="notice" role="status">
      {children}
    </div>
  );
}
export function ErrorBox({ error }: { error: unknown }) {
  return error ? (
    <div className="error" role="alert">
      {error instanceof Error ? error.message : "Please try again."}
    </div>
  ) : null;
}
export function FoodImage({ src, alt }: { src: string; alt: string }) {
  return (
    <img
      src={src}
      alt={alt}
      loading="lazy"
      onError={(e) => {
        e.currentTarget.onerror = null;
        e.currentTarget.src = "/images/fallback.svg";
      }}
    />
  );
}
export function useAction() {
  const [error, setError] = useState<unknown>();
  const [busy, setBusy] = useState(false);
  const cache = useQueryClient();
  async function run(fn: () => Promise<unknown>) {
    const generation = sessionGeneration();
    setError(undefined);
    setBusy(true);
    try {
      await fn();
      if (generation === sessionGeneration()) await cache.invalidateQueries();
      return true;
    } catch (e) {
      setError(e);
      return false;
    } finally {
      setBusy(false);
    }
  }
  return { error, busy, run };
}
function Layout({ children }: { children: ReactNode }) {
  const user = useUser();
  const [open, setOpen] = useState(false);
  const cart = useQuery({
    queryKey: sessionKey("cart"),
    queryFn: () => api<CartItem[]>("/cart"),
    enabled: !!user && user.role !== "ADMIN",
  });
  const count = cart.data?.reduce((n, i) => n + i.quantity, 0) || 0;
  return (
    <>
      <div className="announcement">
        A little comfort, delivered. <span>Free delivery on orders ₹499+</span>
      </div>
      <header>
        <Link className="brand" to="/" aria-label="Food Fenzy home">
          <span className="brand-mark">
            <Utensils size={21} />
          </span>
          food<span>fenzy</span>
          <i>.</i>
        </Link>
        <nav
          aria-label="Main navigation"
          className={open ? "open" : ""}
          onClick={() => setOpen(false)}
        >
          {user?.role !== "ADMIN" && (
            <>
              <NavLink to="/restaurants">Restaurants</NavLink>
              <NavLink to="/menu">Dishes</NavLink>
              <NavLink to="/groups">Group orders</NavLink>
              <NavLink to="/orders">My orders</NavLink>
            </>
          )}
          {user?.role === "RESTAURANT_OWNER" && (
            <NavLink to="/partner">My restaurant</NavLink>
          )}
          {user?.role === "ADMIN" && (
            <NavLink to="/admin">Platform dashboard</NavLink>
          )}
        </nav>
        <div className="header-actions">
          <Link to={user ? "/account" : "/login"} className="account-link">
            {user ? user.name.split(" ")[0] : "Log in"}
          </Link>
          {user?.role !== "ADMIN" && (
            <Link
              to="/cart"
              className="bag"
              aria-label={`Bag with ${count} items`}
            >
              <ShoppingBag size={18} />
              <span>Bag</span>
              <b>{count}</b>
            </Link>
          )}
          <button
            className="mobile-toggle icon-button"
            onClick={() => setOpen(!open)}
            aria-label="Toggle navigation"
          >
            {open ? <X /> : <MenuIcon />}
          </button>
        </div>
      </header>
      <main>{children}</main>
      <footer>
        <Link className="brand" to="/">
          foodfenzy<span>.</span>
        </Link>
        <p>Made for the moments that need good food.</p>
        <div>
          <Link to="/menu">Explore the menu</Link>
          <Link to="/partner">Restaurant partners</Link>
          <Link to="/account">Your account</Link>
          <span>© {new Date().getFullYear()} Food Fenzy</span>
        </div>
      </footer>
    </>
  );
}
function Home() {
  const q = useQuery({
    queryKey: ["home-products"],
    queryFn: () => api<{ items: Product[] }>("/catalog/products"),
  });
  return (
    <>
      <section className="hero">
        <div className="hero-copy">
          <span className="eyebrow">
            <span /> FRESH FROM LOCAL KITCHENS
          </span>
          <h1>
            Good food.
            <br />
            Better <em>moments.</em>
          </h1>
          <p>
            Your favourite local kitchens, a little closer.
            <br className="desktop" /> Comforting classics, vibrant bowls, and
            something sweet.
          </p>
          <div className="hero-actions">
            <Link className="button" to="/restaurants">
              Find your favourite <Utensils size={17} />
            </Link>
            <span>
              Made with care.
              <br />
              <strong>Enjoyed your way.</strong>
            </span>
          </div>
          <div className="hero-notes">
            <span>
              <Leaf size={16} /> Vegetarian favourites
            </span>
            <span>
              <CookingPot size={16} /> Freshly prepared
            </span>
          </div>
        </div>
        <div className="hero-art">
          <div className="hero-circle" />
          <FoodImage
            src="/images/biryani.jpg"
            alt="Fragrant chicken biryani with basmati rice"
          />
          <div className="food-note">
            <span className="tiny">THE COMFORT CLASSIC</span>
            <strong>Dum Chicken Biryani</strong>
            <span>Slow-cooked. Worth slowing down for.</span>
          </div>
          <div className="round-note">
            a little spice
            <br />
            <b>a lot of soul</b>
          </div>
        </div>
      </section>
      <section className="promise-bar">
        <span>
          <CookingPot /> Thoughtfully prepared
        </span>
        <span>
          <Leaf /> Something for every craving
        </span>
        <span>
          <ShoppingBag /> Simple, secure ordering
        </span>
      </section>
      <RestaurantSpotlight />
      <section className="section">
        <div className="section-top">
          <div>
            <span className="eyebrow">PULL UP A CHAIR</span>
            <h2>Meet your next favourite.</h2>
          </div>
          <Link className="text-link" to="/menu">
            View the full menu
          </Link>
        </div>
        <ErrorBox error={q.error} />
        <div className="food-grid">
          {q.isPending ? (
            <Skeletons />
          ) : (
            q.data?.items
              .slice(0, 4)
              .map((p) => <ProductCard key={p.id} product={p} />)
          )}
        </div>
      </section>
      <section className="story">
        <div>
          <span className="eyebrow">LESS SCROLLING. MORE SAVOURING.</span>
          <h2>
            Big appetites.
            <br />
            Better together.
          </h2>
        </div>
        <p>
          Invite your friends, pick your favourites, and let one host place the
          order. A shared table starts here.
        </p>
        <Link className="button light" to="/groups">
          Explore group orders
        </Link>
      </section>
    </>
  );
}
function Skeletons() {
  return (
    <>
      {[1, 2, 3, 4].map((i) => (
        <div key={i} className="skeleton" aria-label="Loading menu item" />
      ))}
    </>
  );
}
function ProductCard({
  product: p,
  group,
}: {
  product: Product;
  group?: Group;
}) {
  const user = useUser(),
    navigate = useNavigate(),
    a = useCartChange();
  const cart = useQuery({
    queryKey: sessionKey("cart"),
    queryFn: () => api<CartItem[]>("/cart"),
    enabled: !!user && !group,
  });
  const item = group
    ? group.items.find((i) => i.user_id === user?.id && i.product_id === p.id)
    : user
      ? cart.data?.find((i) => i.id === p.id)
      : undefined;
  const quantity = item?.quantity ?? 0;
  const stock = item?.stock ?? p.stock;
  const busy = a.busy || (group ? !group.can_edit : !!user && cart.isPending);
  async function changeQuantity(delta: number) {
    if (!user) {
      navigate("/login");
      return;
    }
    await a.run(async (replaceRestaurantId) => {
      if (group) {
        const fresh = await api<Group>("/groups/" + group.id);
        const mine =
          fresh.items.find(
            (i) => i.user_id === user?.id && i.product_id === p.id,
          )?.quantity ?? 0;
        await api(`/groups/${group.id}/items/${p.id}`, "PUT", {
          quantity: Math.max(0, mine + delta),
        });
        return;
      }
      const currentCart = await api<CartItem[]>("/cart");
      const currentQuantity =
        currentCart.find((i) => i.id === p.id)?.quantity ?? 0;
      await api("/cart/" + p.id, "PUT", {
        quantity: Math.max(0, currentQuantity + delta),
        replaceRestaurantId,
      });
    });
  }
  return (
    <article className="food-card">
      <Link to={"/menu/" + p.id} className="food-photo">
        <FoodImage src={p.imageUrl} alt={p.name} />
        <span className={"diet " + (p.vegetarian ? "veg" : "nonveg")}>
          {p.vegetarian ? <Leaf size={13} /> : <CookingPot size={13} />}{" "}
          {p.vegetarian ? "VEG" : "NON-VEG"}
        </span>
      </Link>
      <div className="food-info">
        <Link to={"/menu/" + p.id}>
          <h3>{p.name}</h3>
        </Link>
        <Link className="dish-restaurant" to={`/restaurants/${p.restaurantId}`}>
          {p.restaurantName}
        </Link>
        <p>{p.description}</p>
        <div className="food-bottom">
          <strong>{money(p.price)}</strong>
          {quantity > 0 ? (
            <div
              className="card-quantity"
              role="group"
              aria-label={`${p.name} quantity in cart`}
              aria-busy={busy}
            >
              <button
                type="button"
                onClick={() => changeQuantity(-1)}
                disabled={busy}
                aria-label={`Decrease ${p.name} quantity`}
              >
                <Minus size={15} />
              </button>
              <output aria-label={`${p.name} quantity`} aria-live="polite">
                {quantity}
              </output>
              <button
                type="button"
                onClick={() => changeQuantity(1)}
                disabled={
                  busy || quantity >= Math.min(stock, 99) || item?.archived
                }
                aria-label={`Increase ${p.name} quantity`}
              >
                <Plus size={15} />
              </button>
            </div>
          ) : (
            <button
              onClick={() => changeQuantity(1)}
              disabled={busy || stock === 0}
              className="add-button"
              aria-label={"Add " + p.name}
            >
              {stock === 0 ? "Sold out" : "Add"}
              <Plus size={16} />
            </button>
          )}
        </div>
        <ErrorBox error={a.error} />
      </div>
      <CartSwitchDialog action={a} />
    </article>
  );
}
export function MenuPage({
  restaurantId,
  group,
}: {
  restaurantId?: number;
  group?: Group;
}) {
  const [search, setSearch] = useState(""),
    [category, setCategory] = useState(""),
    [veg, setVeg] = useState(false),
    [sort, setSort] = useState("name"),
    [page, setPage] = useState(0);
  const cats = useQuery({
    queryKey: ["categories"],
    queryFn: () => api<Category[]>("/catalog/categories"),
  });
  const q = useQuery({
    queryKey: ["products", restaurantId, search, category, veg, sort, page],
    queryFn: () =>
      api<{ items: Product[]; pages: number; total: number }>(
        `/catalog/products?search=${encodeURIComponent(search)}&vegetarian=${veg}&sort=${sort}&page=${page}${category ? "&category=" + category : ""}${restaurantId ? "&restaurant=" + restaurantId : ""}`,
      ),
  });
  return (
    <section className="section menu-page">
      <span className="eyebrow">
        {group
          ? "ADD YOUR FAVOURITES TO THE GROUP"
          : restaurantId
            ? "FRESH FROM THIS KITCHEN"
            : "ALL YOUR LOCAL FAVOURITES"}
      </span>
      {restaurantId ? (
        <h2>{group ? "What are you having?" : "On the menu."}</h2>
      ) : (
        <h1>
          Follow your <em>cravings.</em>
        </h1>
      )}
      <p className="muted">
        A menu full of comfort. Find something that feels like you.
      </p>
      <div className="filters">
        <label className="search">
          <Search size={18} />
          <input
            aria-label="Search menu"
            placeholder="Search for your favourite dish…"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(0);
            }}
          />
        </label>
        <label className="check-label">
          <input
            type="checkbox"
            checked={veg}
            onChange={(e) => {
              setVeg(e.target.checked);
              setPage(0);
            }}
          />{" "}
          Vegetarian only
        </label>
        <select
          aria-label="Sort menu"
          value={sort}
          onChange={(e) => setSort(e.target.value)}
        >
          <option value="name">Name</option>
          <option value="price">Price: low to high</option>
          <option value="price-desc">Price: high to low</option>
        </select>
      </div>
      <div className="chips">
        <button
          className={!category ? "active" : ""}
          onClick={() => {
            setCategory("");
            setPage(0);
          }}
        >
          All dishes
        </button>
        {cats.data?.map((c) => (
          <button
            key={c.id}
            className={category === String(c.id) ? "active" : ""}
            onClick={() => {
              setCategory(String(c.id));
              setPage(0);
            }}
          >
            {c.name}
          </button>
        ))}
      </div>
      <ErrorBox error={q.error || cats.error} />
      <div className="food-grid">
        {q.isPending ? (
          <Skeletons />
        ) : (
          q.data?.items.map((p) => (
            <ProductCard key={p.id} product={p} group={group} />
          ))
        )}
      </div>
      {q.data?.total === 0 && (
        <Notice>
          No dishes match your search. Try another name or category.
        </Notice>
      )}
      {(q.data?.pages || 0) > 1 && (
        <div className="pagination">
          <button disabled={page === 0} onClick={() => setPage(page - 1)}>
            Previous
          </button>
          <span>Page {page + 1}</span>
          <button
            disabled={page + 1 >= (q.data?.pages || 0)}
            onClick={() => setPage(page + 1)}
          >
            Next
          </button>
        </div>
      )}
    </section>
  );
}
function Detail() {
  const { id } = useParams();
  const user = useUser();
  const a = useAction();
  const [message, setMessage] = useState("");
  const p = useQuery({
    queryKey: ["product", id],
    queryFn: () => api<Product>("/catalog/products/" + id),
  });
  const reviews = useQuery({
    queryKey: ["reviews", id],
    queryFn: () =>
      api<{ id: number; name: string; rating: number; body: string }[]>(
        "/catalog/products/" + id + "/reviews",
      ),
  });
  return (
    <section className="section">
      <Link className="text-link" to="/menu">
        Back to menu
      </Link>
      <ErrorBox error={p.error} />
      {p.data && (
        <div className="detail-grid">
          <div className="detail-image">
            <FoodImage src={p.data.imageUrl} alt={p.data.name} />
          </div>
          <div>
            <span className="eyebrow">FRESH FROM LOCAL KITCHENS</span>
            <h1>{p.data.name}</h1>
            <p>{p.data.description}</p>
            <p className="large-price">{money(p.data.price)}</p>
            <ProductCard product={p.data} />
            {user && (
              <button
                className="secondary"
                onClick={() =>
                  a.run(async () => {
                    await api("/account/favorites/" + id, "PUT");
                    setMessage("Saved to favourites");
                  })
                }
              >
                <Heart size={16} /> Save favourite
              </button>
            )}
            <ErrorBox error={a.error} />
            {message && <Notice>{message}</Notice>}
          </div>
        </div>
      )}
      <h2>From our customers</h2>
      {reviews.data?.length === 0 && (
        <p className="muted">
          No reviews yet. Customers can review after their order is delivered.
        </p>
      )}
      {reviews.data?.map((r) => (
        <blockquote key={r.id}>
          <strong>
            {r.name} · {r.rating}/5
          </strong>
          <p>{r.body}</p>
        </blockquote>
      ))}
      {user && (
        <form
          className="review-form"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(async () => {
              await api("/account/reviews/" + id, "POST", {
                rating: Number(f.get("rating")),
                body: f.get("body"),
              });
              setMessage("Review submitted");
            });
          }}
        >
          <h3>Share your experience</h3>
          <label>
            Rating
            <select name="rating">
              {[5, 4, 3, 2, 1].map((n) => (
                <option key={n}>{n}</option>
              ))}
            </select>
          </label>
          <label>
            Your review
            <textarea name="body" required maxLength={1000} />
          </label>
          <button className="button" disabled={a.busy}>
            Submit verified-purchase review
          </button>
        </form>
      )}
    </section>
  );
}
const authSchema = z.object({
  email: z.email().optional(),
  name: z.string().optional(),
  password: z.string().optional(),
  confirm: z.string().optional(),
});
type AuthValues = z.infer<typeof authSchema>;
function AuthPage({ mode }: { mode: string }) {
  const cache = useQueryClient();
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<AuthValues>({ resolver: zodResolver(authSchema) });
  const [message, setMessage] = useState("");
  const a = useAction();
  const navigate = useNavigate();
  const loc = useLocation();
  const token = new URLSearchParams(loc.hash.slice(1)).get("token");
  const requestedRole = new URLSearchParams(loc.search).get("role");
  const loginRole: User["role"] =
    requestedRole === "ADMIN"
      ? "ADMIN"
      : requestedRole === "RESTAURANT_OWNER"
        ? "RESTAURANT_OWNER"
        : "CUSTOMER";
  const roleLabel = {
    CUSTOMER: "Customer",
    RESTAURANT_OWNER: "Restaurant Owner",
    ADMIN: "Admin",
  }[loginRole];
  const isComplete = mode === "verify" || mode === "reset-password";
  const title = (
    {
      login: "Welcome back.",
      signup: "Your next favourite awaits.",
      verify: "Make yourself at home.",
      "forgot-password": "Let’s get you back in.",
      "reset-password": "A fresh start.",
    } as Record<string, string>
  )[mode];
  return (
    <section className="auth-wrap">
      <div className="auth-art">
        <span className="eyebrow">GOOD FOOD. BETTER MOMENTS.</span>
        <h2>
          A little comfort.
          <br />A lot of flavour.
        </h2>
        <FoodImage src="/images/paneer.jpg" alt="Warm paneer curry" />
        <p>Your favourites are just a few clicks away.</p>
      </div>
      <div className="auth-form">
        <span className="brand-mark">
          <Utensils />
        </span>
        {(mode === "login" || mode === "signup") && (
          <nav className="login-options" aria-label="Account type">
            {(["CUSTOMER", "RESTAURANT_OWNER", "ADMIN"] as const)
              .filter((r) => mode === "login" || r !== "ADMIN")
              .map((r) => (
                <Link
                  key={r}
                  className={loginRole === r ? "selected" : ""}
                  to={`/${mode}?role=${r}`}
                  state={loc.state}
                >
                  {
                    {
                      CUSTOMER: "Customer",
                      RESTAURANT_OWNER: "Restaurant Owner",
                      ADMIN: "Admin",
                    }[r]
                  }{" "}
                  {mode === "login" ? "Login" : "Signup"}
                </Link>
              ))}
          </nav>
        )}
        <h1>
          {mode === "login"
            ? `${roleLabel} Login`
            : mode === "signup" && loginRole === "RESTAURANT_OWNER"
              ? "Register your restaurant."
              : title}
        </h1>
        <p className="muted">
          {mode === "signup"
            ? "We’ll email you a link to verify your address and set your password."
            : mode === "forgot-password"
              ? "Enter your email to request a secure password-reset link."
              : isComplete
                ? "Choose a strong password with at least 12 characters."
                : loginRole === "ADMIN"
                  ? "Review restaurant applications and FSSAI documents."
                  : loginRole === "RESTAURANT_OWNER"
                    ? "Manage your restaurant, menu, orders and documents."
                    : "Log in for your favourites, orders and more."}
        </p>
        <form
          onSubmit={handleSubmit((v) =>
            a.run(async () => {
              if (isComplete) {
                if (!token)
                  throw new Error(
                    "This link is missing its token. Request a new email.",
                  );
                if (!v.password || v.password.length < 12)
                  throw new Error("Use at least 12 characters.");
                if (v.password !== v.confirm)
                  throw new Error("Passwords do not match.");
              }
              const payload = isComplete
                ? { token, name: v.name, password: v.password }
                : mode === "login"
                  ? { email: v.email, password: v.password, role: loginRole }
                  : { email: v.email };
              const result = await api<{
                message?: string;
                role?: User["role"];
              }>(
                "/auth/" +
                  (mode === "signup" && loginRole === "RESTAURANT_OWNER"
                    ? "owner-signup"
                    : mode),
                "POST",
                payload,
              );
              if (mode === "login") {
                cache.setQueryData(["me"], result);
                const from = (loc.state as { from?: string } | null)?.from;
                navigate(
                  result.role === "ADMIN"
                    ? "/admin"
                    : result.role === "RESTAURANT_OWNER"
                      ? from && /^\/groups(?:\/|$)/.test(from)
                        ? from
                        : "/partner"
                      : from?.startsWith("/") && !from.startsWith("//")
                        ? from
                        : "/menu",
                );
              } else setMessage(result.message || "Check your inbox.");
            }),
          )}
        >
          {!isComplete && (
            <label>
              Email address
              <input
                {...register("email")}
                type="email"
                autoComplete="email"
                placeholder="you@example.com"
                required
                maxLength={254}
              />
              {errors.email && (
                <small className="field-error">
                  Enter a valid email address
                </small>
              )}
            </label>
          )}
          {mode === "verify" && (
            <label>
              Your name
              <input
                {...register("name")}
                required
                minLength={2}
                maxLength={100}
                autoComplete="name"
              />
            </label>
          )}
          {(mode === "login" || isComplete) && (
            <label>
              Password
              <input
                {...register("password")}
                type="password"
                required
                minLength={isComplete ? 12 : 1}
                maxLength={128}
                autoComplete={isComplete ? "new-password" : "current-password"}
              />
            </label>
          )}
          {isComplete && (
            <label>
              Confirm password
              <input
                {...register("confirm")}
                type="password"
                required
                autoComplete="new-password"
              />
            </label>
          )}
          <ErrorBox error={a.error} />
          {message && <Notice>{message}</Notice>}
          <button className="button full" disabled={a.busy}>
            {a.busy
              ? "Please wait…"
              : mode === "login"
                ? "Log in"
                : mode === "signup"
                  ? "Send verification email"
                  : mode === "forgot-password"
                    ? "Send reset link"
                    : "Set password"}
          </button>
        </form>
        {mode === "login" ? (
          <>
            <Link className="text-link" to="/forgot-password">
              Forgot password?
            </Link>
            <p>
              New here?{" "}
              <Link className="text-link" to="/signup">
                Customer Signup
              </Link>{" "}
              ·{" "}
              <Link className="text-link" to="/signup?role=RESTAURANT_OWNER">
                Register Your Restaurant
              </Link>
            </p>
          </>
        ) : (
          <p>
            <Link className="text-link" to="/login">
              Back to login
            </Link>{" "}
            ·{" "}
            <Link className="text-link" to="/signup">
              Request verification email
            </Link>
          </p>
        )}
        <div className="secure-note">
          <ShieldCheck size={16} /> Your account, protected.
        </div>
      </div>
    </section>
  );
}
function Protected({ children }: { children: ReactNode }) {
  const loc = useLocation();
  return useUser() ? (
    children
  ) : (
    <Navigate to="/login" state={{ from: loc.pathname + loc.hash }} replace />
  );
}
export function AddressForm() {
  const a = useAction();
  return (
    <form
      className="address-form"
      onSubmit={(e) => {
        e.preventDefault();
        const form = e.currentTarget;
        const f = new FormData(form);
        a.run(async () => {
          await api("/account/addresses", "POST", {
            ...Object.fromEntries(f),
            isDefault: f.get("isDefault") === "on",
          });
          form.reset();
        });
      }}
    >
      <h3>Add a delivery address</h3>
      <div className="form-grid">
        <label>
          Label
          <input name="label" placeholder="Home" required maxLength={40} />
        </label>
        <label>
          Mobile number
          <input
            name="phone"
            required
            pattern="[6-9][0-9]{9}"
            inputMode="tel"
            maxLength={10}
          />
        </label>
        <label className="wide">
          Street and apartment
          <input name="line" required maxLength={250} />
        </label>
        <label>
          City
          <input name="city" required maxLength={100} />
        </label>
        <label>
          PIN code
          <input
            name="pincode"
            required
            pattern="[1-9][0-9]{5}"
            inputMode="numeric"
            maxLength={6}
          />
        </label>
      </div>
      <label className="check-label">
        <input type="checkbox" name="isDefault" /> Make default
      </label>
      <ErrorBox error={a.error} />
      <button className="secondary" disabled={a.busy}>
        Save address
      </button>
    </form>
  );
}
function Cart() {
  const [paymentMethod, setPaymentMethod] = useState("COD");
  const q = useQuery({
    queryKey: sessionKey("cart"),
    queryFn: () => api<CartItem[]>("/cart"),
  });
  const addresses = useQuery({
    queryKey: sessionKey("addresses"),
    queryFn: () => api<Address[]>("/account/addresses"),
  });
  const [address, setAddress] = useState("");
  const [key] = useState(() => crypto.randomUUID());
  const a = useAction();
  const nav = useNavigate();
  const subtotal =
    (q.data?.reduce((sum, i) => sum + paise(i.price) * i.quantity, 0) || 0) /
    100;
  const fee = subtotal >= 499 ? 0 : 39;
  return (
    <section className="section">
      <span className="eyebrow">A GOOD CHOICE</span>
      <h1>Your bag.</h1>
      {!!q.data?.length && (
        <p>
          From{" "}
          <Link
            className="text-link"
            to={`/restaurants/${q.data[0].restaurant_id}`}
          >
            {q.data[0].restaurant_name}
          </Link>
        </p>
      )}
      <ErrorBox error={q.error || addresses.error || a.error} />
      {q.isPending ? (
        <Skeletons />
      ) : !q.data?.length ? (
        <div className="empty">
          <ShoppingBag size={42} />
          <h2>Something delicious belongs here.</h2>
          <Link className="button" to="/menu">
            Explore the menu
          </Link>
        </div>
      ) : (
        <div className="checkout-grid">
          <div>
            {q.data.map((i) => (
              <div className="cart-row" key={i.id}>
                <FoodImage src={i.image_url} alt={i.name} />
                <div>
                  <h3>{i.name}</h3>
                  <p>{money(i.price)} each</p>
                  {i.archived && (
                    <span className="field-error">
                      Unavailable — remove this item
                    </span>
                  )}
                </div>
                <div className="quantity">
                  <button
                    aria-label={"Remove one " + i.name}
                    disabled={a.busy}
                    onClick={() =>
                      a.run(() =>
                        api("/cart/" + i.id, "PUT", {
                          quantity: i.quantity - 1,
                        }),
                      )
                    }
                  >
                    <Minus size={14} />
                  </button>
                  <span>{i.quantity}</span>
                  <button
                    aria-label={"Add one " + i.name}
                    disabled={
                      a.busy ||
                      i.quantity >= Math.min(i.stock, 99) ||
                      i.archived
                    }
                    onClick={() =>
                      a.run(() =>
                        api("/cart/" + i.id, "PUT", {
                          quantity: i.quantity + 1,
                        }),
                      )
                    }
                  >
                    <Plus size={14} />
                  </button>
                </div>
                <button
                  className="text-link"
                  disabled={a.busy}
                  aria-label={`Remove ${i.name} from bag`}
                  onClick={() =>
                    a.run(() => api("/cart/" + i.id, "PUT", { quantity: 0 }))
                  }
                >
                  Remove
                </button>
                <strong>{money((paise(i.price) * i.quantity) / 100)}</strong>
              </div>
            ))}
            <h2>Where should we deliver?</h2>
            {addresses.data?.map((x) => (
              <label className="address-option" key={x.id}>
                <input
                  type="radio"
                  name="address"
                  checked={
                    (address ||
                      String(addresses.data?.find((z) => z.is_default)?.id)) ===
                    String(x.id)
                  }
                  onChange={() => setAddress(String(x.id))}
                />
                <span>
                  <strong>{x.label}</strong>
                  <br />
                  {x.line}, {x.city} {x.pincode}
                  <br />
                  {x.phone}
                </span>
              </label>
            ))}
            <AddressForm />
          </div>
          <aside className="order-summary">
            <h2>The delicious details</h2>
            <div>
              <span>Subtotal</span>
              <span>{money(subtotal)}</span>
            </div>
            <div>
              <span>Delivery</span>
              <span>{fee ? money(fee) : "On us"}</span>
            </div>
            <small>Free delivery on orders ₹499 and above.</small>
            <div className="total">
              <strong>Total</strong>
              <strong>{money(subtotal + fee)}</strong>
            </div>
            <PaymentChoice
              value={paymentMethod}
              onChange={setPaymentMethod}
              disabled={a.busy}
            />
            <button
              className="button full"
              disabled={a.busy}
              onClick={() =>
                a.run(async () => {
                  const addressId = Number(
                    address || addresses.data?.find((x) => x.is_default)?.id,
                  );
                  if (!addressId)
                    throw new Error("Add and select a delivery address first.");
                  const order = await api<Order>(
                    paymentMethod === "ONLINE" ? "/payments" : "/orders",
                    "POST",
                    {
                      addressId,
                      idempotencyKey: key,
                    },
                  );
                  nav("/orders/" + order.id);
                })
              }
            >
              {a.busy
                ? "Preparing checkout…"
                : paymentMethod === "ONLINE"
                  ? "Continue to payment"
                  : "Place order"}
            </button>
            <small>
              Prices and availability are confirmed by our kitchen at checkout.
            </small>
          </aside>
        </div>
      )}
    </section>
  );
}
function Orders() {
  const q = useQuery({
    queryKey: sessionKey("orders"),
    queryFn: () => api<Order[]>("/orders"),
    refetchInterval: 15000,
  });
  return (
    <section className="section">
      <span className="eyebrow">FROM OUR KITCHEN TO YOU</span>
      <h1>Your orders.</h1>
      <ErrorBox error={q.error} />
      {q.data?.length === 0 && (
        <Notice>
          Your first favourite is waiting.{" "}
          <Link to="/menu">Explore the menu</Link>
        </Notice>
      )}
      <div className="order-list">
        {q.data?.map((o) => (
          <Link to={"/orders/" + o.id} className="order-row" key={o.id}>
            <span>
              <strong>Order #{o.id.slice(0, 8)}</strong>
              <small>
                {o.restaurant_name} · {new Date(o.created_at).toLocaleString()}
              </small>
            </span>
            <span className="status">{o.status.replaceAll("_", " ")}</span>
            <strong>{money(o.total)}</strong>
          </Link>
        ))}
      </div>
    </section>
  );
}
function OrderDetail() {
  const { id } = useParams();
  const q = useQuery({
    queryKey: sessionKey("order", id),
    queryFn: () => api<Order>("/orders/" + id),
    refetchInterval: 10000,
  });
  const a = useCartChange();
  const nav = useNavigate();
  const o = q.data;
  return (
    <section className="section narrow">
      <Link to="/orders" className="text-link">
        All orders
      </Link>
      <ErrorBox error={q.error || a.error} />
      {o && (
        <>
          <span className="eyebrow">ORDER #{o.id.slice(0, 8)}</span>
          <h1>
            {o.status === "AWAITING_PAYMENT"
              ? "Your payment is pending."
              : o.status === "CANCELLED"
                ? "Order cancelled."
                : o.status === "DELIVERED"
                  ? "Enjoy every bite."
                  : "Good food is on its way."}
          </h1>
          <p>
            From <strong>{o.restaurant_name}</strong>
          </p>
          <p className="muted">{o.address_snapshot}</p>
          <PaymentPanel order={o} />
          <div className="timeline">
            {o.history?.map((h, i) => (
              <div key={i}>
                <span>
                  <Check size={16} />
                </span>
                <div>
                  <strong>{h.status.replaceAll("_", " ")}</strong>
                  <small>{new Date(h.created_at).toLocaleString()}</small>
                </div>
              </div>
            ))}
          </div>
          {o.items?.map((i, n) => (
            <div className="order-row" key={n}>
              <Link to={"/menu/" + i.product_id}>
                {i.quantity} × {i.name}
              </Link>
              <strong>{money(i.unit_price * i.quantity)}</strong>
            </div>
          ))}
          <div className="order-row">
            <span>Delivery</span>
            <span>{money(o.delivery_fee)}</span>
          </div>
          <div className="order-row">
            <strong>
              Total ·{" "}
              {o.payment_method === "ONLINE"
                ? `Online · ${o.payment_status === "PAID" ? "Paid" : "Awaiting payment"}`
                : o.payment_status === "PAID"
                  ? "Cash collected"
                  : "Cash on delivery, unpaid"}
            </strong>
            <strong>{money(o.total)}</strong>
          </div>
          <div className="actions">
            {["AWAITING_PAYMENT", "PLACED", "CONFIRMED"].includes(o.status) && (
              <button
                className="secondary"
                disabled={a.busy}
                onClick={() =>
                  a.run(() => api("/orders/" + id + "/cancel", "POST"))
                }
              >
                Cancel order
              </button>
            )}
            <button
              className="button"
              disabled={a.busy}
              onClick={() =>
                a.run(async (replacement) => {
                  await api(
                    "/orders/" +
                      id +
                      "/reorder" +
                      (replacement
                        ? "?replaceRestaurantId=" + replacement
                        : ""),
                    "POST",
                  );
                  nav("/cart");
                })
              }
            >
              Order these again
            </button>
          </div>
          <p className="muted">
            <Clock size={15} /> Status refreshes automatically. This is kitchen
            progress, not GPS tracking.
          </p>
        </>
      )}
      <CartSwitchDialog action={a} />
    </section>
  );
}
function Account() {
  const user = useUser()!;
  const q = useQuery({
    queryKey: sessionKey("addresses"),
    queryFn: () => api<Address[]>("/account/addresses"),
  });
  const favorites = useQuery({
    queryKey: sessionKey("favorites"),
    queryFn: () => api<{ id: number; name: string }[]>("/account/favorites"),
  });
  const a = useAction();
  const nav = useNavigate();
  return (
    <section className="section narrow">
      <span className="eyebrow">YOUR LITTLE CORNER</span>
      <h1>Hello, {user.name.split(" ")[0]}.</h1>
      <p>{user.email}</p>
      <ErrorBox error={a.error || q.error} />
      <form
        className="inline-form"
        onSubmit={(e) => {
          e.preventDefault();
          a.run(() =>
            api("/account", "PATCH", {
              name: new FormData(e.currentTarget).get("name"),
            }),
          );
        }}
      >
        <label>
          Your name
          <input
            name="name"
            defaultValue={user.name}
            required
            maxLength={100}
          />
        </label>
        <button className="secondary">Save name</button>
      </form>
      <h2>Saved addresses</h2>
      {q.data?.map((x) => (
        <div className="address-card" key={x.id}>
          <MapPin size={19} />
          <div>
            <strong>
              {x.label} {x.is_default ? "· Default" : ""}
            </strong>
            <p>
              {x.line}, {x.city} {x.pincode}
            </p>
          </div>
          <div className="actions">
            {!x.is_default && (
              <button
                className="text-link"
                onClick={() =>
                  a.run(() =>
                    api("/account/addresses/" + x.id + "/default", "POST"),
                  )
                }
              >
                Make default
              </button>
            )}
            <button
              className="text-link"
              onClick={() =>
                a.run(() => api("/account/addresses/" + x.id, "DELETE"))
              }
            >
              Remove
            </button>
          </div>
        </div>
      ))}
      <AddressForm />
      <h2>Your favourites</h2>
      {favorites.data?.length === 0 && (
        <p className="muted">Save a favourite from its menu detail page.</p>
      )}
      {favorites.data?.map((f) => (
        <div className="order-row" key={f.id}>
          <Link to={"/menu/" + f.id}>{f.name}</Link>
          <button
            className="text-link"
            onClick={() =>
              a.run(() => api("/account/favorites/" + f.id, "DELETE"))
            }
          >
            Remove
          </button>
        </div>
      ))}
      <details>
        <summary>Change password</summary>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(async () => {
              await api("/auth/change-password", "POST", Object.fromEntries(f));
              nav("/login");
            });
          }}
        >
          <label>
            Current password
            <input
              name="currentPassword"
              type="password"
              autoComplete="current-password"
              required
            />
          </label>
          <label>
            New password
            <input
              name="password"
              type="password"
              minLength={12}
              maxLength={128}
              autoComplete="new-password"
              required
            />
          </label>
          <button className="secondary">Change password and sign out</button>
        </form>
      </details>
      <button
        className="secondary"
        onClick={() =>
          a.run(async () => {
            await api("/auth/logout", "POST");
            nav("/login");
          })
        }
      >
        Log out
      </button>
    </section>
  );
}
export default function App() {
  const q = useQuery({
    queryKey: ["me"],
    queryFn: async () => {
      try {
        return await api<User>("/auth/me");
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null;
        throw e;
      }
    },
  });
  return (
    <Session.Provider key={q.data?.id ?? "guest"} value={q.data || undefined}>
      <Layout>
        {q.isPending ? (
          <div className="section">
            <Notice>Warming up the kitchen…</Notice>
          </div>
        ) : (
          <>
            <ErrorBox error={q.error} />
            <Routes>
              <Route path="/" element={<Home />} />
              <Route path="/restaurants" element={<Restaurants />} />
              <Route path="/restaurants/:id" element={<RestaurantPage />} />
              <Route path="/partner" element={<Partner />} />
              <Route
                path="/groups"
                element={
                  <Protected>
                    <Groups />
                  </Protected>
                }
              />
              <Route path="/groups/join" element={<JoinGroup />} />
              <Route
                path="/groups/:id"
                element={
                  <Protected>
                    <GroupPage />
                  </Protected>
                }
              />
              <Route path="/menu" element={<MenuPage />} />
              <Route path="/menu/:id" element={<Detail />} />
              {[
                "login",
                "signup",
                "verify",
                "forgot-password",
                "reset-password",
              ].map((mode) => (
                <Route
                  key={mode}
                  path={"/" + mode}
                  element={<AuthPage key={mode} mode={mode} />}
                />
              ))}
              <Route
                path="/cart"
                element={
                  <Protected>
                    <Cart />
                  </Protected>
                }
              />
              <Route
                path="/account"
                element={
                  <Protected>
                    <Account />
                  </Protected>
                }
              />
              <Route
                path="/orders"
                element={
                  <Protected>
                    <Orders />
                  </Protected>
                }
              />
              <Route
                path="/orders/:id"
                element={
                  <Protected>
                    <OrderDetail />
                  </Protected>
                }
              />
              <Route
                path="/admin/*"
                element={
                  q.data?.role === "ADMIN" ? (
                    <Admin />
                  ) : (
                    <Navigate to="/login" />
                  )
                }
              />
              <Route
                path="*"
                element={
                  <div className="section">
                    <h1>This page wandered off.</h1>
                    <Link className="button" to="/menu">
                      Back to the menu
                    </Link>
                  </div>
                }
              />
            </Routes>
          </>
        )}
      </Layout>
    </Session.Provider>
  );
}
