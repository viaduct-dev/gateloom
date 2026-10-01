import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import { computeSyncHealth, type SyncHealth } from "@/lib/sync-health";
import {
  connectionNodes,
  GET_DASHBOARD_SUMMARY,
  GET_CONNECTED_PROVIDERS,
  GET_GROUPS_WITH_SUMMARY,
  GROUP_PAGE_SIZE,
  type Connection,
} from "@/lib/graphql";
import { createPageQueryExecutor } from "@/lib/page-query";

const executePageQuery = createPageQueryExecutor("GetDashboardPage");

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
  members: Connection<GroupMember>;
  externalAccesses: Connection<ExternalGroupAccessResponse>;
}

interface DashboardPage {
  groups: Connection<GroupResponse>;
}

interface ConnectedProviders {
  githubTeams: { id: string }[];
  githubOrgs: { id: string }[];
  discordServers: { id: string }[];
  googleWorkspaces: { id: string }[];
}

interface DashboardSummary {
  groupCount: number;
  memberCount: number;
  connectedProviderCount: number;
  syncHealth: SyncHealth;
  failedSyncCount: number;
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

  const { data: summaryData } = useQuery({
    queryKey: ["dashboardSummary"],
    queryFn: () => executePageQuery<{ dashboardSummary: DashboardSummary }>(GET_DASHBOARD_SUMMARY),
  });

  const groupsQuery = useInfiniteQuery({
    queryKey: ["dashboard"],
    queryFn: ({ pageParam }) => executePageQuery<DashboardPage>(GET_GROUPS_WITH_SUMMARY, {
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

  const { data: providerData } = useQuery({
    queryKey: ["connectedProviders"],
    queryFn: () => executePageQuery<ConnectedProviders>(GET_CONNECTED_PROVIDERS),
    enabled: isAdmin,
  });
  const groups = (groupsQuery.data?.pages.flatMap((page) => connectionNodes(page.groups)) ?? []).map((group) => ({
    ...group,
    members: connectionNodes(group.members),
    accessSummary: connectionNodes(group.externalAccesses).map((access) => ({
      id: access.id,
      groupType: access.externalGroup.groupType,
      groupName: access.externalGroup.name,
      syncStatus: access.syncStatus,
    })),
  }));
  const health = computeSyncHealth(groups);
  const summary = summaryData?.dashboardSummary;
  const globalHealth = summary?.syncHealth ?? health;
  const totalMembers = summary?.memberCount ?? groups.reduce((sum, g) => sum + g.members.length, 0);

  const providers = [
    ((providerData?.githubTeams?.length ?? 0) + (providerData?.githubOrgs?.length ?? 0)) > 0 ? "GitHub" : null,
    (providerData?.discordServers?.length ?? 0) > 0 ? "Discord" : null,
    (providerData?.googleWorkspaces?.length ?? 0) > 0 ? "Google" : null,
  ].filter(Boolean) as string[];

  const failedSyncs = groups.flatMap((g) =>
    (g.accessSummary ?? []).filter((e) => e.syncStatus === "FAILED" || e.syncStatus === "EXHAUSTED")
  );

  const healthConfig = {
    healthy:  { label: "All Synced",  color: "text-emerald-400", dot: "bg-emerald-400", detail: "All external group memberships are in sync." },
    syncing:  { label: "Syncing",     color: "text-yellow-400",  dot: "bg-yellow-400",  detail: "Sync jobs are queued or running." },
    degraded: { label: "Degraded",    color: "text-orange-400",  dot: "bg-orange-400",  detail: "Some syncs are degraded — retrying." },
    failed:   { label: "Sync Failed", color: "text-red-400",     dot: "bg-red-500",     detail: `${summary?.failedSyncCount ?? failedSyncs.length} sync${(summary?.failedSyncCount ?? failedSyncs.length) !== 1 ? "s" : ""} failed. Check External Groups for details.` },
    unknown:  { label: "No Syncs",    color: "text-slate-400",   dot: "bg-slate-500",   detail: "No external groups registered yet." },
  }[globalHealth];

  return (
    <div className="space-y-8">
      <section className="grid grid-cols-1 gap-6 md:grid-cols-2 xl:grid-cols-3">
        <MetricCard
          title="Permission Groups"
          value={(summary?.groupCount ?? groups.length).toString()}
          subtitle="Active groups"
        />
        <MetricCard
          title="Total Members"
          value={totalMembers.toString()}
          subtitle="Across all groups"
        />
        <MetricCard
          title="Connected Providers"
          value={(summary?.connectedProviderCount ?? providers.length).toString()}
          subtitle={providers.join(", ") || (summary?.connectedProviderCount ? "Configured providers" : "None configured")}
        />
      </section>

      <div className={`rounded-3xl border p-6 ${
        globalHealth === "failed"   ? "border-red-900/60 bg-red-950/20" :
        globalHealth === "degraded" ? "border-orange-900/60 bg-orange-950/20" :
        globalHealth === "syncing"  ? "border-yellow-900/60 bg-yellow-950/20" :
        globalHealth === "healthy"  ? "border-emerald-900/40 bg-emerald-950/10" :
        "border-slate-800 bg-slate-900/40"
      }`}>
        <div className="flex items-center gap-3">
          <div className={`h-3 w-3 rounded-full ${healthConfig.dot} ${globalHealth === "syncing" ? "animate-pulse" : ""}`} />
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
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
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
