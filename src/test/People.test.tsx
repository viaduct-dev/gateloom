import { screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import People from "@/pages/People";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

const PERSON = {
  id: "UGVyc29uOnBlcnNvbi0x",
  displayName: "Ada Lovelace",
  email: "ada@example.com",
  authUserId: "auth-1",
  createdAt: "2026-01-01T00:00:00Z",
};

function connection<T>(nodes: T[]) {
  return {
    edges: nodes.map((node, index) => ({ cursor: `cursor-${index}`, node })),
    pageInfo: { hasNextPage: false, endCursor: null },
  };
}

beforeEach(() => {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetPersons")) {
      return Promise.resolve({ persons: connection([PERSON]) });
    }
    if (query.includes("GetExternalIdentities")) {
      return Promise.resolve({ externalIdentities: connection([{
        id: "RXh0ZXJuYWxJZGVudGl0eTppZGVudGl0eS0x",
        person: { id: PERSON.id },
        provider: "github",
        externalUserId: "octocat-id",
        externalUsername: "octocat",
        verifiedAt: null,
      }]) });
    }
    return Promise.resolve({});
  });
});

describe("People", () => {
  it("loads identities with the people query instead of one request per row", async () => {
    renderWithProviders(<People />);

    await waitFor(() => expect(screen.getByText("Ada Lovelace")).toBeInTheDocument());

    expect(screen.getByText("GitHub")).toBeInTheDocument();
    expect(screen.getByText("@octocat")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(2);
    expect(mockExecuteGraphQL.mock.calls.some(([query]) => query.includes("GetPersons"))).toBe(true);
    expect(mockExecuteGraphQL.mock.calls.some(([query]) => query.includes("GetExternalIdentities"))).toBe(true);
    expect(mockExecuteGraphQL.mock.calls.every(([query]) => !query.includes("GetPersonExternalIdentities"))).toBe(true);
  });
});
