import React from "react";

import {
  Clapperboard,
  Gift,
  QrCode,
  ShieldCheck,
  Sparkles,
} from "lucide-react";

import BrandLogo from "./BrandLogo";
import AuthMovieShowcase from "./AuthMovieShowcase";

const FEATURES = [
  {
    icon: "Clapperboard",
    title: "Discover movies",
    detail: "Find shows and theatres near you",
  },
  {
    icon: "ShieldCheck",
    title: "Secure booking",
    detail: "Book with confidence",
  },
  {
    icon: "QrCode",
    title: "Digital tickets",
    detail: "Your QR ticket, always with you",
  },
  {
    icon: "Gift",
    title: "Rewards & offers",
    detail: "Earn points on every booking",
  },
];

const MARQUEE_ITEMS = [
  "MOVIES",
  "THEATRES",
  "SHOWTIMES",
  "DIGITAL TICKETS",
  "EXCLUSIVE OFFERS",
  "REWARDS",
];

const PARTICLE_COUNT = 16;

function MarqueeGroup({ hidden = false }) {
  return (
    <div
      className="cine-auth-marquee__group"
      aria-hidden={hidden ? "true" : undefined}
    >
      {MARQUEE_ITEMS.map((item) => (
        <React.Fragment key={item}>
          <span>{item}</span>
          <span className="text-cyan-300/80">✦</span>
        </React.Fragment>
      ))}
    </div>
  );
}

/**
 * Animated cinematic branding column shared by Login and Signup.
 *
 * The layout is a compact, natural flow: logo, eyebrow, headline,
 * description, a dedicated 3D showcase, then marquee, features and
 * tagline. No flex spacer or justify-between is used to fake height.
 * On mobile, the panels stack deliberately with a reorganized layout.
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

/**
 * Shared two-column authentication composition. Both columns use the same
 * sizing token and stretch together, so Login and Signup stay aligned while
 * taller forms simply expand the shared row instead of being clipped.
 */
function AuthBrandPanel({ slides = [] }) {
  return (
    <section
      data-testid="auth-brand-panel"
      className="cine-auth-column cine-auth-panel relative isolate flex min-w-0 flex-col overflow-hidden rounded-[24px] border border-cyan-300/10 bg-[#070c14]/60 px-5 py-7 sm:rounded-[28px] sm:px-9 sm:py-10 lg:px-9 lg:py-12 xl:px-10 xl:py-14"
    >
      {/* Animated background environment — behind the content */}
      <div className="cine-auth-grid3d" aria-hidden="true" />
      <div className="cine-auth-scan" aria-hidden="true" />
      <div className="cine-auth-line cine-auth-line--1" aria-hidden="true" />
      <div className="cine-auth-line cine-auth-line--2" aria-hidden="true" />
      <div className="cine-auth-line cine-auth-line--3" aria-hidden="true" />
      <div className="cine-auth-laser cine-auth-laser--1" aria-hidden="true" />
      <div className="cine-auth-laser cine-auth-laser--2" aria-hidden="true" />
      <div className="cine-auth-node cine-auth-node--1" aria-hidden="true" />
      <div className="cine-auth-node cine-auth-node--2" aria-hidden="true" />
      <div className="cine-auth-film cine-auth-film--top" aria-hidden="true" />
      <div className="cine-auth-film cine-auth-film--middle" aria-hidden="true" />
      <div className="cine-auth-film cine-auth-film--bottom" aria-hidden="true" />
      <div className="cine-auth-streak" aria-hidden="true" />

      <div className="cine-auth-particles" data-testid="auth-particles" aria-hidden="true">
        {Array.from({ length: PARTICLE_COUNT }, (_, index) => (
          <i key={index} />
        ))}
      </div>

      {/* Compact content flow */}
      <div className="relative z-10 flex w-full min-w-0 max-w-[620px] flex-col gap-4 sm:gap-5">
        <div className="min-w-0">
          <div className="cine-auth-logo-stage mb-5 sm:mb-7">
            <div className="cine-auth-logo-float">
              <BrandLogo variant="auth" />
            </div>
          </div>

          <div className="mb-3 flex items-center gap-3">
            <span className="h-px w-9 bg-cyan-300/60" aria-hidden="true" />
            <span className="text-[11px] font-semibold uppercase tracking-[0.3em] text-cyan-300">
              Cinema without friction
            </span>
          </div>

          <div
            data-testid="auth-promotional-slides"
            className="cine-auth-slides min-h-[4.75rem] sm:min-h-[5.5rem] lg:min-h-[6.5rem]"
          >
            {slides.map((slide, index) => (
              <h1
                key={slide}
                className="cine-auth-slide text-2xl font-semibold leading-[1.15] tracking-[-0.03em] sm:text-3xl lg:text-[2.6rem] xl:text-[2.75rem]"
                style={{ "--i": index }}
              >
                {slide}
              </h1>
            ))}
          </div>

          <p className="mt-3 max-w-[540px] text-sm leading-6 text-white/65">
            Discover movies, choose your theatre and reserve the perfect seats
            with a seamless CinePass experience.
          </p>
        </div>

        {/* Real trending movie showcase — shared between Login & Signup */}
        <AuthMovieShowcase />

        <div className="min-w-0">
          <div
            data-testid="auth-marquee"
            className="cine-auth-marquee max-w-full border-y border-cyan-300/10 py-2.5 text-[10px] font-semibold uppercase tracking-[0.18em] text-white/45 sm:py-3 sm:text-[11px] sm:tracking-[0.22em]"
          >
            <div className="cine-auth-marquee__track">
              <MarqueeGroup />
              <MarqueeGroup hidden />
            </div>
          </div>

          <div
            data-testid="auth-features"
            className="cine-auth-feature-grid mt-4 grid max-w-full grid-cols-2 gap-2 sm:mt-5 sm:gap-3"
          >
            {FEATURES.map(({ icon: Icon, title, detail }, index) => (
              <div
                key={title}
                className="cine-auth-feature group flex min-w-0 items-center gap-2 rounded-2xl border border-white/[.08] bg-white/[.03] px-3 py-2.5 sm:gap-3 sm:px-4 sm:py-3"
                style={{ animationDelay: `${80 + index * 70}ms` }}
              >
                <span className="cine-auth-feature__icon grid h-8 w-8 shrink-0 place-items-center rounded-xl border border-cyan-300/20 bg-cyan-300/[.07] text-cyan-300 sm:h-9 sm:w-9">
                  <Icon size={16} className="sm:hidden" />
                  <Icon size={17} className="hidden sm:block" />
                </span>
                <span className="min-w-0">
                  <span className="block text-[12px] font-medium leading-tight text-white/85 sm:text-sm">
                    {title}
                  </span>
                  <span className="block text-[10px] leading-3 text-white/40 sm:text-[11px] sm:leading-4">
                    {detail}
                  </span>
                </span>
              </div>
            ))}
          </div>

          <p className="mt-4 flex items-center gap-2 text-[11px] text-white/35 sm:mt-5">
            <Sparkles size={13} className="text-cyan-300/70" /> A smoother way to go to the movies.
          </p>
        </div>
      </div>
    </section>
  );
}

export { AuthBrandPanel };