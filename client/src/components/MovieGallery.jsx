import React from "react";
import { createPortal } from "react-dom";
import { Image as ImageIcon, X } from "lucide-react";

/**
 * A small, real-asset gallery built only from the artwork the catalogue
 * actually stores for a movie (backdrop + poster). It never fabricates stills.
 */
export default function MovieGallery({ movie }) {
  const title = movie?.title || "Movie";
  const images = React.useMemo(() => {
    const list = [];

    if (movie?.backdropUrl) {
      list.push({ src: movie.backdropUrl, label: "Backdrop", alt: `${title} backdrop` });
    }

    if (movie?.posterUrl) {
      list.push({ src: movie.posterUrl, label: "Poster", alt: `${title} poster` });
    }

    return list;
  }, [movie?.backdropUrl, movie?.posterUrl, title]);

  const [active, setActive] = React.useState(null);
  const closeRef = React.useRef(null);

  React.useEffect(() => {
    if (!active) return undefined;

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    closeRef.current?.focus();

    const onKeyDown = (event) => {
      if (event.key === "Escape") setActive(null);
    };

    document.addEventListener("keydown", onKeyDown);

    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = previousOverflow;
    };
  }, [active]);

  if (images.length === 0) return null;

  return (
    <div>
      <div className="mb-4 flex items-end justify-between gap-3">
        <div>
          <p className="cine-section-eyebrow flex items-center gap-2">
            <ImageIcon size={13} />
            Gallery
          </p>
          <h2 className="mt-1.5 text-xl font-semibold tracking-tight sm:text-2xl">
            Photos
          </h2>
        </div>

        <span className="text-xs text-[var(--text-muted)]">
          {images.length} image{images.length === 1 ? "" : "s"}
        </span>
      </div>

      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
        {images.map((image) => (
          <button
            key={image.label}
            type="button"
            onClick={() => setActive(image)}
            className="cine-gallery-tile group"
            aria-label={`Open ${image.alt}`}
          >
            <img
              src={image.src}
              alt={image.alt}
              width={image.label === "Poster" ? 300 : 640}
              height={image.label === "Poster" ? 450 : 360}
              loading="lazy"
              decoding="async"
              className="cine-gallery-tile__image"
            />
            <span className="cine-gallery-tile__label">{image.label}</span>
          </button>
        ))}
      </div>

      {active &&
        createPortal(
          <div
            className="cine-trailer-modal"
            onMouseDown={(event) => {
              if (event.target === event.currentTarget) setActive(null);
            }}
          >
            <div
              role="dialog"
              aria-modal="true"
              aria-label={active.alt}
              className="cine-gallery-lightbox"
            >
              <div className="cine-gallery-lightbox__head">
                <p className="truncate text-sm font-medium text-[var(--text-primary)]">
                  {active.alt}
                </p>
                <button
                  ref={closeRef}
                  type="button"
                  onClick={() => setActive(null)}
                  aria-label="Close image"
                  className="cine-trailer-modal__close"
                >
                  <X size={18} />
                </button>
              </div>

              <img
                src={active.src}
                alt={active.alt}
                className="cine-gallery-lightbox__image"
              />
            </div>
          </div>,
          document.body
        )}
    </div>
  );
}
