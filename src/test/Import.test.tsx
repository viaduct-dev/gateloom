import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Import from "@/pages/Import";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()), executeGraphQL: vi.fn(),
}));
const execute = vi.mocked(graphql.executeGraphQL);
const person = { id: "person-1", displayName: "Ada Lovelace", email: "ada@example.com" };
const connection = { edges: [{ cursor: "one", node: person }], pageInfo: { hasNextPage: false, endCursor: "one" } };

beforeEach(() => {
  execute.mockReset();
  execute.mockImplementation(async (query) => {
    if (query.includes("ImportProviderIdentities")) return { importProviderIdentities: { importSummary: {
      imported: 1, alreadyMapped: 0, unmatched: 0, unmatchedUsernames: [],
    } } };
    return {
      orgTeams: [{ id: "team-1", slug: "platform", name: "Platform", membersCount: 1 }],
      githubTeams: [{ id: "registered-1", slug: "platform", name: "Platform" }],
      persons: connection,
    };
  });
});

describe("Import page reads", () => {
  it("loads teams, registration status, and people in one operation", async () => {
    renderWithProviders(<Import />);
    await screen.findByText("Ada Lovelace");
    expect(screen.getByText("Platform")).toBeInTheDocument();
    expect(screen.getByText("Registered")).toBeInTheDocument();
    expect(execute).toHaveBeenCalledTimes(1);
    expect(execute.mock.calls[0][0]).toContain("query GetImportPage");
  });

  it("refreshes only the persons cache after importing identities", async () => {
    renderWithProviders(<Import />);
    await screen.findByText("Ada Lovelace");
    fireEvent.click(screen.getByRole("button", { name: "Import Members" }));
    await screen.findByText("Last Import Result");
    await waitFor(() => expect(execute).toHaveBeenCalledTimes(3));
    expect(execute.mock.calls[1][0]).toContain("mutation ImportProviderIdentities");
    expect(execute.mock.calls[2][0]).toContain("query GetPersons");
    expect(execute.mock.calls[2][0]).not.toContain("orgTeams");
  });
});
