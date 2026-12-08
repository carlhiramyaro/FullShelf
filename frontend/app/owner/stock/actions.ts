"use server";

import { auth } from "@clerk/nextjs/server";
import { revalidatePath } from "next/cache";
import { API_BASE_URL } from "@/lib/api";

// Returns the message when the save is rejected, so the form can show it inline.
export async function setOpeningStockAction(formData: FormData): Promise<string | undefined> {
  const field = (name: string) => String(formData.get(name) ?? "").trim();
  const ids = Array.from(formData.keys())
    .filter((key) => key.startsWith("qty-"))
    .map((key) => key.slice("qty-".length));

  // A date on a line with no quantity would otherwise be dropped without a word.
  if (ids.some((id) => field(`exp-${id}`) !== "" && field(`qty-${id}`) === "")) {
    return "A line has an expiry date but no quantity. Enter the quantity or clear the date.";
  }

  const entries = ids
    .filter((id) => field(`qty-${id}`) !== "")
    .map((id) => ({
      productId: Number(id),
      quantity: Number(field(`qty-${id}`)),
      expiryDate: field(`exp-${id}`) || null,
    }));

  if (entries.length === 0) {
    return;
  }

  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}/api/owner/stock/opening`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ entries }),
  });
  if (!res.ok) {
    const body = await res.json().catch(() => null);
    return body?.message ?? "That opening stock could not be saved";
  }
  revalidatePath("/owner/stock");
  revalidatePath("/owner/expiry");
  revalidatePath("/owner");
}
