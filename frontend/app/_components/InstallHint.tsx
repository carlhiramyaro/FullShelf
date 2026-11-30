"use client";

import { useSyncExternalStore } from "react";

const DISMISS_KEY = "fullshelf_install_hint_dismissed";

// iPhone and iPad have no install prompt, so this tells people how. It shows
// only in iOS Safari, never once the app is installed, and stays dismissed
// per browser. Android uses the browser's own prompt and never sees this.
// Detection is a heuristic: a wrong guess only hides or shows a harmless hint.
function shouldShow(): boolean {
  if (localStorage.getItem(DISMISS_KEY)) return false;
  const ua = navigator.userAgent;
  // iPadOS 13+ reports itself as a Mac, so tell it apart by touch support.
  const isIos =
    /iPhone|iPad|iPod/.test(ua) ||
    (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  // Chrome, Firefox and Edge on iOS can't add to the home screen the same way.
  const isSafari = !/CriOS|FxiOS|EdgiOS|OPiOS/.test(ua);
  const standalone =
    (navigator as Navigator & { standalone?: boolean }).standalone === true ||
    window.matchMedia("(display-mode: standalone)").matches;
  return isIos && isSafari && !standalone;
}

const listeners = new Set<() => void>();
function subscribe(cb: () => void) {
  listeners.add(cb);
  return () => listeners.delete(cb);
}

export default function InstallHint({ className = "" }: { className?: string }) {
  // Server and first client render both say "hidden", so there is no mismatch.
  const show = useSyncExternalStore(subscribe, shouldShow, () => false);

  if (!show) return null;
  return (
    <div
      role="note"
      className={`flex items-start gap-3 rounded border border-secondary/30 bg-bg p-3 text-sm text-ink ${className}`}
    >
      <p className="flex-1">
        <span className="font-semibold">Install FullShelf.</span> Tap Share, then
        Add to Home Screen.
      </p>
      <button
        type="button"
        onClick={() => {
          localStorage.setItem(DISMISS_KEY, "1");
          listeners.forEach((l) => l());
        }}
        aria-label="Dismiss install hint"
        className="-m-2 p-2 text-secondary hover:text-primary"
      >
        ✕
      </button>
    </div>
  );
}
