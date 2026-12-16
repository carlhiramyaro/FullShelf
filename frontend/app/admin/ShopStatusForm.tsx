"use client";

import { useActionState, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { setStatusAction, AdminFormState } from "./actions";

export type ShopStatus = "ACTIVE" | "REMINDER" | "OWNER_LOCKED" | "FULL_LOCKED";

const OPTIONS: { value: ShopStatus; label: string; effect: string }[] = [
  { value: "ACTIVE", label: "Active", effect: "Everything works." },
  { value: "REMINDER", label: "Reminder", effect: "Everything works; the owner sees a payment-overdue banner." },
  {
    value: "OWNER_LOCKED",
    label: "Owner locked",
    effect: "The owner's screens and SMS alerts are off. The till keeps working, so sales stay recorded.",
  },
  {
    value: "FULL_LOCKED",
    label: "Fully locked",
    effect: "The owner's screens, SMS alerts AND the till are off. Staff cannot sell.",
  },
];

// Switched by hand, never by a date. Changing it takes effect on the shop's
// next request, so the confirm step spells out what it blocks.
export default function ShopStatusForm({ shopId, current }: { shopId: number; current: ShopStatus }) {
  const router = useRouter();
  const [state, formAction, pending] = useActionState(setStatusAction, {} as AdminFormState);

  // Ask the router for fresh server data after a successful save, so the status line and
  // the form's own state follow the new value without a manual page refresh.
  useEffect(() => {
    if (state.saved) router.refresh();
  }, [state, router]);
  const [target, setTarget] = useState<ShopStatus>(current);
  const changing = target !== current;
  const effect = OPTIONS.find((o) => o.value === target)?.effect;

  return (
    <form action={formAction} className="mt-3 flex flex-wrap items-end gap-3 border-t border-ink/10 pt-3">
      <input type="hidden" name="shopId" value={shopId} />
      <label className="flex flex-col text-xs text-ink/70">
        Status
        <select
          name="status"
          value={target}
          onChange={(e) => setTarget(e.target.value as ShopStatus)}
          className="rounded border border-ink/20 bg-bg px-2 py-1.5 text-sm text-ink"
        >
          {OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>
              {o.label}
            </option>
          ))}
        </select>
      </label>
      {changing && (
        <>
          <label className="flex flex-col text-xs text-ink/70">
            Note (optional)
            <input
              name="note"
              maxLength={500}
              placeholder="e.g. December unpaid"
              className="rounded border border-ink/20 bg-bg px-2 py-1.5 text-sm text-ink"
            />
          </label>
          <button
            type="submit"
            disabled={pending}
            className="rounded bg-primary px-4 py-1.5 text-sm font-medium text-on-dark disabled:opacity-60"
          >
            {pending ? "Saving…" : "Confirm change"}
          </button>
          <p className="w-full text-sm text-alert-text">⚠ {effect} Takes effect on their next request.</p>
        </>
      )}
      {state.saved && !changing && <p className="text-sm text-primary">✓ Status updated.</p>}
      {state.error && <p className="w-full text-sm text-error">⚠ {state.error}</p>}
    </form>
  );
}
