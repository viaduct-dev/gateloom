import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createClient } from "@supabase/supabase-js";
import { fetchSupabaseConfig } from "@/lib/graphql";

vi.mock("@supabase/supabase-js", () => ({ createClient: vi.fn() }));
vi.mock("@/lib/graphql", () => ({ fetchSupabaseConfig: vi.fn() }));

const config = { url: "https://example.supabase.co", anonKey: "public-key" };
const client = { auth: {} } as ReturnType<typeof createClient>;

beforeEach(() => {
  vi.resetModules();
  vi.resetAllMocks();
  vi.stubEnv("VITE_SUPABASE_URL", "");
  vi.stubEnv("VITE_SUPABASE_PUBLISHABLE_KEY", "");
  vi.mocked(createClient).mockReturnValue(client);
  vi.mocked(fetchSupabaseConfig).mockResolvedValue(config);
  vi.spyOn(console, "error").mockImplementation(() => {});
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe("Supabase initialization", () => {
  it("fetches configuration again after a temporary failure", async () => {
    vi.mocked(fetchSupabaseConfig).mockRejectedValueOnce(new TypeError("Failed to fetch"));
    const { initSupabase } = await import("@/integrations/supabase/client");

    await expect(initSupabase()).rejects.toThrow("Failed to initialize Supabase");
    await expect(initSupabase()).resolves.toBe(client);
    expect(fetchSupabaseConfig).toHaveBeenCalledTimes(2);
  });

  it("shares one configuration request between concurrent callers", async () => {
    let resolveConfig!: (value: typeof config) => void;
    vi.mocked(fetchSupabaseConfig).mockReturnValue(new Promise((resolve) => {
      resolveConfig = resolve;
    }));
    const { initSupabase } = await import("@/integrations/supabase/client");

    const results = Promise.all([initSupabase(), initSupabase()]);
    await vi.waitFor(() => expect(fetchSupabaseConfig).toHaveBeenCalledTimes(1));
    resolveConfig(config);

    await expect(results).resolves.toEqual([client, client]);
    expect(createClient).toHaveBeenCalledTimes(1);
  });

  it("keeps the initialized client without fetching configuration again", async () => {
    const { initSupabase, getSupabase } = await import("@/integrations/supabase/client");

    await initSupabase();
    await initSupabase();

    expect(getSupabase()).toBe(client);
    expect(fetchSupabaseConfig).toHaveBeenCalledTimes(1);
  });

  it("uses local configuration without contacting the backend", async () => {
    vi.stubEnv("VITE_SUPABASE_URL", config.url);
    vi.stubEnv("VITE_SUPABASE_PUBLISHABLE_KEY", config.anonKey);
    const { initSupabase } = await import("@/integrations/supabase/client");

    await expect(initSupabase()).resolves.toBe(client);
    expect(fetchSupabaseConfig).not.toHaveBeenCalled();
  });
});
