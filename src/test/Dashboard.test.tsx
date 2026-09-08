import { screen, waitFor } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Dashboard from "@/pages/Dashboard";
import * as graphql from "@/lib/graphql";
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

beforeEach(() => {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetGroupsWithSummary")) {
      return Promise.resolve({
        groups: { nodes: GROUPS },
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
    await waitFor(() => expect(screen.getByText("3")).toBeInTheDocument()); // 2 + 1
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
  });

  it("shows placeholder subtitle when no providers configured", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetGroupsWithSummary")) {
        return Promise.resolve({
          groups: { nodes: [] },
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
