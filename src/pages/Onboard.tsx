import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { executeGraphQL } from "@/lib/graphql";
import { getSupabase } from "@/integrations/supabase/client";

const SUBMIT_ONBOARDING = `
  mutation SubmitOnboardingIdentities($input: SubmitOnboardingInput!) {
    submitOnboardingIdentities(input: $input) {
      userErrors { message code field }
      onboardingRequest { id status }
    }
  }
`;

const GET_MY_ONBOARDING_REQUEST = `
  query MyOnboardingRequest {
    myOnboardingRequest {
      id
      status
      submittedAt
    }
  }
`;

interface FormData {
  notificationEmail: string;
  githubUsername: string;
  discordUsername: string;
  googleEmail: string;
}

const EMPTY: FormData = {
  notificationEmail: "",
  githubUsername: "",
  discordUsername: "",
  googleEmail: "",
};

const identityProviders = [
  {
    key: "github" as const,
    label: "GitHub",
    usernameField: "githubUsername" as keyof FormData,
    usernamePlaceholder: "octocat",
    description: "Your GitHub username — used to provision you into GitHub teams.",
  },
  {
    key: "discord" as const,
    label: "Discord",
    usernameField: "discordUsername" as keyof FormData,
    usernamePlaceholder: "username",
    description: "Your Discord username — used to add you to Discord servers.",
  },
  {
    key: "google" as const,
    label: "Google",
    usernameField: "googleEmail" as keyof FormData,
    usernamePlaceholder: "you@gmail.com",
    description: "Your Google account email — used for Google Workspace access.",
  },
] as const;

export default function Onboard() {
  const navigate = useNavigate();
  const [form, setForm] = useState<FormData>(EMPTY);

  const { data: existingRequest, isLoading: checkingExisting } = useQuery({
    queryKey: ["myOnboardingRequest"],
    queryFn: () => executeGraphQL<{ myOnboardingRequest: { id: string; status: string; submittedAt?: string } | null }>(GET_MY_ONBOARDING_REQUEST),
  });

  const submit = useMutation({
    mutationFn: () => executeGraphQL(SUBMIT_ONBOARDING, {
      input: {
        notificationEmail: form.notificationEmail.trim(),
        githubUsername: form.githubUsername.trim() || undefined,
        discordUsername: form.discordUsername.trim() || undefined,
        googleEmail: form.googleEmail.trim() || undefined,
      },
    }),
  });

  function update(patch: Partial<FormData>) {
    setForm((f) => ({ ...f, ...patch }));
  }

  const canSubmit = form.notificationEmail.trim() && identityProviders.some((p) => form[p.usernameField].trim());

  if (checkingExisting) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950 text-slate-400">
        Loading…
      </div>
    );
  }

  const existing = existingRequest?.myOnboardingRequest;

  // Already approved — send them into the app
  if (existing?.status === "APPROVED") {
    navigate("/", { replace: true });
    return null;
  }

  async function signOut() {
    await getSupabase().auth.signOut();
    navigate("/auth");
  }

  // Submitted and awaiting admin review — locked out until approved
  if ((existing?.status === "PENDING" && existing.submittedAt != null) || submit.isSuccess) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950 p-6">
        <div className="w-full max-w-md rounded-3xl border border-slate-800 bg-slate-900 p-8 text-white text-center">
          <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-2xl bg-blue-600 text-2xl font-bold">V</div>
          <h1 className="text-2xl font-bold">Waiting for approval</h1>
          <p className="mt-3 text-slate-400">
            Your profile has been submitted and is pending review by an admin.
            You'll be able to access Gateloom once they approve it.
          </p>
          <button
            onClick={signOut}
            className="mt-6 text-sm text-slate-500 transition hover:text-slate-300"
          >
            Sign out
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-900 p-6">
      <div className="w-full max-w-lg rounded-3xl border border-slate-700 bg-slate-800 p-8 text-white">
        <div className="mb-8">
          <div className="mb-4 flex items-center gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-cyan-800 text-lg font-bold">V</div>
            <h1 className="text-3xl font-bold">Welcome to Gateloom</h1>
          </div>
          {existing?.status === "REJECTED" && (
            <div className="mb-4 rounded-2xl border border-red-900/50 bg-red-950/20 p-4 text-sm text-red-400">
              Your previous submission was not approved. Please update your information and resubmit.
            </div>
          )}
          <p className="text-slate-400">
            Connect your external accounts so an admin can provision your access.
            All fields are optional — fill in whichever apply to you.
          </p>
        </div>

        <div className="space-y-6">
          <div className="rounded-2xl border border-slate-700 bg-slate-950/80 p-5">
            <p className="mb-1 font-medium">Notification email <span className="text-red-400">*</span></p>
            <p className="mb-4 text-xs text-slate-500">Where we'll send your approval notification. This can be any email — it doesn't have to match your Google or login email.</p>
            <input
              className="w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white placeholder-slate-500 transition focus:border-blue-500 focus:outline-none"
              placeholder="you@example.com"
              type="email"
              value={form.notificationEmail}
              onChange={(e) => update({ notificationEmail: e.target.value })}
            />
          </div>

          {identityProviders.map((provider) => (
            <div key={provider.key} className="rounded-2xl border border-slate-700 bg-slate-950/80 p-5">
              <p className="mb-1 font-medium">{provider.label}</p>
              <p className="mb-4 text-xs text-slate-500">{provider.description}</p>
              <label className="mb-1.5 block text-xs text-slate-400">
                {provider.key === "google" ? "Email" : "Username"}
              </label>
              <input
                className="w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white placeholder-slate-500 transition focus:border-blue-500 focus:outline-none"
                placeholder={provider.usernamePlaceholder}
                type={provider.key === "google" ? "email" : "text"}
                value={form[provider.usernameField]}
                onChange={(e) => update({ [provider.usernameField]: e.target.value })}
              />
            </div>
          ))}
        </div>

        {submit.isError && (
          <p className="mt-4 text-sm text-red-400">{(submit.error as Error)?.message ?? "Submission failed."}</p>
        )}

        <button
          onClick={() => submit.mutate()}
          disabled={submit.isPending || !canSubmit}
          className="mt-6 w-full rounded-xl bg-cyan-600 py-3 text-sm font-medium transition hover:bg-cyan-500 disabled:opacity-50"
        >
          {submit.isPending ? "Submitting…" : "Submit for review"}
        </button>
        {!canSubmit && (
          <p className="mt-2 text-center text-xs text-slate-600">
            {!form.notificationEmail.trim() ? "A notification email is required." : "Fill in at least one identity field to submit."}
          </p>
        )}
        <button
          onClick={signOut}
          className="mt-4 w-full text-center text-sm text-slate-500 transition hover:text-slate-300"
        >
          Sign out
        </button>
      </div>
    </div>
  );
}
