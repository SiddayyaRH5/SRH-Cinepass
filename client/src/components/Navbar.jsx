import React from "react";
import { Link, NavLink, useLocation, useNavigate } from "react-router-dom";
import {
  Award,
  Building2,
  ChevronDown,
  Clapperboard,
  Film,
  Heart,
  House,
  LifeBuoy,
  LogOut,
  Menu,
  MessageSquareText,
  ScanLine,
  Search,
  Sparkles,
  Ticket,
  User,
  X,
} from "lucide-react";

import BrandLogo from "./BrandLogo";
import ThemeToggle from "./ThemeToggle";
import LocationSelector from "./LocationSelector";
import NotificationBell from "./NotificationBell";
import { useAuth } from "../context/AuthContext";

const links = [
  { to: "/", label: "Home", icon: House },
  { to: "/movies", label: "Movies", icon: Clapperboard },
  { to: "/ai-recommender", label: "AI Picks", icon: Sparkles, authOnly: true },
  { to: "/trailers", label: "Trailers", icon: Film },
  { to: "/theaters", label: "Theatres", icon: Building2 },
  { to: "/favorite", label: "Watchlist", icon: Heart },
  { to: "/rewards", label: "Rewards", icon: Award },
  { to: "/support", label: "Support", icon: LifeBuoy },
  { to: "/My-Bookings", label: "My Bookings", icon: Ticket, authOnly: true },
];

const navLinkClass = ({ isActive }) =>
  `relative shrink-0 whitespace-nowrap rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] ${
    isActive
      ? "bg-[var(--brand-subtle)] text-[var(--brand)]"
      : "text-[var(--text-secondary)] hover:bg-[var(--hover)] hover:text-[var(--text-primary)]"
  }`;

export default function Navbar() {
  const { user, isAuthenticated, logout } = useAuth();
  const navigate = useNavigate();
  const visibleLinks = links.filter((link) => !link.authOnly || isAuthenticated);
  const location = useLocation();
  const profileRef = React.useRef(null);

  const [mobileOpen, setMobileOpen] = React.useState(false);
  const [profileOpen, setProfileOpen] = React.useState(false);
  const [searchOpen, setSearchOpen] = React.useState(false);
  const [search, setSearch] = React.useState("");

  React.useEffect(() => {
    setMobileOpen(false);
    setProfileOpen(false);
    setSearchOpen(false);
  }, [location.pathname]);

  React.useEffect(() => {
    if (!profileOpen) return undefined;

    function onPointerDown(event) {
      if (profileRef.current && !profileRef.current.contains(event.target)) {
        setProfileOpen(false);
      }
    }
    function onKeyDown(event) {
      if (event.key === "Escape") setProfileOpen(false);
    }

    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [profileOpen]);

  const submitSearch = (event) => {
    event.preventDefault();
    const value = search.trim();
    if (value) navigate(`/movies?search=${encodeURIComponent(value)}`);
  };

  const handleLogout = () => {
    logout();
    navigate("/");
    setMobileOpen(false);
    setProfileOpen(false);
  };

  return (
    <header
      data-testid="global-navbar"
      className="fixed inset-x-0 top-0 z-[100] px-3 py-3 sm:px-6 lg:px-8"
    >
      <div
        className={`cine-nav-surface mx-auto flex h-16 max-w-[1440px] items-center gap-3 rounded-2xl px-3 sm:px-4 lg:h-[68px] lg:px-5`}
      >
        <Link
          to="/"
          className="group shrink-0 rounded-lg focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] transition-transform hover:scale-[1.02]"
          aria-label="SRH CinePass home"
        >
          <BrandLogo variant="navbar" />
        </Link>

        <nav className="mx-auto hidden min-w-0 flex-1 items-center justify-center gap-1 xl:flex" aria-label="Main navigation">
          {visibleLinks.filter(({ to }) => ["/", "/movies", "/ai-recommender", "/trailers", "/theaters"].includes(to)).map(({ to, label }) => (
            <NavLink key={to} to={to} className={navLinkClass}>
              {label}
            </NavLink>
          ))}
        </nav>

        <div className="ml-auto flex items-center gap-1.5 sm:gap-2">
          <NotificationBell />
          <div className="hidden sm:block">
            <ThemeToggle />
          </div>

          <div
            className={`flex items-center overflow-hidden transition-all duration-300 max-[379px]:hidden ${
              searchOpen ? "w-44 sm:w-60" : "w-10"
            }`}
          >
            {searchOpen ? (
              <form onSubmit={submitSearch} className="relative w-full animate-cine-scale">
                <Search
                  size={16}
                  className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
                />
                <input
                  autoFocus
                  value={search}
                  onChange={(event) => setSearch(event.target.value)}
                  placeholder="Search movies..."
                  aria-label="Search movies"
                  className="h-10 w-full rounded-xl border border-[var(--input-border)] bg-[var(--input)] pl-9 pr-9 text-sm text-[var(--text-primary)] outline-none placeholder:text-[var(--text-muted)] focus:border-[var(--brand)]"
                />
                <button
                  type="button"
                  aria-label="Close search"
                  onClick={() => {
                    setSearchOpen(false);
                    setSearch("");
                  }}
                  className="absolute right-2 top-1/2 -translate-y-1/2 rounded-lg p-1 text-[var(--text-muted)] transition hover:text-[var(--text-primary)]"
                >
                  <X size={15} />
                </button>
              </form>
            ) : (
              <button
                type="button"
                aria-label="Search movies"
                onClick={() => setSearchOpen(true)}
                className="cine-icon-button grid h-10 w-10 place-items-center rounded-xl"
              >
                <Search size={19} />
              </button>
            )}
          </div>

          <div className="hidden sm:block">
            <LocationSelector />
          </div>

          {isAuthenticated ? (
            <div className="relative" ref={profileRef}>
              <button
                type="button"
                aria-expanded={profileOpen}
                aria-haspopup="menu"
                aria-label="Account menu"
                onClick={() => setProfileOpen((value) => !value)}
                className={`flex items-center gap-2 rounded-xl border border-[var(--border)] bg-[var(--surface-soft)] p-1 pr-2 transition hover:border-[var(--brand)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] ${
                  profileOpen ? "border-[var(--brand)]" : ""
                }`}
              >
                <span className="grid h-8 w-8 place-items-center rounded-lg bg-gradient-to-br from-cyan-400 to-blue-600 text-[#031015]">
                  <User size={16} />
                </span>
                <span className="hidden max-w-24 truncate text-sm font-medium text-[var(--text-primary)] sm:block">
                  {user?.name || "Account"}
                </span>
                <ChevronDown
                  size={14}
                  className={`text-[var(--text-muted)] transition-transform ${
                    profileOpen ? "rotate-180" : ""
                  }`}
                />
              </button>

              {profileOpen && (
                <div
                  role="menu"
                  className="cine-popover absolute right-0 top-[calc(100%+10px)] z-50 w-64 animate-cine-scale rounded-xl border p-1.5"
                >
                  <div className="border-b border-[var(--border)] px-3 py-3">
                    <p className="truncate text-sm font-semibold text-[var(--text-primary)]">
                      {user?.name}
                    </p>
                    <p className="mt-0.5 truncate text-xs text-[var(--text-muted)]">
                      {user?.email}
                    </p>
                    <span className="mt-2 inline-block rounded-md bg-[var(--brand-subtle)] px-2 py-1 text-[10px] font-semibold uppercase tracking-wider text-[var(--brand)]">
                      {user?.role || "USER"}
                    </span>
                  </div>

                  <div className="py-1">
                    <MenuItem icon={Sparkles} label="AI Movie Picks" onClick={() => navigate("/ai-recommender")} />
                    <MenuItem icon={Ticket} label="My Bookings" onClick={() => navigate("/My-Bookings")} />
                    <MenuItem icon={Heart} label="Watchlist" onClick={() => navigate("/favorite")} />
                    <MenuItem icon={Award} label="Rewards" onClick={() => navigate("/rewards")} />
                    <MenuItem icon={LifeBuoy} label="Support" onClick={() => navigate("/support")} />
                    <MenuItem
                      icon={MessageSquareText}
                      label="My Reviews"
                      onClick={() => navigate("/my-reviews")}
                    />
                    <MenuItem
                      icon={User}
                      label="My Profile"
                      onClick={() => navigate("/profile")}
                    />
                    {user?.role === "THEATRE_OWNER" && (
                      <MenuItem
                        icon={Building2}
                        label="Theatre Verification"
                        onClick={() => navigate("/theatre-verification")}
                      />
                    )}
                    {user?.role === "ADMIN" && (
                      <MenuItem icon={User} label="Admin Dashboard" onClick={() => navigate("/admin")} />
                    )}
                    {(user?.role === "STAFF" || user?.role === "ADMIN") && (
                      <MenuItem icon={ScanLine} label="Ticket Scanner" onClick={() => navigate("/staff/scanner")} />
                    )}
                  </div>

                  <div className="border-t border-[var(--border)] pt-1">
                    <button
                      type="button"
                      role="menuitem"
                      onClick={handleLogout}
                      className="flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-sm text-[var(--error)] transition hover:bg-[var(--danger-soft)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)]"
                    >
                      <LogOut size={16} />
                      Logout
                    </button>
                  </div>
                </div>
              )}
            </div>
          ) : (
            <div className="hidden items-center gap-2 sm:flex">
              <Link
                to="/login"
                className="rounded-lg border border-[var(--border)] px-4 py-2 text-sm font-medium text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)]"
              >
                Login
              </Link>
              <Link
                to="/signup"
                className="rounded-lg bg-[var(--brand)] px-4 py-2 text-sm font-semibold text-[#031015] transition hover:bg-[var(--brand-hover)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)]"
              >
                Sign Up
              </Link>
            </div>
          )}

          <div className="sm:hidden">
            <ThemeToggle />
          </div>

          <button
            type="button"
            aria-label={mobileOpen ? "Close navigation menu" : "Open navigation menu"}
            aria-expanded={mobileOpen}
            onClick={() => {
              setProfileOpen(false);
              setMobileOpen((value) => !value);
            }}
            className="cine-icon-button grid h-10 w-10 place-items-center rounded-xl xl:hidden"
          >
            {mobileOpen ? <X size={19} /> : <Menu size={19} />}
          </button>
        </div>
      </div>

      {mobileOpen && (
        <nav
          aria-label="Mobile navigation"
          className="mx-auto mt-2 max-w-[1440px] animate-cine-scale rounded-xl border border-[var(--border)] bg-[var(--elevated)] p-3 shadow-xl"
        >
          <div className="mb-3 flex justify-center sm:hidden">
            <LocationSelector />
          </div>

          <form onSubmit={submitSearch} className="mb-3 flex gap-2 sm:hidden">
            <input
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search movies..."
              aria-label="Search movies"
              className="h-10 min-w-0 flex-1 rounded-lg border border-[var(--input-border)] bg-[var(--input)] px-3 text-sm text-[var(--text-primary)] outline-none placeholder:text-[var(--text-muted)] focus:border-[var(--brand)]"
            />
            <button
              type="submit"
              className="grid h-10 w-10 shrink-0 place-items-center rounded-lg bg-[var(--brand)] text-[#031015]"
              aria-label="Submit search"
            >
              <Search size={17} />
            </button>
          </form>

          <div className="grid gap-1">
            {visibleLinks.map(({ to, label, icon: Icon }) => (
              <NavLink
                key={to}
                to={to}
                className={({ isActive }) =>
                  `flex w-full items-center gap-3 rounded-lg px-3 py-3 text-sm font-medium transition ${
                    isActive
                      ? "bg-[var(--brand-subtle)] text-[var(--brand)]"
                      : "text-[var(--text-secondary)] hover:bg-[var(--hover)] hover:text-[var(--text-primary)]"
                  }`
                }
              >
                {Icon ? <Icon size={18} strokeWidth={1.8} className="shrink-0" /> : null}
                <span>{label}</span>
              </NavLink>
            ))}
          </div>

          {!isAuthenticated ? (
            <div className="mt-3 grid grid-cols-2 gap-2 border-t border-[var(--border)] pt-3">
              <Link
                to="/login"
                className="rounded-lg border border-[var(--border)] py-2.5 text-center text-sm text-[var(--text-secondary)] transition hover:border-[var(--brand)] hover:text-[var(--text-primary)]"
              >
                Login
              </Link>
              <Link
                to="/signup"
                className="rounded-lg bg-[var(--brand)] py-2.5 text-center text-sm font-semibold text-[#031015] transition hover:bg-[var(--brand-hover)]"
              >
                Sign Up
              </Link>
            </div>
          ) : (
            <button
              type="button"
              onClick={handleLogout}
              className="mt-3 flex w-full items-center justify-center gap-2 rounded-lg border border-[var(--border)] py-2.5 text-sm text-[var(--error)] transition hover:bg-[var(--danger-soft)]"
            >
              <LogOut size={16} />
              Logout
            </button>
          )}
        </nav>
      )}
    </header>
  );
}

function MenuItem({ icon: Icon, label, onClick }) {
  return (
    <button
      type="button"
      role="menuitem"
      onClick={onClick}
      className="flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-sm text-[var(--text-secondary)] transition hover:bg-[var(--hover)] hover:text-[var(--text-primary)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--focus-ring)]"
    >
      <Icon size={16} className="text-[var(--text-muted)]" />
      {label}
    </button>
  );
}
