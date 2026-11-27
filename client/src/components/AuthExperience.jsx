import React from "react";

import AuthBrandPanel from "./AuthBrandPanel";

/**
 * Shared two-column authentication composition. Both columns use the same
 * sizing token and stretch together, so Login and Signup stay aligned while
 * taller forms simply expand the shared row instead of being clipped.
 */
export default function AuthExperience({ slides, children }) {
  return (
    <main className="cine-auth-layout relative z-10 mx-auto grid w-full max-w-[1440px] flex-1 grid-cols-1 gap-8 px-4 pb-10 pt-6 sm:px-6 sm:pt-8 lg:grid-cols-[minmax(0,1fr)_minmax(0,0.95fr)] lg:items-stretch lg:gap-12 lg:px-10 lg:py-10 xl:gap-16">
      <AuthBrandPanel slides={slides} />

      <section
        data-testid="auth-form-card"
        className="cine-auth-column cine-auth-form-card relative w-full rounded-[28px] border border-cyan-300/[.12] bg-[#0a0e13]/90 p-6 shadow-[0_30px_100px_rgba(0,0,0,0.55)] backdrop-blur-xl sm:p-9 lg:p-10"
      >
        <div className="cine-auth-card-glow" aria-hidden="true" />
        <div
          className="pointer-events-none absolute inset-x-8 top-0 h-px bg-gradient-to-r from-transparent via-cyan-300/40 to-transparent"
          aria-hidden="true"
        />
        <div className="relative z-10">{children}</div>
      </section>
    </main>
  );
}
