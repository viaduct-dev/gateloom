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
    members: [{ id: "m1" }, { id: "m2" }],
    accessSummary: [
      { id: "ms-1", groupType: "GITHUB_TEAM", groupName: "eng-team", externalId: "org/eng-team", permission: "MEMBER", syncStatus: "HEALTHY" },
      { id: "ms-2", groupType: "ASANA_PROJECT", groupName: "design-project", externalId: "1234567890", permission: "MEMBER", syncStatus: "HEALTHY" },
    ],
  },
  {
    id: "grp-2",
    name: "Design",
    status: "ACTIVE",
    members: [{ id: "m3" }],
    accessSummary: [],
  },
];

beforeEach(() => {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetGroupsWithSummary")) {
      return Promise.resolve({ groups: GROUPS });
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
      expect(screen.getByText(/github.*asana/i)).toBeInTheDocument()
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
      if (query.includes("GetGroupsWithSummary")) return Promise.resolve({ groups: [] });
      return Promise.resolve({});
    });

    renderWithProviders(<Dashboard />);
    await waitFor(() =>
      expect(screen.getByText("None configured")).toBeInTheDocument()
    );
  });
});
