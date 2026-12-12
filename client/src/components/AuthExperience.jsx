import React from "react";

import AuthBrandPanel from "./AuthBrandPanel";

/**
 * Shared two-column authentication composition. The grid owns exactly two
 * regions — cinematic brand panel and form card — so no nested grid or empty
 * middle column can reappear. Both cards stretch to the same row height on
 * desktop, matching the reference composition.
 */
export default function AuthExperience({ slides, children, variant = "login" }) {
  return (
    <main className="cine-auth-layout relative z-10 mx-auto grid w-full min-w-0 max-w-[1560px] flex-1 grid-cols-1 gap-4 px-3 pb-6 pt-4 sm:gap-5 sm:px-5 sm:pt-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,0.95fr)] lg:items-stretch lg:gap-5 lg:px-6 lg:py-6 xl:gap-6 xl:px-8">
      <AuthBrandPanel slides={slides} variant={variant} />

      <section
        data-testid="auth-form"
        className="cine-auth-column cine-auth-form-card relative flex w-full min-w-0 flex-col overflow-hidden rounded-[26px] border border-cyan-300/[.12] bg-[#0a0e13]/90 p-5 shadow-[0_30px_100px_rgba(0,0,0,0.55)] backdrop-blur-xl sm:rounded-[30px] sm:p-7 lg:justify-center lg:p-8 xl:p-10"
      >
        <div className="cine-auth-card-glow" aria-hidden="true" />
        <div
          className="pointer-events-none absolute inset-x-8 top-0 h-px bg-gradient-to-r from-transparent via-cyan-300/40 to-transparent"
          aria-hidden="true"
        />
        <div
          className="pointer-events-none absolute -right-16 -top-20 h-56 w-56 rounded-full bg-cyan-400/10 blur-3xl"
          aria-hidden="true"
        />

        <div className="relative z-10 mx-auto w-full max-w-[500px]">
          {children}
        </div>
      </section>
    </main>
  );
}
