import { screen, waitFor, fireEvent } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Provisioning from "@/pages/Provisioning";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

const ORG_TEAMS = [
  { id: "team-1", slug: "engineering", name: "Engineering", description: "Core engineering team" },
  { id: "team-2", slug: "design", name: "Design" },
];

const GITHUB_TEAM_ASSETS = [
  { id: "asset-1", name: "Engineering", org: "my-org", slug: "engineering", createdAt: "2024-01-01T00:00:00Z" },
];

function setupMocks({ isEditor = true } = {}) {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("HasTenantPermission"))
      return Promise.resolve({ hasTenantPermission: isEditor });
    if (query.includes("GetOrgTeams"))
      return Promise.resolve({ orgTeams: ORG_TEAMS, githubTeams: GITHUB_TEAM_ASSETS });
    if (query.includes("GetGitHubTeamAssets") || query.includes("githubTeams"))
      return Promise.resolve({ githubTeams: GITHUB_TEAM_ASSETS });
    if (query.includes("DirectImportTeam"))
      return Promise.resolve({ directImportTeam: { userErrors: [], group: { id: "grp-new", name: "Design", status: "ACTIVE" } } });
    return Promise.resolve({});
  });
}

beforeEach(() => { mockExecuteGraphQL.mockReset(); setupMocks(); });

describe("Provisioning page (Import)", () => {
  it("shows org teams after loading", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
    expect(screen.getByText("Design")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(2);
    expect(mockExecuteGraphQL.mock.calls[1][0]).toContain("GetGitHubTeams");
  });

  it("marks already-imported teams with an Imported badge", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => screen.getByText("Engineering"));
    expect(screen.getByText("Imported")).toBeInTheDocument();
  });

  it("shows checkbox only for unregistered teams", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => screen.getByText("Design"));
    const checkboxes = screen.getAllByRole("checkbox");
    expect(checkboxes).toHaveLength(1);
  });

  it("shows Import button after selecting a team", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => screen.getByText("Design"));
    const designCard = screen.getByText("Design").closest("[class*='rounded-2xl']")!;
    fireEvent.click(designCard);
    await waitFor(() =>
      expect(screen.getByText(/Import 1 team/)).toBeInTheDocument()
    );
  });

  it("opens import modal with group name pre-populated", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => screen.getByText("Design"));
    const designCard = screen.getByText("Design").closest("[class*='rounded-2xl']")!;
    fireEvent.click(designCard);
    await waitFor(() => screen.getByText(/Import 1 team/));
    fireEvent.click(screen.getByText(/Import 1 team/));
    expect(screen.getByDisplayValue("Design")).toBeInTheDocument();
  });

  it("calls directImportTeam on confirm", async () => {
    renderWithProviders(<Provisioning />);
    await waitFor(() => screen.getByText("Design"));
    const designCard = screen.getByText("Design").closest("[class*='rounded-2xl']")!;
    fireEvent.click(designCard);
    await waitFor(() => screen.getByText(/Import 1 team/));
    fireEvent.click(screen.getByText(/Import 1 team/));
    // Click the confirm button inside the modal (not the sticky button)
    const importButtons = screen.getAllByText(/Import 1 team/);
    fireEvent.click(importButtons[importButtons.length - 1]);
    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("DirectImportTeam"),
        expect.objectContaining({
          input: expect.objectContaining({ teamSlug: "design", groupName: "Design" }),
        })
      )
    );
  });

  it("shows no-permission message for non-editors", async () => {
    setupMocks({ isEditor: false });
    renderWithProviders(<Provisioning />);
    await waitFor(() => expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1));
    expect(screen.getByText(/GitHub Editor permissions/)).toBeInTheDocument();
    expect(mockExecuteGraphQL.mock.calls[0][0]).toContain("HasTenantPermission");
  });
});
