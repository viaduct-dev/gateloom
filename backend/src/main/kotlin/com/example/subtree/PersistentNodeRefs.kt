package com.example.subtree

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
    nodeRef(globalIDFor(AccessRequest.Reflection, id))

fun ResolverExecutionContext<Query>.externalIdentityRef(id: String): ExternalIdentity =
    nodeRef(globalIDFor(ExternalIdentity.Reflection, id))

fun ResolverExecutionContext<Query>.externalGroupAccessRef(id: String): ExternalGroupAccess =
    nodeRef(globalIDFor(ExternalGroupAccess.Reflection, id))

fun ResolverExecutionContext<Query>.groupRef(id: String): Group =
    nodeRef(globalIDFor(Group.Reflection, id))

fun ResolverExecutionContext<Query>.groupMemberRef(id: String): GroupMember =
    nodeRef(globalIDFor(GroupMember.Reflection, id))

fun ResolverExecutionContext<Query>.importRequestRef(id: String): ImportRequest =
    nodeRef(globalIDFor(ImportRequest.Reflection, id))

fun ResolverExecutionContext<Query>.onboardingRequestRef(id: String): OnboardingRequest =
    nodeRef(globalIDFor(OnboardingRequest.Reflection, id))

fun ResolverExecutionContext<Query>.personRef(id: String): Person =
    nodeRef(globalIDFor(Person.Reflection, id))

fun ResolverExecutionContext<Query>.syncJobRef(id: String): SyncJob =
    nodeRef(globalIDFor(SyncJob.Reflection, id))

fun ResolverExecutionContext<Query>.tenantAssetRef(id: String): TenantAsset =
    nodeRef(globalIDFor(TenantAsset.Reflection, id))

fun ResolverExecutionContext<Query>.tenantAssetPolicyRef(id: String): TenantAssetPolicy =
    nodeRef(globalIDFor(TenantAssetPolicy.Reflection, id))
