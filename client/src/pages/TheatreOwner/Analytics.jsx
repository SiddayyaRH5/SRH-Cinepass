import React, { useEffect, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAlert } from "../components/Alert";

import { Button } from "../components/Button";
import { Card, CardHeader, CardTitle, CardContent } from "../components/Card";
import { useThatChart } from "../components/Chart";

export function Analytics({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  // Fetch bookings for analytics
  const { data: bookings, isLoading } = useQuery(
    ["analytics-bookings", user?.id],
    () => user?.id ? { bookings: [] } : {},
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  // Also fetch shows for occupancy calculation
  const { data: shows, isLoading: loadingShows } = useQuery(
    ["analytics-shows", user?.id],
    () => user?.id ? { shows: [] } : {},
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  // Compute analytics on mount
  useEffect(() => {
    // Analytics will be computed from backend data
    // For now, we'll set empty state
  }, [bookings, shows]);

  if (isLoading || loadingShows) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
      </div>
    );
  }

  // Calculate metrics
  const totalBookings = bookings?.length || 0;
  const totalTicketsSold = bookings?.reduce((sum, b) => sum + (b.numberOfSeats || 0), 0) || 0;
  const totalRevenue = bookings?.reduce((sum, b) => sum + (b.totalAmount || 0), 0) || 0;
  const occupancyRate = totalBookings > 0 ? ((totalTicketsSold / (bookings?.length * 100)) || 0) * 100 : 0;

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-6xl mx-auto">

        <Card>
          <CardHeader>
            <CardTitle>Analytics Dashboard</CardTitle>
          </CardHeader>
          <CardContent>

            {/* Key Metrics Row */}

            <div className="grid grid-cols-2 gap-4 mb-6">
              {/* Total Bookings */}
              <div className="bg-[#111722] rounded-2xl border border-white/10 p-4">
                <p className="text-xs text-gray-400">Total Bookings</p>
                <p className="text-2xl font-bold">{totalBookings}</p>
              </div>

              {/* Tickets Sold */}
              <div className="bg-[#111722] rounded-2xl border border-white/10 p-4">
                <p className="text-xs text-gray-400">Tickets Sold</p>
                <p className="text-2xl font-bold">{totalTicketsSold}</p>
              </div>

              {/* Revenue */}
              <div className="bg-[#111722] rounded-2xl border border-white/10 p-4">
                <p className="text-xs text-gray-400">Revenue</p>
                <p className="text-2xl font-bold">₹{totalRevenue?.toFixed(2) || "0"}</p>
              </div>

              {/* Occupancy Rate */}
              <div className="bg-[#111722] rounded-2xl border border-white/10 p-4">
                <p className="text-xs text-gray-400">Occupancy Rate</p>
                <p className="text-2xl font-bold">{occupancyRate.toFixed(1)}%</p>
              </div>
            </div>

            {/* Charts Section */}

            <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">

              {/* Bookings Trend Chart */}
              <Card>
                <CardHeader>
                  <CardTitle>Bookings Trend</CardTitle>
                </CardHeader>
                <CardContent>
                  <p className="text-gray-400 text-sm">
                    No chart data available. Analytics will show booking trends
                    over time once bookings are recorded.
                  </p>
                </CardContent>
              </Card>

              {/* Revenue Trend Chart */}
              <Card>
                <CardHeader>
                  <CardTitle>Revenue Trend</CardTitle>
                </CardHeader>
                <CardContent>
                  <p className="text-gray-400 text-sm">
                    No chart data available. Analytics will show revenue trends
                    over time.
                  </p>
                </CardContent>
              </Card>

              {/* Occupancy Chart */}
              <Card>
                <CardHeader>
                  <CardTitle>Occupancy</CardTitle>
                </CardHeader>
                <CardContent>
                  <p className="text-gray-400 text-sm">
                    No chart data available. Analytics will show occupancy
                    percentages over time.
                  </p>
                </CardContent>
              </Card>

            </div>

            {/* Date Range Filter */}

            <div className="mt-6 pt-6 border-t border-white/10">
              <p className="text-sm text-gray-500">Date Range:</p>
              <span className="text-blue-400 ml-2">All time</span>
            </div>

          </CardContent>
        </Card>

        <Button
          onClick={() => navigateFn("/owner")}
          className="mt-6 w-full"
        >
          Back to Dashboard
        </Button>
      </div>
    </div>
  );
}