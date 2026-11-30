import type { MetadataRoute } from "next";
import { BRAND_BACKGROUND, BRAND_THEME } from "@/lib/brand";

// One manifest for both roles: "/" already sends a paired shop device to /shop
// and everyone else to the landing page or their owner screens.
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "FullShelf",
    short_name: "FullShelf",
    description: "Stock, sales and expected cash for your shop.",
    start_url: "/",
    scope: "/",
    display: "standalone",
    theme_color: BRAND_THEME,
    background_color: BRAND_BACKGROUND,
    icons: [
      { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png" },
      {
        src: "/icons/icon-maskable-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "maskable",
      },
    ],
  };
}
