import { screen, waitFor, fireEvent } from "@testing-library/react";
import { vi, describe, it, expect, beforeEach } from "vitest";
import ExternalGroups from "@/pages/ExternalGroups";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

const GROUPS = [
  {
    id: btoa("Group:grp-1"),
    name: "Engineering",
    members: {
      nodes: [
        { id: "mem-1", person: { id: "per-1", displayName: "Alice", email: "alice@example.com" }, joinedAt: "2024-01-01" },
      ],
    },
  },
  {
    id: btoa("Group:grp-2"),
    name: "Design",
    members: { nodes: [] },
  },
];

function groupConnection(nodes = GROUPS) {
  return {
    edges: nodes.map((node, index) => ({ cursor: `cursor-${index}`, node })),
    pageInfo: { hasNextPage: false, endCursor: null },
  };
}

const GITHUB_TEAMS = [
  {
    id: "gh-team-1",
    name: "platform-team",
    org: "myorg",
    slug: "platform-team",
    createdAt: "2024-01-01",
    memberships: [{ id: "ms-1", groupId: "grp-1", externalGroupId: "gh-team-1", syncStatus: "HEALTHY" }],
  },
];

const DISCORD_SERVERS = [
  {
    id: "ds-1",
    name: "My Server",
    guildId: "guild-123",
    createdAt: "2024-01-01",
    memberships: [],
  },
];

const DISCORD_SERVER_ROLES = [
  {
    id: "ds-role-1",
    name: "Admin",
    roleId: "role-1",
    serverId: "ds-1",
    createdAt: "2024-01-01",
    memberships: [],
  },
];

function setupMocks() {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetExternalGroupsPage")) return Promise.resolve({
      hasTenantPermission: true,
      githubTeams: GITHUB_TEAMS,
      githubOrgs: [],
      discordServers: DISCORD_SERVERS,
      discordServerRoles: [],
      googleWorkspaces: [],
      groups: groupConnection(),
    });
    if (query.includes("GetAvailableGitHubOrgs")) return Promise.resolve({ availableGitHubOrgs: [] });
    if (query.includes("GetDiscordGuilds")) return Promise.resolve({ discordGuilds: [] });
    if (query.includes("GetDiscordRoles")) return Promise.resolve({ discordRoles: [] });
    if (query.includes("SyncExternalGroup")) return Promise.resolve({ syncAsset: { userErrors: [], syncJob: { id: "gh-team-1", status: "PENDING" } } });
    if (query.includes("SyncDiscordServer")) return Promise.resolve({ syncDiscordServer: { userErrors: [], syncJob: { id: "sync-1", status: "PENDING" } } });
    if (query.includes("CreateGitHubTeamMembership")) return Promise.resolve({
      createGitHubTeamMembership: { userErrors: [], gitHubTeamMembership: { id: "ms-new", groupId: "grp-2", externalGroupId: "gh-team-1", permission: "MEMBER", syncStatus: "PENDING" } },
    });
    if (query.includes("DeleteGitHubTeamMembership")) return Promise.resolve({ deleteGitHubTeamMembership: { userErrors: [] } });
    if (query.includes("CreateDiscordServerMembership")) return Promise.resolve({
      createDiscordServerMembership: { userErrors: [], discordServerMembership: { id: "ms-d1", groupId: "grp-1", externalGroupId: "ds-1", syncStatus: "PENDING" } },
    });
    return Promise.resolve({});
  });
}

beforeEach(() => {
  vi.clearAllMocks();
  setupMocks();
});

describe("ExternalGroups page", () => {
  it("renders the page header and Sync Providers button", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Sync Providers" })).toBeInTheDocument());
  });

  it("renders stat cards", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByRole("heading", { name: "External Groups" })).toBeInTheDocument());
    expect(screen.getByText("Connected Providers")).toBeInTheDocument();
    expect(screen.getByText("Mapped Relationships")).toBeInTheDocument();
  });

  it("renders a card for each registered GitHub team", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("platform-team")).toBeInTheDocument());
    expect(screen.getByText("GitHub Team")).toBeInTheDocument();
  });

  it("renders a card for each registered Discord server", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("My Server")).toBeInTheDocument());
    expect(screen.getByText("Discord")).toBeInTheDocument();
  });

  it("shows linked internal group pills on a card", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
  });

  it("shows View Users button on each registered card", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getAllByRole("button", { name: "View Users" }).length).toBeGreaterThan(0));
  });

  it("opens View Users modal with user list when button is clicked", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "View Users" }));

    // Click the first View Users button (GitHub team card — has grp-1 linked, Alice is a member)
    fireEvent.click(screen.getAllByRole("button", { name: "View Users" })[0]);

    await waitFor(() => expect(screen.getByText("Alice")).toBeInTheDocument());
    expect(screen.getByText("alice@example.com")).toBeInTheDocument();
  });

  it("shows 'No groups linked' message in View Users modal when no memberships exist", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "View Users" }));

    // Discord server card has no memberships → no linked groups
    const viewUsersButtons = screen.getAllByRole("button", { name: "View Users" });
    // Find the Discord server's button (second card in this test setup)
    fireEvent.click(viewUsersButtons[1]);

    await waitFor(() =>
      expect(screen.getByText("No internal groups linked — no users to show.")).toBeInTheDocument()
    );
  });

  it("closes View Users modal when ✕ is clicked", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "View Users" }));
    fireEvent.click(screen.getAllByRole("button", { name: "View Users" })[0]);

    await waitFor(() => screen.getByText("Alice"));
    // The modal's ✕ is the last close button; unlink ✕ buttons on pills are also present
    const closeButtons = screen.getAllByRole("button", { name: "✕" });
    fireEvent.click(closeButtons[closeButtons.length - 1]);

    expect(screen.queryByText("alice@example.com")).not.toBeInTheDocument();
  });

  it("shows + Add button for editors and opens group select inline", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "+ Add" }));

    // First "+ Add" is the group link on the GitHub team card
    fireEvent.click(screen.getAllByRole("button", { name: "+ Add" })[0]);
    const combos = screen.getAllByRole("combobox");
    expect(combos.length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "Link" })).toBeInTheDocument();
  });

  it("calls createGitHubTeamMembership when a group is linked", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "+ Add" }));

    // First "+ Add" is the group link on the GitHub team card
    fireEvent.click(screen.getAllByRole("button", { name: "+ Add" })[0]);

    // Select the "Design" group (grp-2, not already linked)
    const combos = screen.getAllByRole("combobox");
    fireEvent.change(combos[0], { target: { value: btoa("Group:grp-2") } });
    fireEvent.click(screen.getByRole("button", { name: "Link" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("CreateGitHubTeamMembership"),
        expect.objectContaining({
          input: expect.objectContaining({ externalGroupId: "gh-team-1", permission: "MEMBER" }),
        })
      )
    );
  });

  it("renders registered Discord roles as external group cards", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetExternalGroupsPage")) return Promise.resolve({
        hasTenantPermission: true,
        githubTeams: [],
        githubOrgs: [],
        discordServers: [],
        discordServerRoles: DISCORD_SERVER_ROLES,
        googleWorkspaces: [],
        groups: groupConnection(),
      });
      if (query.includes("GetDiscordGuilds")) return Promise.resolve({ discordGuilds: [] });
      return Promise.resolve({});
    });

    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("Admin")).toBeInTheDocument());
    expect(screen.getByText("Discord Role")).toBeInTheDocument();
  });

  it("opens the group link form when + Add is clicked on a Discord role card", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetExternalGroupsPage")) return Promise.resolve({
        hasTenantPermission: true,
        githubTeams: [],
        githubOrgs: [],
        discordServers: [],
        discordServerRoles: DISCORD_SERVER_ROLES,
        googleWorkspaces: [],
        groups: groupConnection(),
      });
      if (query.includes("GetDiscordGuilds")) return Promise.resolve({ discordGuilds: [] });
      return Promise.resolve({});
    });

    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("Admin")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "+ Add" }));

    expect(screen.getByRole("button", { name: "Link" })).toBeInTheDocument();
  });

  it("calls createDiscordServerRoleMembership when a group is linked to a Discord role", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetExternalGroupsPage")) return Promise.resolve({
        hasTenantPermission: true,
        githubTeams: [],
        githubOrgs: [],
        discordServers: [],
        discordServerRoles: DISCORD_SERVER_ROLES,
        googleWorkspaces: [],
        groups: groupConnection(),
      });
      if (query.includes("GetDiscordGuilds")) return Promise.resolve({ discordGuilds: [] });
      if (query.includes("CreateDiscordServerRoleMembership")) return Promise.resolve({
        createDiscordServerRoleMembership: {
          userErrors: [],
          discordServerRoleMembership: { id: "membership-1", groupId: "grp-1", externalGroupId: "ds-role-1", syncStatus: "PENDING" },
        },
      });
      return Promise.resolve({});
    });

    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByText("Admin")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "+ Add" }));

    const combo = screen.getByRole("combobox");
    fireEvent.change(combo, { target: { value: btoa("Group:grp-1") } });
    fireEvent.click(screen.getByRole("button", { name: "Link" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("CreateDiscordServerRoleMembership"),
        expect.objectContaining({
          input: expect.objectContaining({ externalGroupId: "ds-role-1", groupId: btoa("Group:grp-1") }),
        })
      )
    );
  });

  it("calls SyncExternalGroup when Sync button is clicked", async () => {
    renderWithProviders(<ExternalGroups />);
    await waitFor(() => screen.getAllByRole("button", { name: "Sync" }));

    fireEvent.click(screen.getAllByRole("button", { name: "Sync" })[0]);

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("SyncExternalGroup"),
        expect.objectContaining({ externalGroupId: "gh-team-1" })
      )
    );
  });

  it("Sync Providers button is disabled when no groups are registered", async () => {
    mockExecuteGraphQL.mockImplementation((query: string) => {
      if (query.includes("GetExternalGroupsPage")) return Promise.resolve({
        hasTenantPermission: true,
        githubTeams: [],
        githubOrgs: [],
        discordServers: [],
        googleWorkspaces: [],
        groups: groupConnection([]),
      });
      if (query.includes("GetAvailableGitHubOrgs")) return Promise.resolve({ availableGitHubOrgs: [] });
      if (query.includes("GetDiscordGuilds")) return Promise.resolve({ discordGuilds: [] });
      return Promise.resolve({});
    });

    renderWithProviders(<ExternalGroups />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Sync Providers" })).toBeDisabled());
  });
});
