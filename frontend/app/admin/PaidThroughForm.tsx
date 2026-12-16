"use client";

import { useActionState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { setPaidThroughAction, AdminFormState } from "./actions";

// A date Carl types ("paid up to"). Information only: nothing locks because of it.
export default function PaidThroughForm({ shopId, paidThrough }: { shopId: number; paidThrough: string | null }) {
  const router = useRouter();
  const [state, formAction, pending] = useActionState(setPaidThroughAction, {} as AdminFormState);

  // Ask the router for fresh server data after a successful save, so the status line and
  // the form's own state follow the new value without a manual page refresh.
  useEffect(() => {
    if (state.saved) router.refresh();
  }, [state, router]);

  return (
    <form action={formAction} className="mt-3 flex flex-wrap items-end gap-3">
      <input type="hidden" name="shopId" value={shopId} />
      <label className="flex flex-col text-xs text-ink/70">
        Paid through
        <input
          type="date"
          name="paidThrough"
          defaultValue={paidThrough ?? ""}
          key={paidThrough ?? "none"}
          className="rounded border border-ink/20 bg-bg px-2 py-1.5 text-sm text-ink"
        />
      </label>
      <button
        type="submit"
        disabled={pending}
        className="rounded border border-secondary px-3 py-1.5 text-sm text-secondary hover:bg-secondary/10 disabled:opacity-60"
      >
        {pending ? "Saving…" : "Save date"}
      </button>
      {state.saved && <p className="text-sm text-primary">✓ Saved.</p>}
      {state.error && <p className="w-full text-sm text-error">⚠ {state.error}</p>}
    </form>
  );
}
