import { Minus, Plus } from "lucide-react";

export default function SeatZoomControls({
  zoom,
  onZoomIn,
  onZoomOut,
  onReset,
  min = 0.6,
  max = 1.4,
}) {
  const percentage = Math.round(zoom * 100);

  return (
    <div className="premium-zoom" role="group" aria-label="Seat map zoom controls">
      <span className="premium-zoom__caption" aria-hidden="true">
        Zoom
      </span>
      <button
        type="button"
        onClick={onZoomOut}
        disabled={zoom <= min + 0.001}
        aria-label="Zoom out"
      >
        <Minus size={15} aria-hidden="true" />
      </button>
      <button
        type="button"
        className="premium-zoom__value"
        onClick={onReset}
        title="Reset zoom"
        aria-label={`Reset zoom, currently ${percentage} percent`}
      >
        {percentage}%
      </button>
      <button
        type="button"
        onClick={onZoomIn}
        disabled={zoom >= max - 0.001}
        aria-label="Zoom in"
      >
        <Plus size={15} aria-hidden="true" />
      </button>
    </div>
  );
}
