import { ClerkProvider } from "@clerk/nextjs";
import type { Metadata, Viewport } from "next";
import { BRAND_THEME } from "@/lib/brand";
import { Geist, Geist_Mono } from "next/font/google";
import { SITE_URL } from "@/lib/site";
import "./globals.css";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const viewport: Viewport = {
  themeColor: BRAND_THEME,
};

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: "FullShelf",
  icons: { apple: "/icons/apple-touch-icon.png" },
  appleWebApp: { capable: true, title: "FullShelf", statusBarStyle: "default" },
  description:
    "Stock, sales and expected cash for grocery shops and mini-marts in Ghana. Staff key each sale; the owner sees stock, sales and the cash to expect from her phone.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      className={`${geistSans.variable} ${geistMono.variable} h-full antialiased`}
    >
      <body className="min-h-full flex flex-col">
        <ClerkProvider>
          {children}
        </ClerkProvider>
      </body>
    </html>
  );
}