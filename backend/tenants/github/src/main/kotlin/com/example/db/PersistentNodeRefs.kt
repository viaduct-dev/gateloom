package com.example.db

import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Group
import viaduct.api.grts.ImportRequest
import viaduct.api.grts.Query
import viaduct.api.grts.SyncJob

// Duplicated from tenants:db's PersistentNodeRefs.kt when tenants:github was stood up (only the
// refs github actually needs) — these touch GRT types, unreachable from a plain shared library,
// and modules can't depend on each other directly.

fun ResolverExecutionContext<Query>.externalIdentityRef(id: String): ExternalIdentity =
    nodeRef(globalIDFor(ExternalIdentity.Reflection, id))

fun ResolverExecutionContext<Query>.groupRef(id: String): Group =
    nodeRef(globalIDFor(Group.Reflection, id))

fun ResolverExecutionContext<Query>.importRequestRef(id: String): ImportRequest =
    nodeRef(globalIDFor(ImportRequest.Reflection, id))

fun ResolverExecutionContext<Query>.syncJobRef(id: String): SyncJob =
    nodeRef(globalIDFor(SyncJob.Reflection, id))
