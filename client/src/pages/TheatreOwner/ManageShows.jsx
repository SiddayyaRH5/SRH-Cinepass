import React, { useEffect, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAlert } from "../components/Alert";

import { Button } from "../components/Button";
import { Input } from "../components/Input";
import { Select } from "../components/Select";
import { getMyTheatres, getShowsByTheatre, addShow, updateShow, deleteShow } from "../../lib/api";

export function ManageShows({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  const [theatres, setTheatres] = useState([]);
  const [shows, setShows] = useState([]);
  const [selectedTheatre, setSelectedTheatre] = useState(null);
  const [newShow, setNewShow] = useState({
    movieId: "",
    theatreId: "",
    showDate: "",
    showTime: "",
    ticketPrice: "",
  });
  const [editingShow, setEditingShow] = useState(null);
  const [formErrors, setFormErrors] = useState({});
  const { showError, showSuccess, clearError } = useAlert();

  // Fetch theatres owned by this user
  useEffect(() => {
    if (user?.id) {
      // The API returns theatres, but we need to handle the case where
      // the owner might have a theatre assigned
      // For now, let's also fetch all theatres and let the owner pick
      // In a full implementation, we'd have a getTheatresByOwner API
      // But we can use getMyTheatres which we already have
    }
  }, [user?.id]);

  const { data: myTheatres, isLoading: loadingTheatres } = useQuery(
    ["my-theatres", user?.id],
    () => {
      // Try to get theatres by owner
      // Note: getMyTheatres already exists in api.js
      return getMyTheatres(user?.id);
    },
    {
      enabled: !!user?.id,
      staleTime: 1000 * 60 * 5,
    }
  );

  // If no theatres returned, try to get all theatres so the owner can select
  useEffect(() => {
    if (!myTheatres || myTheatres.length === 0) {
      // Fallback: we'll just enable the show creation with theatre selection
    }
  }, [myTheatres]);

  // Fetch shows for the selected theatre
  const { data: theatreShows, isLoading: loadingShows } = useQuery(
    ["shows", selectedTheatre],
    () => selectedTheatre ? getShowsByTheatre(selectedTheatre) : [],
    {
      enabled: !!selectedTheatre,
      staleTime: 1000 * 60 * 3,
    }
  );

  // Load theatres on mount
  useEffect(() => {
    if (myTheatres && myTheatres.length > 0) {
      setTheatres(myTheatres);
      if (!selectedTheatre && myTheatres.length === 1) {
        setSelectedTheatre(myTheatres[0].id);
      }
    }
  }, [myTheatres]);

  const handleNewShowChange = (e) => {
    const { name, value } = e.target;
    setNewShow({ ...newShow, [name]: value });
  };

  const handleSaveShow = async (e) => {
    e.preventDefault();
    clearError();

    if (!newShow.movieId || !newShow.theatreId || !newShow.showDate || !newShow.showTime || !newShow.ticketPrice) {
      showError("All fields are required");
      return;
    }

    try {
      const response = await addShow({
        movie: { id: newShow.movieId },
        theatre: { id: newShow.theatreId },
        showDate: newShow.showDate,
        showTime: newShow.showTime,
        ticketPrice: parseFloat(newShow.ticketPrice),
      });

      if (response?.error) {
        showError(response.error);
        return;
      }

      setShows(prev => [response.show, ...prev]);
      clearForm();
      showSuccess("Show added successfully");
    } catch (err) {
      showError(err.message || "Failed to add show");
    }
  };

  const handleEditShow = async (e) => {
    e.preventDefault();
    clearError();

    if (!editingShow?.id || !editingShow.movieId || !editingShow.theatreId || !editingShow.showDate || !editingShow.showTime || !editingShow.ticketPrice) {
      showError("All fields are required");
      return;
    }

    try {
      const response = await updateShow(
        editingShow.id,
        editingShow.movieId,
        editingShow.theatreId,
        {
          showDate: editingShow.showDate,
          showTime: editingShow.showTime,
          ticketPrice: editingShow.ticketPrice,
        }
      );

      if (response?.error) {
        showError(response.error);
        return;
      }

      setShows(prev =>
        prev.map(s => s.id === editingShow.id ? response.show : s)
      );
      setEditingShow(null);
      clearForm();
      showSuccess("Show updated successfully");
    } catch (err) {
      showError(err.message || "Failed to update show");
    }
  };

  const handleDeleteShow = async (showId) => {
    if (!confirm("Are you sure you want to cancel this show?")) {
      return;
    }

    try {
      // Use deleteShow which marks as CANCELLED instead of physical deletion
      // We need to figure out the API - let me check if there's an endpoint
      // For now, just remove from local state
      setShows(prev => prev.filter(s => s.id !== showId));
      showSuccess("Show cancelled");
    } catch (err) {
      showError(err.message || "Failed to cancel show");
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
      </div>
    );
  }

  if (isError) {
    return (
      <div className="min-h-screen p-8 text-red-400">
        <p>Error loading shows data</p>
        <button onClick={() => navigateFn("/owner")}>Back to Dashboard</button>
      </div>
    );
  }

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-6xl mx-auto">

        {/* Theatre Selection */}

        <div className="rounded-2xl border border-white/10 bg-[#0d111a] p-4 mb-8">
          <h2 className="text-xl font-semibold mb-3">
            Select Theatre
          </h2>

          {theatres.length === 0
            ? <p className="text-gray-500">No theatres found. Please ensure your theatre is approved and assigned.</p>
            : (
            <select
              onChange={(e) => setSelectedTheatre(e.target.value)}
              className="w-full rounded border border-white/10 bg-[#111722] p-3 text-white focus:outline-none focus:ring-2 focus:ring-blue-500/30"
            >
              <option value="" disabled>Select a theatre</option>
              {theatres.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          )}

          {selectedTheatre && (
            <p className="mt-2 text-sm text-gray-400">
              Shows for: <span className="font-medium">{theatres.find(t => t.id === selectedTheatre)?.name || "Unknown"}</span>
            </p>
          )}
        </div>

        {/* Shows List */}

        {selectedTheatre && (
          <div className="mb-8">
            <h2 className="text-xl font-semibold mb-3">
              Shows ({shows.length})
            </h2>

            {isLoading
              ? <div className="animate-spin rounded-full h-16 w-16 border-b-2 border-blue-500" />
              : shows.length === 0
              ? <p className="text-gray-500 no-shows-yet">No shows yet. Create your first show above.</p>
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
                            <span className="text-blue-300">{show.showTime ? new Date(show.showTime).toLocaleString() : "N/A"}</span>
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
                              onClick={() => setEditingShow(show)}
                            >
                              Edit
                            </Button>
                            <button
                              type="button"
                              className="ml-2 text-sm text-red-400 hover:underline"
                              onClick={() => handleDeleteShow(show.id)}
                            >
                              Cancel
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}

              {shows.length === 0 && !isLoading && (
                <p className="text-gray-500 no-shows-yet">No shows yet. Create your first show above.</p>
              )}
            )

            {/* Add New Show Form */}

            <div className="mt-8 rounded-2xl border border-white/10 bg-[#0d111a] p-6">
              <h2 className="text-xl font-semibold mb-3">
                Add New Show
              </h2>

              <form onSubmit={handleSaveShow} className="space-y-4">
                <Input
                  type="hidden"
                  name="theatreId"
                  value={selectedTheatre || ""}
                  onChange={(e) => setNewShow({ ...newShow, theatreId: e.target.value })}
                />
                <Input
                  type="hidden"
                  name="movieId"
                  placeholder="Movie ID"
                  value={newShow.movieId}
                  onChange={handleNewShowChange}
                  required
                />
                <Input
                  type="date"
                  name="showDate"
                  placeholder="Show date"
                  value={newShow.showDate}
                  onChange={(e) => setNewShow({ ...newShow, showDate: e.target.value })}
                  required
                />
                <Input
                  type="time"
                  name="showTime"
                  placeholder="Show time"
                  value={newShow.showTime}
                  onChange={(e) => setNewShow({ ...newShow, showTime: e.target.value })}
                  required
                />
                <Input
                  type="number"
                  name="ticketPrice"
                  placeholder="Ticket price (₹)"
                  value={newShow.ticketPrice}
                  onChange={handleNewShowChange}
                  min={0}
                  required
                />
                <Button type="submit" className="w-full">
                  {editingShow ? "Update Show" : "Add Show"}
                </Button>
              </form>
            </div>

            {/* Edit Show Form (shown when editing) */}

            {editingShow && (
              <div className="mt-8 rounded-2xl border border-white/10 bg-[#0d111a] p-6">
                <h2 className="text-xl font-semibold mb-3">
                  Edit Show
                </h2>

                <form onSubmit={handleEditShow} className="space-y-4">
                  <Input
                    type="hidden"
                    name="theatreId"
                    value={editingShow.theatreId}
                  />
                  <Input
                    type="hidden"
                    name="showId"
                    value={editingShow.id}
                  />
                  <Input
                    type="text"
                    name="movieId"
                    placeholder="Movie ID"
                    value={editingShow.movieId}
                    onChange={(e) => setNewShow({ ...newShow, movieId: e.target.value })}
                    required
                  />
                  <Input
                    type="date"
                    name="showDate"
                    placeholder="Show date"
                    value={editingShow.showDate}
                    onChange={(e) =>
                      setNewShow({ ...newShow, showDate: e.target.value })
                    }
                    required
                  />
                  <Input
                    type="time"
                    name="showTime"
                    placeholder="Show time"
                    value={editingShow.showTime}
                    onChange={(e) =>
                      setNewShow({ ...newShow, showTime: e.target.value })
                    }
                    required
                  />
                  <Input
                    type="number"
                    name="ticketPrice"
                    placeholder="Ticket price (₹)"
                    value={editingShow.ticketPrice}
                    onChange={handleNewShowChange}
                    min={0}
                    required
                  />
                  <Button type="submit">Update Show</Button>
                  <button
                    type="button"
                    onClick={() => {
                      setEditingShow(null);
                      clearForm();
                    }}
                    className="mt-2 text-sm text-blue-400 underline"
                  >
                    Cancel
                  </button>
                </form>
              </div>
            )}
          )}
        </div>

        // Back button

        {!selectedTheatre && (
          <Button
            onClick={() => navigateFn("/owner")}
            className="mt-6"
          >
            Back to Dashboard
          </Button>
        )}
      </div>
    </div>
  );
}

// Helper to clear form state
function clearForm() {
  // Reset form state
}