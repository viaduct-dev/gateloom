import { useCallback, useSyncExternalStore } from "react";
import { useQueryClient } from "@tanstack/react-query";
import LoadingIndicator from "@/components/LoadingIndicator";

/** Show pending reads and failures without hiding already-loaded page content. */
export default function QueryStatus() {
  const client = useQueryClient();
  const cache = client.getQueryCache();
  const subscribe = useCallback((onChange: () => void) => cache.subscribe(onChange), [cache]);
  const status = useSyncExternalStore(subscribe, () => {
    // Ignore disabled queries and requests left over from pages we have left.
    const active = cache.findAll({ type: "active" });
    const fetching = active.filter((query) => query.state.fetchStatus === "fetching");
    if (fetching.length) {
      return fetching.some((query) => query.state.data === undefined) ? "loading" : "refreshing";
    }
    if (active.some((query) => query.state.fetchStatus === "paused")) return "offline";
    if (active.some((query) => query.state.status === "error")) return "error";
    return "idle";
  });

  if (status === "idle") return null;

  return (
    <div className="pointer-events-none fixed inset-x-0 bottom-6 z-50 flex justify-center px-4">
      <div className="pointer-events-auto max-w-lg rounded-2xl border border-slate-700 bg-slate-900 px-6 py-4 shadow-xl">
        {status === "error" ? (
          <div role="alert" className="flex items-center gap-4 text-slate-200">
            <p>Some data could not be loaded.</p>
            <button
              className="shrink-0 rounded-lg bg-blue-600 px-3 py-2 text-sm font-medium text-white hover:bg-blue-500"
              onClick={() => { void client.refetchQueries({
                type: "active",
                predicate: (query) => query.state.status === "error",
              }); }}
            >
              Try again
            </button>
          </div>
        ) : (
          <LoadingIndicator
            message={status === "offline" ? "Waiting for a connection…" : status === "refreshing" ? "Refreshing data…" : "Loading data…"}
            detail={status === "offline"
              ? "Requests will resume when you are back online."
              : "Waiting for the server. It may be waking up."}
          />
        )}
      </div>
    </div>
  );
}
