package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.db.personRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.PersonPayload

@Resolver
class UpdatePersonResolver : MutationResolvers.UpdatePerson() {
    override suspend fun resolve(ctx: Context): PersonPayload {
        var person: viaduct.api.grts.Person? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val entity = ctx.authenticatedClient.updatePerson(input.personId.internalID, input.displayName, input.email)
            person = ctx.personRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return PersonPayload.Builder(ctx).userErrors(errors).person(person).build()
    }
}
