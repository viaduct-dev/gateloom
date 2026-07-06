package com.example

import com.example.crud.DesiredColumn
import com.example.crud.DesiredDdlRenderer
import com.example.crud.DesiredTable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL

/**
 * Golden tests for:
 *  1. DesiredDdlRenderer's rendered DDL shape, given a fixed DesiredTable model.
 *  2. The actual jOOQ Meta.migrateTo() diff output for a fixed before/after DDL pair.
 *
 * These exist specifically because Meta.migrateTo() is an external dependency whose behavior
 * this project doesn't control — a jOOQ upgrade, or a change to DesiredDdlRenderer, could
 * silently change what gets written to a "review-only" migration file. If either of these
 * regresses, it should fail a test, not surface for the first time in a real reviewed diff.
 *
 * Expected values below were captured by running the real jOOQ 3.19.18 interpreter against
 * these exact fixtures, not hand-derived — see the design doc's "golden tests" recommendation.
 */
class SchemaDiffGoldenTest : FunSpec({

    val categoriesTable = DesiredTable(
        typeName = "WidgetCategory",
        tableName = "widget_categories",
        columns = listOf(
            DesiredColumn(name = "id", dbType = "uuid", nullable = false, default = null, references = null),
            DesiredColumn(name = "label", dbType = "text", nullable = false, default = null, references = null),
        ),
    )

    val widgetsTable = DesiredTable(
        typeName = "Widget",
        tableName = "widgets",
        columns = listOf(
            DesiredColumn(name = "id", dbType = "uuid", nullable = false, default = null, references = null),
            DesiredColumn(name = "name", dbType = "text", nullable = false, default = null, references = null),
            DesiredColumn(name = "color", dbType = "text", nullable = true, default = null, references = null),
            DesiredColumn(name = "category_id", dbType = "text", nullable = true, default = null, references = "widget_categories"),
        ),
    )

    test("DesiredDdlRenderer emits explicit NOT NULL on the primary key") {
        // Regression guard for a real bug found while building this spike: jOOQ's DDL
        // interpreter does NOT infer NOT NULL from PRIMARY KEY the way real Postgres does.
        // Without an explicit "not null" here, every diff falsely reports
        // `alter table widgets alter id set not null`.
        val ddl = DesiredDdlRenderer.render(listOf(widgetsTable))
        ddl shouldBe """
            create table widgets (
                id uuid primary key not null,
                name text not null,
                color text,
                category_id text references widget_categories
            );
        """.trimIndent()
    }

    test("DesiredDdlRenderer topologically sorts tables so FK targets render first") {
        // Regression guard for a second real bug found while building this spike: jOOQ's
        // interpreter processes CREATE TABLE statements strictly in source order and throws
        // if a table's FK references a table not yet declared earlier in the same DDL string.
        // Passing [widgetsTable, categoriesTable] (widget-referencing-category, declared first)
        // must still render widget_categories before widgets.
        val ddl = DesiredDdlRenderer.render(listOf(widgetsTable, categoriesTable))
        val categoriesIndex = ddl.indexOf("create table widget_categories")
        val widgetsIndex = ddl.indexOf("create table widgets")
        (categoriesIndex >= 0 && widgetsIndex >= 0 && categoriesIndex < widgetsIndex) shouldBe true
    }

    test("migrateTo() reports exactly the expected statements for a new table, column, and FK") {
        val before = "create table widgets (id uuid primary key not null, name text not null);"
        val after = DesiredDdlRenderer.render(listOf(widgetsTable, categoriesTable))

        val ctx = DSL.using(SQLDialect.POSTGRES)
        val statements = ctx.meta(before).migrateTo(ctx.meta(after)).map { it.toString() }

        statements shouldBe listOf(
            "create table widget_categories (\n" +
                "  id uuid not null,\n" +
                "  label text not null,\n" +
                "  primary key (id)\n" +
                ")",
            "alter table widgets add category_id text",
            "alter table widgets add color text",
            "alter table widgets add foreign key (category_id) references widget_categories (id)",
        )
    }

    test("migrateTo() misreads a rename as drop+add — documents the known limitation") {
        // Not a bug to fix; the reason SchemaDiffTask output must always be reviewed by a
        // person. If this test ever starts failing because jOOQ learned to detect renames,
        // the "review-only forever" guidance in the design doc should be revisited.
        // Mirrors this project's own real V20260703000000__encode_node_ids.sql rename.
        val before = "create table groups (id uuid primary key not null, name text not null);"
        val after = "create table groups (_uuid_id uuid primary key not null, name text not null);"

        val ctx = DSL.using(SQLDialect.POSTGRES)
        val statements = ctx.meta(before).migrateTo(ctx.meta(after)).map { it.toString() }

        statements shouldBe listOf(
            "alter table groups add _uuid_id uuid not null",
            "alter table groups drop id",
            "alter table groups drop primary key",
            "alter table groups add primary key (_uuid_id)",
        )
    }
})
