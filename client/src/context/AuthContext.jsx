import React, {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";

import { apiUrl } from "../lib/api";
import { queryClient } from "../lib/queryClient";

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [token, setToken] = useState(() =>
    localStorage.getItem("cinepassToken")
  );

  const [user, setUser] = useState(() => {
    try {
      return JSON.parse(
        localStorage.getItem("cinepassUser") || "null"
      );
    } catch {
      return null;
    }
  });

  // ============================================================
  // SYNC AUTH STATE
  // ============================================================

  useEffect(() => {
    const syncAuth = () => {
      setToken(localStorage.getItem("cinepassToken"));

      try {
        setUser(
          JSON.parse(
            localStorage.getItem("cinepassUser") || "null"
          )
        );
      } catch {
        setUser(null);
      }
    };

    window.addEventListener("cinepass-auth", syncAuth);
    window.addEventListener("storage", syncAuth);

    return () => {
      window.removeEventListener("cinepass-auth", syncAuth);
      window.removeEventListener("storage", syncAuth);
    };
  }, []);

  // ============================================================
  // LOGIN
  // ============================================================

  const login = (data) => {
    if (!data?.token) {
      throw new Error("Authentication token is missing");
    }

    const userData = {
      id: data.id,
      name: data.name,
      email: data.email,
      role: data.role,
    };

    localStorage.setItem(
      "cinepassToken",
      data.token
    );

    localStorage.setItem(
      "cinepassUser",
      JSON.stringify(userData)
    );

    setToken(data.token);
    setUser(userData);

    window.dispatchEvent(
      new Event("cinepass-auth")
    );
  };

  // ============================================================
  // LOGOUT
  // ============================================================

  const logout = () => {
    const currentToken = localStorage.getItem("cinepassToken");
    const headers = { "X-Requested-With": "XMLHttpRequest" };
    if (currentToken) {
      headers.Authorization = `Bearer ${currentToken}`;
    }

    // Best-effort server logout to revoke the session and clear the HttpOnly cookie.
    try {
      fetch(apiUrl("/api/auth/logout"), {
        method: "POST",
        credentials: "include",
        headers,
      }).catch(() => {});
    } catch {
      // Ignore network/test environment errors while still clearing local state.
    }

    localStorage.removeItem("cinepassToken");
    localStorage.removeItem("cinepassUser");

    setToken(null);
    setUser(null);

    // Clear cached query data to prevent stale data from being shown
    // after logout or account switch.
    queryClient.clear();

    window.dispatchEvent(
      new Event("cinepass-auth")
    );
  };

  // ============================================================
  // UPDATE STORED USER (after a profile save)
  // ============================================================

  const updateUser = (partial) => {
    setUser((previous) => {
      if (!previous) return previous;

      const next = { ...previous, ...partial };
      localStorage.setItem("cinepassUser", JSON.stringify(next));
      return next;
    });
  };

  // ============================================================
  // AUTH STATE
  // ============================================================

  const value = useMemo(
    () => ({
      token,
      user,

      isAuthenticated: Boolean(
        token && user
      ),

      login,
      logout,
      updateUser,
    }),
    [token, user]
  );

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  );
}

// The hook intentionally lives with its provider so consumers import one module.
// eslint-disable-next-line react-refresh/only-export-components
export const useAuth = () => {
  const value = useContext(AuthContext);

  if (!value) {
    throw new Error(
      "useAuth must be used inside AuthProvider"
    );
  }

  return value;
};