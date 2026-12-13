// IST (Asia/Kolkata, UTC+05:30) calendar helpers for the booking date window.

/**
 * The current calendar date in IST as YYYY-MM-DD. Intl applies the offset, so
 * this is correct whatever the browser's local timezone is.
 */
export function istToday() {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Kolkata",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date());
}

/**
 * The rolling seven-day window starting today (IST).
 *
 * Each day is anchored at UTC midnight of its IST calendar date, so the ISO
 * string, the weekday label and the month always describe the same day and no
 * local-timezone conversion can shift them.
 *
 * @returns {Array<{dateStr: string, dayLabel: string, dayNumber: string,
 *   month: string, isToday: boolean, isPast: boolean}>}
 */
export function computeSevenDayDates() {
  const today = istToday();
  const [year, month, day] = today.split("-").map(Number);
  const dates = [];

  for (let i = 0; i < 7; i++) {
    const anchored = new Date(Date.UTC(year, month - 1, day + i));
    const iso = anchored.toISOString().slice(0, 10); // YYYY-MM-DD
    const label = (options) =>
      anchored.toLocaleDateString("en-IN", { ...options, timeZone: "UTC" });

    dates.push({
      dateStr: iso,
      dayLabel: label({ weekday: "long" }),
      dayNumber: label({ day: "numeric" }),
      month: label({ month: "short" }),
      isToday: iso === today,
      isPast: iso < today,
    });
  }
  return dates;
}
