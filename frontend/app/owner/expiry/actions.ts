"use server";

import { auth } from "@clerk/nextjs/server";
import { revalidatePath } from "next/cache";
import { API_BASE_URL } from "@/lib/api";

export type ExpiryFormState = {
  error?: string;
  saved?: boolean;
  values?: { quantity: string; expiryDate: string };
};

async function post(path: string, body?: unknown): Promise<string | null> {
  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}${path}`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (res.ok) {
    revalidatePath("/owner/expiry");
    revalidatePath("/owner");
    return null;
  }
  const error = await res.json().catch(() => null);
  return error?.message ?? "That could not be saved";
}

// With an id it edits that entry, without one it adds a new one.
export async function saveExpiryAction(
  _prev: ExpiryFormState,
  formData: FormData,
): Promise<ExpiryFormState> {
  const id = String(formData.get("batchId") ?? "");
  const productId = Number(formData.get("productId"));
  const values = {
    quantity: String(formData.get("quantity") ?? ""),
    expiryDate: String(formData.get("expiryDate") ?? ""),
  };
  if (!id && !productId) {
    return { error: "Pick a product", values };
  }
  const body = {
    quantity: values.quantity === "" ? null : Number(values.quantity),
    expiryDate: values.expiryDate === "" ? null : values.expiryDate,
  };
  const error = id
    ? await post(`/api/owner/expiry/${id}`, body)
    : await post("/api/owner/expiry", { productId, ...body });
  return error ? { error, values } : { saved: true };
}

export async function removeExpiryAction(
  _prev: ExpiryFormState,
  formData: FormData,
): Promise<ExpiryFormState> {
  const error = await post(`/api/owner/expiry/${formData.get("batchId")}/remove`);
  return error ? { error } : { saved: true };
}
