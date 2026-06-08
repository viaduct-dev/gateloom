import { createContext, useContext, useState, useEffect, useMemo, ReactNode } from "react";
import { getSupabase } from "@/integrations/supabase/client";

const STORAGE_KEY = "viaaccess_impersonation";

function decodeIsAdmin(token: string): boolean {
  try {
    const payload = JSON.parse(atob(token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
    return payload?.app_metadata?.is_admin === true;
  } catch {
    return false;
  }
}

interface ImpersonationState {
  accessToken: string;
  userId: string;
  displayName: string;
}

interface ImpersonationContextValue {
  impersonation: ImpersonationState | null;
  /** true if the current active identity (real or impersonated) is an admin */
  isAdmin: boolean;
  startImpersonation: (state: ImpersonationState) => void;
  stopImpersonation: () => void;
}

const ImpersonationContext = createContext<ImpersonationContextValue>({
  impersonation: null,
  isAdmin: false,
  startImpersonation: () => {},
  stopImpersonation: () => {},
});

function loadFromStorage(): ImpersonationState | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function ImpersonationProvider({ children }: { children: ReactNode }) {
  const [impersonation, setImpersonation] = useState<ImpersonationState | null>(loadFromStorage);
  const [realSessionToken, setRealSessionToken] = useState<string | null>(null);

  useEffect(() => {
    if (impersonation) {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify(impersonation));
    } else {
      sessionStorage.removeItem(STORAGE_KEY);
    }
  }, [impersonation]);

  useEffect(() => {
    const supabase = getSupabase();
    supabase.auth.getSession().then(({ data: { session } }) => {
      setRealSessionToken(session?.access_token ?? null);
    });
    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, session) => {
      setRealSessionToken(session?.access_token ?? null);
    });
    return () => subscription.unsubscribe();
  }, []);

  const isAdmin = useMemo(() => {
    const token = impersonation ? impersonation.accessToken : realSessionToken;
    return token ? decodeIsAdmin(token) : false;
  }, [impersonation, realSessionToken]);

  return (
    <ImpersonationContext.Provider
      value={{
        impersonation,
        isAdmin,
        startImpersonation: setImpersonation,
        stopImpersonation: () => setImpersonation(null),
      }}
    >
      {children}
    </ImpersonationContext.Provider>
  );
}

export function useImpersonation() {
  return useContext(ImpersonationContext);
}
