import React from "react";
import { Link } from "react-router-dom";
import {
  ArrowUpRight,
  CheckCircle2,
  Gift,
  LifeBuoy,
  Mail,
  Phone,
  ShieldCheck,
  Ticket,
  Zap,
} from "lucide-react";

import BrandLogo from "./BrandLogo";

const exploreLinks = [
  ["Home", "/"],
  ["Movies", "/movies"],
  ["Trailers", "/trailers"],
  ["Theatres", "/theaters"],
  ["Watchlist", "/favorite"],
  ["My Bookings", "/My-Bookings"],
  ["Rewards", "/rewards"],
  ["Customer Support", "/support"],
];

const benefits = [
  { label: "Secure Booking", icon: ShieldCheck },
  { label: "Live Seat Status", icon: Zap },
  { label: "Instant Confirmation", icon: CheckCircle2 },
];

export default function Footer() {
  return (
    <footer className="cine-footer mt-8 border-t border-[var(--border)] bg-[var(--surface)] text-[var(--text-primary)] md:mt-12">
      <div className="mx-auto max-w-[1440px] px-4 py-5 md:px-8 md:py-10 lg:px-12">
        <div className="grid grid-cols-2 gap-x-4 gap-y-4 md:grid-cols-2 md:gap-8 lg:grid-cols-[1.5fr_1fr_1fr_1.2fr] lg:gap-10">
          {/* Brand */}
          <div className="col-span-2 animate-cine-rise md:col-span-1" style={{ animationDelay: "40ms" }}>
            <div className="cine-footer-logo group inline-flex">
              <BrandLogo variant="footer" />
            </div>
            <p className="mt-2.5 max-w-sm text-xs leading-5 text-[var(--text-secondary)] md:mt-4 md:text-sm md:leading-6">
              <span className="md:hidden">Your cinema, simplified.</span>
              <span className="hidden md:inline">
                Your cinema, simplified. Discover movies, choose your theatre,
                pick the perfect seats and carry your ticket wherever the story
                takes you.
              </span>
            </p>
            <div className="mt-3 hidden flex-wrap gap-2 md:mt-5 md:flex">
              {benefits.map(({ label, icon: Icon }) => (
                <span
                  key={label}
                  className="cine-footer-benefit inline-flex items-center gap-1.5 rounded-lg border border-[var(--border)] bg-[var(--surface-soft)] px-2.5 py-1.5 text-[11px] font-medium text-[var(--text-secondary)] transition-colors duration-200 hover:border-[var(--brand)] hover:text-[var(--brand)]"
                >
                  <Icon size={13} className="text-[var(--brand)]" />
                  {label}
                </span>
              ))}
            </div>
          </div>

          {/* Explore */}
          <div className="animate-cine-rise" style={{ animationDelay: "100ms" }}>
            <p className="mb-2 text-[10px] font-semibold uppercase tracking-[.18em] text-[var(--brand)] md:mb-4 md:text-[11px]">
              Explore
            </p>
            <div className="grid grid-cols-2 gap-x-4 gap-y-1.5 text-[13px] text-[var(--text-secondary)] md:grid-cols-1 md:gap-2.5 md:text-sm">
              {exploreLinks.map(([label, to]) => (
                <Link key={to} to={to} className="cine-footer-link w-fit">
                  {label}
                </Link>
              ))}
            </div>
          </div>

          {/* Need help */}
          <div className="animate-cine-rise" style={{ animationDelay: "160ms" }}>
            <p className="mb-2 text-[10px] font-semibold uppercase tracking-[.18em] text-[var(--brand)] md:mb-4 md:text-[11px]">
              Need Help
            </p>
            <div className="grid gap-1.5 text-[13px] text-[var(--text-secondary)] md:gap-3 md:text-sm">
              <a
                href="mailto:Siddusrh@gmail.com"
                className="cine-footer-contact flex items-center gap-2 transition hover:text-[var(--brand)] md:gap-2.5"
              >
                <Mail size={14} className="shrink-0 text-[var(--brand)] md:hidden" />
                <Mail
                  size={15}
                  className="hidden shrink-0 text-[var(--brand)] md:block"
                />
                Siddusrh@gmail.com
              </a>
              <a
                href="tel:+918088285205"
                className="cine-footer-contact flex items-center gap-2 transition hover:text-[var(--brand)] md:gap-2.5"
              >
                <Phone size={14} className="shrink-0 text-[var(--brand)] md:hidden" />
                <Phone
                  size={15}
                  className="hidden shrink-0 text-[var(--brand)] md:block"
                />
                +91 80882 85205
              </a>
              <Link
                to="/support"
                className="cine-footer-contact flex items-center gap-2 transition hover:text-[var(--brand)] md:gap-2.5"
              >
                <LifeBuoy size={14} className="shrink-0 text-[var(--brand)] md:hidden" />
                <LifeBuoy
                  size={15}
                  className="hidden shrink-0 text-[var(--brand)] md:block"
                />
                Support Centre
              </Link>
              <p className="mt-0.5 hidden items-center gap-2 text-xs text-[var(--text-muted)] md:mt-1 md:flex">
                <Ticket size={14} className="text-[var(--brand)]" />
                Movie tickets, made simple.
              </p>
            </div>
          </div>

          {/* Rewards & Offers */}
          <div className="col-span-2 animate-cine-rise md:col-span-1" style={{ animationDelay: "220ms" }}>
            <p className="mb-2 text-[10px] font-semibold uppercase tracking-[.18em] text-[var(--brand)] md:mb-4 md:text-[11px]">
              Rewards &amp; Offers
            </p>
            <Link
              to="/rewards"
              className="cine-rewards-card group block rounded-xl border p-3 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] md:p-4"
              aria-label="Explore Rewards and Offers"
            >
              <div className="relative flex items-center gap-2.5 md:items-start md:gap-3">
                <span className="cine-rewards-icon grid h-8 w-8 shrink-0 place-items-center rounded-lg border border-[var(--border)] bg-[var(--brand-subtle)] text-[var(--brand)] md:h-10 md:w-10">
                  <Gift size={16} className="md:hidden" />
                  <Gift size={19} className="hidden md:block" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="flex items-center justify-between gap-2">
                    <span className="block text-[13px] font-semibold text-[var(--text-primary)] md:text-sm">
                      Earn on every booking
                    </span>
                    <ArrowUpRight
                      size={13}
                      className="shrink-0 text-[var(--brand)] md:hidden"
                      aria-hidden="true"
                    />
                  </span>
                  <span className="mt-0.5 hidden text-xs leading-5 text-[var(--text-secondary)] md:mt-1 md:block">
                    Collect points, redeem rewards and unlock member-only offers.
                  </span>
                  <span className="mt-1 hidden items-center gap-1 text-xs font-semibold text-[var(--brand)] md:mt-3 md:inline-flex">
                    Explore rewards <ArrowUpRight size={13} />
                  </span>
                </span>
              </div>
            </Link>
          </div>
        </div>

        <div className="cine-footer-rule mt-4 h-px w-full md:mt-8" />

        <div className="mt-3 flex flex-wrap items-center justify-between gap-x-3 gap-y-1 text-[10px] leading-4 text-[var(--text-muted)] md:mt-5 md:text-xs">
          <span>© {new Date().getFullYear()} SRH CinePass. All rights reserved.</span>
          <span className="inline-flex items-center gap-1">
            Built for the big screen <ArrowUpRight size={12} />
          </span>
        </div>
      </div>
    </footer>
  );
}
