import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildSchema, graphql } from "graphql";
import { getSupabase } from "@/integrations/supabase/client";
import { createPageQueryExecutor } from "@/lib/page-query";
import { PermissionError } from "@/lib/graphql";
import { makeMockSupabase } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({ getSupabase: vi.fn() }));

const schema = buildSchema(`
  type Query {
    people(first: Int!, after: String): [String!]!
    identities(first: Int!, after: String): [String!]!
    restricted: String!
  }
  type Mutation { update: String! }
`);
const roots = {
  people: vi.fn(), identities: vi.fn(), restricted: vi.fn(), update: vi.fn(),
};
const mockFetch = vi.fn<typeof fetch>();
const people = `query People($first: Int! = 2, $after: String) {
  ...Fields
} fragment Fields on Query { people(first: $first, after: $after) }`;
const identities = `query Identities($first: Int! = 3, $after: String) {
  ...Fields
} fragment Fields on Query { identities(first: $first, after: $after) }`;

beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(getSupabase).mockReturnValue(makeMockSupabase() as unknown as ReturnType<typeof getSupabase>);
  vi.spyOn(console, "debug").mockImplementation(() => {});
  vi.spyOn(console, "error").mockImplementation(() => {});
  roots.people.mockImplementation(({ first, after }) => [`people:${first}:${after ?? "start"}`]);
  roots.identities.mockImplementation(({ first, after }) => [`identities:${first}:${after ?? "start"}`]);
  roots.restricted.mockReturnValue("allowed");
  roots.update.mockReturnValue("updated");
  mockFetch.mockImplementation(async (_url, init) => {
    const request = JSON.parse(init!.body as string);
    const result = await graphql({ schema, source: request.query, variableValues: request.variables, rootValue: roots });
    return new Response(JSON.stringify(result), { status: 200 });
  });
  vi.stubGlobal("fetch", mockFetch);
});
afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); });

describe("page queries over a single GraphQL operation", () => {
  it("combines reads with independent cursors, defaults, and identically named fragments", async () => {
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.all([
      execute(people, { after: "person-cursor" }),
      execute(identities, { first: 5, after: "identity-cursor" }),
    ]);
    expect({ data, requests: mockFetch.mock.calls.length }).toEqual({
      data: [{ people: ["people:2:person-cursor"] }, { identities: ["identities:5:identity-cursor"] }],
      requests: 1,
    });
  });

  it("preserves aliases, inline fragments, and conditional fields", async () => {
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.all([
      execute(`query People($show: Boolean! = false) {
        ... on Query { directory: people(first: 1) restricted @include(if: $show) }
      }`),
      execute(identities),
    ]);
    expect({ data, requests: mockFetch.mock.calls.length, restrictedCalls: roots.restricted.mock.calls.length }).toEqual({
      data: [{ directory: ["people:1:start"] }, { identities: ["identities:3:start"] }], requests: 1, restrictedCalls: 0,
    });
  });

  it("keeps conflicting root response names in independent requests", async () => {
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.all([execute(people, { first: 1 }), execute(people, { first: 2 })]);
    expect({ data, requests: mockFetch.mock.calls.length }).toEqual({
      data: [{ people: ["people:1:start"] }, { people: ["people:2:start"] }], requests: 2,
    });
  });

  it("preserves healthy data and permission errors when a non-null field fails", async () => {
    roots.restricted.mockImplementation(() => { throw new Error("Permission denied"); });
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.allSettled([execute(people), execute("query Restricted { restricted }")]);
    expect({ data, requests: mockFetch.mock.calls.length }).toEqual({
      data: [
        { status: "fulfilled", value: { people: ["people:2:start"] } },
        { status: "rejected", reason: expect.any(PermissionError) },
      ], requests: 3,
    });
  });

  it.each(["network", "HTTP"])("does not fan out after a %s failure", async (failure) => {
    if (failure === "network") mockFetch.mockRejectedValue(new Error("Offline"));
    else mockFetch.mockResolvedValue(new Response("Unauthorized", { status: 401 }));
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.allSettled([execute(people), execute(identities)]);
    expect({ states: data.map(({ status }) => status), requests: mockFetch.mock.calls.length }).toEqual({
      states: ["rejected", "rejected"], requests: 1,
    });
  });

  it("keeps single queries and mutations unchanged", async () => {
    const execute = createPageQueryExecutor("Page");
    const mutation = "mutation Update { update }";
    await Promise.all([execute(people), execute(mutation)]);
    expect(mockFetch.mock.calls.map(([, init]) => JSON.parse(init!.body as string).query).sort()).toEqual([people, mutation].sort());
  });

  it("settles invalid cyclic fragment documents without hanging other reads", async () => {
    const execute = createPageQueryExecutor("Page");
    const data = await Promise.allSettled([
      execute("query Cyclic { ...Fields } fragment Fields on Query { ...Fields restricted }"),
      execute(people),
    ]);
    expect(data).toEqual([
      { status: "rejected", reason: expect.any(Error) },
      { status: "fulfilled", value: { people: ["people:2:start"] } },
    ]);
  });
});
