"use server";

import { auth } from "@clerk/nextjs/server";
import { revalidatePath } from "next/cache";
import { API_BASE_URL } from "@/lib/api";

export type ReceiveStockState = {
  error?: string;
  result?: {
    actualQuantity: number;
    nominal: number | null;
    gap: number | null;
    // Amount added to clear a negative balance first, or null if none was.
    adjustment: number | null;
  };
};

export async function receiveStockAction(
  _prevState: ReceiveStockState,
  formData: FormData,
): Promise<ReceiveStockState> {
  const productId = Number(formData.get("productId"));
  const cartonCountRaw = String(formData.get("cartonCount") ?? "").trim();
  const actualQuantityRaw = String(formData.get("actualQuantity") ?? "").trim();
  const costRaw = String(formData.get("costPerUnit") ?? "").trim();

  const expiryDate = String(formData.get("expiryDate") ?? "");
  // Only sent as "clear" when she says the shelf was empty; anything else leaves the balance alone.
  const clearNegative = formData.get("negativeChoice") === "clear";

  if (!productId || actualQuantityRaw === "") {
    return { error: "Pick a product and enter the actual quantity received" };
  }

  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}/api/owner/stock/receive`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      productId,
      cartonCount: cartonCountRaw === "" ? null : Number(cartonCountRaw),
      actualQuantity: Number(actualQuantityRaw),
      // Blank is null: the product's cost is left as it is.
      costPerUnit: costRaw === "" ? null : Number(costRaw),
      expiryDate: expiryDate === "" ? null : expiryDate,
      clearNegative,
    }),
  });

  if (!res.ok) {
    const body = await res.json().catch(() => null);
    return { error: body?.message ?? "That delivery could not be saved" };
  }

  const result = await res.json();
  revalidatePath("/owner/stock/receive");
  revalidatePath("/owner/expiry");
  return {
    result: {
      actualQuantity: result.actualQuantity,
      nominal: result.nominal,
      gap: result.gap,
      adjustment: result.adjustment ?? null,
    },
  };
}
