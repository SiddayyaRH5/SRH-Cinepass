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
  { label: "Secure booking", icon: ShieldCheck },
  { label: "Live seat status", icon: Zap },
  { label: "Instant confirmation", icon: CheckCircle2 },
];

export default function Footer() {
  return (
    <footer className="cine-footer mt-12 border-t border-white/[.07] bg-[#040609]">
      <div className="mx-auto max-w-[1440px] px-5 py-4 sm:px-8 md:py-8 lg:px-12">
        <div className="grid gap-3 md:grid-cols-[1.5fr_1fr_1fr] md:gap-10">
          {/* Column 1: brand */}
          <div className="animate-cine-rise" style={{ animationDelay: "40ms" }}>
            <div className="cine-footer-logo group inline-flex">
              <BrandLogo variant="footer" />
            </div>

            <p className="mt-1.5 max-w-md text-[11px] leading-4 text-white/45 md:text-xs md:leading-5">
              Your cinema, simplified. Discover movies, choose your theatre,
              pick the perfect seats and carry your ticket wherever the story
              takes you.
            </p>

            <div className="mt-2 flex flex-wrap gap-1">
              {benefits.map(({ label, icon: Icon }) => (
                <span
                  key={label}
                  className="cine-footer-benefit group inline-flex items-center gap-1 rounded-full border border-white/10 bg-white/[.03] px-1.5 py-0.5 text-[9px] text-white/50 transition-colors duration-200 hover:border-cyan-300/40 hover:bg-cyan-300/[.06] hover:text-cyan-100 md:px-2 md:py-1 md:text-[11px]"
                >
                  <Icon
                    size={11}
                    className="text-cyan-300/70 transition-transform duration-200 group-hover:-translate-y-0.5 group-hover:text-cyan-200"
                  />
                  {label}
                </span>
              ))}
            </div>
          </div>

          {/* Column 2: explore */}
          <div className="animate-cine-rise" style={{ animationDelay: "100ms" }}>
            <p className="mb-1.5 text-[10px] font-semibold uppercase tracking-[.2em] text-cyan-300">
              Explore
            </p>
            <div className="grid grid-cols-3 gap-x-2 gap-y-1.5 text-[12px] text-white/55 md:grid-cols-1 md:text-sm">
              {exploreLinks.map(([label, to]) => (
                <Link key={to} to={to} className="cine-footer-link w-fit">
                  {label}
                </Link>
              ))}
            </div>
          </div>

          {/* Column 3: need help + rewards feature */}
          <div className="animate-cine-rise" style={{ animationDelay: "160ms" }}>
            <p className="mb-1.5 text-[10px] font-semibold uppercase tracking-[.2em] text-cyan-300">
              Need help?
            </p>
            <div className="grid gap-1.5 text-[12px] text-white/55 md:text-sm">
              <a
                href="mailto:Siddusrh@gmail.com"
                className="cine-footer-contact flex items-center gap-2.5 hover:text-cyan-200"
              >
                <Mail size={13} className="transition-colors duration-200" />
                Siddusrh@gmail.com
              </a>
              <Link
                to="/support"
                className="cine-footer-contact flex items-center gap-2.5 hover:text-cyan-200"
              >
                <LifeBuoy size={13} className="text-cyan-300/70" />
                Support Centre
              </Link>
              <a
                href="tel:+918088285205"
                className="cine-footer-contact flex items-center gap-2.5 hover:text-cyan-200"
              >
                <Phone size={13} className="transition-colors duration-200" />
                +91 80882 85205
              </a>
              <span className="flex items-center gap-2.5">
                <Ticket size={13} className="text-cyan-300/60" />
                Movie tickets, made simple.
              </span>
            </div>

            {/* Compact, animated Rewards & Offers feature */}
            <Link
              to="/rewards"
              className="cine-rewards-card group mt-2 block focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-cyan-300"
              aria-label="Explore Rewards and Offers"
            >
              <span className="cine-rewards-accent absolute left-0 top-0 h-full w-[3px]" aria-hidden="true" />
              <div className="flex items-center gap-3">
                <span className="cine-rewards-icon grid h-8 w-8 shrink-0 place-items-center rounded-lg border border-cyan-300/30 bg-cyan-300/10 text-cyan-200">
                  <Gift size={18} />
                </span>
                <span className="min-w-0">
                  <span className="block text-[13px] font-semibold text-white">
                    Rewards &amp; Offers
                  </span>
                  <span className="mt-0.5 block text-[11px] leading-4 text-white/50">
                    Earn points, unlock rewards and enjoy exclusive offers.
                  </span>
                  <span className="mt-1 block text-[11px] font-semibold text-cyan-300">
                    Explore rewards →
                  </span>
                </span>
              </div>
            </Link>
          </div>
        </div>

        <div
          className="cine-footer-rule mt-3 h-px w-full md:mt-5"
          style={{ animationDelay: "200ms" }}
        />

        <div
          className="mt-2 flex flex-col justify-between gap-1 text-[10px] text-white/30 animate-cine-rise sm:flex-row md:mt-4"
          style={{ animationDelay: "220ms" }}
        >
          <span>
            © {new Date().getFullYear()} SRH CinePass. All rights reserved.
          </span>
          <span className="flex items-center gap-1">
            Built for the big screen <ArrowUpRight size={11} />
          </span>
        </div>
      </div>
    </footer>
  );
}
