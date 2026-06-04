import { createContext, useContext, useState, ReactNode } from "react";

interface ImpersonationState {
  accessToken: string;
  userId: string;
  displayName: string;
}

interface ImpersonationContextValue {
  impersonation: ImpersonationState | null;
  startImpersonation: (state: ImpersonationState) => void;
  stopImpersonation: () => void;
}

const ImpersonationContext = createContext<ImpersonationContextValue>({
  impersonation: null,
  startImpersonation: () => {},
  stopImpersonation: () => {},
});

export function ImpersonationProvider({ children }: { children: ReactNode }) {
  const [impersonation, setImpersonation] = useState<ImpersonationState | null>(null);

  return (
    <ImpersonationContext.Provider
      value={{
        impersonation,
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
