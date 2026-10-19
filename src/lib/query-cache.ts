import { QueryClient } from "@tanstack/react-query";
import { getOperationAST, parse } from "graphql";

const mutationListeners = new Set<() => void>();

/** Retain page data until it is invalidated or the identity's client is cleared. */
export function createIdentityQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: { staleTime: Infinity, gcTime: Infinity },
    },
  });
}

export function observeMutations(client: QueryClient) {
  const invalidate = () => { void client.invalidateQueries(); };
  mutationListeners.add(invalidate);
  return () => { mutationListeners.delete(invalidate); };
}

/** Capture the originating identity before any asynchronous authentication or I/O. */
export function mutationCompleted(query: string): () => void {
  if (getOperationAST(parse(query))?.operation !== "mutation") return () => {};
  const listeners = [...mutationListeners];
  return () => {
    for (const listener of listeners) {
      // A late response must not invalidate a replacement identity's cache.
      if (mutationListeners.has(listener)) listener();
    }
  };
}
