import { useEffect, useRef } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import { apiFetch } from "../lib/api";
import { useAuth } from "../context/AuthContext";

export default function OAuth2Success() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const { login } = useAuth();

  const processed = useRef(false);

  useEffect(() => {
    // Prevent React StrictMode from running this twice
    if (processed.current) return;

    processed.current = true;

    const completeGoogleLogin = async () => {
      try {
        const token = searchParams.get("token");

        // Remove the token query parameter immediately so it does not linger
        // in browser history or the address bar while /api/auth/me runs.
        window.history.replaceState(
          {},
          document.title,
          "/oauth2/success"
        );

        if (!token) {
          localStorage.removeItem("cinepassToken");
          localStorage.removeItem("cinepassUser");

          navigate("/login", {
            replace: true,
          });

          return;
        }

        localStorage.setItem("cinepassToken", token);

        const userResponse = await apiFetch("/api/auth/me");

        login({
          token: token,
          id: userResponse.id,
          name: userResponse.name,
          email: userResponse.email,
          role: userResponse.role,
        });

        navigate("/", {
          replace: true,
        });
      } catch (error) {
        // Clean invalid authentication state on failure.
        localStorage.removeItem("cinepassToken");
        localStorage.removeItem("cinepassUser");

        navigate("/login", {
          replace: true,
          state: {
            googleError:
              error?.message ||
              "Google authentication failed",
          },
        });
      }
    };

    completeGoogleLogin();
  }, [navigate, searchParams, login]);

  return (
    <div
      className="
        min-h-screen
        flex
        items-center
        justify-center
        bg-[#030507]
        text-white
      "
    >
      <div className="text-center">

        <div
          className="
            mx-auto
            mb-5
            h-10
            w-10
            animate-spin
            rounded-full
            border-2
            border-white/10
            border-t-cyan-300
          "
        />

        <h2 className="text-lg font-medium">
          Signing you in...
        </h2>

        <p className="mt-2 text-sm text-white/40">
          Please wait while we complete your Google login.
        </p>

      </div>
    </div>
  );
}