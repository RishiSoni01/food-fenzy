import { useState } from "react";
import { api, type Restaurant } from "./api";
import { ErrorBox, Notice, useAction } from "./App";

export function RestaurantForm({
  restaurant,
  onSaved,
}: {
  restaurant?: Restaurant;
  onSaved?: () => void;
}) {
  const a = useAction();
  const [saved, setSaved] = useState(false);
  const [allDay, setAllDay] = useState(restaurant?.all_day ?? false);
  return (
    <form
      className="admin-panel restaurant-form"
      onSubmit={(e) => {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        setSaved(false);
        a.run(async () => {
          if (!f.getAll("days").length)
            throw new Error("Select at least one opening day.");
          await api(
            "/owner/restaurants" + (restaurant ? `/${restaurant.id}` : ""),
            restaurant ? "PUT" : "POST",
            {
              name: f.get("name"),
              description: f.get("description"),
              cuisine: f.get("cuisine"),
              city: f.get("city"),
              address: f.get("address"),
              phone: f.get("phone"),
              imageUrl: f.get("imageUrl"),
              openingTime: f.get("openingTime") || "10:00",
              closingTime: f.get("closingTime") || "23:00",
              allDay,
              openDays: f.getAll("days").join(","),
              acceptingOrders: f.get("acceptingOrders") === "on",
            },
          );
          setSaved(true);
          onSaved?.();
        });
      }}
    >
      <h2>
        {restaurant ? "Restaurant settings" : "Tell us about your kitchen."}
      </h2>
      {restaurant && (
        <Notice>
          Changing your restaurant name, address, city or phone requires another
          platform review and pauses new orders. Opening hours and pause/resume
          changes do not require review.
        </Notice>
      )}
      <div className="form-grid">
        <label>
          Restaurant name
          <input
            name="name"
            defaultValue={restaurant?.name}
            required
            maxLength={120}
          />
        </label>
        <label>
          Cuisine
          <input
            name="cuisine"
            defaultValue={restaurant?.cuisine}
            placeholder="Indian, Biryani, Tandoor"
            required
            maxLength={100}
          />
        </label>
        <label className="wide">
          About your restaurant
          <textarea
            name="description"
            defaultValue={restaurant?.description}
            required
            maxLength={2000}
            rows={3}
          />
        </label>
        <label>
          City
          <input
            name="city"
            defaultValue={restaurant?.city}
            required
            maxLength={100}
          />
        </label>
        <label>
          Restaurant phone
          <input
            name="phone"
            defaultValue={restaurant?.phone}
            required
            pattern="[6-9][0-9]{9}"
            maxLength={10}
            inputMode="tel"
          />
        </label>
        <label className="wide">
          Restaurant address
          <input
            name="address"
            defaultValue={restaurant?.address}
            required
            maxLength={250}
          />
        </label>
        <label className="wide">
          Cover image URL
          <input
            name="imageUrl"
            defaultValue={restaurant?.image_url ?? "/images/biryani.jpg"}
            required
            maxLength={2000}
          />
          <small className="muted">
            Use an HTTPS photo URL or a photo already in /images/.
          </small>
        </label>
      </div>
      <h3>Opening hours</h3>
      <p className="muted">
        All times use India Standard Time. For overnight hours, select the day
        your kitchen opens.
      </p>
      <fieldset className="day-picker">
        <legend>Opening days</legend>
        {[
          "Monday",
          "Tuesday",
          "Wednesday",
          "Thursday",
          "Friday",
          "Saturday",
          "Sunday",
        ].map((day, i) => (
          <label className="check-label" key={day}>
            <input
              name="days"
              type="checkbox"
              value={i + 1}
              defaultChecked={
                !restaurant ||
                restaurant.open_days.split(",").includes(String(i + 1))
              }
            />
            {day}
          </label>
        ))}
      </fieldset>
      <label className="check-label">
        <input
          type="checkbox"
          checked={allDay}
          onChange={(e) => setAllDay(e.target.checked)}
        />
        Open 24 hours on selected days
      </label>
      <div className="form-grid">
        <label>
          Opens at
          <input
            name="openingTime"
            type="time"
            disabled={allDay}
            defaultValue={restaurant?.opening_time.slice(0, 5) ?? "10:00"}
            required={!allDay}
          />
        </label>
        <label>
          Closes at
          <input
            name="closingTime"
            type="time"
            disabled={allDay}
            defaultValue={restaurant?.closing_time.slice(0, 5) ?? "23:00"}
            required={!allDay}
          />
        </label>
      </div>
      <label className="check-label">
        <input
          name="acceptingOrders"
          type="checkbox"
          defaultChecked={restaurant?.accepting_orders ?? true}
        />
        Accept orders during opening hours
      </label>
      <ErrorBox error={a.error} />
      {saved && (
        <Notice>
          {restaurant
            ? "Restaurant settings saved."
            : "Restaurant draft saved. Upload your FSSAI document, then submit it for review."}
        </Notice>
      )}
      <button className="button" disabled={a.busy}>
        {a.busy
          ? "Saving…"
          : restaurant
            ? restaurant.status === "REJECTED"
              ? "Save restaurant"
              : "Save restaurant"
            : "Save restaurant details"}
      </button>
    </form>
  );
}
