package com.example.crud

private val fieldResolverListTemplate = stTemplate(
    """
    package <mdl.packageName>

    import <mdl.packageName>.resolverbases.<mdl.parentType>Resolvers
    import <mdl.packageName>.GeneratedJooqMetadata
    import <mdl.packageName>.<mdl.returnType>Dbo
    import viaduct.api.grts.<mdl.returnType>
    import viaduct.api.resolver.Resolver
    import org.jooq.DSLContext
    import org.jooq.impl.DSL

    @Resolver(objectValueFragment = "fragment _ on <mdl.parentType> { id }")
    open class <mdl.className>(private val dsl: DSLContext) : <mdl.parentType>Resolvers.<mdl.resolverBase>() {
        override suspend fun resolve(ctx: Context): List\<<mdl.returnType>\> {
            val parentId = ctx.getObjectValue().getId().internalID
            val dbos = dsl.select(
                <mdl.selectCols: { c | GeneratedJooqMetadata.getColumn("<mdl.returnType>", "<c>")}; separator=",\n">
            )
                .from(GeneratedJooqMetadata.getTable("<mdl.returnType>"))
                .where(DSL.field(DSL.name("<mdl.childTableName>", "<mdl.fkColumn>")).eq(parentId))
                .fetchInto(<mdl.returnType>Dbo::class.java)

            return dbos.map { dbo ->
                <mdl.returnType>.Builder(ctx)
                    <mdl.fields: { f | .<f.name>(dbo.<f.name>)}; separator="\n">
                    .build()
            }
        }
    }

    @Resolver
    class Default<mdl.className>(dsl: DSLContext) : <mdl.className>(dsl)
    """
)

private val fieldResolverSingleTemplate = stTemplate(
    """
    package <mdl.packageName>

    import <mdl.packageName>.resolverbases.<mdl.parentType>Resolvers
    import <mdl.packageName>.GeneratedJooqMetadata
    import <mdl.packageName>.<mdl.returnType>Dbo
    import viaduct.api.grts.<mdl.returnType>
    import viaduct.api.resolver.Resolver
    import org.jooq.DSLContext
    import org.jooq.impl.DSL

    @Resolver(objectValueFragment = "fragment _ on <mdl.parentType> { id }")
    open class <mdl.className>(private val dsl: DSLContext) : <mdl.parentType>Resolvers.<mdl.resolverBase>() {
        override suspend fun resolve(ctx: Context): <mdl.returnDecl> {
            val parentId = ctx.getObjectValue().getId().internalID
            val dbo = dsl.select(
                <mdl.selectCols: { c | GeneratedJooqMetadata.getColumn("<mdl.returnType>", "<c>")}; separator=",\n">
            )
                .from(GeneratedJooqMetadata.getTable("<mdl.returnType>"))
                .where(DSL.field(DSL.name("<mdl.childTableName>", "<mdl.fkColumn>")).eq(parentId))
                .fetchOneInto(<mdl.returnType>Dbo::class.java)
                ?: return null

            return <mdl.returnType>.Builder(ctx)
                <mdl.fields: { f | .<f.name>(dbo.<f.name>)}; separator="\n">
                .build()
        }
    }

    @Resolver
    class Default<mdl.className>(dsl: DSLContext) : <mdl.className>(dsl)
    """
)

class FieldResolverGenerator(
    private val packageName: String,
    private val types: List<CrudType>,
) {
    private val typesByName = types.associateBy { it.name }

    fun generate(fr: CrudFieldResolver): STContents {
        val model = FieldResolverModel(packageName, fr, typesByName)
        return if (fr.isList) {
            STContents(fieldResolverListTemplate, model)
        } else {
            STContents(fieldResolverSingleTemplate, model)
        }
    }

    class FieldResolverModel(
        val packageName: String,
        fr: CrudFieldResolver,
        typesByName: Map<String, CrudType>,
    ) {
        val parentType: String = fr.parentType
        val returnType: String = fr.returnType
        val className: String = "${fr.parentType}${fr.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver"
        val resolverBase: String = fr.fieldName.replaceFirstChar { it.uppercaseChar() }
        val fkColumn: String = fr.fkColumn
        val childTableName: String = typesByName[fr.returnType]?.tableName ?: toTableName(fr.returnType)
        val returnDecl: String = if (fr.returnNullable) "${fr.returnType}?" else fr.returnType

        private val type = typesByName[fr.returnType] ?: error("Unknown type: ${fr.returnType}")

        val fields: List<FieldModel> = type.fields.map { FieldModel(it) }
        val selectCols: List<String> = type.fields.map { it.name }

        class FieldModel(field: CrudField) {
            val name: String = field.name
        }
    }
}
