import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";

import StaffManagement from "../pages/Admin/StaffManagement";
import { getStaffAccounts } from "../lib/tickets";

vi.mock("../lib/tickets", () => ({
  getStaffAccounts: vi.fn(),
  createStaffAccount: vi.fn(),
}));

function renderPage() {
  return render(
    <MemoryRouter>
      <StaffManagement />
    </MemoryRouter>
  );
}

describe("Staff Access theme-aware styling", () => {
  beforeEach(() => {
    getStaffAccounts.mockReset();
    getStaffAccounts.mockResolvedValue([]);
  });

  it("uses semantic surfaces for panels and inputs in both themes", async () => {
    renderPage();
    await screen.findByText(/no staff accounts yet/i);

    const panels = document.querySelectorAll("section");
    expect(panels).toHaveLength(2);
    panels.forEach((panel) => {
      expect(panel.className).toContain("bg-[var(--surface)]");
      expect(panel.className).not.toContain("#0b1017");
      expect(panel.className).not.toContain("bg-black");
    });

    const inputs = document.querySelectorAll("input");
    expect(inputs).toHaveLength(3);
    inputs.forEach((input) => {
      expect(input.className).toContain("bg-[var(--input)]");
      expect(input.className).toContain("text-[var(--text-primary)]");
      expect(input.className).toContain("placeholder:text-[var(--text-muted)]");
    });

    const save = screen.getByRole("button", { name: /save staff access/i });
    expect(save.className).toContain("bg-cyan-300");
  });

  it("keeps the populated staff list readable with tokens", async () => {
    getStaffAccounts.mockResolvedValue([
      { id: 1, name: "Asha Scanner", email: "asha@example.test", role: "STAFF" },
    ]);

    renderPage();
    await screen.findByText("Asha Scanner");

    const role = screen.getByText("STAFF");
    expect(role.className).toContain("text-[var(--brand-text)]");
    expect(role.className).toContain("bg-[var(--brand-subtle)]");
  });
});
