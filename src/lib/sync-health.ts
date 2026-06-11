export interface SyncHealthGroup {
  accessSummary?: Array<{
    syncStatus: string;
  }>;
}

export type SyncHealth = "healthy" | "syncing" | "degraded" | "failed" | "unknown";

export function computeSyncHealth(groups: SyncHealthGroup[]): SyncHealth {
  const statuses = groups.flatMap((group) =>
    (group.accessSummary ?? []).map((entry) => entry.syncStatus)
  );
  if (statuses.length === 0) return "unknown";
  if (statuses.some((status) => status === "FAILED" || status === "EXHAUSTED")) return "failed";
  if (statuses.some((status) => status === "DEGRADED")) return "degraded";
  if (statuses.some((status) => status === "PENDING" || status === "RUNNING")) return "syncing";
  return "healthy";
}
