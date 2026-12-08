import { useCallback, useEffect, useState } from "react";

/**
 * Server-backed resend cooldown. The deadline is derived from the browser
 * clock so a throttled background tab cannot make the countdown run long.
 * This is only a convenience: the backend still enforces its own cooldown.
 */
export default function useResendCooldown() {
  const [availableAt, setAvailableAt] = useState(0);
  const [now, setNow] = useState(() => Date.now());

  const secondsLeft =
    availableAt > now
      ? Math.ceil((availableAt - now) / 1000)
      : 0;

  useEffect(() => {
    if (!availableAt || now >= availableAt) {
      return undefined;
    }

    const timer = window.setTimeout(() => {
      setNow(Date.now());
    }, 1000);

    return () => window.clearTimeout(timer);
  }, [availableAt, now]);

  const start = useCallback((seconds = 60) => {
    const current = Date.now();
    const safeSeconds = Number.isFinite(seconds)
      ? Math.max(0, Math.ceil(seconds))
      : 60;

    setNow(current);
    setAvailableAt(
      safeSeconds > 0 ? current + safeSeconds * 1000 : 0
    );
  }, []);

  const clear = useCallback(() => {
    setAvailableAt(0);
    setNow(Date.now());
  }, []);

  return { secondsLeft, start, clear };
}
