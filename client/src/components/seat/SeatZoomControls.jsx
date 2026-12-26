import { Maximize2, Minus, Plus } from "lucide-react";

const ZOOM_PRESETS = [
  { value: 0.6, label: "Fit", description: "Fit full row" },
  { value: 1.0, label: "Std", description: "Standard view" },
  { value: 1.3, label: "Close", description: "Close-up view" },
];

function getNextPreset(zoom) {
  const index = ZOOM_PRESETS.findIndex((preset) => Math.abs(preset.value - zoom) < 0.04);
  if (index === -1) {
    return zoom < 0.85 ? ZOOM_PRESETS[1] : zoom < 1.15 ? ZOOM_PRESETS[2] : ZOOM_PRESETS[0];
  }
  return ZOOM_PRESETS[(index + 1) % ZOOM_PRESETS.length];
}

export default function SeatZoomControls({
  zoom,
  onZoomIn,
  onZoomOut,
  onReset,
  onSetZoom,
  min = 0.6,
  max = 1.4,
}) {
  const percentage = Math.round(zoom * 100);
  const activePreset = ZOOM_PRESETS.find((preset) => Math.abs(preset.value - zoom) < 0.04);
  const nextPreset = getNextPreset(zoom);

  const handleCyclePreset = () => {
    if (onSetZoom) {
      onSetZoom(nextPreset.value);
    } else if (nextPreset.value === 1 && onReset) {
      onReset();
    }
  };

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
      <span className="premium-zoom__divider" aria-hidden="true" />
      <button
        type="button"
        className={`premium-zoom__preset${activePreset ? " is-preset-active" : ""}`}
        onClick={handleCyclePreset}
        title={`Switch to ${nextPreset.description} (${Math.round(nextPreset.value * 100)}%)`}
        aria-label={`Quick zoom preset, switch to ${nextPreset.label} ${Math.round(nextPreset.value * 100)} percent`}
      >
        <Maximize2 size={12} aria-hidden="true" />
        <span>{activePreset ? activePreset.label : "Preset"}</span>
      </button>
    </div>
  );
}
