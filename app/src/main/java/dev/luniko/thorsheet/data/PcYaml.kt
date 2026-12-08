package dev.luniko.thorsheet.data

import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Represent
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver

/**
 * Reads and writes the YAML inside a character note's ```pc block.
 * Dates stay text (no timestamp parsing) and multi-line text such as `notes`
 * is written back as a literal block, so a save changes as little as possible.
 */
object PcYaml {

    private class NoTimestampResolver : Resolver() {
        override fun addImplicitResolvers() {
            addImplicitResolver(Tag.BOOL, BOOL, "yYnNtTfFoO")
            addImplicitResolver(Tag.INT, INT, "-+0123456789")
            addImplicitResolver(Tag.FLOAT, FLOAT, "-+0123456789.")
            addImplicitResolver(Tag.MERGE, MERGE, "<")
            addImplicitResolver(Tag.NULL, NULL, "~nN\u0000")
            addImplicitResolver(Tag.NULL, EMPTY, null)
        }
    }

    private class NoteRepresenter(options: DumperOptions) : Representer(options) {
        init {
            val plain = representers[String::class.java]!!
            representers[String::class.java] = Represent { data ->
                val s = data as String
                if (s.contains('\n')) literal(s) else plain.representData(s)
            }
        }

        fun literal(s: String): Node = representScalar(Tag.STR, s, DumperOptions.ScalarStyle.LITERAL)
    }

    private fun yaml(): Yaml {
        val dump = DumperOptions().apply {
            defaultFlowStyle = DumperOptions.FlowStyle.BLOCK
            indent = 2
            indicatorIndent = 2
            setIndentWithIndicator(true)
            isAllowUnicode = true
            width = 4096
            splitLines = false
        }
        val load = LoaderOptions().apply { isAllowDuplicateKeys = false }
        return Yaml(SafeConstructor(load), NoteRepresenter(dump), dump, load, NoTimestampResolver())
    }

    @Suppress("UNCHECKED_CAST")
    fun parse(block: String): MutableMap<String, Any?> =
        (yaml().load<Any?>(block) as? Map<String, Any?>)?.let { deepCopy(it) as MutableMap<String, Any?> }
            ?: throw IllegalArgumentException("The pc block is not a YAML map")

    fun dump(map: Map<String, Any?>): String = yaml().dump(map)

    /** Mutable deep copy, so edits never touch a map that is on screen. */
    fun deepCopy(value: Any?): Any? = when (value) {
        is Map<*, *> -> LinkedHashMap<String, Any?>().also { m -> value.forEach { (k, v) -> m[k.toString()] = deepCopy(v) } }
        is List<*> -> value.mapTo(ArrayList()) { deepCopy(it) }
        else -> value
    }

    private const val OPEN = "```pc\n"

    /** Splits a note into (text before the block contents, block contents, text after). */
    fun split(note: String): Triple<String, String, String>? {
        val start = note.indexOf(OPEN).takeIf { it >= 0 } ?: return null
        val bodyStart = start + OPEN.length
        val end = note.indexOf("\n```", bodyStart - 1).takeIf { it >= 0 } ?: return null
        return Triple(note.substring(0, bodyStart), note.substring(bodyStart, end + 1), note.substring(end + 1))
    }

    fun rebuild(note: String, map: Map<String, Any?>): String {
        val (before, _, after) = split(note) ?: throw IllegalArgumentException("No ```pc block in the note")
        return before + dump(map) + after
    }
}
