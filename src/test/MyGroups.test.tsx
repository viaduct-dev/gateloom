import { screen, waitFor } from "@testing-library/react";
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
});
