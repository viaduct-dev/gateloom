import { describe, expect, it } from "vitest";
import { normalizeGraphQLEndpoint } from "@/lib/backend-url";

describe("normalizeGraphQLEndpoint", () => {
  it("expands a Render service slug into its public hostname", () => {
    expect(
      normalizeGraphQLEndpoint(
        "gateloom-backend-2xgk",
        "gateloom.onrender.com",
      ),
    ).toBe("https://gateloom-backend-2xgk.onrender.com/graphql");
  });

  it("preserves a full backend URL", () => {
    expect(
      normalizeGraphQLEndpoint(
        "https://gateloom-backend-2xgk.onrender.com/",
        "gateloom.onrender.com",
      ),
    ).toBe("https://gateloom-backend-2xgk.onrender.com/graphql");
  });

  it("adds the GraphQL path to a public hostname", () => {
    expect(
      normalizeGraphQLEndpoint(
        "api.example.com",
        "app.example.com",
      ),
    ).toBe("https://api.example.com/graphql");
  });

  it("uses the local backend port when no endpoint is configured", () => {
    expect(normalizeGraphQLEndpoint(undefined, "localhost")).toBe(
      "http://localhost:10000/graphql",
    );
  });
});
