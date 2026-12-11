import { money } from "./formatters";
import { seatLabel } from "./seatLabels";

const CATEGORY_ORDER = {
  PRIME: 0,
  EXECUTIVE: 1,
  REGULAR: 2,
};

const CATEGORY_ALIASES = {
  PRIME: "PRIME",
  PREMIUM: "PRIME",
  EXECUTIVE: "EXECUTIVE",
  CLUB: "EXECUTIVE",
  REGULAR: "REGULAR",
  STANDARD: "REGULAR",
  NORMAL: "REGULAR",
};

/**
 * The backend seat contract currently exposes only id, seatNumber and booked.
 * Keep all presentation-only derivation in one place so the page never
 * invents a category, price or accessibility flag the API did not send.
 */
export function seatDisplayLabel(seat) {
  return seatLabel(seat?.seatNumber) || seat?.seatNumber || `Seat ${seat?.id}`;
}

export function seatPresentation(seat) {
  return {
    unavailable: Boolean(seat?.booked),
    accessible: Boolean(
      seat?.wheelchairAccessible ?? seat?.accessible ?? seat?.isAccessible
    ),
  };
}

export function resolveSeatCategory(seat) {
  const raw =
    seat?.category ?? seat?.seatCategory ?? seat?.tier ?? seat?.zone ?? null;

  if (raw === null || raw === undefined || String(raw).trim() === "") {
    return null;
  }

  const normalized = String(raw).trim().toUpperCase();
  return CATEGORY_ALIASES[normalized] || normalized;
}

export function resolveSeatPrice(seat, show) {
  const raw = seat?.price ?? seat?.ticketPrice ?? seat?.amount;
  const numeric = Number(raw);

  if (
    raw !== null &&
    raw !== undefined &&
    raw !== "" &&
    Number.isFinite(numeric) &&
    numeric >= 0
  ) {
    return numeric;
  }

  return Number(show?.ticketPrice || 0);
}

export function seatTooltip(seat, { price, category, state } = {}) {
  const label = seatDisplayLabel(seat);
  const parts = [`Seat ${label}`];

  if (category) parts.push(category);
  parts.push(money(price));

  if (state === "booked") parts.push("Unavailable");
  if (state === "selected") parts.push("Selected");

  return parts.join(" · ");
}

function toRows(items) {
  const grouped = new Map();

  items.forEach((seat, index) => {
    const label = seatDisplayLabel(seat);
    const [, row = "Seats"] = /^([A-Za-z]+)\d+$/.exec(label) || [];

    if (!grouped.has(row)) grouped.set(row, []);
    grouped.get(row).push({ seat, index, label });
  });

  return [...grouped.entries()].map(([row, rowItems]) => ({
    row,
    items: rowItems,
  }));
}

/**
 * Real categories are used when the API supplies them. When it does not, all
 * seats are shown as one REGULAR tier at the show's actual ticket price.
 * No premium tier or price is ever fabricated.
 */
export function buildSeatGroups(seats, show) {
  const list = Array.isArray(seats) ? seats : [];
  const hasCategories = list.some((seat) => resolveSeatCategory(seat));

  if (!hasCategories) {
    return [
      {
        key: "regular",
        label: "REGULAR",
        tone: "regular",
        derived: true,
        price: Number(show?.ticketPrice || 0),
        count: list.length,
        rows: toRows(list),
      },
    ];
  }

  const grouped = new Map();

  list.forEach((seat) => {
    const category = resolveSeatCategory(seat) || "REGULAR";
    if (!grouped.has(category)) grouped.set(category, []);
    grouped.get(category).push(seat);
  });

  return [...grouped.entries()]
    .sort(
      ([left], [right]) =>
        (CATEGORY_ORDER[left] ?? 50) - (CATEGORY_ORDER[right] ?? 50)
    )
    .map(([label, groupSeats], index) => {
      const price = Math.min(
        ...groupSeats.map((seat) => resolveSeatPrice(seat, show))
      );

      return {
        key: `${label}-${index}`,
        label,
        tone: label.toLowerCase(),
        derived: false,
        price,
        count: groupSeats.length,
        rows: toRows(groupSeats),
      };
    });
}

export function supportsAccessibleSeats(seats) {
  return Array.isArray(seats)
    ? seats.some((seat) => seatPresentation(seat).accessible)
    : false;
}
