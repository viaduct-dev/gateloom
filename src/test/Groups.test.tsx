import { screen, waitFor, fireEvent } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { vi, describe, it, expect, beforeEach } from "vitest";
import Groups from "@/pages/Groups";
import * as graphql from "@/lib/graphql";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

vi.mock("@/contexts/ImpersonationContext", () => ({
  useImpersonation: vi.fn(() => ({
    impersonation: null,
    isAdmin: true,
    startImpersonation: vi.fn(),
    stopImpersonation: vi.fn(),
  })),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

const GROUPS = [
  {
    id: "grp-1",
    name: "Engineering",
    description: "Eng team",
    status: "ACTIVE",
    createdAt: "2024-01-01",
    members: groupConnection([
        { id: "mem-1", person: { id: "per-1", displayName: "Alice", email: "alice@example.com" }, joinedAt: "2024-01-01" },
    ]),
    externalAccesses: groupConnection([
        {
          id: "mem-id-1",
          externalGroup: { id: "gh-1", groupType: "GITHUB_TEAM", name: "eng-team", externalId: "org/eng-team" },
          permission: "MEMBER",
          syncStatus: "HEALTHY",
        },
    ]),
  },
  {
    id: "grp-2",
    name: "Design",
    description: undefined,
    status: "ACTIVE",
    createdAt: "2024-01-02",
    members: groupConnection([]),
    externalAccesses: groupConnection([]),
  },
];

const PERSONS = [
  { id: "per-1", displayName: "Alice", email: "alice@example.com", authUserId: "u1" },
  { id: "per-2", displayName: "Bob", email: "bob@example.com", authUserId: "u2" },
];

const GITHUB_TEAMS = [
  { id: "gh-2", name: "Platform", org: "org", slug: "platform", createdAt: "2024-01-03" },
];

function groupConnection<T>(
  nodes: T[],
  pageInfo: { hasNextPage: boolean; endCursor: string | null } = {
    hasNextPage: false,
    endCursor: null,
  },
) {
  return {
    edges: nodes.map((node, index) => ({ cursor: `cursor-${index}`, node })),
    pageInfo,
  };
}

function setupMocks(groups = GROUPS) {
  mockExecuteGraphQL.mockImplementation((query: string, variables?: Record<string, unknown>) => {
    if (query.includes("GetGroupsWithSummary")) return Promise.resolve({
      groups: groupConnection(groups),
      persons: groupConnection(PERSONS),
      githubTeams: [],
      githubOrgs: [],
      discordServers: [],
      googleWorkspaces: [],
    });
    if (query.includes("GetPersons")) return Promise.resolve({ persons: groupConnection(PERSONS) });
    if (query.includes("GetGitHubTeams")) return Promise.resolve({ githubTeams: GITHUB_TEAMS, githubOrgs: [], discordServers: [] });
    if (query.includes("GetAsanaProjects")) return Promise.resolve({ asanaProjects: [] });
    if (query.includes("CreateGroupViaAccess")) return Promise.resolve({ createGroup: { userErrors: [], group: { id: "grp-new", name: "New", status: "ACTIVE", createdAt: "2024-01-03" } } });
    if (query.includes("AddGroupMemberViaAccess")) return Promise.resolve({ addGroupMember: { userErrors: [], groupMember: { id: "mem-2", person: { id: "per-2", displayName: "Bob", email: "bob@example.com" }, joinedAt: "2024-01-01" } } });
    if (query.includes("RemoveGroupMemberViaAccess")) return Promise.resolve({ removeGroupMember: { userErrors: [] } });
    if (query.includes("CreateGitHubTeamMembership")) {
      return Promise.resolve({
        createGitHubTeamMembership: {
          userErrors: [],
          gitHubTeamMembership: {
            id: "mem-id-2",
            groupId: (variables?.input as { groupId?: string } | undefined)?.groupId ?? "grp-1",
            externalGroupId: "gh-2",
            permission: "MEMBER",
            syncStatus: "PENDING",
          },
        },
      });
    }
    return Promise.resolve({});
  });
}

beforeEach(() => {
  vi.mocked(useImpersonation).mockReturnValue({
    impersonation: null,
    isAdmin: true,
    startImpersonation: vi.fn(),
    stopImpersonation: vi.fn(),
  });
  mockExecuteGraphQL.mockReset();
  setupMocks();
});

describe("Groups page", () => {
  it("does not request the admin-only person directory for non-admin users", async () => {
    vi.mocked(useImpersonation).mockReturnValue({
      impersonation: null,
      isAdmin: false,
      startImpersonation: vi.fn(),
      stopImpersonation: vi.fn(),
    });
    renderWithProviders(<Groups />);
    await screen.findByText("Engineering");
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).not.toContain("persons(");
  });

  it("renders group cards", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
    expect(screen.getByText("Design")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
  });

  it("loads the next group page with the returned cursor", async () => {
    const nextGroup = { ...GROUPS[1], id: "grp-3", name: "Operations" };
    mockExecuteGraphQL.mockImplementation((query: string, variables?: Record<string, unknown>) => {
      if (query.includes("GetGroupsWithSummary")) {
        const nextPage = variables?.after === "next-cursor";
        const groups = nextPage
          ? groupConnection([nextGroup])
          : {
              ...groupConnection(GROUPS),
              pageInfo: { hasNextPage: true, endCursor: "next-cursor" },
            };
        return Promise.resolve({
          groups,
          persons: groupConnection(PERSONS),
          githubTeams: [],
          githubOrgs: [],
          discordServers: [],
          googleWorkspaces: [],
        });
      }
      if (query.includes("GetPersons")) return Promise.resolve({ persons: groupConnection(PERSONS) });
      return Promise.resolve({});
    });

    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Load more groups" }));

    await waitFor(() => expect(screen.getByText("Operations")).toBeInTheDocument());
    const groupCalls = mockExecuteGraphQL.mock.calls.filter(([query]) => query.includes("GetGroupsWithSummary"));
    expect(Object.values(groupCalls[0][1] ?? {})).toContain(50);
    expect(groupCalls[0][0]).toContain("GetPersons");
    expect(groupCalls[1][1]).toEqual({ first: 50, after: "next-cursor", nestedFirst: 50 });
  });

  it("loads and merges caller-managed pages for nested members and external groups", async () => {
    const nextMember = {
      id: "mem-2",
      person: { id: "per-2", displayName: "Bob", email: "bob@example.com" },
      joinedAt: "2024-01-02",
    };
    const nextAccess = {
      id: "mem-id-2",
      externalGroup: {
        id: "gh-2",
        groupType: "GITHUB_TEAM",
        name: "platform-team",
        externalId: "org/platform-team",
      },
      permission: "MEMBER",
      syncStatus: "HEALTHY",
    };
    const pagedGroup = {
      ...GROUPS[0],
      members: groupConnection(
        GROUPS[0].members.edges.map(({ node }) => node),
        { hasNextPage: true, endCursor: "member-cursor" },
      ),
      externalAccesses: groupConnection(
        GROUPS[0].externalAccesses.edges.map(({ node }) => node),
        { hasNextPage: true, endCursor: "access-cursor" },
      ),
    };

    mockExecuteGraphQL.mockImplementation((query, variables) => {
      if (query.includes("GetGroupsWithSummary")) {
        return Promise.resolve({
          groups: groupConnection([pagedGroup, GROUPS[1]]),
          persons: groupConnection(PERSONS),
          githubTeams: [],
          githubOrgs: [],
          discordServers: [],
          googleWorkspaces: [],
        });
      }
      if (query.includes("GetPersons")) return Promise.resolve({ persons: groupConnection(PERSONS) });
      if (query.includes("GetGroupMembersPage")) {
        return Promise.resolve({
          group: {
            members: groupConnection([nextMember], { hasNextPage: false, endCursor: "member-cursor-2" }),
          },
        });
      }
      if (query.includes("GetGroupExternalAccessesPage")) {
        return Promise.resolve({
          group: {
            externalAccesses: groupConnection([nextAccess], { hasNextPage: false, endCursor: "access-cursor-2" }),
          },
        });
      }
      return Promise.resolve({});
    });

    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
    fireEvent.click(screen.getAllByText("Manage")[0]);

    await waitFor(() => expect(screen.getByText("Alice")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Load more members" }));
    await waitFor(() => expect(screen.getByText("Bob")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "Load more external groups" }));
    await waitFor(() => expect(screen.getByText("platform-team")).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Load more members" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load more external groups" })).not.toBeInTheDocument();

    expect(mockExecuteGraphQL).toHaveBeenCalledWith(
      expect.stringContaining("GetGroupMembersPage"),
      { id: "grp-1", first: 50, after: "member-cursor" },
    );
    expect(mockExecuteGraphQL).toHaveBeenCalledWith(
      expect.stringContaining("GetGroupExternalAccessesPage"),
      { id: "grp-1", first: 50, after: "access-cursor" },
    );
  });

  it("loads Manage's provider choices in one additional operation", async () => {
    renderWithProviders(<Groups />);
    await screen.findByText("Engineering");
    fireEvent.click(screen.getAllByText("Manage")[0]);
    await waitFor(() => expect(mockExecuteGraphQL).toHaveBeenCalledTimes(2));
    expect(mockExecuteGraphQL.mock.calls[1][0]).toMatch(/githubTeams/);
    expect(mockExecuteGraphQL.mock.calls[1][0]).toMatch(/githubOrgs/);
    expect(mockExecuteGraphQL.mock.calls[1][0]).toMatch(/discordServers/);
  });

  it("shows access grants on a group card", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("eng-team")).toBeInTheDocument());
    expect(screen.getByText("GitHub Team")).toBeInTheDocument();
    expect(screen.queryByText("MEMBER")).not.toBeInTheDocument();
  });

  it("shows 'No access grants' for groups with empty access summary", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("No access grants")).toBeInTheDocument());
  });

  it("shows member count on group card", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => expect(screen.getByText("1 member")).toBeInTheDocument());
    expect(screen.getByText("0 members")).toBeInTheDocument();
  });

  it("opens create group modal on button click", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getByText("+ Create Group"));
    expect(screen.getByPlaceholderText("Group name")).toBeInTheDocument();
  });

  it("submits create group mutation with name and description", async () => {
    const user = userEvent.setup();
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getByText("+ Create Group"));
    await user.type(screen.getByPlaceholderText("Group name"), "New Team");
    await user.type(screen.getByPlaceholderText("Description (optional)"), "A new team");
    fireEvent.click(screen.getByRole("button", { name: "Create" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("CreateGroupViaAccess"),
        expect.objectContaining({ name: "New Team", description: "A new team" })
      )
    );
  });

  it("disables create button when name is empty", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getByText("+ Create Group"));
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();
  });

  it("opens manage modal on Manage button click and shows members section", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    const manageButtons = screen.getAllByText("Manage");
    fireEvent.click(manageButtons[0]);

    await waitFor(() => expect(screen.getByText("Alice")).toBeInTheDocument());
    expect(screen.getByText("Members")).toBeInTheDocument();
    expect(screen.getByText("External Groups")).toBeInTheDocument();
  });

  it("calls removeGroupMember mutation when Remove is clicked", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getAllByText("Manage")[0]);
    await waitFor(() => screen.getByText("Alice"));
    fireEvent.click(screen.getByText("Remove"));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("RemoveGroupMemberViaAccess"),
        expect.objectContaining({ groupId: "grp-1", personId: "per-1" })
      )
    );
  });

  it("shows available persons to add in select (excludes existing members)", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getAllByText("Manage")[0]);
    await waitFor(() => screen.getByText("Select person to add…"));

    const personSelect = screen.getByRole("combobox");
    expect(personSelect).toHaveTextContent("Bob");
    expect(personSelect).not.toHaveTextContent("Alice");
  });

  it("adds an external group without showing a permission selector", async () => {
    renderWithProviders(<Groups />);
    await waitFor(() => screen.getByText("Engineering"));

    fireEvent.click(screen.getAllByText("Manage")[0]);
    await waitFor(() => screen.getByText("External Groups"));
    fireEvent.click(screen.getByRole("button", { name: "+ Add External Group" }));

    expect(screen.queryByText("Permission")).not.toBeInTheDocument();

    await waitFor(() => expect(screen.getByText("Platform")).toBeInTheDocument());
    const selects = screen.getAllByRole("combobox");
    fireEvent.change(selects[2], { target: { value: "gh-2" } });
    fireEvent.click(screen.getByRole("button", { name: "Add External Group" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("CreateGitHubTeamMembership"),
        expect.objectContaining({
          input: expect.objectContaining({
            groupId: "grp-1",
            externalGroupId: "gh-2",
            permission: "MEMBER",
          }),
        })
      )
    );
  });
});
