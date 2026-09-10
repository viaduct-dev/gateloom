import { useState, useRef, useEffect } from "react";
import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  connectionNodes,
  executeGraphQL,
  GROUP_PAGE_SIZE,
  MY_GROUPS,
  REMOVE_GROUP_MEMBER_VIAACCESS,
  type Connection,
} from "@/lib/graphql";
import { useImpersonation } from "@/contexts/ImpersonationContext";

interface Group {
  id: string;
  name: string;
  description?: string;
}

interface MyGroupsPage {
  myGroups: Connection<Group>;
}

export default function MyGroupsMenu() {
  const [open, setOpen] = useState(false);
  const [confirmLeave, setConfirmLeave] = useState<Group | null>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const queryClient = useQueryClient();
  const { impersonation } = useImpersonation();

  const groupsQuery = useInfiniteQuery({
    queryKey: ["myGroups", impersonation?.userId],
    queryFn: ({ pageParam }) => executeGraphQL<MyGroupsPage>(MY_GROUPS, {
      first: GROUP_PAGE_SIZE,
      after: pageParam,
    }),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.myGroups.pageInfo.hasNextPage
        ? lastPage.myGroups.pageInfo.endCursor ?? undefined
        : undefined,
    enabled: open,
  });

  const shellData = queryClient.getQueryData<{
    myPerson: { id: string; displayName?: string } | null;
  }>(["appShell"]);

  const leaveGroup = useMutation({
    mutationFn: ({ groupId, personId }: { groupId: string; personId: string }) =>
      executeGraphQL(REMOVE_GROUP_MEMBER_VIAACCESS, { groupId, personId }),
    onSuccess: () => {
      setConfirmLeave(null);
      queryClient.invalidateQueries({ queryKey: ["myGroups"] });
      queryClient.invalidateQueries({ queryKey: ["groups"] });
    },
  });

  // Close on outside click
  useEffect(() => {
    function handler(e: MouseEvent) {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    }
    if (open) document.addEventListener("mousedown", handler);
    return () => document.removeEventListener("mousedown", handler);
  }, [open]);

  const groups = groupsQuery.data?.pages.flatMap((page) => connectionNodes(page.myGroups)) ?? [];
  const myPersonId = shellData?.myPerson?.id;

  return (
    <div className="relative" ref={menuRef}>
      <button
        onClick={() => setOpen((v) => !v)}
        title="My groups"
        className="rounded p-1 text-slate-400 transition hover:bg-slate-800 hover:text-white"
      >
        <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor">
          <rect x="1" y="3" width="14" height="1.5" rx="0.75" />
          <rect x="1" y="7.25" width="14" height="1.5" rx="0.75" />
          <rect x="1" y="11.5" width="14" height="1.5" rx="0.75" />
        </svg>
      </button>

      {open && (
        <div className="absolute bottom-full right-0 z-50 mb-2 w-72 rounded-2xl border border-slate-700 bg-slate-900 shadow-xl">
          <div className="border-b border-slate-800 px-4 py-3">
            <p className="text-sm font-semibold text-white">My Groups</p>
            <p className="text-xs text-slate-400">Groups you're a member of</p>
          </div>

          <div className="max-h-72 overflow-y-auto p-2">
            {groupsQuery.isLoading && <p className="px-2 py-3 text-sm text-slate-400">Loading…</p>}
            {!groupsQuery.isLoading && groups.length === 0 && (
              <p className="px-2 py-3 text-sm text-slate-500">You're not in any groups.</p>
            )}
            {groups.map((group) => (
              <div
                key={group.id}
                className="flex items-center justify-between rounded-lg px-3 py-2.5 hover:bg-slate-800"
              >
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium text-white">{group.name}</p>
                  {group.description && (
                    <p className="truncate text-xs text-slate-400">{group.description}</p>
                  )}
                </div>
                <button
                  onClick={() => setConfirmLeave(group)}
                  className="ml-3 shrink-0 rounded px-2 py-1 text-xs text-red-400 transition hover:bg-red-950/40 hover:text-red-300"
                >
                  Leave
                </button>
              </div>
            ))}
            {groupsQuery.hasNextPage && (
              <button
                onClick={() => groupsQuery.fetchNextPage()}
                disabled={groupsQuery.isFetchingNextPage}
                className="mt-2 w-full rounded-lg border border-slate-700 px-3 py-2 text-xs text-slate-300 transition hover:bg-slate-800 disabled:opacity-50"
              >
                {groupsQuery.isFetchingNextPage ? "Loading more…" : "Load more groups"}
              </button>
            )}
          </div>
        </div>
      )}

      {/* Confirm leave dialog */}
      {confirmLeave && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[400px] rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white shadow-xl">
            <h3 className="mb-2 text-lg font-semibold">Leave group?</h3>
            <p className="mb-5 text-sm text-slate-400">
              Are you sure you want to leave <strong className="text-white">{confirmLeave.name}</strong>?
              You'll lose access to anything this group grants.
            </p>
            {leaveGroup.isError && (
              <p className="mb-3 text-sm text-red-400">Failed to leave group. Please try again.</p>
            )}
            <div className="flex gap-3">
              <button
                onClick={() => {
                  if (myPersonId) {
                    leaveGroup.mutate({ groupId: confirmLeave.id, personId: myPersonId });
                  }
                }}
                disabled={leaveGroup.isPending || !myPersonId}
                className="flex-1 rounded-lg bg-red-600 py-2 text-sm font-medium text-white transition hover:bg-red-500 disabled:opacity-50"
              >
                {leaveGroup.isPending ? "Leaving…" : "Yes, leave"}
              </button>
              <button
                onClick={() => setConfirmLeave(null)}
                className="flex-1 rounded-lg border border-slate-700 py-2 text-sm text-slate-300 transition hover:bg-slate-900"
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
