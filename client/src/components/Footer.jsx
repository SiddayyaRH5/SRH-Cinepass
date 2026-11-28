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
    <footer className="cine-footer mt-12 border-t border-[var(--border)] bg-[var(--surface)] text-[var(--text-primary)]">
      <div className="mx-auto max-w-[1440px] px-5 py-10 sm:px-8 lg:px-12">
        <div className="grid gap-8 md:grid-cols-2 lg:grid-cols-[1.5fr_1fr_1fr_1.2fr] lg:gap-10">
          {/* Brand */}
          <div className="animate-cine-rise" style={{ animationDelay: "40ms" }}>
            <div className="cine-footer-logo group inline-flex">
              <BrandLogo variant="footer" />
            </div>
            <p className="mt-4 max-w-sm text-sm leading-6 text-[var(--text-secondary)]">
              Your cinema, simplified. Discover movies, choose your theatre,
              pick the perfect seats and carry your ticket wherever the story
              takes you.
            </p>
            <div className="mt-5 flex flex-wrap gap-2">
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
            <p className="mb-4 text-[11px] font-semibold uppercase tracking-[.18em] text-[var(--brand)]">
              Explore
            </p>
            <div className="grid gap-2.5 text-sm text-[var(--text-secondary)] sm:grid-cols-2 md:grid-cols-1">
              {exploreLinks.map(([label, to]) => (
                <Link key={to} to={to} className="cine-footer-link w-fit">
                  {label}
                </Link>
              ))}
            </div>
          </div>

          {/* Need help */}
          <div className="animate-cine-rise" style={{ animationDelay: "160ms" }}>
            <p className="mb-4 text-[11px] font-semibold uppercase tracking-[.18em] text-[var(--brand)]">
              Need Help
            </p>
            <div className="grid gap-3 text-sm text-[var(--text-secondary)]">
              <a
                href="mailto:Siddusrh@gmail.com"
                className="cine-footer-contact flex items-center gap-2.5 transition hover:text-[var(--brand)]"
              >
                <Mail size={15} className="text-[var(--brand)]" />
                Siddusrh@gmail.com
              </a>
              <a
                href="tel:+918088285205"
                className="cine-footer-contact flex items-center gap-2.5 transition hover:text-[var(--brand)]"
              >
                <Phone size={15} className="text-[var(--brand)]" />
                +91 80882 85205
              </a>
              <Link
                to="/support"
                className="cine-footer-contact flex items-center gap-2.5 transition hover:text-[var(--brand)]"
              >
                <LifeBuoy size={15} className="text-[var(--brand)]" />
                Support Centre
              </Link>
              <p className="mt-1 flex items-center gap-2 text-xs text-[var(--text-muted)]">
                <Ticket size={14} className="text-[var(--brand)]" />
                Movie tickets, made simple.
              </p>
            </div>
          </div>

          {/* Rewards & Offers */}
          <div className="animate-cine-rise" style={{ animationDelay: "220ms" }}>
            <p className="mb-4 text-[11px] font-semibold uppercase tracking-[.18em] text-[var(--brand)]">
              Rewards &amp; Offers
            </p>
            <Link
              to="/rewards"
              className="cine-rewards-card group block rounded-xl border p-4 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)]"
              aria-label="Explore Rewards and Offers"
            >
              <div className="relative flex items-start gap-3">
                <span className="cine-rewards-icon grid h-10 w-10 shrink-0 place-items-center rounded-lg border border-[var(--border)] bg-[var(--brand-subtle)] text-[var(--brand)]">
                  <Gift size={19} />
                </span>
                <span className="min-w-0">
                  <span className="block text-sm font-semibold text-[var(--text-primary)]">
                    Earn on every booking
                  </span>
                  <span className="mt-1 block text-xs leading-5 text-[var(--text-secondary)]">
                    Collect points, redeem rewards and unlock member-only offers.
                  </span>
                  <span className="mt-3 inline-flex items-center gap-1 text-xs font-semibold text-[var(--brand)]">
                    Explore rewards <ArrowUpRight size={13} />
                  </span>
                </span>
              </div>
            </Link>
          </div>
        </div>

        <div className="cine-footer-rule mt-8 h-px w-full" />

        <div className="mt-5 flex flex-col justify-between gap-2 text-xs text-[var(--text-muted)] sm:flex-row">
          <span>© {new Date().getFullYear()} SRH CinePass. All rights reserved.</span>
          <span className="inline-flex items-center gap-1">
            Built for the big screen <ArrowUpRight size={12} />
          </span>
        </div>
      </div>
    </footer>
  );
}
