package dev.luniko.thorsheet.data

import dev.luniko.thorsheet.mcp.McpClient
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Something that can look up a compendium entry by link. */
fun interface EntrySource {
    suspend fun entry(link: String?): Map<String, Any?>?
}

/** Reads compendium entries (spells, weapons, species, classes...) through get_entry, with a memory cache. */
class CompendiumRepository(private val mcp: McpClient) : EntrySource {
    private val cache = ConcurrentHashMap<String, Map<String, Any?>>()
    private val misses = ConcurrentHashMap.newKeySet<String>()

    override suspend fun entry(link: String?): Map<String, Any?>? {
        val slug = slugOf(link) ?: return null
        cache[slug]?.let { return it }
        if (slug in misses) return null
        val parsed = runCatching { fetch(slug) }.getOrNull()
        if (parsed == null) misses += slug else cache[slug] = parsed
        return parsed
    }

    /** Forget the user's own entries (they can change); SRD entries never do. */
    fun forgetHomebrew() {
        cache.keys.removeAll { !it.startsWith("srd-") }
        misses.clear()
    }

    private suspend fun fetch(slug: String): Map<String, Any?>? {
        val first = mcp.callTool("get_entry", JSONObject().put("slug", slug))
        if (first.isError) return null
        var text = first.text
        var next = CharacterParser.hasNextPart(text)
        while (next != null && next <= 20) {
            val more = mcp.callTool("get_entry", JSONObject().put("slug", slug).put("part", next))
            if (more.isError) break
            text += "\n" + more.text
            next = CharacterParser.hasNextPart(more.text)
        }
        return EntryParser.parse(text)
    }

    companion object {
        private val SLUG = Regex("^[a-z0-9][a-z0-9_-]{0,199}$")

        /** "[[srd-2024_weapon_scimitar|Scimitar]]" -> "srd-2024_weapon_scimitar"; plain text -> null. */
        fun slugOf(link: String?): String? {
            val s = link?.trim()?.removePrefix("[[")?.removeSuffix("]]")?.substringBefore('|')?.trim() ?: return null
            return s.takeIf { SLUG.matches(it) && it.contains('_') }
        }
    }
}

object EntryParser {
    private val dataBlock = Regex("""<<<data (\w+)\n([\s\S]*?)\ndata \1>>>""")
    private val fence = Regex("""```([a-z-]+)\n([\s\S]*?)\n```""")

    fun parse(answer: String): Map<String, Any?>? {
        val note = dataBlock.find(answer)?.groupValues?.get(2) ?: return null
        val block = fence.find(note)?.groupValues?.get(2) ?: return null
        return runCatching { PcYaml.parse(block) }.getOrNull()
    }
}
