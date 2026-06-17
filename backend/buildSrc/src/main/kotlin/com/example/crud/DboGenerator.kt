package com.example.crud

private val dboTemplate = stTemplate(
    """
    package <mdl.packageName>

    data class <mdl.typeName>Dbo(
        <mdl.fields: { f | val <f.name>: <f.kotlinType>}; separator=",\n">
    )
    """
)

class DboGenerator(private val packageName: String) {

    fun generate(type: CrudType): STContents {
        val model = DboModel(packageName, type)
        return STContents(dboTemplate, model)
    }

    class DboModel(val packageName: String, type: CrudType) {
        val typeName: String = type.name
        val fields: List<FieldModel> = type.fields.map { FieldModel(it) }

        class FieldModel(field: CrudField) {
            val name: String = field.name
            val kotlinType: String = kotlinType(field)
        }
    }
}

private fun kotlinType(f: CrudField): String {
    val base = when (f.typeName) {
        "Int" -> "Int"
        "Boolean" -> "Boolean"
        "Float", "Double" -> "Double"
        "Long" -> "Long"
        "BigDecimal" -> "java.math.BigDecimal"
        else -> "String"
    }
    return if (f.nullable) "$base?" else base
}
