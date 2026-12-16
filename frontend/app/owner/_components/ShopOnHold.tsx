import SignOut from "../../_components/SignOut";

// Shown in place of every owner page while the shop is OWNER_LOCKED or
// FULL_LOCKED. The backend refuses every other owner route, so this is only
// a clear explanation, not the lock itself. Nothing is deleted: unlocking
// brings everything back.
export default function ShopOnHold({ full }: { full: boolean }) {
  const phone = process.env.NEXT_PUBLIC_SUPPORT_PHONE;

  return (
    <main className="mx-auto flex min-h-screen max-w-md flex-col justify-center gap-4 p-8">
      <h1 className="text-2xl font-semibold text-ink">⚠ Your account is on hold</h1>
      <p className="text-ink">
        Your FullShelf subscription is overdue, so the owner screens are switched off. Your data is safe and
        nothing has been deleted.
      </p>
      <p className="text-ink">
        {full
          ? "The till is paused too, so staff cannot sell until the account is reactivated."
          : "Your staff can keep selling at the till, and every sale is still recorded."}
      </p>
      <p className="text-ink">Contact FullShelf to pay and switch everything back on.</p>
      {phone && (
        <p className="text-lg font-medium text-primary">
          <a href={`tel:${phone.replace(/\s/g, "")}`}>{phone}</a>
        </p>
      )}
      <div>
        <SignOut />
      </div>
    </main>
  );
}
