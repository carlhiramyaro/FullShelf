"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { API_BASE_URL } from "@/lib/api";
import { DEVICE_TOKEN_KEY } from "@/lib/deviceToken";
import InstallHint from "../_components/InstallHint";
import SalesScreen from "./SalesScreen";
import { isShopLocked } from "./salesApi";

const STAFF_SESSION_KEY = "fullshelf_staff_session";
const IDLE_LOCK_MS = 10 * 60 * 1000;

type RosterEntry = { id: number; name: string };

type Screen =
  | { name: "pairing" }
  | { name: "locked" }
  | { name: "roster" }
  | { name: "pin"; staff: RosterEntry }
  | { name: "serving"; staff: RosterEntry };

async function errorMessage(res: Response, fallback: string): Promise<string> {
  const body = await res.json().catch(() => null);
  return (body as { message?: string } | null)?.message ?? fallback;
}

export default function ShopPage() {
  const [screen, setScreen] = useState<Screen>({ name: "pairing" });
  const [roster, setRoster] = useState<RosterEntry[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Any invalid/missing/revoked device token routes back here — this is
  // what makes an unpaired (or unpaired-again) browser show nothing but the
  // pairing gate, matching mvp.md's "unpaired browsers show owner login
  // only" (the owner still signs in separately, at /sign-in). Used by event
  // handlers (pairing, login, logout), where a synchronous state reset is
  // fine — the initial mount check below is split out so it never sets
  // state before its own fetch resolves, which react-hooks' rules require
  // of effects.
  const loadRoster = useCallback(async () => {
    const deviceToken = localStorage.getItem(DEVICE_TOKEN_KEY);
    if (!deviceToken) {
      setScreen({ name: "pairing" });
      return;
    }
    const res = await fetch(`${API_BASE_URL}/api/staff/roster`, {
      headers: { "X-Device-Token": deviceToken },
    });
    // A shop on hold keeps its pairing: the device is fine, the shop is not.
    if (await isShopLocked(res)) {
      setScreen({ name: "locked" });
      return;
    }
    if (!res.ok) {
      localStorage.removeItem(DEVICE_TOKEN_KEY);
      setScreen({ name: "pairing" });
      return;
    }
    setRoster(await res.json());
    setScreen({ name: "roster" });
  }, []);

  useEffect(() => {
    const deviceToken = localStorage.getItem(DEVICE_TOKEN_KEY);
    if (!deviceToken) {
      return; // already showing the pairing screen, the initial state
    }
    fetch(`${API_BASE_URL}/api/staff/roster`, {
      headers: { "X-Device-Token": deviceToken },
    }).then(async (res) => {
      if (await isShopLocked(res)) {
        setScreen({ name: "locked" });
        return;
      }
      if (!res.ok) {
        localStorage.removeItem(DEVICE_TOKEN_KEY);
        setScreen({ name: "pairing" });
        return;
      }
      setRoster(await res.json());
      setScreen({ name: "roster" });
    });
  }, []);

  async function handlePair(code: string) {
    setBusy(true);
    setError(null);
    try {
      const res = await fetch(`${API_BASE_URL}/api/devices/pair`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code }),
      });
      if (!res.ok) {
        throw new Error(await errorMessage(res, "Invalid code"));
      }
      const { deviceToken } = (await res.json()) as { deviceToken: string };
      localStorage.setItem(DEVICE_TOKEN_KEY, deviceToken);
      await loadRoster();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Pairing failed");
    } finally {
      setBusy(false);
    }
  }

  async function handleLogin(staff: RosterEntry, pin: string) {
    setBusy(true);
    setError(null);
    try {
      const deviceToken = localStorage.getItem(DEVICE_TOKEN_KEY);
      if (!deviceToken) {
        setScreen({ name: "pairing" });
        return;
      }
      const res = await fetch(`${API_BASE_URL}/api/staff/login`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Device-Token": deviceToken,
        },
        body: JSON.stringify({ staffId: staff.id, pin }),
      });
      if (await isShopLocked(res)) {
        setScreen({ name: "locked" });
        return;
      }
      if (!res.ok) {
        throw new Error(await errorMessage(res, "Incorrect PIN"));
      }
      const { sessionToken } = (await res.json()) as { sessionToken: string };
      sessionStorage.setItem(STAFF_SESSION_KEY, sessionToken);
      setScreen({ name: "serving", staff });
    } catch (e) {
      setError(e instanceof Error ? e.message : "Login failed");
    } finally {
      setBusy(false);
    }
  }

  // Shared by the idle-lock timeout and the explicit "Switch user" tap —
  // mvp.md treats them as the same event (drop back to the tap-name screen).
  const handleLogout = useCallback(async () => {
    const sessionToken = sessionStorage.getItem(STAFF_SESSION_KEY);
    sessionStorage.removeItem(STAFF_SESSION_KEY);
    if (sessionToken) {
      await fetch(`${API_BASE_URL}/api/staff/logout`, {
        method: "POST",
        headers: { "X-Staff-Session-Token": sessionToken },
      }).catch(() => {});
    }
    setError(null);
    await loadRoster();
  }, [loadRoster]);

  const idleTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => {
    if (screen.name !== "serving") return;

    const resetTimer = () => {
      if (idleTimer.current) clearTimeout(idleTimer.current);
      idleTimer.current = setTimeout(handleLogout, IDLE_LOCK_MS);
    };
    resetTimer();

    const events = ["pointerdown", "keydown", "touchstart"] as const;
    events.forEach((event) => window.addEventListener(event, resetTimer));
    return () => {
      if (idleTimer.current) clearTimeout(idleTimer.current);
      events.forEach((event) => window.removeEventListener(event, resetTimer));
    };
  }, [screen.name, handleLogout]);

  if (screen.name === "pairing") {
    return <PairingForm onSubmit={handlePair} busy={busy} error={error} />;
  }
  if (screen.name === "locked") {
    return <LockedScreen onRetry={loadRoster} />;
  }
  if (screen.name === "roster") {
    return (
      <RosterScreen
        roster={roster}
        onSelect={(staff) => {
          setError(null);
          setScreen({ name: "pin", staff });
        }}
      />
    );
  }
  if (screen.name === "pin") {
    return (
      <PinPad
        staff={screen.staff}
        busy={busy}
        error={error}
        onSubmit={(pin) => handleLogin(screen.staff, pin)}
        onBack={() => {
          setError(null);
          setScreen({ name: "roster" });
        }}
      />
    );
  }
  return <ServingScreen staff={screen.staff} onSwitchUser={handleLogout} />;
}

function PairingForm({
  onSubmit,
  busy,
  error,
}: {
  onSubmit: (code: string) => void;
  busy: boolean;
  error: string | null;
}) {
  const [code, setCode] = useState("");

  return (
    <div className="flex min-h-screen items-center justify-center bg-bg p-6">
      <form
        className="flex w-full max-w-sm flex-col gap-4 rounded-lg border border-ink/10 p-8"
        onSubmit={(e) => {
          e.preventDefault();
          onSubmit(code.trim().toUpperCase());
        }}
      >
        <h1 className="text-xl font-semibold text-ink">
          Pair this device
        </h1>
        <InstallHint />
        <p className="text-sm text-ink/70">
          Enter the code the shop owner generated.
        </p>
        <p className="text-sm text-ink/70">
          Adding FullShelf to the home screen? Do that first, then pair from
          the app. A home-screen app keeps its own pairing.
        </p>
        <input
          data-keep-size
          className="rounded border border-ink/20 bg-bg px-3 py-2 text-center text-lg tracking-widest uppercase"
          value={code}
          onChange={(e) => setCode(e.target.value)}
          maxLength={6}
          placeholder="XXXXXX"
          autoFocus
        />
        {error && <p className="text-sm text-error">{error}</p>}
        <button
          type="submit"
          disabled={busy || code.length === 0}
          className="rounded bg-primary px-4 py-2 text-on-dark disabled:opacity-50"
        >
          {busy ? "Pairing…" : "Pair device"}
        </button>
      </form>
    </div>
  );
}

// Plain cream and green, like the rest of the staff screen: no warning colours.
function LockedScreen({ onRetry }: { onRetry: () => void }) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-4 bg-bg p-6 text-center">
      <h1 className="text-xl font-semibold text-ink">This shop is on hold</h1>
      <p className="max-w-sm text-ink">
        Selling is paused for now. Please ask the shop owner to contact FullShelf.
      </p>
      <button onClick={onRetry} className="rounded bg-primary px-4 py-2 text-on-dark">
        Try again
      </button>
    </div>
  );
}

function RosterScreen({
  roster,
  onSelect,
}: {
  roster: RosterEntry[];
  onSelect: (staff: RosterEntry) => void;
}) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-6 bg-bg p-6">
      <h1 className="text-xl font-semibold text-ink">
        Who&apos;s serving?
      </h1>
      <div className="grid w-full max-w-md grid-cols-2 gap-4">
        {roster.map((staff) => (
          <button
            key={staff.id}
            onClick={() => onSelect(staff)}
            className="rounded-lg border border-ink/10 p-6 text-lg font-medium text-ink shadow-sm hover:bg-secondary/10"
          >
            {staff.name}
          </button>
        ))}
        {roster.length === 0 && (
          <p className="col-span-2 text-center text-sm text-ink/50">
            No staff set up yet.
          </p>
        )}
      </div>
    </div>
  );
}

function PinPad({
  staff,
  busy,
  error,
  onSubmit,
  onBack,
}: {
  staff: RosterEntry;
  busy: boolean;
  error: string | null;
  onSubmit: (pin: string) => void;
  onBack: () => void;
}) {
  const [pin, setPin] = useState("");

  function press(digit: string) {
    if (pin.length >= 4) return;
    const next = pin + digit;
    setPin(next);
    if (next.length === 4) {
      onSubmit(next);
      setPin("");
    }
  }

  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-6 bg-bg p-6">
      <h1 className="text-xl font-semibold text-ink">
        Hi, {staff.name}
      </h1>
      <div className="flex gap-3">
        {[0, 1, 2, 3].map((i) => (
          <span
            key={i}
            className={`h-4 w-4 rounded-full border border-ink/30 ${
              i < pin.length ? "bg-primary" : ""
            }`}
          />
        ))}
      </div>
      {error && <p className="text-sm text-error">{error}</p>}
      <div className="grid grid-cols-3 gap-3">
        {["1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"].map(
          (key, i) =>
            key === "" ? (
              <span key={i} />
            ) : (
              <button
                key={i}
                disabled={busy}
                onClick={() =>
                  key === "⌫" ? setPin(pin.slice(0, -1)) : press(key)
                }
                className="h-16 w-16 rounded-full border border-ink/10 text-xl font-medium text-ink disabled:opacity-50"
              >
                {key}
              </button>
            ),
        )}
      </div>
      <button onClick={onBack} className="text-sm text-secondary underline">
        Back
      </button>
    </div>
  );
}

function ServingScreen({
  staff,
  onSwitchUser,
}: {
  staff: RosterEntry;
  onSwitchUser: () => void;
}) {
  return <SalesScreen staff={staff} onSwitchUser={onSwitchUser} />;
}
