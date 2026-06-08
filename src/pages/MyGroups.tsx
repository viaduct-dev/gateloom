import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { executeGraphQL, MY_GROUPS, REMOVE_GROUP_MEMBER_VIAACCESS } from "@/lib/graphql";
import { useImpersonation } from "@/contexts/ImpersonationContext";

interface Group {
  id: string;
  name: string;
  description?: string;
}

const GET_MY_PERSON = `
  query GetMyPerson {
    myPerson { id displayName }
  }
`;

export default function MyGroups() {
  const [confirmLeave, setConfirmLeave] = useState<Group | null>(null);
  const queryClient = useQueryClient();
  const { impersonation } = useImpersonation();

  const { data, isLoading } = useQuery({
    queryKey: ["myGroups", impersonation?.userId],
    queryFn: () => executeGraphQL<{ myGroups: Group[] }>(MY_GROUPS),
  });

  const { data: myPersonData } = useQuery({
    queryKey: ["myPerson", impersonation?.userId],
    queryFn: () => executeGraphQL<{ myPerson: { id: string; displayName?: string } }>(GET_MY_PERSON),
  });

  const leaveGroup = useMutation({
    mutationFn: ({ groupId, personId }: { groupId: string; personId: string }) =>
      executeGraphQL(REMOVE_GROUP_MEMBER_VIAACCESS, { groupId, personId }),
    onSuccess: () => {
      setConfirmLeave(null);
      queryClient.invalidateQueries({ queryKey: ["myGroups"] });
      queryClient.invalidateQueries({ queryKey: ["groups"] });
    },
  });

  const groups = data?.myGroups ?? [];
  const myPersonId = myPersonData?.myPerson?.id;

  return (
    <div className="space-y-6">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <h2 className="text-3xl font-bold">My Groups</h2>
        <p className="mt-2 text-slate-400">Groups you belong to. You can leave any group here.</p>
      </div>

      {isLoading && <p className="text-sm text-slate-400">Loading…</p>}

      {!isLoading && groups.length === 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-8 text-center text-sm text-slate-500">
          You're not a member of any groups.
        </div>
      )}

      <div className="space-y-3">
        {groups.map((group) => (
          <div
            key={group.id}
            className="flex items-center justify-between rounded-2xl border border-slate-800 bg-slate-950 px-5 py-4"
          >
            <div>
              <p className="font-medium text-white">{group.name}</p>
              {group.description && (
                <p className="mt-0.5 text-sm text-slate-400">{group.description}</p>
              )}
            </div>
            <button
              onClick={() => setConfirmLeave(group)}
              className="rounded-lg border border-red-900/50 px-3 py-1.5 text-sm text-red-400 transition hover:bg-red-950/40"
            >
              Leave
            </button>
          </div>
        ))}
      </div>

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
                  if (myPersonId) leaveGroup.mutate({ groupId: confirmLeave.id, personId: myPersonId });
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
