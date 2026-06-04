import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  executeGraphQL,
  GET_PERSONS,
  GET_PERSON_EXTERNAL_IDENTITIES,
  UPDATE_PERSON,
  DELETE_PERSON,
  REMOVE_EXTERNAL_IDENTITY,
  IMPERSONATE_USER,
} from "@/lib/graphql";
import OnboardingModal from "@/components/OnboardingModal";
import { useImpersonation } from "@/contexts/ImpersonationContext";

const SET_IDENTITY = `
  mutation SetIdentity($input: SetIdentityInput!) {
    setIdentity(input: $input) {
      id
      provider
      externalUserId
      externalUsername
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
  personId: string;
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
  githubUserId: string;
  discordUsername: string;
  discordUserId: string;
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

  const { data: personsData, isLoading } = useQuery({
    queryKey: ["persons"],
    queryFn: () => executeGraphQL<{ persons: Person[] }>(GET_PERSONS),
  });

  const persons = personsData?.persons ?? [];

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
      editForm.githubUsername.trim() && { provider: "github", externalUserId: editForm.githubUserId.trim() || editForm.githubUsername.trim(), externalUsername: editForm.githubUsername.trim() },
      editForm.discordUsername.trim() && { provider: "discord", externalUserId: editForm.discordUserId.trim() || editForm.discordUsername.trim(), externalUsername: editForm.discordUsername.trim() },
      editForm.googleEmail.trim() && { provider: "google", externalUserId: editForm.googleEmail.trim(), externalUsername: editForm.googleEmail.trim() },
    ].filter(Boolean) as { provider: string; externalUserId: string; externalUsername: string }[];

    for (const id of identitiesToSave) {
      await setIdentity.mutateAsync({ personId: editForm.person.id, ...id });
    }

    queryClient.invalidateQueries({ queryKey: ["personIdentities", editForm.person.id] });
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
      githubUserId: github?.externalUserId !== github?.externalUsername ? (github?.externalUserId ?? "") : "",
      discordUsername: discord?.externalUsername ?? "",
      discordUserId: discord?.externalUserId !== discord?.externalUsername ? (discord?.externalUserId ?? "") : "",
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

      {isLoading && <p className="text-sm text-slate-400">Loading…</p>}

      {!isLoading && persons.length === 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-900/40 p-8 text-center text-sm text-slate-500">
          No people yet. Click "Onboard User" to add someone.
        </div>
      )}

      <div className="space-y-3">
        {persons.map((person) => (
          <PersonRow
            key={person.id}
            person={person}
            providerLabels={PROVIDER_LABELS}
            providerColors={PROVIDER_COLORS}
            onEdit={openEdit}
            onDelete={setDeleteConfirm}
          />
        ))}
      </div>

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
                <Field label="Numeric ID (optional)">
                  <input className={inputCls} placeholder="12345678" value={editForm.githubUserId}
                    onChange={(e) => setEditForm((p) => p && { ...p, githubUserId: e.target.value })} />
                </Field>
              </Section>

              <Section title="Discord">
                <Field label="Username">
                  <input className={inputCls} placeholder="rusty or rusty#1234" value={editForm.discordUsername}
                    onChange={(e) => setEditForm((p) => p && { ...p, discordUsername: e.target.value })} />
                </Field>
                <Field label="User ID (optional)">
                  <input className={inputCls} placeholder="123456789012345678" value={editForm.discordUserId}
                    onChange={(e) => setEditForm((p) => p && { ...p, discordUserId: e.target.value })} />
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
  person, providerLabels, providerColors, onEdit, onDelete,
}: {
  person: Person;
  providerLabels: Record<string, string>;
  providerColors: Record<string, string>;
  onEdit: (person: Person, identities: ExternalIdentity[]) => void;
  onDelete: (person: Person) => void;
}) {
  const queryClient = useQueryClient();
  const { startImpersonation } = useImpersonation();

  const impersonate = useMutation({
    mutationFn: () =>
      executeGraphQL<{ impersonateUser: { accessToken: string; userId: string; email?: string } }>(
        IMPERSONATE_USER, { personId: person.id }
      ),
    onSuccess: (data) => {
      startImpersonation({
        accessToken: data.impersonateUser.accessToken,
        userId: data.impersonateUser.userId,
        displayName: person.displayName ?? person.email ?? data.impersonateUser.email ?? "Unknown",
      });
    },
  });

  const { data, isLoading } = useQuery({
    queryKey: ["personIdentities", person.id],
    queryFn: () =>
      executeGraphQL<{ personExternalIdentities: ExternalIdentity[] }>(
        GET_PERSON_EXTERNAL_IDENTITIES,
        { personId: person.id }
      ),
  });

  const removeIdentity = useMutation({
    mutationFn: (identityId: string) => executeGraphQL(REMOVE_EXTERNAL_IDENTITY, { identityId }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["personIdentities", person.id] }),
  });

  const identities = data?.personExternalIdentities ?? [];

  return (
    <div className="rounded-2xl border border-slate-800 bg-slate-950 px-5 py-4">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2">
            <span className="font-medium">
              {person.displayName ?? <span className="text-slate-500 italic">No name</span>}
            </span>
            {person.authUserId && (
              <span className="rounded-full bg-emerald-500/10 px-2 py-0.5 text-xs text-emerald-400">Linked</span>
            )}
          </div>
          {person.email && <div className="mt-0.5 text-sm text-slate-400">{person.email}</div>}
          {!isLoading && identities.length > 0 && (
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
          {!isLoading && identities.length === 0 && (
            <div className="mt-1.5 text-xs text-slate-600">No external identities</div>
          )}
        </div>
        <div className="flex shrink-0 gap-2">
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
