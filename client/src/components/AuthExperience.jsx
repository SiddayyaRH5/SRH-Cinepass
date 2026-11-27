import React from "react";

import AuthBrandPanel from "./AuthBrandPanel";

/**
 * Shared two-column authentication composition. Both columns use the same
 * sizing token and stretch together, so Login and Signup stay aligned while
 * taller forms simply expand the shared row instead of being clipped.
 */
export default function AuthExperience({ slides, children }) {
  return (
    <main className="cine-auth-layout relative z-10 mx-auto grid w-full min-w-0 max-w-[1440px] flex-1 grid-cols-1 gap-6 px-4 pb-8 pt-5 sm:px-6 sm:pt-7 lg:grid-cols-[minmax(0,1fr)_minmax(0,0.95fr)] lg:items-stretch lg:gap-10 lg:px-8 lg:py-8 xl:gap-16 xl:px-10">
      <AuthBrandPanel slides={slides} />

      <section
        data-testid="auth-form-card"
        className="cine-auth-column cine-auth-form-card relative w-full min-w-0 rounded-[24px] border border-cyan-300/[.12] bg-[#0a0e13]/90 p-5 shadow-[0_30px_100px_rgba(0,0,0,0.55)] backdrop-blur-xl sm:rounded-[28px] sm:p-8 lg:p-9 xl:p-10"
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
