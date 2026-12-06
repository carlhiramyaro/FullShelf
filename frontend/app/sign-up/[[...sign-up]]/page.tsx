import { SignUp } from "@clerk/nextjs";
import BrandMark from "../../_components/BrandMark";

export default function SignUpPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-4 bg-bg">
      <div className="flex items-center gap-2 text-2xl font-semibold text-primary">
        <BrandMark size={36} />
        FullShelf
      </div>
      <SignUp />
    </div>
  );
}
