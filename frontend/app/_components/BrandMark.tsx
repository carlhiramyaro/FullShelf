import Image from "next/image";

// The cart from the logo on a transparent background, with no lettering, so it
// sits on any fill. Green on light backgrounds, white on dark ones. Decorative:
// the word "FullShelf" beside it carries the name, so the alt text is empty.
export default function BrandMark({
  tone = "green",
  size = 28,
  className = "",
}: {
  tone?: "green" | "white";
  size?: number;
  className?: string;
}) {
  return (
    <Image
      src={tone === "white" ? "/brand/logo-mark-white.png" : "/brand/logo-mark.png"}
      alt=""
      width={Math.round((size * 535) / 512)}
      height={size}
      className={className}
    />
  );
}
