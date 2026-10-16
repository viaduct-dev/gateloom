import { useState } from "react";
import { BACKEND_URL } from "@/lib/backend-url";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL, connectionNodes, type Connection, GET_GOOGLE_GROUPS, REGISTER_GOOGLE_GROUP,
  CREATE_GOOGLE_GROUP_MEMBERSHIP, DELETE_GOOGLE_GROUP_MEMBERSHIP,
  SYNC_GOOGLE_GROUP, GET_GOOGLE_GROUP_SYNC_JOB, PermissionError,
} from "@/lib/graphql";

interface Mapping { id: string; groupId: string; syncStatus: string }
interface GoogleGroup { id: string; name: string; email: string; domain: string; memberships: Mapping[]; latestSyncJob?: Job }
interface InternalGroup { id: string; name: string }
interface Job { id: string; status: string; action: string; planSummary?: string; lastError?: string }

function internalId(id: string) {
  try { return atob(id).split(":").slice(1).join(":"); } catch { return id; }
}

const endpoint = `${BACKEND_URL}/graphql/google`;

export default function GoogleGroupsPanel() {
  const cache = useQueryClient();
  const [domain, setDomain] = useState("");
  const [email, setEmail] = useState("");
  const [jobId, setJobId] = useState<string | null>(null);
  const query = useInfiniteQuery({
    queryKey: ["googleGroups"],
    queryFn: ({ pageParam }) => executeGraphQL<{ googleGroupSimulation: boolean; canManageGoogle: boolean; googleGroups: GoogleGroup[]; availableGateloomGroups: Connection<InternalGroup> }>(GET_GOOGLE_GROUPS, { first: 50, after: pageParam }, endpoint),
    initialPageParam: null as string | null,
    getNextPageParam: (page) => page.availableGateloomGroups?.pageInfo.hasNextPage ? page.availableGateloomGroups.pageInfo.endCursor : undefined,
    retry: (count, error) => count < 2 && !(error instanceof PermissionError),
    refetchInterval: (q) => q.state.data?.pages[0]?.googleGroups?.some((g) =>
      ["PENDING", "RUNNING", "FAILED"].includes(g.latestSyncJob?.status ?? "") || g.memberships.some((m) => m.syncStatus === "PENDING")) ? 3000 : false,
  });
  const refresh = () => {
    cache.invalidateQueries({ queryKey: ["googleGroups"] });
    cache.invalidateQueries({ queryKey: ["dashboardSummary"] });
    cache.invalidateQueries({ queryKey: ["dashboard"] });
  };
  const register = useMutation({
    mutationFn: () => executeGraphQL(REGISTER_GOOGLE_GROUP, { input: { domain: domain.trim(), email: email.trim() } }, endpoint),
    onSuccess: () => { setEmail(""); refresh(); },
  });
  const add = useMutation({
    mutationFn: (input: { externalGroupId: string; groupId: string }) => executeGraphQL(CREATE_GOOGLE_GROUP_MEMBERSHIP, { input }, endpoint),
    onSuccess: refresh,
  });
  const remove = useMutation({
    mutationFn: (membershipId: string) => executeGraphQL(DELETE_GOOGLE_GROUP_MEMBERSHIP, { input: { membershipId } }, endpoint),
    onSuccess: refresh,
  });
  const sync = useMutation({
    mutationFn: (variables: { externalGroupId: string; preview: boolean }) =>
      executeGraphQL<{ syncGoogleGroup: { syncJob: { id: string } } }>(SYNC_GOOGLE_GROUP, variables, endpoint),
    onSuccess: (data) => { setJobId(data.syncGoogleGroup.syncJob.id); refresh(); },
  });
  const job = useQuery({
    queryKey: ["googleGroupSyncJob", jobId],
    queryFn: () => executeGraphQL<{ syncJob: Job }>(GET_GOOGLE_GROUP_SYNC_JOB, { id: jobId }, endpoint),
    enabled: !!jobId,
    refetchInterval: (q) => ["SUCCEEDED", "EXHAUSTED", "ABANDONED", "BLOCKED"].includes(q.state.data?.syncJob?.status ?? "") ? false : 2000,
  });
  if (query.error instanceof PermissionError) return null;
  const error = query.error ?? register.error ?? add.error ?? remove.error ?? sync.error ?? job.error;
  const canManage = query.data?.pages[0]?.canManageGoogle ?? false;
  const simulation = query.data?.pages[0]?.googleGroupSimulation ?? false;
  const targets = query.data?.pages[0]?.googleGroups ?? [];
  const groups = query.data?.pages.flatMap((page) => connectionNodes(page.availableGateloomGroups)) ?? [];
  const inputClass = "rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm";
  const buttonClass = "rounded-lg border border-slate-700 px-3 py-2 text-sm hover:border-blue-500 disabled:opacity-50";

  return (
    <section className="space-y-4" aria-labelledby="google-groups-heading">
      <div>
        <h3 id="google-groups-heading" className="text-xl font-semibold">Google Groups</h3>
        <p className="mt-1 text-sm text-slate-400">Sync membership into existing Google Groups. Your organization controls what those groups can access.</p>
      </div>
      {simulation && <div className="space-y-2 rounded-lg border border-amber-700 bg-amber-950/30 p-3 text-sm">
        <p>Google simulation is enabled. Membership changes affect local test state only.</p>
        <p>Sample group: docs@gateloom.test. Owner: owner@gateloom.test. Unmanaged member: unmanaged@gateloom.test.</p>
        {canManage && <button type="button" className={buttonClass} onClick={() => { setDomain("gateloom.test"); setEmail("docs@gateloom.test"); }}>Use sample group</button>}
      </div>}
      {canManage && (
        <form className="flex flex-wrap gap-3" onSubmit={(e) => { e.preventDefault(); register.mutate(); }}>
          <input aria-label="Google Workspace domain" placeholder="example.com" required className={inputClass} value={domain} onChange={(e) => setDomain(e.target.value)} />
          <input aria-label="Google Group email" placeholder="engineering@example.com" type="email" required className={inputClass} value={email} onChange={(e) => setEmail(e.target.value)} />
          <button className={buttonClass} disabled={register.isPending}>{register.isPending ? "Registering…" : "Register Google Group"}</button>
        </form>
      )}
      {error && <p role="alert" className="text-sm text-red-400">{error.message}</p>}
      {query.isLoading && <p className="text-sm text-slate-400">Loading Google Groups…</p>}
      {!query.isLoading && !targets.length && !query.error && <p className="text-sm text-slate-500">No Google Groups registered.</p>}
      <div className="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
        {targets.map((target) => (
          <div key={target.id} className="space-y-3 rounded-3xl border border-slate-800 bg-slate-900/60 p-6">
            <h4 className="font-semibold">{target.name}</h4>
            <p className="text-sm text-slate-400">{target.email}</p>
            {target.latestSyncJob && <p className="text-sm text-slate-400">
              Latest {target.latestSyncJob.action === "PREVIEW_ASSET" ? "preview" : "sync"}: {target.latestSyncJob.status}
              {target.latestSyncJob.lastError && ` — ${target.latestSyncJob.lastError}`}
              {target.latestSyncJob.planSummary && ` — ${target.latestSyncJob.planSummary}`}
            </p>}
            {target.memberships.map((mapping) => (
              <div key={mapping.id} className="flex items-center justify-between gap-2 text-sm">
                <span>{groups.find((g) => internalId(g.id) === mapping.groupId)?.name ?? mapping.groupId}</span>
                <span className="text-slate-400">{mapping.syncStatus}</span>
                {canManage && <button className={buttonClass} disabled={remove.isPending} onClick={() => remove.mutate(mapping.id)}>Remove</button>}
              </div>
            ))}
            {canManage && (
              <>
                <select aria-label={`Add Gateloom group to ${target.name}`} className={inputClass} value="" disabled={add.isPending}
                  onChange={(e) => { if (e.target.value) add.mutate({ externalGroupId: target.id, groupId: e.target.value }); }}>
                  <option value="">Add Gateloom group…</option>
                  {groups.filter((g) => !target.memberships.some((m) => m.groupId === internalId(g.id))).map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
                </select>
                <div className="flex gap-2">
                  <button className={buttonClass} disabled={sync.isPending} onClick={() => sync.mutate({ externalGroupId: target.id, preview: true })}>Preview</button>
                  <button className={buttonClass} disabled={sync.isPending} onClick={() => sync.mutate({ externalGroupId: target.id, preview: false })}>Sync membership</button>
                </div>
              </>
            )}
          </div>
        ))}
      </div>
      {query.hasNextPage && <button className={buttonClass} disabled={query.isFetchingNextPage} onClick={() => query.fetchNextPage()}>Load more Gateloom groups</button>}
      {job.data?.syncJob && <p role="status" className="text-sm text-slate-300">
        {job.data.syncJob.action === "PREVIEW_ASSET" ? "Membership preview" : "Membership sync"}: {job.data.syncJob.status}
        {job.data.syncJob.lastError && ` — ${job.data.syncJob.lastError}`}
        {job.data.syncJob.planSummary && ` — ${job.data.syncJob.planSummary}`}
      </p>}
    </section>
  );
}
