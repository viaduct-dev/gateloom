import { screen, waitFor, fireEvent } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { vi, describe, it, expect, beforeEach } from "vitest";
import OnboardingModal from "@/components/OnboardingModal";
import * as graphql from "@/lib/graphql";
import { renderWithProviders } from "./helpers";

vi.mock("@/lib/graphql", async (importOriginal) => ({
  ...(await importOriginal<typeof graphql>()),
  executeGraphQL: vi.fn(),
}));

const mockExecuteGraphQL = vi.mocked(graphql.executeGraphQL);

// GitHub API lookup is a direct fetch, not executeGraphQL
const mockFetch = vi.fn();
global.fetch = mockFetch;

const GROUPS = [
  { id: "grp-1", name: "Admins", createdBy: "u1", createdAt: "2024-01-01", members: [] },
  { id: "grp-2", name: "Engineering", createdBy: "u1", createdAt: "2024-01-01", members: [] },
];

function setupMocks() {
  mockExecuteGraphQL.mockImplementation((query: string) => {
    if (query.includes("GetGroups")) return Promise.resolve({ groups: GROUPS });
    if (query.includes("CreatePerson")) return Promise.resolve({ createPerson: { id: "per-new", displayName: "Rusty Phillips", email: "rusty@example.com" } });
    if (query.includes("SetIdentity")) return Promise.resolve({ setIdentity: { id: "id-1", provider: "github", externalUserId: "12345", externalUsername: "rusty" } });
    if (query.includes("AddGroupMember")) return Promise.resolve({ addGroupMember: { id: "mem-1", personId: "per-new", groupId: "grp-1", joinedAt: "2024-01-01" } });
    return Promise.resolve({});
  });

  mockFetch.mockResolvedValue({
    ok: true,
    json: async () => ({ id: 12345, login: "rusty" }),
  });
}

beforeEach(() => {
  setupMocks();
  mockFetch.mockClear();
  mockExecuteGraphQL.mockClear();
});

function renderModal(open = true) {
  const onClose = vi.fn();
  renderWithProviders(<OnboardingModal open={open} onClose={onClose} />);
  return { onClose };
}

describe("OnboardingModal", () => {
  it("does not render when closed", () => {
    renderModal(false);
    expect(screen.queryByText("Onboard New User")).not.toBeInTheDocument();
  });

  it("renders with the first step active", () => {
    renderModal();
    expect(screen.getByText("Onboard New User")).toBeInTheDocument();
    expect(screen.getByPlaceholderText("Rusty Phillips")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();
  });

  it("enables Continue only after entering a name", async () => {
    const user = userEvent.setup();
    renderModal();
    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    expect(screen.getByRole("button", { name: "Continue" })).not.toBeDisabled();
  });

  it("advances through all steps", async () => {
    const user = userEvent.setup();
    renderModal();

    // Step 1: User Info
    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 2: GitHub
    expect(screen.getByPlaceholderText("octocat")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 3: Discord
    expect(screen.getByPlaceholderText(/rusty or rusty#/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 4: Google
    expect(screen.getByPlaceholderText("rusty@gmail.com")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 5: Groups
    expect(screen.getByText("Admins")).toBeInTheDocument();
    expect(screen.getByText("Engineering")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 6: Review
    expect(screen.getByText("Alice")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Complete Provisioning" })).toBeInTheDocument();
  });

  it("GitHub Lookup button fetches numeric ID", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    await user.type(screen.getByPlaceholderText("octocat"), "rusty");
    fireEvent.click(screen.getByRole("button", { name: "Lookup ID" }));

    await waitFor(() => expect(screen.getByText(/Found/)).toBeInTheDocument());
    expect(mockFetch).toHaveBeenCalledWith("https://api.github.com/users/rusty");
    // ID field should be populated
    expect(screen.getByDisplayValue("12345")).toBeInTheDocument();
  });

  it("shows error when GitHub Lookup fails", async () => {
    mockFetch.mockResolvedValueOnce({ ok: false });
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    await user.type(screen.getByPlaceholderText("octocat"), "unknown-user");
    fireEvent.click(screen.getByRole("button", { name: "Lookup ID" }));

    await waitFor(() => expect(screen.getByText("User not found on GitHub")).toBeInTheDocument());
  });

  it("can navigate back to previous steps via step pills", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(screen.getByPlaceholderText("octocat")).toBeInTheDocument();

    // Click the "User Info" step pill to go back
    fireEvent.click(screen.getByText("User Info"));
    expect(screen.getByPlaceholderText("Rusty Phillips")).toBeInTheDocument();
  });

  it("selects groups via checkboxes", async () => {
    const user = userEvent.setup();
    renderModal();

    // Navigate to Groups step
    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Alice");
    for (let i = 0; i < 4; i++) fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    const checkboxes = screen.getAllByRole("checkbox");
    expect(checkboxes).toHaveLength(2); // Admins + Engineering

    fireEvent.click(checkboxes[0]); // select Admins
    expect(checkboxes[0]).toBeChecked();
  });

  it("calls createPerson, setIdentity, and addGroupMember on Complete Provisioning", async () => {
    const user = userEvent.setup();
    renderModal();

    // Step 1: name + email
    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Rusty Phillips");
    await user.type(screen.getByPlaceholderText("rusty@example.com"), "rusty@example.com");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 2: GitHub
    await user.type(screen.getByPlaceholderText("octocat"), "rusty");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 3: Discord — skip
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 4: Google — skip
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 5: Groups — select Engineering
    await waitFor(() => screen.getByText("Engineering"));
    const checkboxes = screen.getAllByRole("checkbox");
    fireEvent.click(checkboxes[1]); // Engineering
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 6: Complete
    fireEvent.click(screen.getByRole("button", { name: "Complete Provisioning" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("CreatePerson"),
        expect.objectContaining({ input: expect.objectContaining({ displayName: "Rusty Phillips" }) })
      )
    );
    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("SetIdentity"),
        expect.objectContaining({ input: expect.objectContaining({ provider: "github", externalUsername: "rusty" }) })
      )
    );
    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("AddGroupMember"),
        expect.objectContaining({ groupId: "grp-2" })
      )
    );
  });

  it("closes without saving when close button is clicked", async () => {
    const { onClose } = renderModal();
    fireEvent.click(screen.getByTestId("onboarding-close"));
    expect(onClose).toHaveBeenCalled();
    const createPersonCalls = mockExecuteGraphQL.mock.calls.filter(([q]) =>
      typeof q === "string" && q.includes("CreatePerson")
    );
    expect(createPersonCalls).toHaveLength(0);
  });

  it("shows step 1 again when modal is freshly opened", () => {
    renderModal();
    // First step is always shown — name field is empty placeholder
    expect(screen.getByPlaceholderText("Rusty Phillips")).toBeInTheDocument();
    expect(screen.getByPlaceholderText("Rusty Phillips")).toHaveValue("");
  });
});
