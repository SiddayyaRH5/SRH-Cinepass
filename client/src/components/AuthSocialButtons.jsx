import React from "react";
import { Apple } from "lucide-react";
import { loginWithGoogle } from "../lib/api";

function GoogleMark() {
  return (
    <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true" focusable="false">
      <path fill="#4285F4" d="M23.49 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.47a5.57 5.57 0 0 1-2.4 3.58v3h3.86c2.26-2.09 3.56-5.17 3.56-8.82Z" />
      <path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.86-3c-1.08.72-2.45 1.16-4.07 1.16-3.13 0-5.78-2.11-6.73-4.96H1.29v3.09A11.99 11.99 0 0 0 12 24Z" />
      <path fill="#FBBC05" d="M5.27 14.29A7.2 7.2 0 0 1 4.9 12c0-.8.14-1.57.37-2.29V6.62H1.29A11.99 11.99 0 0 0 0 12c0 1.94.46 3.77 1.29 5.38l3.98-3.09Z" />
      <path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.69 1.29 6.62l3.98 3.09C6.22 6.86 8.87 4.75 12 4.75Z" />
    </svg>
  );
}

let googleScriptPromise;
function loadGoogleScript() {
  if (window.google?.accounts?.id) return Promise.resolve();
  if (!googleScriptPromise) {
    googleScriptPromise = new Promise((resolve, reject) => {
      const existing = document.querySelector('script[data-cinepass-google-gsi="true"]');
      if (existing) {
        existing.addEventListener("load", () => resolve(), { once: true });
        existing.addEventListener("error", () => { existing.remove(); googleScriptPromise = undefined; reject(new Error("Google sign-in could not be loaded.")); }, { once: true });
        return;
      }
      const script = document.createElement("script");
      script.src = "https://accounts.google.com/gsi/client";
      script.async = true;
      script.defer = true;
      script.dataset.cinepassGoogleGsi = "true";
      script.onload = () => resolve();
      script.onerror = () => { script.remove(); googleScriptPromise = undefined; reject(new Error("Google sign-in could not be loaded.")); };
      document.head.appendChild(script);
    });
  }
  return googleScriptPromise;
}

function randomNonce() {
  const bytes = new Uint8Array(16);
  window.crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

async function sha256Hex(value) {
  const data = new TextEncoder().encode(value);
  const hash = await window.crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(hash), (b) => b.toString(16).padStart(2, "0")).join("");
}

export default function AuthSocialButtons({ onAuthSuccess, onAuthError, disabled = false }) {
  const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID || "";

  const [loadingProvider, setLoadingProvider] = React.useState(null);
  const [scriptError, setScriptError] = React.useState("");
  const [retryKey, setRetryKey] = React.useState(0);
  const [appleOpen, setAppleOpen] = React.useState(false);
  const appleCloseRef = React.useRef(null);

  React.useEffect(() => {
    if (!appleOpen) return undefined;

    const previous = document.activeElement;
    const onKeyDown = (event) => {
      if (event.key === "Escape") {
        setAppleOpen(false);
      } else if (event.key === "Tab") {
        // The dialog has a single control: keep focus inside it.
        event.preventDefault();
        appleCloseRef.current?.focus();
      }
    };

    document.addEventListener("keydown", onKeyDown);
    appleCloseRef.current?.focus();

    return () => {
      document.removeEventListener("keydown", onKeyDown);
      previous?.focus?.();
    };
  }, [appleOpen]);
  const googleButtonHostRef = React.useRef(null);
  const googleNonceRef = React.useRef("");

  const busy = disabled || loadingProvider !== null;

  const handleError = React.useCallback((message) => {
    if (onAuthError) onAuthError(message);
  }, [onAuthError]);

  // Initialize Google and render the official button invisibly over our styled button.
  React.useEffect(() => {
    let cancelled = false;
    let resizeObserver;
    if (!googleClientId) return undefined;
    setScriptError("");

    (async () => {
      try {
        await loadGoogleScript();
        if (cancelled || !window.google?.accounts?.id || !googleButtonHostRef.current) return;

        googleNonceRef.current = randomNonce();
        window.google.accounts.id.initialize({
          client_id: googleClientId,
          callback: async (response) => {
            if (!response?.credential || cancelled) return;
            setLoadingProvider("GOOGLE");
            try {
              const session = await loginWithGoogle({
                credential: response.credential,
                nonce: googleNonceRef.current,
              });
              if (!cancelled) onAuthSuccess?.(session);
            } catch (error) {
              if (!cancelled) handleError(error?.message || "Google authentication failed.");
            } finally {
              if (!cancelled) {
                setLoadingProvider(null);
                googleNonceRef.current = randomNonce();
              }
            }
          },
          auto_select: false,
          cancel_on_tap_outside: true,
          context: "signin",
          ux_mode: "popup",
          nonce: await sha256Hex(googleNonceRef.current),
        });

        // Render the official GIS button in an overlay host (kept transparent) so
        // clicks trigger the real Google flow while our branded button stays visible.
        // The GIS iframe does not follow CSS width, so its width is measured from the
        // actual column and re-rendered whenever that column changes.
        const renderGoogleButton = () => {
          const host = googleButtonHostRef.current;
          if (cancelled || !window.google?.accounts?.id || !host) return;

          const measured = Math.floor(host.offsetWidth || host.parentElement?.offsetWidth || 0);
          // GIS supports 200-400px; never render wider than the available column.
          const width = Math.min(400, Math.max(200, measured || 200));

          // Clearing the host first prevents duplicate GIS buttons/listeners.
          host.innerHTML = "";
          window.google.accounts.id.renderButton(host, {
            type: "standard",
            theme: "outline",
            size: "large",
            text: "continue_with",
            shape: "rectangular",
            width,
            click_listener: () => {
              // busy state is handled by the credential callback
            },
          });
        };

        renderGoogleButton();

        if (typeof ResizeObserver !== "undefined" && googleButtonHostRef.current) {
          resizeObserver = new ResizeObserver(() => renderGoogleButton());
          resizeObserver.observe(googleButtonHostRef.current);
        }
      } catch (error) {
        if (!cancelled) {
          setScriptError(error?.message || "Google sign-in could not be loaded.");
        }
      }
    })();

    return () => {
      cancelled = true;
      resizeObserver?.disconnect();
    };
  }, [googleClientId, onAuthSuccess, handleError, retryKey]);

  const handleGoogleFallbackClick = async () => {
    if (busy) return;
    if (!googleClientId) {
      handleError("Google sign-in is not configured yet.");
      return;
    }
    // If the transparent GIS button did not render, try prompt as fallback.
    try {
      await loadGoogleScript();
      if (!window.google?.accounts?.id) throw new Error("Google sign-in is unavailable.");
      window.google.accounts.id.prompt();
    } catch (error) {
      handleError(error?.message || "Google sign-in could not be started.");
    }
  };

  return (
    <div className="cine-auth-social-block">
      <div className="cine-auth-divider" aria-hidden="true">
        <span>or continue with</span>
      </div>

      <div
        className="cine-auth-social"
        style={{
          display: "grid",
          gridTemplateColumns: "repeat(2, minmax(0, 1fr))",
          gap: "0.75rem",
          alignItems: "stretch",
        }}
      >
        <div className="cine-auth-social-btn-wrap" style={{ position: "relative", minWidth: 0 }}>
          <button
            type="button"
            className="social-auth-button cine-auth-social-btn google"
            style={{ width: "100%", minHeight: "3rem" }}
            disabled={busy || !googleClientId}
            aria-label={googleClientId ? "Continue with Google" : "Continue with Google (not configured)"}
            title={googleClientId ? "Continue with Google" : "Google sign-in is not configured yet"}
            onClick={handleGoogleFallbackClick}
          >
            <GoogleMark />
            <span>{loadingProvider === "GOOGLE" ? "Connecting..." : "Google"}</span>
          </button>
          {googleClientId && !scriptError && (
            <div
              ref={googleButtonHostRef}
              aria-hidden="true"
              style={{
                position: "absolute",
                inset: 0,
                opacity: 0.01,
                overflow: "hidden",
                pointerEvents: busy ? "none" : "auto",
              }}
            />
          )}
        </div>

        <button
          type="button"
          className="social-auth-button cine-auth-social-btn apple"
          style={{ width: "100%", minHeight: "3rem" }}
          aria-label="Continue with Apple (temporarily unavailable)"
          aria-haspopup="dialog"
          onClick={() => setAppleOpen(true)}
        >
          <Apple size={18} aria-hidden="true" />
          <span>Apple</span>
        </button>
      </div>

      {appleOpen && (
        <div
          className="fixed inset-0 z-[200] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setAppleOpen(false);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="apple-unavailable-title"
            aria-describedby="apple-unavailable-message"
            className="w-full max-w-sm animate-cine-scale rounded-2xl border border-[var(--border)] bg-[var(--elevated)] p-5 text-center shadow-2xl"
          >
            <span
              aria-hidden="true"
              className="mx-auto grid h-11 w-11 place-items-center rounded-full border border-[rgba(8,185,245,0.35)] bg-[var(--brand-subtle)] text-[var(--brand)]"
            >
              <Apple size={20} />
            </span>
            <h2 id="apple-unavailable-title" className="mt-3 text-base font-semibold text-[var(--text-primary)]">
              Apple Sign In Unavailable
            </h2>
            <p id="apple-unavailable-message" className="mt-2 text-xs leading-5 text-[var(--text-muted)]">
              Apple login is temporarily unavailable. We&apos;re working on bringing this feature to SRH CinePass.
              Please use Google or email login in the meantime.
            </p>
            <button
              ref={appleCloseRef}
              type="button"
              onClick={() => setAppleOpen(false)}
              className="cine-button-primary mt-4 w-full px-4 py-2.5 text-sm font-semibold"
            >
              Got it
            </button>
          </div>
        </div>
      )}

      {googleClientId && scriptError && (
        <div role="alert" className="mt-2 flex flex-wrap items-center justify-center gap-2 text-center text-xs text-red-300">
          <span>{scriptError}</span>
          <button type="button" onClick={() => setRetryKey((value) => value + 1)} className="underline">Retry</button>
        </div>
      )}

      {!googleClientId && (
        <p className="text-xs text-[var(--text-muted)] mt-2 text-center" role="status">
          Google sign-in will appear when provider credentials are configured.
        </p>
      )}
    </div>
  );
}
