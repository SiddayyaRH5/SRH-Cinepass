import { matchPath } from "react-router-dom";

/**
 * Explicit authentication route patterns. matchPath gives exact/segments
 * matching instead of fragile substring checks (e.g. /login-help).
 */
export const AUTH_ROUTE_PATTERNS = [
  "/login",
  "/signup",
  "/forgot-password",
  "/reset-password",
  "/oauth2/success",
  "/auth/*",
];

export function isAuthRoute(pathname) {
  if (!pathname) return false;
  return AUTH_ROUTE_PATTERNS.some((path) => Boolean(matchPath(path, pathname)));
}
