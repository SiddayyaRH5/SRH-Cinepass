import React from "react";
import { Apple } from "lucide-react";
import { loginWithApple, loginWithGoogle } from "../lib/api";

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
        existing.addEventListener("error", () => reject(new Error("Google sign-in could not be loaded.")), { once: true });
        return;
      }
      const script = document.createElement("script");
      script.src = "https://accounts.google.com/gsi/client";
      script.async = true;
      script.defer = true;
      script.dataset.cinepassGoogleGsi = "true";
      script.onload = () => resolve();
      script.onerror = () => reject(new Error("Google sign-in could not be loaded."));
      document.head.appendChild(script);
    });
  }
  return googleScriptPromise;
}

let appleScriptPromise;
function loadAppleScript() {
  if (window.AppleID?.auth) return Promise.resolve();
  if (!appleScriptPromise) {
    appleScriptPromise = new Promise((resolve, reject) => {
      const existing = document.querySelector('script[data-cinepass-apple-signin="true"]');
      if (existing) {
        existing.addEventListener("load", () => resolve(), { once: true });
        existing.addEventListener("error", () => reject(new Error("Apple sign-in could not be loaded.")), { once: true });
        return;
      }
      const script = document.createElement("script");
      script.src = "https://appleid.cdn-apple.com/appleauth/static/jsapi/appleid/1/en_US/appleid.auth.js";
      script.async = true;
      script.defer = true;
      script.dataset.cinepassAppleSignin = "true";
      script.onload = () => resolve();
      script.onerror = () => reject(new Error("Apple sign-in could not be loaded."));
      document.head.appendChild(script);
    });
  }
  return appleScriptPromise;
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
  const appleClientId = import.meta.env.VITE_APPLE_CLIENT_ID || "";
  const appleRedirectUri = import.meta.env.VITE_APPLE_REDIRECT_URI || "";

  const [loadingProvider, setLoadingProvider] = React.useState(null);
  const googleButtonHostRef = React.useRef(null);
  const googleNonceRef = React.useRef("");

  const busy = disabled || loadingProvider !== null;

  const handleError = React.useCallback((message) => {
    if (onAuthError) onAuthError(message);
  }, [onAuthError]);

  // Initialize Google and render the official button invisibly over our styled button.
  React.useEffect(() => {
    let cancelled = false;
    if (!googleClientId) return undefined;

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

        // Render official GIS button in an overlay host (kept transparent) so clicks
        // trigger the real Google flow while our branded button remains visible.
        googleButtonHostRef.current.innerHTML = "";
        const width = Math.max(280, Math.floor(googleButtonHostRef.current.offsetWidth || 320));
        window.google.accounts.id.renderButton(googleButtonHostRef.current, {
          type: "standard",
          theme: "outline",
          size: "large",
          text: "continue_with",
          shape: "rectangular",
          width,
          click_listener: () => {
            // prevent double-submit feel: busy state is handled by callback/loading
          },
        });
      } catch (error) {
        if (!cancelled) {
          // do not surface load error unless user clicks; keeps UI calm
          console.warn("Google sign-in init failed", error);
        }
      }
    })();

    return () => { cancelled = true; };
  }, [googleClientId, onAuthSuccess, handleError]);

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

  const handleAppleClick = async () => {
    if (busy) return;
    if (!appleClientId) {
      handleError("Apple sign-in is not configured yet.");
      return;
    }
    setLoadingProvider("APPLE");
    try {
      await loadAppleScript();
      const nonce = randomNonce();
      const hashedNonce = await sha256Hex(nonce);
      window.AppleID.auth.init({
        clientId: appleClientId,
        scope: "name email",
        redirectURI: appleRedirectUri || window.location.origin + "/login",
        usePopup: true,
        nonce: hashedNonce,
      });
      const result = await window.AppleID.auth.signIn();
      const idToken = result?.authorization?.id_token;
      const code = result?.authorization?.code;
      if (!idToken) throw new Error("Apple did not return an identity token.");
      const firstName = result?.user?.name?.firstName || "";
      const lastName = result?.user?.name?.lastName || "";
      const session = await loginWithApple({
        idToken,
        authorizationCode: code || "",
        nonce,
        firstName,
        lastName,
      });
      onAuthSuccess?.(session);
    } catch (error) {
      // Apple popup cancellation can surface as different shapes.
      const message = String(error?.message || error?.error || "");
      if (message.toLowerCase().includes("popup_closed") || message.toLowerCase().includes("cancel")) {
        handleError("Apple sign-in was cancelled.");
      } else {
        handleError(error?.message || "Apple authentication failed.");
      }
    } finally {
      setLoadingProvider(null);
    }
  };

  return (
    <div className="cine-auth-social-block">
      <div className="cine-auth-divider" aria-hidden="true">
        <span>or continue with</span>
      </div>

      <div className="cine-auth-social">
        <div className="cine-auth-social-btn-wrap" style={{ position: "relative" }}>
          <button
            type="button"
            className="social-auth-button cine-auth-social-btn google"
            disabled={busy || !googleClientId}
            aria-label={googleClientId ? "Continue with Google" : "Continue with Google (not configured)"}
            title={googleClientId ? "Continue with Google" : "Google sign-in is not configured yet"}
            onClick={handleGoogleFallbackClick}
          >
            <GoogleMark />
            <span>{loadingProvider === "GOOGLE" ? "Connecting..." : "Google"}</span>
          </button>
          {googleClientId && (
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
          disabled={busy || !appleClientId}
          aria-label={appleClientId ? "Continue with Apple" : "Continue with Apple (not configured)"}
          title={appleClientId ? "Continue with Apple" : "Apple sign-in is not configured yet"}
          onClick={handleAppleClick}
        >
          <Apple size={18} aria-hidden="true" />
          <span>{loadingProvider === "APPLE" ? "Connecting..." : "Apple"}</span>
        </button>
      </div>
      {!googleClientId && !appleClientId && (
        <p className="text-xs text-[var(--text-muted)] mt-2 text-center" role="status">
          Social sign-in will appear when provider credentials are configured.
        </p>
      )}
    </div>
  );
}
