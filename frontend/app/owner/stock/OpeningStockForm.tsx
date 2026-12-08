"use client";

import { useState, useTransition, type FormEvent, type ReactNode } from "react";
import { setOpeningStockAction } from "./actions";

// Submits by hand rather than through <form action>, because React resets a form
// after an action: a rejected save would wipe every quantity and date typed.
export default function OpeningStockForm({ children }: { children: ReactNode }) {
  const [error, setError] = useState<string | null>(null);
  const [pending, startTransition] = useTransition();

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const formData = new FormData(event.currentTarget);
    startTransition(async () => {
      setError((await setOpeningStockAction(formData)) ?? null);
    });
  }

  return (
    <form onSubmit={onSubmit} className="mb-8 flex flex-col gap-3 rounded-lg border border-ink/10 p-4">
      {children}
      <button
        type="submit"
        disabled={pending}
        className="mt-2 self-start rounded bg-primary px-4 py-1.5 text-sm text-on-dark disabled:opacity-50"
      >
        {pending ? "Saving…" : "Save opening stock"}
      </button>
      {error && (
        <p role="alert" className="text-sm text-error">
          ⚠ {error}
        </p>
      )}
    </form>
  );
}
