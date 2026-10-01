import {
  AVAILABLE_DISCORD_ROLE_FRAGMENT,
  AVAILABLE_GITHUB_ORGS_FRAGMENT,
  DISCORD_GUILDS_FRAGMENT,
  executeGraphQL,
  GET_AVAILABLE_GITHUB_ORGS,
  GET_DISCORD_GUILDS,
  GET_DISCORD_ROLES_FOR_SERVER,
  GraphQLResponseError,
} from "@/lib/graphql";

export interface AvailableGitHubOrg {
  org: string;
  teams: { id: string; slug: string; name: string; description?: string; membersCount: number }[];
}

export interface AvailableDiscordGuild {
  id: string;
  name: string;
  guildId: string;
  createdAt: string;
}

export interface AvailableDiscordRole {
  id: string;
  roleId: string;
  name: string;
  serverId: string;
}

interface DiscoveryResponse {
  availableGitHubOrgs: AvailableGitHubOrg[];
  discordGuilds: AvailableDiscordGuild[];
  [alias: `server${number}`]: AvailableDiscordRole[];
}

export interface ExternalGroupDiscovery {
  availableGitHubOrgs: AvailableGitHubOrg[];
  discordGuilds: AvailableDiscordGuild[];
  rolesByServer: Record<string, AvailableDiscordRole[]>;
  failures: string[];
}

/** Server IDs come from the registered-groups query; values stay in variables. */
export function externalGroupDiscoveryOperation(serverIds: string[]) {
  const parameters = serverIds.map((_, i) => `$server${i}: ID!`);
  const roles = serverIds.map((_, i) => `
    server${i}: discordRolesForServer(serverId: $server${i}) {
      ...AvailableDiscordRoleFields
    }
  `);

  return {
    query: `
      query GetExternalGroupDiscovery${parameters.length ? `(${parameters.join(", ")})` : ""} {
        ...AvailableGitHubOrgsFields
        ...DiscordGuildsFields
        ${roles.join("\n")}
      }
      ${AVAILABLE_GITHUB_ORGS_FRAGMENT}
      ${DISCORD_GUILDS_FRAGMENT}
      ${serverIds.length ? AVAILABLE_DISCORD_ROLE_FRAGMENT : ""}
    `,
    variables: Object.fromEntries(serverIds.map((id, i) => [`server${i}`, id])),
  };
}

export async function fetchExternalGroupDiscovery(servers: { id: string; name: string }[]): Promise<ExternalGroupDiscovery> {
  const serverIds = servers.map((server) => server.id);
  const { query, variables } = externalGroupDiscoveryOperation(serverIds);
  try {
    const data = await executeGraphQL<DiscoveryResponse>(query, variables);
    return {
      availableGitHubOrgs: data.availableGitHubOrgs,
      discordGuilds: data.discordGuilds,
      rolesByServer: Object.fromEntries(serverIds.map((id, i) => [id, data[`server${i}`] ?? []])),
      failures: [],
    };
  } catch (error) {
    // These root fields are non-null: one resolver failure can null all data.
    // Fall back to independent operations so healthy providers remain usable.
    // Transport failures use the query's normal retry policy instead.
    if (!(error instanceof GraphQLResponseError)) throw error;
  }

  const failures: string[] = [];
  async function independently<T>(label: string, operation: string, variables?: Record<string, unknown>) {
    try {
      return await executeGraphQL<T>(operation, variables);
    } catch {
      failures.push(label);
      return undefined;
    }
  }

  const [github, discord, roles] = await Promise.all([
    independently<{ availableGitHubOrgs: AvailableGitHubOrg[] }>("GitHub organizations", GET_AVAILABLE_GITHUB_ORGS),
    independently<{ discordGuilds: AvailableDiscordGuild[] }>("Discord servers", GET_DISCORD_GUILDS),
    Promise.all(servers.map(async (server) => {
      const data = await independently<{ discordRolesForServer: AvailableDiscordRole[] }>(
        `Discord roles for ${server.name}`, GET_DISCORD_ROLES_FOR_SERVER, { serverId: server.id },
      );
      return [server.id, data?.discordRolesForServer ?? []] as const;
    })),
  ]);

  return {
    availableGitHubOrgs: github?.availableGitHubOrgs ?? [],
    discordGuilds: discord?.discordGuilds ?? [],
    rolesByServer: Object.fromEntries(roles),
    failures,
  };
}
