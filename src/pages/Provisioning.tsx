import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL,
  GET_ORG_TEAMS,
  GET_GITHUB_TEAM_ASSETS,
  HAS_TENANT_PERMISSION,
} from "@/lib/graphql";
import { createPageQueryExecutor } from "@/lib/page-query";

const executePageQuery = createPageQueryExecutor("GetProvisioningPage");

const DIRECT_IMPORT_TEAM = `
  mutation DirectImportTeam($input: DirectImportTeamInput!) {
    directImportTeam(input: $input) {
      userErrors { message code field }
      group { id name status }
    }
  }
`;

interface OrgTeam {
  id: string;
  slug: string;
  name: string;
  description?: string;
}

interface GitHubTeamAsset {
  id: string;
  name: string;
  org: string;
  slug: string;
  createdAt: string;
}

interface ImportModal {
  teams: OrgTeam[];
  groupNames: Record<string, string>;
}

export default function Provisioning() {
  const queryClient = useQueryClient();
  const [selectedSlugs, setSelectedSlugs] = useState<Set<string>>(new Set());
  const [importModal, setImportModal] = useState<ImportModal | null>(null);
  const [importResults, setImportResults] = useState<{ name: string; success: boolean; error?: string }[]>([]);

  const { data: editorPermData } = useQuery({
    queryKey: ["hasTenantPermission", "github", "EDITOR"],
    queryFn: () =>
      executePageQuery<{ hasTenantPermission: boolean }>(HAS_TENANT_PERMISSION, {
        tenantName: "github",
        permission: "EDITOR",
      }),
  });
  const isEditor = editorPermData?.hasTenantPermission ?? false;

  const { data: orgTeamsData, isLoading: loadingOrgTeams, error: orgTeamsError } = useQuery({
    queryKey: ["orgTeams"],
    queryFn: () => executePageQuery<{ orgTeams: OrgTeam[] }>(GET_ORG_TEAMS),
    enabled: isEditor,
  });

  const { data: registeredTeamsData } = useQuery({
    queryKey: ["githubTeamAssets"],
    queryFn: () => executePageQuery<{ githubTeams: GitHubTeamAsset[] }>(GET_GITHUB_TEAM_ASSETS),
    enabled: isEditor,
  });

  const doImport = useMutation({
    mutationFn: async ({ teams, groupNames }: { teams: OrgTeam[]; groupNames: Record<string, string> }) => {
      const results: { name: string; success: boolean; error?: string }[] = [];
      const org = registeredTeamsData?.githubTeams?.[0]?.org ?? "";
      for (const team of teams) {
        try {
          await executeGraphQL(DIRECT_IMPORT_TEAM, {
            input: {
              teamSlug: team.slug,
              groupName: groupNames[team.slug] ?? team.name,
              org,
            },
          });
          results.push({ name: groupNames[team.slug] ?? team.name, success: true });
        } catch (error: unknown) {
          const message = error instanceof Error ? error.message : "Import failed";
          results.push({ name: groupNames[team.slug] ?? team.name, success: false, error: message });
        }
      }
      return results;
    },
    onSuccess: (results) => {
      setImportResults(results);
      setImportModal(null);
      setSelectedSlugs(new Set());
      queryClient.invalidateQueries({ queryKey: ["githubTeamAssets"] });
      queryClient.invalidateQueries({ queryKey: ["groups"] });
    },
  });

  const orgTeams = orgTeamsData?.orgTeams ?? [];
  const registeredSlugs = new Set((registeredTeamsData?.githubTeams ?? []).map((t) => t.slug));

  const toggleSlug = (slug: string) =>
    setSelectedSlugs((prev) => {
      const next = new Set(prev);
      if (next.has(slug)) {
        next.delete(slug);
      } else {
        next.add(slug);
      }
      return next;
    });

  if (!isEditor) {
    return (
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <h2 className="text-3xl font-bold">Import</h2>
        <p className="mt-4 text-slate-400">You need GitHub Editor permissions to import teams.</p>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <h2 className="text-3xl font-bold">Import</h2>
        <p className="mt-2 text-slate-400">
          Import GitHub teams as ViaAccess groups. Select teams and click Import.
        </p>
      </div>

      {importResults.length > 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5 space-y-2">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-slate-300">Import Results</h3>
            <button onClick={() => setImportResults([])} className="text-xs text-slate-500 hover:text-white">Dismiss</button>
          </div>
          {importResults.map((r, i) => (
            <div key={i} className={`flex items-center gap-2 text-sm ${r.success ? "text-emerald-400" : "text-red-400"}`}>
              <span>{r.success ? "✓" : "✗"}</span>
              <span>{r.name}</span>
              {r.error && <span className="text-xs text-slate-500">{r.error}</span>}
            </div>
          ))}
        </div>
      )}

      {loadingOrgTeams && <p className="text-sm text-slate-400">Loading GitHub org teams…</p>}

      {orgTeamsError && (
        <div className="rounded-2xl border border-red-900/50 bg-red-950/30 p-4">
          <p className="text-sm text-red-400">
            Could not load org teams. Make sure{" "}
            <code className="rounded bg-slate-800 px-1 py-0.5 text-xs">GITHUB_TOKEN</code>{" "}
            and{" "}
            <code className="rounded bg-slate-800 px-1 py-0.5 text-xs">GITHUB_ORG</code>{" "}
            are configured on the backend.
          </p>
        </div>
      )}

      {!loadingOrgTeams && !orgTeamsError && orgTeams.length === 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-6 text-center text-sm text-slate-500">
          No teams found in the GitHub org.
        </div>
      )}

      {orgTeams.length > 0 && (
        <div className="flex items-center justify-between">
          <p className="text-xs text-slate-500">
            {selectedSlugs.size} of {orgTeams.filter((t) => !registeredSlugs.has(t.slug)).length} unregistered selected
          </p>
          <button
            onClick={() => {
              const unregistered = orgTeams.filter((t) => !registeredSlugs.has(t.slug));
              setSelectedSlugs(
                selectedSlugs.size === unregistered.length
                  ? new Set()
                  : new Set(unregistered.map((t) => t.slug))
              );
            }}
            className="text-xs text-blue-400 hover:text-blue-300"
          >
            {selectedSlugs.size === orgTeams.filter((t) => !registeredSlugs.has(t.slug)).length
              ? "Deselect all"
              : "Select all unregistered"}
          </button>
        </div>
      )}

      <div className="space-y-3">
        {orgTeams.map((team) => {
          const isRegistered = registeredSlugs.has(team.slug);
          const isSelected = selectedSlugs.has(team.slug);
          return (
            <div
              key={team.id}
              className={`rounded-2xl border bg-slate-950 p-5 transition ${
                isSelected ? "border-blue-600" : "border-slate-800"
              } ${isRegistered ? "opacity-60" : "cursor-pointer hover:border-slate-600"}`}
              onClick={() => { if (!isRegistered) toggleSlug(team.slug); }}
            >
              <div className="flex items-center gap-4">
                {!isRegistered && (
                  <input
                    type="checkbox"
                    checked={isSelected}
                    onChange={() => {}}
                    onClick={(e) => e.stopPropagation()}
                    className="h-4 w-4 shrink-0 accent-blue-500"
                  />
                )}
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-2">
                    <span className="font-medium">{team.name}</span>
                    {isRegistered && (
                      <span className="rounded-full bg-emerald-500/10 px-2 py-0.5 text-xs text-emerald-400">
                        Imported
                      </span>
                    )}
                  </div>
                  <div className="mt-0.5 text-sm text-slate-400">
                    @{team.slug}{team.description && ` · ${team.description}`}
                  </div>
                </div>
              </div>
            </div>
          );
        })}
      </div>

      {selectedSlugs.size > 0 && (
        <div className="sticky bottom-4">
          <button
            onClick={() => {
              const teams = orgTeams.filter((t) => selectedSlugs.has(t.slug));
              setImportModal({
                teams,
                groupNames: Object.fromEntries(teams.map((t) => [t.slug, t.name])),
              });
            }}
            className="w-full rounded-xl bg-blue-600 py-3 text-sm font-medium text-white shadow-lg transition hover:bg-blue-500"
          >
            Import {selectedSlugs.size} team{selectedSlugs.size !== 1 ? "s" : ""}…
          </button>
        </div>
      )}

      {/* Import confirmation modal */}
      {importModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[520px] max-h-[80vh] flex flex-col rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-4 flex items-center justify-between shrink-0">
              <h3 className="text-xl font-semibold">
                Import {importModal.teams.length} team{importModal.teams.length !== 1 ? "s" : ""}
              </h3>
              <button onClick={() => setImportModal(null)} className="text-sm text-slate-400 hover:text-white">✕</button>
            </div>
            <p className="mb-4 text-sm text-slate-400 shrink-0">
              Each team will be registered as an external group and a matching ViaAccess group will be created and linked.
            </p>
            <div className="mb-4 space-y-3 overflow-y-auto">
              {importModal.teams.map((team) => (
                <div key={team.slug} className="rounded-xl border border-slate-800 bg-slate-900 p-3">
                  <div className="mb-1.5 text-xs text-slate-400">@{team.slug}</div>
                  <input
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none"
                    placeholder="Group name"
                    value={importModal.groupNames[team.slug] ?? team.name}
                    onChange={(e) =>
                      setImportModal((p) =>
                        p && { ...p, groupNames: { ...p.groupNames, [team.slug]: e.target.value } }
                      )
                    }
                  />
                </div>
              ))}
            </div>
            {doImport.isError && (
              <p className="mb-3 text-sm text-red-400 shrink-0">Import failed. Please try again.</p>
            )}
            <div className="flex gap-3 shrink-0">
              <button
                onClick={() => doImport.mutate({ teams: importModal.teams, groupNames: importModal.groupNames })}
                disabled={
                  importModal.teams.some((t) => !(importModal.groupNames[t.slug] ?? t.name).trim()) ||
                  doImport.isPending
                }
                className="flex-1 rounded-lg bg-blue-600 py-2 text-white hover:bg-blue-500 disabled:opacity-50"
              >
                {doImport.isPending ? "Importing…" : `Import ${importModal.teams.length} team${importModal.teams.length !== 1 ? "s" : ""}`}
              </button>
              <button onClick={() => setImportModal(null)} className="flex-1 rounded-lg border border-slate-700 py-2 text-slate-300 hover:bg-slate-900">
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
