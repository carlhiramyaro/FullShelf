import { auth } from "@clerk/nextjs/server";
import { API_BASE_URL } from "@/lib/api";
import CreateShopForm from "./CreateShopForm";
import RelinkOwnerForm from "./RelinkOwnerForm";
import ShopStatusForm, { ShopStatus } from "./ShopStatusForm";
import PaidThroughForm from "./PaidThroughForm";

type ShopSummary = {
  id: number;
  name: string;
  createdAt: string;
  activeStaff: number;
  status: ShopStatus;
  statusChangedAt: string | null;
  paidThrough: string | null;
  owner: { name: string; email: string; phoneNumber: string | null; status: "active" | "pending" } | null;
};

async function fetchShops(): Promise<ShopSummary[]> {
  const { getToken } = await auth();
  const token = await getToken();
  const res = await fetch(`${API_BASE_URL}/api/admin/shops`, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
  });
  if (!res.ok) {
    throw new Error(`Failed to load shops: ${res.status}`);
  }
  return res.json();
}

const STATUS_LABEL: Record<ShopStatus, string> = {
  ACTIVE: "✓ Active",
  REMINDER: "⚠ Reminder",
  OWNER_LOCKED: "⛔ Owner locked",
  FULL_LOCKED: "⛔ Fully locked",
};

export default async function AdminPage() {
  const shops = await fetchShops();
  // UTC date, as everywhere in the app. Overdue is a label only: nothing acts on it.
  const today = new Date().toISOString().slice(0, 10);

  return (
    <div className="mx-auto max-w-3xl">
      <h1 className="mb-6 text-2xl font-semibold text-ink">Shops</h1>

      <div className="mb-8 rounded-lg border border-ink/10 p-4">
        <h2 className="mb-3 text-sm font-medium text-ink">Create a shop</h2>
        <CreateShopForm />
      </div>

      <ul className="flex flex-col gap-3">
        {shops.map((shop) => (
          <li key={shop.id} className="rounded-lg border border-ink/10 p-4">
            <div className="mb-2 flex flex-wrap items-baseline justify-between gap-2">
              <span className="font-medium text-ink">{shop.name}</span>
              <span className="text-xs text-ink/60">
                Created {shop.createdAt.slice(0, 10)} · {shop.activeStaff} active staff
              </span>
            </div>
            <p className="mb-3 text-sm text-ink/80">
              {shop.owner ? (
                <>
                  {shop.owner.name} ({shop.owner.email}){" "}
                  {shop.owner.status === "active" ? (
                    <span className="text-primary">✓ Signed in</span>
                  ) : (
                    <span className="text-alert-text">⏳ Waiting for first sign-in</span>
                  )}
                </>
              ) : (
                <span className="text-alert-text">⚠ No owner</span>
              )}
            </p>
            <p className="mb-1 text-sm text-ink/80">
              <span className={shop.status === "ACTIVE" ? "text-primary" : "text-alert-text"}>
                {STATUS_LABEL[shop.status]}
              </span>
              {" · "}
              {shop.paidThrough ? (
                <>
                  Paid through {shop.paidThrough}
                  {shop.paidThrough < today && shop.status === "ACTIVE" && (
                    <span className="text-alert-text"> · ⚠ Overdue (consider a reminder)</span>
                  )}
                  {shop.paidThrough < today && shop.status !== "ACTIVE" && (
                    <span className="text-alert-text"> · ⚠ Overdue</span>
                  )}
                </>
              ) : (
                "No paid-through date"
              )}
            </p>
            <RelinkOwnerForm shopId={shop.id} hasActiveOwner={shop.owner?.status === "active"} />
            <ShopStatusForm shopId={shop.id} current={shop.status} />
            <PaidThroughForm shopId={shop.id} paidThrough={shop.paidThrough} />
          </li>
        ))}
      </ul>
    </div>
  );
}
