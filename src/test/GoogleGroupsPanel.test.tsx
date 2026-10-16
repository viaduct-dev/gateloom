import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { BACKEND_URL } from "@/lib/backend-url";
import GoogleGroupsPanel from "@/components/GoogleGroupsPanel";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (original) => ({ ...(await original<typeof graphql>()), executeGraphQL: vi.fn() }));
const execute = vi.mocked(graphql.executeGraphQL);
const groups = [{ id: btoa("Group:engineering"), name: "Engineering" }];
const groupConnection = { edges: groups.map((node) => ({ node })), pageInfo: { hasNextPage: false, endCursor: null } };
const target = { id: "google-group", name: "Engineering Docs", email: "engineering@example.com", domain: "example.com", memberships: [] };

beforeEach(() => {
  vi.clearAllMocks();
  execute.mockImplementation(async (query) => {
    if (query === graphql.GET_GOOGLE_GROUPS) return { canManageGoogle: true, googleGroups: [target], availableGateloomGroups: groupConnection };
    if (query === graphql.SYNC_GOOGLE_GROUP) return { syncGoogleGroup: { syncJob: { id: "preview-job" } } };
    if (query === graphql.GET_GOOGLE_GROUP_SYNC_JOB) return { syncJob: { id: "preview-job", status: "SUCCEEDED", action: "PREVIEW_ASSET", planSummary: "create: 1" } };
    return {};
  });
});

describe("Google Groups membership management", () => {
  it("labels simulation and fills the sample registration without requiring Google credentials", async () => {
    execute.mockImplementation(async (query) => query === graphql.GET_GOOGLE_GROUPS
      ? { googleGroupSimulation: true, canManageGoogle: true, googleGroups: [], availableGateloomGroups: groupConnection }
      : {});
    renderWithProviders(<GoogleGroupsPanel />);
    fireEvent.click(await screen.findByRole("button", { name: "Use sample group" }));
    expect(screen.getByText(/Membership changes affect local test state only/)).toBeInTheDocument();
    expect(screen.getByLabelText("Google Workspace domain")).toHaveValue("gateloom.test");
    expect(screen.getByLabelText("Google Group email")).toHaveValue("docs@gateloom.test");
    fireEvent.click(screen.getByRole("button", { name: "Register Google Group" }));
    await waitFor(() => expect(execute).toHaveBeenCalledWith(graphql.REGISTER_GOOGLE_GROUP,
      { input: { domain: "gateloom.test", email: "docs@gateloom.test" } }, `${BACKEND_URL}/graphql/google`));
  });

  it("previews membership changes and shows the result", async () => {
    renderWithProviders(<GoogleGroupsPanel />);
    fireEvent.click(await screen.findByRole("button", { name: "Preview" }));
    await waitFor(() => expect(execute).toHaveBeenCalledWith(graphql.SYNC_GOOGLE_GROUP, { externalGroupId: "google-group", preview: true }, `${BACKEND_URL}/graphql/google`));
    expect(await screen.findByRole("status")).toHaveTextContent("Membership preview: SUCCEEDED — create: 1");
  });

  it("uses the Google tenant editor permission for mapping controls", async () => {
    execute.mockResolvedValue({ canManageGoogle: false, googleGroups: [target], availableGateloomGroups: groupConnection });
    renderWithProviders(<GoogleGroupsPanel />);
    await screen.findByText("Engineering Docs");
    expect(screen.queryByRole("button", { name: "Register Google Group" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Sync membership" })).not.toBeInTheDocument();
  });

  it("adds a mapping with the Gateloom group GlobalID", async () => {
    renderWithProviders(<GoogleGroupsPanel />);
    fireEvent.change(await screen.findByLabelText("Add Gateloom group to Engineering Docs"), { target: { value: groups[0].id } });
    await waitFor(() => expect(execute).toHaveBeenCalledWith(graphql.CREATE_GOOGLE_GROUP_MEMBERSHIP, {
      input: { externalGroupId: "google-group", groupId: groups[0].id },
    }, `${BACKEND_URL}/graphql/google`));
  });
});
