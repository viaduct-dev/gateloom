import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { getSupabase, initSupabase } from "@/integrations/supabase/client";
import { makeMockSupabase } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({
  getSupabase: vi.fn(),
  initSupabase: vi.fn(),
  supabaseConfigured: false,
}));

const configuredStatus = {
  configured: true,
  supabaseUrl: true,
  supabaseAnonKey: true,
  supabaseServiceRoleKey: true,
};
const fetchStatus = vi.fn<typeof fetch>();

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubEnv("VITE_SUPABASE_URL", "");
  vi.stubEnv("VITE_SUPABASE_PUBLISHABLE_KEY", "");
  vi.stubGlobal("fetch", fetchStatus);
  vi.spyOn(console, "error").mockImplementation(() => {});
  window.history.replaceState({}, "", "/auth");
  vi.mocked(getSupabase).mockReturnValue(makeMockSupabase() as unknown as ReturnType<typeof getSupabase>);
  vi.mocked(initSupabase).mockRejectedValue(new Error("Failed to initialize Supabase"));
  fetchStatus.mockImplementation(async () => Response.json(configuredStatus));
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("Application startup recovery", () => {
  it("shows an animated loading status while waiting for backend configuration", () => {
    vi.mocked(initSupabase).mockReturnValue(new Promise(() => {}));
    render(<App />);

    const status = screen.getByRole("status");
    expect(status).toHaveTextContent("Connecting to backend");
    expect(status.querySelector(".animate-spin")).toBeInTheDocument();
  });

  it("does not report missing setup when the backend is unreachable", async () => {
    fetchStatus.mockRejectedValue(new TypeError("Failed to fetch"));
    render(<App />);

    expect(await screen.findByText("Unable to connect")).toBeInTheDocument();
    expect(screen.queryByText("Setup Required")).not.toBeInTheDocument();
    expect(screen.queryByText("How to Configure")).not.toBeInTheDocument();
  });

  it("does not report missing setup when the backend returns an HTTP error", async () => {
    fetchStatus.mockResolvedValue(new Response("Service unavailable", { status: 503 }));
    render(<App />);

    expect(await screen.findByText("Unable to connect")).toBeInTheDocument();
    expect(screen.queryByText("Setup Required")).not.toBeInTheDocument();
  });

  it("returns to the requested page after retry without a reload", async () => {
    render(<App />);
    const retry = await screen.findByRole("button", { name: "Try again" });
    vi.mocked(initSupabase).mockResolvedValue(getSupabase());

    fireEvent.click(retry);

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
    expect(initSupabase).toHaveBeenCalledTimes(2);
    expect(window.location.pathname).toBe("/auth");
  });

  it("keeps retry available if the backend is still unavailable", async () => {
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));

    expect(await screen.findByRole("button", { name: "Try again" })).toBeEnabled();
    expect(initSupabase).toHaveBeenCalledTimes(2);
  });

  it("shows setup instructions only when the backend reports missing configuration", async () => {
    fetchStatus.mockResolvedValue(Response.json({
      ...configuredStatus,
      configured: false,
      supabaseServiceRoleKey: false,
    }));
    render(<App />);

    expect(await screen.findByText("Setup Required")).toBeInTheDocument();
    expect(screen.getByText("How to Configure")).toBeInTheDocument();
  });

  it("does not label optional frontend environment variables as missing", async () => {
    render(<App />);

    expect(await screen.findByText("Provided by backend")).toBeInTheDocument();
    expect(screen.queryByText("Missing")).not.toBeInTheDocument();
  });
});
