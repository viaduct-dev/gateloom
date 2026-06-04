import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { executeGraphQL, GET_GROUPS, CREATE_PERSON, ADD_GROUP_MEMBER } from "@/lib/graphql";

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

interface Group {
  id: string;
  name: string;
}

interface OnboardingModalProps {
  open: boolean;
  onClose: () => void;
}

const STEPS = [
  { id: "info",    label: "User Info" },
  { id: "github",  label: "GitHub" },
  { id: "discord", label: "Discord" },
  { id: "google",  label: "Google" },
  { id: "groups",  label: "Groups" },
  { id: "review",  label: "Review" },
] as const;

type StepId = typeof STEPS[number]["id"];

interface FormData {
  displayName: string;
  email: string;
  githubUsername: string;
  githubUserId: string;
  discordUsername: string;
  discordUserId: string;
  googleEmail: string;
  selectedGroupIds: Set<string>;
}

const EMPTY_FORM: FormData = {
  displayName: "",
  email: "",
  githubUsername: "",
  githubUserId: "",
  discordUsername: "",
  discordUserId: "",
  googleEmail: "",
  selectedGroupIds: new Set(),
};

export default function OnboardingModal({ open, onClose }: OnboardingModalProps) {
  const queryClient = useQueryClient();
  const [stepIndex, setStepIndex] = useState(0);
  const [form, setForm] = useState<FormData>(EMPTY_FORM);
  const [githubLookupState, setGitHubLookupState] = useState<"idle" | "loading" | "found" | "error">("idle");
  const [completionErrors, setCompletionErrors] = useState<string[]>([]);
  const [completing, setCompleting] = useState(false);
  const [createdPersonId, setCreatedPersonId] = useState<string | null>(null);
  // Track which steps were explicitly navigated through so we don't save defaults
  const [visitedSteps, setVisitedSteps] = useState<Set<StepId>>(new Set(["info"]));

  const { data: groupsData } = useQuery({
    queryKey: ["groups"],
    queryFn: () => executeGraphQL<{ groups: Group[] }>(GET_GROUPS),
    enabled: open,
  });
  const groups = groupsData?.groups ?? [];

  const currentStep = STEPS[stepIndex].id;

  function update(patch: Partial<FormData>) {
    setForm((f) => ({ ...f, ...patch }));
  }

  function close() {
    setStepIndex(0);
    setForm(EMPTY_FORM);
    setGitHubLookupState("idle");
    setCompletionErrors([]);
    setCreatedPersonId(null);
    setVisitedSteps(new Set(["info"]));
    onClose();
  }

  function advanceTo(index: number) {
    setStepIndex(index);
    setVisitedSteps((prev) => new Set([...prev, STEPS[index].id]));
  }

  async function lookupGitHub() {
    const username = form.githubUsername.trim();
    if (!username) return;
    setGitHubLookupState("loading");
    try {
      const res = await fetch(`https://api.github.com/users/${encodeURIComponent(username)}`);
      if (!res.ok) throw new Error("Not found");
      const data = await res.json();
      update({ githubUserId: String(data.id) });
      setGitHubLookupState("found");
    } catch {
      setGitHubLookupState("error");
    }
  }

  async function complete() {
    setCompleting(true);
    setCompletionErrors([]);
    const errors: string[] = [];

    // 1. Create person — skip if already created on a previous attempt
    let personId = createdPersonId;
    if (!personId) {
      try {
        const result = await executeGraphQL<{ createPerson: { id: string } }>(CREATE_PERSON, {
          input: { displayName: form.displayName.trim(), email: form.email.trim() || undefined },
        });
        personId = result.createPerson.id;
        setCreatedPersonId(personId);
      } catch (e: any) {
        errors.push(`Failed to create person: ${e?.message ?? "unknown error"}`);
        setCompletionErrors(errors);
        setCompleting(false);
        return;
      }
    }

    // 2. Link identities — only for providers the user explicitly visited
    const identitiesToLink = [
      visitedSteps.has("github") && form.githubUsername.trim() && {
        provider: "github",
        externalUserId: form.githubUserId.trim() || form.githubUsername.trim(),
        externalUsername: form.githubUsername.trim(),
      },
      visitedSteps.has("discord") && form.discordUsername.trim() && {
        provider: "discord",
        externalUserId: form.discordUserId.trim() || form.discordUsername.trim(),
        externalUsername: form.discordUsername.trim(),
      },
      visitedSteps.has("google") && form.googleEmail.trim() && {
        provider: "google",
        externalUserId: form.googleEmail.trim(),
        externalUsername: form.googleEmail.trim(),
      },
    ].filter(Boolean) as { provider: string; externalUserId: string; externalUsername: string }[];

    for (const identity of identitiesToLink) {
      try {
        await executeGraphQL(SET_IDENTITY, { input: { personId, ...identity } });
      } catch (e: any) {
        errors.push(`Failed to link ${identity.provider}: ${e?.message ?? "unknown error"}`);
      }
    }

    // 3. Add to groups (non-fatal)
    for (const groupId of form.selectedGroupIds) {
      try {
        await executeGraphQL(ADD_GROUP_MEMBER, { groupId, personId });
      } catch (e: any) {
        const groupName = groups.find((g) => g.id === groupId)?.name ?? groupId;
        errors.push(`Failed to add to group "${groupName}": ${e?.message ?? "unknown error"}`);
      }
    }

    queryClient.invalidateQueries({ queryKey: ["persons"] });
    queryClient.invalidateQueries({ queryKey: ["groups"] });

    if (errors.length > 0) {
      setCompletionErrors(errors);
      setCompleting(false);
    } else {
      close();
    }
  }

  const canAdvance: Record<StepId, boolean> = {
    info:    !!form.displayName.trim(),
    github:  true,
    discord: true,
    google:  true,
    groups:  true,
    review:  true,
  };

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70">
      <div className="w-[700px] max-h-[90vh] flex flex-col rounded-3xl border border-slate-800 bg-slate-900 p-8 text-white shadow-2xl">
        {/* Header */}
        <div className="mb-6 flex items-start justify-between shrink-0">
          <div>
            <h2 className="text-3xl font-bold">Onboard New User</h2>
            <p className="mt-1 text-slate-400">Provision access across connected platforms.</p>
          </div>
          <button onClick={close} data-testid="onboarding-close" className="text-slate-400 hover:text-white transition">✕</button>
        </div>

        {/* Step pills */}
        <div className="mb-6 flex flex-wrap gap-2 shrink-0">
          {STEPS.map((s, i) => (
            <button
              key={s.id}
              onClick={() => i < stepIndex && setStepIndex(i)}
              className={`rounded-full px-4 py-1.5 text-sm transition ${
                i === stepIndex
                  ? "bg-blue-600 text-white"
                  : i < stepIndex
                  ? "bg-slate-700 text-slate-300 hover:bg-slate-600 cursor-pointer"
                  : "bg-slate-800 text-slate-500 cursor-default"
              }`}
            >
              {i < stepIndex && <span className="mr-1">✓</span>}
              {s.label}
            </button>
          ))}
        </div>

        {/* Step content */}
        <div className="flex-1 overflow-y-auto min-h-[240px]">
          {currentStep === "info" && (
            <div className="space-y-4">
              <Field label="Full name *">
                <input
                  className={inputCls}
                  placeholder="Rusty Phillips"
                  value={form.displayName}
                  onChange={(e) => update({ displayName: e.target.value })}
                  autoFocus
                />
              </Field>
              <Field label="Email (optional)">
                <input
                  className={inputCls}
                  type="email"
                  placeholder="rusty@example.com"
                  value={form.email}
                  onChange={(e) => update({ email: e.target.value, googleEmail: e.target.value })}
                />
              </Field>
            </div>
          )}

          {currentStep === "github" && (
            <div className="space-y-4">
              <p className="text-sm text-slate-400">Link this person's GitHub account so ViaAccess can provision them into GitHub teams.</p>
              <Field label="GitHub username">
                <div className="flex gap-2">
                  <input
                    className={`${inputCls} flex-1`}
                    placeholder="octocat"
                    value={form.githubUsername}
                    onChange={(e) => { update({ githubUsername: e.target.value }); setGitHubLookupState("idle"); }}
                  />
                  <button
                    onClick={lookupGitHub}
                    disabled={!form.githubUsername.trim() || githubLookupState === "loading"}
                    className="rounded-lg border border-slate-700 px-4 py-2 text-sm text-slate-300 hover:border-slate-500 hover:text-white disabled:opacity-50 transition"
                  >
                    {githubLookupState === "loading" ? "Looking up…" : "Lookup ID"}
                  </button>
                </div>
                {githubLookupState === "found" && (
                  <p className="mt-1 text-xs text-emerald-400">✓ Found — numeric ID fetched automatically</p>
                )}
                {githubLookupState === "error" && (
                  <p className="mt-1 text-xs text-red-400">User not found on GitHub</p>
                )}
              </Field>
              <Field label="GitHub numeric user ID (optional — auto-filled by Lookup)">
                <input
                  className={inputCls}
                  placeholder="12345678"
                  value={form.githubUserId}
                  onChange={(e) => update({ githubUserId: e.target.value })}
                />
              </Field>
              {!form.githubUsername && (
                <p className="text-sm text-slate-500">Leave blank to skip GitHub linking.</p>
              )}
            </div>
          )}

          {currentStep === "discord" && (
            <div className="space-y-4">
              <p className="text-sm text-slate-400">Link this person's Discord account. Discord usernames are global — one per person regardless of server membership.</p>
              <Field label="Discord username">
                <input
                  className={inputCls}
                  placeholder="rusty or rusty#1234"
                  value={form.discordUsername}
                  onChange={(e) => update({ discordUsername: e.target.value })}
                />
              </Field>
              <Field label="Discord user ID (optional — 18-digit numeric ID)">
                <input
                  className={inputCls}
                  placeholder="123456789012345678"
                  value={form.discordUserId}
                  onChange={(e) => update({ discordUserId: e.target.value })}
                />
              </Field>
              {!form.discordUsername && (
                <p className="text-sm text-slate-500">Leave blank to skip Discord linking.</p>
              )}
            </div>
          )}

          {currentStep === "google" && (
            <div className="space-y-4">
              <p className="text-sm text-slate-400">Google identity is email-based — pre-filled from the email you entered. Edit if the Google account uses a different address.</p>
              <Field label="Google account email">
                <input
                  className={inputCls}
                  type="email"
                  placeholder="rusty@gmail.com"
                  value={form.googleEmail}
                  onChange={(e) => update({ googleEmail: e.target.value })}
                />
              </Field>
              {!form.googleEmail && (
                <p className="text-sm text-slate-500">Leave blank to skip Google linking.</p>
              )}
            </div>
          )}

          {currentStep === "groups" && (
            <div className="space-y-3">
              <p className="text-sm text-slate-400">Add this person to one or more groups immediately. You can also do this later from the Groups page.</p>
              {groups.length === 0 && (
                <p className="text-sm text-slate-500">No groups found. You can add groups later.</p>
              )}
              {groups.map((g) => (
                <label
                  key={g.id}
                  className={`flex cursor-pointer items-center gap-3 rounded-2xl border p-4 transition ${
                    form.selectedGroupIds.has(g.id)
                      ? "border-blue-600 bg-slate-800"
                      : "border-slate-800 bg-slate-950 hover:border-slate-700"
                  }`}
                >
                  <input
                    type="checkbox"
                    checked={form.selectedGroupIds.has(g.id)}
                    onChange={(e) => {
                      const next = new Set(form.selectedGroupIds);
                      e.target.checked ? next.add(g.id) : next.delete(g.id);
                      update({ selectedGroupIds: next });
                    }}
                    className="h-4 w-4 accent-blue-500"
                  />
                  <span className="font-medium">{g.name}</span>
                </label>
              ))}
            </div>
          )}

          {currentStep === "review" && (
            <div className="space-y-3">
              <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5 space-y-3">
                <ReviewRow label="Name" value={form.displayName} />
                <ReviewRow label="Email" value={form.email} />
                <ReviewRow label="GitHub" value={form.githubUsername ? `@${form.githubUsername}${form.githubUserId ? ` (ID: ${form.githubUserId})` : ""}` : "—"} />
                <ReviewRow label="Discord" value={form.discordUsername ? `@${form.discordUsername}` : "—"} />
                <ReviewRow label="Google" value={form.googleEmail || "—"} />
                <ReviewRow
                  label="Groups"
                  value={
                    form.selectedGroupIds.size === 0
                      ? "—"
                      : [...form.selectedGroupIds].map((id) => groups.find((g) => g.id === id)?.name ?? id).join(", ")
                  }
                />
              </div>
              {completionErrors.length > 0 && (
                <div className="rounded-xl border border-red-900/50 bg-red-950/30 p-4 space-y-1">
                  <p className="text-sm font-medium text-red-400">Some steps failed:</p>
                  {completionErrors.map((e, i) => (
                    <p key={i} className="text-xs text-red-300">{e}</p>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="mt-6 flex justify-between shrink-0">
          <button
            onClick={() => stepIndex > 0 && setStepIndex(stepIndex - 1)}
            disabled={stepIndex === 0}
            className="rounded-xl bg-slate-800 px-5 py-3 text-sm transition hover:bg-slate-700 disabled:opacity-40"
          >
            Back
          </button>

          {stepIndex < STEPS.length - 1 ? (
            <button
              onClick={() => canAdvance[currentStep] && advanceTo(stepIndex + 1)}
              disabled={!canAdvance[currentStep]}
              className="rounded-xl bg-blue-600 px-5 py-3 text-sm font-medium transition hover:bg-blue-500 disabled:opacity-50"
            >
              Continue
            </button>
          ) : (
            <button
              onClick={complete}
              disabled={completing}
              className="rounded-xl bg-emerald-600 px-5 py-3 text-sm font-medium transition hover:bg-emerald-500 disabled:opacity-50"
            >
              {completing ? "Provisioning…" : "Complete Provisioning"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <label className="mb-1.5 block text-sm text-slate-400">{label}</label>
      {children}
    </div>
  );
}

function ReviewRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between border-b border-slate-800 pb-3 last:border-0 last:pb-0">
      <span className="text-slate-400">{label}</span>
      <span className={value === "—" ? "text-slate-600" : "text-white"}>{value}</span>
    </div>
  );
}

const inputCls =
  "w-full rounded-xl border border-slate-700 bg-slate-950 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-blue-500 focus:outline-none transition";
