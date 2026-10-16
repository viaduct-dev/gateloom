import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useState } from "react";
import { QueryClient, useQuery, useQueryClient } from "@tanstack/react-query";
import type { AuthChangeEvent, Session } from "@supabase/supabase-js";
import { ImpersonationProvider, useImpersonation } from "@/contexts/ImpersonationContext";
import { setImpersonationToken } from "@/lib/graphql";

const auth = vi.hoisted(() => ({ getSession: vi.fn(), onAuthStateChange: vi.fn() }));
vi.mock("@/integrations/supabase/client", () => ({ getSupabase: () => ({ auth }) }));
vi.mock("@/lib/graphql", () => ({ setImpersonationToken: vi.fn() }));

const storageKey = "viaaccess_impersonation";
function session(id: string, admin = false): Session {
  return { user: { id }, access_token: `header.${btoa(JSON.stringify({ app_metadata: { is_admin: admin } }))}.signature` } as Session;
}
const admin = session("administrator", true);
const viewer = session("viewer");
let authChanged: (event: AuthChangeEvent, session: Session | null) => void;
let clients: QueryClient[];
const loadPrivate = vi.fn<() => Promise<string>>();

function Probe() {
  const client = useQueryClient();
  if (!clients.includes(client)) clients.push(client);
  const { impersonation, startImpersonation, stopImpersonation } = useImpersonation();
  const [modal, setModal] = useState(false);
  const query = useQuery({ queryKey: ["privateRoster"], queryFn: loadPrivate, retry: false });
  return <>
    <span>{query.data ?? "Loading private data"}</span>
    {modal && <span>Private roster modal</span>}
    <span>{impersonation?.userId ?? "real identity"}</span>
    <button onClick={() => setModal(true)}>Open modal</button>
    <button onClick={() => startImpersonation({ userId: viewer.user.id, accessToken: viewer.access_token, displayName: "Viewer" })}>Impersonate</button>
    <button onClick={stopImpersonation}>Stop impersonating</button>
  </>;
}

beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  clients = [];
  auth.getSession.mockResolvedValue({ data: { session: admin } });
  auth.onAuthStateChange.mockImplementation((callback) => {
    authChanged = callback;
    return { data: { subscription: { unsubscribe: vi.fn() } } };
  });
  loadPrivate.mockReset().mockResolvedValue("Administrator private roster");
});

describe("identity isolation", () => {
  it("discards cached data and component state on logout and another login", async () => {
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await screen.findByText("Administrator private roster");
    fireEvent.click(screen.getByText("Open modal"));
    expect(screen.getByText("Private roster modal")).toBeInTheDocument();
    const originalClient = clients[0];
    loadPrivate.mockImplementation(() => new Promise(() => {}));
    act(() => authChanged("SIGNED_OUT", null));
    expect(screen.queryByText("Administrator private roster")).not.toBeInTheDocument();
    expect(screen.queryByText("Private roster modal")).not.toBeInTheDocument();
    expect(originalClient.getQueryCache().getAll()).toHaveLength(0);
    act(() => authChanged("SIGNED_IN", viewer));
    expect(screen.queryByText("Administrator private roster")).not.toBeInTheDocument();
    expect(clients.at(-1)).not.toBe(originalClient);
  });

  it("isolates both entering and leaving impersonation before requests start", async () => {
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await screen.findByText("Administrator private roster");
    const realClient = clients[0];
    loadPrivate.mockImplementationOnce(async () => {
      expect(setImpersonationToken).toHaveBeenLastCalledWith(expect.objectContaining({ userId: "viewer" }));
      return "Viewer data";
    });
    fireEvent.click(screen.getByText("Impersonate"));
    await screen.findByText("Viewer data");
    expect(screen.queryByText("Administrator private roster")).not.toBeInTheDocument();
    expect(realClient.getQueryCache().getAll()).toHaveLength(0);
    const impersonatedClient = clients.at(-1)!;
    loadPrivate.mockImplementationOnce(async () => {
      expect(setImpersonationToken).toHaveBeenLastCalledWith(null);
      return "Refetched administrator data";
    });
    fireEvent.click(screen.getByText("Stop impersonating"));
    await screen.findByText("Refetched administrator data");
    expect(screen.queryByText("Viewer data")).not.toBeInTheDocument();
    expect(impersonatedClient.getQueryCache().getAll()).toHaveLength(0);
  });

  it("does not reuse an impersonation token after signing out", async () => {
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await screen.findByText("Administrator private roster");
    fireEvent.click(screen.getByText("Impersonate"));
    expect(sessionStorage.getItem(storageKey)).toContain('"ownerUserId":"administrator"');
    act(() => authChanged("SIGNED_OUT", null));
    expect(sessionStorage.getItem(storageKey)).toBeNull();
    expect(setImpersonationToken).toHaveBeenLastCalledWith(null);
    act(() => authChanged("SIGNED_IN", viewer));
    expect(screen.getByText("real identity")).toBeInTheDocument();
  });

  it("rejects a stored token belonging to another administrator before mounting queries", async () => {
    sessionStorage.setItem(storageKey, JSON.stringify({ ownerUserId: "another-admin", userId: "viewer", accessToken: viewer.access_token, displayName: "Viewer" }));
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await screen.findByText("Administrator private roster");
    expect(sessionStorage.getItem(storageKey)).toBeNull();
    expect(setImpersonationToken).toHaveBeenLastCalledWith(null);
  });

  it("prevents a late request from repopulating the next identity's cache", async () => {
    let finishOld!: (value: string) => void;
    loadPrivate.mockImplementationOnce(() => new Promise((resolve) => { finishOld = resolve; }));
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await waitFor(() => expect(loadPrivate).toHaveBeenCalledOnce());
    loadPrivate.mockResolvedValue("Viewer data");
    act(() => authChanged("SIGNED_IN", viewer));
    await screen.findByText("Viewer data");
    await act(async () => finishOld("Late administrator roster"));
    expect(screen.queryByText("Late administrator roster")).not.toBeInTheDocument();
    expect(clients.at(-1)!.getQueryData(["privateRoster"])).toBe("Viewer data");
  });

  it("ignores stale session initialization after logout", async () => {
    let finishSession!: (value: { data: { session: Session } }) => void;
    auth.getSession.mockImplementation(() => new Promise((resolve) => { finishSession = resolve; }));
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    expect(loadPrivate).not.toHaveBeenCalled();
    act(() => authChanged("SIGNED_OUT", null));
    await act(async () => finishSession({ data: { session: admin } }));
    fireEvent.click(screen.getByText("Impersonate"));
    expect(setImpersonationToken).toHaveBeenLastCalledWith(null);
    expect(sessionStorage.getItem(storageKey)).toBeNull();
  });

  it("keeps the current cache across token refresh for the same identity", async () => {
    render(<ImpersonationProvider><Probe /></ImpersonationProvider>);
    await screen.findByText("Administrator private roster");
    const client = clients[0];
    act(() => authChanged("TOKEN_REFRESHED", { ...admin, access_token: admin.access_token + "refresh" }));
    expect(clients.at(-1)).toBe(client);
    expect(loadPrivate).toHaveBeenCalledOnce();
  });
});
