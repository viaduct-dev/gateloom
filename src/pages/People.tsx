import { useState } from "react";
import { useInfiniteQuery, useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  connectionNodes,
  executeGraphQL,
  PermissionError,
  GET_PERSONS,
  GET_EXTERNAL_IDENTITIES,
  PERSON_PAGE_SIZE,
  type Connection,
  UPDATE_PERSON,
  DELETE_PERSON,
  REMOVE_EXTERNAL_IDENTITY,
  IMPERSONATE_USER,
  INVITE_USER,
} from "@/lib/graphql";
import { createPageQueryExecutor } from "@/lib/page-query";

import OnboardingModal from "@/components/OnboardingModal";
import { useImpersonation } from "@/contexts/ImpersonationContext";

const executePageQuery = createPageQueryExecutor("GetPeoplePage");

const PENDING_ONBOARDING_REQUESTS = `
  query PendingOnboardingRequests {
    pendingOnboardingRequests {
      id
      person { id }
      githubUsername
      discordUsername
      googleEmail
      submittedAt
    }
  }
`;

const APPROVE_ONBOARDING = `
  mutation ApproveOnboardingRequest($id: ID!, $note: String) {
    approveOnboardingRequest(id: $id, note: $note) {
      userErrors { message code field }
      onboardingRequest { id status }
    }
  }
`;

const REJECT_ONBOARDING = `
  mutation RejectOnboardingRequest($id: ID!, $note: String) {
    rejectOnboardingRequest(id: $id, note: $note) {
      userErrors { message code field }
      onboardingRequest { id status }
    }
  }
`;

interface OnboardingRequest {
  id: string;
  person: Pick<Person, "id">;
  githubUsername?: string;
  discordUsername?: string;
  googleEmail?: string;
  submittedAt?: string;
}

const SET_IDENTITY = `
  mutation SetIdentity($input: SetIdentityInput!) {
    setIdentity(input: $input) {
      userErrors { message code field }
      externalIdentity { id provider externalUserId externalUsername }
    }
  }
`;

interface Person {
  id: string;
  displayName?: string;
  email?: string;
  authUserId?: string;
  createdAt: string;
}

interface ExternalIdentity {
  id: string;
  person: Pick<Person, "id">;
  provider: string;
  externalUserId: string;
  externalUsername: string;
  verifiedAt?: string;
}

interface EditFormState {
  person: Person;
  displayName: string;
  email: string;
  githubUsername: string;
  discordUsername: string;
  googleEmail: string;
}

const PROVIDER_LABELS: Record<string, string> = {
  github: "GitHub",
  discord: "Discord",
  google: "Google",
};

const PROVIDER_COLORS: Record<string, string> = {
  github: "bg-slate-800 text-slate-300",
  discord: "bg-indigo-900/40 text-indigo-300",
  google: "bg-blue-900/40 text-blue-300",
};

export default function People() {
  const queryClient = useQueryClient();
  const [showOnboarding, setShowOnboarding] = useState(false);
  const [editForm, setEditForm] = useState<EditFormState | null>(null);
  const [deleteConfirm, setDeleteConfirm] = useState<Person | null>(null);

  const { isAdmin } = useImpersonation();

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
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const identitiesQuery = useInfiniteQuery({
    queryKey: ["externalIdentities"],
    queryFn: ({ pageParam }) => executePageQuery<{ externalIdentities: Connection<ExternalIdentity> }>(GET_EXTERNAL_IDENTITIES, {
      first: PERSON_PAGE_SIZE,
      after: pageParam,
    }),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.externalIdentities.pageInfo.hasNextPage
        ? lastPage.externalIdentities.pageInfo.endCursor ?? undefined
        : undefined,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const { data: onboardingData } = useQuery({
    queryKey: ["pendingOnboardingRequests"],
    queryFn: () => executePageQuery<{ pendingOnboardingRequests: OnboardingRequest[] }>(PENDING_ONBOARDING_REQUESTS),
    enabled: isAdmin,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  const approveOnboarding = useMutation({
    mutationFn: ({ id }: { id: string }) => executeGraphQL(APPROVE_ONBOARDING, { id }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["pendingOnboardingRequests"] });
      queryClient.invalidateQueries({ queryKey: ["persons"] });
    },
  });

  const rejectOnboarding = useMutation({
    mutationFn: ({ id }: { id: string }) => executeGraphQL(REJECT_ONBOARDING, { id }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["pendingOnboardingRequests"] }),
  });

  const isLoading = personsQuery.isLoading || identitiesQuery.isLoading;
  const isError = personsQuery.isError || identitiesQuery.isError;
  const persons = personsQuery.data?.pages.flatMap((page) => connectionNodes(page.persons)) ?? [];
  const identities = identitiesQuery.data?.pages.flatMap((page) => connectionNodes(page.externalIdentities)) ?? [];
  const identitiesByPerson = new Map<string, ExternalIdentity[]>();
  for (const identity of identities) {
    const identities = identitiesByPerson.get(identity.person.id) ?? [];
    identities.push(identity);
    identitiesByPerson.set(identity.person.id, identities);
  }
  const pendingRequests = onboardingData?.pendingOnboardingRequests ?? [];

  const updatePerson = useMutation({
    mutationFn: (vars: { personId: string; displayName: string; email?: string }) =>
      executeGraphQL<{ updatePerson: Person }>(UPDATE_PERSON, { input: vars }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["persons"] }),
  });

  const deletePerson = useMutation({
    mutationFn: (personId: string) =>
      executeGraphQL(DELETE_PERSON, { personId }),
    onSuccess: () => {
      setDeleteConfirm(null);
      queryClient.invalidateQueries({ queryKey: ["persons"] });
    },
  });

  const setIdentity = useMutation({
    mutationFn: (vars: { personId: string; provider: string; externalUserId: string; externalUsername: string }) =>
      executeGraphQL(SET_IDENTITY, { input: vars }),
  });

  async function handleEditSave() {
    if (!editForm) return;
    await updatePerson.mutateAsync({
      personId: editForm.person.id,
      displayName: editForm.displayName.trim(),
      email: editForm.email.trim() || undefined,
    });

    const identitiesToSave = [
      editForm.githubUsername.trim() && { provider: "github", externalUserId: editForm.githubUsername.trim(), externalUsername: editForm.githubUsername.trim() },
      editForm.discordUsername.trim() && { provider: "discord", externalUserId: editForm.discordUsername.trim(), externalUsername: editForm.discordUsername.trim() },
      editForm.googleEmail.trim() && { provider: "google", externalUserId: editForm.googleEmail.trim(), externalUsername: editForm.googleEmail.trim() },
    ].filter(Boolean) as { provider: string; externalUserId: string; externalUsername: string }[];

    for (const id of identitiesToSave) {
      await setIdentity.mutateAsync({ personId: editForm.person.id, ...id });
    }

    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ["persons"] }),
      queryClient.invalidateQueries({ queryKey: ["externalIdentities"] }),
    ]);
    setEditForm(null);
  }

  function openEdit(person: Person, identities: ExternalIdentity[]) {
    const byProvider = (p: string) => identities.find((i) => i.provider === p);
    const github = byProvider("github");
    const discord = byProvider("discord");
    const google = byProvider("google");
    setEditForm({
      person,
      displayName: person.displayName ?? "",
      email: person.email ?? "",
      githubUsername: github?.externalUsername ?? "",
      discordUsername: discord?.externalUsername ?? "",
      googleEmail: google?.externalUsername ?? "",
    });
  }

  const editPending = updatePerson.isPending || setIdentity.isPending;
  const editError = updatePerson.isError || setIdentity.isError;

  return (
    <div className="space-y-6">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <div className="flex items-start justify-between">
          <div>
            <h2 className="text-3xl font-bold">People</h2>
            <p className="mt-2 text-slate-400">Manage people and their external provider identities.</p>
          </div>
          <button
            onClick={() => setShowOnboarding(true)}
            className="rounded-2xl bg-blue-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-blue-500"
          >
            + Onboard User
          </button>
        </div>
      </div>

      {/* Pending onboarding requests — only show ones that have actually been submitted */}
      {isAdmin && pendingRequests.filter((r) => r.submittedAt).length > 0 && (
        <div className="space-y-3">
          <p className="text-xs font-semibold uppercase tracking-wider text-amber-400">
            Pending Onboarding Requests ({pendingRequests.filter((r) => r.submittedAt).length})
          </p>
          {pendingRequests.filter((r) => r.submittedAt).map((req) => (
            <div key={req.id} className="rounded-2xl border border-amber-900/40 bg-amber-950/10 px-5 py-4">
              <div className="flex items-start justify-between gap-4">
                <div className="space-y-1 text-sm">
                  {req.githubUsername && <p><span className="text-slate-500">GitHub:</span> <span className="text-white">@{req.githubUsername}</span></p>}
                  {req.discordUsername && <p><span className="text-slate-500">Discord:</span> <span className="text-white">@{req.discordUsername}</span></p>}
                  {req.googleEmail && <p><span className="text-slate-500">Google:</span> <span className="text-white">{req.googleEmail}</span></p>}
                  {req.submittedAt && <p className="text-xs text-slate-500">Submitted {new Date(req.submittedAt).toLocaleString()}</p>}
                </div>
                <div className="flex shrink-0 gap-2">
                  <button
                    onClick={() => approveOnboarding.mutate({ id: req.id })}
                    disabled={approveOnboarding.isPending}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white transition hover:bg-emerald-500 disabled:opacity-50"
                  >
                    Approve
                  </button>
                  <button
                    onClick={() => rejectOnboarding.mutate({ id: req.id })}
                    disabled={rejectOnboarding.isPending}
                    className="rounded-lg border border-red-900/50 px-3 py-1.5 text-xs text-red-400 transition hover:bg-red-950/40 disabled:opacity-50"
                  >
                    Reject
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {isLoading && <p className="text-sm text-slate-400">Loading…</p>}

      {isError && (
        <div className="rounded-2xl border border-amber-900/50 bg-amber-950/20 p-6 text-sm text-amber-400">
          You don't have permission to view people. This page requires admin access.
        </div>
      )}

      {!isLoading && !isError && persons.length === 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-8 text-center text-sm text-slate-500">
          No people yet. Click "Onboard User" to add someone.
        </div>
      )}

      <div className="space-y-3">
        {persons.map((person) => {
          const onboardingReq = pendingRequests.find((request) => request.person.id === person.id);
          return (
            <PersonRow
              key={person.id}
              person={person}
              providerLabels={PROVIDER_LABELS}
              providerColors={PROVIDER_COLORS}
              onEdit={openEdit}
              onDelete={setDeleteConfirm}
              identities={identitiesByPerson.get(person.id) ?? []}
              onboardingStatus={onboardingReq ? (onboardingReq.submittedAt ? "awaiting-approval" : "invited") : undefined}
            />
          );
        })}
      </div>

      {(personsQuery.hasNextPage || identitiesQuery.hasNextPage) && (
        <div className="flex justify-center gap-3">
          {personsQuery.hasNextPage && (
            <button
              onClick={() => personsQuery.fetchNextPage()}
              disabled={personsQuery.isFetchingNextPage}
              className="rounded-xl border border-slate-700 px-4 py-2 text-sm text-slate-300 transition hover:bg-slate-900 disabled:opacity-50"
            >
              {personsQuery.isFetchingNextPage ? "Loading people…" : "Load more people"}
            </button>
          )}
          {identitiesQuery.hasNextPage && (
            <button
              onClick={() => identitiesQuery.fetchNextPage()}
              disabled={identitiesQuery.isFetchingNextPage}
              className="rounded-xl border border-slate-700 px-4 py-2 text-sm text-slate-300 transition hover:bg-slate-900 disabled:opacity-50"
            >
              {identitiesQuery.isFetchingNextPage ? "Loading identities…" : "Load more identities"}
            </button>
          )}
        </div>
      )}

      {/* Onboarding wizard */}
      <OnboardingModal open={showOnboarding} onClose={() => setShowOnboarding(false)} />

      {/* Edit modal */}
      {editForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[520px] max-h-[90vh] overflow-y-auto rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <div className="mb-5 flex items-center justify-between">
              <h3 className="text-xl font-semibold">Edit Person</h3>
              <button onClick={() => setEditForm(null)} className="text-slate-400 hover:text-white">✕</button>
            </div>

            <div className="space-y-4">
              <Section title="Identity">
                <Field label="Display name">
                  <input className={inputCls} placeholder="Full name" value={editForm.displayName}
                    onChange={(e) => setEditForm((p) => p && { ...p, displayName: e.target.value })} />
                </Field>
                <Field label="Email (optional)">
                  <input className={inputCls} type="email" placeholder="name@example.com" value={editForm.email}
                    onChange={(e) => setEditForm((p) => p && { ...p, email: e.target.value })} />
                </Field>
              </Section>

              <Section title="GitHub">
                <Field label="Username">
                  <input className={inputCls} placeholder="octocat" value={editForm.githubUsername}
                    onChange={(e) => setEditForm((p) => p && { ...p, githubUsername: e.target.value })} />
                </Field>
              </Section>

              <Section title="Discord">
                <Field label="Username">
                  <input className={inputCls} placeholder="username" value={editForm.discordUsername}
                    onChange={(e) => setEditForm((p) => p && { ...p, discordUsername: e.target.value })} />
                </Field>
              </Section>

              <Section title="Google">
                <Field label="Account email">
                  <input className={inputCls} type="email" placeholder="rusty@gmail.com" value={editForm.googleEmail}
                    onChange={(e) => setEditForm((p) => p && { ...p, googleEmail: e.target.value })} />
                </Field>
              </Section>
            </div>

            {editError && <p className="mt-3 text-sm text-red-400">Something went wrong. Please try again.</p>}

            <div className="mt-5 flex gap-3">
              <button onClick={handleEditSave} disabled={!editForm.displayName.trim() || editPending}
                className="flex-1 rounded-lg bg-blue-600 py-2 text-white hover:bg-blue-500 disabled:opacity-50">
                {editPending ? "Saving…" : "Save Changes"}
              </button>
              <button onClick={() => setEditForm(null)}
                className="flex-1 rounded-lg border border-slate-700 py-2 text-slate-300 hover:bg-slate-900">
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Delete confirm */}
      {deleteConfirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60">
          <div className="w-[400px] rounded-2xl border border-slate-800 bg-slate-950 p-6 text-white">
            <h3 className="mb-2 text-lg font-semibold">Remove person?</h3>
            <p className="mb-5 text-sm text-slate-400">
              This will permanently delete{" "}
              <strong className="text-white">{deleteConfirm.displayName ?? deleteConfirm.email ?? "this person"}</strong>{" "}
              and all their group memberships and external identities.
            </p>
            <div className="flex gap-3">
              <button onClick={() => deletePerson.mutate(deleteConfirm.id)} disabled={deletePerson.isPending}
                className="flex-1 rounded-lg bg-red-800 py-2 text-white hover:bg-red-700 disabled:opacity-50">
                {deletePerson.isPending ? "Removing…" : "Remove"}
              </button>
              <button onClick={() => setDeleteConfirm(null)}
                className="flex-1 rounded-lg border border-slate-700 py-2 text-slate-300 hover:bg-slate-900">
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function PersonRow({
  person, providerLabels, providerColors, onEdit, onDelete, identities, onboardingStatus,
}: {
  person: Person;
  providerLabels: Record<string, string>;
  providerColors: Record<string, string>;
  onEdit: (person: Person, identities: ExternalIdentity[]) => void;
  onDelete: (person: Person) => void;
  identities: ExternalIdentity[];
  onboardingStatus?: "invited" | "awaiting-approval";
}) {
  const queryClient = useQueryClient();
  const { startImpersonation } = useImpersonation();

  const reinvite = useMutation({
    mutationFn: () => executeGraphQL(INVITE_USER, {
      email: person.email,
      displayName: person.displayName,
    }),
    onSuccess: () => {/* link resent — no UI change needed, badge stays */},
  });

  const impersonate = useMutation({
    mutationFn: () =>
      executeGraphQL<{ impersonateUser: { impersonationToken: { accessToken: string; userId: string; email?: string } | null } }>(
        IMPERSONATE_USER, { personId: person.id }
      ),
    onSuccess: (data) => {
      startImpersonation({
        accessToken: data.impersonateUser.impersonationToken!.accessToken,
        userId: data.impersonateUser.impersonationToken!.userId,
        displayName: person.displayName ?? person.email ?? data.impersonateUser.impersonationToken!.email ?? "Unknown",
      });
    },
  });

  const removeIdentity = useMutation({
    mutationFn: (identityId: string) => executeGraphQL(REMOVE_EXTERNAL_IDENTITY, { identityId }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["persons"] });
      queryClient.invalidateQueries({ queryKey: ["externalIdentities"] });
    },
  });

  return (
    <div className="rounded-2xl border border-slate-800 bg-slate-950 px-5 py-4">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2">
            <span className="font-medium">
              {person.displayName ?? <span className="text-slate-500 italic">No name</span>}
            </span>
            {onboardingStatus === "invited" && (
              <span className="rounded-full bg-yellow-500/10 px-2 py-0.5 text-xs text-yellow-400">Invite sent</span>
            )}
            {onboardingStatus === "awaiting-approval" && (
              <span className="rounded-full bg-blue-500/10 px-2 py-0.5 text-xs text-blue-400">Awaiting approval</span>
            )}
            {person.authUserId && !onboardingStatus && (
              <span className="rounded-full bg-emerald-500/10 px-2 py-0.5 text-xs text-emerald-400">Linked</span>
            )}
          </div>
          {person.email && <div className="mt-0.5 text-sm text-slate-400">{person.email}</div>}
          {identities.length > 0 && (
            <div className="mt-2 flex flex-wrap gap-2">
              {identities.map((identity) => (
                <div key={identity.id}
                  className={`flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs ${providerColors[identity.provider] ?? "bg-slate-800 text-slate-300"}`}>
                  <span className="opacity-70">{providerLabels[identity.provider] ?? identity.provider}</span>
                  <span>{identity.provider === "google" ? identity.externalUsername : `@${identity.externalUsername}`}</span>
                  <button onClick={() => removeIdentity.mutate(identity.id)}
                    className="ml-0.5 opacity-50 hover:opacity-100 hover:text-red-400" title="Remove identity">
                    ✕
                  </button>
                </div>
              ))}
            </div>
          )}
          {identities.length === 0 && (
            <div className="mt-1.5 text-xs text-slate-600">No external identities</div>
          )}
        </div>
        <div className="flex shrink-0 gap-2">
          {onboardingStatus === "invited" && person.email && (
            <button
              onClick={() => reinvite.mutate()}
              disabled={reinvite.isPending}
              title="Resend the magic link invite email"
              className="rounded-lg border border-yellow-700/50 px-3 py-1.5 text-sm text-yellow-400 transition hover:bg-yellow-950/40 disabled:opacity-50"
            >
              {reinvite.isPending ? "Sending…" : reinvite.isSuccess ? "Sent ✓" : "Reinvite"}
            </button>
          )}
          {person.authUserId && (
            <button
              onClick={() => impersonate.mutate()}
              disabled={impersonate.isPending}
              title="Assume this user's identity for testing"
              className="rounded-lg border border-amber-700/50 px-3 py-1.5 text-sm text-amber-400 transition hover:bg-amber-950/40 disabled:opacity-50"
            >
              {impersonate.isPending ? "…" : "Assume"}
            </button>
          )}
          <button onClick={() => onEdit(person, identities)}
            className="rounded-lg bg-slate-800 px-3 py-1.5 text-sm text-white transition hover:bg-slate-700">
            Edit
          </button>
          <button onClick={() => onDelete(person)}
            className="rounded-lg border border-red-900/50 px-3 py-1.5 text-sm text-red-400 transition hover:bg-red-950/40">
            Remove
          </button>
        </div>
      </div>
    </div>
  );
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900 p-4">
      <h4 className="mb-3 text-xs font-semibold uppercase tracking-wider text-slate-400">{title}</h4>
      <div className="space-y-3">{children}</div>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <label className="mb-1 block text-xs text-slate-400">{label}</label>
      {children}
    </div>
  );
}

const inputCls =
  "w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none";
