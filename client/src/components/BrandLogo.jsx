import React from "react";

/**
 * Single reusable SRH CinePass brand logo presentation.
 *
 * Every variant uses the same rounded rectangular frame, cyan border,
 * dark cinematic surface and restrained animated highlight. The official
 * artwork is never replaced or cropped: object-contain preserves it.
 */
const LOGO_SRC = "/assets/srh-cinepass-logo.png";

const FRAME_VARIANTS = {
  navbar: {
    frame: "w-[128px] rounded-xl p-0.5 sm:w-[158px]",
    image: "w-[120px] max-h-[52px] sm:w-[150px] sm:max-h-[58px]",
  },
  auth: {
    frame: "w-[224px] rounded-2xl p-2 sm:w-[300px] lg:w-[336px]",
    image: "w-[204px] max-h-[92px] sm:w-[276px] sm:max-h-[116px] lg:w-[312px]",
  },
  footer: {
    frame: "w-[173px] rounded-xl p-[3px] sm:w-[198px] lg:w-[228px]",
    image: "w-[165px] max-h-[74px] sm:w-[190px] sm:max-h-[85px] lg:w-[220px] lg:max-h-[95px]",
  },
  admin: {
    frame: "w-14 rounded-xl p-1",
    image: "w-12 max-h-9",
  },
  ticket: {
    frame: "w-12 rounded-lg p-0.5 print:w-10 print:border-0 print:bg-transparent print:shadow-none",
    image: "w-11 max-h-11 print:w-9",
  },
};

export default function BrandLogo({
  variant = "navbar",
  className = "",
  alt = "SRH CinePass",
}) {
  const size = FRAME_VARIANTS[variant] || FRAME_VARIANTS.navbar;

  return (
    <span
      data-testid="brand-logo-frame"
      data-variant={variant}
      className={`cine-logo-frame inline-flex shrink-0 items-center justify-center overflow-hidden ${size.frame} ${className}`}
    >
      <picture className="contents">
        <source srcSet="/assets/srh-cinepass-logo.webp" type="image/webp" />
        <img
          src={LOGO_SRC}
          alt={alt}
          className={`block h-auto max-w-full object-contain ${size.image}`}
        />
      </picture>
      <span className="cine-logo-sweep" aria-hidden="true" />
    </span>
  );
}
