import { getSupabase } from "@/integrations/supabase/client";
import { GRAPHQL_ENDPOINT } from "@/lib/backend-url";
import { mutationCompleted } from "@/lib/query-cache";

interface GraphQLResponse<T> {
  data?: T;
  errors?: Array<{ message: string }>;
}

export interface NodeCollection<T> {
  nodes: T[];
}

export interface PageInfo {
  hasNextPage: boolean;
  endCursor: string | null;
  hasPreviousPage?: boolean;
  startCursor?: string | null;
}

export interface ConnectionEdge<T> {
  cursor: string;
  node: T;
}

/** A Relay-style connection returned by the Viaduct group queries. */
export interface Connection<T> {
  edges: ConnectionEdge<T>[];
  pageInfo: PageInfo;
  /** Kept optional while older clients migrate from the compatibility field. */
  nodes?: T[];
}

export const GROUP_PAGE_SIZE = 50;
export const PERSON_PAGE_SIZE = 50;

export function connectionNodes<T>(connection?: Connection<T>): T[] {
  if (!connection) return [];
  if (connection.edges) return connection.edges.map((edge) => edge.node);
  return connection.nodes ?? [];
}

const isDebugLoggingEnabled = import.meta.env.DEV;

function debugLog(...args: unknown[]) {
  if (isDebugLoggingEnabled) {
    console.debug(...args);
  }
}

function debugError(...args: unknown[]) {
  if (isDebugLoggingEnabled) {
    console.error(...args);
  }
}

export class PermissionError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "PermissionError";
  }
}

const PERMISSION_PATTERNS = /admin required|does not have access|permission|forbidden|unauthorized|field.*undefined.*query|FieldUndefined/i;

// Module-level impersonation override — set by ImpersonationContext
let _impersonationToken: { accessToken: string; userId: string } | null = null;
export function setImpersonationToken(token: { accessToken: string; userId: string } | null) {
  _impersonationToken = token;
}

/**
 * Execute a GraphQL query or mutation against the Viaduct backend.
 * Automatically includes authentication headers from Supabase session,
 * or from the active impersonation token if one is set.
 *
 * @param query - GraphQL query or mutation string
 * @param variables - Variables for the GraphQL operation
 * @returns Parsed response data
 * @throws Error if not authenticated or request fails
 */
export async function executeGraphQL<T>(query: string, variables?: Record<string, unknown>, endpoint = GRAPHQL_ENDPOINT): Promise<T> {
  const notifyMutation = mutationCompleted(query);
  let authToken: string;
  let userId: string;

  if (_impersonationToken) {
    authToken = _impersonationToken.accessToken;
    userId = _impersonationToken.userId;
  } else {
    // Wait for session to be available, with retries for initialization timing
    let session = null;
    let attempts = 0;
    const maxAttempts = 10;
    const supabase = getSupabase();

    while (!session && attempts < maxAttempts) {
      const { data, error } = await supabase.auth.getSession();

      if (attempts === 0) {
        debugLog("[GraphQL] Attempting to get session, attempt", attempts + 1);
        debugLog("[GraphQL] Session data:", data.session ? "EXISTS" : "NULL");
        if (error) debugLog("[GraphQL] Session error:", error);
      }

      if (data.session) {
        session = data.session;
        break;
      }

      if (attempts < maxAttempts - 1) {
        await new Promise(resolve => setTimeout(resolve, 100));
      }
      attempts++;
    }

    if (!session) {
      debugError("[GraphQL] No session after", maxAttempts, "attempts");
      throw new Error("Not authenticated");
    }

    authToken = session.access_token;
    userId = session.user.id;
  }


  let response;
  try {
    response = await fetch(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${authToken}`,
        "X-User-Id": userId,
        ...(endpoint.includes("ngrok") ? { "ngrok-skip-browser-warning": "true" } : {}),
      },
      body: JSON.stringify({
        query,
        variables,
      }),
    });
    debugLog("[GraphQL] Response received:", response.status, response.statusText);
  } catch (fetchError) {
    debugError("[GraphQL] Fetch failed:", fetchError);
    throw new Error(`Fetch error: ${fetchError}`);
  }

  debugLog("[GraphQL] Response status:", response.status, response.statusText);

  if (!response.ok) {
    debugError("[GraphQL] HTTP error:", response.status, await response.text());
    throw new Error(`HTTP error: ${response.status}`);
  }

  const result: GraphQLResponse<T> = await response.json();
  debugLog("[GraphQL] Response data:", result.data ? "HAS DATA" : "NO DATA");
  debugLog("[GraphQL] Response errors:", result.errors || "NONE");

  if (result.errors) {
    debugError("[GraphQL] GraphQL errors:", result.errors);
    const message = result.errors[0]?.message || "GraphQL error";
    throw PERMISSION_PATTERNS.test(message) ? new PermissionError(message) : new Error(message);
  }

  // Check for mutation payload userErrors (mutation payload pattern)
  if (result.data) {
    for (const key of Object.keys(result.data as Record<string, unknown>)) {
      const payload = (result.data as Record<string, unknown>)[key];
      if (payload && typeof payload === "object" && Array.isArray((payload as Record<string, unknown>).userErrors)) {
        const errs = (payload as Record<string, unknown>).userErrors as Array<{ message?: string; code?: string }>;
        if (errs.length > 0) {
          const message = errs[0].message ?? "Mutation failed";
          throw errs[0].code === "PERMISSION_DENIED" ? new PermissionError(message) : new Error(message);
        }
      }
    }
  }

  debugLog("[GraphQL] Request succeeded");
  if (result.data) notifyMutation();
  return result.data as T;
}

// ============================================================================
// CORE FRAMEWORK QUERIES & MUTATIONS
// These are part of the framework and should remain active
// ============================================================================

// ----------------------------------------------------------------------------
// User Management (Admin Only)
// ----------------------------------------------------------------------------

export const SET_USER_ADMIN = `
  mutation SetUserAdmin($userId: String!, $isAdmin: Boolean!) {
    setUserAdmin(input: {
      userId: $userId
      isAdmin: $isAdmin
    }) {
      userErrors { message code field }
    }
  }
`;

export const GET_USERS = `
  query GetUsers {
    users {
      id
      email
      isAdmin
      createdAt
    }
  }
`;

export const DELETE_USER = `
  mutation DeleteUser($userId: String!) {
    deleteUser(input: {
      userId: $userId
    }) {
      userErrors { message code field }
    }
  }
`;

export const INVITE_USER = `
  mutation InviteUser($email: String!, $displayName: String) {
    inviteUser(email: $email, displayName: $displayName) {
      userErrors { message code field }
      person { id email displayName }
    }
  }
`;

export const IMPERSONATE_USER = `
  mutation ImpersonateUser($personId: ID!) {
    impersonateUser(personId: $personId) {
      userErrors { message code field }
      impersonationToken { accessToken userId email }
    }
  }
`;

export const SEARCH_USERS = `
  query SearchUsers($query: String!) {
    searchUsers(query: $query) {
      id
      email
      isAdmin
      createdAt
    }
  }
`;

// ----------------------------------------------------------------------------
// Group Management (Core Framework)
// ----------------------------------------------------------------------------

export const GET_GROUPS = `
  query GetGroups($first: Int, $after: String, $last: Int, $before: String) {
    groups(first: $first, after: $after, last: $last, before: $before) {
      edges {
        cursor
        node {
          id name description createdBy createdAt
          members { nodes { id person { id } joinedAt } }
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const GET_GROUP = `
  query GetGroup($id: ID!) {
    group(id: $id) {
      id name description createdBy createdAt
      members { nodes { id person { id } joinedAt } }
    }
  }
`;

export const GET_GROUP_MEMBERS_PAGE = `
  query GetGroupMembersPage($id: ID!, $first: Int, $after: String) {
    group(id: $id) {
      id
      members(first: $first, after: $after) {
        edges {
          cursor
          node {
            id
            person { id displayName email }
            joinedAt
          }
        }
        pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
      }
    }
  }
`;

export const GET_GROUP_EXTERNAL_ACCESSES_PAGE = `
  query GetGroupExternalAccessesPage($id: ID!, $first: Int, $after: String) {
    group(id: $id) {
      id
      externalAccesses(first: $first, after: $after) {
        edges {
          cursor
          node {
            id
            externalGroup { id groupType name externalId }
            permission
            syncStatus
          }
        }
        pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
      }
    }
  }
`;

export const CREATE_GROUP = `
  mutation CreateGroup($name: String!, $description: String) {
    createGroup(input: {
      name: $name
      description: $description
    }) {
      userErrors { message code field }
      group { id name description createdBy createdAt }
    }
  }
`;

export const ADD_GROUP_MEMBER = `
  mutation AddGroupMember($groupId: ID!, $personId: ID!) {
    addGroupMember(input: {
      groupId: $groupId
      personId: $personId
    }) {
      userErrors { message code field }
      groupMember { id person { id } joinedAt }
    }
  }
`;

export const REMOVE_GROUP_MEMBER = `
  mutation RemoveGroupMember($groupId: ID!, $personId: ID!) {
    removeGroupMember(input: {
      groupId: $groupId
      personId: $personId
    }) {
      userErrors { message code field }
    }
  }
`;

// ----------------------------------------------------------------------------
// Supabase Configuration (Public - no auth required)
// ----------------------------------------------------------------------------

export const GET_SUPABASE_CONFIG = `
  query GetSupabaseConfig {
    supabaseConfig {
      url
      anonKey
    }
  }
`;

/**
 * Fetch Supabase configuration from the backend.
 * This is a public endpoint that doesn't require authentication.
 */
export async function fetchSupabaseConfig(): Promise<{ url: string; anonKey: string }> {
  const response = await fetch(GRAPHQL_ENDPOINT, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      query: GET_SUPABASE_CONFIG,
    }),
  });

  if (!response.ok) {
    throw new Error(`Failed to fetch Supabase config: ${response.status}`);
  }

  const result = await response.json();

  if (result.errors) {
    throw new Error(result.errors[0]?.message || "Failed to fetch Supabase config");
  }

  return result.data.supabaseConfig;
}

// ============================================================================
// VIAACCESS OPERATIONS
// ============================================================================

// ----------------------------------------------------------------------------
// Groups
// ----------------------------------------------------------------------------

export const GET_APP_SHELL = `
  query GetAppShell {
    myPerson { id displayName email }
    myOnboardingRequest { id status submittedAt }
  }
`;

export const GET_GROUPS_WITH_SUMMARY = `
  query GetGroupsWithSummary($first: Int, $after: String, $last: Int, $before: String, $nestedFirst: Int) {
    groups(first: $first, after: $after, last: $last, before: $before) {
      edges {
        cursor
        node {
          id name description status createdAt
          members(first: $nestedFirst) {
            edges {
              cursor
              node {
                id
                person {
                  id
                  displayName
                  email
                }
                joinedAt
              }
            }
            pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
          }
          externalAccesses(first: $nestedFirst) {
            edges {
              cursor
              node {
                id
                externalGroup {
                  id
                  groupType
                  name
                  externalId
                }
                permission
                syncStatus
              }
            }
            pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
          }
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

// Dashboard cards need membership counts, not restricted person records.
export const GET_DASHBOARD_GROUPS = `
  query GetDashboardGroups($first: Int, $after: String, $nestedFirst: Int) {
    groups(first: $first, after: $after) {
      edges {
        cursor
        node {
          id name status
          members(first: $nestedFirst) {
            edges { cursor node { id } }
            pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
          }
          externalAccesses(first: $nestedFirst) {
            edges { cursor node { id externalGroup { groupType name } syncStatus } }
            pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
          }
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const GET_DASHBOARD_SUMMARY = `
  query GetDashboardSummary {
    dashboardSummary {
      groupCount
      memberCount
      connectedProviderCount
      connectedProviders
      externalGroupCount
      mappedRelationshipCount
      syncHealth
      failedSyncCount
    }
  }
`;

export const GET_PERSONS = `
  query GetPersons($first: Int, $after: String, $last: Int, $before: String) {
    persons(first: $first, after: $after, last: $last, before: $before) {
      edges {
        cursor
        node {
          id
          displayName
          email
          authUserId
          createdAt
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const PENDING_ONBOARDING_REQUESTS = `
  query PendingOnboardingRequests {
    pendingOnboardingRequests {
      id
      person { id }
      githubUsername
      discordUsername
      googleEmail
      submittedAt
    }
  }
`;

export const GET_EXTERNAL_IDENTITIES = `
  query GetExternalIdentities($first: Int, $after: String, $last: Int, $before: String) {
    externalIdentities(first: $first, after: $after, last: $last, before: $before) {
      edges {
        cursor
        node {
          id
          person { id }
          provider
          externalUserId
          externalUsername
          verifiedAt
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const GET_PERSON_EXTERNAL_IDENTITIES = `
  query GetPersonExternalIdentities($personId: ID!) {
    personExternalIdentities(personId: $personId) {
      id
      person { id }
      provider
      externalUserId
      externalUsername
      verifiedAt
    }
  }
`;

export const CREATE_PERSON = `
  mutation CreatePerson($input: CreatePersonInput!) {
    createPerson(input: $input) {
      userErrors { message code field }
      person { id displayName email authUserId createdAt }
    }
  }
`;

export const UPDATE_PERSON = `
  mutation UpdatePerson($input: UpdatePersonInput!) {
    updatePerson(input: $input) {
      userErrors { message code field }
      person { id displayName email authUserId createdAt }
    }
  }
`;

export const DELETE_PERSON = `
  mutation DeletePerson($personId: ID!) {
    deletePerson(personId: $personId) {
      userErrors { message code field }
    }
  }
`;

export const REMOVE_EXTERNAL_IDENTITY = `
  mutation RemoveExternalIdentity($identityId: ID!) {
    removeExternalIdentity(identityId: $identityId) {
      userErrors { message code field }
    }
  }
`;

export const CREATE_GROUP_VIAACCESS = `
  mutation CreateGroupViaAccess($name: String!, $description: String) {
    createGroup(input: { name: $name, description: $description }) {
      userErrors { message code field }
      group { id name description status createdAt }
    }
  }
`;

export const ADD_GROUP_MEMBER_VIAACCESS = `
  mutation AddGroupMemberViaAccess($groupId: ID!, $personId: ID!) {
    addGroupMember(input: { groupId: $groupId, personId: $personId }) {
      userErrors { message code field }
      groupMember { id person { id displayName email } joinedAt }
    }
  }
`;

export const REMOVE_GROUP_MEMBER_VIAACCESS = `
  mutation RemoveGroupMemberViaAccess($groupId: ID!, $personId: ID!) {
    removeGroupMember(input: { groupId: $groupId, personId: $personId }) {
      userErrors { message code field }
    }
  }
`;

export const MY_GROUPS = `
  query MyGroups($first: Int, $after: String, $last: Int, $before: String) {
    myGroups(first: $first, after: $after, last: $last, before: $before) {
      edges { cursor node { id name description } }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const DELETE_GROUP = `
  mutation DeleteGroup($groupId: ID!) {
    deleteGroup(groupId: $groupId) {
      userErrors { message code field }
    }
  }
`;

export const ARCHIVE_GROUP = `
  mutation ArchiveGroup($groupId: ID!) {
    archiveGroup(input: { groupId: $groupId }) {
      userErrors { message code field }
      group { id status }
    }
  }
`;

// ----------------------------------------------------------------------------
// GitHub Org Import
// ----------------------------------------------------------------------------

export const GET_PENDING_IMPORT_REQUESTS = `
  query GetPendingImportRequests($tenantName: String!) {
    pendingImportRequests(tenantName: $tenantName) {
      id
      tenantName
      teamSlug
      teamName
      org
      groupName
      status
      requestedBy
      reviewedBy
      requestedAt
      reviewedAt
      reviewerNote
      resultGroup { id }
      resultImported
      resultAlreadyMember
    }
  }
`;

export const SUBMIT_IMPORT_REQUEST = `
  mutation SubmitImportRequest($input: SubmitImportRequestInput!) {
    submitImportRequest(input: $input) {
      userErrors { message code field }
      importRequest { id status requestedAt }
    }
  }
`;

export const APPROVE_IMPORT_REQUEST = `
  mutation ApproveImportRequest($id: ID!, $note: String) {
    approveImportRequest(id: $id, note: $note) {
      userErrors { message code field }
      importRequest { id status reviewedAt resultImported resultAlreadyMember }
    }
  }
`;

export const REJECT_IMPORT_REQUEST = `
  mutation RejectImportRequest($id: ID!, $note: String) {
    rejectImportRequest(id: $id, note: $note) {
      userErrors { message code field }
      importRequest { id status reviewedAt }
    }
  }
`;

export const HAS_TENANT_PERMISSION = `
  query HasTenantPermission($tenantName: String!, $permission: TenantPermission!) {
    hasTenantPermission(tenantName: $tenantName, permission: $permission)
  }
`;

export const GET_ORG_TEAMS = `
  query GetOrgTeams {
    orgTeams {
      id
      slug
      name
      description
    }
  }
`;

export const GET_GITHUB_TEAM_ASSETS = `
  query GetGitHubTeams {
    githubTeams {
      id
      name
      org
      slug
      createdAt
    }
  }
`;

export const REGISTER_GITHUB_TEAM = `
  mutation RegisterGitHubTeam($input: RegisterGitHubTeamInput!) {
    registerGitHubTeam(input: $input) {
      userErrors { message code field }
      gitHubTeam { id name org slug createdAt }
    }
  }
`;

export const IMPORT_PROVIDER_IDENTITIES = `
  mutation ImportProviderIdentities {
    importProviderIdentities {
      userErrors { message code field }
      importSummary { imported alreadyMapped unmatched unmatchedUsernames }
    }
  }
`;

export const IMPORT_GITHUB_TEAM = `
  mutation ImportGitHubTeam($input: ImportGitHubTeamInput!) {
    importGitHubTeam(input: $input) {
      userErrors { message code field }
      teamImportSummary { groupId imported alreadyMember }
    }
  }
`;

// ----------------------------------------------------------------------------
// GitHub Teams & Asana Projects (direct asset queries)
// ----------------------------------------------------------------------------

export const GET_GITHUB_TEAMS = `
  query GetGitHubTeams {
    githubTeams {
      id
      name
      org
      slug
      createdAt
    }
  }
`;

export const GET_ASANA_PROJECTS = `
  query GetAsanaProjects {
    asanaProjects {
      id
      name
      gid
      createdAt
    }
  }
`;

export const GET_EXTERNAL_GROUPS_PERMISSIONS = `
  query GetExternalGroupsPermissions {
    canViewMembers: hasTenantPermission(tenantName: "default", permission: EDITOR)
  }
`;

export const GET_EXTERNAL_GROUPS_PAGE = `
  query GetExternalGroupsPage($first: Int, $after: String, $includeMembers: Boolean!, $nestedFirst: Int) {
    groups(first: $first, after: $after) {
      edges {
        cursor
        node {
          id name
          members(first: $nestedFirst) @include(if: $includeMembers) {
            edges { cursor node { id person { id displayName email } joinedAt } }
            pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
          }
        }
      }
      pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    }
  }
`;

export const GET_EXTERNAL_GITHUB_GROUPS = `
  query GetExternalGitHubGroups {
    canManage: hasTenantPermission(tenantName: "github", permission: EDITOR)
    githubTeams {
      id name org slug createdAt
      memberships { id groupId externalGroupId permission syncStatus }
    }
    githubOrgs {
      id name org createdAt
      memberships { id groupId externalGroupId permission syncStatus }
    }
  }
`;

export const GET_EXTERNAL_DISCORD_GROUPS = `
  query GetExternalDiscordGroups {
    canManage: hasTenantPermission(tenantName: "discord", permission: EDITOR)
    discordServers {
      id name guildId createdAt
      memberships { id groupId externalGroupId syncStatus }
    }
    discordServerRoles {
      id name roleId serverId createdAt
      memberships { id groupId externalGroupId syncStatus }
    }
  }
`;

export const GET_EXTERNAL_GOOGLE_WORKSPACES = `
  query GetExternalGoogleWorkspaces {
    canManage: hasTenantPermission(tenantName: "google", permission: EDITOR)
    googleWorkspaces {
      id name domain createdAt
      memberships { id groupId externalGroupId syncStatus }
    }
  }
`;

export const GET_GITHUB_TEAMS_WITH_MEMBERSHIPS = `
  query GetGitHubTeamsWithMemberships {
    githubTeams {
      id
      name
      org
      slug
      createdAt
      memberships {
        id
        groupId
        externalGroupId
        permission
        syncStatus
      }
    }
  }
`;

export const CREATE_GITHUB_TEAM_MEMBERSHIP = `
  mutation CreateGitHubTeamMembership($input: CreateGitHubTeamMembershipInput!) {
    createGitHubTeamMembership(input: $input) {
      userErrors { message code field }
      gitHubTeamMembership { id groupId externalGroupId permission syncStatus }
    }
  }
`;

export const DELETE_GITHUB_TEAM_MEMBERSHIP = `
  mutation DeleteGitHubTeamMembership($input: DeleteGitHubTeamMembershipInput!) {
    deleteGitHubTeamMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

export const GET_AVAILABLE_GITHUB_ORGS = `
  query GetAvailableGitHubOrgs {
    availableGitHubOrgs {
      org
      teams {
        id
        slug
        name
        description
        membersCount
      }
    }
  }
`;

export const REGISTER_GITHUB_ORG = `
  mutation RegisterGitHubOrg($input: RegisterGitHubOrgInput!) {
    registerGitHubOrg(input: $input) {
      userErrors { message code field }
      gitHubOrg { id name org }
    }
  }
`;

export const GET_GITHUB_ORGS_WITH_MEMBERSHIPS = `
  query GetGitHubOrgsWithMemberships {
    githubOrgs {
      id
      name
      org
      createdAt
      memberships {
        id
        groupId
        externalGroupId
        permission
        syncStatus
      }
    }
  }
`;

export const CREATE_GITHUB_ORG_MEMBERSHIP = `
  mutation CreateGitHubOrgMembership($input: CreateGitHubOrgMembershipInput!) {
    createGitHubOrgMembership(input: $input) {
      userErrors { message code field }
      gitHubOrgMembership { id groupId externalGroupId permission syncStatus }
    }
  }
`;

export const DELETE_GITHUB_ORG_MEMBERSHIP = `
  mutation DeleteGitHubOrgMembership($input: DeleteGitHubOrgMembershipInput!) {
    deleteGitHubOrgMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

export const CREATE_ASANA_PROJECT_MEMBERSHIP = `
  mutation CreateAsanaProjectMembership($input: CreateAsanaProjectMembershipInput!) {
    createAsanaProjectMembership(input: $input) {
      userErrors { message code field }
      asanaProjectMembership { id groupId externalGroupId permission syncStatus }
    }
  }
`;

export const DELETE_ASANA_PROJECT_MEMBERSHIP = `
  mutation DeleteAsanaProjectMembership($input: DeleteAsanaProjectMembershipInput!) {
    deleteAsanaProjectMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

export const UPDATE_GROUP = `
  mutation UpdateGroup($input: UpdateGroupInput!) {
    updateGroup(input: $input) {
      userErrors { message code field }
      group { id name description status createdAt updatedAt }
    }
  }
`;

export const CLEAR_GROUP = `
  mutation ClearGroup($groupId: ID!) {
    clearGroup(groupId: $groupId) {
      userErrors { message code field }
    }
  }
`;

export const SYNC_EXTERNAL_GROUP = `
  mutation SyncExternalGroup($externalGroupId: ID!) {
    syncAsset(externalGroupId: $externalGroupId) {
      userErrors { message code field }
      syncJob { id status }
    }
  }
`;

// ----------------------------------------------------------------------------
// Sync Jobs
// ----------------------------------------------------------------------------

export const GET_SYNC_JOB = `
  query GetSyncJob($id: ID!) {
    syncJob(id: $id) {
      id
      externalGroup { id }
      groupType
      action
      status
      lastError
      attemptCount
      createdAt
      completedAt
    }
  }
`;

export const GET_ASSETS_BY_TENANT = `
  query GetExternalGroupsByTenant($tenantName: String!) {
    externalGroupsByTenant(tenantName: $tenantName) {
      id
      tenantName
      groupType
      name
      externalId
      requestable
    }
  }
`;

export const GET_REQUESTABLE_ASSETS = `
  query GetRequestableAssets($tenantName: String, $query: String) {
    requestableAssets(tenantName: $tenantName, query: $query) {
      id
      tenantName
      groupType
      name
      externalId
      availablePermissions
    }
  }
`;

export const GET_PENDING_ACCESS_REQUESTS = `
  query GetPendingAccessRequests($tenantName: String!) {
    pendingAccessRequests(tenantName: $tenantName) {
      id
      tenantName
      externalGroup { id }
      group { id }
      requestedPermission
      status
      requestedBy
      reviewedBy
      requestedAt
      reviewedAt
      reviewerNote
    }
  }
`;

export const REQUEST_GROUP_ACCESS = `
  mutation RequestGroupAccess($input: RequestGroupAccessInput!) {
    requestGroupAccess(input: $input) {
      userErrors { message code field }
      accessRequest { id status requestedAt }
    }
  }
`;

export const APPROVE_ACCESS_REQUEST = `
  mutation ApproveAccessRequest($id: ID!, $note: String) {
    approveAccessRequest(id: $id, note: $note) {
      userErrors { message code field }
      accessRequest { id status reviewedAt reviewerNote }
    }
  }
`;

export const REJECT_ACCESS_REQUEST = `
  mutation RejectAccessRequest($id: ID!, $note: String) {
    rejectAccessRequest(id: $id, note: $note) {
      userErrors { message code field }
      accessRequest { id status reviewedAt reviewerNote }
    }
  }
`;

export const SET_ASSET_REQUESTABLE = `
  mutation SetAssetRequestable($assetId: ID!, $requestable: Boolean!) {
    setAssetRequestable(assetId: $assetId, requestable: $requestable) {
      userErrors { message code field }
    }
  }
`;

// ----------------------------------------------------------------------------
// Discord
// ----------------------------------------------------------------------------

export const GET_DISCORD_SERVERS = `
  query GetDiscordServers {
    discordServers {
      id name guildId createdAt
      memberships { id groupId externalGroupId syncStatus }
    }
  }
`;

export const GET_DISCORD_GUILDS = `
  query GetDiscordGuilds {
    discordGuilds { id name guildId createdAt }
  }
`;

export const REGISTER_DISCORD_SERVER = `
  mutation RegisterDiscordServer($input: RegisterDiscordServerInput!) {
    registerDiscordServer(input: $input) {
      userErrors { message code field }
      discordServer { id name guildId createdAt }
    }
  }
`;

export const CREATE_DISCORD_SERVER_MEMBERSHIP = `
  mutation CreateDiscordServerMembership($input: CreateDiscordServerMembershipInput!) {
    createDiscordServerMembership(input: $input) {
      userErrors { message code field }
      discordServerMembership { id groupId externalGroupId syncStatus }
    }
  }
`;

export const DELETE_DISCORD_SERVER_MEMBERSHIP = `
  mutation DeleteDiscordServerMembership($input: DeleteDiscordServerMembershipInput!) {
    deleteDiscordServerMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

export const SYNC_DISCORD_SERVER = `
  mutation SyncDiscordServer($externalGroupId: ID!) {
    syncDiscordServer(externalGroupId: $externalGroupId) {
      userErrors { message code field }
      syncJob { id status }
    }
  }
`;

export const GET_DISCORD_ROLES_FOR_SERVER = `
  query DiscordRolesForServer($serverId: ID!) {
    discordRolesForServer(serverId: $serverId) { id roleId name serverId }
  }
`;

export const REGISTER_DISCORD_SERVER_ROLE = `
  mutation RegisterDiscordServerRole($input: RegisterDiscordServerRoleInput!) {
    registerDiscordServerRole(input: $input) {
      userErrors { message code field }
      discordServerRole { id name roleId serverId createdAt }
    }
  }
`;

export const UNREGISTER_DISCORD_SERVER_ROLE = `
  mutation UnregisterDiscordServerRole($id: ID!) {
    unregisterDiscordServerRole(id: $id) {
      userErrors { message code field }
    }
  }
`;

export const CREATE_DISCORD_SERVER_ROLE_MEMBERSHIP = `
  mutation CreateDiscordServerRoleMembership($input: CreateDiscordServerRoleMembershipInput!) {
    createDiscordServerRoleMembership(input: $input) {
      userErrors { message code field }
      discordServerRoleMembership { id groupId externalGroupId syncStatus }
    }
  }
`;

export const DELETE_DISCORD_SERVER_ROLE_MEMBERSHIP = `
  mutation DeleteDiscordServerRoleMembership($input: DeleteDiscordServerRoleMembershipInput!) {
    deleteDiscordServerRoleMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

// ----------------------------------------------------------------------------
// Google Workspace
// ----------------------------------------------------------------------------

export const GET_GOOGLE_WORKSPACES = `
  query GetGoogleWorkspaces {
    googleWorkspaces {
      id name domain createdAt
      memberships { id groupId externalGroupId syncStatus }
    }
  }
`;

export const REGISTER_GOOGLE_WORKSPACE = `
  mutation RegisterGoogleWorkspace($input: RegisterGoogleWorkspaceInput!) {
    registerGoogleWorkspace(input: $input) {
      userErrors { message code field }
      googleWorkspace { id name domain createdAt }
    }
  }
`;

export const CREATE_GOOGLE_WORKSPACE_MEMBERSHIP = `
  mutation CreateGoogleWorkspaceMembership($input: CreateGoogleWorkspaceMembershipInput!) {
    createGoogleWorkspaceMembership(input: $input) {
      userErrors { message code field }
      googleWorkspaceMembership { id groupId externalGroupId syncStatus }
    }
  }
`;

export const DELETE_GOOGLE_WORKSPACE_MEMBERSHIP = `
  mutation DeleteGoogleWorkspaceMembership($input: DeleteGoogleWorkspaceMembershipInput!) {
    deleteGoogleWorkspaceMembership(input: $input) {
      userErrors { message code field }
    }
  }
`;

export const SYNC_GOOGLE_WORKSPACE = `
  mutation SyncGoogleWorkspace($externalGroupId: ID!) {
    syncGoogleWorkspace(externalGroupId: $externalGroupId) {
      userErrors { message code field }
      syncJob { id status }
    }
  }
`;

export const GET_GOOGLE_GROUPS = `
  query GetGoogleGroups($first: Int, $after: String) {
    googleGroupSimulation
    canManageGoogle: hasTenantPermission(tenantName: "google", permission: EDITOR)
    availableGateloomGroups: groups(first: $first, after: $after) {
      edges { node { id name } }
      pageInfo { hasNextPage endCursor }
    }
    googleGroups {
      id name domain email providerGroupId createdAt
      memberships { id groupId externalGroupId syncStatus }
      latestSyncJob { id status action planSummary lastError }
    }
  }
`;

export const REGISTER_GOOGLE_GROUP = `
  mutation RegisterGoogleGroup($input: RegisterGoogleGroupInput!) {
    registerGoogleGroup(input: $input) {
      userErrors { message }
      googleGroup { id name email providerGroupId }
    }
  }
`;

export const CREATE_GOOGLE_GROUP_MEMBERSHIP = `
  mutation CreateGoogleGroupMembership($input: CreateGoogleGroupMembershipInput!) {
    createGoogleGroupMembership(input: $input) {
      userErrors { message }
      googleGroupMembership { id groupId externalGroupId syncStatus }
    }
  }
`;

export const DELETE_GOOGLE_GROUP_MEMBERSHIP = `
  mutation DeleteGoogleGroupMembership($input: DeleteGoogleGroupMembershipInput!) {
    deleteGoogleGroupMembership(input: $input) { userErrors { message } }
  }
`;

export const SYNC_GOOGLE_GROUP = `
  mutation SyncGoogleGroup($externalGroupId: ID!, $preview: Boolean!) {
    syncGoogleGroup(externalGroupId: $externalGroupId, preview: $preview) {
      userErrors { message }
      syncJob { id status }
    }
  }
`;

export const GET_GOOGLE_GROUP_SYNC_JOB = `
  query GetGoogleGroupSyncJob($id: ID!) {
    syncJob(id: $id) { id status action planSummary lastError }
  }
`;
