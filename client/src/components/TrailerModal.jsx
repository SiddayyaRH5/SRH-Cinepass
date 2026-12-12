import React from "react";
import { createPortal } from "react-dom";
import { X } from "lucide-react";

import { getYouTubeEmbedUrl, getYouTubeWatchUrl } from "../lib/movieMedia";

/**
 * Accessible single-video trailer modal.
 *
 * The iframe is only mounted while the dialog is open, so closing the modal
 * stops every audio/video stream immediately and only one trailer can ever
 * play at a time. Escape, the close button and a backdrop click all dismiss
 * it, and focus returns to the control that opened it.
 */
export default function TrailerModal({ open, onClose, trailerKey, title }) {
  const dialogRef = React.useRef(null);
  const closeRef = React.useRef(null);

  React.useEffect(() => {
    if (!open) return undefined;

    const previousActive =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const previousOverflow = document.body.style.overflow;

    document.body.style.overflow = "hidden";
    closeRef.current?.focus();

    const onKeyDown = (event) => {
      if (event.key === "Escape") {
        event.preventDefault();
        onClose?.();
        return;
      }

      if (event.key !== "Tab") return;

      const focusable = dialogRef.current?.querySelectorAll(
        'button, a[href], iframe, [tabindex]:not([tabindex="-1"])'
      );

      if (!focusable || focusable.length === 0) return;

      const first = focusable[0];
      const last = focusable[focusable.length - 1];

      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };

    document.addEventListener("keydown", onKeyDown);

    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = previousOverflow;
      previousActive?.focus?.();
    };
  }, [open, onClose]);

  if (!open || !trailerKey) return null;

  const label = title || "Movie";

  return createPortal(
    <div
      className="cine-trailer-modal"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose?.();
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-label={`${label} trailer player`}
        className="cine-trailer-modal__panel"
      >
        <div className="cine-trailer-modal__head">
          <div className="min-w-0">
            <p className="cine-trailer-modal__eyebrow">Now playing</p>
            <h2 className="cine-trailer-modal__title">{label}</h2>
          </div>

          <button
            ref={closeRef}
            type="button"
            onClick={onClose}
            aria-label="Close trailer"
            className="cine-trailer-modal__close"
          >
            <X size={19} />
          </button>
        </div>

        <div className="cine-trailer-modal__stage">
          <iframe
            src={getYouTubeEmbedUrl(trailerKey)}
            title={`${label} trailer`}
            allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
            allowFullScreen
            className="absolute inset-0 h-full w-full"
          />
        </div>

        <p className="cine-trailer-modal__note">
          Trailer provided by TMDB.{" "}
          <a
            href={getYouTubeWatchUrl(trailerKey)}
            target="_blank"
            rel="noopener noreferrer"
          >
            Open on YouTube
          </a>
        </p>
      </div>
    </div>,
    document.body
  );
}
