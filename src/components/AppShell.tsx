import { NavLink, Outlet, useNavigate, Link } from "react-router-dom";
import { useEffect, useState } from "react";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { getSupabase } from "@/integrations/supabase/client";
import {
  executeGraphQL,
  GET_APP_SHELL,
  GET_EXTERNAL_GROUPS_PAGE,
  GROUP_PAGE_SIZE,
  PermissionError,
  type Connection,
} from "@/lib/graphql";
import { computeSyncHealth } from "@/lib/sync-health";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import type { Session } from "@supabase/supabase-js";
import LoadingIndicator from "@/components/LoadingIndicator";

const NAV = [
  { to: "/", label: "Dashboard" },
  { to: "/people", label: "People" },
  { to: "/groups", label: "Groups" },
  { to: "/external-groups", label: "External Groups" },
];

export default function AppShell() {
  const [session, setSession] = useState<Session | null>(null);
  const navigate = useNavigate();

  const { data: shellData, isLoading: checkingShell } = useQuery({
    queryKey: ["appShell"],
    queryFn: () => executeGraphQL<{
      myPerson: { id: string; displayName?: string; email?: string } | null;
      myOnboardingRequest: { id: string; status: string; submittedAt?: string } | null;
    }>(GET_APP_SHELL),
    enabled: !!session,
    retry: (count, error) => count < 3 && !(error instanceof PermissionError),
  });

  // Derive sync health from the shared externalGroupsPage cache.
  // `enabled: false` means this never fetches — it just subscribes to whatever
  // ExternalGroups writes to this key, re-rendering AppShell whenever it changes.
  const { data: externalGroupsData } = useInfiniteQuery({
    queryKey: ["externalGroupsPage"],
    queryFn: ({ pageParam }) => executeGraphQL<{
      githubTeams?: Array<{ memberships: Array<{ id?: string; syncStatus: string }> }>;
      githubOrgs?: Array<{ memberships: Array<{ id?: string; syncStatus: string }> }>;
      discordServers?: Array<{ memberships?: Array<{ id?: string; syncStatus: string }> }>;
      discordServerRoles?: Array<{ memberships?: Array<{ id?: string; syncStatus: string }> }>;
      googleWorkspaces?: Array<{ memberships: Array<{ id?: string; syncStatus: string }> }>;
      groups: Connection<unknown>;
    }>(GET_EXTERNAL_GROUPS_PAGE, { first: GROUP_PAGE_SIZE, after: pageParam, nestedFirst: GROUP_PAGE_SIZE }),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) =>
      lastPage.groups.pageInfo.hasNextPage
        ? lastPage.groups.pageInfo.endCursor ?? undefined
        : undefined,
    enabled: false,
  });
  const externalGroupsPages = externalGroupsData?.pages ?? [];
  const membershipById = new Map<string, { syncStatus: string }>();
  for (const page of externalGroupsPages) {
    const memberships = [
      ...(page.githubTeams ?? []).flatMap((t) => t.memberships),
      ...(page.githubOrgs ?? []).flatMap((o) => o.memberships),
      ...(page.discordServers ?? []).flatMap((s) => s.memberships ?? []),
      ...(page.discordServerRoles ?? []).flatMap((r) => r.memberships ?? []),
      ...(page.googleWorkspaces ?? []).flatMap((w) => w.memberships),
    ];
    for (const membership of memberships) {
      membershipById.set(membership.id ?? `${membershipById.size}`, membership);
    }
  }
  const allMemberships = [...membershipById.values()];

  const health = computeSyncHealth(allMemberships.map((m) => ({ accessSummary: [{ syncStatus: m.syncStatus }] })));

  useEffect(() => {
    const supabase = getSupabase();
    supabase.auth.getSession().then(({ data: { session } }) => {
      setSession(session);
      if (!session) navigate("/auth");
    });
    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, session) => {
      setSession(session);
      if (!session) navigate("/auth");
    });
    return () => subscription.unsubscribe();
  }, [navigate]);

  const handleSignOut = async () => {
    await getSupabase().auth.signOut();
    navigate("/auth");
  };

  const { impersonation } = useImpersonation();

  if (!session) return (
    <div className="flex min-h-screen items-center justify-center bg-slate-950">
      <LoadingIndicator message="Loading your account…" />
    </div>
  );

  const onboarding = shellData?.myOnboardingRequest;
  const needsOnboarding = !checkingShell &&
    onboarding != null &&
    !session.user.app_metadata?.is_admin &&
    onboarding.status !== "APPROVED";

  if (needsOnboarding) {
    navigate("/onboard", { replace: true });
    return null;
  }

  const realName =
    shellData?.myPerson?.displayName ??
    shellData?.myPerson?.email ??
    session.user.email ??
    session.user.id;

  const displayName = impersonation
    ? `${impersonation.displayName} (as)`
    : realName;

  return (
    <div className="flex min-h-screen bg-slate-950 text-white">
      <aside className="sticky top-0 flex h-screen w-72 flex-col overflow-y-auto border-r border-slate-800 bg-slate-950/80 p-6 backdrop-blur-xl">
        <div className="mb-10 flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-blue-600 text-lg font-bold text-white">
            V
          </div>
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Gateloom</h1>
            <p className="text-sm text-slate-400">Federated group membership management</p>
          </div>
        </div>

        <nav className="flex-1 space-y-2">
          {NAV.map(({ to, label }) => (
            <NavLink
              key={to}
              to={to}
              end={to === "/"}
              className={({ isActive }) =>
                `flex w-full items-center rounded-2xl px-4 py-3 font-medium transition ${
                  isActive
                    ? "bg-blue-600 text-white"
                    : "text-slate-300 hover:bg-slate-900"
                }`
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>

        <div className="mt-auto space-y-4">
          <div className={`rounded-3xl border p-5 ${
            health === "failed"   ? "border-red-900/60 bg-red-950/20" :
            health === "degraded" ? "border-orange-900/60 bg-orange-950/20" :
            health === "syncing"  ? "border-yellow-900/60 bg-yellow-950/20" :
            health === "healthy"  ? "border-emerald-900/40 bg-slate-900/80" :
            "border-slate-800 bg-slate-900/80"
          }`}>
            <div className="flex items-center gap-2">
              <div className={`h-2.5 w-2.5 rounded-full ${
                health === "failed"   ? "bg-red-500" :
                health === "degraded" ? "bg-orange-400" :
                health === "syncing"  ? "bg-yellow-400 animate-pulse" :
                health === "healthy"  ? "bg-emerald-400" :
                "bg-slate-500"
              }`} />
              <span className="font-medium">{
                health === "failed"   ? "Sync Failed" :
                health === "degraded" ? "Sync Degraded" :
                health === "syncing"  ? "Syncing" :
                health === "healthy"  ? "All Synced" :
                "No Syncs"
              }</span>
            </div>
            <p className="mt-2 text-sm text-slate-400">{
              health === "failed"   ? "One or more syncs failed." :
              health === "degraded" ? "Some syncs degraded, retrying." :
              health === "syncing"  ? "Sync jobs running." :
              health === "healthy"  ? "All external groups in sync." :
              "No external groups registered."
            }</p>
          </div>

          <div className="flex items-center justify-between rounded-2xl border border-slate-800 bg-slate-900/60 px-4 py-3">
            <div className="flex min-w-0 items-center gap-2">
              <Link
                to="/my-groups"
                title="My groups"
                className="shrink-0 rounded p-1 text-slate-400 transition hover:bg-slate-800 hover:text-white"
              >
                <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor">
                  <rect x="1" y="3" width="14" height="1.5" rx="0.75" />
                  <rect x="1" y="7.25" width="14" height="1.5" rx="0.75" />
                  <rect x="1" y="11.5" width="14" height="1.5" rx="0.75" />
                </svg>
              </Link>
              <span className="truncate text-sm text-slate-300">{displayName}</span>
            </div>
            <button
              onClick={handleSignOut}
              className="ml-2 shrink-0 text-sm text-slate-400 transition hover:text-red-400"
            >
              Sign out
            </button>
          </div>
        </div>
      </aside>

      <main className="flex flex-1 flex-col">
        <header className="sticky top-0 z-10 border-b border-slate-800 bg-slate-950/70 backdrop-blur-xl">
          <div className="flex items-center justify-between px-10 py-6">
            <div>
              <h2 className="text-3xl font-bold tracking-tight">
                Gateloom
              </h2>
              <p className="mt-2 text-slate-400">
                Federated group membership across GitHub, Discord, and Google Workspace.
              </p>
            </div>
          </div>
        </header>

        <div className="flex-1 p-10">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
