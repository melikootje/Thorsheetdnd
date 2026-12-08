package dev.luniko.thorsheet.data

/**
 * Archivist's MCP tools answer in text, not JSON. These parsers read that text.
 * If Archivist changes its wording, this is the file to fix.
 */
object CharacterParser {
    private val uuid = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
    private val listLine = Regex("""^- (.+?) · characterId ($uuid)""", RegexOption.MULTILINE)
    private val dataBlock = Regex("""<<<data (\w+)\n([\s\S]*?)\ndata \1>>>""")
    private val nextPart = Regex("""part:?\s*(\d+)\s+for the next part""", RegexOption.IGNORE_CASE)

    fun parseList(text: String): List<CharacterSummary> =
        listLine.findAll(text).map { CharacterSummary(it.groupValues[2], it.groupValues[1].trim()) }.toList()

    fun hasNextPart(text: String): Int? = nextPart.find(text)?.groupValues?.get(1)?.toIntOrNull()

    fun parseCharacter(id: String, text: String, multipart: Boolean): LoadedCharacter {
        val name = Regex("""^Character: (.+)$""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)?.trim()
        val revision = Regex("""revision (\d+)""").find(text)?.groupValues?.get(1)?.toInt()
            ?: throw IllegalStateException("No revision in Archivist's answer")
        val appUrl = Regex("""https://app\.archivist\.gg/\S+""").find(text)?.value
        val note = dataBlock.find(text)?.groupValues?.get(2)
            ?: throw IllegalStateException("Could not find the character note in Archivist's answer")
        val block = PcYaml.split(note)?.second ?: throw IllegalStateException("The note has no pc block")
        val pc = PcYaml.parse(block)
        val canWrite = text.contains("you can change it", ignoreCase = true)
        return LoadedCharacter(
            id = id,
            name = name ?: pc["name"] as? String ?: "Character",
            revision = revision,
            computed = parseComputed(text),
            note = note,
            pc = pc,
            readOnly = multipart || !canWrite,
            appUrl = appUrl,
        )
    }

    fun parseComputed(text: String): Computed {
        fun int(pattern: String) = Regex(pattern).find(text)?.groupValues?.get(1)?.toIntOrNull()
        fun line(label: String) = Regex("""^\s*$label:\s*(.+)$""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)

        val abilityRe = Regex("""\b(STR|DEX|CON|INT|WIS|CHA)\s+([+-]?\d+)""")
        val abilities = line("Ability scores")?.let { l ->
            abilityRe.findAll(l).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        } ?: emptyMap()
        val saves = line("Saving throws")?.let { l ->
            abilityRe.findAll(l).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        } ?: emptyMap()
        val skills = line("Skills")?.split(", ")?.mapNotNull { part ->
            Regex("""^([a-z-]+)\s+([+-]\d+)$""").find(part.trim())?.let { m ->
                prettySkill(m.groupValues[1]) to m.groupValues[2].toInt()
            }
        } ?: emptyList()
        val attacks = line("Weapon attacks")?.split(", ")?.mapNotNull { part ->
            Regex("""^(.+?)\s+([+-]\d+)$""").find(part.trim())?.let { m -> m.groupValues[1] to m.groupValues[2].toInt() }
        } ?: emptyList()

        return Computed(
            armorClass = int("""Armor Class (\d+)"""),
            hitPointMax = int("""Hit Points (\d+)"""),
            speed = Regex("""Speed ([^,\n]+)""").find(text)?.groupValues?.get(1)?.trim(),
            initiative = int("""Initiative ([+-]\d+)"""),
            passivePerception = int("""Passive Perception (\d+)"""),
            spellSaveDc = int("""Spell save DC (\d+)"""),
            spellAttack = int("""Spell attack ([+-]\d+)"""),
            abilities = abilities,
            saves = saves,
            skills = skills,
            attacks = attacks,
        )
    }

    private fun prettySkill(slug: String) =
        slug.split('-').joinToString(" ") { w -> if (w == "of") w else w.replaceFirstChar { it.uppercase() } }
}
