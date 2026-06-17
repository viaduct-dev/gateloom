package com.example.crud

import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
import org.stringtemplate.v4.AutoIndentWriter
import org.stringtemplate.v4.STGroupString
import org.stringtemplate.v4.STWriter
import org.stringtemplate.v4.misc.ErrorBuffer

class STContents(
    private val stGroupString: String,
    private val model: Any,
) {
    fun write(dst: File) {
        FileOutputStream(dst).use { fileOut ->
            BufferedWriter(OutputStreamWriter(fileOut)).use { write(it) }
        }
    }

    override fun toString(): String = StringWriter().also(::write).toString()

    private fun write(writer: Writer) {
        val template = STGroupString(stGroupString).getInstanceOf("main")
        template.add("mdl", model)
        val out = AutoIndentWriter(writer)
        out.setLineWidth(STWriter.NO_WRAP)
        val errs = ErrorBuffer()
        template.write(out, errs)
        if (errs.errors.isNotEmpty()) throw RuntimeException("$errs")
    }
}

fun stTemplate(templateText: String): String =
    "main(mdl) ::= <<\n" + templateText.trimIndent() + "\n>>\n"
