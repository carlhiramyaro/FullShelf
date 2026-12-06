import Link from "next/link";
import { SignIn } from "@clerk/nextjs";
import BrandMark from "../../_components/BrandMark";

export default function SignInPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-4 bg-bg">
      <div className="flex items-center gap-2 text-2xl font-semibold text-primary">
        <BrandMark size={36} />
        FullShelf
      </div>
      <SignIn />
      <p className="text-sm text-ink/70">
        Setting up the shop&apos;s device?{" "}
        <Link href="/shop" className="font-medium text-secondary hover:underline">
          Enter pairing code
        </Link>
      </p>
    </div>
  );
}
