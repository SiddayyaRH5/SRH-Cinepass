import React from "react";
import { Link } from "react-router-dom";
import { ArrowUpRight } from "lucide-react";

/**
 * Compact footer for authentication pages. It carries the same CinePass
 * styling without the full marketing-height footer competing with forms.
 */
export default function AuthFooter() {
  return (
    <footer
      data-testid="auth-footer"
      className="cine-auth-footer relative z-10 border-t border-white/[.07] bg-[#040609]/80"
    >
      <div className="mx-auto flex max-w-[1280px] flex-col items-center justify-between gap-2 px-5 py-4 text-[11px] text-white/35 sm:flex-row lg:px-8">
        <span>© {new Date().getFullYear()} SRH CinePass. All rights reserved.</span>
        <nav className="flex flex-wrap items-center justify-center gap-x-5 gap-y-1">
          <Link to="/privacy" className="transition hover:text-cyan-200">
            Privacy Policy
          </Link>
          <Link to="/terms" className="transition hover:text-cyan-200">
            Terms and Conditions
          </Link>
          <Link
            to="/support"
            className="inline-flex items-center gap-1 transition hover:text-cyan-200"
          >
            Customer Support <ArrowUpRight size={11} />
          </Link>
        </nav>
      </div>
    </footer>
  );
}
