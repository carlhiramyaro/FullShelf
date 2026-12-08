import type { ExpiryBatch } from "@/lib/expiry";

// Red = something's wrong (expired), orange = watch this. Always with a label.
export default function ExpiryBadge({ status }: { status: ExpiryBatch["status"] }) {
  if (status === "LATER") return null;
  return status === "EXPIRED" ? (
    <span className="shrink-0 rounded bg-error px-2 py-1 text-xs font-medium text-on-dark">⚠ Expired</span>
  ) : (
    <span className="shrink-0 rounded bg-alert px-2 py-1 text-xs font-medium text-ink">⚠ Expiring soon</span>
  );
}
