import React from "react";

/**
 * Reusable SRH CinePass brand logo.
 *
 * The exact official artwork is always rendered with object-contain so its
 * original aspect ratio is preserved. Navbar, admin and footer variants add
 * a shared dark-navy frame with a subtle cyan border and ambient shadow.
 */
const LOGO_SRC = "/assets/srh-cinepass-logo.png";

const FRAME_BASE = [
  "inline-flex shrink-0 items-center justify-center overflow-hidden",
  "border border-cyan-400/40 bg-[#080f18]",
  "shadow-[0_0_12px_rgba(14,165,233,0.16)]",
  "transition-[border-color,box-shadow,filter,transform] duration-200 ease-out",
  "hover:border-[#00D9FF] hover:shadow-[0_0_18px_rgba(0,217,255,0.32)] hover:brightness-105",
  "group-hover:border-[#00D9FF] group-hover:shadow-[0_0_18px_rgba(0,217,255,0.32)] group-hover:brightness-105",
  "focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#00D9FF]",
  "group-focus-visible:outline group-focus-visible:outline-2 group-focus-visible:outline-offset-2 group-focus-visible:outline-[#00D9FF]",
  "motion-reduce:transition-none motion-reduce:transform-none",
].join(" ");

const FRAME_VARIANTS = {
  navbar: {
    frame: "w-[125px] rounded-xl p-0.5 sm:w-[155px]",
    image: "w-[115px] max-h-[52px] sm:w-[145px] sm:max-h-[58px]",
  },
  admin: {
    frame: "rounded-xl p-1",
    image: "h-9 w-auto",
  },
  footer: {
    frame: "w-[192px] rounded-[14px] p-[3px] sm:w-[222px] lg:w-[252px]",
    image: "w-[180px] max-h-[82px] sm:w-[210px] sm:max-h-[96px] lg:w-[240px] lg:max-h-[110px]",
  },
};

const PLAIN_VARIANTS = {
  ticket: "h-10 w-auto",
  auth: "h-auto w-[280px] sm:w-[360px]",
  splash: "h-auto w-[320px] sm:w-[420px]",
};

export default function BrandLogo({
  variant = "navbar",
  className = "",
  alt = "SRH CinePass",
}) {
  const framed = FRAME_VARIANTS[variant];

  if (!framed) {
    return (
      <img
        src={LOGO_SRC}
        alt={alt}
        className={`block max-w-full object-contain ${
          PLAIN_VARIANTS[variant] || PLAIN_VARIANTS.auth
        } ${className}`}
      />
    );
  }

  return (
    <span className={`${FRAME_BASE} ${framed.frame} ${className}`}>
      <img
        src={LOGO_SRC}
        alt={alt}
        className={`block h-auto max-w-full object-contain ${framed.image}`}
      />
    </span>
  );
}
