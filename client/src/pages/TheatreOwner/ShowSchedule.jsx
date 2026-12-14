import React, { useEffect, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAlert } from "../components/Alert";

import { Button } from "../components/Button";
import { Card, CardHeader, CardTitle, CardContent } from "../components/Card";

export function ShowSchedule({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  // Fetch shows for schedule
  const { data: shows, isLoading } = useQuery(
    ["schedule-shows", user?.id],
    () => user?.id ? { shows: [] } : {},
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  useEffect(() => {
    // Schedule will be populated from backend data
  }, [shows]);

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
      </div>
    );
  }

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-6xl mx-auto">

        <Card>
          <CardHeader>
            <CardTitle>Show Schedule</CardTitle>
          </CardHeader>
          <CardContent>

            {isLoading || !shows || shows.length === 0
              ? <p className="text-gray-500 text-sm">
                  No shows scheduled yet. Create your first show to see it here.
                </p>
              : (
                <div className="overflow-x-auto">
                  <table className="w-full text-sm text-white">
                    <thead>
                      <tr className="border-b border-white/10">
                        <th className="text-left text-xs font-medium text-gray-400">Movie</th>
                        <th className="text-left text-xs font-medium text-gray-400">Theatre</th>
                        <th className="text-left text-xs font-medium text-gray-400">Showtime</th>
                        <th className="text-left text-xs font-medium text-gray-400">Price</th>
                        <th className="text-left text-xs font-medium text-gray-400">Status</th>
                        <th className="text-left text-xs font-medium text-gray-400">Actions</th>
                      </tr>
                    </thead>
                    <tbody>
                      {shows.map((show) => (
                        <tr key={show.id} className="border-b border-white/10 hover:bg-[#111722]">
                          <td className="align-middle">
                            <span className="font-medium">{show.movie?.name || "Unknown"}</span>
                          </td>
                          <td className="align-middle">
                            <span className="text-blue-400">{show.theatre?.name || "Unknown"}</span>
                          </td>
                          <td className="align-middle">
                            <span className="text-blue-300">
                              {show.showTime ? new Date(show.showTime).toLocaleString() : "N/A"}
                            </span>
                          </td>
                          <td className="align-middle">
                            <span className="text-green-400">₹{show.ticketPrice?.toFixed(2) || "0"}</span>
                          </td>
                          <td className="align-middle">
                            <span className={`text-${show.status === "CONFIRMED" ? "green" : show.status === "CANCELLED" ? "red" : "blue-400"}`}>
                              {show.status || "Scheduled"}
                            </span>
                          </td>
                          <td className="align-middle">
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() => window.alert("Show management actions")}
                            >
                              Manage
                            </Button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}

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