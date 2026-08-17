import { NavLink, Outlet, useNavigate, Link, useLocation } from "react-router-dom";
import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { getSupabase } from "@/integrations/supabase/client";
import { executeGraphQL, GET_APP_SHELL, GET_GROUPS_WITH_SUMMARY, GET_PERSONS, PermissionError } from "@/lib/graphql";
import { computeSyncHealth } from "@/lib/sync-health";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import type { Session } from "@supabase/supabase-js";
import { ShellHeaderActionContext, type ShellHeaderAction } from "@/components/AppShellHeaderAction";

const NAV = [
  {
    to: "/",
    label: "People",
    description: "Manage users and their group memberships.",
  },
  {
    to: "/groups",
    label: "Groups",
    description: "Manage groups and their associated permissions.",
  },
  {
    to: "/external-groups",
    label: "External Groups",
    description: "Manage groups synchronized from external providers.",
  },
];

export default function AppShell() {
  const [session, setSession] = useState<Session | null>(null);
  const [headerAction, setHeaderAction] = useState<ShellHeaderAction | null>(null);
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

  const location = useLocation();

  const currentPage =
    NAV.find((item) => item.to === location.pathname) ?? NAV[0];

  // Derive sync health from the shared externalGroupsPage cache.
  // `enabled: false` means this never fetches — it just subscribes to whatever
  // ExternalGroups writes to this key, re-rendering AppShell whenever it changes.
  const { data: externalGroupsPageData } = useQuery<{
    githubTeams?: Array<{ memberships: Array<{ syncStatus: string }> }>;
    githubOrgs?: Array<{ memberships: Array<{ syncStatus: string }> }>;
    discordServers?: Array<{ memberships?: Array<{ syncStatus: string }> }>;
    discordServerRoles?: Array<{ memberships?: Array<{ syncStatus: string }> }>;
    googleWorkspaces?: Array<{ memberships: Array<{ syncStatus: string }> }>;
  }>({
    queryKey: ["externalGroupsPage"],
    enabled: false,
  });

  const allMemberships = [
    ...(externalGroupsPageData?.githubTeams ?? []).flatMap((t) => t.memberships),
    ...(externalGroupsPageData?.githubOrgs ?? []).flatMap((o) => o.memberships),
    ...(externalGroupsPageData?.discordServers ?? []).flatMap((s) => s.memberships ?? []),
    ...(externalGroupsPageData?.discordServerRoles ?? []).flatMap((r) => r.memberships ?? []),
    ...(externalGroupsPageData?.googleWorkspaces ?? []).flatMap((w) => w.memberships),
  ];

  const health = computeSyncHealth(allMemberships.map((m) => ({ accessSummary: [{ syncStatus: m.syncStatus }] })));

  const { data: personsData } = useQuery<{ persons: Array<{ id: string }> }>({
    queryKey: ["persons"],
    queryFn: () => executeGraphQL<{ persons: Array<{ id: string }> }>(GET_PERSONS),
    enabled: currentPage.to === "/people",
    staleTime: 5 * 60 * 1000,
  });

  const { data: groupsData } = useQuery<{ groups: Array<{ id: string }> }>({
    queryKey: ["groups"],
    queryFn: () => executeGraphQL<{ groups: Array<{ id: string }> }>(GET_GROUPS_WITH_SUMMARY),
    enabled: currentPage.to === "/groups",
    staleTime: 5 * 60 * 1000,
  });

  const pageTitle =
    currentPage.to === "/" && personsData
      ? `${currentPage.label} (${personsData.persons.length})`
      : currentPage.to === "/groups" && groupsData
        ? `${currentPage.label} (${groupsData.groups.length})`
        : currentPage.label;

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

  if (!session) return null;

  const onboarding = shellData?.myOnboardingRequest;
  const needsOnboarding = !checkingShell &&
    onboarding != null &&
    !session.user.app_metadata?.is_admin &&
    (onboarding.submittedAt == null || onboarding.status === "REJECTED");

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
    <div className="flex min-h-screen bg-slate-800 text-white">
      <aside className="sticky top-0 flex h-screen w-72 flex-col overflow-y-auto border-r border-slate-800 bg-slate-900 p-6 backdrop-blur-xl">
        <div className="mb-10 flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-cyan-800 text-lg font-bold text-white">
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
                `flex w-full items-center rounded-3xl px-6 py-3 font-medium transition ${isActive
                  ? "bg-cyan-800 text-white"
                  : "text-slate-300 hover:bg-cyan-800/20"
                }`
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>

        <div className="mt-auto space-y-4">
          <div className={`rounded-2xl border-2 p-5 ${health === "failed" ? "border-red-900/60 bg-red-950/20" :
              health === "degraded" ? "border-orange-900/60 bg-orange-950/20" :
                health === "syncing" ? "border-yellow-900/60 bg-yellow-950/20" :
                  health === "healthy" ? "border-emerald-900/40 bg-slate-900/80" :
                    "border-slate-800/20 bg-blue-900/10 shadow-inner"
            }`}>
            <div className="flex items-center gap-2">
              <div className={`h-2.5 w-2.5 rounded-full ${health === "failed" ? "bg-red-500" :
                  health === "degraded" ? "bg-orange-400" :
                    health === "syncing" ? "bg-yellow-400 animate-pulse" :
                      health === "healthy" ? "bg-emerald-400" :
                        "bg-white/40"
                }`} />
              <span className="font-medium">{
                health === "failed" ? "Sync Failed" :
                  health === "degraded" ? "Sync Degraded" :
                    health === "syncing" ? "Syncing" :
                      health === "healthy" ? "All Synced" :
                        "No Syncs"
              }</span>
            </div>
            <p className="mt-2 text-sm text-slate-400">{
              health === "failed" ? "One or more syncs failed." :
                health === "degraded" ? "Some syncs degraded, retrying." :
                  health === "syncing" ? "Sync jobs running." :
                    health === "healthy" ? "All external groups in sync." :
                      "No external groups registered."
            }</p>
          </div>

          <div className="flex items-center justify-between rounded-2xl border-2 border-slate-800/20 bg-blue-900/10 shadow-inner px-4 py-3">
            <div className="flex min-w-0 items-center gap-2">
              <Link
                to="/my-groups"
                title="My groups"
                className="shrink-0 rounded p-1 text-slate-400 transition hover:text-teal-600"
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
        <header className="sticky top-0 z-10 border-b-2 border-slate-950/20 bg-slate-900/80 backdrop-blur-2xl shadow-sm">
          <div className="flex flex-col gap-4 px-10 py-6 md:flex-row md:items-center md:justify-between">
            <div>
              <h2 className="text-3xl font-bold tracking-tight">
                {pageTitle}
              </h2>

              <p className="mt-2 text-slate-400">
                {currentPage.description}
              </p>
            </div>
            {headerAction && (
              <button
                onClick={headerAction.onClick}
                disabled={headerAction.disabled}
                className={`rounded-full bg-cyan-800 px-4 py-2 text-lg font-medium text-white transition hover:bg-cyan-800/80 disabled:opacity-40 ${headerAction.className ?? ""}`.trim()}
              >
                {headerAction.label}
              </button>
            )}
          </div>
        </header>

        <ShellHeaderActionContext.Provider value={setHeaderAction}>
          <div className="flex-1 p-10">
            <Outlet />
          </div>
        </ShellHeaderActionContext.Provider>
      </main>
    </div>
  );
}
