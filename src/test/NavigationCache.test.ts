import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QueryObserver } from "@tanstack/react-query";
import { prefetchNavigation } from "@/lib/navigation-cache";
import { createIdentityQueryClient } from "@/lib/query-cache";
import { syncHealthPollInterval, type SyncHealth } from "@/lib/sync-health";
import * as graphql from "@/lib/graphql";

vi.mock("@/lib/graphql", async (original) => ({ ...(await original<typeof graphql>()), executeGraphQL: vi.fn() }));
const execute = vi.mocked(graphql.executeGraphQL);
const clients: ReturnType<typeof createIdentityQueryClient>[] = [];
const connection = { edges: [{ node: { id: "record" } }], pageInfo: { hasNextPage: true, endCursor: "next-page" } };
function client() {
  const value = createIdentityQueryClient();
  clients.push(value);
  return value;
}

beforeEach(() => {
  execute.mockReset().mockImplementation(async (query) => {
    if (query === graphql.GET_EXTERNAL_GROUPS_PERMISSIONS) return { canViewMembers: true };
    if (query === graphql.GET_PERSONS) return { persons: connection };
    if (query === graphql.GET_EXTERNAL_IDENTITIES) return { externalIdentities: connection };
    if (query === graphql.GET_GOOGLE_GROUPS) return { availableGateloomGroups: connection, googleGroups: [] };
    return { groups: connection };
  });
});
afterEach(() => { clients.splice(0).forEach((value) => value.clear()); vi.useRealTimers(); });

describe("navigation warmup", () => {
  it("loads first pages before navigation and reuses them on first visit", async () => {
    const cache = client();
    await prefetchNavigation(cache, true);
    const count = execute.mock.calls.length;
    for (const key of [["dashboard"], ["groups"], ["persons"], ["externalIdentities"], ["googleGroups"]]) {
      const data = await cache.fetchInfiniteQuery({
        queryKey: key, queryFn: async () => { throw new Error("First visit fetched again"); },
        initialPageParam: null, getNextPageParam: () => undefined,
      });
      expect(data.pages).toHaveLength(1);
      expect(data.pageParams).toEqual([null]);
    }
    expect(execute).toHaveBeenCalledTimes(count);
    expect(execute.mock.calls.every(([, variables]) => !variables || variables.after === null)).toBe(true);
    await prefetchNavigation(cache, true);
    expect(execute).toHaveBeenCalledTimes(count);
  });

  it("does not prefetch protected rosters without permission", async () => {
    execute.mockImplementation(async (query) => query === graphql.GET_EXTERNAL_GROUPS_PERMISSIONS
      ? { canViewMembers: false } : { groups: connection, availableGateloomGroups: connection });
    await prefetchNavigation(client(), false);
    const documents = execute.mock.calls.map(([query]) => query);
    expect(documents).not.toContain(graphql.GET_PERSONS);
    expect(documents).not.toContain(graphql.GET_EXTERNAL_IDENTITIES);
    expect(documents).not.toContain(graphql.GET_GROUPS_WITH_SUMMARY);
    expect(documents).not.toContain(graphql.PENDING_ONBOARDING_REQUESTS);
    expect(execute).toHaveBeenCalledWith(graphql.GET_EXTERNAL_GROUPS_PAGE,
      expect.objectContaining({ includeMembers: false }), undefined);
  });

  it("stops later prefetch stages if the identity cache is cleared", async () => {
    let finish!: (value: unknown) => void;
    execute.mockImplementation(async (query) => query === graphql.GET_EXTERNAL_GROUPS_PERMISSIONS
      ? new Promise((resolve) => { finish = resolve; }) : { groups: connection });
    const cache = client();
    const warmup = prefetchNavigation(cache, true);
    await vi.waitFor(() => expect(execute).toHaveBeenCalledTimes(2));
    cache.clear();
    finish({ canViewMembers: true });
    await warmup;
    expect(execute).toHaveBeenCalledTimes(2);
    expect(cache.getQueryCache().getAll()).toHaveLength(0);
  });

  it("refreshes invalidated navigation data after a mutation", async () => {
    const cache = client();
    await prefetchNavigation(cache, true);
    const count = execute.mock.calls.length;
    await cache.invalidateQueries({ refetchType: "none" });
    await prefetchNavigation(cache, true);
    expect(execute).toHaveBeenCalledTimes(count * 2);
  });
});

describe("sync summary polling", () => {
  it("stops at healthy and restarts after a mutation reveals new work", async () => {
    vi.useFakeTimers();
    const cache = client();
    const load = vi.fn<() => Promise<SyncHealth>>()
      .mockResolvedValueOnce("syncing").mockResolvedValue("healthy");
    const options = {
      queryKey: ["dashboardSummary"], queryFn: load,
      refetchInterval: (query: { state: { data?: SyncHealth; status: string } }) =>
        syncHealthPollInterval(query.state.data, query.state.status === "error"),
      refetchIntervalInBackground: true,
    };
    const observer = new QueryObserver(cache, options);
    const stop = observer.subscribe(() => {});
    try {
      await cache.fetchQuery(options);
      await vi.advanceTimersByTimeAsync(5000);
      expect(load).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(20000);
      expect(load).toHaveBeenCalledTimes(2);
      load.mockResolvedValueOnce("syncing");
      await cache.invalidateQueries();
      expect(load).toHaveBeenCalledTimes(3);
      await vi.advanceTimersByTimeAsync(5000);
      expect(load).toHaveBeenCalledTimes(4);
    } finally { stop(); }
  });

  it("keeps monitoring failures and unavailable status but leaves empty accounts idle", () => {
    expect(syncHealthPollInterval("unknown")).toBe(false);
    for (const health of ["failed", "degraded", undefined] as const) expect(syncHealthPollInterval(health)).toBe(5000);
    expect(syncHealthPollInterval("healthy", true)).toBe(5000);
  });
});
