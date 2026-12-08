export type ExpiryBatch = {
  id: number;
  productId: number;
  productName: string;
  unit: "KG" | "UNIT";
  quantity: number;
  remaining: number;
  expiryDate: string;
  daysLeft: number;
  status: "EXPIRED" | "SOON" | "LATER";
};

export function formatDate(isoDate: string) {
  return new Date(`${isoDate}T00:00:00Z`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
    year: "numeric",
    timeZone: "UTC",
  });
}

// "about", because the ledger can't say which delivery a sale came from.
export function aboutLeft(batch: ExpiryBatch) {
  return `about ${batch.remaining} ${batch.unit === "KG" ? "kg" : "units"}`;
}

export function whenText(batch: ExpiryBatch) {
  const { daysLeft } = batch;
  if (daysLeft === 0) return "expires today";
  const days = Math.abs(daysLeft) === 1 ? "day" : "days";
  return daysLeft < 0 ? `${-daysLeft} ${days} ago` : `in ${daysLeft} ${days}`;
}
