"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { matchesQuery } from "@/lib/search";
import ReceiptView, { ReceiptData } from "./ReceiptView";
import {
  PaymentMethod,
  SaleableProduct,
  SalesApi,
  SessionExpiredError,
  ShopLockedError,
  SHOP_ON_HOLD_MESSAGE,
  staffSalesApi,
} from "./salesApi";
import TodaysSalesScreen from "./TodaysSalesScreen";

type CartLine = {
  productId: number;
  name: string;
  unit: "KG" | "UNIT";
  price: number;
  quantity: number;
  discount: string;
};

// The staff-facing confirm screen from mvp.md's "Staff screen": tap a
// product tile, adjust its quantity/discount in the cart below, Confirm
// saves the sale. No server-side balance check backs this — mvp.md allows
// selling past zero, and flagging it is a later (Phase F) dashboard concern.
//
// The same screen serves the owner's Sell page. `api` says how to reach the
// server, and `ownerMode` swaps the staff-only controls: no "Switch user"
// (the owner's Clerk login identifies them, and there is no idle lock), and
// "Today's sales" becomes a link to the owner's own sales list.
export default function SalesScreen({
  staff,
  onSwitchUser,
  api = staffSalesApi,
  ownerMode = false,
}: {
  staff: { id: number; name: string };
  onSwitchUser: () => void;
  api?: SalesApi;
  ownerMode?: boolean;
}) {
  const [products, setProducts] = useState<SaleableProduct[]>([]);
  const [cart, setCart] = useState<CartLine[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [receipt, setReceipt] = useState<ReceiptData | null>(null);
  const [showTodaysSales, setShowTodaysSales] = useState(false);
  const [query, setQuery] = useState("");
  const [orderOpen, setOrderOpen] = useState(false);
  // Cash is the default so the common case stays one tap. "received" is only
  // for the change calculation: it is never sent to the server or stored.
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>("CASH");
  const [received, setReceived] = useState("");
  const searchRef = useRef<HTMLInputElement>(null);

  // Returns null when the list can't be refreshed, so a failed refresh after a
  // sale keeps the last figures on screen instead of blanking the tiles.
  const fetchProducts = useCallback(async (): Promise<SaleableProduct[] | null> => {
    try {
      return await api.listProducts();
    } catch (e) {
      // On hold: back to the roster, which shows the hold screen.
      if (e instanceof SessionExpiredError || e instanceof ShopLockedError) onSwitchUser();
      return null;
    }
  }, [api, onSwitchUser]);

  useEffect(() => {
    fetchProducts().then((list) => {
      if (list) setProducts(list);
    });
  }, [fetchProducts]);

  function addToCart(product: SaleableProduct) {
    setError(null);
    setCart((prev) => {
      if (prev.some((line) => line.productId === product.productId)) return prev;
      // Newest on top so the item just tapped is visible in a long order.
      return [
        { productId: product.productId, name: product.name, unit: product.unit, price: product.price, quantity: 1, discount: "" },
        ...prev,
      ];
    });
    setQuery("");
  }

  function updateQuantity(productId: number, quantity: number) {
    setCart((prev) => prev.map((line) => (line.productId === productId ? { ...line, quantity } : line)));
  }

  function updateDiscount(productId: number, discount: string) {
    setCart((prev) => prev.map((line) => (line.productId === productId ? { ...line, discount } : line)));
  }

  function removeLine(productId: number) {
    setCart((prev) => prev.filter((line) => line.productId !== productId));
  }

  function lineTotal(line: CartLine): number {
    const discount = Number(line.discount) || 0;
    return Math.max(0, line.quantity * line.price - discount);
  }

  const total = cart.reduce((sum, line) => sum + lineTotal(line), 0);

  // Confirm is disabled while a request is in flight so a fast double-tap
  // can't fire two sales — the only double-submit guard this slice needs;
  // a persisted idempotency key was judged unnecessary for the pilot.
  async function handleConfirm() {
    setBusy(true);
    setError(null);
    try {
      const saved = await api.confirm({
        lines: cart.map((line) => ({
          productId: line.productId,
          quantity: line.quantity,
          discount: line.discount ? Number(line.discount) : 0,
        })),
        paymentMethod,
      });
      setReceipt(saved);
      setCart([]);
      setPaymentMethod("CASH");
      setReceived("");
      setOrderOpen(false);
      fetchProducts().then((list) => {
        if (list) setProducts(list);
      });
    } catch (e) {
      if (e instanceof SessionExpiredError) {
        onSwitchUser();
        return;
      }
      // The order stays on screen: nothing was saved, and it is not lost.
      if (e instanceof ShopLockedError) {
        setError(SHOP_ON_HOLD_MESSAGE);
        return;
      }
      setError(e instanceof Error ? e.message : "Could not save the sale");
    } finally {
      setBusy(false);
    }
  }

  if (showTodaysSales) {
    return <TodaysSalesScreen onBack={() => setShowTodaysSales(false)} onSwitchUser={onSwitchUser} />;
  }

  if (receipt) {
    return (
      <ReceiptView
        receipt={receipt}
        footer={
          <>
            <button
              onClick={() => setReceipt(null)}
              className="rounded bg-primary px-4 py-2 text-on-dark"
            >
              New sale
            </button>
            {!ownerMode && (
              <button onClick={onSwitchUser} className="text-sm text-secondary underline">
                Switch user
              </button>
            )}
          </>
        }
      />
    );
  }

  const visible = products.filter((p) => matchesQuery(p.name, query));
  const itemCount = cart.length;

  return (
    // On the owner's page the screen sits under the phone top bar (h-14) and
    // beside the sidebar, and cancels the page padding so it fills the area.
    <div
      className={`flex flex-col bg-bg ${
        ownerMode ? "-m-4 h-[calc(100dvh-3.5rem)] md:-m-8 md:h-dvh" : "h-dvh"
      }`}
    >
      <div className="flex items-center justify-between p-4 pb-2">
        <p className="text-sm text-ink/50">
          {ownerMode ? "Selling as" : "Serving"}: <span className="font-medium text-ink">{staff.name}</span>
        </p>
        <div className="flex items-center gap-4">
          {ownerMode ? (
            <Link href="/owner/sales" className="text-sm text-secondary underline">
              All sales
            </Link>
          ) : (
            <>
              <button onClick={() => setShowTodaysSales(true)} className="text-sm text-secondary underline">
                Today&apos;s sales
              </button>
              <button onClick={onSwitchUser} className="text-sm text-secondary underline">
                Switch user
              </button>
            </>
          )}
        </div>
      </div>

      <div className="flex min-h-0 flex-1 flex-col md:grid md:grid-cols-[1fr_minmax(320px,380px)]">
        <div className="flex min-h-0 flex-1 flex-col gap-3 p-4 pt-2">
          <div className="relative">
            <input
              ref={searchRef}
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search products…"
              aria-label="Search products"
              className="w-full rounded-lg border border-ink/20 bg-bg px-3 py-2 pr-10 text-ink [&::-webkit-search-cancel-button]:appearance-none"
            />
            {query && (
              <button
                onClick={() => {
                  setQuery("");
                  searchRef.current?.focus();
                }}
                aria-label="Clear search"
                className="absolute right-2 top-1/2 -translate-y-1/2 px-2 text-lg text-secondary"
              >
                ×
              </button>
            )}
          </div>

          <div className="grid min-h-0 flex-1 auto-rows-min grid-cols-2 gap-3 overflow-y-auto sm:grid-cols-3">
            {visible.map((product) => {
              const orderLine = cart.find((line) => line.productId === product.productId);
              const inOrder = orderLine !== undefined;
              // Ledger balance minus what is already in this order, so the tile counts down as items are added.
              const left = Math.round((product.stock - (orderLine?.quantity ?? 0)) * 100) / 100;
              return (
                <button
                  key={product.productId}
                  onClick={() => addToCart(product)}
                  className={`rounded-lg border p-4 text-left shadow-sm hover:bg-secondary/10 ${
                    inOrder ? "border-primary bg-primary/5" : "border-ink/10"
                  }`}
                >
                  <p className="font-medium text-ink">{product.name}</p>
                  <p className="text-xs text-ink/50">
                    GH₵{product.price.toFixed(2)} / {product.unit === "UNIT" ? "unit" : "kg"}
                  </p>
                  <p className="mt-1 text-xs font-medium text-primary">
                    {left <= 0 ? `Out of stock (${left})` : `${left} ${product.unit === "UNIT" ? "left" : "kg left"}`}
                  </p>
                  {inOrder && <p className="mt-1 text-xs font-medium text-primary">✓ In order</p>}
                </button>
              );
            })}
            {products.length === 0 && (
              <p className="col-span-full text-center text-sm text-ink/50">No products set up yet.</p>
            )}
            {products.length > 0 && visible.length === 0 && (
              <p className="col-span-full text-center text-sm text-ink/50">
                No products match &quot;{query}&quot;
              </p>
            )}
          </div>
        </div>

        {/* One OrderPanel instance: a side column from md up, a full-screen
            overlay on phones when opened from the bottom bar. */}
        <div
          className={
            orderOpen
              ? `fixed inset-x-0 bottom-0 z-10 flex flex-col bg-bg md:static md:z-auto ${
                  ownerMode ? "top-14" : "top-0"
                }`
              : "hidden min-h-0 flex-col border-l border-ink/10 md:flex"
          }
        >
          <OrderPanel
            cart={cart}
            total={total}
            busy={busy}
            error={error}
            paymentMethod={paymentMethod}
            received={received}
            onPaymentMethodChange={setPaymentMethod}
            onReceivedChange={setReceived}
            onConfirm={handleConfirm}
            onClose={() => setOrderOpen(false)}
            onQuantityChange={updateQuantity}
            onDiscountChange={updateDiscount}
            onRemove={removeLine}
          />
        </div>
      </div>

      {itemCount > 0 && (
        <div className="flex items-center justify-between gap-3 border-t border-ink/10 bg-bg p-3 md:hidden">
          <p className="font-medium text-ink">
            {itemCount} {itemCount === 1 ? "item" : "items"} · GH₵{total.toFixed(2)}
          </p>
          <button
            onClick={() => setOrderOpen(true)}
            className="rounded bg-secondary px-4 py-2 font-medium text-on-dark"
          >
            View order ▸
          </button>
        </div>
      )}
    </div>
  );
}

function OrderPanel({
  cart,
  total,
  busy,
  error,
  paymentMethod,
  received,
  onPaymentMethodChange,
  onReceivedChange,
  onConfirm,
  onClose,
  onQuantityChange,
  onDiscountChange,
  onRemove,
}: {
  cart: CartLine[];
  total: number;
  busy: boolean;
  error: string | null;
  paymentMethod: PaymentMethod;
  received: string;
  onPaymentMethodChange: (method: PaymentMethod) => void;
  onReceivedChange: (received: string) => void;
  onConfirm: () => void;
  onClose: () => void;
  onQuantityChange: (productId: number, quantity: number) => void;
  onDiscountChange: (productId: number, discount: string) => void;
  onRemove: (productId: number) => void;
}) {
  // Whole pesewas, so 0.1 + 0.2 style float noise never shows up as change.
  const totalPesewas = Math.round(total * 100);
  const receivedPesewas = Math.round((Number(received) || 0) * 100);
  const diffPesewas = receivedPesewas - totalPesewas;

  return (
    <>
      <div className="flex items-center justify-between p-4 pb-2">
        <h2 className="font-semibold text-ink">Order</h2>
        <button onClick={onClose} className="text-sm text-secondary underline md:hidden">
          ← Add more
        </button>
      </div>

      <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-4">
        {cart.length === 0 && <p className="text-sm text-ink/50">Tap a product to add it</p>}
        {cart.map((line) => (
          <CartLineRow
            key={line.productId}
            line={line}
            onQuantityChange={(q) => onQuantityChange(line.productId, q)}
            onDiscountChange={(d) => onDiscountChange(line.productId, d)}
            onRemove={() => onRemove(line.productId)}
          />
        ))}
      </div>

      <div className="flex flex-col gap-3 border-t border-ink/10 p-4">
        {error && <p className="text-sm text-ink">⚠ {error}</p>}
        <p className="text-2xl font-semibold text-primary">Total: GH₵{total.toFixed(2)}</p>

        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-sm text-ink/70">Paid by</legend>
          <div className="flex gap-2">
            {(["CASH", "MOMO"] as const).map((method) => {
              const selected = paymentMethod === method;
              return (
                <button
                  key={method}
                  type="button"
                  aria-pressed={selected}
                  onClick={() => onPaymentMethodChange(method)}
                  className={`flex-1 rounded border px-3 py-2 text-sm font-medium ${
                    selected ? "border-secondary bg-secondary text-on-dark" : "border-ink/20 text-ink"
                  }`}
                >
                  {selected ? "✓ " : ""}
                  {method === "CASH" ? "Cash" : "MoMo"}
                </button>
              );
            })}
          </div>

          {paymentMethod === "CASH" && (
            <>
              <label className="flex items-center gap-2 text-sm text-ink/70">
                Amount received (GH₵)
                <input
                  type="number"
                  inputMode="decimal"
                  step="0.01"
                  min="0"
                  value={received}
                  onChange={(e) => onReceivedChange(e.target.value)}
                  {...doneKeyProps}
                  placeholder="0.00"
                  className="w-28 rounded border border-ink/20 bg-bg px-2 py-1 text-base text-ink"
                />
              </label>
              {received !== "" && cart.length > 0 && (
                <p className="text-sm font-medium text-ink">
                  {diffPesewas >= 0
                    ? `Change due: GH₵${(diffPesewas / 100).toFixed(2)}`
                    : `⚠ Short by GH₵${(-diffPesewas / 100).toFixed(2)}`}
                </p>
              )}
            </>
          )}
        </fieldset>

        <button
          onClick={onConfirm}
          disabled={busy || cart.length === 0}
          className="rounded bg-primary px-6 py-3 font-medium text-on-dark disabled:opacity-50"
        >
          {busy ? "Saving…" : "Confirm"}
        </button>
      </div>
    </>
  );
}

// Android's check/Done key on a number field sends Enter (some keyboards send
// key "Unidentified" with keyCode 13) but does not close the keyboard by itself,
// so it kept covering Confirm. Blurring is what closes it.
const doneKeyProps = {
  enterKeyHint: "done" as const,
  onKeyDown: (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "Enter" || e.keyCode === 13) {
      e.preventDefault();
      e.currentTarget.blur();
    }
  },
};

function CartLineRow({
  line,
  onQuantityChange,
  onDiscountChange,
  onRemove,
}: {
  line: CartLine;
  onQuantityChange: (quantity: number) => void;
  onDiscountChange: (discount: string) => void;
  onRemove: () => void;
}) {
  const [freeEntry, setFreeEntry] = useState(String(line.quantity));

  return (
    <div className="flex flex-col gap-2 border-b border-ink/10 pb-3 last:border-0 last:pb-0">
      <div className="flex items-center justify-between">
        <p className="font-medium text-ink">{line.name}</p>
        <button onClick={onRemove} className="text-xs text-secondary underline">
          Remove
        </button>
      </div>

      {line.unit === "KG" ? (
        <div className="flex flex-wrap items-center gap-2">
          {[0.5, 1, 2].map((amount) => (
            <button
              key={amount}
              onClick={() => {
                onQuantityChange(amount);
                setFreeEntry(String(amount));
              }}
              className={`rounded border px-3 py-1 text-sm ${
                line.quantity === amount ? "border-primary bg-primary/10" : "border-ink/20"
              }`}
            >
              {amount} kg
            </button>
          ))}
          <input
            type="number"
            step="0.01"
            min="0.01"
            value={freeEntry}
            onChange={(e) => {
              setFreeEntry(e.target.value);
              const value = Number(e.target.value);
              if (e.target.value && !Number.isNaN(value) && value > 0) onQuantityChange(value);
            }}
            {...doneKeyProps}
            className="w-20 rounded border border-ink/20 bg-bg px-2 py-1 text-base"
          />
        </div>
      ) : (
        <div className="flex items-center gap-3">
          <button
            onClick={() => onQuantityChange(Math.max(1, line.quantity - 1))}
            className="h-8 w-8 rounded border border-ink/20 text-lg"
          >
            −
          </button>
          <span className="w-8 text-center">{line.quantity}</span>
          <button
            onClick={() => onQuantityChange(line.quantity + 1)}
            className="h-8 w-8 rounded border border-ink/20 text-lg"
          >
            +
          </button>
        </div>
      )}

      <label className="flex items-center gap-2 text-sm text-ink/70">
        Discount (GH₵)
        <input
          type="number"
          step="0.01"
          min="0"
          value={line.discount}
          onChange={(e) => onDiscountChange(e.target.value)}
          {...doneKeyProps}
          placeholder="0.00"
          className="w-24 rounded border border-ink/20 bg-bg px-2 py-1 text-base"
        />
      </label>

      <p className="text-sm text-ink/50">
        {line.quantity} × GH₵{line.price.toFixed(2)} = GH₵{(line.quantity * line.price).toFixed(2)}
        {Number(line.discount) > 0 && <> − GH₵{Number(line.discount).toFixed(2)} discount</>}
      </p>
    </div>
  );
}
