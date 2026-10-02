import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useImpersonation } from "@/contexts/ImpersonationContext";
import People from "@/pages/People";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

vi.mock("@/contexts/ImpersonationContext", () => ({ useImpersonation: vi.fn() }));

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
  mockExecuteGraphQL.mockReset();
  vi.mocked(useImpersonation).mockReturnValue({ isAdmin: false, impersonation: null, startImpersonation: vi.fn(), stopImpersonation: vi.fn() });
  mockExecuteGraphQL.mockImplementation((query: string) => {
    const data = {};
    if (query.includes("GetPersons")) {
      Object.assign(data, { persons: connection([PERSON]) });
    }
    if (query.includes("GetExternalIdentities")) {
      Object.assign(data, { externalIdentities: connection([{
        id: "RXh0ZXJuYWxJZGVudGl0eTppZGVudGl0eS0x",
        person: { id: PERSON.id },
        provider: "github",
        externalUserId: "octocat-id",
        externalUsername: "octocat",
        verifiedAt: null,
      }]) });
    }
    if (query.includes("PendingOnboardingRequests")) Object.assign(data, { pendingOnboardingRequests: [] });
    return Promise.resolve(data);
  });
});

describe("People", () => {
  it("loads identities with the people query instead of one request per row", async () => {
    renderWithProviders(<People />);

    await waitFor(() => expect(screen.getByText("Ada Lovelace")).toBeInTheDocument());

    expect(screen.getByText("GitHub")).toBeInTheDocument();
    expect(screen.getByText("@octocat")).toBeInTheDocument();
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).not.toContain("PendingOnboardingRequests");
    expect(mockExecuteGraphQL.mock.calls.some(([query]) => query.includes("GetPersons"))).toBe(true);
    expect(mockExecuteGraphQL.mock.calls.some(([query]) => query.includes("GetExternalIdentities"))).toBe(true);
    expect(mockExecuteGraphQL.mock.calls.every(([query]) => !query.includes("GetPersonExternalIdentities"))).toBe(true);
  });

  it("includes the admin onboarding queue in the same request", async () => {
    vi.mocked(useImpersonation).mockReturnValue({ isAdmin: true, impersonation: null, startImpersonation: vi.fn(), stopImpersonation: vi.fn() });
    renderWithProviders(<People />);
    await screen.findByText("Ada Lovelace");
    expect(mockExecuteGraphQL).toHaveBeenCalledTimes(1);
    expect(mockExecuteGraphQL.mock.calls[0][0]).toContain("PendingOnboardingRequests");
  });

  it("pages people and identities independently with their returned cursors", async () => {
    const nextPerson = {
      ...PERSON,
      id: "UGVyc29uOnBlcnNvbi0y",
      displayName: "Grace Hopper",
      email: "grace@example.com",
    };
    const nextIdentity = {
      id: "RXh0ZXJuYWxJZGVudGl0eTppZGVudGl0eS0y",
      person: { id: nextPerson.id },
      provider: "github",
      externalUserId: "grace-id",
      externalUsername: "grace",
      verifiedAt: null,
    };

    mockExecuteGraphQL.mockImplementation((query, variables) => {
      const data = {};
      if (query.includes("GetPersons")) {
        const nextPage = variables?.after === "person-cursor";
        Object.assign(data, {
          persons: {
            edges: [{ cursor: nextPage ? "person-cursor-2" : "person-cursor", node: nextPage ? nextPerson : PERSON }],
            pageInfo: {
              hasNextPage: !nextPage,
              endCursor: nextPage ? "person-cursor-2" : "person-cursor",
            },
          },
        });
      }
      if (query.includes("GetExternalIdentities")) {
        const nextPage = variables?.after === "identity-cursor";
        Object.assign(data, {
          externalIdentities: {
            edges: [{
              cursor: nextPage ? "identity-cursor-2" : "identity-cursor",
              node: nextPage ? nextIdentity : {
                id: "RXh0ZXJuYWxJZGVudGl0eTppZGVudGl0eS0x",
                person: { id: PERSON.id },
                provider: "github",
                externalUserId: "octocat-id",
                externalUsername: "octocat",
                verifiedAt: null,
              },
            }],
            pageInfo: {
              hasNextPage: !nextPage,
              endCursor: nextPage ? "identity-cursor-2" : "identity-cursor",
            },
          },
        });
      }
      return Promise.resolve(data);
    });

    renderWithProviders(<People />);
    await waitFor(() => expect(screen.getByText("Ada Lovelace")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "Load more people" }));
    await waitFor(() => expect(screen.getByText("Grace Hopper")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "Load more identities" }));
    await waitFor(() => expect(screen.getByText("@grace")).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Load more people" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load more identities" })).not.toBeInTheDocument();

    expect(mockExecuteGraphQL).toHaveBeenCalledWith(
      expect.stringContaining("GetPersons"),
      { first: 50, after: "person-cursor" },
    );
    expect(mockExecuteGraphQL).toHaveBeenCalledWith(
      expect.stringContaining("GetExternalIdentities"),
      { first: 50, after: "identity-cursor" },
    );
  });
});
