import { useState, useEffect, Suspense } from "react";
import { Toaster } from "@/components/ui/toaster";
import { Toaster as Sonner } from "@/components/ui/sonner";
import { TooltipProvider } from "@/components/ui/tooltip";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Routes, Route } from "react-router-dom";
import AppShell from "@/components/AppShell";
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
import { getRoutes } from "@/lib/plugin-registry";
import "@/modules/buffer";

const queryClient = new QueryClient();
const routerFuture = {
  v7_relativeSplatPath: true,
  v7_startTransition: true,
} as const;

const App = () => {
  const [isInitializing, setIsInitializing] = useState(!supabaseConfigured);
  const [initError, setInitError] = useState<string | null>(null);
  const [isReady, setIsReady] = useState(supabaseConfigured);

  useEffect(() => {
    if (supabaseConfigured) return;

    initSupabase()
      .then(() => {
        setIsReady(true);
        setIsInitializing(false);
      })
      .catch((error) => {
        console.error("[App] Failed to initialize Supabase:", error);
        setInitError(error.message);
        setIsInitializing(false);
      });
  }, []);

  if (isInitializing) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950">
        <div className="text-center">
          <div className="mx-auto mb-4 h-8 w-8 animate-spin rounded-full border-b-2 border-blue-500" />
          <p className="text-slate-400">Connecting to backend…</p>
        </div>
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
              <Route path="*" element={<Setup error={initError} />} />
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
                {getRoutes().map(({ path, component: Component }) => (
                  <Route
                    key={path}
                    path={path}
                    element={<Suspense fallback={null}><Component /></Suspense>}
                  />
                ))}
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
