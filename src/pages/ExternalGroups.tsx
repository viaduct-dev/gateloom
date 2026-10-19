import { BACKEND_URL } from "@/lib/backend-url";
import { useState } from "react";
import GoogleGroupsPanel from "@/components/GoogleGroupsPanel";
import { providerLabel } from "@/lib/provider-label";
import { syncHealthPollInterval, type SyncHealth } from "@/lib/sync-health";
import { useInfiniteQuery, useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  connectionNodes,
  executeGraphQL,
  GROUP_PAGE_SIZE,
  type Connection,
  type PageInfo,
  PermissionError,
  GET_EXTERNAL_GROUPS_PAGE,
  GET_EXTERNAL_GROUPS_PERMISSIONS,
  GET_EXTERNAL_GITHUB_GROUPS,
  GET_EXTERNAL_DISCORD_GROUPS,
  GET_EXTERNAL_GOOGLE_WORKSPACES,
  GET_DASHBOARD_SUMMARY,
  GET_GROUP_MEMBERS_PAGE,
  GET_AVAILABLE_GITHUB_ORGS,
  REGISTER_GITHUB_TEAM,
  REGISTER_GITHUB_ORG,
  CREATE_GITHUB_TEAM_MEMBERSHIP,
  DELETE_GITHUB_TEAM_MEMBERSHIP,
  CREATE_GITHUB_ORG_MEMBERSHIP,
  DELETE_GITHUB_ORG_MEMBERSHIP,
  SYNC_EXTERNAL_GROUP,
  GET_DISCORD_GUILDS,
  GET_DISCORD_ROLES_FOR_SERVER,
  CREATE_DISCORD_SERVER_MEMBERSHIP,
  DELETE_DISCORD_SERVER_MEMBERSHIP,
  SYNC_DISCORD_SERVER,
  REGISTER_DISCORD_SERVER,
  REGISTER_DISCORD_SERVER_ROLE,
  UNREGISTER_DISCORD_SERVER_ROLE,
  CREATE_DISCORD_SERVER_ROLE_MEMBERSHIP,
  DELETE_DISCORD_SERVER_ROLE_MEMBERSHIP,
  CREATE_GOOGLE_WORKSPACE_MEMBERSHIP,
  DELETE_GOOGLE_WORKSPACE_MEMBERSHIP,
  SYNC_GOOGLE_WORKSPACE,
} from "@/lib/graphql";


interface Membership {
  id: string;
  groupId: string;
  externalGroupId: string;
  syncStatus: string;
  permission?: string;
}

interface GitHubTeam {
  id: string;
  name: string;
  org: string;
  slug: string;
  createdAt: string;
  memberships: Membership[];
}

interface GitHubOrg {
  id: string;
  name: string;
  org: string;
  createdAt: string;
  memberships: Membership[];
}

interface DiscordServer {
  id: string;
  name: string;
  guildId: string;
  createdAt: string;
  memberships?: Membership[];
}

interface DiscordServerRole {
  id: string;
  name: string;
  roleId: string;
  serverId: string;
  createdAt: string;
  memberships?: Membership[];
}

interface GoogleWorkspace {
  id: string;
  name: string;
  domain: string;
  createdAt: string;
  memberships: Membership[];
}

interface OrgTeam {
  id: string;
  slug: string;
  name: string;
  description?: string;
}

interface AvailableGitHubOrg {
  org: string;
  teams: OrgTeam[];
}

interface GroupMember {
  id: string;
  person: { id: string; displayName: string; email: string };
  joinedAt: string;
}

interface Group {
  id: string;
  name: string;
  members?: GroupMember[];
  membersPageInfo: PageInfo;
}

interface GroupResponse extends Omit<Group, "members"> {
  members?: Connection<GroupMember>;
}

interface ExternalGroupsPageData {
  groups: Connection<GroupResponse>;
}

const githubEndpoint = `${BACKEND_URL}/graphql/github`;
const discordEndpoint = `${BACKEND_URL}/graphql/discord`;
const googleEndpoint = `${BACKEND_URL}/graphql/google`;
const retryQuery = (count: number, error: Error) => count < 3 && !(error instanceof PermissionError);

function membershipPollInterval(groups: { memberships?: Membership[] }[] = []) {
  return groups.some((group) => group.memberships?.some((m) =>
    m.syncStatus === "PENDING" || m.syncStatus === "RUNNING")) ? 3000 : false;
}

const SYNC_STATUS_LABELS: Record<string, string> = {
  HEALTHY: "Synced",
  PENDING: "Sync running",
  RUNNING: "Sync running",
  DEGRADED: "Sync degraded",
  FAILED: "Sync failed",
};

const SYNC_STATUS_COLORS: Record<string, string> = {
  HEALTHY: "bg-emerald-500/10 text-emerald-400",
  PENDING: "bg-yellow-500/10 text-yellow-400",
  RUNNING: "bg-yellow-500/10 text-yellow-400",
  DEGRADED: "bg-orange-500/10 text-orange-400",
  FAILED: "bg-red-500/10 text-red-400",
};

const PROVIDER_BADGE_COLORS: Record<string, string> = {
  "GitHub": "bg-slate-700 text-slate-200",
  "GitHub Org": "bg-slate-700 text-slate-200",
  "GitHub Team": "bg-slate-700 text-slate-200",
  "Discord": "bg-indigo-900/60 text-indigo-300",
  "Discord Role": "bg-indigo-800/60 text-indigo-200",
  "Google": "bg-blue-900/40 text-blue-300",
  "Google Workspace": "bg-blue-900/40 text-blue-300",
};

export default function ExternalGroups() {
  const queryClient = useQueryClient();
  const { data: summaryData, isLoading: loadingSummary } = useQuery({
    queryKey: ["dashboardSummary"],
    queryFn: () => executeGraphQL<{
      dashboardSummary: { connectedProviders: string[]; connectedProviderCount: number; externalGroupCount: number; mappedRelationshipCount: number; syncHealth: SyncHealth };
    }>(GET_DASHBOARD_SUMMARY),
    refetchInterval: (query) => syncHealthPollInterval(
      query.state.data?.dashboardSummary?.syncHealth, query.state.status === "error",
    ),
  });
  const summary = summaryData?.dashboardSummary;
  const [viewUsersCard, setViewUsersCard] = useState<{ name: string; groupIds: string[] } | null>(null);
  const [additionalMembers, setAdditionalMembers] = useState<Record<string, GroupMember[]>>({});
  const [nestedMemberPageInfo, setNestedMemberPageInfo] = useState<Record<string, PageInfo>>({});
  const [loadingMembersFor, setLoadingMembersFor] = useState<string | null>(null);

  const permissionsQuery = useQuery({
    queryKey: ["externalGroupsPage", "permissions"],
    queryFn: () => executeGraphQL<{ canViewMembers: boolean }>(GET_EXTERNAL_GROUPS_PERMISSIONS),
    retry: retryQuery,
  });
  const canViewMembers = permissionsQuery.data?.canViewMembers ?? false;
  const externalGroupsQuery = useInfiniteQuery({
    queryKey: ["externalGroupsPage", "groups", canViewMembers],
    queryFn: ({ pageParam }) => executeGraphQL<ExternalGroupsPageData>(GET_EXTERNAL_GROUPS_PAGE, {
      first: GROUP_PAGE_SIZE,
      after: pageParam,
      nestedFirst: GROUP_PAGE_SIZE,
      includeMembers: canViewMembers,
    }),
    enabled: permissionsQuery.isSuccess,
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.groups.pageInfo.hasNextPage
        ? lastPage.groups.pageInfo.endCursor ?? undefined
        : undefined,
    retry: retryQuery,
  });
  const githubQuery = useQuery({
    queryKey: ["externalGroupsPage", "github"],
    queryFn: () => executeGraphQL<{ canManage: boolean; githubTeams: GitHubTeam[]; githubOrgs: GitHubOrg[] }>(
      GET_EXTERNAL_GITHUB_GROUPS, undefined, githubEndpoint),
    retry: retryQuery,
    refetchInterval: (query) => membershipPollInterval([
      ...(query.state.data?.githubTeams ?? []), ...(query.state.data?.githubOrgs ?? []),
    ]),
  });
  const discordQuery = useQuery({
    queryKey: ["externalGroupsPage", "discord"],
    queryFn: () => executeGraphQL<{ canManage: boolean; discordServers: DiscordServer[]; discordServerRoles: DiscordServerRole[] }>(
      GET_EXTERNAL_DISCORD_GROUPS, undefined, discordEndpoint),
    retry: retryQuery,
    refetchInterval: (query) => membershipPollInterval([
      ...(query.state.data?.discordServers ?? []), ...(query.state.data?.discordServerRoles ?? []),
    ]),
  });
  const googleQuery = useQuery({
    queryKey: ["externalGroupsPage", "google"],
    queryFn: () => executeGraphQL<{ canManage: boolean; googleWorkspaces: GoogleWorkspace[] }>(
      GET_EXTERNAL_GOOGLE_WORKSPACES, undefined, googleEndpoint),
    retry: retryQuery,
    refetchInterval: (query) => membershipPollInterval(query.state.data?.googleWorkspaces),
  });
  const canManageGitHub = githubQuery.data?.canManage ?? false;
  const canManageDiscord = discordQuery.data?.canManage ?? false;
  const canManageGoogle = googleQuery.data?.canManage ?? false;
  const isEditor = canManageGitHub || canManageDiscord || canManageGoogle;
  const isLoading = permissionsQuery.isLoading || externalGroupsQuery.isLoading ||
    githubQuery.isLoading || discordQuery.isLoading || googleQuery.isLoading;

  // Lazy external-API queries — only fetch once editor status is known
  const { data: availableOrgsData, isLoading: loadingAvailableOrgs, error: availableOrgsDataError } = useQuery({
    queryKey: ["availableGitHubOrgs"],
    queryFn: () => executeGraphQL<{ availableGitHubOrgs: AvailableGitHubOrg[] }>(GET_AVAILABLE_GITHUB_ORGS, undefined, githubEndpoint),
    enabled: canManageGitHub,
    staleTime: 5 * 60 * 1000,
    refetchOnWindowFocus: false,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: discordGuildsData, isLoading: loadingDiscordGuilds, error: discordGuildsError } = useQuery({
    queryKey: ["discordGuilds"],
    queryFn: () => executeGraphQL<{ discordGuilds: DiscordServer[] }>(GET_DISCORD_GUILDS, undefined, discordEndpoint),
    enabled: canManageDiscord,
    staleTime: 60 * 60 * 1000,
    refetchInterval: false,
    refetchOnWindowFocus: false,
  });

  const invalidatePage = () => queryClient.invalidateQueries({ queryKey: ["externalGroupsPage"] });

  // GitHub mutations
  const registerGitHubTeam = useMutation({
    mutationFn: (vars: { slug: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_TEAM, { input: vars }, githubEndpoint),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHub = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }, githubEndpoint),
    onSuccess: () => {
      const poll = (remaining: number) => {
        invalidatePage();
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGitHubMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GITHUB_TEAM_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }, githubEndpoint),
    onSuccess: invalidatePage,
  });

  const deleteGitHubMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_TEAM_MEMBERSHIP, { input: { id: membershipId } }, githubEndpoint),
    onSuccess: invalidatePage,
  });

  const registerGitHubOrg = useMutation({
    mutationFn: (vars: { org: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_ORG, { input: vars }, githubEndpoint),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHubOrg = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }, githubEndpoint),
    onSuccess: () => {
      const poll = (remaining: number) => {
        invalidatePage();
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGitHubOrgMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GITHUB_ORG_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }, githubEndpoint),
    onSuccess: invalidatePage,
  });

  const deleteGitHubOrgMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_ORG_MEMBERSHIP, { input: { membershipId } }, githubEndpoint),
    onSuccess: invalidatePage,
  });

  // Discord mutations
  const registerDiscordServer = useMutation({
    mutationFn: (vars: { guildId: string; name: string }) =>
      executeGraphQL(REGISTER_DISCORD_SERVER, { input: vars }, discordEndpoint),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["discordGuilds"] });
    },
  });

  const syncDiscord = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_DISCORD_SERVER, { externalGroupId }, discordEndpoint),
    onSuccess: () => {
      const poll = (remaining: number) => {
        invalidatePage();
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createDiscordMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_DISCORD_SERVER_MEMBERSHIP, { input: vars }, discordEndpoint),
    onSuccess: invalidatePage,
  });

  const deleteDiscordMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_DISCORD_SERVER_MEMBERSHIP, { input: { membershipId } }, discordEndpoint),
    onSuccess: invalidatePage,
  });

  const registerDiscordServerRole = useMutation({
    mutationFn: (vars: { serverId: string; roleId: string; name: string }) =>
      executeGraphQL(REGISTER_DISCORD_SERVER_ROLE, { input: vars }, discordEndpoint),
    onSuccess: (_, vars) => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["discordRolesForServer", vars.serverId] });
    },
  });

  const unregisterDiscordServerRole = useMutation({
    mutationFn: (id: string) =>
      executeGraphQL(UNREGISTER_DISCORD_SERVER_ROLE, { id }, discordEndpoint),
    onSuccess: (_, vars) => {
      invalidatePage();
      // The role is gone — also refresh the per-server unregistered roles list
      const role = discordServerRoles.find((r) => r.id === vars);
      if (role) queryClient.invalidateQueries({ queryKey: ["discordRolesForServer", role.serverId] });
    },
  });

  const createDiscordServerRoleMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_DISCORD_SERVER_ROLE_MEMBERSHIP, { input: vars }, discordEndpoint),
    onSuccess: invalidatePage,
  });

  const deleteDiscordServerRoleMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_DISCORD_SERVER_ROLE_MEMBERSHIP, { input: { membershipId } }, discordEndpoint),
    onSuccess: invalidatePage,
  });

  // Google mutations
  const syncGoogle = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_GOOGLE_WORKSPACE, { externalGroupId }, googleEndpoint),
    onSuccess: () => {
      const poll = (remaining: number) => {
        invalidatePage();
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGoogleMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: vars }, googleEndpoint),
    onSuccess: invalidatePage,
  });

  const deleteGoogleMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: { membershipId } }, googleEndpoint),
    onSuccess: invalidatePage,
  });

  const registeredTeams = githubQuery.data?.githubTeams ?? [];
  const registeredOrgs = githubQuery.data?.githubOrgs ?? [];
  const registeredSlugs = new Set(registeredTeams.map((t) => t.slug));
  const availableOrgs = availableOrgsData?.availableGitHubOrgs ?? [];
  const discordServers = discordQuery.data?.discordServers ?? [];
  const discordServerRoles = discordQuery.data?.discordServerRoles ?? [];
  const discordGuilds = discordGuildsData?.discordGuilds ?? [];
  const googleWorkspaces = googleQuery.data?.googleWorkspaces ?? [];
  const groups = (externalGroupsQuery.data?.pages.flatMap((page) => connectionNodes(page.groups)) ?? []).map((group) => {
    const extra = additionalMembers[group.id] ?? [];
    const members = Array.from(
      new Map([...connectionNodes(group.members), ...extra].map((member) => [member.id, member])).values(),
    );
    return {
      ...group,
      members,
      membersPageInfo: nestedMemberPageInfo[group.id] ?? group.members?.pageInfo ?? {
        hasNextPage: false,
        endCursor: null,
      },
    };
  });

  const loadMoreMembers = async (group: Group) => {
    if (!canViewMembers || !group.membersPageInfo.hasNextPage || loadingMembersFor === group.id) return;
    setLoadingMembersFor(group.id);
    try {
      const data = await executeGraphQL<{
        group: { members: Connection<GroupMember> } | null;
      }>(GET_GROUP_MEMBERS_PAGE, {
        id: group.id,
        first: GROUP_PAGE_SIZE,
        after: group.membersPageInfo.endCursor,
      });
      const page = data.group?.members;
      if (!page) return;
      setAdditionalMembers((current) => ({
        ...current,
        [group.id]: Array.from(
          new Map([...(current[group.id] ?? []), ...connectionNodes(page)].map((member) => [member.id, member])).values(),
        ),
      }));
      setNestedMemberPageInfo((current) => ({ ...current, [group.id]: page.pageInfo }));
    } finally {
      setLoadingMembersFor(null);
    }
  };

  // Stats
  const allRegisteredCount = summary?.externalGroupCount ??
    registeredTeams.length + registeredOrgs.length + discordServers.length + discordServerRoles.length + googleWorkspaces.length;
  const connectedProviders = summary?.connectedProviders?.map(providerLabel) ?? [
    registeredTeams.length + registeredOrgs.length > 0 ? "GitHub" : null,
    discordServers.length > 0 ? "Discord" : null,
    googleWorkspaces.length > 0 ? "Google" : null,
  ].filter(Boolean) as string[];
  const mappedRelationships = summary?.mappedRelationshipCount ?? (
    [...registeredTeams, ...registeredOrgs].reduce((n, g) => n + g.memberships.length, 0) +
    discordServers.reduce((n, s) => n + (s.memberships?.length ?? 0), 0) +
    discordServerRoles.reduce((n, r) => n + (r.memberships?.length ?? 0), 0) +
    googleWorkspaces.reduce((n, w) => n + w.memberships.length, 0));

  const syncAll = () => {
    if (canManageGitHub) {
      registeredTeams.forEach((t) => syncGitHub.mutate(t.id));
      registeredOrgs.forEach((o) => syncGitHubOrg.mutate(o.id));
    }
    if (canManageDiscord) discordServers.forEach((s) => syncDiscord.mutate(s.id));
    if (canManageGoogle) googleWorkspaces.forEach((w) => syncGoogle.mutate(w.id));
  };

  // Build registered cards and unregistered items
  type CardProps = {
    key: string;
    provider: string;
    name: string;
    description: string;
    memberships: Membership[];
    onSync?: () => void;
    syncing: boolean;
    onAddGroup: (groupId: string) => void;
    onRemoveMembership: (id: string) => void;
    onViewUsers: () => void;
    canManage: boolean;
  };

  type UnregisteredProps = {
    key: string;
    provider: string;
    name: string;
    description: string;
    onRegister: () => void;
    registering: boolean;
    isImport?: boolean;
  };

  const registeredCards: CardProps[] = [];
  const unregisteredItems: UnregisteredProps[] = [];

  if (canManageGitHub && availableOrgs.length > 0) {
    availableOrgs.forEach((availOrg) => {
      const registeredOrg = registeredOrgs.find((o) => o.org === availOrg.org);

      if (registeredOrg) {
        registeredCards.push({
          canManage: canManageGitHub,
          key: `org-${registeredOrg.id}`,
          provider: "GitHub Org",
          name: registeredOrg.name,
          description: registeredOrg.org,
          memberships: registeredOrg.memberships,
          onSync: () => syncGitHubOrg.mutate(registeredOrg.id),
          syncing: registeredOrg.memberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
          onAddGroup: (groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: registeredOrg.id }),
          onRemoveMembership: (id) => deleteGitHubOrgMembership.mutate(id),
          onViewUsers: () => setViewUsersCard({ name: registeredOrg.name, groupIds: registeredOrg.memberships.map((m) => m.groupId) }),
        });
      } else {
        unregisteredItems.push({
          key: `unregistered-org-${availOrg.org}`,
          provider: "GitHub Org",
          name: availOrg.org,
          description: "GitHub organization",
          onRegister: () => registerGitHubOrg.mutate({ org: availOrg.org, name: availOrg.org }),
          registering: registerGitHubOrg.isPending,
        });
      }

      registeredTeams
        .filter((t) => t.org === availOrg.org)
        .forEach((team) => {
          registeredCards.push({
            canManage: canManageGitHub,
            key: `team-${team.id}`,
            provider: "GitHub Team",
            name: team.name,
            description: `@${team.slug}`,
            memberships: team.memberships,
            onSync: () => syncGitHub.mutate(team.id),
            syncing: team.memberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
            onAddGroup: (groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id }),
            onRemoveMembership: (id) => deleteGitHubMembership.mutate(id),
            onViewUsers: () => setViewUsersCard({ name: team.name, groupIds: team.memberships.map((m) => m.groupId) }),
          });
        });

      availOrg.teams
        .filter((t) => !registeredSlugs.has(t.slug))
        .forEach((team) => {
          unregisteredItems.push({
            key: `unregistered-team-${team.id}`,
            provider: "GitHub Team",
            name: team.name,
            description: `@${team.slug}${team.description ? ` · ${team.description}` : ""}`,
            onRegister: () => registerGitHubTeam.mutate({ slug: team.slug, name: team.name }),
            registering: registerGitHubTeam.isPending,
            isImport: false,
          });
        });
    });
  } else {
    registeredOrgs.forEach((org) => {
      registeredCards.push({
        canManage: canManageGitHub,
        key: `org-${org.id}`,
        provider: "GitHub Org",
        name: org.name,
        description: org.org,
        memberships: org.memberships,
        onSync: () => syncGitHubOrg.mutate(org.id),
        syncing: org.memberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
        onAddGroup: (groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: org.id }),
        onRemoveMembership: (id) => deleteGitHubOrgMembership.mutate(id),
        onViewUsers: () => setViewUsersCard({ name: org.name, groupIds: org.memberships.map((m) => m.groupId) }),
      });
    });
    registeredTeams.forEach((team) => {
      registeredCards.push({
        canManage: canManageGitHub,
        key: `team-${team.id}`,
        provider: "GitHub Team",
        name: team.name,
        description: `@${team.slug} · ${team.org}`,
        memberships: team.memberships,
        onSync: () => syncGitHub.mutate(team.id),
        syncing: syncGitHub.isPending,
        onAddGroup: (groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id }),
        onRemoveMembership: (id) => deleteGitHubMembership.mutate(id),
        onViewUsers: () => setViewUsersCard({ name: team.name, groupIds: team.memberships.map((m) => m.groupId) }),
      });
    });
  }

  discordServers.forEach((server) => {
    registeredCards.push({
      canManage: canManageDiscord,
      key: `discord-${server.id}`,
      provider: "Discord",
      name: server.name,
      description: `Guild ID: ${server.guildId}`,
      memberships: server.memberships ?? [],
      onSync: () => syncDiscord.mutate(server.id),
      syncing: (server.memberships ?? []).some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
      onAddGroup: (groupId) => createDiscordMembership.mutate({ groupId, externalGroupId: server.id }),
      onRemoveMembership: (id) => deleteDiscordMembership.mutate(id),
      onViewUsers: () => setViewUsersCard({ name: server.name, groupIds: (server.memberships ?? []).map((m) => m.groupId) }),
    });
  });

  discordServerRoles.forEach((role) => {
    registeredCards.push({
      canManage: canManageDiscord,
      key: `discord-role-${role.id}`,
      provider: "Discord Role",
      name: role.name,
      description: `Role ID: ${role.roleId}`,
      memberships: role.memberships ?? [],
      syncing: false,
      onAddGroup: (groupId) => createDiscordServerRoleMembership.mutate({ groupId, externalGroupId: role.id }),
      onRemoveMembership: (id) => deleteDiscordServerRoleMembership.mutate(id),
      onViewUsers: () => setViewUsersCard({ name: role.name, groupIds: (role.memberships ?? []).map((m) => m.groupId) }),
    });
  });

  if (canManageDiscord && !loadingDiscordGuilds) {
    discordGuilds.forEach((guild) => {
      unregisteredItems.push({
        key: `unregistered-discord-${guild.guildId}`,
        provider: "Discord",
        name: guild.name,
        description: `Guild ID: ${guild.guildId}`,
        onRegister: () => registerDiscordServer.mutate({ guildId: guild.guildId, name: guild.name }),
        registering: registerDiscordServer.isPending,
      });
    });
  }

  googleWorkspaces.forEach((workspace) => {
    registeredCards.push({
      canManage: canManageGoogle,
      key: `google-${workspace.id}`,
      provider: "Google Workspace",
      name: workspace.name,
      description: workspace.domain,
      memberships: workspace.memberships,
      onSync: () => syncGoogle.mutate(workspace.id),
      syncing: workspace.memberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
      onAddGroup: (groupId) => createGoogleMembership.mutate({ groupId, externalGroupId: workspace.id }),
      onRemoveMembership: (id) => deleteGoogleMembership.mutate(id),
      onViewUsers: () => setViewUsersCard({ name: workspace.name, groupIds: workspace.memberships.map((m) => m.groupId) }),
    });
  });

  const queryErrors: [string, Error | null][] = [
    ["Groups", permissionsQuery.error ?? externalGroupsQuery.error],
    ["GitHub", githubQuery.error ?? availableOrgsDataError],
    ["Discord", discordQuery.error ?? discordGuildsError],
    ["Google Workspace", googleQuery.error],
  ];

  return (
    <div className="space-y-8">
      {/* Header */}
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <div className="flex items-start justify-between">
          <div>
            <h2 className="text-3xl font-bold">External Groups</h2>
            <p className="mt-2 text-slate-400">
              Map provider-specific groups to internal Gateloom groups.
            </p>
          </div>
          {isEditor && (
            <button
              onClick={syncAll}
              disabled={allRegisteredCount === 0}
              className="rounded-2xl bg-blue-600 px-5 py-3 font-medium text-white transition hover:bg-blue-500 disabled:opacity-40"
            >
              Sync Providers
            </button>
          )}
        </div>
      </div>

      {/* Stats */}
      <div className="grid gap-5 md:grid-cols-3">
        <StatCard
          title="External Groups"
          value={loadingSummary ? "…" : String(allRegisteredCount)}
        />
        <StatCard
          title="Connected Providers"
          value={loadingSummary ? "…" : String(summary?.connectedProviderCount ?? connectedProviders.length)}
          subtitle={connectedProviders.join(", ")}
        />
        <StatCard
          title="Mapped Relationships"
          value={loadingSummary ? "…" : String(mappedRelationships)}
        />
      </div>

      {queryErrors.map(([provider, error]) => error && (
        <p key={provider} role="alert" className="text-sm text-red-400">
          {provider}: {error.message}
        </p>
      ))}

      <GoogleGroupsPanel />

      {/* Registered groups — card grid */}
      {registeredCards.length > 0 && (
        <div className="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
          {registeredCards.map((card) => (
            <ExternalGroupCard
              key={card.key}
              provider={card.provider}
              name={card.name}
              description={card.description}
              memberships={card.memberships}
              groups={groups}
              onSync={card.onSync}
              syncing={card.syncing ?? false}
              onAddGroup={card.onAddGroup}
              onRemoveMembership={card.onRemoveMembership}
              onViewUsers={card.onViewUsers}
              isEditor={card.canManage}
            />
          ))}
        </div>
      )}

      {externalGroupsQuery.hasNextPage && (
        <div className="flex justify-center">
          <button
            onClick={() => externalGroupsQuery.fetchNextPage()}
            disabled={externalGroupsQuery.isFetchingNextPage}
            className="rounded-xl border border-slate-700 px-4 py-2 text-sm text-slate-300 transition hover:bg-slate-900 disabled:opacity-50"
          >
            {externalGroupsQuery.isFetchingNextPage ? "Loading more groups…" : "Load more groups"}
          </button>
        </div>
      )}

      {/* Available to register */}
      {isEditor && (unregisteredItems.length > 0 || discordServers.length > 0) && (
        <div className="space-y-3">
          <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
            Available to Register
          </p>
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {canManageDiscord && discordServers.map((server) => (
              <DiscordRolesLoader
                key={`roles-${server.id}`}
                serverId={server.id}
                serverName={server.name}
                isEditor={canManageDiscord}
                onRegister={(roleId, name) =>
                  registerDiscordServerRole.mutate({ serverId: server.id, roleId, name })
                }
                registering={registerDiscordServerRole.isPending}
              />
            ))}
            {unregisteredItems.map((item) => (
              <div
                key={item.key}
                className="flex items-center justify-between rounded-3xl border border-dashed border-slate-700 bg-slate-950/50 px-5 py-4"
              >
                <div>
                  <div className="flex items-center gap-2">
                    <span className={`rounded-full px-3 py-1 text-sm font-medium ${PROVIDER_BADGE_COLORS[item.provider] ?? "bg-slate-800 text-slate-300"}`}>
                      {item.provider}
                    </span>
                  </div>
                  <div className="mt-2 font-medium text-slate-300">{item.name}</div>
                  <div className="mt-0.5 text-sm text-slate-500">{item.description}</div>
                </div>
                <button
                  onClick={item.onRegister}
                  disabled={item.registering}
                  className="ml-4 shrink-0 rounded-lg border border-slate-700 px-3 py-1.5 text-sm text-slate-300 transition hover:border-blue-500 hover:text-white disabled:opacity-50"
                >
                  {item.isImport ? "Import" : "Register"}
                </button>
              </div>
            ))}
          </div>
        </div>
      )}

      {!isLoading && allRegisteredCount === 0 && unregisteredItems.length === 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-8 text-center text-slate-500">
          No external groups registered yet.
        </div>
      )}

      {/* View Users modal */}
      {viewUsersCard && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[600px] max-h-[80vh] flex flex-col rounded-3xl border border-slate-800 bg-slate-950 p-8 text-white">
            <div className="mb-1 flex items-center justify-between">
              <h2 className="text-2xl font-bold">{viewUsersCard.name}</h2>
              <button onClick={() => setViewUsersCard(null)} className="text-slate-400 hover:text-white">✕</button>
            </div>
            <p className="mb-6 text-slate-400">Users in this external group</p>
            <div className="mb-4 space-y-2">
              {(() => {
                const internalId = (globalId: string) => {
                  try { return atob(globalId).split(":").slice(1).join(":"); } catch { return globalId; }
                };
                const linkedGroups = groups.filter((g) =>
                  viewUsersCard.groupIds.includes(internalId(g.id)) || viewUsersCard.groupIds.includes(g.id)
                );
                return linkedGroups.filter((group) => group.membersPageInfo.hasNextPage).map((group) => (
                  <div key={group.id} className="flex items-center justify-between rounded-lg bg-slate-900/60 px-3 py-2">
                    <span className="text-xs text-slate-400">More members are available in {group.name}</span>
                    <button
                      onClick={() => loadMoreMembers(group)}
                      disabled={loadingMembersFor !== null}
                      className="rounded border border-slate-700 px-2 py-1 text-xs text-slate-300 hover:bg-slate-800 disabled:opacity-50"
                    >
                      {loadingMembersFor === group.id ? "Loading…" : "Load more"}
                    </button>
                  </div>
                ));
              })()}
            </div>
            <div className="overflow-y-auto space-y-3">
              {!canViewMembers ? (
                <p className="text-sm text-slate-500">You do not have permission to view group members.</p>
              ) : viewUsersCard.groupIds.length === 0 ? (
                <p className="text-sm text-slate-500">No internal groups linked — no users to show.</p>
              ) : (() => {
                const internalId = (globalId: string) => {
                  try { return atob(globalId).split(":").slice(1).join(":"); } catch { return globalId; }
                };
                const linkedGroups = groups.filter((g) =>
                  viewUsersCard.groupIds.includes(internalId(g.id)) || viewUsersCard.groupIds.includes(g.id)
                );
                const seenIds = new Set<string>();
                const members = linkedGroups.flatMap((g) => g.members ?? []).filter((m) => {
                  if (seenIds.has(m.person.id)) return false;
                  seenIds.add(m.person.id);
                  return true;
                });
                if (members.length === 0) {
                  return <p className="text-sm text-slate-500">No users in linked groups yet.</p>;
                }
                return members.map((m) => (
                  <div key={m.person.id} className="rounded-xl bg-slate-900 px-4 py-3">
                    <div className="flex items-center justify-between">
                      <div>
                        <div className="font-medium">{m.person.displayName}</div>
                        <div className="text-sm text-slate-400">{m.person.email}</div>
                      </div>
                      <div className="flex flex-wrap justify-end gap-2">
                        {linkedGroups
                          .filter((g) => (g.members ?? []).some((gm) => gm.person.id === m.person.id))
                          .map((g) => (
                            <span key={g.id} className="rounded-full bg-blue-600/20 px-3 py-1 text-xs text-blue-400">
                              {g.name}
                            </span>
                          ))}
                      </div>
                    </div>
                  </div>
                ));
              })()}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function StatCard({ title, value, subtitle }: { title: string; value: string; subtitle?: string }) {
  return (
    <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
      <div className="text-sm text-slate-400">{title}</div>
      <div className="mt-2 text-4xl font-bold">{value}</div>
      {subtitle && <div className="mt-1 text-sm text-slate-500">{subtitle}</div>}
    </div>
  );
}

function ExternalGroupCard({
  provider,
  name,
  description,
  memberships,
  groups,
  onSync,
  syncing,
  onAddGroup,
  onRemoveMembership,
  onViewUsers,
  isEditor = false,
}: {
  provider: string;
  name: string;
  description: string;
  memberships: Membership[];
  groups: Group[];
  onSync?: () => void;
  syncing: boolean;
  onAddGroup: (groupId: string) => void;
  onRemoveMembership: (membershipId: string) => void;
  onViewUsers: () => void;
  isEditor?: boolean;
}) {
  const [addingGroup, setAddingGroup] = useState(false);
  const [selectedGroupId, setSelectedGroupId] = useState("");

  const linkedGroupIds = new Set(memberships.map((m) => m.groupId));
  const availableGroups = groups.filter((g) => !linkedGroupIds.has(g.id));

  const internalId = (globalId: string) => {
    try { return atob(globalId).split(":").slice(1).join(":"); } catch { return globalId; }
  };
  const groupName = (groupId: string) =>
    groups.find((g) => internalId(g.id) === groupId)?.name ?? groupId.slice(0, 8) + "…";

  const syncStatuses = memberships.map((m) => m.syncStatus);
  const overallStatus = syncStatuses.includes("FAILED") ? "FAILED"
    : syncStatuses.includes("DEGRADED") ? "DEGRADED"
    : syncStatuses.includes("PENDING") ? "PENDING"
    : syncStatuses.length > 0 ? "HEALTHY"
    : null;

  return (
    <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
      {/* Header: provider badge + manage button */}
      <div className="mb-4 flex items-center justify-between">
        <span className={`rounded-full px-3 py-1 text-sm font-medium ${PROVIDER_BADGE_COLORS[provider] ?? "bg-slate-800 text-slate-300"}`}>
          {provider}
        </span>
        <div className="flex items-center gap-2">
          {overallStatus && (
            <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${SYNC_STATUS_COLORS[overallStatus]}`}>
              {SYNC_STATUS_LABELS[overallStatus]}
            </span>
          )}
          {isEditor && onSync && (
            <button
              onClick={onSync}
              disabled={syncing}
              className="rounded-lg bg-blue-600 px-3 py-1 text-sm text-white transition hover:bg-blue-500 disabled:opacity-50"
            >
              {syncing ? "Syncing…" : "Sync"}
            </button>
          )}
        </div>
      </div>

      <h3 className="text-lg font-semibold">{name}</h3>
      <p className="mt-1 text-sm text-slate-400">{description}</p>

      {/* Linked internal groups */}
      <div className="mt-5">
        <div className="mb-2 flex items-center justify-between">
          <span className="text-xs font-medium uppercase tracking-wider text-slate-500">
            Linked Internal Groups
          </span>
          {isEditor && (
            <button
              onClick={() => { setAddingGroup(true); setSelectedGroupId(""); }}
              className="text-xs text-blue-400 hover:text-blue-300"
            >
              + Add
            </button>
          )}
        </div>

        {memberships.length === 0 && !addingGroup && (
          <p className="text-sm text-slate-600">No groups linked.</p>
        )}

        <div className="flex flex-wrap gap-2">
          {memberships.map((m) => (
            <div key={m.id} className="group flex items-center gap-1 rounded-full bg-blue-600/20 px-3 py-1">
              <span className="text-sm text-blue-400">{groupName(m.groupId)}</span>
              {isEditor && (
                <button
                  onClick={() => onRemoveMembership(m.id)}
                  className="ml-1 text-xs text-blue-400/50 opacity-0 transition group-hover:opacity-100 hover:text-red-400"
                >
                  ✕
                </button>
              )}
            </div>
          ))}
        </div>

        {addingGroup && isEditor && (
          <div className="mt-3 flex items-center gap-2">
            <select
              value={selectedGroupId}
              onChange={(e) => setSelectedGroupId(e.target.value)}
              className="flex-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-white focus:border-blue-500 focus:outline-none"
            >
              <option value="">Select a group…</option>
              {availableGroups.map((g) => (
                <option key={g.id} value={g.id}>{g.name}</option>
              ))}
            </select>
            <button
              onClick={() => {
                if (selectedGroupId) { onAddGroup(selectedGroupId); setAddingGroup(false); }
              }}
              disabled={!selectedGroupId}
              className="rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white hover:bg-blue-500 disabled:opacity-50"
            >
              Link
            </button>
            <button onClick={() => setAddingGroup(false)} className="text-sm text-slate-400 hover:text-white">
              Cancel
            </button>
          </div>
        )}
      </div>

      {/* Footer */}
      <div className="mt-5 flex items-center justify-between border-t border-slate-800 pt-4">
        <span className="text-sm text-slate-400">
          {memberships.length} {memberships.length === 1 ? "linked group" : "linked groups"}
        </span>
        <button
          onClick={onViewUsers}
          className="rounded-lg bg-slate-700 px-3 py-1 text-sm text-white transition hover:bg-slate-600"
        >
          View Users
        </button>
      </div>
    </div>
  );
}

function DiscordRolesLoader({
  serverId,
  serverName,
  isEditor,
  onRegister,
  registering,
}: {
  serverId: string;
  serverName: string;
  isEditor: boolean;
  onRegister: (roleId: string, name: string) => void;
  registering: boolean;
}) {
  const { data } = useQuery({
    queryKey: ["discordRolesForServer", serverId],
    queryFn: () =>
      executeGraphQL<{ discordRolesForServer: { id: string; roleId: string; name: string }[] }>(
        GET_DISCORD_ROLES_FOR_SERVER,
        { serverId },
        discordEndpoint
      ),
    enabled: isEditor,
    staleTime: 5 * 60 * 1000,
    refetchOnWindowFocus: false,
  });

  const roles = data?.discordRolesForServer ?? [];
  if (roles.length === 0) return null;

  return (
    <>
      {roles.map((role) => (
        <div
          key={`unregistered-role-${role.roleId}`}
          className="flex items-center justify-between rounded-3xl border border-dashed border-slate-700 bg-slate-950/50 px-5 py-4"
        >
          <div>
            <div className="flex items-center gap-2">
              <span className={`rounded-full px-3 py-1 text-sm font-medium ${PROVIDER_BADGE_COLORS["Discord Role"]}`}>
                Discord Role
              </span>
            </div>
            <div className="mt-2 font-medium text-slate-300">{role.name}</div>
            <div className="mt-0.5 text-sm text-slate-500">{serverName}</div>
          </div>
          <button
            onClick={() => onRegister(role.roleId, role.name)}
            disabled={registering}
            className="ml-4 shrink-0 rounded-lg border border-slate-700 px-3 py-1.5 text-sm text-slate-300 transition hover:border-blue-500 hover:text-white disabled:opacity-50"
          >
            Register
          </button>
        </div>
      ))}
    </>
  );
}
