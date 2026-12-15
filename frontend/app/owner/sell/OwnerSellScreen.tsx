"use client";

import SalesScreen from "../../shop/SalesScreen";
import { SalesApi, SessionExpiredError } from "../../shop/salesApi";
import { confirmOwnerSale, listSellProducts } from "./actions";

// The owner's transport for the shared sales screen: Server Actions instead of
// browser fetches. No idle lock and no PIN, because the Clerk login already
// says who is selling.
const ownerSalesApi: SalesApi = {
  async listProducts() {
    const result = await listSellProducts();
    if ("expired" in result) throw new SessionExpiredError();
    return "products" in result ? result.products : null;
  },
  async confirm(payload) {
    const result = await confirmOwnerSale(payload);
    if ("expired" in result) throw new SessionExpiredError();
    if ("error" in result) throw new Error(result.error);
    return result.receipt;
  },
};

// A reload sends a signed-out owner to Clerk's sign-in through the proxy.
function reloadPage() {
  window.location.reload();
}

export default function OwnerSellScreen({ ownerId, ownerName }: { ownerId: number; ownerName: string }) {
  return (
    <SalesScreen
      staff={{ id: ownerId, name: ownerName }}
      onSwitchUser={reloadPage}
      api={ownerSalesApi}
      ownerMode
    />
  );
}
