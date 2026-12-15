import { auth } from "@clerk/nextjs/server";
import { API_BASE_URL } from "@/lib/api";
import OwnerSellScreen from "./OwnerSellScreen";

type OwnerProfile = { id: number; name: string };

// The owner at the counter. The same tiles, order panel and receipt as the
// staff screen, tagged with the owner's own name.
export default async function SellPage() {
  const { getToken } = await auth();
  const res = await fetch(`${API_BASE_URL}/api/owner/me`, {
    headers: { Authorization: `Bearer ${await getToken()}` },
    cache: "no-store",
  });
  if (!res.ok) {
    throw new Error(`Failed to load owner profile: ${res.status}`);
  }
  const owner = (await res.json()) as OwnerProfile;

  return <OwnerSellScreen ownerId={owner.id} ownerName={owner.name} />;
}
