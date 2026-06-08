import { useEffect, useRef } from "react";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import { setImpersonationToken } from "@/lib/graphql";
import { useQueryClient } from "@tanstack/react-query";

export default function ImpersonationBanner() {
  const { impersonation, stopImpersonation } = useImpersonation();
  const queryClient = useQueryClient();
  const prevImpersonation = useRef(impersonation);

  useEffect(() => {
    // Sync module-level token on every render (including initial mount after reload)
    if (impersonation) {
      setImpersonationToken({
        accessToken: impersonation.accessToken,
        userId: impersonation.userId,
      });
    } else {
      setImpersonationToken(null);
    }
    // Only invalidate queries when impersonation actually changes (not on unrelated re-renders)
    if (prevImpersonation.current !== impersonation) {
      queryClient.invalidateQueries();
      prevImpersonation.current = impersonation;
    }
  }, [impersonation, queryClient]);

  if (!impersonation) return null;

  return (
    <div className="fixed top-0 left-0 right-0 z-50 flex items-center justify-between bg-amber-500 px-4 py-2 text-sm font-medium text-black shadow-lg">
      <div className="flex items-center gap-2">
        <span>⚠</span>
        <span>
          Impersonating <strong>{impersonation.displayName}</strong> — all actions are performed as this user
        </span>
      </div>
      <button
        onClick={stopImpersonation}
        className="rounded bg-black/20 px-3 py-1 text-xs font-semibold hover:bg-black/30 transition"
      >
        Stop Impersonating
      </button>
    </div>
  );
}
