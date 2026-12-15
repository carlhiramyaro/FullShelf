"use server";

import { auth } from "@clerk/nextjs/server";
import { API_BASE_URL } from "@/lib/api";
import type { ReceiptData } from "../../shop/ReceiptView";
import type { ConfirmPayload, SaleableProduct } from "../../shop/salesApi";

// These run on the Next.js server and call the Spring backend with the owner's
// Clerk token, like every other owner action, so the browser never holds a
// bearer token and /api/owner/** needs no CORS. Server Actions are reachable by
// a direct POST, but the backend still checks the token and takes the shop
// from it, so nothing here is trusted.

export type ProductsResult = { products: SaleableProduct[] } | { expired: true } | { failed: true };
export type ConfirmResult = { receipt: ReceiptData } | { expired: true } | { error: string };

async function ownerHeaders(): Promise<Record<string, string>> {
  const { getToken } = await auth();
  return { Authorization: `Bearer ${await getToken()}` };
}

export async function listSellProducts(): Promise<ProductsResult> {
  try {
    const res = await fetch(`${API_BASE_URL}/api/owner/sell`, {
      headers: await ownerHeaders(),
      cache: "no-store",
    });
    if (res.status === 401 || res.status === 403) return { expired: true };
    if (!res.ok) return { failed: true };
    return { products: (await res.json()) as SaleableProduct[] };
  } catch {
    return { failed: true };
  }
}

export async function confirmOwnerSale(payload: ConfirmPayload): Promise<ConfirmResult> {
  try {
    const res = await fetch(`${API_BASE_URL}/api/owner/sell`, {
      method: "POST",
      headers: { ...(await ownerHeaders()), "Content-Type": "application/json" },
      body: JSON.stringify(payload),
      cache: "no-store",
    });
    if (res.status === 401 || res.status === 403) return { expired: true };
    if (!res.ok) {
      const body = await res.json().catch(() => null);
      return { error: (body as { message?: string } | null)?.message ?? "Could not save the sale" };
    }
    return { receipt: (await res.json()) as ReceiptData };
  } catch {
    return { error: "Could not reach the server. Check the connection and try again." };
  }
}
