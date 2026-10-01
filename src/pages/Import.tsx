import { useState } from "react";
import { useInfiniteQuery, useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  connectionNodes,
  executeGraphQL,
  GET_GITHUB_TEAM_ASSETS,
  GET_ORG_TEAMS,
  REGISTER_GITHUB_TEAM,
  IMPORT_GITHUB_TEAM,
  IMPORT_PROVIDER_IDENTITIES,
  GET_PERSONS,
  PERSON_PAGE_SIZE,
  type Connection,
  CREATE_GROUP_VIAACCESS,
} from "@/lib/graphql";
import { createPageQueryExecutor } from "@/lib/page-query";

const executePageQuery = createPageQueryExecutor("GetImportPage");

interface OrgTeam {
  id: string;
  slug: string;
  name: string;
  description?: string;
  membersCount: number;
}

interface GitHubTeamAsset {
  id: string;
  name: string;
  org: string;
  slug: string;
  createdAt: string;
}

interface Person {
  id: string;
  displayName?: string;
  email?: string;
}

interface ImportSummary {
  imported: number;
  alreadyMapped: number;
  unmatched: number;
  unmatchedUsernames: string[];
}

interface TeamImportSummary {
  groupId: string;
  imported: number;
  alreadyMember: number;
}

interface RegisterModalState {
  team: OrgTeam;
  groupName: string;
}

export default function Import() {
  const queryClient = useQueryClient();
  const [lastImportSummary, setLastImportSummary] = useState<ImportSummary | null>(null);
  const [teamImportResults, setTeamImportResults] = useState<Record<string, TeamImportSummary>>({});
  const [registerModal, setRegisterModal] = useState<RegisterModalState | null>(null);

  const { data: orgTeamsData, isLoading: loadingOrgTeams, error: orgTeamsError } = useQuery({
    queryKey: ["orgTeams"],
    queryFn: () => executePageQuery<{ orgTeams: OrgTeam[] }>(GET_ORG_TEAMS),
  });

  const { data: registeredTeamsData } = useQuery({
    queryKey: ["githubTeamAssets"],
    queryFn: () => executePageQuery<{ githubTeams: GitHubTeamAsset[] }>(GET_GITHUB_TEAM_ASSETS),
  });

  const personsQuery = useInfiniteQuery({
    queryKey: ["persons"],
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

  const registerAndImport = useMutation({
    mutationFn: async ({ team, groupName }: { team: OrgTeam; groupName: string }) => {
      // 1. Register the GitHub team asset (org is read from GITHUB_ORG on the backend)
      const assetData = await executeGraphQL<{ registerGitHubTeam: { gitHubTeam: { id: string } } }>(
        REGISTER_GITHUB_TEAM,
        { input: { slug: team.slug, name: team.name } },
      );
      const assetId = assetData.registerGitHubTeam.gitHubTeam!.id;
      // 2. Create a ViaAccess group
      const groupData = await executeGraphQL<{ createGroup: { group: { id: string } } }>(
        CREATE_GROUP_VIAACCESS,
        { name: groupName }
      );
      const groupId = groupData.createGroup.group!.id;
      // 3. Import team members into the group and create the policy that links them
      const result = await executeGraphQL<{ importGitHubTeam: { teamImportSummary: TeamImportSummary } }>(
        IMPORT_GITHUB_TEAM,
        { input: { teamSlug: team.slug, groupId, assetId } }
      );
      return result.importGitHubTeam.teamImportSummary!;
    },
    onSuccess: (summary, { team }) => {
      setTeamImportResults((prev) => ({ ...prev, [team.slug]: summary }));
      setRegisterModal(null);
      queryClient.invalidateQueries({ queryKey: ["githubTeamAssets"] });
      queryClient.invalidateQueries({ queryKey: ["groups"] });
      queryClient.invalidateQueries({ queryKey: ["persons"] });
    },
  });

  const importMembers = useMutation({
    mutationFn: () =>
      executeGraphQL<{ importProviderIdentities: { importSummary: ImportSummary } }>(IMPORT_PROVIDER_IDENTITIES),
    onSuccess: (data) => {
      setLastImportSummary(data.importProviderIdentities.importSummary!);
      queryClient.invalidateQueries({ queryKey: ["persons"] });
    },
  });

  const orgTeams = orgTeamsData?.orgTeams ?? [];
  const registeredSlugs = new Set(
    (registeredTeamsData?.githubTeams ?? []).map((t) => t.slug)
  );
  const persons = personsQuery.data?.pages.flatMap((page) => connectionNodes(page.persons)) ?? [];

  return (
    <div className="space-y-8">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <h2 className="text-3xl font-bold">Import from GitHub</h2>
        <p className="mt-2 text-slate-400">
          Register GitHub org teams as ViaAccess groups and import their existing members.
        </p>
      </div>

      <div className="grid gap-8 xl:grid-cols-2">
        {/* Org Teams Panel */}
        <section className="rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
          <div className="mb-6">
            <h3 className="text-xl font-semibold">GitHub Org Teams</h3>
            <p className="mt-1 text-sm text-slate-400">
              Registering a team creates a matching ViaAccess group and imports its current members.
            </p>
          </div>

          {loadingOrgTeams && (
            <p className="text-sm text-slate-400">Loading teams from GitHub…</p>
          )}

          {orgTeamsError && (
            <div className="rounded-2xl border border-red-900/50 bg-red-950/30 p-4">
              <p className="text-sm text-red-400">
                Could not load org teams. Make sure{" "}
                <code className="rounded bg-slate-800 px-1 py-0.5 text-xs">GITHUB_TOKEN</code> and{" "}
                <code className="rounded bg-slate-800 px-1 py-0.5 text-xs">GITHUB_ORG</code>{" "}
                are set on the backend.
              </p>
            </div>
          )}

          {orgTeams.length === 0 && !loadingOrgTeams && !orgTeamsError && (
            <p className="text-sm text-slate-500">No teams found in GitHub org.</p>
          )}

          <div className="space-y-3">
            {orgTeams.map((team) => {
              const isRegistered = registeredSlugs.has(team.slug);
              const importResult = teamImportResults[team.slug];
              return (
                <div
                  key={team.id}
                  className="rounded-2xl border border-slate-800 bg-slate-950 p-4"
                >
                  <div className="flex items-center justify-between">
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2">
                        <span className="font-medium">{team.name}</span>
                        {isRegistered && (
                          <span className="rounded-full bg-emerald-500/10 px-2 py-0.5 text-xs text-emerald-400">
                            Registered
                          </span>
                        )}
                      </div>
                      <div className="mt-0.5 text-sm text-slate-400">
                        @{team.slug}
                        {team.description && ` · ${team.description}`}
                      </div>
                      <div className="mt-1 text-xs text-slate-500">
                        {team.membersCount} member{team.membersCount !== 1 ? "s" : ""}
                      </div>
                    </div>

                    {!isRegistered && (
                      <button
                        onClick={() =>
                          setRegisterModal({ team, groupName: team.name })
                        }
                        className="ml-4 shrink-0 rounded-lg bg-blue-600 px-3 py-1.5 text-sm text-white transition hover:bg-blue-500"
                      >
                        Register
                      </button>
                    )}
                  </div>

                  {importResult && (
                    <div className="mt-3 flex gap-3 border-t border-slate-800 pt-3">
                      <span className="text-sm text-emerald-400">
                        {importResult.imported} imported
                      </span>
                      {importResult.alreadyMember > 0 && (
                        <span className="text-sm text-slate-500">
                          {importResult.alreadyMember} already members
                        </span>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>

        {/* Import All Members Panel */}
        <section className="rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
          <div className="mb-6">
            <h3 className="text-xl font-semibold">Org Members</h3>
            <p className="mt-1 text-sm text-slate-400">
              Import all GitHub org members as Person records. Run this to ensure everyone
              has an identity mapping even if their team hasn't been registered yet.
            </p>
          </div>

          <div className="mb-6 rounded-2xl border border-slate-800 bg-slate-950 p-5">
            <div className="flex items-center justify-between">
              <div>
                <div className="text-4xl font-bold">{persons.length}</div>
                <div className="mt-1 text-sm text-slate-400">Persons in ViaAccess</div>
              </div>
              <button
                onClick={() => importMembers.mutate()}
                disabled={importMembers.isPending}
                className="rounded-2xl bg-blue-600 px-5 py-2.5 font-medium text-white transition hover:bg-blue-500 disabled:opacity-50"
              >
                {importMembers.isPending ? "Importing…" : "Import Members"}
              </button>
            </div>
          </div>

          {lastImportSummary && (
            <div className="rounded-2xl border border-slate-700 bg-slate-900 p-5">
              <h4 className="mb-3 font-semibold text-slate-200">Last Import Result</h4>
              <div className="grid grid-cols-2 gap-3">
                <SummaryItem
                  label="Imported"
                  value={lastImportSummary.imported}
                  color="text-emerald-400"
                />
                <SummaryItem
                  label="Already mapped"
                  value={lastImportSummary.alreadyMapped}
                  color="text-slate-300"
                />
                <SummaryItem
                  label="Unmatched"
                  value={lastImportSummary.unmatched}
                  color="text-yellow-400"
                />
              </div>
              {lastImportSummary.unmatchedUsernames.length > 0 && (
                <div className="mt-3">
                  <p className="mb-1 text-xs text-slate-500">Unmatched usernames:</p>
                  <div className="flex flex-wrap gap-1">
                    {lastImportSummary.unmatchedUsernames.map((u) => (
                      <code
                        key={u}
                        className="rounded bg-slate-800 px-1.5 py-0.5 text-xs text-slate-300"
                      >
                        {u}
                      </code>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {persons.length > 0 && (
            <div className="mt-5">
              <h4 className="mb-3 text-sm font-semibold uppercase tracking-wider text-slate-400">
                Existing Persons ({persons.length})
              </h4>
              <div className="max-h-72 space-y-2 overflow-y-auto">
                {persons.map((p) => (
                  <div
                    key={p.id}
                    className="flex items-center rounded-lg bg-slate-900 px-3 py-2"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-sm font-medium">
                        {p.displayName ?? p.email ?? p.id.slice(0, 8)}
                      </div>
                      {p.email && p.displayName && (
                        <div className="truncate text-xs text-slate-400">{p.email}</div>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </section>
      </div>

      {/* Register & Import Modal */}
      {registerModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[480px] rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-xl font-semibold">Register Team</h3>
              <button
                onClick={() => setRegisterModal(null)}
                className="text-sm text-slate-400 hover:text-white"
              >
                ✕
              </button>
            </div>

            <p className="mb-4 text-sm text-slate-400">
              This will register <strong className="text-white">@{registerModal.team.slug}</strong> as
              a GitHub team asset and create a ViaAccess group with all {registerModal.team.membersCount} current
              members imported.
            </p>

            <div className="mb-4">
              <label className="mb-1.5 block text-sm text-slate-400">ViaAccess group name</label>
              <input
                className="w-full rounded-lg border border-slate-700 bg-slate-900 px-4 py-2 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none"
                value={registerModal.groupName}
                onChange={(e) =>
                  setRegisterModal((prev) => prev && { ...prev, groupName: e.target.value })
                }
              />
            </div>

            {registerAndImport.isError && (
              <p className="mb-3 text-sm text-red-400">
                Import failed. Check that the backend has GitHub credentials configured.
              </p>
            )}

            <div className="flex gap-3">
              <button
                onClick={() =>
                  registerAndImport.mutate({
                    team: registerModal.team,
                    groupName: registerModal.groupName.trim(),
                  })
                }
                disabled={!registerModal.groupName.trim() || registerAndImport.isPending}
                className="flex-1 rounded-lg bg-blue-600 py-2 text-white transition hover:bg-blue-500 disabled:opacity-50"
              >
                {registerAndImport.isPending ? "Importing…" : "Register & Import"}
              </button>
              <button
                onClick={() => setRegisterModal(null)}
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

function SummaryItem({
  label,
  value,
  color,
}: {
  label: string;
  value: number;
  color: string;
}) {
  return (
    <div className="rounded-lg bg-slate-950 p-3">
      <div className={`text-2xl font-bold ${color}`}>{value}</div>
      <div className="mt-0.5 text-xs text-slate-500">{label}</div>
    </div>
  );
}
