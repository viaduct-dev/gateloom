import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { onlineManager, QueryClient, QueryClientProvider, useQuery } from "@tanstack/react-query";
import { describe, expect, it, vi } from "vitest";
import QueryStatus from "@/components/QueryStatus";

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: Error) => void;
  const promise = new Promise<T>((resolvePromise, rejectPromise) => {
    resolve = resolvePromise;
    reject = rejectPromise;
  });
  return { promise, resolve, reject };
}

function DataQuery({ name, load, enabled = true }: {
  name: string;
  load: () => Promise<string>;
  enabled?: boolean;
}) {
  const { data } = useQuery({ queryKey: [name], queryFn: load, enabled });
  return <p>{data}</p>;
}

function renderQueries(children: React.ReactNode) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  const tree = (queries: React.ReactNode) => (
    <QueryClientProvider client={client}>
      <QueryStatus />
      {queries}
    </QueryClientProvider>
  );
  const view = render(tree(children));
  return { client, rerender: (queries: React.ReactNode) => view.rerender(tree(queries)) };
}

describe("Shared query status", () => {
  it("shows an animated loading status while the server has not responded", async () => {
    const response = deferred<string>();
    renderQueries(<DataQuery name="groups" load={() => response.promise} />);

    const status = await screen.findByRole("status");
    expect(status).toHaveTextContent("Loading data");
    expect(status.querySelector(".animate-spin")).toBeInTheDocument();

    await act(async () => response.resolve("Engineering"));
    expect(await screen.findByText("Engineering")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("status")).not.toBeInTheDocument());
  });

  it("keeps loading until all active requests have finished", async () => {
    const groups = deferred<string>();
    const people = deferred<string>();
    renderQueries(<>
      <DataQuery name="groups" load={() => groups.promise} />
      <DataQuery name="people" load={() => people.promise} />
    </>);

    await act(async () => groups.resolve("Engineering"));
    await screen.findByText("Engineering");
    expect(screen.getByRole("status")).toHaveTextContent("Loading data");

    await act(async () => people.resolve("Alice"));
    await waitFor(() => expect(screen.queryByRole("status")).not.toBeInTheDocument());
  });

  it("keeps cached data visible during a background refresh", async () => {
    const response = deferred<string>();
    const load = vi.fn().mockResolvedValueOnce("Engineering").mockReturnValue(response.promise);
    const { client } = renderQueries(<DataQuery name="groups" load={load} />);
    await screen.findByText("Engineering");

    act(() => { void client.invalidateQueries({ queryKey: ["groups"] }); });

    expect(await screen.findByRole("status")).toHaveTextContent("Refreshing data");
    expect(screen.getByText("Engineering")).toBeVisible();
    await act(async () => response.resolve("Updated Engineering"));
    await screen.findByText("Updated Engineering");
  });

  it("shows an error after failure and retries only failed reads", async () => {
    const failed = vi.fn().mockRejectedValueOnce(new Error("HTTP error: 503")).mockResolvedValue("Engineering");
    const successful = vi.fn().mockResolvedValue("Alice");
    renderQueries(<>
      <DataQuery name="groups" load={failed} />
      <DataQuery name="people" load={successful} />
    </>);
    expect(await screen.findByRole("alert")).toHaveTextContent("Some data could not be loaded");
    expect(screen.queryByRole("status")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    await screen.findByText("Engineering");
    expect(successful).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(screen.queryByRole("alert")).not.toBeInTheDocument());
  });

  it("does not show loading for disabled queries", () => {
    const load = vi.fn();
    renderQueries(<DataQuery name="admin-only" load={load} enabled={false} />);

    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(load).not.toHaveBeenCalled();
  });

  it("explains an offline connection and resumes when the browser reconnects", async () => {
    onlineManager.setOnline(false);
    try {
      const load = vi.fn().mockResolvedValue("Engineering");
      renderQueries(<DataQuery name="groups" load={load} />);
      expect(await screen.findByRole("status")).toHaveTextContent("Waiting for a connection");
      expect(load).not.toHaveBeenCalled();

      act(() => onlineManager.setOnline(true));

      await screen.findByText("Engineering");
      await waitFor(() => expect(screen.queryByRole("status")).not.toBeInTheDocument());
    } finally {
      onlineManager.setOnline(true);
    }
  });

  it("ignores an unfinished request after navigating away from its page", async () => {
    const response = deferred<string>();
    const { rerender } = renderQueries(<DataQuery name="groups" load={() => response.promise} />);
    await screen.findByRole("status");

    rerender(<p>Another page</p>);

    await waitFor(() => expect(screen.queryByRole("status")).not.toBeInTheDocument());
    await act(async () => response.resolve("Engineering"));
  });
});
