// @vitest-environment jsdom
import { fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Dashboard from "@/pages/Dashboard";
import Groups from "@/pages/Groups";
import { getSupabase } from "@/integrations/supabase/client";
import { makeMockSupabase, renderWithProviders } from "./helpers";

// Launched by MigratedPageIntegrationTest, which owns a live Viaduct HTTP server
// and a disposable PostgreSQL database. Only the login session is supplied here.
vi.mock("@/lib/backend-url", () => ({ GRAPHQL_ENDPOINT: process.env.GATELOOM_PAGE_TEST_ENDPOINT }));
vi.mock("@/integrations/supabase/client", () => ({ getSupabase: vi.fn() }));
vi.mock("@/contexts/ImpersonationContext", () => ({
  useImpersonation: () => ({ isAdmin: true, impersonation: null }),
}));

const realFetch = globalThis.fetch;
const responses: Promise<{ data?: Record<string, unknown>; errors?: unknown }>[] = [];

describe.skipIf(!process.env.GATELOOM_PAGE_TEST_ENDPOINT)("pages over live Viaduct HTTP and migrated PostgreSQL", () => {
  beforeEach(() => {
    vi.mocked(getSupabase).mockReturnValue(makeMockSupabase() as unknown as ReturnType<typeof getSupabase>);
    responses.length = 0;
    vi.spyOn(globalThis, "fetch").mockImplementation(async (...args) => {
      const response = await realFetch(...args);
      responses.push(response.clone().json());
      return response;
    });
  });
  afterEach(() => vi.restoreAllMocks());

  it("loads Dashboard metrics, groups, and providers in one request", async () => {
    renderWithProviders(<Dashboard />);
    await screen.findByText("Production group", {}, { timeout: 15000 });
    expect(screen.getByText("Discord")).toBeInTheDocument();
    expect(fetch).toHaveBeenCalledTimes(1);
    const response = await vi.mocked(fetch).mock.results[0].value;
    expect(response.status).toBe(200);
  }, 20000);

  it("loads Groups and people together, then combines Manage's three provider reads", async () => {
    renderWithProviders(<Groups />);
    await screen.findByText("Production group", {}, { timeout: 15000 });
    expect(screen.getByText("Production team")).toBeInTheDocument();
    expect(fetch).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByRole("button", { name: "Manage" }));
    await screen.findByText("Production member", {}, { timeout: 15000 });
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
    // Await the provider response too, so a fallback cannot silently escape the count assertion.
    await vi.mocked(fetch).mock.results[1].value;
    const data = await responses[1];
    expect(data.errors).toBeUndefined();
    expect(Object.keys(data.data).sort()).toEqual(["discordServers", "githubOrgs", "githubTeams"]);
  }, 20000);
});
