"use client";

import { useActionState, useState } from "react";
import { aboutLeft, ExpiryBatch, formatDate, whenText } from "@/lib/expiry";
import ExpiryBadge from "../_components/ExpiryBadge";
import { ExpiryFormState, removeExpiryAction, saveExpiryAction } from "./actions";

const initialState: ExpiryFormState = {};

export default function BatchRow({ batch }: { batch: ExpiryBatch }) {
  const [editing, setEditing] = useState(false);
  const [saveState, saveAction, saving] = useActionState(
    async (prev: ExpiryFormState, formData: FormData) => {
      const next = await saveExpiryAction(prev, formData);
      if (next.saved) setEditing(false);
      return next;
    },
    initialState,
  );
  const [removeState, removeAction, removing] = useActionState(removeExpiryAction, initialState);
  const error = saveState.error ?? removeState.error;
  const unit = batch.unit === "KG" ? "kg" : "units";

  return (
    <li className="rounded-lg border border-ink/10 p-3">
      <div className="flex items-start justify-between gap-3">
        <span className="min-w-0">
          <span className="font-medium text-ink">{batch.productName}</span>
          <span className="block text-sm text-ink/70">
            {batch.remaining > 0 ? `${aboutLeft(batch)} left` : "probably sold out"} ·{" "}
            {formatDate(batch.expiryDate)} ({whenText(batch)})
          </span>
          <span className="block text-xs text-ink/60">
            entered as {batch.quantity} {unit}
          </span>
        </span>
        {batch.remaining > 0 && <ExpiryBadge status={batch.status} />}
      </div>

      {editing ? (
        <form action={saveAction} className="mt-3 flex flex-wrap items-end gap-3">
          <input type="hidden" name="batchId" value={batch.id} />
          <label className="flex flex-col text-xs text-ink/70">
            How much ({unit})
            <input
              name="quantity"
              type="number"
              step="0.01"
              min="0.01"
              required
              defaultValue={saveState.values?.quantity ?? batch.quantity}
              className="w-28 rounded border border-ink/20 bg-bg px-2 py-1 text-sm"
            />
          </label>
          <label className="flex flex-col text-xs text-ink/70">
            Expires on
            <input
              name="expiryDate"
              type="date"
              required
              defaultValue={saveState.values?.expiryDate ?? batch.expiryDate}
              className="rounded border border-ink/20 bg-bg px-2 py-1 text-sm"
            />
          </label>
          <button
            type="submit"
            disabled={saving}
            className="rounded bg-primary px-3 py-1.5 text-xs text-on-dark disabled:opacity-50"
          >
            {saving ? "Saving…" : "Save"}
          </button>
          <button
            type="button"
            onClick={() => setEditing(false)}
            className="rounded px-3 py-1.5 text-xs text-ink/60 hover:bg-ink/5"
          >
            Cancel
          </button>
        </form>
      ) : (
        <div className="mt-3 flex gap-2">
          <button
            type="button"
            onClick={() => setEditing(true)}
            className="rounded border border-secondary px-3 py-1 text-xs text-secondary hover:bg-secondary/10"
          >
            Edit
          </button>
          <form action={removeAction}>
            <input type="hidden" name="batchId" value={batch.id} />
            <button
              type="submit"
              disabled={removing}
              className="rounded border border-secondary px-3 py-1 text-xs text-secondary hover:bg-secondary/10 disabled:opacity-50"
            >
              {removing ? "Removing…" : "It's gone, remove"}
            </button>
          </form>
        </div>
      )}
      {error && (
        <p role="alert" className="mt-2 text-xs text-error">
          ⚠ {error}
        </p>
      )}
    </li>
  );
}
