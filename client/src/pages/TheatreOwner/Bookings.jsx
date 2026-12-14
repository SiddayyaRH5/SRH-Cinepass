import React, { useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useQuery } from "@tanstack/react-query";

import { Button } from "../components/Button";
import { Table, TableHeader, TableRow, TableCell } from "../components/Table";

import { getOwnerBookings } from "../../lib/api";

export function Bookings({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  // Fetch bookings for the owner's theatre shows
  // The API returns bookings already scoped to the owner's theatre shows
  const { data: ownerBookings, isLoading } = useQuery(
    ["owner-bookings", user?.id],
    () => user?.id ? getOwnerBookings() : [],
    {
      staleTime: 1000 * 60 * 5,
    }
  );

  // Owner bookings are already scoped to the owner's theatre shows
  const theatreBookings = ownerBookings || [];

  const [selectedShow, setSelectedShow] = useState(null);

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
      </div>
    );
  }

  if (theatreBookings.length === 0) {
    return (
      <div className="min-h-screen p-8 text-gray-400">
        <h2 className="text-xl font-semibold mb-4">Bookings</h2>
        <p className="text-gray-500">
          No bookings found for this theatre. Bookings will appear here once
          tickets are sold.
        </p>
        <Button
          onClick={() => navigateFn("/owner")}
          className="mt-4"
        >
          Back to Dashboard
        </Button>
      </div>
    );
  }

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-6xl mx-auto">

        <div className="mb-6">
          <h1 className="text-2xl font-bold">
            Bookings
          </h1>
          <p className="text-gray-400">
            {theatreBookings.length} booking(s)
          </p>
        </div>

        {theatreBookings.length > 0 && (
          <div className="overflow-x-auto">
            <Table
              columns={[
                { header: "Booking ID", key: "id" },
                { header: "Movie", key: "movie" },
                { header: "Showtime", key: "showtime" },
                { header: "Seats", key: "seats" },
                { header: "Ticket Count", key: "count" },
                { header: "Amount", key: "amount" },
                { header: "Status", key: "status" },
                { header: "Payment", key: "payment" },
                { header: "Actions", key: "actions" },
              ]}
              rows={theatreBookings.map((b) => ({
                id: b.id,
                movie: b.show?.movie?.name || "Unknown",
                showtime: b.show?.showTime
                  ? new Date(b.show.showTime).toLocaleString()
                  : "N/A",
                seats: b.seatNumbers?.join(", ") || "N/A",
                count: b.numberOfSeats || "N/A",
                amount: b.totalAmount?.toFixed(2) || "0",
                status: b.status || "N/A",
                payment: b.paymentStatus || "N/A",
                actions: (
                  <>
                    <span
                      className="text-blue-400 hover:underline cursor-pointer"
                      onClick={() => setSelectedShow(b)}
                    >
                      Details
                    </span>
                  </>
                ),
              }))}
            />
          </div>
        )}

        {/* Show Booking Details */}

        {selectedShow && (
          <div className="mt-8 rounded-2xl border border-white/10 bg-[#0d111a] p-6">
            <h2 className="text-xl font-semibold mb-3">
              Booking Details
            </h2>

            <div className="grid grid-cols-2 gap-4 mb-4">
              <div>
                <p className="text-sm text-gray-500">Booking ID</p>
                <p className="font-medium">{selectedShow.id}</p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Movie</p>
                <p className="font-medium">
                  {selectedShow.show?.movie?.name || "Unknown"}
                </p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Showtime</p>
                <p className="font-medium">
                  {selectedShow.show?.showTime
                    ? new Date(selectedShow.show.showTime).toLocaleString()
                    : "N/A"}
                </p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Seats</p>
                <p className="font-medium">
                  {selectedShow.seatNumbers?.join(", ") || "N/A"}
                </p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Ticket Count</p>
                <p className="font-medium">
                  {selectedShow.numberOfSeats || "N/A"}
                </p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Amount</p>
                <p className="font-medium">₹{selectedShow.totalAmount?.toFixed(2) || "0"}</p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Status</p>
                <p className={selectedShow.status === "CONFIRMED" ? "text-green-400" : selectedShow.status === "CANCELLED" ? "text-red-400" : "text-blue-400"}>
                  {selectedShow.status || "N/A"}
                </p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Payment Status</p>
                <p className="font-medium">
                  {selectedShow.paymentStatus || "N/A"}
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={() => setSelectedShow(null)}
              className="mt-4 w-full text-sm text-blue-400 underline"
            >
              Close
            </button>
          </div>
        )}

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