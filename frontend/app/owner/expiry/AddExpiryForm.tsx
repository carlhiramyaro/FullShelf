"use client";

import { useActionState, useRef, useState } from "react";
import ProductCombobox, { ComboProduct } from "../stock/receive/ProductCombobox";
import { ExpiryFormState, saveExpiryAction } from "./actions";

const initialState: ExpiryFormState = {};

// For stock already on the shelf. New deliveries are dated on Receive stock.
export default function AddExpiryForm({ products }: { products: ComboProduct[] }) {
  const [productId, setProductId] = useState<number | "">("");
  const [query, setQuery] = useState("");
  const [quantity, setQuantity] = useState("");
  const productRef = useRef<HTMLInputElement>(null);
  const quantityRef = useRef<HTMLInputElement>(null);

  const [state, formAction, pending] = useActionState(
    async (prev: ExpiryFormState, formData: FormData) => {
      const next = await saveExpiryAction(prev, formData);
      if (next.saved) {
        setProductId("");
        setQuery("");
        setQuantity("");
      }
      return next;
    },
    initialState,
  );
  const unit = products.find((p) => p.productId === productId)?.unit;

  return (
    <form action={formAction} className="flex flex-col gap-3 rounded-lg border border-ink/10 p-4">
      <input type="hidden" name="productId" value={productId} />
      <ProductCombobox
        products={products}
        query={query}
        onQueryChange={setQuery}
        selectedId={productId}
        onSelect={(id) => {
          setProductId(id);
          // Starts as everything in stock; she lowers it when only some has this date.
          const balance = products.find((p) => p.productId === id)?.currentBalance ?? 0;
          setQuantity(balance > 0 ? String(balance) : "");
        }}
        onPicked={() => quantityRef.current?.focus()}
        inputRef={productRef}
      />
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col text-sm text-ink/70">
          How much ({unit === "UNIT" ? "units" : unit === "KG" ? "kg" : "kg or units"})
          <input
            ref={quantityRef}
            name="quantity"
            type="number"
            inputMode="decimal"
            step="0.01"
            min="0.01"
            placeholder="all in stock"
            value={quantity}
            onChange={(e) => setQuantity(e.target.value)}
            className="w-32 rounded border border-ink/20 bg-bg px-2 py-1"
          />
        </label>
        <label className="flex flex-col text-sm text-ink/70">
          Expires on
          <input
            name="expiryDate"
            type="date"
            required
            defaultValue={state.values?.expiryDate ?? ""}
            className="rounded border border-ink/20 bg-bg px-2 py-1"
          />
        </label>
        <button
          type="submit"
          disabled={pending}
          className="rounded bg-primary px-4 py-1.5 text-sm text-on-dark disabled:opacity-50"
        >
          {pending ? "Saving…" : "Add date"}
        </button>
      </div>
      <p className="text-xs text-ink/60">
        The amount starts as everything in stock. Lower it if only some has this date.
      </p>
      {state.error && (
        <p role="alert" className="text-sm text-error">
          ⚠ {state.error}
        </p>
      )}
      {state.saved && <p className="text-sm text-primary">✓ Saved.</p>}
    </form>
  );
}
