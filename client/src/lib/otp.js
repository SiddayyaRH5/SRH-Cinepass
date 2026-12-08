export const OTP_LENGTH = 6;

export function createEmptyOtp() {
  return Array.from({ length: OTP_LENGTH }, () => "");
}

export function otpCode(digits) {
  return digits.join("");
}

export function isCompleteOtp(digits) {
  return (
    Array.isArray(digits) &&
    digits.length === OTP_LENGTH &&
    digits.every((digit) => /^\d$/.test(digit))
  );
}
