// Competition-deck screenshots from the LOCAL app, showing the newer features
// (Cash/MoMo, costs, expenses, profit report, product history, carton gap).
// Run after seed-day.ts. Same safeguards as the other scripts: localhost only,
// Clerk development key only. Output goes to PITCH_OUT, not public/landing.
//
//   APP_BASE_URL=http://localhost:3000 PITCH_OUT=/some/dir npx tsx scripts/pitch-shots.ts
import { chromium, type BrowserContext, type Page } from "playwright";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { DEVICE_TOKEN_KEY } from "../lib/deviceToken";
import { APP, STAFF, api, guardLocal, owner, ownerSignInTicket, pairDevice, staffLogin, todayUtc } from "./lib";

const OUT = resolve(process.env.PITCH_OUT ?? resolve(__dirname, "../../.pitch-shots"));
const DESKTOP = { viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 };

type OwnerProduct = {
  id: number; name: string; unit: "KG" | "UNIT"; price: number; alertLevel: number;
  cartonWeight: number | null; costPrice: number | null; active: boolean;
  shelfLifeDays?: number | null; expiryWarningDays?: number | null;
};
type Saleable = { productId: number; name: string; unit: "KG" | "UNIT"; price: number; stock: number };

const asRequest = (p: OwnerProduct, over: Partial<{ cartonWeight: number; costPrice: number }> = {}) => ({
  name: p.name, unit: p.unit, price: p.price, alertLevel: p.alertLevel,
  cartonWeight: over.cartonWeight ?? p.cartonWeight, costPrice: over.costPrice ?? null,
  shelfLifeDays: p.shelfLifeDays ?? null, expiryWarningDays: p.expiryWarningDays ?? null,
});

async function settle(page: Page): Promise<void> {
  await page.waitForLoadState("networkidle");
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(500);
}
async function shot(page: Page, name: string): Promise<void> {
  await settle(page);
  await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
  await page.screenshot({ path: resolve(OUT, `${name}.png`) });
  console.log(`  saved ${name}.png`);
}

async function enrich(deviceToken: string): Promise<{ chickenId: number }> {
  const products = (await owner<OwnerProduct[]>("/api/owner/products")).filter((p) => p.active);

  // 1. Costs on every product that has none (about 70% of price), so profit can be worked out.
  let costed = 0;
  for (const p of products.filter((x) => x.costPrice == null)) {
    await owner(`/api/owner/products/${p.id}`, asRequest(p, { costPrice: Math.round(p.price * 0.7 * 100) / 100 }));
    costed++;
  }
  console.log(`  set a cost on ${costed} products`);

  // 2. One product sold in cartons of 10 kg, then a delivery that is 2.4 kg short.
  const chicken = products.find((p) => /frozen chicken/i.test(p.name)) ?? products.find((p) => p.unit === "KG");
  if (!chicken) throw new Error("No kg product to use for the carton delivery.");
  if (chicken.cartonWeight == null) {
    const fresh = (await owner<OwnerProduct[]>("/api/owner/products")).find((p) => p.id === chicken.id)!;
    await owner(`/api/owner/products/${chicken.id}`, asRequest(fresh, { cartonWeight: 10, costPrice: fresh.costPrice ?? undefined }));
  }
  await owner("/api/owner/stock/receive", { productId: chicken.id, cartonCount: 10, actualQuantity: 97.6 });
  console.log(`  received 10 cartons of ${chicken.name} as 97.6 kg (2.4 kg short)`);

  // 3. A few expenses, so profit is net of real costs.
  const today = todayUtc();
  for (const e of [
    { amount: 85, category: "TRANSPORT", paidFrom: "CASH", note: "Fuel for the delivery van" },
    { amount: 140, category: "ELECTRICITY_WATER", paidFrom: "CASH", note: "Prepaid electricity" },
    { amount: 400, category: "SALARIES", paidFrom: "MOMO", note: "Weekend wages" },
  ]) await owner("/api/owner/expenses", { expenseDate: today, ...e });
  console.log("  added 3 expenses");

  // 4. Sales through the till, half of them MoMo, now carrying a cost.
  const abena = await staffLogin(deviceToken, STAFF[0].name, STAFF[0].pin);
  const kofi = await staffLogin(deviceToken, STAFF[1].name, STAFF[1].pin);
  const sellable = (await api<Saleable[]>("/api/staff/sales", { auth: { device: deviceToken, staff: abena } }))
    .filter((p) => p.stock >= 8 && p.price >= 8);
  for (let i = 0; i < 16; i++) {
    const lines = [0, 1, 2].map((k) => {
      const p = sellable[(i * 5 + k * 11) % sellable.length];
      return { productId: p.productId, quantity: p.unit === "KG" ? [0.5, 1, 2][(i + k) % 3] : 1 + ((i + k) % 3), discount: 0 };
    });
    const unique = lines.filter((l, idx) => lines.findIndex((m) => m.productId === l.productId) === idx);
    await api("/api/staff/sales", {
      body: { lines: unique, paymentMethod: i % 2 === 0 ? "MOMO" : "CASH" },
      auth: { device: deviceToken, staff: i % 3 === 0 ? kofi : abena },
    });
  }
  console.log("  made 16 more sales (8 MoMo, 8 cash)");
  return { chickenId: chicken.id };
}

async function counterShot(context: BrowserContext, deviceToken: string): Promise<void> {
  await context.addInitScript(([key, token]) => localStorage.setItem(key, token), [DEVICE_TOKEN_KEY, deviceToken]);
  const page = await context.newPage();
  await page.goto(`${APP}/shop`);
  await page.getByRole("button", { name: STAFF[0].name }).click({ timeout: 20_000 });
  for (const d of STAFF[0].pin) await page.getByRole("button", { name: d, exact: true }).click();
  await page.getByPlaceholder("Search products…").waitFor();
  const tiles = page.locator("button", { hasText: /GH₵/ });
  const names = ["Fresh tomatoes", "Cream crackers", "Blue Band", "Frozen chicken"];
  for (const n of names) {
    const t = page.locator("button", { hasText: new RegExp(n, "i") }).filter({ hasText: /GH₵/ }).first();
    if (await t.count()) await t.click();
  }
  if ((await tiles.count()) === 0) throw new Error("No tiles on the counter.");
  const total = await page.getByText(/^Total: GH₵/).first().innerText();
  const amount = Math.ceil(parseFloat(total.replace(/[^\d.]/g, "")) / 50) * 50;
  await page.getByRole("button", { name: /Cash/ }).click();
  await page.getByLabel(/Amount received/).fill(String(amount));
  await shot(page, "01-counter-cash-change");
  await page.getByRole("button", { name: /MoMo/ }).click();
  await shot(page, "02-counter-momo");
}

async function main() {
  guardLocal();
  mkdirSync(OUT, { recursive: true });
  const device = await pairDevice();
  const browser = await chromium.launch();
  try {
    const { chickenId } = await enrich(device.deviceToken);
    console.log("Screens:");
    await counterShot(await browser.newContext(DESKTOP), device.deviceToken);

    const ctx = await browser.newContext(DESKTOP);
    const page = await ctx.newPage();
    await page.goto(`${APP}/sign-in?__clerk_ticket=${await ownerSignInTicket()}`);
    await page.waitForURL((u) => !u.pathname.startsWith("/sign-in"), { timeout: 30_000 });
    const close = await owner<{ sales: { receiptNumber: number; voided: boolean }[] }>(`/api/owner/day-close/${todayUtc()}`);
    const voided = close.sales.filter((s) => s.voided).sort((a, b) => b.receiptNumber - a.receiptNumber)[0];

    const pages: [string, string][] = [
      ["03-dashboard", "/owner"],
      ["04-reports-profit", "/owner/reports"],
      ["05-product-history", `/owner/products/${chickenId}/history`],
      ["06-expenses", "/owner/expenses"],
      ["07-day-close", `/owner/day-close?date=${todayUtc()}`],
      ["08-stock-levels", "/owner/stock/levels"],
    ];
    if (voided) pages.push(["09-voided-receipt", `/owner/sales/${voided.receiptNumber}`]);
    for (const [name, path] of pages) {
      await page.goto(`${APP}${path}`);
      await shot(page, name);
    }

    await page.goto(`${APP}/owner/stock/receive`);
    await page.getByRole("combobox").first().fill("Frozen chicken");
    await page.keyboard.press("Enter");
    await page.locator('input[name="cartonCount"]').fill("10");
    await page.locator('input[name="actualQuantity"]').fill("97.6");
    await shot(page, "10-receive-carton-gap");
  } finally {
    await browser.close();
    await device.revoke();
  }
  console.log(`Done. Images are in ${OUT}. Check each one before it goes anywhere.`);
}

main().catch((e) => {
  console.error(`\nPitch shots failed: ${e instanceof Error ? e.message : e}`);
  process.exit(1);
});
