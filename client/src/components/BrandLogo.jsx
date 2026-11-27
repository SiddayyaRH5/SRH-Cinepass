import React from "react";

/**
 * Reusable SRH CinePass brand logo.
 *
 * Every variant renders the exact official artwork at
 * /assets/srh-cinepass-logo.png. The image is displayed with object-contain
 * so its original aspect ratio is preserved without cropping or distortion.
 */
const LOGO_SRC = "/assets/srh-cinepass-logo.png";

const VARIANT_CLASSES = {
  navbar: "h-9 w-auto sm:h-11",
  admin: "h-9 w-auto",
  ticket: "h-10 w-auto",
  footer: "h-auto w-[220px] sm:w-[280px]",
  auth: "h-auto w-[280px] sm:w-[360px]",
  splash: "h-auto w-[320px] sm:w-[420px]",
};

export default function BrandLogo({
  variant = "navbar",
  className = "",
  alt = "SRH CinePass",
}) {
  const sizing = VARIANT_CLASSES[variant] || VARIANT_CLASSES.navbar;

  return (
    <img
      src={LOGO_SRC}
      alt={alt}
      className={`block max-w-full object-contain ${sizing} ${className}`}
    />
  );
}
