import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import MyGroups from "@/pages/MyGroups";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

beforeEach(() => {
  mockExecuteGraphQL.mockReset();
  mockExecuteGraphQL.mockResolvedValue({
    myGroups: {
      edges: [{
        cursor: "cursor-1",
        node: { id: "Z3JvdXA6Z3JvdXAtMQ==", name: "Engineering", description: "Builds things" },
      }],
      pageInfo: { hasNextPage: false, hasPreviousPage: false, startCursor: "cursor-1", endCursor: "cursor-1" },
    },
  });
});

describe("MyGroups", () => {
  it("reads the AppShell person from cache without creating a queryFn warning", async () => {
    const consoleError = vi.spyOn(console, "error").mockImplementation(() => {});

    renderWithProviders(<MyGroups />);

    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());

    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).toContain("query MyGroups");
    expect(consoleError.mock.calls.flat().join(" ")).not.toContain("No queryFn was passed");
    consoleError.mockRestore();
  });

  it("loads and appends the next connection page using its end cursor", async () => {
    const secondGroup = {
      id: "Z3JvdXA6Z3JvdXAtMg==",
      name: "Operations",
      description: "Keeps things running",
    };

    mockExecuteGraphQL.mockImplementation((query, variables) => {
      const isNextPage = variables?.after === "cursor-1";
      return Promise.resolve({
        myGroups: {
          edges: isNextPage
            ? [{ cursor: "cursor-2", node: secondGroup }]
            : [{
                cursor: "cursor-1",
                node: {
                  id: "Z3JvdXA6Z3JvdXAtMQ==",
                  name: "Engineering",
                  description: "Builds things",
                },
              }],
          pageInfo: {
            hasNextPage: !isNextPage,
            hasPreviousPage: isNextPage,
            startCursor: isNextPage ? "cursor-2" : "cursor-1",
            endCursor: isNextPage ? "cursor-2" : "cursor-1",
          },
        },
      });
    });

    renderWithProviders(<MyGroups />);

    await waitFor(() => expect(screen.getByText("Engineering")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Load more groups" }));

    await waitFor(() => expect(screen.getByText("Operations")).toBeInTheDocument());
    expect(screen.getByText("Engineering")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load more groups" })).not.toBeInTheDocument();

    const calls = mockExecuteGraphQL.mock.calls;
    expect(calls[0][1]).toEqual({ first: 50, after: null });
    expect(calls[1][1]).toEqual({ first: 50, after: "cursor-1" });
  });
});
