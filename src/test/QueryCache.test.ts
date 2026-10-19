import { QueryClient, QueryObserver, focusManager } from "@tanstack/react-query";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { waitFor } from "@testing-library/react";
import { executeGraphQL } from "@/lib/graphql";
import { createIdentityQueryClient, observeMutations } from "@/lib/query-cache";

vi.mock("@/integrations/supabase/client", () => ({
  getSupabase: () => ({ auth: {
    getSession: async () => ({ data: { session: { access_token: "caller-jwt", user: { id: "caller" } } } }),
  } }),
}));

const read = "query Groups { groups { id } }";
const write = "mutation AddMember { addMember { userErrors { message } } }";
const fetchMock = vi.fn<typeof fetch>();
const clients: QueryClient[] = [];
const cleanup: Array<() => void> = [];
const response = (data: unknown) => new Response(JSON.stringify({ data }), { status: 200 });

function identity() {
  const client = createIdentityQueryClient();
  clients.push(client);
  const stop = observeMutations(client);
  cleanup.push(stop);
  return { client, stop };
}

beforeEach(() => {
  fetchMock.mockReset().mockImplementation(async (_url, options) => {
    const { query } = JSON.parse(options!.body as string);
    return response(query === write ? { addMember: { userErrors: [] } } : { groups: [{ id: "group" }] });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  cleanup.splice(0).forEach((stop) => stop());
  clients.splice(0).forEach((client) => client.clear());
  focusManager.setFocused(undefined);
  vi.unstubAllGlobals();
});

describe("identity query cache", () => {
  it("reuses reads across navigation and focus until explicitly invalidated", async () => {
    const { client } = identity();
    client.mount();
    cleanup.push(() => client.unmount());
    const options = { queryKey: ["groups"], queryFn: () => executeGraphQL(read) };
    await client.fetchQuery(options);
    const firstPage = new QueryObserver(client, options);
    const leavePage = firstPage.subscribe(() => {});
    leavePage();
    const nextPage = new QueryObserver(client, options);
    cleanup.push(nextPage.subscribe(() => {}));
    focusManager.setFocused(false);
    focusManager.setFocused(true);
    await client.fetchQuery(options);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(fetchMock.mock.calls[0][1]?.headers).toMatchObject({ Authorization: "Bearer caller-jwt" });

    await client.invalidateQueries();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("invalidates related inactive views and refreshes active views after a provider mutation", async () => {
    const { client } = identity();
    const options = { queryKey: ["groups"], queryFn: () => executeGraphQL(read) };
    await client.fetchQuery(options);
    await client.fetchQuery({ queryKey: ["dashboard"], queryFn: async () => "old summary" });
    const observer = new QueryObserver(client, options);
    cleanup.push(observer.subscribe(() => {}));

    await executeGraphQL(write, undefined, "https://backend.test/graphql/google");
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
    expect(client.getQueryState(["dashboard"])?.isInvalidated).toBe(true);
    expect(await client.fetchQuery({ queryKey: ["dashboard"], queryFn: async () => "new summary" })).toBe("new summary");
  });

  it.each([
    { errors: [{ message: "forbidden" }] },
    { data: { addMember: { userErrors: [{ message: "Member rejected" }] } } },
  ])("does not invalidate successful cached reads for a rejected mutation: %j", async (result) => {
    const { client } = identity();
    await client.fetchQuery({ queryKey: ["groups"], queryFn: async () => "cached" });
    fetchMock.mockResolvedValueOnce(new Response(JSON.stringify(result), { status: 200 }));
    await expect(executeGraphQL(write)).rejects.toThrow();
    expect(client.getQueryState(["groups"])?.isInvalidated).toBe(false);
  });

  it("does not invalidate other views after an ordinary query", async () => {
    const { client } = identity();
    await client.fetchQuery({ queryKey: ["dashboard"], queryFn: async () => "cached" });
    await executeGraphQL(read);
    expect(client.getQueryState(["dashboard"])?.isInvalidated).toBe(false);
  });

  it("does not let a late mutation invalidate the next identity", async () => {
    const old = identity();
    let finish!: (response: Response) => void;
    fetchMock.mockImplementationOnce(() => new Promise((resolve) => { finish = resolve; }));
    const mutation = executeGraphQL(write);
    await waitFor(() => expect(fetchMock).toHaveBeenCalledOnce());
    old.stop();
    old.client.clear();
    const next = identity();
    await next.client.fetchQuery({ queryKey: ["groups"], queryFn: async () => "new identity" });
    finish(response({ addMember: { userErrors: [] } }));
    await mutation;
    expect(next.client.getQueryState(["groups"])?.isInvalidated).toBe(false);
    expect(next.client.getQueryData(["groups"])).toBe("new identity");
  });

  it("keeps explicit background polling live even when cached data is fresh", async () => {
    const { client } = identity();
    const observer = new QueryObserver(client, {
      queryKey: ["syncJob"], queryFn: () => executeGraphQL(read), refetchInterval: 10,
      refetchIntervalInBackground: true,
    });
    cleanup.push(observer.subscribe(() => {}));
    await waitFor(() => expect(fetchMock.mock.calls.length).toBeGreaterThan(1));
  });
});
