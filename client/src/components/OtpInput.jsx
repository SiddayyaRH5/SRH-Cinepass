import React from "react";

import { OTP_LENGTH } from "../lib/otp";

/**
 * Six single-digit boxes with paste distribution, keyboard navigation and
 * one-time-code autofill support. The value stays in component state; it is
 * never written to browser storage.
 */
export default function OtpInput({
  value,
  onChange,
  disabled = false,
  autoFocus = false,
  describedBy,
}) {
  const inputs = React.useRef([]);

  const digits = Array.from(
    { length: OTP_LENGTH },
    (_, index) => value?.[index] || ""
  );

  const code = digits.join("");

  React.useEffect(() => {
    if (autoFocus) {
      inputs.current[0]?.focus();
    }
  }, [autoFocus]);

  React.useEffect(() => {
    if (!code) {
      inputs.current[0]?.focus();
    }
  }, [code]);

  const focusDigit = (index) => {
    const input = inputs.current[
      Math.max(0, Math.min(OTP_LENGTH - 1, index))
    ];

    if (input) {
      input.focus();
      input.select();
    }
  };

  const setDigit = (index, digit) => {
    const next = [...digits];
    next[index] = digit;
    onChange(next);
  };

  const handleChange = (index, rawValue) => {
    const entered = rawValue.replace(/\D/g, "");

    if (!entered) {
      setDigit(index, "");
      return;
    }

    if (entered.length === 1) {
      setDigit(index, entered);
      focusDigit(index + 1);
      return;
    }

    const next = [...digits];
    let cursor = index;

    for (const digit of entered) {
      if (cursor >= OTP_LENGTH) {
        break;
      }

      next[cursor] = digit;
      cursor += 1;
    }

    onChange(next);
    focusDigit(cursor);
  };

  const handleKeyDown = (index, event) => {
    if (event.key === "Backspace") {
      event.preventDefault();

      if (digits[index]) {
        setDigit(index, "");
        return;
      }

      if (index > 0) {
        const next = [...digits];
        next[index - 1] = "";
        onChange(next);
        focusDigit(index - 1);
      }

      return;
    }

    if (event.key === "ArrowLeft" && index > 0) {
      event.preventDefault();
      focusDigit(index - 1);
      return;
    }

    if (event.key === "ArrowRight" && index < OTP_LENGTH - 1) {
      event.preventDefault();
      focusDigit(index + 1);
    }
  };

  const handlePaste = (index, event) => {
    const pasted = (event.clipboardData?.getData("text") || "")
      .replace(/\D/g, "")
      .slice(0, OTP_LENGTH - index);

    if (!pasted) {
      return;
    }

    event.preventDefault();

    const next = [...digits];

    [...pasted].forEach((digit, offset) => {
      next[index + offset] = digit;
    });

    onChange(next);
    focusDigit(index + pasted.length);
  };

  return (
    <div
      role="group"
      aria-label="Six-digit verification code"
      className="grid grid-cols-6 gap-2 sm:gap-3"
      data-testid="otp-input-group"
    >
      {digits.map((digit, index) => (
        <input
          key={index}
          ref={(element) => {
            inputs.current[index] = element;
          }}
          type="text"
          inputMode="numeric"
          pattern="[0-9]*"
          maxLength={OTP_LENGTH}
          value={digit}
          onChange={(event) => handleChange(index, event.target.value)}
          onKeyDown={(event) => handleKeyDown(index, event)}
          onPaste={(event) => handlePaste(index, event)}
          onFocus={(event) => event.target.select()}
          disabled={disabled}
          autoComplete={index === 0 ? "one-time-code" : "off"}
          aria-label={`Digit ${index + 1} of ${OTP_LENGTH}`}
          aria-describedby={describedBy}
          className="h-12 w-full min-w-0 rounded-xl border border-white/10 bg-white/[.04] text-center text-lg font-semibold tracking-[0.1em] text-white outline-none transition placeholder:text-white/20 focus:border-cyan-300/60 focus:ring-2 focus:ring-cyan-300/15 disabled:opacity-50 sm:h-[52px]"
        />
      ))}
    </div>
  );
}
