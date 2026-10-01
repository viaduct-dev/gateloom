import { screen, waitFor } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Dashboard from "@/pages/Dashboard";
import * as graphql from "@/lib/graphql";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

vi.mock("@/contexts/ImpersonationContext", () => ({ useImpersonation: vi.fn() }));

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
  vi.mocked(useImpersonation).mockReturnValue({
    impersonation: null, isAdmin: true,
    startImpersonation: vi.fn(), stopImpersonation: vi.fn(),
  });
  mockExecuteGraphQL.mockReset();
  mockExecuteGraphQL.mockImplementation((query: string) => {
    const data = {};
    if (query.includes("GetDashboardSummary")) {
      Object.assign(data, {
        dashboardSummary: {
          groupCount: 2,
          memberCount: 5,
          connectedProviderCount: 1,
          syncHealth: "healthy",
          failedSyncCount: 0,
        },
      });
    }
    if (query.includes("GetGroupsWithSummary")) {
      Object.assign(data, {
        groups: groupConnection(GROUPS),
      });
    }
    if (query.includes("GetConnectedProviders")) {
      Object.assign(data, {
        githubTeams: [{ id: "gh-1" }],
        githubOrgs: [],
        discordServers: [],
        googleWorkspaces: [],
      });
    }
    return Promise.resolve(data);
  });
});

describe("Dashboard", () => {
  it("loads non-admin metrics without requesting admin-only provider fields", async () => {
    vi.mocked(useImpersonation).mockReturnValue({
      impersonation: null, isAdmin: false,
      startImpersonation: vi.fn(), stopImpersonation: vi.fn(),
    });
    renderWithProviders(<Dashboard />);
    await screen.findByText("Engineering");
    expect(screen.getByText("Configured providers")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).not.toMatch(/githubTeams|githubOrgs|discordServers|googleWorkspaces/);
  });

  it("renders metric cards with data from API", async () => {
    renderWithProviders(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText("Engineering")).toBeInTheDocument();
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

  it("shows active group cards when groups are loaded", async () => {
    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("Engineering")).toBeInTheDocument()
    );
    expect(screen.getByText("Design")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).toContain("GetConnectedProviders");
  });

  it("shows placeholder subtitle when no providers configured", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      const data = {};
      if (query.includes("GetDashboardSummary")) {
        Object.assign(data, {
          dashboardSummary: {
            groupCount: 0,
            memberCount: 0,
            connectedProviderCount: 0,
            syncHealth: "unknown",
            failedSyncCount: 0,
          },
        });
      }
      if (query.includes("GetGroupsWithSummary")) {
        Object.assign(data, {
          groups: groupConnection([]),
        });
      }
      if (query.includes("GetConnectedProviders")) {
        Object.assign(data, {
          githubTeams: [],
          githubOrgs: [],
          discordServers: [],
          googleWorkspaces: [],
        });
      }
      return Promise.resolve(data);
    });

    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("None configured")).toBeInTheDocument()
    );
  });
});
