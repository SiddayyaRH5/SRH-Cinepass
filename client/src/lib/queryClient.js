import { QueryClient } from "@tanstack/react-query";

/**
 * Retry only failures that can plausibly succeed on a second attempt.
 *
 * A 4xx response is a decision about the request itself (401/403/404/409...),
 * so retrying it just doubles the failed requests in the network log without
 * changing the outcome. Network failures and 5xx responses get one retry.
 */
export function shouldRetry(failureCount, error) {
  if (failureCount >= 1) return false;

  const status = error?.status;

  if (typeof status === "number" && status >= 400 && status < 500) {
    return false;
  }

  return true;
}

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 1000 * 60 * 5,
      gcTime: 1000 * 60 * 15,
      retry: shouldRetry,
      refetchOnWindowFocus: false,
      refetchOnReconnect: true,
    },
  },
});
