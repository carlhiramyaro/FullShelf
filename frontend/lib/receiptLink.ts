// A receipt opens from three places, so the link that opens it says where it
// came from and the receipt page builds its Back link from that. Only known
// values are read back, never a whole return URL.

type Origin =
  | { back: "day-close"; date: string }
  | {
      back: "history";
      product: number;
      from?: string;
      to?: string;
      type?: string;
      page?: string;
    };

type Query = Record<string, string | string[] | undefined>;

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const TYPE = /^[A-Z_]+$/;
const NUMBER = /^\d+$/;

export function receiptHref(receiptNumber: number, origin: Origin) {
  const qs = new URLSearchParams();
  for (const [key, value] of Object.entries(origin)) {
    if (value) qs.set(key, String(value));
  }
  return `/owner/sales/${receiptNumber}?${qs}`;
}

// Anything missing or malformed is dropped; with no usable origin, Back goes to Sales.
export function backLink(query: Query) {
  const read = (key: string, pattern: RegExp) => {
    const value = query[key];
    return typeof value === "string" && pattern.test(value) ? value : undefined;
  };

  if (query.back === "day-close") {
    const date = read("date", DATE);
    return { href: date ? `/owner/day-close?date=${date}` : "/owner/day-close", label: "Day close" };
  }

  const product = read("product", NUMBER);
  if (query.back === "history" && product) {
    const qs = new URLSearchParams();
    for (const [key, pattern] of [["from", DATE], ["to", DATE], ["type", TYPE], ["page", NUMBER]] as const) {
      const value = read(key, pattern);
      if (value) qs.set(key, value);
    }
    const suffix = qs.size > 0 ? `?${qs}` : "";
    return { href: `/owner/products/${product}/history${suffix}`, label: "Product history" };
  }

  return { href: "/owner/sales", label: "Sales" };
}
