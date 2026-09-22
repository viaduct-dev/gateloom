import { act, screen } from "@testing-library/react";
import { beforeEach, expect, it, vi } from "vitest";
import { Route, Routes } from "react-router-dom";
import AppShell from "@/components/AppShell";
import { getSupabase } from "@/integrations/supabase/client";
import { makeMockSupabase, renderWithProviders } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({ getSupabase: vi.fn() }));

beforeEach(() => { vi.resetAllMocks(); });

it("shows loading instead of a blank page while restoring the session", async () => {
  let resolveSession!: (value: { data: { session: null } }) => void;
  const session = new Promise((resolve) => { resolveSession = resolve; });
  const supabase = makeMockSupabase({ getSession: vi.fn(() => session) });
  vi.mocked(getSupabase).mockReturnValue(supabase as unknown as ReturnType<typeof getSupabase>);
  renderWithProviders(<Routes>
    <Route path="/" element={<AppShell />} />
    <Route path="/auth" element={<h1>Sign in</h1>} />
  </Routes>);

  expect(screen.getByRole("status")).toHaveTextContent("Loading your account");
  await act(async () => resolveSession({ data: { session: null } }));
  expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
});
