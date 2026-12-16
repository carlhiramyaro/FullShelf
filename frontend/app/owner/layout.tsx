import { auth } from "@clerk/nextjs/server";
import { redirect } from "next/navigation";
import { API_BASE_URL } from "@/lib/api";
import OwnerNav from "./_components/OwnerNav";
import ShopOnHold from "./_components/ShopOnHold";

// A signed-in user the backend does not know as an owner (no shop, or a replaced
// login) is sent to /no-shop instead of hitting a 403 on every page.
export default async function OwnerLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  const { getToken } = await auth();
  const res = await fetch(`${API_BASE_URL}/api/owner/me`, {
    headers: { Authorization: `Bearer ${await getToken()}` },
    cache: "no-store",
  });
  if (res.status === 401 || res.status === 403) {
    redirect("/no-shop");
  }

  const me = (await res.json().catch(() => null)) as { shopStatus?: string; paidThrough?: string | null } | null;
  const status = me?.shopStatus ?? "ACTIVE";
  // The backend already refuses every other owner route for a locked shop.
  if (status === "OWNER_LOCKED" || status === "FULL_LOCKED") {
    return <ShopOnHold full={status === "FULL_LOCKED"} />;
  }

  return (
    <div className="min-h-screen bg-bg">
      <OwnerNav />
      <main className="p-4 md:ml-56 md:p-8">
        {status === "REMINDER" && (
          <p className="mb-4 rounded bg-alert p-3 text-sm font-medium text-ink">
            ⚠ Payment reminder: your FullShelf subscription is due
            {me?.paidThrough ? ` (paid through ${me.paidThrough})` : ""}. Please contact FullShelf to avoid your
            account being put on hold.
          </p>
        )}
        {children}
      </main>
    </div>
  );
}
