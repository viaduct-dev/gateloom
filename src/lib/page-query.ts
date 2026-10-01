import {
  Kind, OperationTypeNode, parse, print, visit,
  type DocumentNode, type FragmentDefinitionNode, type OperationDefinitionNode, type SelectionSetNode,
} from "graphql";
import { executeGraphQL, GraphQLResponseError } from "@/lib/graphql";

type Variables = Record<string, unknown>;
type Data = Record<string, unknown>;

interface PendingQuery {
  source: string;
  variables?: Variables;
  document: DocumentNode;
  operation: OperationDefinitionNode;
  fields: Set<string>;
  resolve: (data: Data) => void;
  reject: (error: unknown) => void;
}

function rootFields(selection: SelectionSetNode, fragments: Map<string, FragmentDefinitionNode>, visited = new Set<string>()): Set<string> {
  const fields = new Set<string>();
  for (const node of selection.selections) {
    if (node.kind === Kind.FIELD) fields.add(node.alias?.value ?? node.name.value);
    else {
      if (node.kind === Kind.FRAGMENT_SPREAD) {
        if (visited.has(node.name.value)) continue;
        visited.add(node.name.value);
      }
      const nested = node.kind === Kind.INLINE_FRAGMENT ? node.selectionSet : fragments.get(node.name.value)?.selectionSet;
      if (nested) for (const field of rootFields(nested, fragments, visited)) fields.add(field);
    }
  }
  return fields;
}

/**
 * Create once per page module. Reads started in the same turn share one fragment-based
 * operation; React Query still owns each read's cache, permissions, and pagination.
 */
export function createPageQueryExecutor(operationName: string) {
  let pending: PendingQuery[] = [];

  async function send(queries: PendingQuery[]) {
    if (queries.length === 1) {
      const query = queries[0];
      return executeGraphQL<Data>(query.source, query.variables).then(query.resolve, query.reject);
    }

    try {
      const definitions: FragmentDefinitionNode[] = [];
      const variableDefinitions: NonNullable<OperationDefinitionNode["variableDefinitions"]>[number][] = [];
      const selections: SelectionSetNode["selections"][number][] = [];
      const variables: Variables = {};
      queries.forEach((query, index) => {
        const prefix = `${query.operation.name?.value ?? "Read"}_${index}`;
        // Namespace variables and nested fragments so independent cursors, defaults,
        // and reusable fragment names cannot collide in the combined operation.
        const renamed = visit(query.document, {
          Variable: (node) => ({ ...node, name: { ...node.name, value: `${prefix}_${node.name.value}` } }),
          FragmentDefinition: (node) => ({ ...node, name: { ...node.name, value: `${prefix}_Fragment_${node.name.value}` } }),
          FragmentSpread: (node) => ({ ...node, name: { ...node.name, value: `${prefix}_Fragment_${node.name.value}` } }),
        });
        const operation = renamed.definitions.find((node): node is OperationDefinitionNode => node.kind === Kind.OPERATION_DEFINITION)!;
        const fragmentName = `${prefix}_Fields`;
        variableDefinitions.push(...(operation.variableDefinitions ?? []));
        definitions.push({
          kind: Kind.FRAGMENT_DEFINITION,
          name: { kind: Kind.NAME, value: fragmentName },
          typeCondition: { kind: Kind.NAMED_TYPE, name: { kind: Kind.NAME, value: "Query" } },
          selectionSet: operation.selectionSet,
        }, ...renamed.definitions.filter((node): node is FragmentDefinitionNode => node.kind === Kind.FRAGMENT_DEFINITION));
        selections.push({ kind: Kind.FRAGMENT_SPREAD, name: { kind: Kind.NAME, value: fragmentName } });
        for (const [name, value] of Object.entries(query.variables ?? {})) variables[`${prefix}_${name}`] = value;
      });

      const document: DocumentNode = {
        kind: Kind.DOCUMENT,
        definitions: [{
          kind: Kind.OPERATION_DEFINITION,
          operation: OperationTypeNode.QUERY,
          name: { kind: Kind.NAME, value: operationName },
          variableDefinitions,
          selectionSet: { kind: Kind.SELECTION_SET, selections },
        }, ...definitions],
      };
      const data = await executeGraphQL<Data>(print(document), variables);
      for (const query of queries) {
        query.resolve(Object.fromEntries([...query.fields].filter((field) => field in data).map((field) => [field, data[field]])));
      }
    } catch (error) {
      if (error instanceof GraphQLResponseError) {
        // Non-null root fields can discard the entire response. Preserve each
        // section's data/error state by retrying it independently in this case.
        await Promise.all(queries.map((query) => send([query])));
      } else {
        for (const query of queries) query.reject(error);
      }
    }
  }

  function flush() {
    const ready = pending;
    pending = [];
    const groups: PendingQuery[][] = [];
    for (const query of ready) {
      // Conflicting root response names must remain independent operations.
      const group = groups.find((group) => group.every((other) => [...query.fields].every((field) => !other.fields.has(field))));
      if (group) group.push(query);
      else groups.push([query]);
    }
    for (const group of groups) void send(group);
  }

  return async function executePageQuery<T>(source: string, variables?: Variables): Promise<T> {
    const document = parse(source);
    const operations = document.definitions.filter((node): node is OperationDefinitionNode => node.kind === Kind.OPERATION_DEFINITION);
    const operation = operations[0];
    if (operations.length !== 1 || operation.operation !== OperationTypeNode.QUERY || operation.directives?.length) {
      // Mutations and operation-level directives keep their original semantics.
      return executeGraphQL<T>(source, variables);
    }
    const fragments = new Map(document.definitions.filter((node): node is FragmentDefinitionNode => node.kind === Kind.FRAGMENT_DEFINITION)
      .map((node) => [node.name.value, node]));
    return new Promise<T>((resolve, reject) => {
      if (!pending.length) setTimeout(flush, 0);
      pending.push({ source, variables, document, operation, fields: rootFields(operation.selectionSet, fragments),
        resolve: (data) => resolve(data as T), reject });
    });
  };
}
