/**
 * Curated cinema food & beverage catalogue for pre-order during seat selection.
 * Totals are clearly tracked as pay-at-counter pre-orders so online payment
 * always matches the server-verified ticket total.
 */
export const CONCESSION_CATEGORIES = [
  { id: "all", label: "All" },
  { id: "combos", label: "Combos" },
  { id: "popcorn", label: "Popcorn" },
  { id: "drinks", label: "Drinks" },
  { id: "snacks", label: "Snacks" },
];

export const DIETARY_FILTERS = [
  { id: "vegan", label: "Vegan", shortLabel: "Vegan" },
  { id: "gluten-free", label: "Gluten-Free", shortLabel: "GF" },
];

export const CONCESSION_MENU = [
  {
    id: "combo-duo",
    name: "Blockbuster Duo Combo",
    category: "combos",
    size: "1 Large Popcorn + 2 Cold Drinks",
    description: "Our best-value sharing combo for two.",
    price: 490,
    veg: true,
    popular: true,
    dietary: ["gluten-free"],
  },
  {
    id: "combo-solo",
    name: "Classic Solo Combo",
    category: "combos",
    size: "1 Regular Popcorn + 1 Cold Drink",
    description: "Freshly popped salted corn with an iced beverage.",
    price: 290,
    veg: true,
    popular: false,
    dietary: ["gluten-free"],
  },
  {
    id: "popcorn-cheese-lg",
    name: "Cheesy Caramel Popcorn",
    category: "popcorn",
    size: "Large Tub (180g)",
    description: "Sweet caramel glaze meets savory cheddar seasoning.",
    price: 280,
    veg: true,
    popular: true,
    dietary: ["gluten-free"],
  },
  {
    id: "popcorn-butter-rg",
    name: "Classic Salted Popcorn",
    category: "popcorn",
    size: "Regular Tub (110g)",
    description: "Warm, crisp theatre-style buttered popcorn.",
    price: 190,
    veg: true,
    popular: false,
    dietary: ["gluten-free"],
  },
  {
    id: "drink-cola-lg",
    name: "Chilled Cola",
    category: "drinks",
    size: "Large (550ml)",
    description: "Served ice cold over crushed cubes.",
    price: 150,
    veg: true,
    popular: true,
    dietary: ["vegan", "gluten-free"],
  },
  {
    id: "drink-lime-rg",
    name: "Sparkling Fresh Lime",
    category: "drinks",
    size: "Regular (400ml)",
    description: "Tangy citrus cooler with a hint of mint.",
    price: 130,
    veg: true,
    popular: false,
    dietary: ["vegan", "gluten-free"],
  },
  {
    id: "snack-nachos",
    name: "Loaded Cheese Nachos",
    category: "snacks",
    size: "Tray + Salsa & Cheese Dip",
    description: "Crispy corn tortilla chips with warm jalapeño cheese.",
    price: 240,
    veg: true,
    popular: true,
    dietary: ["gluten-free"],
  },
  {
    id: "snack-samosa",
    name: "Crispy Veg Puffs (2 pcs)",
    category: "snacks",
    size: "Warm bakery pair",
    description: "Flaky spiced pastry served with tomato chutney.",
    price: 160,
    veg: true,
    popular: false,
    dietary: ["vegan"],
  },
];

export function computeConcessionCart(cart = {}) {
  const items = CONCESSION_MENU
    .map((item) => {
      const qty = Math.max(0, Math.floor(Number(cart[item.id] || 0)));
      if (!qty) return null;
      return { ...item, qty, lineTotal: item.price * qty };
    })
    .filter(Boolean);

  const count = items.reduce((sum, item) => sum + item.qty, 0);
  const total = items.reduce((sum, item) => sum + item.lineTotal, 0);

  return { items, count, total };
}

/**
 * Calculates auditorium occupancy metrics and per-seat popularity heatmap zones
 * from real loaded seat availability data.
 */
export function computeSeatHeatmap(seatGroups = [], isUnavailable = () => false) {
  const allRows = seatGroups.flatMap((group) => group.rows || []);
  const totalRows = Math.max(1, allRows.length);

  let totalSeats = 0;
  let bookedSeats = 0;
  const seatZones = new Map();
  const rowOccupancy = new Map();

  allRows.forEach((rowObj, rowIdx) => {
    const items = rowObj.items || [];
    const rowLen = items.length;
    const rowBooked = items.filter(({ seat }) => isUnavailable(seat)).length;
    const occRatio = rowLen > 0 ? rowBooked / rowLen : 0;

    totalSeats += rowLen;
    bookedSeats += rowBooked;

    // Preserve row key matching group + row label or bare row label fallback.
    rowOccupancy.set(rowObj.row, Math.round(occRatio * 100));

    // Classic viewing sweet spot peaks around 60% back from the screen.
    const rowDepthNorm = totalRows > 1 ? rowIdx / (totalRows - 1) : 0.6;
    const depthScore = Math.max(0, 1 - Math.abs(rowDepthNorm - 0.6) / 0.6);

    items.forEach(({ seat }, colIdx) => {
      const mid = (rowLen - 1) / 2;
      const centerScore = rowLen > 1 ? Math.max(0, 1 - Math.abs(colIdx - mid) / mid) : 1;
      const score = 0.55 * occRatio + 0.3 * centerScore + 0.15 * depthScore;

      let zone = "cool";
      if (score >= 0.58) zone = "hot";
      else if (score >= 0.34) zone = "warm";

      seatZones.set(seat.id, zone);
    });
  });

  const occupancyPct = totalSeats > 0 ? Math.round((bookedSeats / totalSeats) * 100) : 0;

  return {
    occupancyPct,
    totalSeats,
    bookedSeats,
    availableSeats: Math.max(0, totalSeats - bookedSeats),
    seatZones,
    rowOccupancy,
  };
}
