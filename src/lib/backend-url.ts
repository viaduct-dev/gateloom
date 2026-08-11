function currentHostname(): string {
  return typeof window === "undefined" ? "localhost" : window.location.hostname;
}

/**
 * Resolve backend endpoints supplied as full URLs, public hostnames, or Render
 * service slugs. Render's fromService.host value omits ".onrender.com".
 */
export function normalizeGraphQLEndpoint(
  endpoint: string | undefined,
  frontendHostname = currentHostname(),
): string {
  const configuredEndpoint = endpoint?.trim().replace(/\/+$/, "");

  if (!configuredEndpoint) {
    const formattedHostname =
      frontendHostname.includes(":") && !frontendHostname.startsWith("[")
        ? `[${frontendHostname}]`
        : frontendHostname;
    return `http://${formattedHostname}:10000/graphql`;
  }

  if (
    configuredEndpoint.startsWith("http://") ||
    configuredEndpoint.startsWith("https://")
  ) {
    return configuredEndpoint.endsWith("/graphql")
      ? configuredEndpoint
      : `${configuredEndpoint}/graphql`;
  }

  const host = configuredEndpoint.split(":")[0];
  if (!host.includes(".") && frontendHostname.endsWith(".onrender.com")) {
    return `https://${host}.onrender.com/graphql`;
  }

  return `https://${configuredEndpoint}/graphql`;
}

export const GRAPHQL_ENDPOINT = normalizeGraphQLEndpoint(
  import.meta.env.VITE_GRAPHQL_ENDPOINT,
);

export const BACKEND_URL = GRAPHQL_ENDPOINT.replace(/\/graphql$/, "");
