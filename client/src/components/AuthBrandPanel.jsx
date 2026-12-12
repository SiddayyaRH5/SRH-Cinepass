import React from "react";

import {
  Clapperboard,
  Gift,
  Popcorn,
  QrCode,
  ShieldCheck,
  Sparkles,
  Ticket,
} from "lucide-react";

import BrandLogo from "./BrandLogo";
import AuthMovieShowcase from "./AuthMovieShowcase";

const FEATURES = [
  {
    icon: Clapperboard,
    title: "Discover movies",
    detail: "Find shows and theatres near you",
  },
  {
    icon: ShieldCheck,
    title: "Secure booking",
    detail: "Book with confidence",
  },
  {
    icon: QrCode,
    title: "Digital tickets",
    detail: "Your QR ticket, always with you",
  },
  {
    icon: Gift,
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

const HERO_COPY = {
  login: {
    title: "Welcome Back!",
    description:
      "Login to book movies, manage your bookings and enjoy exclusive offers.",
  },
  signup: {
    title: "Create Your Account",
    description:
      "Join SRH CinePass and start booking your favourite movies instantly.",
  },
  reset: {
    title: "Reset Your Password",
    description:
      "Recover access to your CinePass account in a few secure steps.",
  },
};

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
 * Cinematic branding column shared by Login and Signup.
 *
 * Composition mirrors the reference: brand mark, cinematic eyebrow, a large
 * promotional headline, a real featured-movie screen, and supporting feature
 * cards. The two-column shell lives in AuthExperience, so this file contains
 * exactly one panel and can never create a nested grid or empty middle column.
 */
export default function AuthBrandPanel({ slides = [], variant = "login" }) {
  const hero = HERO_COPY[variant] || HERO_COPY.login;

  return (
    <section
      data-testid="auth-brand-panel"
      className="cine-auth-column cine-auth-panel relative isolate flex min-w-0 flex-col overflow-hidden rounded-[28px] border border-cyan-300/10 bg-[#050b18]/80 px-5 py-6 sm:rounded-[32px] sm:px-7 sm:py-8 lg:px-9 lg:py-9 xl:px-11 xl:py-10"
    >
      {/* Cinema hall atmosphere, drawn from the project's own theatre art. */}
      <div className="cine-auth-theatre" aria-hidden="true" />
      <div className="cine-auth-spotlight cine-auth-spotlight--one" aria-hidden="true" />
      <div className="cine-auth-spotlight cine-auth-spotlight--two" aria-hidden="true" />
      <div className="cine-auth-seats" aria-hidden="true" />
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
      <div className="cine-auth-film cine-auth-film--bottom" aria-hidden="true" />
      <div className="cine-auth-streak" aria-hidden="true" />

      <div
        className="cine-auth-particles"
        data-testid="auth-particles"
        aria-hidden="true"
      >
        {Array.from({ length: PARTICLE_COUNT }, (_, index) => (
          <i key={index} />
        ))}
      </div>

      <div className="cine-auth-flairs" aria-hidden="true">
        <span className="cine-auth-flair cine-auth-flair--popcorn">
          <Popcorn size={18} />
        </span>
        <span className="cine-auth-flair cine-auth-flair--clap">
          <Clapperboard size={17} />
        </span>
        <span className="cine-auth-flair cine-auth-flair--ticket">
          <Ticket size={16} />
        </span>
      </div>

      <div className="relative z-10 flex min-w-0 flex-1 flex-col">
        <div className="cine-auth-brand-head cine-auth-enter">
          <BrandLogo variant="auth" className="cine-auth-brand-logo" />

          <div className="cine-auth-brand-eyebrow">
            <span className="cine-auth-brand-rule" aria-hidden="true" />
            <span>Cinema without friction</span>
          </div>
        </div>

        <div className="cine-auth-hero-copy cine-auth-enter" style={{ "--enter-delay": "90ms" }}>
          <h1 className="cine-auth-headline">{hero.title}</h1>
          <p className="cine-auth-lede">{hero.description}</p>
        </div>

        <div className="cine-auth-screen-stage cine-auth-enter" style={{ "--enter-delay": "160ms" }}>
          <AuthMovieShowcase />
        </div>

        <div
          data-testid="auth-promotional-slides"
          className="cine-auth-slides cine-auth-slide-strip"
          aria-live="polite"
        >
          {slides.map((slide, index) => (
            <p
              key={slide}
              className="cine-auth-slide cine-auth-slide--tagline"
              style={{ "--i": index }}
            >
              <Sparkles size={12} aria-hidden="true" />
              <span>{slide}</span>
            </p>
          ))}
        </div>

        <div className="cine-auth-brand-footer cine-auth-enter" style={{ "--enter-delay": "230ms" }}>
          <div
            data-testid="auth-marquee"
            className="cine-auth-marquee cine-auth-marquee--rail max-w-full border-y border-cyan-300/10 py-2 text-[10px] font-semibold uppercase tracking-[0.18em] text-white/45"
          >
            <div className="cine-auth-marquee__track">
              <MarqueeGroup />
              <MarqueeGroup hidden />
            </div>
          </div>

          <div
            data-testid="auth-features"
            className="cine-auth-feature-grid mt-3 grid max-w-full grid-cols-2 gap-2 sm:mt-4 sm:gap-2.5"
          >
            {FEATURES.map(({ icon: Icon, title, detail }, index) => (
              <div
                key={title}
                className="cine-auth-feature group flex min-w-0 items-center gap-2.5 rounded-2xl border border-white/[.08] bg-white/[.03] px-2.5 py-2 sm:px-3 sm:py-2.5"
                style={{ animationDelay: `${90 + index * 70}ms` }}
              >
                <span className="cine-auth-feature__icon grid h-7 w-7 shrink-0 place-items-center rounded-lg border border-cyan-300/20 bg-cyan-300/[.07] text-cyan-300 sm:h-8 sm:w-8">
                  <Icon size={14} />
                </span>
                <span className="min-w-0">
                  <span className="block text-[11px] font-medium leading-tight text-white/85 sm:text-xs">
                    {title}
                  </span>
                  <span className="hidden text-[10px] leading-3 text-white/40 sm:block">
                    {detail}
                  </span>
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>
    </section>
  );
}

export { AuthBrandPanel };
