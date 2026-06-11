import { screen, waitFor, fireEvent } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Auth from "@/pages/Auth";
import * as supabaseClient from "@/integrations/supabase/client";
import { renderWithProviders, makeMockSupabase } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({
  getSupabase: vi.fn(),
  supabaseConfigured: true,
  initSupabase: vi.fn(),
  supabase: {},
}));

const mockGetSupabase = vi.mocked(supabaseClient.getSupabase);

beforeEach(() => {
  mockGetSupabase.mockReturnValue(makeMockSupabase() as ReturnType<typeof makeMockSupabase> as never);
});

describe("Auth page", () => {
  it("renders the Gateloom sign in screen", () => {
    renderWithProviders(<Auth />);

    expect(screen.getByText("Gateloom")).toBeInTheDocument();
    expect(screen.getByText("Identity orchestration")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Sign in" })).toBeInTheDocument();
  });

  it("renders GitHub and Discord OAuth buttons", () => {
    renderWithProviders(<Auth />);

    expect(screen.getByRole("button", { name: "Continue with GitHub" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Continue with Discord" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Continue with Google" })).not.toBeInTheDocument();
  });

  it("calls signInWithOAuth for GitHub", async () => {
    const mockSupabase = makeMockSupabase();
    mockGetSupabase.mockReturnValue(mockSupabase as ReturnType<typeof makeMockSupabase> as never);

    renderWithProviders(<Auth />);
    fireEvent.click(screen.getByRole("button", { name: "Continue with GitHub" }));

    await waitFor(() =>
      expect(mockSupabase.auth.signInWithOAuth).toHaveBeenCalledWith({
        provider: "github",
        options: { redirectTo: `${window.location.origin}/` },
      })
    );
  });

  it("calls signInWithOAuth for Discord", async () => {
    const mockSupabase = makeMockSupabase();
    mockGetSupabase.mockReturnValue(mockSupabase as ReturnType<typeof makeMockSupabase> as never);

    renderWithProviders(<Auth />);
    fireEvent.click(screen.getByRole("button", { name: "Continue with Discord" }));

    await waitFor(() =>
      expect(mockSupabase.auth.signInWithOAuth).toHaveBeenCalledWith({
        provider: "discord",
        options: { redirectTo: `${window.location.origin}/` },
      })
    );
  });
});
