import { useState, useEffect } from "react";
import { Toaster } from "@/components/ui/toaster";
import { Toaster as Sonner } from "@/components/ui/sonner";
import { TooltipProvider } from "@/components/ui/tooltip";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Routes, Route } from "react-router-dom";
import AppShell from "@/components/AppShell";
import LoadingIndicator from "@/components/LoadingIndicator";
import QueryStatus from "@/components/QueryStatus";
import { ImpersonationProvider } from "@/contexts/ImpersonationContext";
import ImpersonationBanner from "@/components/ImpersonationBanner";
import Auth from "./pages/Auth";
import Setup from "./pages/Setup";
import NotFound from "./pages/NotFound";
import Dashboard from "./pages/Dashboard";
import Groups from "./pages/Groups";
import Import from "./pages/Import";
import People from "./pages/People";
import Provisioning from "./pages/Provisioning";
import ExternalGroups from "./pages/ExternalGroups";
import MyGroups from "./pages/MyGroups";
import Onboard from "./pages/Onboard";
import { initSupabase, supabaseConfigured } from "@/integrations/supabase/client";

const queryClient = new QueryClient();
const routerFuture = {
  v7_relativeSplatPath: true,
  v7_startTransition: true,
} as const;

const App = () => {
  const [isInitializing, setIsInitializing] = useState(!supabaseConfigured);
  const [initError, setInitError] = useState<string | null>(null);
  const [isReady, setIsReady] = useState(supabaseConfigured);
  const [initAttempt, setInitAttempt] = useState(0);

  useEffect(() => {
    if (supabaseConfigured) return;

    let active = true;
    setIsInitializing(true);
    setInitError(null);
    initSupabase()
      .then(() => {
        if (active) setIsReady(true);
      })
      .catch((error) => {
        console.error("[App] Failed to initialize Supabase:", error);
        if (active) setInitError(error.message);
      })
      .finally(() => {
        if (active) setIsInitializing(false);
      });
    return () => { active = false; };
  }, [initAttempt]);

  if (isInitializing) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950">
        <LoadingIndicator message="Connecting to backend…" detail="The server may be waking up. Please wait." />
      </div>
    );
  }

  if (initError || !isReady) {
    return (
      <QueryClientProvider client={queryClient}>
        <TooltipProvider>
          <Toaster />
          <Sonner />
          <BrowserRouter future={routerFuture}>
            <Routes>
              <Route path="*" element={<Setup error={initError} onRetry={() => setInitAttempt((attempt) => attempt + 1)} />} />
            </Routes>
          </BrowserRouter>
        </TooltipProvider>
      </QueryClientProvider>
    );
  }

  return (
    <QueryClientProvider client={queryClient}>
      <TooltipProvider>
        <ImpersonationProvider>
          <QueryStatus />
          <Toaster />
          <Sonner />
          <ImpersonationBanner />
          <BrowserRouter future={routerFuture}>
            <Routes>
              <Route path="/auth" element={<Auth />} />
              <Route path="/setup" element={<Setup />} />
              <Route path="/onboard" element={<Onboard />} />
              <Route element={<AppShell />}>
                <Route path="/" element={<Dashboard />} />
                <Route path="/groups" element={<Groups />} />
                <Route path="/people" element={<People />} />
                <Route path="/import" element={<Import />} />
                <Route path="/provisioning" element={<Provisioning />} />
                <Route path="/external-groups" element={<ExternalGroups />} />
              <Route path="/my-groups" element={<MyGroups />} />
              </Route>
              <Route path="*" element={<NotFound />} />
            </Routes>
          </BrowserRouter>
        </ImpersonationProvider>
      </TooltipProvider>
    </QueryClientProvider>
  );
};

export default App;
