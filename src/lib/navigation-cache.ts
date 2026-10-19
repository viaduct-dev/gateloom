import type { QueryClient, QueryKey } from "@tanstack/react-query";
import { BACKEND_URL } from "@/lib/backend-url";
import {
  executeGraphQL, type Connection, GROUP_PAGE_SIZE, PERSON_PAGE_SIZE,
  GET_DASHBOARD_GROUPS, GET_GROUPS_WITH_SUMMARY, GET_PERSONS, GET_EXTERNAL_IDENTITIES,
  GET_EXTERNAL_GROUPS_PERMISSIONS, GET_EXTERNAL_GROUPS_PAGE,
  GET_EXTERNAL_GITHUB_GROUPS, GET_EXTERNAL_DISCORD_GROUPS, GET_EXTERNAL_GOOGLE_WORKSPACES,
  GET_GOOGLE_GROUPS, PENDING_ONBOARDING_REQUESTS,
} from "@/lib/graphql";

/** Warm only first pages, using the same keys, arguments and caller as the page itself. */
export async function prefetchNavigation(client: QueryClient, isAdmin: boolean) {
  async function connection(
    queryKey: QueryKey, query: string, field: string,
    variables: Record<string, unknown> = {}, endpoint?: string,
  ) {
    await client.prefetchInfiniteQuery({
      queryKey,
      queryFn: ({ pageParam }) => executeGraphQL<Record<string, Connection<{ id: string }>>>(query, {
        first: GROUP_PAGE_SIZE, after: pageParam, ...variables,
      }, endpoint),
      initialPageParam: null as string | null,
      getNextPageParam: (page) => page[field].pageInfo.hasNextPage
        ? page[field].pageInfo.endCursor ?? undefined : undefined,
      retry: false,
    });
  }
  function query(queryKey: QueryKey, document: string, endpoint?: string) {
    return client.prefetchQuery({
      queryKey, queryFn: () => executeGraphQL(document, undefined, endpoint), retry: false,
    });
  }

  await Promise.all([
    connection(["dashboard"], GET_DASHBOARD_GROUPS, "groups", { nestedFirst: GROUP_PAGE_SIZE }),
    query(["externalGroupsPage", "permissions"], GET_EXTERNAL_GROUPS_PERMISSIONS),
  ]);
  // Clearing a client during logout must also stop later stages of this warmup.
  const permissions = client.getQueryData<{ canViewMembers: boolean }>(["externalGroupsPage", "permissions"]);
  if (!permissions) return;
  const canViewMembers = permissions.canViewMembers;
  await Promise.all([
    ...(canViewMembers ? [
      connection(["groups"], GET_GROUPS_WITH_SUMMARY, "groups", { nestedFirst: GROUP_PAGE_SIZE }),
      connection(["persons"], GET_PERSONS, "persons", { first: PERSON_PAGE_SIZE }),
      connection(["externalIdentities"], GET_EXTERNAL_IDENTITIES, "externalIdentities", { first: PERSON_PAGE_SIZE }),
    ] : []),
    ...(isAdmin ? [query(["pendingOnboardingRequests"], PENDING_ONBOARDING_REQUESTS)] : []),
    connection(["externalGroupsPage", "groups", canViewMembers], GET_EXTERNAL_GROUPS_PAGE, "groups", {
      nestedFirst: GROUP_PAGE_SIZE, includeMembers: canViewMembers,
    }),
    query(["externalGroupsPage", "github"], GET_EXTERNAL_GITHUB_GROUPS, `${BACKEND_URL}/graphql/github`),
    query(["externalGroupsPage", "discord"], GET_EXTERNAL_DISCORD_GROUPS, `${BACKEND_URL}/graphql/discord`),
    query(["externalGroupsPage", "google"], GET_EXTERNAL_GOOGLE_WORKSPACES, `${BACKEND_URL}/graphql/google`),
    connection(["googleGroups"], GET_GOOGLE_GROUPS, "availableGateloomGroups", {}, `${BACKEND_URL}/graphql/google`),
  ]);
}
