import { createContext, useContext, useState, useEffect, useMemo, useRef, ReactNode } from "react";
import { QueryClientProvider } from "@tanstack/react-query";
import type { Session } from "@supabase/supabase-js";
import { getSupabase } from "@/integrations/supabase/client";
import { setImpersonationToken } from "@/lib/graphql";
import { createIdentityQueryClient, observeMutations } from "@/lib/query-cache";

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

interface StoredImpersonation extends ImpersonationState {
  ownerUserId: string;
}

interface IdentityState {
  session: Session | null;
  impersonation: StoredImpersonation | null;
  ready: boolean;
  generation: number;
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

function loadFromStorage(): StoredImpersonation | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    const value = raw ? JSON.parse(raw) : null;
    // Discard legacy tokens that were not bound to the administrator's session.
    return value && typeof value.ownerUserId === "string" &&
      typeof value.accessToken === "string" && typeof value.userId === "string" &&
      typeof value.displayName === "string" ? value : null;
  } catch {
    return null;
  }
}

/** A fresh cache and component tree for every identity transition. */
function IdentityQueries({ children }: { children: ReactNode }) {
  const [client] = useState(createIdentityQueryClient);
  useEffect(() => {
    const stop = observeMutations(client);
    return () => { stop(); client.clear(); };
  }, [client]);
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}

export function ImpersonationProvider({ children }: { children: ReactNode }) {
  const [identity, setIdentity] = useState<IdentityState>(() => ({
    session: null, impersonation: loadFromStorage(), ready: false, generation: 0,
  }));
  const current = useRef(identity);

  const commitIdentity = (next: IdentityState) => {
    // Change the request token before mounting queries for the new identity.
    setImpersonationToken(next.impersonation);
    if (next.impersonation) {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify(next.impersonation));
    } else {
      sessionStorage.removeItem(STORAGE_KEY);
    }
    current.current = next;
    setIdentity(next);
  };

  useEffect(() => {
    let active = true;
    let receivedAuthEvent = false;
    const applySession = (session: Session | null) => {
      const previous = current.current;
      const impersonation = session && decodeIsAdmin(session.access_token) &&
        previous.impersonation?.ownerUserId === session.user.id ? previous.impersonation : null;
      const changed = previous.session?.user.id !== session?.user.id ||
        previous.impersonation !== impersonation ||
        (!!previous.session && !!session && decodeIsAdmin(previous.session.access_token) !== decodeIsAdmin(session.access_token));
      commitIdentity({ session, impersonation, ready: true, generation: previous.generation + Number(changed) });
    };
    const supabase = getSupabase();
    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, session) => {
      if (!active) return;
      receivedAuthEvent = true;
      applySession(session);
    });
    supabase.auth.getSession().then(({ data: { session } }) => {
      // An old getSession response must not undo a later sign-out/account switch.
      if (active && !receivedAuthEvent) applySession(session);
    });
    return () => { active = false; subscription.unsubscribe(); };
  }, []);

  const isAdmin = useMemo(() => {
    const token = identity.impersonation?.accessToken ?? identity.session?.access_token;
    return token ? decodeIsAdmin(token) : false;
  }, [identity]);

  const startImpersonation = (value: ImpersonationState) => {
    const previous = current.current;
    if (!previous.session || !decodeIsAdmin(previous.session.access_token)) return;
    commitIdentity({ ...previous,
      impersonation: { ...value, ownerUserId: previous.session.user.id },
      generation: previous.generation + 1,
    });
  };
  const stopImpersonation = () => {
    const previous = current.current;
    commitIdentity({ ...previous, impersonation: null, generation: previous.generation + 1 });
  };

  // Do not mount private queries before the saved token's owner is verified.
  if (!identity.ready) return null;

  return (
    <ImpersonationContext.Provider value={{ impersonation: identity.impersonation, isAdmin, startImpersonation, stopImpersonation }}>
      <IdentityQueries key={identity.generation}>{children}</IdentityQueries>
    </ImpersonationContext.Provider>
  );
}

export function useImpersonation() {
  return useContext(ImpersonationContext);
}
