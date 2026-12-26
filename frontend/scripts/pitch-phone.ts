// Phone-size screenshots for the competition deck (local app only, same
// safeguards as the other scripts). Output goes to PITCH_OUT.
//
//   APP_BASE_URL=http://localhost:3000 PITCH_OUT=/some/dir npx tsx scripts/pitch-phone.ts
import { chromium } from "playwright";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { DEVICE_TOKEN_KEY } from "../lib/deviceToken";
import { APP, STAFF, guardLocal, ownerSignInTicket, pairDevice } from "./lib";

const OUT = resolve(process.env.PITCH_OUT ?? resolve(__dirname, "../../.pitch-shots"));
const PHONE = { viewport: { width: 390, height: 844 }, deviceScaleFactor: 3, isMobile: true, hasTouch: true };

async function save(page: import("playwright").Page, name: string): Promise<void> {
  await page.waitForLoadState("networkidle");
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(600);
  await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
  await page.screenshot({ path: resolve(OUT, `${name}.png`) });
  console.log(`  saved ${name}.png`);
}

async function main() {
  guardLocal();
  mkdirSync(OUT, { recursive: true });
  const device = await pairDevice();
  const browser = await chromium.launch();
  try {
    // Owner on a phone.
    const ownerCtx = await browser.newContext(PHONE);
    const op = await ownerCtx.newPage();
    await op.goto(`${APP}/sign-in?__clerk_ticket=${await ownerSignInTicket()}`);
    await op.waitForURL((u) => !u.pathname.startsWith("/sign-in"), { timeout: 30_000 });
    await op.goto(`${APP}/owner`);
    await save(op, "phone-owner-dashboard");
    await op.goto(`${APP}/owner/reports`);
    await save(op, "phone-owner-reports");

    // Staff counter on a phone.
    const staffCtx = await browser.newContext(PHONE);
    await staffCtx.addInitScript(([k, t]) => localStorage.setItem(k, t), [DEVICE_TOKEN_KEY, device.deviceToken]);
    const sp = await staffCtx.newPage();
    await sp.goto(`${APP}/shop`);
    await sp.getByRole("button", { name: STAFF[0].name }).click({ timeout: 20_000 });
    for (const d of STAFF[0].pin) await sp.getByRole("button", { name: d, exact: true }).click();
    await sp.getByPlaceholder("Search products…").waitFor();
    await save(sp, "phone-counter-tiles");
    for (const n of ["Cream crackers", "Blue Band", "Frozen chicken"]) {
      const t = sp.locator("button", { hasText: new RegExp(n, "i") }).filter({ hasText: /GH₵/ }).first();
      if (await t.count()) await t.click();
    }
    await save(sp, "phone-counter-order-bar");
  } finally {
    await browser.close();
    await device.revoke();
  }
  console.log(`Done. Images are in ${OUT}.`);
}

main().catch((e) => {
  console.error(`\nPhone shots failed: ${e instanceof Error ? e.message : e}`);
  process.exit(1);
});
