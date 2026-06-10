import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL,
  PermissionError,
  GET_GITHUB_TEAMS_WITH_MEMBERSHIPS,
  GET_GITHUB_ORGS_WITH_MEMBERSHIPS,
  GET_AVAILABLE_GITHUB_ORGS,
  REGISTER_GITHUB_TEAM,
  REGISTER_GITHUB_ORG,
  HAS_TENANT_PERMISSION,
  CREATE_GITHUB_TEAM_MEMBERSHIP,
  DELETE_GITHUB_TEAM_MEMBERSHIP,
  CREATE_GITHUB_ORG_MEMBERSHIP,
  DELETE_GITHUB_ORG_MEMBERSHIP,
  SYNC_EXTERNAL_GROUP,
  GET_DISCORD_SERVERS,
  GET_DISCORD_GUILDS,
  CREATE_DISCORD_SERVER_MEMBERSHIP,
  DELETE_DISCORD_SERVER_MEMBERSHIP,
  SYNC_DISCORD_SERVER,
  REGISTER_DISCORD_SERVER,
  GET_GOOGLE_WORKSPACES,
  CREATE_GOOGLE_WORKSPACE_MEMBERSHIP,
  DELETE_GOOGLE_WORKSPACE_MEMBERSHIP,
  SYNC_GOOGLE_WORKSPACE,
} from "@/lib/graphql";

const GET_GROUPS_WITH_MEMBERS = `
  query GetGroupsWithMembers {
    groups {
      id
      name
      members {
        id
        person { id displayName email }
        joinedAt
      }
    }
  }
`;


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
}

const SYNC_STATUS_LABELS: Record<string, string> = {
  HEALTHY: "Synced",
  PENDING: "Sync pending",
  DEGRADED: "Sync degraded",
  FAILED: "Sync failed",
};

const SYNC_STATUS_COLORS: Record<string, string> = {
  HEALTHY: "bg-emerald-500/10 text-emerald-400",
  PENDING: "bg-yellow-500/10 text-yellow-400",
  DEGRADED: "bg-orange-500/10 text-orange-400",
  FAILED: "bg-red-500/10 text-red-400",
};

const PROVIDER_BADGE_COLORS: Record<string, string> = {
  "GitHub": "bg-slate-700 text-slate-200",
  "GitHub Org": "bg-slate-700 text-slate-200",
  "GitHub Team": "bg-slate-700 text-slate-200",
  "Discord": "bg-indigo-900/60 text-indigo-300",
  "Google": "bg-blue-900/40 text-blue-300",
  "Google Workspace": "bg-blue-900/40 text-blue-300",
};

export default function ExternalGroups() {
  const queryClient = useQueryClient();
  const [viewUsersCard, setViewUsersCard] = useState<{ name: string; groupIds: string[] } | null>(null);
  const [manageCard, setManageCard] = useState<{
    name: string;
    memberships: Membership[];
    onAddGroup: (groupId: string) => void;
    onRemoveMembership: (id: string) => void;
  } | null>(null);
  const [manageSelected, setManageSelected] = useState<Set<string>>(new Set());

  const { data: editorPermData, isLoading: loadingPerm } = useQuery({
    queryKey: ["hasTenantPermission", "github", "EDITOR"],
    queryFn: () =>
      executeGraphQL<{ hasTenantPermission: boolean }>(HAS_TENANT_PERMISSION, {
        tenantName: "github",
        permission: "EDITOR",
      }),
  });
  const isEditor = editorPermData?.hasTenantPermission ?? false;

  const { data: teamsData, isLoading: loadingTeams } = useQuery({
    queryKey: ["githubTeamsWithMemberships"],
    queryFn: () => executeGraphQL<{ githubTeams: GitHubTeam[] }>(GET_GITHUB_TEAMS_WITH_MEMBERSHIPS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: orgsData, isLoading: loadingOrgs } = useQuery({
    queryKey: ["githubOrgsWithMemberships"],
    queryFn: () => executeGraphQL<{ githubOrgs: GitHubOrg[] }>(GET_GITHUB_ORGS_WITH_MEMBERSHIPS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: availableOrgsData, isLoading: loadingAvailableOrgs } = useQuery({
    queryKey: ["availableGitHubOrgs"],
    queryFn: () => executeGraphQL<{ availableGitHubOrgs: AvailableGitHubOrg[] }>(GET_AVAILABLE_GITHUB_ORGS),
    enabled: isEditor && !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: discordData, isLoading: loadingDiscord } = useQuery({
    queryKey: ["discordServers"],
    queryFn: () => executeGraphQL<{ discordServers: DiscordServer[] }>(GET_DISCORD_SERVERS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: discordGuildsData, isLoading: loadingDiscordGuilds } = useQuery({
    queryKey: ["discordGuilds"],
    queryFn: () => executeGraphQL<{ discordGuilds: DiscordServer[] }>(GET_DISCORD_GUILDS),
    staleTime: 60 * 60 * 1000,
    refetchInterval: false,
    refetchOnWindowFocus: false,
  });

  const { data: googleData, isLoading: loadingGoogle } = useQuery({
    queryKey: ["googleWorkspaces"],
    queryFn: () => executeGraphQL<{ googleWorkspaces: GoogleWorkspace[] }>(GET_GOOGLE_WORKSPACES),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: groupsData } = useQuery({
    queryKey: ["groupsWithMembers"],
    queryFn: () => executeGraphQL<{ groups: Group[] }>(GET_GROUPS_WITH_MEMBERS),
  });

  // GitHub mutations
  const registerGitHubTeam = useMutation({
    mutationFn: (vars: { slug: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_TEAM, { input: vars }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["githubTeamsWithMemberships"] });
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHub = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }),
    onSuccess: () => {
      const poll = (remaining: number) => {
        queryClient.invalidateQueries({ queryKey: ["githubTeamsWithMemberships"] });
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGitHubMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GITHUB_TEAM_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["githubTeamsWithMemberships"] }),
  });

  const deleteGitHubMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_TEAM_MEMBERSHIP, { input: { id: membershipId } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["githubTeamsWithMemberships"] }),
  });

  const registerGitHubOrg = useMutation({
    mutationFn: (vars: { org: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_ORG, { input: vars }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["githubOrgsWithMemberships"] });
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHubOrg = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }),
    onSuccess: () => {
      const poll = (remaining: number) => {
        queryClient.invalidateQueries({ queryKey: ["githubOrgsWithMemberships"] });
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGitHubOrgMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GITHUB_ORG_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["githubOrgsWithMemberships"] }),
  });

  const deleteGitHubOrgMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_ORG_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["githubOrgsWithMemberships"] }),
  });

  // Discord mutations
  const registerDiscordServer = useMutation({
    mutationFn: (vars: { guildId: string; name: string }) =>
      executeGraphQL(REGISTER_DISCORD_SERVER, { input: vars }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["discordServers"] });
      queryClient.invalidateQueries({ queryKey: ["discordGuilds"] });
    },
  });

  const syncDiscord = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_DISCORD_SERVER, { externalGroupId }),
    onSuccess: () => {
      const poll = (remaining: number) => {
        queryClient.invalidateQueries({ queryKey: ["discordServers"] });
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createDiscordMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_DISCORD_SERVER_MEMBERSHIP, { input: vars }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["discordServers"] }),
  });

  const deleteDiscordMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_DISCORD_SERVER_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["discordServers"] }),
  });

  // Google mutations
  const syncGoogle = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_GOOGLE_WORKSPACE, { externalGroupId }),
    onSuccess: () => {
      const poll = (remaining: number) => {
        queryClient.invalidateQueries({ queryKey: ["googleWorkspaces"] });
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const createGoogleMembership = useMutation({
    mutationFn: (vars: { groupId: string; externalGroupId: string }) =>
      executeGraphQL(CREATE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: vars }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["googleWorkspaces"] }),
  });

  const deleteGoogleMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["googleWorkspaces"] }),
  });

  const registeredTeams = teamsData?.githubTeams ?? [];
  const registeredOrgs = orgsData?.githubOrgs ?? [];
  const registeredSlugs = new Set(registeredTeams.map((t) => t.slug));
  const availableOrgs = availableOrgsData?.availableGitHubOrgs ?? [];
  const discordServers = discordData?.discordServers ?? [];
  const discordGuilds = discordGuildsData?.discordGuilds ?? [];
  const googleWorkspaces = googleData?.googleWorkspaces ?? [];
  const groups = groupsData?.groups ?? [];

  const isLoading = loadingPerm || loadingTeams || loadingOrgs || loadingAvailableOrgs || loadingDiscord || loadingGoogle;

  // Stats
  const allRegisteredCount =
    registeredTeams.length + registeredOrgs.length + discordServers.length + googleWorkspaces.length;
  const connectedProviders = [
    registeredTeams.length + registeredOrgs.length > 0 ? "GitHub" : null,
    discordServers.length > 0 ? "Discord" : null,
    googleWorkspaces.length > 0 ? "Google" : null,
  ].filter(Boolean) as string[];
  const mappedRelationships =
    [...registeredTeams, ...registeredOrgs].reduce((n, g) => n + g.memberships.length, 0) +
    discordServers.reduce((n, s) => n + (s.memberships?.length ?? 0), 0) +
    googleWorkspaces.reduce((n, w) => n + w.memberships.length, 0);

  const syncAll = () => {
    registeredTeams.forEach((t) => syncGitHub.mutate(t.id));
    registeredOrgs.forEach((o) => syncGitHubOrg.mutate(o.id));
    discordServers.forEach((s) => syncDiscord.mutate(s.id));
    googleWorkspaces.forEach((w) => syncGoogle.mutate(w.id));
  };

  // Build registered cards and unregistered items
  type CardProps = {
    key: string;
    provider: string;
    name: string;
    description: string;
    memberships: Membership[];
    onSync: () => void;
    syncing: boolean;
    onManage: () => void;
    onAddGroup: (groupId: string) => void;
    onRemoveMembership: (id: string) => void;
    onViewUsers: () => void;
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

  if (isEditor && availableOrgs.length > 0) {
    availableOrgs.forEach((availOrg) => {
      const registeredOrg = registeredOrgs.find((o) => o.org === availOrg.org);

      if (registeredOrg) {
        registeredCards.push({
          key: `org-${registeredOrg.id}`,
          provider: "GitHub Org",
          name: registeredOrg.name,
          description: registeredOrg.org,
          memberships: registeredOrg.memberships,
          onSync: () => syncGitHubOrg.mutate(registeredOrg.id),
          syncing: syncGitHubOrg.isPending,
          onManage: () => { setManageCard({ name: registeredOrg.name, memberships: registeredOrg.memberships, onAddGroup: (groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: registeredOrg.id }), onRemoveMembership: (id) => deleteGitHubOrgMembership.mutate(id) }); setManageSelected(new Set(registeredOrg.memberships.map((m) => m.groupId))); },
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
            key: `team-${team.id}`,
            provider: "GitHub Team",
            name: team.name,
            description: `@${team.slug}`,
            memberships: team.memberships,
            onSync: () => syncGitHub.mutate(team.id),
            syncing: syncGitHub.isPending,
            onManage: () => { setManageCard({ name: team.name, memberships: team.memberships, onAddGroup: (groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id }), onRemoveMembership: (id) => deleteGitHubMembership.mutate(id) }); setManageSelected(new Set(team.memberships.map((m) => m.groupId))); },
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
        key: `org-${org.id}`,
        provider: "GitHub Org",
        name: org.name,
        description: org.org,
        memberships: org.memberships,
        onSync: () => syncGitHubOrg.mutate(org.id),
        syncing: syncGitHubOrg.isPending,
        onManage: () => { setManageCard({ name: org.name, memberships: org.memberships, onAddGroup: (groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: org.id }), onRemoveMembership: (id) => deleteGitHubOrgMembership.mutate(id) }); setManageSelected(new Set(org.memberships.map((m) => m.groupId))); },
        onAddGroup: (groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: org.id }),
        onRemoveMembership: (id) => deleteGitHubOrgMembership.mutate(id),
        onViewUsers: () => setViewUsersCard({ name: org.name, groupIds: org.memberships.map((m) => m.groupId) }),
      });
    });
    registeredTeams.forEach((team) => {
      registeredCards.push({
        key: `team-${team.id}`,
        provider: "GitHub Team",
        name: team.name,
        description: `@${team.slug} · ${team.org}`,
        memberships: team.memberships,
        onSync: () => syncGitHub.mutate(team.id),
        syncing: syncGitHub.isPending,
        onManage: () => { setManageCard({ name: team.name, memberships: team.memberships, onAddGroup: (groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id }), onRemoveMembership: (id) => deleteGitHubMembership.mutate(id) }); setManageSelected(new Set(team.memberships.map((m) => m.groupId))); },
        onAddGroup: (groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id }),
        onRemoveMembership: (id) => deleteGitHubMembership.mutate(id),
        onViewUsers: () => setViewUsersCard({ name: team.name, groupIds: team.memberships.map((m) => m.groupId) }),
      });
    });
  }

  discordServers.forEach((server) => {
    registeredCards.push({
      key: `discord-${server.id}`,
      provider: "Discord",
      name: server.name,
      description: `Guild ID: ${server.guildId}`,
      memberships: server.memberships ?? [],
      onSync: () => syncDiscord.mutate(server.id),
      syncing: syncDiscord.isPending,
      onManage: () => { const ms = server.memberships ?? []; setManageCard({ name: server.name, memberships: ms, onAddGroup: (groupId) => createDiscordMembership.mutate({ groupId, externalGroupId: server.id }), onRemoveMembership: (id) => deleteDiscordMembership.mutate(id) }); setManageSelected(new Set(ms.map((m) => m.groupId))); },
      onAddGroup: (groupId) => createDiscordMembership.mutate({ groupId, externalGroupId: server.id }),
      onRemoveMembership: (id) => deleteDiscordMembership.mutate(id),
      onViewUsers: () => setViewUsersCard({ name: server.name, groupIds: (server.memberships ?? []).map((m) => m.groupId) }),
    });
  });
  if (!loadingDiscordGuilds) {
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
      key: `google-${workspace.id}`,
      provider: "Google Workspace",
      name: workspace.name,
      description: workspace.domain,
      memberships: workspace.memberships,
      onSync: () => syncGoogle.mutate(workspace.id),
      syncing: syncGoogle.isPending,
      onManage: () => { setManageCard({ name: workspace.name, memberships: workspace.memberships, onAddGroup: (groupId) => createGoogleMembership.mutate({ groupId, externalGroupId: workspace.id }), onRemoveMembership: (id) => deleteGoogleMembership.mutate(id) }); setManageSelected(new Set(workspace.memberships.map((m) => m.groupId))); },
      onAddGroup: (groupId) => createGoogleMembership.mutate({ groupId, externalGroupId: workspace.id }),
      onRemoveMembership: (id) => deleteGoogleMembership.mutate(id),
      onViewUsers: () => setViewUsersCard({ name: workspace.name, groupIds: workspace.memberships.map((m) => m.groupId) }),
    });
  });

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
          value={isLoading ? "…" : String(allRegisteredCount)}
        />
        <StatCard
          title="Connected Providers"
          value={isLoading ? "…" : String(connectedProviders.length)}
          subtitle={connectedProviders.join(", ")}
        />
        <StatCard
          title="Mapped Relationships"
          value={isLoading ? "…" : String(mappedRelationships)}
        />
      </div>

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
              syncing={card.syncing}
              onManage={card.onManage}
              onAddGroup={card.onAddGroup}
              onRemoveMembership={card.onRemoveMembership}
              onViewUsers={card.onViewUsers}
              isEditor={isEditor}
            />
          ))}
        </div>
      )}

      {/* Available to register */}
      {isEditor && unregisteredItems.length > 0 && (
        <div className="space-y-3">
          <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
            Available to Register
          </p>
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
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

      {/* Manage modal */}
      {manageCard && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[480px] max-h-[80vh] overflow-y-auto rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-1 flex items-center justify-between">
              <h3 className="text-xl font-semibold">{manageCard.name}</h3>
              <button onClick={() => setManageCard(null)} className="text-slate-400 hover:text-white">✕</button>
            </div>
            <p className="mb-5 text-sm text-slate-400">Manage internal group mappings</p>
            <div className="space-y-2">
              {groups.map((g) => {
                const internalGroupId = (() => { try { return atob(g.id).split(":").slice(1).join(":"); } catch { return g.id; } })();
                const checked = manageSelected.has(internalGroupId);
                const existing = manageCard.memberships.find((m) => m.groupId === internalGroupId);
                return (
                  <label key={g.id} className="flex cursor-pointer items-center gap-3 rounded-xl bg-slate-900 p-3 hover:bg-slate-800">
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => {
                        const next = new Set(manageSelected);
                        if (checked) {
                          next.delete(internalGroupId);
                          if (existing) manageCard.onRemoveMembership(existing.id);
                        } else {
                          next.add(internalGroupId);
                          manageCard.onAddGroup(g.id);
                        }
                        setManageSelected(next);
                      }}
                      className="h-4 w-4 accent-blue-500"
                    />
                    <span className="text-sm">{g.name}</span>
                  </label>
                );
              })}
              {groups.length === 0 && (
                <p className="text-sm text-slate-500">No internal groups yet.</p>
              )}
            </div>
            <button
              onClick={() => setManageCard(null)}
              className="mt-5 w-full rounded-lg bg-blue-600 py-2 text-sm text-white hover:bg-blue-500"
            >
              Done
            </button>
          </div>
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
            <div className="overflow-y-auto space-y-3">
              {viewUsersCard.groupIds.length === 0 ? (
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
  onManage,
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
  onSync: () => void;
  syncing: boolean;
  onManage: () => void;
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
          {isEditor && (
            <>
              <button
                onClick={onSync}
                disabled={syncing}
                className="rounded-lg border border-slate-700 px-3 py-1 text-sm text-slate-300 transition hover:bg-slate-800 disabled:opacity-50"
              >
                {syncing ? "Syncing…" : "Sync"}
              </button>
              <button
                onClick={onManage}
                className="rounded-lg bg-blue-600 px-3 py-1 text-sm text-white transition hover:bg-blue-500"
              >
                Manage
              </button>
            </>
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
