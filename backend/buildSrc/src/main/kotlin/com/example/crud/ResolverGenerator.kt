package com.example.crud

private val singleQueryTemplate = stTemplate(
    """
    package <mdl.packageName>

    import <mdl.packageName>.resolverbases.QueryResolvers
    import <mdl.packageName>.GeneratedJooqMetadata
    import <mdl.packageName>.<mdl.typeName>Dbo
    import viaduct.api.grts.<mdl.typeName>
    import viaduct.api.resolver.Resolver
    import org.jooq.DSLContext

    open class <mdl.className>(private val dsl: DSLContext) : QueryResolvers.<mdl.resolverBase>() {
        override suspend fun resolve(ctx: Context): <mdl.returnDecl> {
            val id = ctx.arguments.id.internalID
            val dbo = dsl.select(
                <mdl.selectCols: { c | GeneratedJooqMetadata.getColumn("<mdl.typeName>", "<c>")}; separator=",\n">
            )
                .from(GeneratedJooqMetadata.getTable("<mdl.typeName>"))
                .where(GeneratedJooqMetadata.getColumn("<mdl.typeName>", "id").eq(id))
                .fetchOneInto(<mdl.typeName>Dbo::class.java)
                ?: return null

            return <mdl.typeName>.Builder(ctx)
                <mdl.fields: { f | .<f.name>(dbo.<f.name>)}; separator="\n">
                .build()
        }
    }

    @Resolver
    class Default<mdl.className>(dsl: DSLContext) : <mdl.className>(dsl)
    """
)

private val listQueryTemplate = stTemplate(
    """
    package <mdl.packageName>

    import <mdl.packageName>.resolverbases.QueryResolvers
    import <mdl.packageName>.GeneratedJooqMetadata
    import <mdl.packageName>.<mdl.typeName>Dbo
    import viaduct.api.grts.<mdl.typeName>
    import viaduct.api.resolver.Resolver
    import org.jooq.DSLContext

    open class <mdl.className>(private val dsl: DSLContext) : QueryResolvers.<mdl.resolverBase>() {
        override suspend fun resolve(ctx: Context): <mdl.returnDecl> {
            val dbos = dsl.select(
                <mdl.selectCols: { c | GeneratedJooqMetadata.getColumn("<mdl.typeName>", "<c>")}; separator=",\n">
            )
                .from(GeneratedJooqMetadata.getTable("<mdl.typeName>"))
                .fetchInto(<mdl.typeName>Dbo::class.java)

            return dbos.map { dbo ->
                <mdl.typeName>.Builder(ctx)
                    <mdl.fields: { f | .<f.name>(dbo.<f.name>)}; separator="\n">
                    .build()
            }
        }
    }

    @Resolver
    class Default<mdl.className>(dsl: DSLContext) : <mdl.className>(dsl)
    """
)

private val createMutationTemplate = stTemplate(
    """
    package <mdl.packageName>

    import <mdl.packageName>.resolverbases.MutationResolvers
    import <mdl.packageName>.GeneratedJooqMetadata
    import <mdl.packageName>.<mdl.typeName>Dbo
    import viaduct.api.grts.<mdl.typeName>
    import viaduct.api.resolver.Resolver
    import org.jooq.DSLContext

    open class <mdl.className>(private val dsl: DSLContext) : MutationResolvers.<mdl.resolverBase>() {
        override suspend fun resolve(ctx: Context): <mdl.returnDecl> {
            val input = ctx.arguments.input
            val dbo = dsl
                .insertInto(GeneratedJooqMetadata.getTable("<mdl.typeName>"))
                <mdl.insertFields: { f | .set(GeneratedJooqMetadata.getColumn("<mdl.typeName>", "<f.name>"), input.<f.name> as Any?)}; separator="\n">
                .returning(
                    <mdl.selectCols: { c | GeneratedJooqMetadata.getColumn("<mdl.typeName>", "<c>")}; separator=",\n">
                )
                .fetchOneInto(<mdl.typeName>Dbo::class.java)
                ?: error("Insert into <mdl.typeName> returned no row")

            return <mdl.typeName>.Builder(ctx)
                <mdl.fields: { f | .<f.name>(dbo.<f.name>)}; separator="\n">
                .build()
        }
    }

    @Resolver
    class Default<mdl.className>(dsl: DSLContext) : <mdl.className>(dsl)
    """
)

class ResolverGenerator(
    private val packageName: String,
    private val types: List<CrudType>,
) {
    private val typesByName = types.associateBy { it.name }

    fun generate(op: CrudOperation): STContents {
        val model = ResolverModel(packageName, op, typesByName)
        return when {
            op.operationKind == OperationKind.QUERY && op.isList -> STContents(listQueryTemplate, model)
            op.operationKind == OperationKind.QUERY -> STContents(singleQueryTemplate, model)
            op.operationKind == OperationKind.MUTATION -> STContents(createMutationTemplate, model)
            else -> error("Unsupported operation pattern for ${op.fieldName}")
        }
    }

    class ResolverModel(
        val packageName: String,
        op: CrudOperation,
        typesByName: Map<String, CrudType>,
    ) {
        val typeName: String = op.returnType
        val className: String = "${op.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver"
        val resolverBase: String = op.fieldName.replaceFirstChar { it.uppercaseChar() }
        val returnDecl: String = when {
            op.isList -> "List<${op.returnType}>"
            op.returnNullable -> "${op.returnType}?"
            else -> op.returnType
        }

        private val type = typesByName[op.returnType] ?: error("Unknown type: ${op.returnType}")

        val fields: List<FieldModel> = type.fields.map { FieldModel(it) }
        val selectCols: List<String> = type.fields.map { it.name }
        val insertFields: List<FieldModel> = type.fields.filter { it.name != "id" }.map { FieldModel(it) }

        class FieldModel(field: CrudField) {
            val name: String = field.name
        }
    }
}
