import { useState } from "react";
import { useInfiniteQuery, useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import {
  executeGraphQL,
  connectionNodes,
  type Connection,
  type PageInfo,
  GROUP_PAGE_SIZE,
  PERSON_PAGE_SIZE,
  GET_GROUPS_WITH_SUMMARY,
  GET_GROUP_MEMBERS_PAGE,
  GET_GROUP_EXTERNAL_ACCESSES_PAGE,
  GET_PERSONS,
  CREATE_GROUP_VIAACCESS,
  ADD_GROUP_MEMBER_VIAACCESS,
  REMOVE_GROUP_MEMBER_VIAACCESS,
  GET_GITHUB_TEAMS,
  GET_GITHUB_ORGS_WITH_MEMBERSHIPS,
  GET_DISCORD_SERVERS,
  CREATE_GITHUB_TEAM_MEMBERSHIP,
  DELETE_GITHUB_TEAM_MEMBERSHIP,
  CREATE_GITHUB_ORG_MEMBERSHIP,
  DELETE_GITHUB_ORG_MEMBERSHIP,
  CREATE_DISCORD_SERVER_MEMBERSHIP,
  DELETE_DISCORD_SERVER_MEMBERSHIP,
  CLEAR_GROUP,
  DELETE_GROUP,
  SYNC_EXTERNAL_GROUP,
  UPDATE_GROUP,
} from "@/lib/graphql";
import { createPageQueryExecutor } from "@/lib/page-query";

const executePageQuery = createPageQueryExecutor("GetGroupsPage");

interface GroupMember {
  id: string;
  person: Person;
  joinedAt: string;
}

interface AccessSummaryEntry {
  id: string;
  externalGroupId: string;
  groupType: string;
  groupName: string;
  externalId: string;
  permission: string;
  syncStatus: string;
}

interface ExternalGroupAccessResponse {
  id: string;
  externalGroup: {
    id: string;
    groupType: string;
    name: string;
    externalId: string;
  };
  permission: string;
  syncStatus: string;
}

interface Group {
  id: string;
  name: string;
  description?: string;
  status: string;
  createdAt: string;
  members: GroupMember[];
  membersPageInfo: PageInfo;
  accessSummary: AccessSummaryEntry[];
  accessSummaryPageInfo: PageInfo;
}

interface GroupResponse extends Omit<Group, "members" | "accessSummary"> {
  members: Connection<GroupMember>;
  externalAccesses: Connection<ExternalGroupAccessResponse>;
}

interface GroupsPage {
  groups: Connection<GroupResponse>;
}

interface Person {
  id: string;
  displayName?: string;
  email?: string;
  authUserId?: string;
}

interface GitHubTeam {
  id: string;
  name: string;
  org: string;
  slug: string;
  createdAt: string;
}

interface AsanaProject {
  id: string;
  name: string;
  gid: string;
  createdAt: string;
}

interface UpdateGroupResult {
  updateGroup: {
    group: {
      name: string;
      description?: string;
    } | null;
  };
}

export default function Groups() {
  const { isAdmin } = useImpersonation();
  const queryClient = useQueryClient();
  const [selectedGroup, setSelectedGroup] = useState<Group | null>(null);
  const [showCreate, setShowCreate] = useState(false);
  const [newGroupName, setNewGroupName] = useState("");
  const [newGroupDesc, setNewGroupDesc] = useState("");
  const [addPersonId, setAddPersonId] = useState("");
  const [nestedPageLoading, setNestedPageLoading] = useState<"members" | "access" | null>(null);

  // Add-link form state
  const [showAddLink, setShowAddLink] = useState(false);
  const [addLinkProvider, setAddLinkProvider] = useState<"github_team" | "github_org" | "discord">("github_team");
  const [addLinkExternalId, setAddLinkExternalId] = useState("");

  // Confirmation dialog state
  const [showClearConfirm, setShowClearConfirm] = useState(false);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const [editingName, setEditingName] = useState(false);
  const [editName, setEditName] = useState("");
  const [editDesc, setEditDesc] = useState("");

  const groupsQuery = useInfiniteQuery({
    queryKey: ["groups"],
    queryFn: ({ pageParam }) => executePageQuery<GroupsPage>(GET_GROUPS_WITH_SUMMARY, {
      first: GROUP_PAGE_SIZE,
      after: pageParam,
      nestedFirst: GROUP_PAGE_SIZE,
    }),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.groups.pageInfo.hasNextPage
        ? lastPage.groups.pageInfo.endCursor ?? undefined
        : undefined,
  });

  const personsQuery = useInfiniteQuery({
    queryKey: ["persons"],
    enabled: isAdmin,
    queryFn: ({ pageParam }) => executePageQuery<{ persons: Connection<Person> }>(GET_PERSONS, {
      first: PERSON_PAGE_SIZE,
      after: pageParam,
    }),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.persons.pageInfo.hasNextPage
        ? lastPage.persons.pageInfo.endCursor ?? undefined
        : undefined,
  });

  const { data: githubTeamsData } = useQuery({
    queryKey: ["githubTeams"],
    queryFn: () => executePageQuery<{ githubTeams: GitHubTeam[] }>(GET_GITHUB_TEAMS),
    enabled: isAdmin && !!selectedGroup,
  });

  const { data: githubOrgsData } = useQuery({
    queryKey: ["githubOrgsWithMemberships"],
    queryFn: () => executePageQuery<{ githubOrgs: { id: string; name: string; org: string }[] }>(GET_GITHUB_ORGS_WITH_MEMBERSHIPS),
    enabled: isAdmin && !!selectedGroup,
  });

  const { data: discordServersData } = useQuery({
    queryKey: ["discordServers"],
    queryFn: () => executePageQuery<{ discordServers: { id: string; name: string; guildId: string }[] }>(GET_DISCORD_SERVERS),
    enabled: isAdmin && !!selectedGroup,
  });

  const createGroup = useMutation({
    mutationFn: (vars: { name: string; description?: string }) =>
      executeGraphQL(CREATE_GROUP_VIAACCESS, vars),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setShowCreate(false);
      setNewGroupName("");
      setNewGroupDesc("");
    },
  });

  const addMember = useMutation({
    mutationFn: (vars: { groupId: string; personId: string }) =>
      executeGraphQL(ADD_GROUP_MEMBER_VIAACCESS, vars),
    onSuccess: (_, vars) => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setAddPersonId("");
      // Add member to modal immediately and mark external groups as sync pending
      if (selectedGroup && selectedGroup.id === vars.groupId) {
        const personObj = persons.find((p) => p.id === vars.personId) ?? { id: vars.personId };
        const newMember = {
          id: `tmp-${vars.personId}`,
          person: personObj as Person,
          joinedAt: new Date().toISOString(),
        };
        setSelectedGroup({
          ...selectedGroup,
          members: [...selectedGroup.members, newMember],
          accessSummary: selectedGroup.accessSummary.map((e) => ({
            ...e,
            syncStatus: "PENDING",
          })),
        });
      }
    },
  });

  const removeMember = useMutation({
    mutationFn: (vars: { groupId: string; personId: string }) =>
      executeGraphQL(REMOVE_GROUP_MEMBER_VIAACCESS, vars),
    onSuccess: (_, vars) => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      // Remove member from modal immediately and mark external groups as sync pending
      if (selectedGroup && selectedGroup.id === vars.groupId) {
        setSelectedGroup({
          ...selectedGroup,
          members: selectedGroup.members.filter((m) => m.person.id !== vars.personId),
          // Mark all linked external groups as pending — a sync job was enqueued
          accessSummary: selectedGroup.accessSummary.map((e) => ({
            ...e,
            syncStatus: "PENDING",
          })),
        });
      }
    },
  });

  const createGitHubMembership = useMutation({
    mutationFn: (vars: { input: { groupId: string; externalGroupId: string; permission: string } }) =>
      executeGraphQL(CREATE_GITHUB_TEAM_MEMBERSHIP, vars),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setShowAddLink(false);
      setAddLinkExternalId("");
    },
  });

  const deleteGitHubMembership = useMutation({
    mutationFn: (vars: { input: { id: string } }) =>
      executeGraphQL(DELETE_GITHUB_TEAM_MEMBERSHIP, vars),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["groups"] }),
  });

  const createGitHubOrgMembership = useMutation({
    mutationFn: (vars: { input: { groupId: string; externalGroupId: string; permission: string } }) =>
      executeGraphQL(CREATE_GITHUB_ORG_MEMBERSHIP, vars),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setShowAddLink(false);
      setAddLinkExternalId("");
    },
  });

  const deleteGitHubOrgMembership = useMutation({
    mutationFn: (vars: { input: { membershipId: string } }) =>
      executeGraphQL(DELETE_GITHUB_ORG_MEMBERSHIP, vars),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["groups"] }),
  });

  const createDiscordMembership = useMutation({
    mutationFn: (vars: { input: { groupId: string; externalGroupId: string } }) =>
      executeGraphQL(CREATE_DISCORD_SERVER_MEMBERSHIP, vars),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setShowAddLink(false);
      setAddLinkExternalId("");
    },
  });

  const deleteDiscordMembership = useMutation({
    mutationFn: (vars: { input: { membershipId: string } }) =>
      executeGraphQL(DELETE_DISCORD_SERVER_MEMBERSHIP, vars),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["groups"] }),
  });

  const deleteGroup = useMutation({
    mutationFn: (groupId: string) =>
      executeGraphQL(DELETE_GROUP, { groupId }),
    onSuccess: () => {
      setShowDeleteConfirm(false);
      setSelectedGroup(null);
      queryClient.invalidateQueries({ queryKey: ["groups"] });
    },
  });

  const clearGroup = useMutation({
    mutationFn: (vars: { groupId: string }) =>
      executeGraphQL(CLEAR_GROUP, vars),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setShowClearConfirm(false);
    },
  });

  const syncExternalGroup = useMutation({
    mutationFn: (vars: { externalGroupId: string }) =>
      executeGraphQL(SYNC_EXTERNAL_GROUP, vars),
    onSuccess: () => {
      // Poll for sync status update — the job runs async and takes a few seconds
      const poll = (remaining: number) => {
        queryClient.invalidateQueries({ queryKey: ["groups"] });
        if (remaining > 0) setTimeout(() => poll(remaining - 1), 3000);
      };
      poll(5);
    },
  });

  const updateGroup = useMutation({
    mutationFn: (vars: { groupId: string; name: string; description?: string }) =>
      executeGraphQL<UpdateGroupResult>(UPDATE_GROUP, { input: vars }),
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      setEditingName(false);
      // Update the open modal to reflect the new name immediately
      if (selectedGroup) {
        setSelectedGroup({ ...selectedGroup, name: data.updateGroup.group!.name, description: data.updateGroup.group!.description });
      }
    },
    onError: (err) => console.error("updateGroup error:", err),
  });

  const groups = (groupsQuery.data?.pages.flatMap((page) => connectionNodes(page.groups)) ?? []).map((group) => ({
    ...group,
    members: connectionNodes(group.members),
    membersPageInfo: group.members.pageInfo,
    accessSummary: connectionNodes(group.externalAccesses).map((access) => ({
      id: access.id,
      externalGroupId: access.externalGroup.id,
      groupType: access.externalGroup.groupType,
      groupName: access.externalGroup.name,
      externalId: access.externalGroup.externalId,
      permission: access.permission,
      syncStatus: access.syncStatus,
    })),
    accessSummaryPageInfo: group.externalAccesses.pageInfo,
  }));
  const persons = personsQuery.data?.pages.flatMap((page) => connectionNodes(page.persons)) ?? [];
  const githubTeams = githubTeamsData?.githubTeams ?? [];
  const githubOrgs = githubOrgsData?.githubOrgs ?? [];
  const discordServers = discordServersData?.discordServers ?? [];

  const loadMoreMembers = async () => {
    if (!selectedGroup || !selectedGroup.membersPageInfo.hasNextPage) return;
    setNestedPageLoading("members");
    try {
      const data = await executeGraphQL<{
        group: { members: Connection<GroupMember> } | null;
      }>(GET_GROUP_MEMBERS_PAGE, {
        id: selectedGroup.id,
        first: GROUP_PAGE_SIZE,
        after: selectedGroup.membersPageInfo.endCursor,
      });
      const page = data.group?.members;
      if (!page) return;
      setSelectedGroup((current) => current && {
        ...current,
        members: Array.from(
          new Map([...current.members, ...connectionNodes(page)].map((member) => [member.id, member])).values(),
        ),
        membersPageInfo: page.pageInfo,
      });
    } finally {
      setNestedPageLoading(null);
    }
  };

  const loadMoreAccesses = async () => {
    if (!selectedGroup || !selectedGroup.accessSummaryPageInfo.hasNextPage) return;
    setNestedPageLoading("access");
    try {
      const data = await executeGraphQL<{
        group: { externalAccesses: Connection<ExternalGroupAccessResponse> } | null;
      }>(GET_GROUP_EXTERNAL_ACCESSES_PAGE, {
        id: selectedGroup.id,
        first: GROUP_PAGE_SIZE,
        after: selectedGroup.accessSummaryPageInfo.endCursor,
      });
      const page = data.group?.externalAccesses;
      if (!page) return;
      const accesses = connectionNodes(page).map((access) => ({
        id: access.id,
        externalGroupId: access.externalGroup.id,
        groupType: access.externalGroup.groupType,
        groupName: access.externalGroup.name,
        externalId: access.externalGroup.externalId,
        permission: access.permission,
        syncStatus: access.syncStatus,
      }));
      setSelectedGroup((current) => current && {
        ...current,
        accessSummary: Array.from(
          new Map([...current.accessSummary, ...accesses].map((access) => [access.id, access])).values(),
        ),
        accessSummaryPageInfo: page.pageInfo,
      });
    } finally {
      setNestedPageLoading(null);
    }
  };

  const personLabel = (p: Person) => p.displayName ?? p.email ?? "Unknown";

  // accessSummary.externalGroupId is a raw UUID; server/team/org .id is a GlobalID.
  // Decode GlobalID to UUID for comparison.
  const decodeId = (globalId: string): string => {
    try { return atob(globalId).split(":").slice(1).join(":"); } catch { return globalId; }
  };

  // Linked external group IDs (as raw UUIDs) for the selected group, by type
  const linkedIds = (type: string) => new Set(
    (selectedGroup?.accessSummary ?? [])
      .filter((e) => e.groupType === type)
      .map((e) => e.externalGroupId)
  );

  const availableForAdd: { id: string; name: string }[] =
    addLinkProvider === "github_team"
      ? githubTeams.filter((t) => !linkedIds("GITHUB_TEAM").has(decodeId(t.id)))
      : addLinkProvider === "github_org"
      ? githubOrgs.filter((o) => !linkedIds("GITHUB_ORG").has(decodeId(o.id)))
      : discordServers.filter((s) => !linkedIds("DISCORD_ORG").has(decodeId(s.id)));

  function handleUnlink(entry: AccessSummaryEntry) {
    if (entry.groupType === "GITHUB_TEAM") {
      deleteGitHubMembership.mutate({ input: { id: entry.id } });
    } else if (entry.groupType === "GITHUB_ORG") {
      deleteGitHubOrgMembership.mutate({ input: { membershipId: entry.id } });
    } else if (entry.groupType === "DISCORD_ORG") {
      deleteDiscordMembership.mutate({ input: { membershipId: entry.id } });
    }
  }

  function handleAddLink() {
    if (!selectedGroup || !addLinkExternalId) return;
    if (addLinkProvider === "github_team") {
      createGitHubMembership.mutate({
        input: { groupId: selectedGroup.id, externalGroupId: addLinkExternalId, permission: "MEMBER" },
      });
    } else if (addLinkProvider === "github_org") {
      createGitHubOrgMembership.mutate({
        input: { groupId: selectedGroup.id, externalGroupId: addLinkExternalId, permission: "MEMBER" },
      });
    } else {
      createDiscordMembership.mutate({
        input: { groupId: selectedGroup.id, externalGroupId: addLinkExternalId },
      });
    }
  }

  return (
    <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
      <div className="mb-8 flex items-center justify-between">
        <div>
          <h2 className="text-3xl font-bold">Group Management</h2>
          <p className="mt-2 text-slate-400">
            Manage groups and their external group memberships.
          </p>
        </div>
        {isAdmin && (
          <button
            onClick={() => setShowCreate(true)}
            className="rounded-2xl bg-blue-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-blue-500"
          >
            + Create Group
          </button>
        )}
      </div>

      {groupsQuery.isLoading && (
        <p className="text-slate-400">Loading groups…</p>
      )}

      <div className="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
        {groups.map((group) => (
          <div
            key={group.id}
            className="rounded-2xl border border-slate-800 bg-slate-950 p-5 transition hover:border-slate-700"
          >
            <div className="mb-4 flex items-start justify-between">
              <div>
                <h3 className="font-semibold">{group.name}</h3>
                {group.description && (
                  <p className="text-sm text-slate-400">{group.description}</p>
                )}
              </div>
              {isAdmin && (
                <button
                  onClick={() => {
                    setSelectedGroup(group);
                    setShowAddLink(false);
                    setShowClearConfirm(false);
                    setShowDeleteConfirm(false);
                  }}
                  className="rounded-lg bg-slate-800 px-3 py-1 text-sm text-white transition hover:bg-slate-700"
                >
                  Manage
                </button>
              )}
            </div>

            <div className="space-y-2">
              {(group.accessSummary ?? []).length === 0 ? (
                <p className="text-sm text-slate-600">No access grants</p>
              ) : (
                (group.accessSummary ?? []).slice(0, 3).map((entry, i) => (
                  <div
                    key={i}
                    className="flex items-center justify-between rounded-lg bg-slate-900 px-3 py-2"
                  >
                    <div className="flex items-center gap-1.5 min-w-0">
                      <span className="rounded bg-slate-700 px-1.5 py-0.5 text-xs text-slate-400 shrink-0">
                        {entry.groupType === "GITHUB_TEAM" ? "GitHub Team" : entry.groupType === "GITHUB_ORG" ? "GitHub Org" : entry.groupType === "DISCORD_ORG" ? "Discord" : entry.groupType}
                      </span>
                      <span className="text-sm text-slate-300 truncate">{entry.groupName}</span>
                    </div>
                    <span className={`shrink-0 rounded-full px-2 py-0.5 text-xs font-medium ${
                      entry.syncStatus === "HEALTHY"  ? "bg-emerald-500/10 text-emerald-400" :
                      entry.syncStatus === "PENDING"  ? "bg-yellow-500/10 text-yellow-400" :
                      entry.syncStatus === "DEGRADED" ? "bg-orange-500/10 text-orange-400" :
                      entry.syncStatus === "FAILED"   ? "bg-red-500/10 text-red-400" :
                      "bg-slate-700 text-slate-400"
                    }`}>
                      {entry.syncStatus === "HEALTHY" ? "Synced" : entry.syncStatus === "PENDING" ? "Pending" : entry.syncStatus === "DEGRADED" ? "Degraded" : entry.syncStatus === "FAILED" ? "Failed" : entry.syncStatus}
                    </span>
                  </div>
                ))
              )}
              {(group.accessSummary ?? []).length > 3 && (
                <p className="text-xs text-slate-500">
                  +{(group.accessSummary ?? []).length - 3} more
                </p>
              )}
            </div>

            <div className="mt-3 text-xs text-slate-500">
              {group.members.length}{group.membersPageInfo.hasNextPage ? "+" : ""} member{group.members.length !== 1 ? "s" : ""}
            </div>
          </div>
        ))}
      </div>

      {groupsQuery.hasNextPage && (
        <div className="mt-6 flex justify-center">
          <button
            onClick={() => groupsQuery.fetchNextPage()}
            disabled={groupsQuery.isFetchingNextPage}
            className="rounded-xl border border-slate-700 px-4 py-2 text-sm text-slate-300 transition hover:bg-slate-900 disabled:opacity-50"
          >
            {groupsQuery.isFetchingNextPage ? "Loading more groups…" : "Load more groups"}
          </button>
        </div>
      )}

      {/* Create Group Modal */}
      {showCreate && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[480px] rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-xl font-semibold">Create Group</h3>
              <button onClick={() => setShowCreate(false)} className="text-sm text-slate-400 hover:text-white">
                &#x2715;
              </button>
            </div>
            <div className="space-y-3">
              <input
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-4 py-2 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none"
                placeholder="Group name"
                value={newGroupName}
                onChange={(e) => setNewGroupName(e.target.value)}
              />
              <input
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-4 py-2 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none"
                placeholder="Description (optional)"
                value={newGroupDesc}
                onChange={(e) => setNewGroupDesc(e.target.value)}
              />
            </div>
            <div className="mt-4 flex gap-3">
              <button
                onClick={() => {
                  if (newGroupName.trim()) {
                    createGroup.mutate({
                      name: newGroupName.trim(),
                      description: newGroupDesc.trim() || undefined,
                    });
                  }
                }}
                disabled={!newGroupName.trim() || createGroup.isPending}
                className="flex-1 rounded-lg bg-blue-600 py-2 text-white transition hover:bg-blue-500 disabled:opacity-50"
              >
                {createGroup.isPending ? "Creating…" : "Create"}
              </button>
              <button
                onClick={() => setShowCreate(false)}
                className="flex-1 rounded-lg border border-slate-700 py-2 text-slate-300 hover:bg-slate-900"
              >
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Manage Group Modal */}
      {selectedGroup && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[640px] max-h-[85vh] overflow-y-auto rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-6 flex items-center justify-between">
              {editingName ? (
                <div className="flex flex-1 items-center gap-2 mr-3">
                  <input
                    className="flex-1 rounded-lg border border-slate-600 bg-slate-900 px-3 py-1.5 text-lg font-semibold text-white focus:border-blue-500 focus:outline-none"
                    value={editName}
                    onChange={(e) => setEditName(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === "Enter" && editName.trim()) {
                        updateGroup.mutate({ groupId: selectedGroup.id, name: editName.trim(), description: editDesc.trim() || undefined });
                      }
                      if (e.key === "Escape") setEditingName(false);
                    }}
                    autoFocus
                  />
                  <button
                    onClick={() => { if (editName.trim()) updateGroup.mutate({ groupId: selectedGroup.id, name: editName.trim(), description: editDesc.trim() || undefined }); }}
                    disabled={!editName.trim() || updateGroup.isPending}
                    className="rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white hover:bg-blue-500 disabled:opacity-50"
                  >
                    Save
                  </button>
                  <button onClick={() => setEditingName(false)} className="text-sm text-slate-400 hover:text-white">Cancel</button>
                  {updateGroup.isError && <span className="text-xs text-red-400">Save failed</span>}
                </div>
              ) : (
                <div className="flex items-center gap-2">
                  <h3 className="text-xl font-semibold">{selectedGroup.name}</h3>
                  {selectedGroup.name !== "Admins" && (
                    <button
                      onClick={() => { setEditName(selectedGroup.name); setEditDesc(selectedGroup.description ?? ""); setEditingName(true); }}
                      className="text-xs text-slate-500 hover:text-slate-300"
                      title="Rename group"
                    >
                      ✎
                    </button>
                  )}
                </div>
              )}
              <button
                onClick={() => { setSelectedGroup(null); setEditingName(false); }}
                className="text-sm text-slate-400 hover:text-white"
              >
                &#x2715;
              </button>
            </div>

            {/* Members section */}
            <div className="mb-6">
              <h4 className="mb-3 text-sm font-semibold uppercase tracking-wider text-slate-400">
                Members
              </h4>
              <div className="space-y-2">
                {selectedGroup.members.length === 0 && (
                  <p className="text-sm text-slate-500">No members yet.</p>
                )}
                {selectedGroup.members.map((m) => {
                  return (
                    <div
                      key={m.id}
                      className="flex items-center justify-between rounded-lg bg-slate-900 p-3"
                    >
                      <div>
                        <div className="font-medium">{personLabel(m.person)}</div>
                        {m.person.email && m.person.email !== personLabel(m.person) && (
                          <div className="text-sm text-slate-400">{m.person.email}</div>
                        )}
                      </div>
                      <button
                        onClick={() =>
                          removeMember.mutate({
                            groupId: selectedGroup.id,
                            personId: m.person.id,
                          })
                        }
                        className="text-sm text-red-400 transition hover:text-red-300"
                      >
                        Remove
                      </button>
                    </div>
                  );
                })}
              </div>
              {selectedGroup.membersPageInfo.hasNextPage && (
                <button
                  onClick={loadMoreMembers}
                  disabled={nestedPageLoading !== null}
                  className="mt-3 rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-300 hover:bg-slate-900 disabled:opacity-50"
                >
                  {nestedPageLoading === "members" ? "Loading more members…" : "Load more members"}
                </button>
              )}
              <div className="mt-3 flex gap-2">
                <select
                  className="flex-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white focus:border-blue-500 focus:outline-none"
                  value={addPersonId}
                  onChange={(e) => setAddPersonId(e.target.value)}
                >
                  <option value="">Select person to add…</option>
                  {persons
                    .filter(
                      (p) => !selectedGroup.members.some((m) => m.person.id === p.id)
                    )
                    .map((p) => (
                      <option key={p.id} value={p.id}>
                        {personLabel(p)}
                      </option>
                    ))}
                </select>
                <button
                  onClick={() => {
                    if (addPersonId) {
                      addMember.mutate({
                        groupId: selectedGroup.id,
                        personId: addPersonId,
                      });
                    }
                  }}
                  disabled={!addPersonId || addMember.isPending}
                  className="rounded-lg bg-blue-600 px-4 py-2 text-sm text-white transition hover:bg-blue-500 disabled:opacity-50"
                >
                  Add
                </button>
              </div>
            </div>

            {/* External Groups section */}
            <div className="mb-6">
              <div className="mb-3 flex items-center justify-between">
                <h4 className="text-sm font-semibold uppercase tracking-wider text-slate-400">
                  External Groups
                </h4>
                {!showAddLink && (
                  <button
                    onClick={() => {
                      setShowAddLink(true);
                      setAddLinkExternalId("");
                    }}
                    className="rounded-lg bg-slate-700 px-3 py-1 text-xs text-white hover:bg-slate-600"
                  >
                    + Add External Group
                  </button>
                )}
              </div>

              {(selectedGroup.accessSummary ?? []).length === 0 && !showAddLink && (
                <p className="text-sm text-slate-500">
                  No external groups linked. Add a GitHub team to provision this group there.
                </p>
              )}

              <div className="space-y-2">
                {(selectedGroup.accessSummary ?? []).map((entry) => (
                  <div key={entry.id} className="rounded-lg bg-slate-900 p-3">
                    <div className="flex items-center justify-between">
                      <div>
                        <span className="font-medium">{entry.groupName}</span>
                        <span className="ml-2 rounded bg-slate-800 px-1.5 py-0.5 text-xs text-slate-400">
                          {entry.groupType === "GITHUB_TEAM" ? "GitHub" : "Asana"}
                        </span>
                      </div>
                      <div className="flex items-center gap-3">
                        <SyncStatusBadge status={entry.syncStatus} />
                        <button
                          onClick={() => syncExternalGroup.mutate({ externalGroupId: entry.externalGroupId })}
                          disabled={syncExternalGroup.isPending}
                          className="text-xs text-blue-400 hover:text-blue-300 disabled:opacity-50"
                          title="Force sync to external provider"
                        >
                          Sync
                        </button>
                        <button
                          onClick={() => handleUnlink(entry)}
                          className="text-xs text-red-400 hover:text-red-300"
                        >
                          Unlink
                        </button>
                      </div>
                    </div>
                    <div className="mt-0.5 text-xs text-slate-500">{entry.externalId}</div>
                  </div>
                ))}
              </div>
              {selectedGroup.accessSummaryPageInfo.hasNextPage && (
                <button
                  onClick={loadMoreAccesses}
                  disabled={nestedPageLoading !== null}
                  className="mt-3 rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-300 hover:bg-slate-900 disabled:opacity-50"
                >
                  {nestedPageLoading === "access" ? "Loading more external groups…" : "Load more external groups"}
                </button>
              )}

              {/* Add external group form */}
              {showAddLink && (
                <div className="mt-3 rounded-xl border border-slate-700 bg-slate-900/60 p-4 space-y-3">
                  <div>
                    <label className="mb-1 block text-xs text-slate-400">Type</label>
                    <select
                      className="w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white focus:border-blue-500 focus:outline-none"
                      value={addLinkProvider}
                      onChange={(e) => {
                        setAddLinkProvider(e.target.value as typeof addLinkProvider);
                        setAddLinkExternalId("");
                      }}
                    >
                      <option value="github_team">GitHub Team</option>
                      <option value="github_org">GitHub Org</option>
                      <option value="discord">Discord Server</option>
                    </select>
                  </div>
                  <div>
                    <label className="mb-1 block text-xs text-slate-400">
                      {addLinkProvider === "github_team" ? "GitHub Team" : addLinkProvider === "github_org" ? "GitHub Org" : "Discord Server"}
                    </label>
                    <select
                      className="w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white focus:border-blue-500 focus:outline-none"
                      value={addLinkExternalId}
                      onChange={(e) => setAddLinkExternalId(e.target.value)}
                    >
                      <option value="">Select…</option>
                      {availableForAdd.map((item) => (
                        <option key={item.id} value={item.id}>
                          {item.name}
                        </option>
                      ))}
                    </select>
                    {availableForAdd.length === 0 && (
                      <p className="mt-1 text-xs text-slate-500">All available are already linked.</p>
                    )}
                  </div>

                  {(createGitHubMembership.isError || createGitHubOrgMembership.isError || createDiscordMembership.isError) && (
                    <p className="text-xs text-red-400">Failed to add external group. Please try again.</p>
                  )}

                  <div className="flex gap-2">
                    <button
                      onClick={handleAddLink}
                      disabled={
                        !addLinkExternalId ||
                        createGitHubMembership.isPending ||
                        createGitHubOrgMembership.isPending ||
                        createDiscordMembership.isPending
                      }
                      className="flex-1 rounded-lg bg-blue-600 py-2 text-sm text-white hover:bg-blue-500 disabled:opacity-50"
                    >
                      {createGitHubMembership.isPending || createGitHubOrgMembership.isPending || createDiscordMembership.isPending
                        ? "Adding…"
                        : "Add External Group"}
                    </button>
                    <button
                      onClick={() => setShowAddLink(false)}
                      className="flex-1 rounded-lg border border-slate-700 py-2 text-sm text-slate-300 hover:bg-slate-900"
                    >
                      Cancel
                    </button>
                  </div>
                </div>
              )}
            </div>

            {/* Clear External Memberships */}
            <div className="border-t border-slate-800 pt-4">
              {!showClearConfirm ? (
                <button
                  onClick={() => setShowClearConfirm(true)}
                  className="rounded-lg border border-red-900/60 bg-red-950/30 px-4 py-2 text-sm text-red-400 transition hover:bg-red-900/50 hover:text-red-300"
                >
                  Clear External Memberships
                </button>
              ) : (
                <div className="rounded-xl border border-red-900/60 bg-red-950/20 p-4 space-y-3">
                  <p className="text-sm text-red-300">
                    This will remove all ViaAccess-managed memberships from all linked external
                    groups. The group, its members, and external group links will remain. Continue?
                  </p>
                  {clearGroup.isError && (
                    <p className="text-xs text-red-400">Operation failed. Please try again.</p>
                  )}
                  <div className="flex gap-2">
                    <button
                      onClick={() => clearGroup.mutate({ groupId: selectedGroup.id })}
                      disabled={clearGroup.isPending}
                      className="flex-1 rounded-lg bg-red-800 py-2 text-sm text-white hover:bg-red-700 disabled:opacity-50"
                    >
                      {clearGroup.isPending ? "Clearing…" : "Yes, Clear"}
                    </button>
                    <button
                      onClick={() => setShowClearConfirm(false)}
                      className="flex-1 rounded-lg border border-slate-700 py-2 text-sm text-slate-300 hover:bg-slate-900"
                    >
                      Cancel
                    </button>
                  </div>
                </div>
              )}
            </div>

            {/* Delete Group — not available for the Admins group */}
            {selectedGroup.name !== "Admins" && <div className="border-t border-slate-800 pt-4">
              {!showDeleteConfirm ? (
                <button
                  onClick={() => setShowDeleteConfirm(true)}
                  className="rounded-lg border border-red-600/60 bg-red-950/40 px-4 py-2 text-sm text-red-400 transition hover:bg-red-900/60 hover:text-red-300"
                >
                  Delete Group
                </button>
              ) : (
                <div className="rounded-xl border border-red-600/60 bg-red-950/30 p-4 space-y-3">
                  <p className="text-sm font-medium text-red-300">Delete "{selectedGroup.name}"?</p>
                  <p className="text-xs text-red-400/80">
                    This will remove all members from linked external groups (GitHub, Discord, etc.)
                    via sync jobs, then permanently delete the group. This cannot be undone.
                  </p>
                  {deleteGroup.isError && (
                    <p className="text-xs text-red-400">Delete failed. Please try again.</p>
                  )}
                  <div className="flex gap-2">
                    <button
                      onClick={() => deleteGroup.mutate(selectedGroup.id)}
                      disabled={deleteGroup.isPending}
                      className="flex-1 rounded-lg bg-red-700 py-2 text-sm font-medium text-white hover:bg-red-600 disabled:opacity-50"
                    >
                      {deleteGroup.isPending ? "Deleting…" : "Yes, delete"}
                    </button>
                    <button
                      onClick={() => setShowDeleteConfirm(false)}
                      className="flex-1 rounded-lg border border-slate-700 py-2 text-sm text-slate-300 hover:bg-slate-900"
                    >
                      Cancel
                    </button>
                  </div>
                </div>
              )}
            </div>}
          </div>
        </div>
      )}
    </div>
  );
}

const SYNC_STATUS_LABELS: Record<string, string> = {
  HEALTHY: "Synced",
  PENDING: "Sync pending",
  DEGRADED: "Sync degraded",
  FAILED: "Sync failed",
};

function SyncStatusBadge({ status }: { status: string }) {
  const colors: Record<string, string> = {
    HEALTHY: "bg-emerald-500/10 text-emerald-400",
    PENDING: "bg-yellow-500/10 text-yellow-400",
    DEGRADED: "bg-orange-500/10 text-orange-400",
    FAILED: "bg-red-500/10 text-red-400",
  };
  return (
    <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${colors[status] ?? "bg-slate-700 text-slate-300"}`}>
      {SYNC_STATUS_LABELS[status] ?? status}
    </span>
  );
}
