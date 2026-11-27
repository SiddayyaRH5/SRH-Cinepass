import React from "react";

/**
 * Shared customer content wrapper. The fixed global navbar is accounted
 * for by the single .cine-page offset token, so routed pages no longer
 * need their own top-padding hacks.
 */
export default function PageShell({
  as: Component = "main",
  className = "",
  children,
  ...rest
}) {
  return (
    <Component className={`cine-page mx-auto w-full ${className}`} {...rest}>
      {children}
    </Component>
  );
}
