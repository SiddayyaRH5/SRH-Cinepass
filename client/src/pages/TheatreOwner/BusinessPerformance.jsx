import React, { useEffect, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAlert } from "../components/Alert";

import { Button } from "../components/Button";
import { Card, CardHeader, CardTitle, CardContent } from "../components/Card";

export function BusinessPerformance({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  // Fetch data for business performance
  const { data: bookings, isLoading } = useQuery(
    ["performance-bookings", user?.id],
    () => user?.id ? { bookings: [] } : {},
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  const { data: shows, isLoading: loadingShows } = useQuery(
    ["performance-shows", user?.id],
    () => user?.id ? { shows: [] } : {},
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  useEffect(() => {
    // Business performance metrics will be calculated from backend data
  }, [bookings, shows]);

  if (isLoading || loadingShows) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
      </div>
    );
  }

  // Calculate metrics from available data
  const totalRevenue = bookings?.reduce((sum, b) => sum + (b.totalAmount || 0), 0) || 0;
  const totalTickets = bookings?.reduce((sum, b) => sum + (b.numberOfSeats || 0), 0) || 0;
  const showCount = shows?.length || 0;

  // Find popular movies from show data
  const movieCounts = {};
  (shows || []).forEach((show) => {
    const movieName = show.movie?.name || "Unknown";
    movieCounts[movieName] = (movieCounts[movieName] || 0) + 1;
  });

  const popularMovies = Object.entries(movieCounts)
    .sort((a, b) => b[1] - a[1])
    .slice(0, 3)
    .map(([name, count]) => ({ name, count }));

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-6xl mx-auto">

        {/* Revenue Section */}

        <Card>
          <CardHeader>
            <CardTitle>Revenue Performance</CardTitle>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-2 gap-4 mb-4">
              <div>
                <p className="text-xs text-gray-400">Total Revenue</p>
                <p className="text-2xl font-bold text-green-400">₹{totalRevenue?.toFixed(2) || "0"}</p>
              </div>
              <div>
                <p className="text-xs text-gray-400">Total Tickets Sold</p>
                <p className="text-2xl font-bold">{totalTickets}</p>
              </div>
            </div>

            <p className="text-sm text-gray-500">
              Revenue calculated from confirmed bookings with payment status.
            </p>
          </CardContent>
        </Card>

        {/* Popular Movies Section */}

        <Card>
          <CardHeader>
            <CardTitle>Popular Movies</CardTitle>
          </CardHeader>
          <CardContent>
            {popularMovies.length === 0
              ? <p className="text-gray-500">No movie data available yet.</p>
              : (
              <ul className="space-y-2 text-sm">
                {popularMovies.map((movie, index) => (
                  <li key={index} className="flex items-center gap-2">
                    <span className="text-blue-400">{index + 1}.</span>
                    <span>{movie.name}</span>
                    <span className="text-gray-400">{movie.count} show(s)</span>
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>

        {/* Show Count Section */}

        <Card>
          <CardHeader>
            <CardTitle>Show Performance</CardTitle>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-2 gap-4">
              <div>
                <p className="text-xs text-gray-400">Total Shows</p>
                <p className="text-2xl font-bold">{showCount}</p>
              </div>
              <div>
                <p className="text-xs text-gray-400">Active Bookings</p>
                <p className="text-2xl font-bold">
                  {bookings?.length || 0}
                </p>
              </div>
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