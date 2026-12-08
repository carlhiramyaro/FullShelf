import { auth } from "@clerk/nextjs/server";
import Link from "next/link";
import { API_BASE_URL } from "@/lib/api";
import type { ExpiryBatch } from "@/lib/expiry";
import type { ComboProduct } from "../stock/receive/ProductCombobox";
import AddExpiryForm from "./AddExpiryForm";
import BatchRow from "./BatchRow";

async function fetchOwner<T>(path: string): Promise<T> {
  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}${path}`, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
  });
  if (!res.ok) {
    throw new Error(`Failed to load ${path}: ${res.status}`);
  }
  return res.json();
}

export default async function ExpiryPage() {
  const [batches, products] = await Promise.all([
    fetchOwner<ExpiryBatch[]>("/api/owner/expiry"),
    // The active product list Receive stock already serves.
    fetchOwner<ComboProduct[]>("/api/owner/stock/receive"),
  ]);
  const onShelf = batches.filter((b) => b.remaining > 0);
  const groups = [
    { title: "Expired", rows: onShelf.filter((b) => b.status === "EXPIRED") },
    { title: "Expiring soon", rows: onShelf.filter((b) => b.status === "SOON") },
    { title: "Later", rows: onShelf.filter((b) => b.status === "LATER") },
  ];
  const soldOut = batches.filter((b) => b.remaining <= 0);

  return (
    <div className="mx-auto max-w-2xl">
      <h1 className="mb-2 text-2xl font-semibold text-ink">Expiry dates</h1>
      <p className="mb-6 text-sm text-ink/60">
        Amounts left are estimates: the stock that expires soonest is assumed to sell first. If you
        throw some out, record it under{" "}
        <Link href="/owner/stock/write-off" className="underline">
          Write off
        </Link>{" "}
        so your stock stays right.
      </p>

      <h2 className="mb-2 text-sm font-medium text-ink/70">Date stock already in the shop</h2>
      <div className="mb-8">
        <AddExpiryForm products={products} />
      </div>

      {batches.length === 0 && (
        <p className="text-sm text-ink/60">
          No expiry dates yet. Add one above, or enter it when you receive a delivery.
        </p>
      )}

      {groups
        .filter((g) => g.rows.length > 0)
        .map((group) => (
          <section key={group.title} className="mb-6">
            <h2 className="mb-2 text-sm font-medium text-ink/70">{group.title}</h2>
            <ul className="flex flex-col gap-2">
              {group.rows.map((b) => (
                <BatchRow key={b.id} batch={b} />
              ))}
            </ul>
          </section>
        ))}

      {soldOut.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm font-medium text-ink/70">
            Probably sold out ({soldOut.length})
          </summary>
          <ul className="mt-2 flex flex-col gap-2">
            {soldOut.map((b) => (
              <BatchRow key={b.id} batch={b} />
            ))}
          </ul>
        </details>
      )}
    </div>
  );
}
