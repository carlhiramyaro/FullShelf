// The web app manifest and the browser's theme colour cannot use Tailwind
// classes, so these two are literal hex. This is the one allowed exception to
// "never hard-coded hex" in CLAUDE.md. Keep in step with `primary` and `bg` in
// app/globals.css.
export const BRAND_THEME = "#0D4715"; // primary
export const BRAND_BACKGROUND = "#F1F0E9"; // bg
