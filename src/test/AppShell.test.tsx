import { screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AppShell from "@/components/AppShell";
import * as graphql from "@/lib/graphql";
import { makeMockSupabase, renderWithProviders } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({ getSupabase: () => makeMockSupabase() }));
vi.mock("@/lib/graphql", async (original) => ({ ...(await original<typeof graphql>()), executeGraphQL: vi.fn() }));
const execute = vi.mocked(graphql.executeGraphQL);

beforeEach(() => {
  vi.clearAllMocks();
  execute.mockImplementation(async (query) => {
    if (query === graphql.GET_APP_SHELL) return { myPerson: null, myOnboardingRequest: null };
    if (query === graphql.GET_DASHBOARD_SUMMARY) return {
      dashboardSummary: { syncHealth: "healthy", connectedProviderCount: 1 },
    };
    throw new Error("Unexpected provider-specific query");
  });
});

describe("Sidebar sync health", () => {
  it("shows a healthy Google-only account without requiring the External Groups page cache", async () => {
    renderWithProviders(<AppShell />);
    expect(await screen.findByText("All Synced")).toBeInTheDocument();
    expect(screen.queryByText("No Syncs")).not.toBeInTheDocument();
    expect(execute).not.toHaveBeenCalledWith(graphql.GET_EXTERNAL_GROUPS_PAGE, expect.anything());
  });

  it.each([
    ["syncing", "Syncing"],
    ["failed", "Sync Failed"],
    ["degraded", "Sync Degraded"],
    ["unknown", "No Syncs"],
  ])("shows %s from the global membership summary", async (health, label) => {
    execute.mockImplementation(async (query) => query === graphql.GET_APP_SHELL
      ? { myPerson: null, myOnboardingRequest: null }
      : { dashboardSummary: { syncHealth: health } });
    renderWithProviders(<AppShell />);
    expect(await screen.findByText(label)).toBeInTheDocument();
  });

  it("does not report no syncs while status is loading", async () => {
    execute.mockImplementation(async (query) => query === graphql.GET_APP_SHELL
      ? { myPerson: null, myOnboardingRequest: null }
      : new Promise(() => {}));
    renderWithProviders(<AppShell />);
    expect(await screen.findByText("Checking Syncs")).toBeInTheDocument();
    expect(screen.queryByText("No Syncs")).not.toBeInTheDocument();
  });

  it("reports an unavailable summary instead of no syncs when access fails", async () => {
    execute.mockImplementation(async (query) => {
      if (query === graphql.GET_APP_SHELL) return { myPerson: null, myOnboardingRequest: null };
      throw new graphql.PermissionError("forbidden");
    });
    renderWithProviders(<AppShell />);
    await waitFor(() => expect(screen.getByText("Sync Status Unavailable")).toBeInTheDocument());
    expect(screen.queryByText("No Syncs")).not.toBeInTheDocument();
  });
});
