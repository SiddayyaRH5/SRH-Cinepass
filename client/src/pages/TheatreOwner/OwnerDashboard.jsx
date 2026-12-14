import React from "react";
import { useAuth } from "../../context/AuthContext";

import { BarChart3, Building2, CalendarDays, Clapperboard, IndianRupee, LayoutDashboard, Ticket, TrendingUp, Users } from "lucide-react";

import { MyTheatre } from "../TheatreOwner/MyTheatre";
import { ManageShows } from "../TheatreOwner/ManageShows";
import { Bookings } from "../TheatreOwner/Bookings";
import { Analytics } from "../TheatreOwner/Analytics";
import { BusinessPerformance } from "../TheatreOwner/BusinessPerformance";
import { ShowSchedule } from "../TheatreOwner/ShowSchedule";
import { ActionCard } from "../components/ActionCard";

export default function OwnerDashboard() {

  const { user } = useAuth();

  return (
    <div className="min-h-screen bg-[#080b12] text-white">

      {/* HEADER */}

      <div className="border-b border-white/10 bg-[#0d111a]">

        <div className="mx-auto max-w-7xl px-6 py-7">

          <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">

            <div>

              <div className="mb-2 flex items-center gap-2 text-sm text-blue-400">
                <LayoutDashboard size={17} />
                Theatre Owner Dashboard
              </div>

              <h1 className="text-3xl font-bold tracking-tight">
                Welcome, {user?.name || "Theatre Owner"}
              </h1>

              <p className="mt-2 text-sm text-gray-400">
                Manage your theatre, shows, bookings and business performance.
              </p>

            </div>

            <div className="flex items-center gap-3 rounded-2xl border border-white/10 bg-white/[0.03] px-4 py-3">

              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-500/10">
                <Building2 size={20} className="text-blue-400" />
              </div>

              <div>

                <p className="text-xs text-gray-500">Account</p>

                <p className="text-sm font-semibold">Theatre Owner</p>

              </div>

            </div>

          </div>

        </div>

      </div>


      {/* CONTENT */}

      <main className="mx-auto max-w-7xl px-6 py-8">

        {/* STAT CARDS */}

        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">

          {/* Quick stat cards - kept simple for now */}

          <div
            className="rounded-2xl border border-white/10 bg-[#0d111a] p-5 transition-all duration-300 hover:-translate-y-1 hover:border-blue-500/30 hover:bg-[#111722]"
          >
            <div className="flex items-start justify-between">
              <div>
                <p className="text-sm text-gray-400">Total Shows</p>
                <h2 className="mt-3 text-3xl font-bold">0</h2>
              </div>
              <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-500/10">
                <Clapperboard size={21} className="text-blue-400" />
              </div>
            </div>
            <p className="mt-4 text-xs text-gray-500">Shows scheduled</p>
          </div>

          <div
            className="rounded-2xl border border-white/10 bg-[#0d111a] p-5 transition-all duration-300 hover:-translate-y-1 hover:border-blue-500/30 hover:bg-[#111722]"
          >
            <div className="flex items-start justify-between">
              <div>
                <p className="text-sm text-gray-400">Total Bookings</p>
                <h2 className="mt-3 text-3xl font-bold">0</h2>
              </div>
              <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-500/10">
                <Ticket size={21} className="text-blue-400" />
              </div>
            </div>
            <p className="mt-4 text-xs text-gray-500">Bookings received</p>
          </div>

          <div
            className="rounded-2xl border border-white/10 bg-[#0d111a] p-5 transition-all duration-300 hover:-translate-y-1 hover:border-blue-500/30 hover:bg-[#111722]"
          >
            <div className="flex items-start justify-between">
              <div>
                <p className="text-sm text-gray-400">Tickets Sold</p>
                <h2 className="mt-3 text-3xl font-bold">0</h2>
              </div>
              <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-500/10">
                <Users size={21} className="text-blue-400" />
              </div>
            </div>
            <p className="mt-4 text-xs text-gray-500">Tickets sold</p>
          </div>

          <div
            className="rounded-2xl border border-white/10 bg-[#0d111a] p-5 transition-all duration-300 hover:-translate-y-1 hover:border-blue-500/30 hover:bg-[#111722]"
          >
            <div className="flex items-start justify-between">
              <div>
                <p className="text-sm text-gray-400">Revenue</p>
                <h2 className="mt-3 text-3xl font-bold">₹0</h2>
              </div>
              <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-500/10">
                <IndianRupee size={21} className="text-blue-400" />
              </div>
            </div>
            <p className="mt-4 text-xs text-gray-500">Total revenue</p>
          </div>

        </div>

      </main>

    </div>
  );
}