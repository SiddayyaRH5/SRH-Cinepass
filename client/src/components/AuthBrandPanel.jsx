import React from "react";
import {
  Clapperboard,
  Gift,
  QrCode,
  ShieldCheck,
  Sparkles,
} from "lucide-react";

import BrandLogo from "./BrandLogo";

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
 */
export default function AuthBrandPanel({ slides = [] }) {
  return (
    <section
      data-testid="auth-brand-panel"
      className="cine-auth-column cine-auth-panel relative isolate flex flex-col overflow-hidden rounded-[28px] border border-cyan-300/10 bg-[#070c14]/60 px-6 py-10 sm:px-9 sm:py-12 lg:px-10 lg:py-14"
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
      <div className="relative z-10 flex w-full max-w-[620px] flex-col gap-5">
        <div>
          <div className="cine-auth-logo-stage mb-6 sm:mb-7">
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
            className="cine-auth-slides min-h-[5.5rem] sm:min-h-[6rem] lg:min-h-[6.5rem]"
          >
            {slides.map((slide, index) => (
              <h1
                key={slide}
                className="cine-auth-slide text-3xl font-semibold leading-[1.15] tracking-[-0.03em] sm:text-4xl lg:text-[2.75rem]"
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

        {/* Clearly visible, reserved 3D showcase area */}
        <div
          className="cine-auth-showcase"
          data-testid="auth-3d-showcase"
          aria-hidden="true"
        >
          <span className="cine-auth-prop cine-auth-prop--ticket">
            <i />
          </span>
          <span className="cine-auth-prop cine-auth-prop--reel">
            <i />
          </span>
          <span className="cine-auth-prop cine-auth-prop--strip cine-auth-prop--strip-1" />
          <span className="cine-auth-prop cine-auth-prop--strip cine-auth-prop--strip-2" />
          <span className="cine-auth-prop cine-auth-prop--cube cine-auth-prop--cube-1">
            <i />
          </span>
          <span className="cine-auth-prop cine-auth-prop--cube cine-auth-prop--cube-2">
            <i />
          </span>
          <span className="cine-auth-prop cine-auth-prop--diamond" />
          <span className="cine-auth-prop cine-auth-prop--panel cine-auth-prop--panel-1" />
          <span className="cine-auth-prop cine-auth-prop--panel cine-auth-prop--panel-2" />
        </div>

        <div>
          <div
            data-testid="auth-marquee"
            className="cine-auth-marquee border-y border-cyan-300/10 py-3 text-[11px] font-semibold uppercase tracking-[0.22em] text-white/45"
          >
            <div className="cine-auth-marquee__track">
              <MarqueeGroup />
              <MarqueeGroup hidden />
            </div>
          </div>

          <div
            data-testid="auth-features"
            className="cine-auth-feature-grid mt-5 grid grid-cols-1 gap-3 sm:grid-cols-2"
          >
            {FEATURES.map(({ icon: Icon, title, detail }, index) => (
              <div
                key={title}
                className="cine-auth-feature group flex items-center gap-3 rounded-2xl border border-white/[.08] bg-white/[.03] px-4 py-3"
                style={{ animationDelay: `${80 + index * 70}ms` }}
              >
                <span className="cine-auth-feature__icon grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-cyan-300/20 bg-cyan-300/[.07] text-cyan-300">
                  <Icon size={17} />
                </span>
                <span className="min-w-0">
                  <span className="block text-sm font-medium text-white/85">{title}</span>
                  <span className="block truncate text-[11px] text-white/40">{detail}</span>
                </span>
              </div>
            ))}
          </div>

          <p className="mt-5 flex items-center gap-2 text-[11px] text-white/35">
            <Sparkles size={13} className="text-cyan-300/70" />
            A smoother way to go to the movies.
          </p>
        </div>
      </div>
    </section>
  );
}
