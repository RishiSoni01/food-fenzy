import { sessionRequest, replaceSession, expireSession } from "./session";
export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public code?: string,
    public restaurantId?: number,
    public restaurantName?: string,
  ) {
    super(message);
  }
}
export async function api<T>(
  path: string,
  method = "GET",
  body?: unknown,
): Promise<T> {
  const request = sessionRequest();
  try {
    const headers: Record<string, string> = {};
    if (method !== "GET") {
      const response = await fetch("/api/v1/auth/csrf", {
        credentials: "same-origin",
        signal: request.signal,
      });
      if (!response.ok)
        throw new ApiError(
          response.status,
          "Could not establish a secure connection. Refresh and try again.",
        );
      const csrf = await response.json();
      if (!request.current())
        throw new Error("Your session changed. Please retry.");
      headers[csrf.headerName] = csrf.token;
    }
    if (body !== undefined) headers["Content-Type"] = "application/json";
    const r = await fetch("/api/v1" + path, {
      method,
      headers,
      credentials: "same-origin",
      signal: request.signal,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!r.ok) {
      const error = await r
        .json()
        .catch(() => ({ detail: "Something went wrong. Please try again." }));
      if (!request.current())
        throw new Error("Your session changed. Please retry.");
      if (r.status === 401 && path !== "/auth/login") expireSession();
      throw new ApiError(
        r.status,
        error.detail || error.message || "Request failed",
        error.code,
        error.restaurantId,
        error.restaurantName,
      );
    }
    const text = await r.text();
    if (!request.current())
      throw new Error("Your session changed. Please retry.");
    const result = text ? JSON.parse(text) : undefined;
    request.done();
    if (path === "/auth/login" && method === "POST")
      replaceSession(result as User);
    if (
      [
        "/auth/logout",
        "/auth/change-password",
        "/auth/reset-password",
      ].includes(path) &&
      method === "POST"
    )
      replaceSession(null);
    return result as T;
  } finally {
    request.done();
  }
}
export const paise = (value: number | string) =>
  Math.round(Number(value) * 100);
export const money = (value: number | string) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(Number(value));
export interface User {
  id: number;
  name: string;
  email: string;
  role: "ADMIN" | "CUSTOMER" | "RESTAURANT_OWNER";
}
export interface Product {
  id: number;
  name: string;
  description: string;
  categoryId: number;
  restaurantId: number;
  restaurantName: string;
  price: number;
  imageUrl: string;
  vegetarian: boolean;
  stock: number;
}
export interface Category {
  id: number;
  name: string;
}
export interface Address {
  id: number;
  label: string;
  line: string;
  city: string;
  pincode: string;
  phone: string;
  is_default: boolean;
}
export interface CartItem {
  id: number;
  name: string;
  price: number;
  image_url: string;
  stock: number;
  quantity: number;
  archived: boolean;
  restaurant_id: number;
  restaurant_name: string;
  restaurant_status: string;
}
export interface Order {
  payment_method: "COD" | "ONLINE";
  payment?: {
    state: string;
    expires_at: string;
    last_error?: string;
    refund_status?: string;
  };
  restaurant_id: number;
  restaurant_name: string;
  id: string;
  status: string;
  payment_status: string;
  total: number;
  subtotal: number;
  delivery_fee: number;
  address_snapshot: string;
  created_at: string;
  customer?: string;
  items?: {
    product_id: number;
    name: string;
    unit_price: number;
    quantity: number;
  }[];
  history?: { status: string; created_at: string }[];
}

export interface Restaurant {
  id: number;
  name: string;
  description: string;
  cuisine: string;
  city: string;
  address?: string;
  phone?: string;
  image_url: string;
  status: "DRAFT" | "PENDING" | "APPROVED" | "REJECTED" | "SUSPENDED";
  is_demo: boolean;
  profile_version: number;
  current_document_id?: string;
  fssai_number?: string;
  review_note?: string;
  opening_time: string;
  closing_time: string;
  all_day: boolean;
  open_days: string;
  accepting_orders: boolean;
  open_now?: boolean;
  owner_name?: string;
  owner_email?: string;
}
export interface Group {
  id: string;
  name: string;
  restaurant_id: number;
  restaurant_name: string;
  deadline: string;
  status: "OPEN" | "LOCKED" | "PAYMENT_PENDING" | "ORDERED" | "CANCELLED";
  is_host: boolean;
  can_edit: boolean;
  order_id?: string;
  pending_order_id?: string;
  order_status?: string;
  subtotal?: number;
  delivery_fee?: number;
  total?: number;
  members: { id: number; name: string }[];
  items: {
    user_id: number;
    member_name: string;
    product_id: number;
    quantity: number;
    name: string;
    price: number;
    image_url: string;
    stock: number;
    archived: boolean;
  }[];
}

export interface RestaurantDocument {
  id: string;
  original_name: string;
  media_type: string;
  byte_size: number;
  fssai_number: string;
  created_at: string;
}
export async function uploadDocument(
  path: string,
  form: FormData,
  onProgress: (value: number) => void,
) {
  const request = sessionRequest();
  try {
    const response = await fetch("/api/v1/auth/csrf", {
      credentials: "same-origin",
      signal: request.signal,
    });
    if (!response.ok) throw new Error("Please log in again before uploading.");
    const csrf = await response.json();
    if (!request.current())
      throw new Error("Your session changed. Please retry.");
    return await new Promise<void>((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      request.signal.addEventListener("abort", () => xhr.abort(), {
        once: true,
      });
      xhr.onabort = () =>
        reject(new Error("Your session changed. Please retry."));
      xhr.open("POST", "/api/v1" + path);
      xhr.withCredentials = true;
      xhr.setRequestHeader(csrf.headerName, csrf.token);
      xhr.upload.onprogress = (e) => {
        if (request.current() && e.lengthComputable)
          onProgress(Math.round((e.loaded / e.total) * 100));
      };
      xhr.onerror = () =>
        reject(new Error("Upload interrupted. Please retry."));
      xhr.onload = () => {
        if (!request.current()) {
          reject(new Error("Your session changed. Please retry."));
          return;
        }
        if (xhr.status === 401) expireSession();
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else {
          let message =
            xhr.status === 413
              ? "Maximum document size is 10 MB."
              : "Upload failed. Please retry.";
          try {
            message = JSON.parse(xhr.responseText).detail || message;
          } catch {
            /* Proxy may return a non-JSON error. */
          }
          reject(new Error(message));
        }
      };
      xhr.send(form);
    });
  } finally {
    request.done();
  }
}
