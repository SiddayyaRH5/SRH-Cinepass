import React from "react";
import { createPortal } from "react-dom";
import {
  CupSoda,
  Leaf,
  Minus,
  Plus,
  Popcorn,
  ShoppingBag,
  Sparkles,
  UtensilsCrossed,
  WheatOff,
  X,
} from "lucide-react";

import {
  CONCESSION_CATEGORIES,
  CONCESSION_MENU,
  DIETARY_FILTERS,
} from "../../lib/concessions";
import { money } from "../../lib/formatters";

function CategoryIcon({ category }) {
  if (category === "popcorn") return <Popcorn size={18} aria-hidden="true" />;
  if (category === "drinks") return <CupSoda size={18} aria-hidden="true" />;
  if (category === "combos") return <Sparkles size={18} aria-hidden="true" />;
  return <UtensilsCrossed size={18} aria-hidden="true" />;
}

function DietaryIcon({ id }) {
  if (id === "vegan") return <Leaf size={13} aria-hidden="true" />;
  return <WheatOff size={13} aria-hidden="true" />;
}

export default function FoodBeverageDrawer({
  open,
  onClose,
  cart,
  onChangeQty,
  onClear,
  foodCount,
  foodTotal,
}) {
  const [category, setCategory] = React.useState("all");
  const [activeDietary, setActiveDietary] = React.useState([]);

  React.useEffect(() => {
    if (!open) return undefined;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const handleKey = (event) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", handleKey);
    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", handleKey);
    };
  }, [open, onClose]);

  if (!open) return null;

  const toggleDietary = (filterId) => {
    setActiveDietary((prev) =>
      prev.includes(filterId)
        ? prev.filter((id) => id !== filterId)
        : [...prev, filterId]
    );
  };

  const visibleItems = CONCESSION_MENU.filter((item) => {
    if (category !== "all" && item.category !== category) return false;
    if (activeDietary.length > 0) {
      const tags = item.dietary || [];
      return activeDietary.every((filterId) => tags.includes(filterId));
    }
    return true;
  });

  const drawerContent = (
    <div
      className="premium-fb-backdrop"
      role="presentation"
      onClick={onClose}
    >
      <div
        className="premium-fb-drawer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="fb-drawer-title"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="premium-fb-drawer__header">
          <div className="premium-fb-drawer__title-group">
            <span className="premium-fb-drawer__icon" aria-hidden="true">
              <Popcorn size={18} />
            </span>
            <div>
              <p className="premium-eyebrow">Concessions</p>
              <h2 id="fb-drawer-title">Food &amp; Beverages</h2>
            </div>
          </div>
          <button
            type="button"
            className="premium-fb-drawer__close"
            onClick={onClose}
            aria-label="Close food and beverage menu"
          >
            <X size={18} aria-hidden="true" />
          </button>
        </div>

        <p className="premium-fb-drawer__note">
          Pre-order fresh snacks for theatre counter pickup. Paid separately at
          the cinema counter so your online ticket checkout stays instant.
        </p>

        <div
          className="premium-fb-tabs"
          role="tablist"
          aria-label="Snack categories"
        >
          {CONCESSION_CATEGORIES.map((tab) => {
            const active = category === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={active}
                className={active ? "is-active" : ""}
                onClick={() => setCategory(tab.id)}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        <div
          className="premium-fb-dietary"
          role="group"
          aria-label="Dietary filters"
        >
          <span className="premium-fb-dietary__label">Dietary:</span>
          {DIETARY_FILTERS.map((filter) => {
            const active = activeDietary.includes(filter.id);
            return (
              <button
                key={filter.id}
                type="button"
                aria-pressed={active}
                className={`premium-fb-dietary__pill is-${filter.id}${active ? " is-active" : ""}`}
                onClick={() => toggleDietary(filter.id)}
              >
                <DietaryIcon id={filter.id} />
                {filter.label}
              </button>
            );
          })}
          {activeDietary.length > 0 && (
            <button
              type="button"
              className="premium-fb-dietary__reset"
              onClick={() => setActiveDietary([])}
            >
              Clear
            </button>
          )}
        </div>

        {visibleItems.length === 0 ? (
          <div className="premium-fb-empty" role="status">
            <p>No snacks match your selected dietary filters in this category.</p>
            <button
              type="button"
              className="premium-fb-add"
              onClick={() => setActiveDietary([])}
            >
              Reset dietary filters
            </button>
          </div>
        ) : (
          <ul className="premium-fb-list" aria-label="Available food and beverages">
            {visibleItems.map((item) => {
              const qty = Math.max(0, Number(cart?.[item.id] || 0));
              const dietaryTags = item.dietary || [];
              return (
                <li key={item.id} className="premium-fb-item">
                  <span className="premium-fb-item__thumb" aria-hidden="true">
                    <CategoryIcon category={item.category} />
                  </span>
                  <div className="premium-fb-item__body">
                    <div className="premium-fb-item__head">
                      <span
                        className="premium-fb-veg"
                        title={item.veg ? "Vegetarian" : "Non-vegetarian"}
                        aria-label={item.veg ? "Vegetarian" : "Non-vegetarian"}
                      />
                      <h3>{item.name}</h3>
                      {item.popular && (
                        <span className="premium-fb-badge">Popular</span>
                      )}
                      {dietaryTags.map((tagId) => {
                        const meta = DIETARY_FILTERS.find((f) => f.id === tagId);
                        if (!meta) return null;
                        return (
                          <span
                            key={tagId}
                            className={`premium-fb-dietary-tag is-${tagId}`}
                            title={meta.label}
                          >
                            {meta.shortLabel}
                          </span>
                        );
                      })}
                    </div>
                    <p className="premium-fb-item__size">{item.size}</p>
                    <p className="premium-fb-item__desc">{item.description}</p>
                    <div className="premium-fb-item__footer">
                      <strong>{money(item.price)}</strong>
                      {qty === 0 ? (
                        <button
                          type="button"
                          className="premium-fb-add"
                          onClick={() => onChangeQty(item.id, 1)}
                          aria-label={`Add ${item.name}`}
                        >
                          <Plus size={14} aria-hidden="true" />
                          Add
                        </button>
                      ) : (
                        <div
                          className="premium-fb-stepper"
                          role="group"
                          aria-label={`${item.name} quantity`}
                        >
                          <button
                            type="button"
                            onClick={() => onChangeQty(item.id, qty - 1)}
                            aria-label={`Remove one ${item.name}`}
                          >
                            <Minus size={13} aria-hidden="true" />
                          </button>
                          <span aria-live="polite">{qty}</span>
                          <button
                            type="button"
                            disabled={qty >= 10}
                            onClick={() => onChangeQty(item.id, qty + 1)}
                            aria-label={`Add one more ${item.name}`}
                          >
                            <Plus size={13} aria-hidden="true" />
                          </button>
                        </div>
                      )}
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}

        <div className="premium-fb-drawer__footer">
          <div className="premium-fb-drawer__subtotal">
            <span>
              <ShoppingBag size={14} aria-hidden="true" />
              {foodCount} {foodCount === 1 ? "item" : "items"} · Pay at counter
            </span>
            <strong>{money(foodTotal)}</strong>
          </div>
          <div className="premium-fb-drawer__actions">
            {foodCount > 0 && (
              <button
                type="button"
                className="premium-fb-clear"
                onClick={onClear}
              >
                Clear
              </button>
            )}
            <button
              type="button"
              className="premium-fb-done"
              onClick={onClose}
            >
              Done
            </button>
          </div>
        </div>
      </div>
    </div>
  );

  return typeof document !== "undefined"
    ? createPortal(drawerContent, document.body)
    : drawerContent;
}
