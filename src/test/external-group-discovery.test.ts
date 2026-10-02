import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildSchema, graphql } from "graphql";
import { getSupabase } from "@/integrations/supabase/client";
import { fetchExternalGroupDiscovery } from "@/lib/external-group-discovery";
import { makeMockSupabase } from "./helpers";

vi.mock("@/integrations/supabase/client", () => ({ getSupabase: vi.fn() }));

// Execute the actual documents, including fragment validation and the production
// fields' non-null propagation, rather than matching operation names in a mock.
const schema = buildSchema(`
  type Query {
    availableGitHubOrgs: [AvailableGitHubOrg!]!
    discordGuilds: [DiscordServer!]!
    discordRolesForServer(serverId: ID!): [DiscordServerRole!]!
  }
  type AvailableGitHubOrg { org: String!, teams: [OrgTeam!]! }
  type OrgTeam { id: String!, slug: String!, name: String!, description: String, membersCount: Int! }
  type DiscordServer { id: ID!, name: String!, guildId: String!, createdAt: String! }
  type DiscordServerRole { id: ID!, roleId: String!, name: String!, serverId: String! }
`);
const servers = [{ id: "server-a", name: "Server A" }, { id: 'server-"b', name: "Server B" }];
const orgs = [{ org: "example", teams: [{ id: "team-1", slug: "platform", name: "Platform", description: null, membersCount: 3 }] }];
const guilds = [{ id: "new-server", name: "New server", guildId: "guild-1", createdAt: "" }];
const role = (serverId: string) => ({ id: `${serverId}:role-1`, roleId: "role-1", name: "Member", serverId });
const roots = {
  availableGitHubOrgs: vi.fn(),
  discordGuilds: vi.fn(),
  discordRolesForServer: vi.fn(),
};
const mockFetch = vi.fn<typeof fetch>();

beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(getSupabase).mockReturnValue(makeMockSupabase() as unknown as ReturnType<typeof getSupabase>);
  vi.spyOn(console, "debug").mockImplementation(() => {});
  vi.spyOn(console, "error").mockImplementation(() => {});
  roots.availableGitHubOrgs.mockReturnValue(orgs);
  roots.discordGuilds.mockReturnValue(guilds);
  roots.discordRolesForServer.mockImplementation(({ serverId }) => [role(serverId)]);
  mockFetch.mockImplementation(async (_url, init) => {
    const request = JSON.parse(init!.body as string);
    const result = await graphql({ schema, source: request.query, variableValues: request.variables, rootValue: roots });
    return new Response(JSON.stringify(result), { status: 200 });
  });
  vi.stubGlobal("fetch", mockFetch);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("external group discovery operation", () => {
  it("loads both providers and multiple servers' roles with one authenticated HTTP request", async () => {
    const data = await fetchExternalGroupDiscovery(servers);
    expect({ data, requests: mockFetch.mock.calls.length, headers: mockFetch.mock.calls[0][1]?.headers }).toEqual({
      data: {
        availableGitHubOrgs: orgs,
        discordGuilds: guilds,
        rolesByServer: Object.fromEntries(servers.map(({ id }) => [id, [role(id)]])),
        failures: [],
      },
      requests: 1,
      headers: expect.objectContaining({ Authorization: "Bearer token-123", "X-User-Id": "user-1" }),
    });
  });

  it("works with no registered Discord servers, without unused variables or fragments", async () => {
    const data = await fetchExternalGroupDiscovery([]);
    expect({ data, requests: mockFetch.mock.calls.length, roleCalls: roots.discordRolesForServer.mock.calls }).toEqual({
      data: { availableGitHubOrgs: orgs, discordGuilds: guilds, rolesByServer: {}, failures: [] },
      requests: 1,
      roleCalls: [],
    });
  });

  it.each(["GitHub unavailable", "Permission denied"])("keeps Discord results when GitHub fails: %s", async (message) => {
    roots.availableGitHubOrgs.mockImplementation(() => { throw new Error(message); });
    const data = await fetchExternalGroupDiscovery(servers);
    expect({ data, requests: mockFetch.mock.calls.length }).toEqual({
      data: {
        availableGitHubOrgs: [],
        discordGuilds: guilds,
        rolesByServer: Object.fromEntries(servers.map(({ id }) => [id, [role(id)]])),
        failures: ["GitHub organizations"],
      },
      requests: 5, // One combined attempt, then four independent queries.
    });
  });

  it("keeps the other servers and providers when one server's roles fail", async () => {
    roots.discordRolesForServer.mockImplementation(({ serverId }) => {
      if (serverId === servers[0].id) throw new Error("Discord unavailable");
      return [role(serverId)];
    });
    expect(await fetchExternalGroupDiscovery(servers)).toEqual({
      availableGitHubOrgs: orgs,
      discordGuilds: guilds,
      rolesByServer: { [servers[0].id]: [], [servers[1].id]: [role(servers[1].id)] },
      failures: ["Discord roles for Server A"],
    });
  });

  it("reports every failed section when all discovery fields fail", async () => {
    for (const resolver of Object.values(roots)) {
      resolver.mockImplementation(() => { throw new Error("Unavailable"); });
    }
    const data = await fetchExternalGroupDiscovery(servers);
    expect({ ...data, failures: data.failures.sort() }).toEqual({
      availableGitHubOrgs: [],
      discordGuilds: [],
      rolesByServer: Object.fromEntries(servers.map(({ id }) => [id, []])),
      failures: ["Discord roles for Server A", "Discord roles for Server B", "Discord servers", "GitHub organizations"],
    });
  });

  it.each(["network", "HTTP"])("does not fan out requests after a %s failure", async (failure) => {
    if (failure === "network") mockFetch.mockRejectedValue(new Error("Network unavailable"));
    else mockFetch.mockResolvedValue(new Response("Unauthorized", { status: 401 }));
    const error = await fetchExternalGroupDiscovery(servers).catch((error: Error) => error);
    expect({ error, requests: mockFetch.mock.calls.length }).toEqual({ error: expect.any(Error), requests: 1 });
  });
});
