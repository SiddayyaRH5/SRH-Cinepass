import { Check } from "lucide-react";

const STEPS = [
  { id: 1, label: "Select Movie" },
  { id: 2, label: "Select Show" },
  { id: 3, label: "Choose Seats" },
  { id: 4, label: "Payment" },
];

export default function BookingProgress({ currentStep = 3 }) {
  return (
    <nav className="premium-progress-wrap" aria-label="Booking progress">
      <ol className="premium-progress">
        {STEPS.map((step, index) => {
          const state =
            step.id < currentStep
              ? "complete"
              : step.id === currentStep
                ? "current"
                : "upcoming";

          return (
            <li
              key={step.id}
              className={`premium-progress__step is-${state}`}
              aria-current={state === "current" ? "step" : undefined}
            >
              <span className="premium-progress__marker" aria-hidden="true">
                {state === "complete" ? <Check size={13} /> : step.id}
              </span>
              <span className="premium-progress__label">{step.label}</span>
              {index < STEPS.length - 1 && (
                <span className="premium-progress__line" aria-hidden="true" />
              )}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
