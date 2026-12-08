import { auth } from "@clerk/nextjs/server";
import { API_BASE_URL } from "@/lib/api";
import { ProductSearch, SearchMatch } from "../_components/ProductSearch";
import OpeningStockForm from "./OpeningStockForm";

type ProductOpeningStatus = {
  productId: number;
  name: string;
  unit: "KG" | "UNIT";
  alreadySet: boolean;
  currentBalance: number;
};

async function fetchOpeningStock(): Promise<ProductOpeningStatus[]> {
  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}/api/owner/stock/opening`, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
  });
  if (!res.ok) {
    throw new Error(`Failed to load opening stock: ${res.status}`);
  }
  return res.json();
}

export default async function OpeningStockPage() {
  const products = await fetchOpeningStock();
  const unset = products.filter((product) => !product.alreadySet);
  const set = products.filter((product) => product.alreadySet);

  return (
    <div className="mx-auto max-w-2xl">
      <h1 className="mb-2 text-2xl font-semibold text-ink">Opening stock</h1>
      <p className="mb-6 text-sm text-ink/60">
        One-time starting balance per product, keyed from a real count on the day. Fill in
        whichever products you&apos;ve counted so far — the rest can wait until next time. An
        expiry date is optional.
      </p>

      <ProductSearch>
      {unset.length > 0 && (
        <OpeningStockForm>
          {unset.map((product) => (
            <SearchMatch key={product.productId} name={product.name}>
            <div className="flex flex-wrap items-end justify-between gap-2 text-sm text-ink/70">
              <span className="self-center">
                {product.name}{" "}
                <span className="text-ink/40">({product.unit === "KG" ? "kg" : "units"})</span>
              </span>
              <span className="flex flex-wrap items-end gap-2">
                <input
                  name={`qty-${product.productId}`}
                  type="number"
                  step="0.01"
                  min="0"
                  placeholder="not counted yet"
                  aria-label={`Opening quantity of ${product.name}`}
                  className="w-32 rounded border border-ink/20 bg-bg px-2 py-1"
                />
                <label className="flex flex-col text-xs text-ink/60">
                  Expires (optional)
                  <input
                    name={`exp-${product.productId}`}
                    type="date"
                    className="w-40 rounded border border-ink/20 bg-bg px-2 py-1 text-sm"
                  />
                </label>
              </span>
            </div>
            </SearchMatch>
          ))}
        </OpeningStockForm>
      )}

      {set.length > 0 && (
        <div className="rounded-lg border border-ink/10 p-4">
          <h2 className="mb-3 text-sm font-medium text-ink/70">Already set</h2>
          <ul className="flex flex-col gap-1 text-sm text-ink/60">
            {set.map((product) => (
              <SearchMatch
                key={product.productId}
                name={product.name}
                as="li"
                className="flex justify-between"
              >
                <span>{product.name}</span>
                <span>
                  {product.currentBalance} {product.unit === "KG" ? "kg" : "units"}
                </span>
              </SearchMatch>
            ))}
          </ul>
        </div>
      )}
      </ProductSearch>

      {products.length === 0 && <p className="text-sm text-ink/50">No active products yet.</p>}
    </div>
  );
}
