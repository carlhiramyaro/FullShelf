import { API_BASE_URL } from "@/lib/api";
import type { ReceiptData } from "./ReceiptView";

export const STAFF_SESSION_KEY = "fullshelf_staff_session";

export type SaleableProduct = {
  productId: number;
  name: string;
  unit: "KG" | "UNIT";
  price: number;
  stock: number;
};

export type PaymentMethod = "CASH" | "MOMO";

export type ConfirmPayload = {
  lines: { productId: number; quantity: number; discount: number }[];
  paymentMethod: PaymentMethod;
};

// Thrown when the login behind the screen is no longer valid (a staff PIN
// session that ended, or an owner's Clerk session that expired).
export class SessionExpiredError extends Error {}

// What SalesScreen needs from the server, so the same screen can sell as staff
// (PIN session, called from the browser) or as the owner (Clerk login, called
// through Server Actions). Both throw SessionExpiredError on a 401.
export type SalesApi = {
  // null means the list could not be refreshed; the caller keeps what it has.
  listProducts: () => Promise<SaleableProduct[] | null>;
  // Throws Error(message) when the server rejects the sale.
  confirm: (payload: ConfirmPayload) => Promise<ReceiptData>;
};

export async function errorMessage(res: Response, fallback: string): Promise<string> {
  const body = await res.json().catch(() => null);
  return (body as { message?: string } | null)?.message ?? fallback;
}

function sessionHeaders(): HeadersInit {
  const token = sessionStorage.getItem(STAFF_SESSION_KEY);
  return token ? { "X-Staff-Session-Token": token } : {};
}

export const staffSalesApi: SalesApi = {
  async listProducts() {
    try {
      const res = await fetch(`${API_BASE_URL}/api/staff/sales`, { headers: sessionHeaders() });
      if (res.status === 401) throw new SessionExpiredError();
      return res.ok ? ((await res.json()) as SaleableProduct[]) : null;
    } catch (e) {
      if (e instanceof SessionExpiredError) throw e;
      return null;
    }
  },

  async confirm(payload) {
    const res = await fetch(`${API_BASE_URL}/api/staff/sales`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...sessionHeaders() },
      body: JSON.stringify(payload),
    });
    if (res.status === 401) throw new SessionExpiredError();
    if (!res.ok) throw new Error(await errorMessage(res, "Could not save the sale"));
    return (await res.json()) as ReceiptData;
  },
};
