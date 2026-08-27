import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { executeGraphQL } from "@/lib/graphql";

const INVITE_USER = `
  mutation InviteUser($email: String!, $displayName: String) {
    inviteUser(email: $email, displayName: $displayName) {
      userErrors { message code field }
      person { id displayName email }
    }
  }
`;

interface OnboardingModalProps {
  open: boolean;
  onClose: () => void;
}

export default function OnboardingModal({ open, onClose }: OnboardingModalProps) {
  const queryClient = useQueryClient();
  const [email, setEmail] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [done, setDone] = useState(false);

  const invite = useMutation({
    mutationFn: () => executeGraphQL<{ inviteUser: { person: { id: string; email?: string } | null } }>(INVITE_USER, {
      email: email.trim(),
      displayName: displayName.trim() || undefined,
    }),
    onSuccess: () => {
      setDone(true);
      queryClient.invalidateQueries({ queryKey: ["persons"] });
      queryClient.invalidateQueries({ queryKey: ["pendingOnboardingRequests"] });
    },
  });

  function close() {
    setEmail("");
    setDisplayName("");
    setDone(false);
    onClose();
  }

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70">
      <div className="w-[460px] rounded-3xl border border-slate-800 bg-slate-900 p-8 text-white shadow-2xl">
        <div className="mb-6 flex items-start justify-between">
          <div>
            <h2 className="text-2xl font-bold">Invite User</h2>
            <p className="mt-1 text-sm text-slate-400">
              A magic link will be sent to the email address. The user fills in their own external identities.
            </p>
          </div>
          <button onClick={close} className="text-slate-400 transition hover:text-white">✕</button>
        </div>

        {done ? (
          <div className="space-y-5">
            <div className="rounded-2xl border border-emerald-900/50 bg-emerald-950/20 p-4 text-sm text-emerald-400">
              Invite sent to <strong>{email}</strong>. They'll receive a magic link to complete their profile.
            </div>
            <div className="flex gap-3">
              <button
                onClick={() => { setEmail(""); setDisplayName(""); setDone(false); }}
                className="flex-1 rounded-xl border border-slate-700 py-2.5 text-sm text-slate-300 transition hover:bg-slate-800"
              >
                Invite another
              </button>
              <button
                onClick={close}
                className="flex-1 rounded-xl bg-blue-600 py-2.5 text-sm font-medium text-white transition hover:bg-blue-500"
              >
                Done
              </button>
            </div>
          </div>
        ) : (
          <div className="space-y-4">
            <div>
              <label className="mb-1.5 block text-sm text-slate-400">Email address *</label>
              <input
                className="w-full rounded-xl border border-slate-700 bg-slate-950 px-4 py-2.5 text-sm text-white placeholder-slate-500 transition focus:border-blue-500 focus:outline-none"
                type="email"
                placeholder="user@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                autoFocus
                onKeyDown={(e) => e.key === "Enter" && email.trim() && invite.mutate()}
              />
            </div>
            <div>
              <label className="mb-1.5 block text-sm text-slate-400">Display name (optional)</label>
              <input
                className="w-full rounded-xl border border-slate-700 bg-slate-950 px-4 py-2.5 text-sm text-white placeholder-slate-500 transition focus:border-blue-500 focus:outline-none"
                placeholder="Rusty Phillips"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                onKeyDown={(e) => e.key === "Enter" && email.trim() && invite.mutate()}
              />
            </div>
            {invite.isError && (
              <p className="text-sm text-red-400">{(invite.error as Error)?.message ?? "Failed to send invite."}</p>
            )}
            <div className="flex gap-3 pt-1">
              <button
                onClick={close}
                className="flex-1 rounded-xl border border-slate-700 py-2.5 text-sm text-slate-300 transition hover:bg-slate-800"
              >
                Cancel
              </button>
              <button
                onClick={() => invite.mutate()}
                disabled={!email.trim() || invite.isPending}
                className="flex-1 rounded-xl bg-cyan-800 py-2.5 text-sm font-medium text-white transition hover:bg-cyan-800/80 disabled:opacity-50"
              >
                {invite.isPending ? "Sending…" : "Send invite"}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
