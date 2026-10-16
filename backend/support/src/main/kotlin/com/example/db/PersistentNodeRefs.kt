package com.example.db

import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.AccessRequest
import viaduct.api.grts.ExternalGroupAccess
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMember
import viaduct.api.grts.ImportRequest
import viaduct.api.grts.OnboardingRequest
import viaduct.api.grts.Person
import viaduct.api.grts.Query
import viaduct.api.grts.SyncJob
import viaduct.api.grts.TenantAsset
import viaduct.api.grts.TenantAssetPolicy

fun ResolverExecutionContext<Query>.accessRequestRef(id: String): AccessRequest =
    ref(globalIDFor(AccessRequest.Reflection, id))

fun ResolverExecutionContext<Query>.externalIdentityRef(id: String): ExternalIdentity =
    ref(globalIDFor(ExternalIdentity.Reflection, id))

fun ResolverExecutionContext<Query>.externalGroupAccessRef(id: String): ExternalGroupAccess =
    ref(globalIDFor(ExternalGroupAccess.Reflection, id))

fun ResolverExecutionContext<Query>.groupRef(id: String): Group =
    ref(globalIDFor(Group.Reflection, id))

fun ResolverExecutionContext<Query>.groupMemberRef(id: String): GroupMember =
    ref(globalIDFor(GroupMember.Reflection, id))

fun ResolverExecutionContext<Query>.importRequestRef(id: String): ImportRequest =
    ref(globalIDFor(ImportRequest.Reflection, id))

fun ResolverExecutionContext<Query>.onboardingRequestRef(id: String): OnboardingRequest =
    ref(globalIDFor(OnboardingRequest.Reflection, id))

fun ResolverExecutionContext<Query>.personRef(id: String): Person =
    ref(globalIDFor(Person.Reflection, id))

fun ResolverExecutionContext<Query>.syncJobRef(id: String): SyncJob =
    ref(globalIDFor(SyncJob.Reflection, id))

fun ResolverExecutionContext<Query>.tenantAssetRef(id: String): TenantAsset =
    ref(globalIDFor(TenantAsset.Reflection, id))

fun ResolverExecutionContext<Query>.tenantAssetPolicyRef(id: String): TenantAssetPolicy =
    ref(globalIDFor(TenantAssetPolicy.Reflection, id))
