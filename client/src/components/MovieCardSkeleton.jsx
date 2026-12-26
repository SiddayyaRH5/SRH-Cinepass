import React from "react";

export function MovieCardSkeleton() {
  return (
    <div
      className="flex h-full flex-col overflow-hidden rounded-lg border border-[var(--border)] bg-[var(--surface)] sm:rounded-2xl"
      aria-hidden="true"
    >
      <div className="aspect-[2/3] w-full animate-cine-shimmer bg-[var(--surface-soft)]" />
      <div className="flex flex-1 flex-col p-2.5 sm:p-4">
        <div className="h-4 w-4/5 animate-cine-shimmer rounded bg-[var(--surface-soft)] sm:h-5" />
        <div className="mt-2 h-3 w-3/5 animate-cine-shimmer rounded bg-[var(--surface-soft)]" />
        <div className="mt-auto flex items-center justify-between pt-3">
          <div className="h-3 w-16 animate-cine-shimmer rounded bg-[var(--surface-soft)]" />
          <div className="h-3 w-10 animate-cine-shimmer rounded bg-[var(--surface-soft)]" />
        </div>
      </div>
    </div>
  );
}

export function MovieGridSkeleton({ count = 10 }) {
  return (
    <div
      className="mt-6 grid grid-cols-2 gap-3 sm:grid-cols-3 sm:gap-4 lg:grid-cols-5"
      role="status"
      aria-label="Loading movies"
    >
      {Array.from({ length: count }).map((_, index) => (
        <MovieCardSkeleton key={index} />
      ))}
    </div>
  );
}
