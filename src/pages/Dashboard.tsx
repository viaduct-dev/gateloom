import { useQuery } from "@tanstack/react-query";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import { computeSyncHealth, type SyncHealth } from "@/lib/sync-health";
import { executeGraphQL, GET_GROUPS_WITH_SUMMARY, type NodeCollection } from "@/lib/graphql";

interface GroupMember {
  id: string;
}

interface AccessSummaryEntry {
  id: string;
  groupType: string;
  groupName: string;
  syncStatus: string;
}

interface ExternalGroupAccessResponse {
  id: string;
  externalGroup: {
    groupType: string;
    name: string;
  };
  syncStatus: string;
}

interface Group {
  id: string;
  name: string;
  status: string;
  members: GroupMember[];
  accessSummary: AccessSummaryEntry[];
}

interface GroupResponse extends Omit<Group, "members" | "accessSummary"> {
  members: NodeCollection<GroupMember>;
  externalAccesses: NodeCollection<ExternalGroupAccessResponse>;
}

function groupSyncHealth(group: Group): SyncHealth {
  return computeSyncHealth([group]);
}

const SYNC_BADGE: Record<SyncHealth, { label: string; cls: string }> = {
  healthy:  { label: "Synced",    cls: "bg-emerald-500/10 text-emerald-400" },
  syncing:  { label: "Pending",   cls: "bg-yellow-500/10 text-yellow-400" },
  degraded: { label: "Degraded",  cls: "bg-orange-500/10 text-orange-400" },
  failed:   { label: "Failed",    cls: "bg-red-500/10 text-red-400" },
  unknown:  { label: "No syncs",  cls: "bg-slate-700 text-slate-400" },
};

export default function Dashboard() {
  const { isAdmin } = useImpersonation();

  const { data } = useQuery({
    queryKey: ["dashboard"],
    queryFn: () => executeGraphQL<{
      groups: NodeCollection<GroupResponse>;
      githubTeams: { id: string }[];
      githubOrgs: { id: string }[];
      discordServers: { id: string }[];
      googleWorkspaces: { id: string }[];
    }>(GET_GROUPS_WITH_SUMMARY),
  });

  const groups = (data?.groups.nodes ?? []).map((group) => ({
    ...group,
    members: group.members.nodes,
    accessSummary: group.externalAccesses.nodes.map((access) => ({
      id: access.id,
      groupType: access.externalGroup.groupType,
      groupName: access.externalGroup.name,
      syncStatus: access.syncStatus,
    })),
  }));
  const health = computeSyncHealth(groups);

  const totalMembers = groups.reduce((sum, g) => sum + g.members.length, 0);

  const providers = [
    ((data?.githubTeams?.length ?? 0) + (data?.githubOrgs?.length ?? 0)) > 0 ? "GitHub" : null,
    (data?.discordServers?.length ?? 0) > 0 ? "Discord" : null,
    (data?.googleWorkspaces?.length ?? 0) > 0 ? "Google" : null,
  ].filter(Boolean) as string[];

  const failedSyncs = groups.flatMap((g) =>
    (g.accessSummary ?? []).filter((e) => e.syncStatus === "FAILED" || e.syncStatus === "EXHAUSTED")
  );

  const healthConfig = {
    healthy:  { label: "All Synced",  color: "text-emerald-400", dot: "bg-emerald-400", detail: "All external group memberships are in sync." },
    syncing:  { label: "Syncing",     color: "text-yellow-400",  dot: "bg-yellow-400",  detail: "Sync jobs are queued or running." },
    degraded: { label: "Degraded",    color: "text-orange-400",  dot: "bg-orange-400",  detail: "Some syncs are degraded — retrying." },
    failed:   { label: "Sync Failed", color: "text-red-400",     dot: "bg-red-500",     detail: `${failedSyncs.length} sync${failedSyncs.length !== 1 ? "s" : ""} failed. Check External Groups for details.` },
    unknown:  { label: "No Syncs",    color: "text-slate-400",   dot: "bg-slate-500",   detail: "No external groups registered yet." },
  }[health];

  return (
    <div className="space-y-8">
      <section className="grid grid-cols-1 gap-6 md:grid-cols-2 xl:grid-cols-3">
        <MetricCard
          title="Permission Groups"
          value={groups.length.toString()}
          subtitle="Active groups"
        />
        <MetricCard
          title="Total Members"
          value={totalMembers.toString()}
          subtitle="Across all groups"
        />
        <MetricCard
          title="Connected Providers"
          value={providers.length.toString()}
          subtitle={providers.join(", ") || "None configured"}
        />
      </section>

      <div className={`rounded-3xl border p-6 ${
        health === "failed"   ? "border-red-900/60 bg-red-950/20" :
        health === "degraded" ? "border-orange-900/60 bg-orange-950/20" :
        health === "syncing"  ? "border-yellow-900/60 bg-yellow-950/20" :
        health === "healthy"  ? "border-emerald-900/40 bg-emerald-950/10" :
        "border-slate-800 bg-slate-900/40"
      }`}>
        <div className="flex items-center gap-3">
          <div className={`h-3 w-3 rounded-full ${healthConfig.dot} ${health === "syncing" ? "animate-pulse" : ""}`} />
          <span className={`text-lg font-semibold ${healthConfig.color}`}>{healthConfig.label}</span>
        </div>
        <p className="mt-2 text-sm text-slate-400">{healthConfig.detail}</p>
      </div>

      {groups.length > 0 && (
        <section className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
          <h2 className="mb-6 text-xl font-semibold">Active Groups</h2>
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            {groups.slice(0, 6).map((group) => {
              const syncHealth = groupSyncHealth(group);
              const badge = SYNC_BADGE[syncHealth];
              const unhealthyEntries = (group.accessSummary ?? []).filter(
                (e) => e.syncStatus !== "HEALTHY"
              );
              return (
                <div
                  key={group.id}
                  className={`rounded-2xl border p-5 ${
                    syncHealth === "failed"   ? "border-red-900/50 bg-red-950/10" :
                    syncHealth === "degraded" ? "border-orange-900/50 bg-orange-950/10" :
                    syncHealth === "syncing"  ? "border-yellow-900/50 bg-yellow-950/10" :
                    "border-slate-800 bg-slate-950"
                  }`}
                >
                  <div className="mb-2 flex items-center justify-between">
                    <h3 className="font-semibold">{group.name}</h3>
                    <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${badge.cls}`}>
                      {badge.label}
                    </span>
                  </div>
                  <p className="text-sm text-slate-400">
                    {group.members.length} member{group.members.length !== 1 ? "s" : ""}
                    {(group.accessSummary?.length ?? 0) > 0 &&
                      ` · ${group.accessSummary.length} external group${group.accessSummary.length !== 1 ? "s" : ""}`}
                  </p>
                  {isAdmin && unhealthyEntries.length > 0 && (
                    <div className="mt-3 space-y-1.5">
                      {unhealthyEntries.map((e) => (
                        <div key={e.id} className="rounded-lg bg-slate-900 px-3 py-2 text-xs">
                          <span className="text-slate-400">{e.groupName}</span>
                          {e.lastError && (
                            <p className="mt-0.5 text-orange-300/80 break-words">{e.lastError}</p>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>
      )}
    </div>
  );
}

function MetricCard({
  title,
  value,
  subtitle,
}: {
  title: string;
  value: string;
  subtitle: string;
}) {
  return (
    <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
      <div className="text-sm text-slate-400">{title}</div>
      <div className="mt-3 text-4xl font-bold tracking-tight">{value}</div>
      <div className="mt-2 text-sm text-slate-500">{subtitle}</div>
    </div>
  );
}
