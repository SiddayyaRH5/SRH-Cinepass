import React, { useMemo, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  BarChart3, Building2, CalendarDays, Clapperboard, IndianRupee,
  LayoutDashboard, Ticket, TrendingUp, Users, RefreshCw
} from "lucide-react";
import { ActionCard } from "../../components/ActionCard";
import {
  getMyTheatres, getOwnerBookings, getShowsByTheatre, getMovies,
  createShow, updateShow, deleteShow, updateTheatre
} from "../../lib/api";

const sections = [
  { key: "My Theatre", description: "View and update your approved theatre.", icon: Building2 },
  { key: "Manage Shows", description: "Create, update and cancel movie shows.", icon: Clapperboard },
  { key: "Bookings", description: "View bookings and ticket sales.", icon: Ticket },
  { key: "Analytics", description: "Track bookings, tickets and revenue.", icon: BarChart3 },
  { key: "Business Performance", description: "Review popular movies and business totals.", icon: TrendingUp },
  { key: "Show Schedule", description: "See upcoming shows across your theatres.", icon: CalendarDays },
];

const money = (value) => new Intl.NumberFormat("en-IN", {
  style: "currency", currency: "INR", maximumFractionDigits: 0
}).format(Number(value || 0));

const listFrom = (value) => Array.isArray(value)
  ? value
  : Array.isArray(value?.content) ? value.content
  : Array.isArray(value?.data) ? value.data
  : [];

function StatCard({ label, value, caption, icon: Icon }) {
  return (
    <div className="rounded-2xl border border-white/10 bg-[#0d111a] p-5">
      <div className="flex items-start justify-between">
        <div>
          <p className="text-sm text-gray-400">{label}</p>
          <p className="mt-3 text-3xl font-bold text-white">{value}</p>
        </div>
        <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-500/10">
          <Icon size={21} className="text-blue-400" />
        </div>
      </div>
      <p className="mt-4 text-xs text-gray-500">{caption}</p>
    </div>
  );
}

function Panel({ title, children }) {
  return (
    <section className="rounded-2xl border border-white/10 bg-[#0d111a] p-5 md:p-6">
      <h2 className="mb-5 text-xl font-semibold text-white">{title}</h2>
      {children}
    </section>
  );
}

export default function OwnerDashboard() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [activeSection, setActiveSection] = useState("Overview");
  const [selectedTheatre, setSelectedTheatre] = useState("");
  const [editingTheatre, setEditingTheatre] = useState(null);
  const [editingShow, setEditingShow] = useState(null);
  const [showForm, setShowForm] = useState({
    theatreId: "", movieId: "", showDate: "", showTime: "", ticketPrice: ""
  });
  const [notice, setNotice] = useState("");
  const [saving, setSaving] = useState(false);

  const theatresQuery = useQuery({
    queryKey: ["owner-dashboard-theatres", user?.id],
    queryFn: getMyTheatres,
    enabled: Boolean(user?.id),
    retry: 1
  });
  const theatres = listFrom(theatresQuery.data);

  const bookingsQuery = useQuery({
    queryKey: ["owner-dashboard-bookings", user?.id],
    queryFn: getOwnerBookings,
    enabled: Boolean(user?.id),
    retry: 1
  });
  const bookings = listFrom(bookingsQuery.data);

  const theatreIds = theatres.map((theatre) => theatre.id).filter(Boolean);
  const showsQuery = useQuery({
    queryKey: ["owner-dashboard-shows", user?.id, theatreIds],
    queryFn: async () => {
      const groups = await Promise.all(theatreIds.map((id) => getShowsByTheatre(id)));
      return groups.flatMap(listFrom);
    },
    enabled: theatresQuery.isSuccess,
    retry: 1
  });
  const shows = listFrom(showsQuery.data);

  const moviesQuery = useQuery({
    queryKey: ["owner-dashboard-movies"],
    queryFn: getMovies,
    enabled: activeSection === "Manage Shows",
    retry: 1
  });
  const movies = listFrom(moviesQuery.data);

  const confirmedBookings = useMemo(
    () => bookings.filter((booking) => String(booking.status || "").toUpperCase() === "CONFIRMED"),
    [bookings]
  );
  const ticketsSold = confirmedBookings.reduce(
    (total, booking) => total + Number(booking.numberOfSeats || booking.seatNumbers?.length || 0), 0
  );
  const revenue = confirmedBookings.reduce(
    (total, booking) => total + Number(booking.totalAmount || 0), 0
  );

  const refreshDashboard = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ["owner-dashboard-theatres", user?.id] }),
      queryClient.invalidateQueries({ queryKey: ["owner-dashboard-bookings", user?.id] }),
      queryClient.invalidateQueries({ queryKey: ["owner-dashboard-shows", user?.id] })
    ]);
  };

  const saveTheatre = async (event) => {
    event.preventDefault();
    if (!editingTheatre?.id || !editingTheatre.name?.trim()) {
      setNotice("Enter a theatre name before saving.");
      return;
    }
    setSaving(true);
    setNotice("");
    try {
      await updateTheatre(editingTheatre.id, {
        name: editingTheatre.name.trim(),
        totalSeats: Number(editingTheatre.totalSeats || 0),
        location: editingTheatre.location?.id ? { id: editingTheatre.location.id } : editingTheatre.location
      });
      setEditingTheatre(null);
      setNotice("Theatre details updated successfully.");
      await refreshDashboard();
    } catch (error) {
      setNotice(error.message || "Unable to update theatre details.");
    } finally {
      setSaving(false);
    }
  };

  const saveShow = async (event) => {
    event.preventDefault();
    const payload = {
      movie: { id: Number(showForm.movieId) },
      theatre: { id: Number(showForm.theatreId) },
      showDate: showForm.showDate,
      showTime: showForm.showTime,
      ticketPrice: Number(showForm.ticketPrice)
    };
    if (!payload.movie.id || !payload.theatre.id || !payload.showDate || !payload.showTime ||
        !Number.isFinite(payload.ticketPrice) || payload.ticketPrice <= 0) {
      setNotice("Select a theatre and movie, then enter a date, time and valid ticket price.");
      return;
    }
    setSaving(true);
    setNotice("");
    try {
      if (editingShow?.id) {
        await updateShow(editingShow.id, payload);
        setNotice("Show updated successfully.");
      } else {
        await createShow(payload);
        setNotice("Show created successfully.");
      }
      setEditingShow(null);
      setShowForm({ theatreId: "", movieId: "", showDate: "", showTime: "", ticketPrice: "" });
      await refreshDashboard();
    } catch (error) {
      setNotice(error.message || "Unable to save this show.");
    } finally {
      setSaving(false);
    }
  };

  const startEditShow = (show) => {
    setEditingShow(show);
    setShowForm({
      theatreId: String(show.theatre?.id || ""),
      movieId: String(show.movie?.id || ""),
      showDate: show.showDate || "",
      showTime: show.showTime || "",
      ticketPrice: String(show.ticketPrice || "")
    });
    setActiveSection("Manage Shows");
  };

  const cancelShow = async (showId) => {
    if (!window.confirm("Cancel this show?")) return;
    setSaving(true);
    setNotice("");
    try {
      await deleteShow(showId);
      setNotice("Show cancelled successfully.");
      await refreshDashboard();
    } catch (error) {
      setNotice(error.message || "Unable to cancel this show.");
    } finally {
      setSaving(false);
    }
  };

  const errorMessage = (query) => query.error?.message || "Unable to load this information.";
  const loading = theatresQuery.isLoading || bookingsQuery.isLoading || showsQuery.isLoading;

  return (
    <div className="min-h-screen bg-[#080b12] text-white">
      <header className="border-b border-white/10 bg-[#0d111a]">
        <div className="mx-auto flex max-w-7xl flex-col gap-4 px-5 py-7 md:flex-row md:items-center md:justify-between md:px-6">
          <div>
            <div className="mb-2 flex items-center gap-2 text-sm text-blue-400">
              <LayoutDashboard size={17} /> Theatre Owner Dashboard
            </div>
            <h1 className="text-3xl font-bold tracking-tight">Welcome, {user?.name || "Theatre Owner"}</h1>
            <p className="mt-2 text-sm text-gray-400">Manage your theatre, shows, bookings and business performance.</p>
          </div>
          <div className="flex items-center gap-3 rounded-2xl border border-white/10 bg-white/[0.03] px-4 py-3">
            <Building2 size={22} className="text-blue-400" />
            <div><p className="text-xs text-gray-500">Account</p><p className="text-sm font-semibold">Theatre Owner</p></div>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl space-y-8 px-5 py-8 md:px-6">
        {notice && (
          <div role="status" className="rounded-xl border border-blue-400/20 bg-blue-500/10 px-4 py-3 text-sm text-blue-100">
            {notice}
            <button type="button" className="ml-3 underline" onClick={() => setNotice("")}>Dismiss</button>
          </div>
        )}

        {(theatresQuery.isError || bookingsQuery.isError || showsQuery.isError) && (
          <div role="alert" className="rounded-xl border border-rose-400/30 bg-rose-500/10 p-4 text-sm text-rose-200">
            {theatresQuery.isError ? errorMessage(theatresQuery)
              : bookingsQuery.isError ? errorMessage(bookingsQuery)
              : errorMessage(showsQuery)}
            <button type="button" className="ml-3 underline" onClick={refreshDashboard}>Retry</button>
          </div>
        )}

        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          <StatCard label="Total Shows" value={loading ? "…" : shows.length} caption="Shows across your theatres" icon={Clapperboard} />
          <StatCard label="Total Bookings" value={loading ? "…" : bookings.length} caption="Bookings received" icon={Ticket} />
          <StatCard label="Tickets Sold" value={loading ? "…" : ticketsSold} caption="Confirmed tickets" icon={Users} />
          <StatCard label="Revenue" value={loading ? "…" : money(revenue)} caption="Confirmed booking revenue" icon={IndianRupee} />
        </div>

        <section>
          <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
            <div><h2 className="text-xl font-semibold">Quick Actions</h2><p className="mt-1 text-sm text-gray-400">Manage your theatre operations.</p></div>
            <button type="button" onClick={refreshDashboard} className="inline-flex items-center gap-2 rounded-lg border border-white/10 px-3 py-2 text-sm text-gray-300 hover:border-blue-400/50">
              <RefreshCw size={15} /> Refresh data
            </button>
          </div>
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            {sections.map(({ key, ...item }) => (
              <ActionCard key={key} title={key} {...item} onClick={() => { setNotice(""); setActiveSection(key); }} />
            ))}
          </div>
        </section>

        {activeSection !== "Overview" && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-2xl font-bold">{activeSection}</h2>
              <button type="button" onClick={() => setActiveSection("Overview")} className="text-sm text-blue-400 hover:underline">Back to overview</button>
            </div>

            {activeSection === "My Theatre" && (
              <Panel title="Your theatres">
                {theatres.length === 0 ? <p className="text-sm text-gray-400">No theatre is currently assigned to this account. Complete theatre verification or contact an administrator.</p> : (
                  <div className="grid gap-4 md:grid-cols-2">
                    {theatres.map((theatre) => (
                      <div key={theatre.id} className="rounded-xl border border-white/10 p-4">
                        {editingTheatre?.id === theatre.id ? (
                          <form onSubmit={saveTheatre} className="space-y-3">
                            <label className="block text-sm text-gray-300">Theatre name<input className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={editingTheatre.name || ""} onChange={(e) => setEditingTheatre({ ...editingTheatre, name: e.target.value })} required /></label>
                            <label className="block text-sm text-gray-300">Total seats<input type="number" min="1" className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={editingTheatre.totalSeats || ""} onChange={(e) => setEditingTheatre({ ...editingTheatre, totalSeats: e.target.value })} required /></label>
                            <div className="flex gap-2"><button disabled={saving} className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold disabled:opacity-50">{saving ? "Saving…" : "Save changes"}</button><button type="button" onClick={() => setEditingTheatre(null)} className="rounded-lg border border-white/10 px-4 py-2 text-sm">Cancel</button></div>
                          </form>
                        ) : (
                          <>
                            <h3 className="font-semibold">{theatre.name || "Unnamed theatre"}</h3>
                            <p className="mt-2 text-sm text-gray-400">{theatre.location?.city || theatre.location?.name || "Location not set"}</p>
                            <p className="mt-1 text-sm text-gray-400">{theatre.totalSeats || 0} seats · {theatre.isApproved ? "Approved" : "Pending approval"}</p>
                            <button type="button" onClick={() => setEditingTheatre({ ...theatre })} className="mt-4 text-sm text-blue-400 hover:underline">Edit theatre</button>
                          </>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </Panel>
            )}

            {activeSection === "Manage Shows" && (
              <div className="space-y-5">
                <Panel title={editingShow ? "Update show" : "Create a show"}>
                  {theatres.length === 0 ? <p className="text-sm text-gray-400">An approved theatre must be assigned before you can schedule shows.</p> : moviesQuery.isLoading ? <p className="text-sm text-gray-400">Loading movie catalogue…</p> : (
                    <form onSubmit={saveShow} className="grid gap-4 md:grid-cols-2">
                      <label className="text-sm text-gray-300">Theatre<select required className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={showForm.theatreId} onChange={(e) => setShowForm({ ...showForm, theatreId: e.target.value })}><option value="">Select theatre</option>{theatres.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
                      <label className="text-sm text-gray-300">Movie<select required className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={showForm.movieId} onChange={(e) => setShowForm({ ...showForm, movieId: e.target.value })}><option value="">Select movie</option>{movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.name || movie.title}</option>)}</select></label>
                      <label className="text-sm text-gray-300">Show date<input required type="date" className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={showForm.showDate} onChange={(e) => setShowForm({ ...showForm, showDate: e.target.value })} /></label>
                      <label className="text-sm text-gray-300">Show time<input required type="time" className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={showForm.showTime} onChange={(e) => setShowForm({ ...showForm, showTime: e.target.value })} /></label>
                      <label className="text-sm text-gray-300">Ticket price (₹)<input required min="1" step="0.01" type="number" className="mt-1 w-full rounded-lg border border-white/10 bg-[#080b12] p-3" value={showForm.ticketPrice} onChange={(e) => setShowForm({ ...showForm, ticketPrice: e.target.value })} /></label>
                      <div className="flex items-end gap-2"><button disabled={saving || moviesQuery.isError} className="rounded-lg bg-blue-600 px-5 py-3 text-sm font-semibold disabled:opacity-50">{saving ? "Saving…" : editingShow ? "Update show" : "Create show"}</button>{editingShow && <button type="button" onClick={() => { setEditingShow(null); setShowForm({ theatreId: "", movieId: "", showDate: "", showTime: "", ticketPrice: "" }); }} className="rounded-lg border border-white/10 px-4 py-3 text-sm">Cancel edit</button>}</div>
                    </form>
                  )}
                </Panel>
                <Panel title="Scheduled shows">
                  {showsQuery.isLoading ? <p className="text-sm text-gray-400">Loading shows…</p> : shows.length === 0 ? <p className="text-sm text-gray-400">No shows scheduled yet.</p> : (
                    <div className="overflow-x-auto"><table className="w-full min-w-[650px] text-left text-sm"><thead className="text-gray-400"><tr><th className="p-3">Movie</th><th className="p-3">Theatre</th><th className="p-3">Date</th><th className="p-3">Time</th><th className="p-3">Price</th><th className="p-3">Actions</th></tr></thead><tbody>{shows.filter((s) => !selectedTheatre || String(s.theatre?.id) === String(selectedTheatre)).map((show) => <tr key={show.id} className="border-t border-white/10"><td className="p-3">{show.movie?.name || show.movie?.title || "Movie"}</td><td className="p-3">{show.theatre?.name || "Theatre"}</td><td className="p-3">{show.showDate || "—"}</td><td className="p-3">{show.showTime || "—"}</td><td className="p-3">{money(show.ticketPrice)}</td><td className="p-3"><div className="flex gap-3"><button type="button" onClick={() => startEditShow(show)} className="text-blue-400 hover:underline">Edit</button><button type="button" disabled={saving} onClick={() => cancelShow(show.id)} className="text-rose-400 hover:underline disabled:opacity-50">Cancel</button></div></td></tr>)}</tbody></table></div>
                  )}
                </Panel>
              </div>
            )}

            {activeSection === "Bookings" && (
              <Panel title="Bookings received">
                {bookingsQuery.isLoading ? <p className="text-sm text-gray-400">Loading bookings…</p> : bookings.length === 0 ? <p className="text-sm text-gray-400">No bookings have been received for your theatres yet.</p> : (
                  <div className="overflow-x-auto"><table className="w-full min-w-[750px] text-left text-sm"><thead className="text-gray-400"><tr><th className="p-3">Booking</th><th className="p-3">Movie</th><th className="p-3">Showtime</th><th className="p-3">Seats</th><th className="p-3">Amount</th><th className="p-3">Booking status</th><th className="p-3">Payment</th></tr></thead><tbody>{bookings.map((booking) => <tr key={booking.id} className="border-t border-white/10"><td className="p-3">#{booking.id}</td><td className="p-3">{booking.show?.movie?.name || booking.show?.movie?.title || "Movie"}</td><td className="p-3">{booking.show?.showDate || "—"} {booking.show?.showTime || ""}</td><td className="p-3">{booking.seatNumbers?.join(", ") || "—"}</td><td className="p-3">{money(booking.totalAmount)}</td><td className="p-3">{booking.status || "—"}</td><td className="p-3">{booking.paymentStatus || "—"}</td></tr>)}</tbody></table></div>
                )}
              </Panel>
            )}

            {activeSection === "Analytics" && (
              <Panel title="Analytics overview">
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                  <StatCard label="Bookings" value={bookings.length} caption="All owner bookings" icon={Ticket} />
                  <StatCard label="Confirmed tickets" value={ticketsSold} caption="Tickets in confirmed bookings" icon={Users} />
                  <StatCard label="Revenue" value={money(revenue)} caption="Confirmed booking value" icon={IndianRupee} />
                  <StatCard label="Shows" value={shows.length} caption="Across assigned theatres" icon={Clapperboard} />
                </div>
                <p className="mt-5 text-sm text-gray-400">Figures are calculated from the authenticated owner's theatre bookings and assigned theatre shows.</p>
              </Panel>
            )}

            {activeSection === "Business Performance" && (
              <Panel title="Business performance">
                <div className="mb-5 grid gap-4 sm:grid-cols-3">
                  <StatCard label="Gross confirmed revenue" value={money(revenue)} caption="Confirmed bookings" icon={IndianRupee} />
                  <StatCard label="Tickets sold" value={ticketsSold} caption="Confirmed tickets" icon={Users} />
                  <StatCard label="Scheduled shows" value={shows.length} caption="All assigned theatres" icon={CalendarDays} />
                </div>
                <h3 className="mb-3 font-semibold">Movies with most scheduled shows</h3>
                {Object.entries(shows.reduce((acc, show) => { const name = show.movie?.name || show.movie?.title || "Unknown movie"; acc[name] = (acc[name] || 0) + 1; return acc; }, {})).sort((a, b) => b[1] - a[1]).slice(0, 5).length === 0
                  ? <p className="text-sm text-gray-400">No show data available yet.</p>
                  : <ol className="space-y-2">{Object.entries(shows.reduce((acc, show) => { const name = show.movie?.name || show.movie?.title || "Unknown movie"; acc[name] = (acc[name] || 0) + 1; return acc; }, {})).sort((a, b) => b[1] - a[1]).slice(0, 5).map(([name, count]) => <li key={name} className="flex justify-between rounded-lg border border-white/10 px-4 py-3 text-sm"><span>{name}</span><span className="text-blue-300">{count} show(s)</span></li>)}</ol>}
              </Panel>
            )}

            {activeSection === "Show Schedule" && (
              <Panel title="Upcoming show schedule">
                {shows.length === 0 ? <p className="text-sm text-gray-400">No shows are scheduled yet.</p> : <div className="space-y-3">{[...shows].sort((a, b) => String(a.showDate || "").localeCompare(String(b.showDate || "")) || String(a.showTime || "").localeCompare(String(b.showTime || ""))).map((show) => <div key={show.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 p-4"><div><p className="font-semibold">{show.movie?.name || show.movie?.title || "Movie"}</p><p className="mt-1 text-sm text-gray-400">{show.theatre?.name || "Theatre"} · {show.showDate || "Date TBA"} · {show.showTime || "Time TBA"}</p></div><span className="rounded-full bg-blue-500/10 px-3 py-1 text-sm text-blue-300">{show.status || "SCHEDULED"}</span></div>)}</div>}
              </Panel>
            )}
          </div>
        )}
      </main>
    </div>
  );
}
