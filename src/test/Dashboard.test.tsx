import { screen, waitFor } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Dashboard from "@/pages/Dashboard";
import * as graphql from "@/lib/graphql";
import { parse, visit } from "graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

const GROUPS = [
  {
    id: "grp-1",
    name: "Engineering",
    status: "ACTIVE",
    members: { nodes: [{ id: "m1" }, { id: "m2" }] },
    externalAccesses: {
      nodes: [
        { id: "ms-1", externalGroup: { groupType: "GITHUB_TEAM", name: "eng-team" }, syncStatus: "HEALTHY" },
        { id: "ms-2", externalGroup: { groupType: "ASANA_PROJECT", name: "design-project" }, syncStatus: "HEALTHY" },
      ],
    },
  },
  {
    id: "grp-2",
    name: "Design",
    status: "ACTIVE",
    members: { nodes: [{ id: "m3" }] },
    externalAccesses: { nodes: [] },
  },
];

function groupConnection<T>(nodes: T[]) {
  return {
    edges: nodes.map((node, index) => ({ cursor: `cursor-${index}`, node })),
    pageInfo: { hasNextPage: false, endCursor: null },
  };
}

beforeEach(() => {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetDashboardSummary")) {
      return Promise.resolve({
        dashboardSummary: {
          groupCount: 2,
          memberCount: 5,
          connectedProviderCount: 1,
          connectedProviders: ["github"],
          syncHealth: "healthy",
          failedSyncCount: 0,
        },
      });
    }
    if (query.includes("GetDashboardGroups")) {
      return Promise.resolve({
        groups: groupConnection(GROUPS),
        githubTeams: [{ id: "gh-1" }],
        githubOrgs: [],
        discordServers: [],
        googleWorkspaces: [],
      });
    }
    return Promise.resolve({});
  });
});

describe("Dashboard", () => {
  it("loads group cards without requesting restricted person records", async () => {
    const fields: string[] = [];
    visit(parse(graphql.GET_DASHBOARD_GROUPS), { Field: (node) => { fields.push(node.name.value); } });
    expect(fields).not.toContain("person");
    expect(fields).not.toContain("email");
    expect(fields).not.toContain("displayName");
    renderWithProviders(<Dashboard />);
    await screen.findByText("Engineering");
    expect(screen.getByText("2 members · 2 external groups")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledWith(graphql.GET_DASHBOARD_GROUPS,
      expect.objectContaining({ first: graphql.GROUP_PAGE_SIZE, after: null }));
  });

  it("renders metric cards with data from API", async () => {
    renderWithProviders(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText("Permission Groups")).toBeInTheDocument();
    });

    expect(screen.getByText("Total Members")).toBeInTheDocument();
    expect(screen.getByText("Connected Providers")).toBeInTheDocument();
    expect(screen.getByText("Active groups")).toBeInTheDocument();
  });

  it("computes total member count across groups", async () => {
    renderWithProviders(<Dashboard />);
    await waitFor(() => expect(screen.getByText("5")).toBeInTheDocument());
  });

  it("shows connected provider names", async () => {
    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("GitHub")).toBeInTheDocument()
    );
  });

  it("recognizes Google as connected before any membership is mapped", async () => {
    mockExecuteGraphQL.mockImplementation(async (query) => query === graphql.GET_DASHBOARD_SUMMARY
      ? { dashboardSummary: { groupCount: 0, memberCount: 0, connectedProviderCount: 1, connectedProviders: ["google"], syncHealth: "unknown", failedSyncCount: 0 } }
      : { groups: groupConnection([]) });
    renderWithProviders(<Dashboard />);
    const card = (await screen.findByText("Connected Providers")).parentElement!;
    await waitFor(() => expect(card).toHaveTextContent("Google"));
    expect(card).toHaveTextContent("1");
    expect(screen.queryByText("None configured")).not.toBeInTheDocument();
  });

  it("shows active group cards when groups are loaded", async () => {
    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("Engineering")).toBeInTheDocument()
    );
    expect(screen.getByText("Design")).toBeInTheDocument();
  });

  it("shows placeholder subtitle when no providers configured", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetDashboardSummary")) {
        return Promise.resolve({
          dashboardSummary: {
            groupCount: 0,
            memberCount: 0,
            connectedProviderCount: 0,
            syncHealth: "unknown",
            failedSyncCount: 0,
          },
        });
      }
      if (query.includes("GetDashboardGroups")) {
        return Promise.resolve({
          groups: groupConnection([]),
          githubTeams: [],
          githubOrgs: [],
          discordServers: [],
          googleWorkspaces: [],
        });
      }
      return Promise.resolve({});
    });

    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("None configured")).toBeInTheDocument()
    );
  });
});
