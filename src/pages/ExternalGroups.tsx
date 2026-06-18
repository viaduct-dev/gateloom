import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL,
  PermissionError,
  GET_EXTERNAL_GROUPS_PAGE,
  GET_AVAILABLE_GITHUB_ORGS,
  REGISTER_GITHUB_TEAM,
  REGISTER_GITHUB_ORG,
  CREATE_GITHUB_TEAM_MEMBERSHIP,
  DELETE_GITHUB_TEAM_MEMBERSHIP,
  CREATE_GITHUB_ORG_MEMBERSHIP,
  DELETE_GITHUB_ORG_MEMBERSHIP,
  SYNC_EXTERNAL_GROUP,
  GET_DISCORD_GUILDS,
  GET_DISCORD_ROLES,
  CREATE_DISCORD_SERVER_MEMBERSHIP,
  DELETE_DISCORD_SERVER_MEMBERSHIP,
  SYNC_DISCORD_SERVER,
  REGISTER_DISCORD_SERVER,
  CREATE_DISCORD_ROLE_POLICY,
  DELETE_DISCORD_ROLE_POLICY,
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

interface RolePolicy {
  id: string;
  groupId: string;
  externalGroupId: string;
  roleId: string;
  roleName: string;
  syncStatus: string;
}

interface DiscordRole {
  roleId: string;
  name: string;
  color: number;
  position: number;
}

interface DiscordServer {
  id: string;
  name: string;
  guildId: string;
  createdAt: string;
  memberships?: Membership[];
  rolePolicies?: RolePolicy[];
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
  "Google": "bg-blue-900/40 text-blue-300",
  "Google Workspace": "bg-blue-900/40 text-blue-300",
};

export default function ExternalGroups() {
  const queryClient = useQueryClient();
  const [viewUsersCard, setViewUsersCard] = useState<{ name: string; groupIds: string[] } | null>(null);

  const { data: pageData, isLoading } = useQuery({
    queryKey: ["externalGroupsPage"],
    queryFn: () => executeGraphQL<{
      hasTenantPermission: boolean;
      githubTeams: GitHubTeam[];
      githubOrgs: GitHubOrg[];
      discordServers: DiscordServer[];
      googleWorkspaces: GoogleWorkspace[];
      groups: Group[];
    }>(GET_EXTERNAL_GROUPS_PAGE),
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
    refetchInterval: (query) => {
      const data = query.state.data;
      if (!data) return false;
      const allMemberships = [
        ...(data.githubTeams ?? []).flatMap((t) => t.memberships),
        ...(data.githubOrgs ?? []).flatMap((o) => o.memberships),
        ...(data.discordServers ?? []).flatMap((s) => s.memberships ?? []),
        ...(data.googleWorkspaces ?? []).flatMap((w) => w.memberships),
      ];
      const anySyncing = allMemberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING");
      return anySyncing ? 3000 : false;
    },
  });

  const isEditor = pageData?.hasTenantPermission ?? false;

  // Lazy external-API queries — only fetch once editor status is known
  const { data: availableOrgsData, isLoading: loadingAvailableOrgs } = useQuery({
    queryKey: ["availableGitHubOrgs"],
    queryFn: () => executeGraphQL<{ availableGitHubOrgs: AvailableGitHubOrg[] }>(GET_AVAILABLE_GITHUB_ORGS),
    enabled: isEditor,
    staleTime: 5 * 60 * 1000,
    refetchOnWindowFocus: false,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: discordGuildsData, isLoading: loadingDiscordGuilds } = useQuery({
    queryKey: ["discordGuilds"],
    queryFn: () => executeGraphQL<{ discordGuilds: DiscordServer[] }>(GET_DISCORD_GUILDS),
    enabled: isEditor,
    staleTime: 60 * 60 * 1000,
    refetchInterval: false,
    refetchOnWindowFocus: false,
  });

  const invalidatePage = () => queryClient.invalidateQueries({ queryKey: ["externalGroupsPage"] });

  // GitHub mutations
  const registerGitHubTeam = useMutation({
    mutationFn: (vars: { slug: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_TEAM, { input: vars }),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHub = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }),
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
      executeGraphQL(CREATE_GITHUB_TEAM_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }),
    onSuccess: invalidatePage,
  });

  const deleteGitHubMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_TEAM_MEMBERSHIP, { input: { id: membershipId } }),
    onSuccess: invalidatePage,
  });

  const registerGitHubOrg = useMutation({
    mutationFn: (vars: { org: string; name: string }) =>
      executeGraphQL(REGISTER_GITHUB_ORG, { input: vars }),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["availableGitHubOrgs"] });
    },
  });

  const syncGitHubOrg = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, { externalGroupId }),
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
      executeGraphQL(CREATE_GITHUB_ORG_MEMBERSHIP, { input: { ...vars, permission: "MEMBER" } }),
    onSuccess: invalidatePage,
  });

  const deleteGitHubOrgMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GITHUB_ORG_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: invalidatePage,
  });

  // Discord mutations
  const registerDiscordServer = useMutation({
    mutationFn: (vars: { guildId: string; name: string }) =>
      executeGraphQL(REGISTER_DISCORD_SERVER, { input: vars }),
    onSuccess: () => {
      invalidatePage();
      queryClient.invalidateQueries({ queryKey: ["discordGuilds"] });
    },
  });

  const syncDiscord = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_DISCORD_SERVER, { externalGroupId }),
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
      executeGraphQL(CREATE_DISCORD_SERVER_MEMBERSHIP, { input: vars }),
    onSuccess: invalidatePage,
  });

  const deleteDiscordMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_DISCORD_SERVER_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: invalidatePage,
  });

  const createDiscordRolePolicy = useMutation({
    mutationFn: (vars: { externalGroupId: string; groupId: string; roleId: string }) =>
      executeGraphQL(CREATE_DISCORD_ROLE_POLICY, { input: vars }),
    onSuccess: invalidatePage,
  });

  const deleteDiscordRolePolicy = useMutation({
    mutationFn: (policyId: string) =>
      executeGraphQL(DELETE_DISCORD_ROLE_POLICY, { input: { policyId } }),
    onSuccess: invalidatePage,
  });

  // Google mutations
  const syncGoogle = useMutation({
    mutationFn: (externalGroupId: string) =>
      executeGraphQL(SYNC_GOOGLE_WORKSPACE, { externalGroupId }),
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
      executeGraphQL(CREATE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: vars }),
    onSuccess: invalidatePage,
  });

  const deleteGoogleMembership = useMutation({
    mutationFn: (membershipId: string) =>
      executeGraphQL(DELETE_GOOGLE_WORKSPACE_MEMBERSHIP, { input: { membershipId } }),
    onSuccess: invalidatePage,
  });

  const registeredTeams = pageData?.githubTeams ?? [];
  const registeredOrgs = pageData?.githubOrgs ?? [];
  const registeredSlugs = new Set(registeredTeams.map((t) => t.slug));
  const availableOrgs = availableOrgsData?.availableGitHubOrgs ?? [];
  const discordServers = pageData?.discordServers ?? [];
  const discordGuilds = discordGuildsData?.discordGuilds ?? [];
  const googleWorkspaces = pageData?.googleWorkspaces ?? [];
  const groups = pageData?.groups ?? [];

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
    rolePolicies?: RolePolicy[];
    serverId?: string;
    onSync: () => void;
    syncing: boolean;
    onAddGroup: (groupId: string) => void;
    onRemoveMembership: (id: string) => void;
    onAddRolePolicy?: (groupId: string, roleId: string) => void;
    onRemoveRolePolicy?: (policyId: string) => void;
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
      key: `discord-${server.id}`,
      provider: "Discord",
      name: server.name,
      description: `Guild ID: ${server.guildId}`,
      memberships: server.memberships ?? [],
      rolePolicies: server.rolePolicies ?? [],
      serverId: server.id,
      onSync: () => syncDiscord.mutate(server.id),
      syncing: (server.memberships ?? []).some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
      onAddGroup: (groupId) => createDiscordMembership.mutate({ groupId, externalGroupId: server.id }),
      onRemoveMembership: (id) => deleteDiscordMembership.mutate(id),
      onAddRolePolicy: (groupId, roleId) => createDiscordRolePolicy.mutate({ externalGroupId: server.id, groupId, roleId }),
      onRemoveRolePolicy: (policyId) => deleteDiscordRolePolicy.mutate(policyId),
      onViewUsers: () => setViewUsersCard({ name: server.name, groupIds: (server.memberships ?? []).map((m) => m.groupId) }),
    });
  });
  if (isEditor && !loadingDiscordGuilds) {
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
      syncing: workspace.memberships.some((m) => m.syncStatus === "PENDING" || m.syncStatus === "RUNNING"),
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
              rolePolicies={card.rolePolicies}
              serverId={card.serverId}
              groups={groups}
              onSync={card.onSync}
              syncing={card.syncing ?? false}
              onAddGroup={card.onAddGroup}
              onRemoveMembership={card.onRemoveMembership}
              onAddRolePolicy={card.onAddRolePolicy}
              onRemoveRolePolicy={card.onRemoveRolePolicy}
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
  rolePolicies,
  serverId,
  groups,
  onSync,
  syncing,
  onAddGroup,
  onRemoveMembership,
  onAddRolePolicy,
  onRemoveRolePolicy,
  onViewUsers,
  isEditor = false,
}: {
  provider: string;
  name: string;
  description: string;
  memberships: Membership[];
  rolePolicies?: RolePolicy[];
  serverId?: string;
  groups: Group[];
  onSync: () => void;
  syncing: boolean;
  onAddGroup: (groupId: string) => void;
  onRemoveMembership: (membershipId: string) => void;
  onAddRolePolicy?: (groupId: string, roleId: string) => void;
  onRemoveRolePolicy?: (policyId: string) => void;
  onViewUsers: () => void;
  isEditor?: boolean;
}) {
  const [addingGroup, setAddingGroup] = useState(false);
  const [selectedGroupId, setSelectedGroupId] = useState("");
  const [addingRolePolicy, setAddingRolePolicy] = useState(false);
  const [selectedRolePolicyGroupId, setSelectedRolePolicyGroupId] = useState("");
  const [selectedRoleId, setSelectedRoleId] = useState("");

  console.log("[DiscordRoles] serverId=", serverId, "isEditor=", isEditor, "enabled=", !!serverId && isEditor);
  const { data: rolesData } = useQuery({
    queryKey: ["discordRoles", serverId],
    queryFn: () => executeGraphQL<{ discordRoles: DiscordRole[] }>(GET_DISCORD_ROLES, { serverId }),
    enabled: !!serverId && isEditor,
  });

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
                className="rounded-lg bg-blue-600 px-3 py-1 text-sm text-white transition hover:bg-blue-500 disabled:opacity-50"
              >
                {syncing ? "Syncing…" : "Sync"}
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

      {/* Role policies (Discord only) */}
      {rolePolicies !== undefined && (
        <div className="mt-5">
          <div className="mb-2 flex items-center justify-between">
            <span className="text-xs font-medium uppercase tracking-wider text-slate-500">
              Role Policies
            </span>
            {isEditor && onAddRolePolicy && (
              <button
                onClick={() => { setAddingRolePolicy(true); setSelectedRolePolicyGroupId(""); setSelectedRoleId(""); }}
                className="text-xs text-blue-400 hover:text-blue-300"
              >
                + Add
              </button>
            )}
          </div>

          {rolePolicies.length === 0 && !addingRolePolicy && (
            <p className="text-sm text-slate-600">No role policies configured.</p>
          )}

          <div className="flex flex-wrap gap-2">
            {rolePolicies.map((p) => (
              <div key={p.id} className="group flex items-center gap-1 rounded-full bg-indigo-600/20 px-3 py-1">
                <span className="text-sm text-indigo-300">
                  {groupName(p.groupId)} → @{p.roleName}
                </span>
                {isEditor && onRemoveRolePolicy && (
                  <button
                    onClick={() => onRemoveRolePolicy(p.id)}
                    className="ml-1 text-xs text-indigo-400/50 opacity-0 transition group-hover:opacity-100 hover:text-red-400"
                  >
                    ✕
                  </button>
                )}
              </div>
            ))}
          </div>

          {addingRolePolicy && isEditor && onAddRolePolicy && (
            <div className="mt-3 space-y-2">
              <select
                value={selectedRolePolicyGroupId}
                onChange={(e) => setSelectedRolePolicyGroupId(e.target.value)}
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-white focus:border-blue-500 focus:outline-none"
              >
                <option value="">Select a group…</option>
                {groups.map((g) => (
                  <option key={g.id} value={g.id}>{g.name}</option>
                ))}
              </select>
              <select
                value={selectedRoleId}
                onChange={(e) => setSelectedRoleId(e.target.value)}
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-white focus:border-blue-500 focus:outline-none"
              >
                <option value="">Select a Discord role…</option>
                {(rolesData?.discordRoles ?? []).map((r) => (
                  <option key={r.roleId} value={r.roleId}>{r.name}</option>
                ))}
              </select>
              <div className="flex gap-2">
                <button
                  onClick={() => {
                    if (selectedRolePolicyGroupId && selectedRoleId) {
                      onAddRolePolicy(selectedRolePolicyGroupId, selectedRoleId);
                      setAddingRolePolicy(false);
                    }
                  }}
                  disabled={!selectedRolePolicyGroupId || !selectedRoleId}
                  className="rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white hover:bg-blue-500 disabled:opacity-50"
                >
                  Add Policy
                </button>
                <button onClick={() => setAddingRolePolicy(false)} className="text-sm text-slate-400 hover:text-white">
                  Cancel
                </button>
              </div>
            </div>
          )}
        </div>
      )}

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
