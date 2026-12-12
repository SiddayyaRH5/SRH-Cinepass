import React from "react";
import { Apple } from "lucide-react";

function GoogleMark() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="18"
      height="18"
      aria-hidden="true"
      focusable="false"
    >
      <path
        fill="#4285F4"
        d="M23.49 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.47a5.57 5.57 0 0 1-2.4 3.58v3h3.86c2.26-2.09 3.56-5.17 3.56-8.82Z"
      />
      <path
        fill="#34A853"
        d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.86-3c-1.08.72-2.45 1.16-4.07 1.16-3.13 0-5.78-2.11-6.73-4.96H1.29v3.09A11.99 11.99 0 0 0 12 24Z"
      />
      <path
        fill="#FBBC05"
        d="M5.27 14.29A7.2 7.2 0 0 1 4.9 12c0-.8.14-1.57.37-2.29V6.62H1.29A11.99 11.99 0 0 0 0 12c0 1.94.46 3.77 1.29 5.38l3.98-3.09Z"
      />
      <path
        fill="#EA4335"
        d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.69 1.29 6.62l3.98 3.09C6.22 6.86 8.87 4.75 12 4.75Z"
      />
    </svg>
  );
}

/**
 * Existing social providers only. Both buttons remain disabled until the
 * backend integrations are configured — this component never invents an
 * unsupported provider or a fake OAuth flow.
 */
export default function AuthSocialButtons() {
  return (
    <div className="cine-auth-social-block">
      <div className="cine-auth-divider" aria-hidden="true">
        <span>or continue with</span>
      </div>

      <div className="cine-auth-social">
        <button
          type="button"
          className="social-auth-button cine-auth-social-btn google"
          disabled
          aria-label="Continue with Google - not yet configured"
          title="Google sign-in is not configured yet"
        >
          <GoogleMark />
          <span>Google</span>
        </button>

        <button
          type="button"
          className="social-auth-button cine-auth-social-btn apple"
          disabled
          aria-label="Continue with Apple - not yet configured"
          title="Apple sign-in is not configured yet"
        >
          <Apple size={18} aria-hidden="true" />
          <span>Apple</span>
        </button>
      </div>
    </div>
  );
}
