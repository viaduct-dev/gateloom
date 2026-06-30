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

beforeEach(() => {
  mockExecuteGraphQL.mockReset();
  mockExecuteGraphQL.mockResolvedValue({
    inviteUser: { userErrors: [], person: { id: "person-1", email: "rusty@example.com", displayName: "Rusty Phillips" } },
  });
});

function renderModal(open = true) {
  const onClose = vi.fn();
  renderWithProviders(<OnboardingModal open={open} onClose={onClose} />);
  return { onClose };
}

describe("OnboardingModal", () => {
  it("does not render when closed", () => {
    renderModal(false);

    expect(screen.queryByText("Invite User")).not.toBeInTheDocument();
  });

  it("renders the invite form", () => {
    renderModal();

    expect(screen.getByText("Invite User")).toBeInTheDocument();
    expect(screen.getByPlaceholderText("user@example.com")).toBeInTheDocument();
    expect(screen.getByPlaceholderText("Rusty Phillips")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Send invite" })).toBeDisabled();
  });

  it("enables Send invite only after entering an email", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("user@example.com"), "rusty@example.com");

    expect(screen.getByRole("button", { name: "Send invite" })).not.toBeDisabled();
  });

  it("submits an invite with email and display name", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("user@example.com"), "rusty@example.com");
    await user.type(screen.getByPlaceholderText("Rusty Phillips"), "Rusty Phillips");
    fireEvent.click(screen.getByRole("button", { name: "Send invite" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("InviteUser"),
        { email: "rusty@example.com", displayName: "Rusty Phillips" }
      )
    );
    expect(await screen.findByText(/Invite sent to/)).toBeInTheDocument();
  });

  it("omits a blank display name", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("user@example.com"), "rusty@example.com");
    fireEvent.click(screen.getByRole("button", { name: "Send invite" }));

    await waitFor(() =>
      expect(mockExecuteGraphQL).toHaveBeenCalledWith(
        expect.stringContaining("InviteUser"),
        { email: "rusty@example.com", displayName: undefined }
      )
    );
  });

  it("resets the form when inviting another user", async () => {
    const user = userEvent.setup();
    renderModal();

    await user.type(screen.getByPlaceholderText("user@example.com"), "rusty@example.com");
    fireEvent.click(screen.getByRole("button", { name: "Send invite" }));
    fireEvent.click(await screen.findByRole("button", { name: "Invite another" }));

    expect(screen.getByPlaceholderText("user@example.com")).toHaveValue("");
    expect(screen.getByPlaceholderText("Rusty Phillips")).toHaveValue("");
  });

  it("closes without saving when Cancel is clicked", () => {
    const { onClose } = renderModal();

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onClose).toHaveBeenCalled();
    expect(mockExecuteGraphQL).not.toHaveBeenCalled();
  });
});
