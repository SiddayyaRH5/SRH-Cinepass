import React, { useEffect, useState } from "react";
import { useAuth } from "../../context/AuthContext";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";

import { Button } from "../components/Button";
import { Input } from "../components/Input";
import { Select } from "../components/Select";
import { useAlert } from "../components/Alert";

import { getMyTheatres, updateTheatre } from "../../lib/api";

export function MyTheatre({ navigate }) {

  const { user } = useAuth();
  const navigateFn = navigate || (() => {});

  const { data: theatres, isLoading, isError } = useQuery(
    ["my-theatres", user?.id],
    () => getMyTheatres(user?.id),
    {
      enabled: !!user?.id,
      staleTime: 1000 * 60 * 5,
    }
  );

  const [theatre, setTheatre] = useState(null);
  const [editing, setEditing] = useState(false);
  const [formErrors, setFormErrors] = useState({});
  const { showError, showSuccess, clearError } = useAlert();

  useEffect(() => {
    if (theatres && theatres.length > 0) {
      setTheatre(theatres[0]);
    }
  }, [theatres]);

  const handleSave = async (e) => {
    e.preventDefault();
    clearError();

    if (!theatre?.id) {
      showError("No theatre assigned to this owner");
      return;
    }

    try {
      const response = await updateTheatre(theatre.id, {
        name: theatre.name,
        totalSeats: theatre.totalSeats,
        locationId: theatre.location?.id,
      });

      if (response?.error) {
        showError(response.error);
        return;
      }

      setTheatre(response.theatre);
      setEditing(false);
      showSuccess("Theatre updated successfully");
    } catch (err) {
      showError(err.message || "Failed to update theatre");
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
        <p>Error loading theatre data: {String(isError)}</p>
        <Button onClick={() => navigateFn("/owner")}>Try Again</Button>
      </div>
    );
  }

  if (!theatre) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center py-12 text-gray-400">
        <p>No theatre assigned to this owner yet.</p>
        <Button onClick={() => navigateFn("/owner")}>Manage Theatre</Button>
      </div>
    );
  }

  return (
    <div className="bg-[#0d111a] min-h-screen p-6">
      <div className="max-w-3xl mx-auto">

        <div className="mb-6">
          <h1 className="text-2xl font-bold mb-2">
            My Theatre
          </h1>
          <p className="text-gray-400">
            {theatre.name}
          </p>
        </div>

        {/* Theatre Details Form */}

        <div className="rounded-2xl border border-white/10 bg-[#0d111a] p-6 mb-8">
          <h2 className="text-xl font-semibold mb-4">Theatre Details</h2>

          {editing ? (
            <form onSubmit={handleSave} className="space-y-4">
              <Input
                type="text"
                name="name"
                placeholder="Theatre name"
                value={theatre.name || ""}
                onChange={(e) => {
                  setTheatre({ ...theatre, name: e.target.value });
                }}
                required
              />
              <Input
                type="number"
                name="totalSeats"
                placeholder="Total seats"
                value={theatre.totalSeats !== null ? theatre.totalSeats : ""}
                onChange={(e) => {
                  setTheatre({
                    ...theatre,
                    totalSeats:
                      e.target.value !== ""
                        ? parseInt(e.target.value, 10)
                        : null,
                  });
                }}
                min={10}
                max={2000}
                step={1}
                className="block w-full"
              />
              <Input
                type="text"
                name="location"
                placeholder="Location (city)"
                value={theatre.location?.city || ""}
                onChange={(e) => {
                  setTheatre({ ...theatre, location: { ...theatre.location, city: e.target.value } });
                }}
              />
              <Button type="submit" className="w-full">
                Save Changes
              </Button>
              <button
                type="button"
                onClick={() => {
                  setEditing(false);
                  clearError();
                }}
                className="mt-2 w-full text-sm text-blue-400 underline"
              >
                Cancel
              </button>
            </form>
          ) : (
            <div>
              <p className="text-sm text-gray-500">Name:</p>
              <p className="font-medium">{theatre.name || "Not set"}</p>

              <p className="text-sm text-gray-500">Total Seats:</p>
              <p className="font-medium">
                {theatre.totalSeats !== null ? theatre.totalSeats : "Not set"}
              </p>

              <p className="text-sm text-gray-500">Location:</p>
              <p className="font-medium">
                {theatre.location
                  ? `${theatre.location.city}, ${theatre.location.state || ""}`
                  : "Not set"}
              </p>

              <Button
                onClick={() => setEditing(true)}
                className="mt-4 w-full"
              >
                Edit Theatre
              </Button>
            </div>
          )}
        </div>

        {/* Approval Status */}

        <div className="rounded-2xl border border-white/10 bg-[#0d111a] p-6">
          <h3 className="text-semibold mb-3">Approval Status</h3>

          <p className="text-sm text-gray-500">Owner ID:</p>
          <p className="font-medium">{user?.id || "N/A"}</p>

          <p className="text-sm text-gray-500">
            Status: <span className={theatre.isApproved ? "text-green-400" : "text-red-400"}>
              {theatre.isApproved ? "Approved" : "Pending"}
            </span>
          </p>
        </div>

      </div>
    </div>
  );
}