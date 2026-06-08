import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL,
  PermissionError,
  GET_GITHUB_TEAMS_WITH_MEMBERSHIPS,
  GET_GITHUB_ORGS_WITH_MEMBERSHIPS,
  GET_AVAILABLE_GITHUB_ORGS,
  REGISTER_GITHUB_ORG,
  // GET_ORG_TEAMS kept for backwards compat but no longer used directly
  HAS_TENANT_PERMISSION,
  GET_GROUPS,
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

const DIRECT_IMPORT_TEAM = `
  mutation DirectImportTeam($input: DirectImportTeamInput!) {
    directImportTeam(input: $input) {
      id
      name
      status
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

interface Group {
  id: string;
  name: string;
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

export default function ExternalGroups() {
  const queryClient = useQueryClient();
  const [importModal, setImportModal] = useState<{ team: OrgTeam; groupName: string } | null>(null);

  // Permission check — only editors can import/discover new groups
  const { data: editorPermData, isLoading: loadingPerm } = useQuery({
    queryKey: ["hasTenantPermission", "github", "EDITOR"],
    queryFn: () =>
      executeGraphQL<{ hasTenantPermission: boolean }>(HAS_TENANT_PERMISSION, {
        tenantName: "github",
        permission: "EDITOR",
      }),
  });
  const isEditor = editorPermData?.hasTenantPermission ?? false;
  // hasTenantPermission returns false (not error) when no tenant access
  const hasGitHubAccess = editorPermData !== undefined;

  // GitHub
  const { data: teamsData, isLoading: loadingTeams, isError: teamsError } = useQuery({
    queryKey: ["githubTeamsWithMemberships"],
    queryFn: () => executeGraphQL<{ githubTeams: GitHubTeam[] }>(GET_GITHUB_TEAMS_WITH_MEMBERSHIPS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: orgsData, isLoading: loadingOrgs, isError: orgsError } = useQuery({
    queryKey: ["githubOrgsWithMemberships"],
    queryFn: () => executeGraphQL<{ githubOrgs: GitHubOrg[] }>(GET_GITHUB_ORGS_WITH_MEMBERSHIPS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: availableOrgsData, isLoading: loadingAvailableOrgs, error: availableOrgsError } = useQuery({
    queryKey: ["availableGitHubOrgs"],
    queryFn: () => executeGraphQL<{ availableGitHubOrgs: AvailableGitHubOrg[] }>(GET_AVAILABLE_GITHUB_ORGS),
    enabled: isEditor && !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  // Discord — registered servers
  const { data: discordData, isLoading: loadingDiscord, isError: discordError } = useQuery({
    queryKey: ["discordServers"],
    queryFn: () => executeGraphQL<{ discordServers: DiscordServer[] }>(GET_DISCORD_SERVERS),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  // Discord — available guilds from bot
  const { data: discordGuildsData, isLoading: loadingDiscordGuilds } = useQuery({
    queryKey: ["discordGuilds"],
    queryFn: () => executeGraphQL<{ discordGuilds: DiscordServer[] }>(GET_DISCORD_GUILDS),
    staleTime: 60 * 60 * 1000,  // 1 hour — Discord membership changes slowly
    refetchInterval: false,       // never auto-refetch; only on manual invalidation
    refetchOnWindowFocus: false,
  });

  // Google
  const { data: googleData, isLoading: loadingGoogle, isError: googleError } = useQuery({
    queryKey: ["googleWorkspaces"],
    queryFn: () => executeGraphQL<{ googleWorkspaces: GoogleWorkspace[] }>(GET_GOOGLE_WORKSPACES),
    enabled: !loadingPerm,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: groupsData } = useQuery({
    queryKey: ["groups"],
    queryFn: () => executeGraphQL<{ groups: Group[] }>(GET_GROUPS),
  });

  // GitHub mutations
  const doImport = useMutation({
    mutationFn: (vars: { teamSlug: string; groupName: string; org: string }) =>
      executeGraphQL(DIRECT_IMPORT_TEAM, { input: vars }),
    onSuccess: () => {
      setImportModal(null);
      queryClient.invalidateQueries({ queryKey: ["githubTeamsWithMemberships"] });
      queryClient.invalidateQueries({ queryKey: ["groups"] });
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
      executeGraphQL(CREATE_GITHUB_TEAM_MEMBERSHIP, {
        input: { ...vars, permission: "MEMBER" },
      }),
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
      executeGraphQL(CREATE_GITHUB_ORG_MEMBERSHIP, {
        input: { ...vars, permission: "MEMBER" },
      }),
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
  const registeredOrgNames = new Set(registeredOrgs.map((o) => o.org));
  const availableOrgs = availableOrgsData?.availableGitHubOrgs ?? [];
  const discordServers = discordData?.discordServers ?? [];
  const discordGuilds = discordGuildsData?.discordGuilds ?? [];
  const googleWorkspaces = googleData?.googleWorkspaces ?? [];
  const groups = groupsData?.groups ?? [];

  const [tab, setTab] = useState<"github" | "discord" | "google">("github");

  // Only show Google tab if workspaces are configured
  const tabs = [
    { id: "github" as const, label: "GitHub" },
    { id: "discord" as const, label: "Discord" },
    ...(googleWorkspaces.length > 0 ? [{ id: "google" as const, label: "Google" }] : []),
  ];

  return (
    <div className="space-y-6">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <h2 className="text-3xl font-bold">External Groups</h2>
        <p className="mt-2 text-slate-400">
          Manage registered external groups and their links to ViaAccess groups.
        </p>
      </div>

      {/* Tab bar */}
      <div className="flex gap-1 rounded-2xl border border-slate-800 bg-slate-900/40 p-1">
        {tabs.map((t) => (
          <button
            key={t.id}
            onClick={() => setTab(t.id)}
            className={`flex-1 rounded-xl py-2 text-sm font-medium transition ${
              tab === t.id ? "bg-blue-600 text-white" : "text-slate-400 hover:text-white"
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* ── GitHub ── */}
      {tab === "github" && <section className="space-y-6">

        {(teamsError || orgsError) && (
          <div className="rounded-2xl border border-amber-900/50 bg-amber-950/20 p-4 text-sm text-amber-400">
            You don't have access to GitHub external groups. Ask an admin to grant you access to the GitHub tenant.
          </div>
        )}

        {(loadingTeams || loadingOrgs || loadingAvailableOrgs) && <p className="text-sm text-slate-400">Loading…</p>}

        {/* Per-org sections — one for each configured org (editors only, after load) */}
        {isEditor && !loadingAvailableOrgs && !loadingTeams && !loadingOrgs && availableOrgs.map((availOrg) => {
          const registeredOrg = registeredOrgs.find((o) => o.org === availOrg.org);
          const orgTeamsForOrg = availOrg.teams;
          const unregisteredOrgTeams = orgTeamsForOrg.filter((t) => !registeredSlugs.has(t.slug));
          const registeredOrgTeams = registeredTeams.filter((t) => t.org === availOrg.org);

          return (
            <div key={availOrg.org} className="space-y-3">
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                Available from {availOrg.org}
              </p>

              {/* The org itself */}
              {registeredOrg ? (
                <ExternalGroupCard
                  label="GitHub Org"
                  name={registeredOrg.name}
                  subtitle={registeredOrg.org}
                  memberships={registeredOrg.memberships}
                  groups={groups}
                  onSync={() => syncGitHubOrg.mutate(registeredOrg.id)}
                  syncing={syncGitHubOrg.isPending}
                  onAddGroup={(groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: registeredOrg.id })}
                  onRemoveMembership={(id) => deleteGitHubOrgMembership.mutate(id)}
                  isEditor={isEditor}
                />
              ) : (
                <div className="flex items-center justify-between rounded-2xl border border-slate-800 bg-slate-950 px-5 py-4">
                  <div>
                    <div className="font-medium">{availOrg.org}</div>
                    <div className="mt-0.5 text-sm text-slate-400">GitHub organization</div>
                  </div>
                  <button
                    onClick={() => registerGitHubOrg.mutate({ org: availOrg.org, name: availOrg.org })}
                    disabled={registerGitHubOrg.isPending}
                    className="rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white transition hover:bg-blue-500 disabled:opacity-50"
                  >
                    Register
                  </button>
                </div>
              )}

              {/* Registered teams in this org */}
              {registeredOrgTeams.map((team) => (
                <ExternalGroupCard
                  key={team.id}
                  label="GitHub Team"
                  name={team.name}
                  subtitle={`@${team.slug}`}
                  memberships={team.memberships}
                  groups={groups}
                  onSync={() => syncGitHub.mutate(team.id)}
                  syncing={syncGitHub.isPending}
                  onAddGroup={(groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id })}
                  onRemoveMembership={(id) => deleteGitHubMembership.mutate(id)}
                  isEditor={isEditor}
                />
              ))}

              {/* Unregistered teams in this org */}
              {unregisteredOrgTeams.map((team) => (
                <div
                  key={team.id}
                  className="flex items-center justify-between rounded-2xl border border-dashed border-slate-700 bg-slate-950/50 px-5 py-4"
                >
                  <div>
                    <div className="font-medium text-slate-300">{team.name}</div>
                    <div className="mt-0.5 text-sm text-slate-500">
                      @{team.slug}{team.description && ` · ${team.description}`}
                    </div>
                  </div>
                  <button
                    onClick={() => setImportModal({ team, groupName: team.name })}
                    className="rounded-lg border border-slate-700 px-3 py-1.5 text-sm text-slate-300 transition hover:border-blue-500 hover:text-white"
                  >
                    Import
                  </button>
                </div>
              ))}
            </div>
          );
        })}

        {/* Fallback: show registered items flat when not an editor, or when availableOrgs didn't cover everything */}
        {(!isEditor || (isEditor && availableOrgs.length === 0 && !loadingAvailableOrgs)) && !teamsError && registeredTeams.length > 0 && (
          <div className="space-y-3">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-400">Registered Teams</p>
            {registeredTeams.map((team) => (
              <ExternalGroupCard
                key={team.id}
                label="GitHub Team"
                name={team.name}
                subtitle={`@${team.slug} · ${team.org}`}
                memberships={team.memberships}
                groups={groups}
                onSync={() => syncGitHub.mutate(team.id)}
                syncing={syncGitHub.isPending}
                onAddGroup={(groupId) => createGitHubMembership.mutate({ groupId, externalGroupId: team.id })}
                onRemoveMembership={(id) => deleteGitHubMembership.mutate(id)}
                isEditor={isEditor}
              />
            ))}
          </div>
        )}
        {(!isEditor || (isEditor && availableOrgs.length === 0 && !loadingAvailableOrgs)) && !orgsError && registeredOrgs.length > 0 && (
          <div className="space-y-3">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-400">Registered Orgs</p>
            {registeredOrgs.map((org) => (
              <ExternalGroupCard
                key={org.id}
                label="GitHub Org"
                name={org.name}
                subtitle={org.org}
                memberships={org.memberships}
                groups={groups}
                onSync={() => syncGitHubOrg.mutate(org.id)}
                syncing={syncGitHubOrg.isPending}
                onAddGroup={(groupId) => createGitHubOrgMembership.mutate({ groupId, externalGroupId: org.id })}
                onRemoveMembership={(id) => deleteGitHubOrgMembership.mutate(id)}
                isEditor={isEditor}
              />
            ))}
          </div>
        )}

        {availableOrgsError && (
          <div className="rounded-2xl border border-red-900/50 bg-red-950/30 p-4 text-sm text-red-400">
            Could not load org info. Check that <code className="rounded bg-slate-800 px-1 text-xs">GITHUB_TOKEN</code> and <code className="rounded bg-slate-800 px-1 text-xs">GITHUB_ORG</code> are configured.
          </div>
        )}
      </section>}

      {/* ── Discord ── */}
      {tab === "discord" && <section className="space-y-3">

        {discordError && (
          <div className="rounded-2xl border border-amber-900/50 bg-amber-950/20 p-4 text-sm text-amber-400">
            You don't have access to Discord external groups. Ask an admin to grant you access to the Discord tenant.
          </div>
        )}

        {/* Registered servers */}
        {!discordError && discordServers.length > 0 && (
          <div className="space-y-3">
            <p className="text-xs font-medium uppercase tracking-wider text-slate-500">Registered Servers</p>
            {discordServers.map((server) => (
              <ExternalGroupCard
                key={server.id}
                label="Discord Server"
                name={server.name}
                subtitle={`Guild ID: ${server.guildId}`}
                memberships={server.memberships}
                groups={groups}
                onSync={() => syncDiscord.mutate(server.id)}
                syncing={syncDiscord.isPending}
                onAddGroup={(groupId) => createDiscordMembership.mutate({ groupId, externalGroupId: server.id })}
                onRemoveMembership={(id) => deleteDiscordMembership.mutate(id)}
                isEditor={isEditor}
              />
            ))}
          </div>
        )}

        {/* Available guilds from bot */}
        {!discordError && <div className="space-y-2">
          <p className="text-xs font-medium uppercase tracking-wider text-slate-500">Available from Bot</p>
          {loadingDiscordGuilds && <p className="text-sm text-slate-400">Loading guilds…</p>}
          {!loadingDiscordGuilds && discordGuilds.length === 0 && discordServers.length === 0 && (
            <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-4 text-center text-sm text-slate-500">
              Bot is not in any Discord servers, or no bot token configured.
            </div>
          )}
          {!loadingDiscordGuilds && discordGuilds.length === 0 && discordServers.length > 0 && (
            <p className="text-sm text-slate-500">All bot guilds are already registered.</p>
          )}
          {discordGuilds.map((guild) => (
            <div key={guild.guildId} className="flex items-center justify-between rounded-2xl border border-slate-800 bg-slate-950 px-5 py-4">
              <div>
                <div className="font-medium">{guild.name}</div>
                <div className="mt-0.5 text-sm text-slate-400">Guild ID: {guild.guildId}</div>
              </div>
              {isEditor && (
                <button
                  onClick={() => registerDiscordServer.mutate({ guildId: guild.guildId, name: guild.name })}
                  disabled={registerDiscordServer.isPending}
                  className="rounded-lg bg-indigo-600 px-3 py-1.5 text-sm text-white transition hover:bg-indigo-500 disabled:opacity-50"
                >
                  Register
                </button>
              )}
            </div>
          ))}
        </div>}
      </section>}

      {/* ── Google Workspace ── */}
      {tab === "google" && <section className="space-y-3">
        {googleError && (
          <div className="rounded-2xl border border-amber-900/50 bg-amber-950/20 p-4 text-sm text-amber-400">
            You don't have access to Google Workspace external groups. Ask an admin to grant you access to the Google tenant.
          </div>
        )}
        {loadingGoogle && <p className="text-sm text-slate-400">Loading…</p>}
        {!loadingGoogle && !googleError && googleWorkspaces.length === 0 && (
          <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-6 text-center text-sm text-slate-500">
            No Google Workspace domains registered yet. Use{" "}
            <code className="rounded bg-slate-800 px-1 text-xs">registerGoogleWorkspace</code> mutation in GraphiQL.
          </div>
        )}
        {googleWorkspaces.map((workspace) => (
          <ExternalGroupCard
            key={workspace.id}
            label="Google Workspace"
            name={workspace.name}
            subtitle={workspace.domain}
            memberships={workspace.memberships}
            groups={groups}
            onSync={() => syncGoogle.mutate(workspace.id)}
            syncing={syncGoogle.isPending}
            onAddGroup={(groupId) => createGoogleMembership.mutate({ groupId, externalGroupId: workspace.id })}
            onRemoveMembership={(id) => deleteGoogleMembership.mutate(id)}
            isEditor={isEditor}
          />
        ))}
      </section>}

      {/* Import modal */}
      {importModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[460px] rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-xl font-semibold">Import @{importModal.team.slug}</h3>
              <button onClick={() => setImportModal(null)} className="text-slate-400 hover:text-white">✕</button>
            </div>
            <p className="mb-4 text-sm text-slate-400">
              This will register the external group and create a linked ViaAccess group.
            </p>
            <div className="mb-4">
              <label className="mb-1.5 block text-sm text-slate-400">ViaAccess group name</label>
              <input
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none"
                value={importModal.groupName}
                onChange={(e) => setImportModal((p) => p && { ...p, groupName: e.target.value })}
              />
            </div>
            {doImport.isError && (
              <p className="mb-3 text-sm text-red-400">Import failed. Please try again.</p>
            )}
            <div className="flex gap-3">
              <button
                onClick={() =>
                  doImport.mutate({
                    teamSlug: importModal.team.slug,
                    groupName: importModal.groupName.trim(),
                    org: registeredTeams[0]?.org ?? "",
                  })
                }
                disabled={!importModal.groupName.trim() || doImport.isPending}
                className="flex-1 rounded-lg bg-blue-600 py-2 text-white hover:bg-blue-500 disabled:opacity-50"
              >
                {doImport.isPending ? "Importing…" : "Import"}
              </button>
              <button
                onClick={() => setImportModal(null)}
                className="flex-1 rounded-lg border border-slate-700 py-2 text-slate-300 hover:bg-slate-900"
              >
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function ExternalGroupCard({
  label,
  name,
  subtitle,
  memberships,
  groups,
  onSync,
  syncing,
  onAddGroup,
  onRemoveMembership,
  isEditor = false,
}: {
  label: string;
  name: string;
  subtitle: string;
  memberships?: Membership[];
  groups: Group[];
  onSync: () => void;
  syncing: boolean;
  onAddGroup: (groupId: string) => void;
  onRemoveMembership: (membershipId: string) => void;
  isEditor?: boolean;
}) {
  const [addingGroup, setAddingGroup] = useState(false);
  const [selectedGroupId, setSelectedGroupId] = useState("");

  const membershipList = memberships ?? [];
  const linkedGroupIds = new Set(membershipList.map((m) => m.groupId));
  const availableGroups = groups.filter((g) => !linkedGroupIds.has(g.id));

  // Decode GlobalID for comparison — memberships store raw UUIDs, groups have GlobalIDs
  const internalId = (globalId: string) => {
    try { return atob(globalId).split(":").slice(1).join(":"); } catch { return globalId; }
  };
  const groupName = (groupId: string) =>
    groups.find((g) => internalId(g.id) === groupId)?.name ?? groupId.slice(0, 8) + "…";

  const syncStatuses = membershipList.map((m) => m.syncStatus);
  const overallStatus = syncStatuses.includes("FAILED") ? "FAILED"
    : syncStatuses.includes("DEGRADED") ? "DEGRADED"
    : syncStatuses.includes("PENDING") ? "PENDING"
    : syncStatuses.length > 0 ? "HEALTHY"
    : null;

  return (
    <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
      <div className="flex items-start justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <span className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-400">{label}</span>
            <span className="font-semibold">{name}</span>
          </div>
          <div className="mt-0.5 text-sm text-slate-400">{subtitle}</div>
        </div>
        <div className="flex items-center gap-2">
          {overallStatus && (
            <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${SYNC_STATUS_COLORS[overallStatus] ?? "bg-slate-700 text-slate-300"}`}>
              {SYNC_STATUS_LABELS[overallStatus] ?? overallStatus}
            </span>
          )}
          {isEditor && (
            <button
              onClick={onSync}
              disabled={syncing}
              className="rounded-lg border border-slate-700 px-3 py-1 text-xs text-blue-400 hover:border-slate-500 hover:text-blue-300 disabled:opacity-50 transition"
            >
              Sync
            </button>
          )}
        </div>
      </div>

      <div className="mt-4 space-y-2">
        <div className="flex items-center justify-between">
          <span className="text-xs font-medium uppercase tracking-wider text-slate-500">
            Linked ViaAccess Groups
          </span>
          {isEditor && (
            <button
              onClick={() => { setAddingGroup(true); setSelectedGroupId(""); }}
              className="text-xs text-blue-400 hover:text-blue-300"
            >
              + Add Group
            </button>
          )}
        </div>

        {membershipList.length === 0 && !addingGroup && (
          <p className="text-sm text-slate-600">No groups linked — members won't be provisioned.</p>
        )}

        {membershipList.map((m) => (
          <div key={m.id} className="flex items-center justify-between rounded-lg bg-slate-900 px-3 py-2">
            <span className="text-sm text-slate-200">{groupName(m.groupId)}</span>
            <div className="flex items-center gap-3">
              <span className={`rounded-full px-2 py-0.5 text-xs ${SYNC_STATUS_COLORS[m.syncStatus] ?? "bg-slate-700 text-slate-300"}`}>
                {SYNC_STATUS_LABELS[m.syncStatus] ?? m.syncStatus}
              </span>
              {isEditor && (
                <button
                  onClick={() => onRemoveMembership(m.id)}
                  className="text-xs text-red-400 hover:text-red-300"
                >
                  Unlink
                </button>
              )}
            </div>
          </div>
        ))}

        {addingGroup && isEditor && (
          <div className="flex items-center gap-2 pt-1">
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
                if (selectedGroupId) {
                  onAddGroup(selectedGroupId);
                  setAddingGroup(false);
                }
              }}
              disabled={!selectedGroupId}
              className="rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white hover:bg-blue-500 disabled:opacity-50"
            >
              Link
            </button>
            <button
              onClick={() => setAddingGroup(false)}
              className="text-sm text-slate-400 hover:text-white"
            >
              Cancel
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
