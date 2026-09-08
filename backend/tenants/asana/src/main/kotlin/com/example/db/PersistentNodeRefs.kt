package com.example.db

import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Query
import viaduct.api.grts.SyncJob

// Duplicated from tenants:db's PersistentNodeRefs.kt when tenants:asana was stood up (only the
// refs asana actually needs) — these touch GRT types, unreachable from a plain shared library,
// and modules can't depend on each other directly.

fun ResolverExecutionContext<Query>.externalIdentityRef(id: String): ExternalIdentity =
    nodeRef(globalIDFor(ExternalIdentity.Reflection, id))

fun ResolverExecutionContext<Query>.syncJobRef(id: String): SyncJob =
    nodeRef(globalIDFor(SyncJob.Reflection, id))
