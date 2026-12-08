package dev.luniko.thorsheet.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Entry fixtures follow Archivist's get_entry answers (engine 0.3.43), trimmed. */
class DetailsTest {

    private fun answer(kind: String, yaml: String) = """
Entry: X · $kind · compendium SRD 2024
<<<data abc123
---
archivist: true
entity_type: $kind
---

```$kind
${yaml.trimIndent()}
```

data abc123>>>
"""

    private val entries = mapOf(
        "srd-2024_spell_ensnaring-strike" to answer("spell", """
            name: Ensnaring Strike
            level: 1
            school: conjuration
            casting_time: bonus-action
            range: Self
            components: V
            duration: 1 minute
            concentration: true
            ritual: false
            description: As you hit the target, grasping vines appear on it.
            at_higher_levels:
              - The damage increases by 1d6 for each spell slot level above 1.
            damage:
              types:
                - piercing
            damage_roll: 1d6
            saving_throw:
              ability: strength
        """),
        "srd-2024_weapon_scimitar" to answer("weapon", """
            name: Scimitar
            category: martial-melee
            damage:
              dice: 1d6
              type: slashing
            properties:
              - finesse
              - light
            mastery:
              - nick
            weight: 3
        """),
        "homebrew_race_gravecomb" to answer("race", """
            name: Gravecomb
            size: medium
            vision:
              darkvision: 60
            languages:
              fixed:
                - Common
            traits:
              - id: darkvision
                name: Darkvision
                description: You can see in darkness up to 60 feet away using darkvision.
              - id: carrion-sting
                name: Carrion Sting
                description: Once on your turn, extra necrotic damage equal to 2 + your PB.
        """),
        "homebrew_background_noble" to answer("background", """
            name: Noble
            description: You were raised in a castle.
            tool_proficiencies:
              - kind: choice
                count: 1
                from:
                  - gaming-set
            origin_feat: '[[srd-2024_feat_skilled]]'
        """),
        "srd-2024_feat_skilled" to answer("feat", """
            name: Skilled
            description: You gain proficiency in any combination of three skills or tools.
        """),
        "srd-2024_class_ranger" to answer("class", """
            name: Ranger
            hit_die: d10
            saving_throws:
              - dex
              - str
            proficiencies:
              armor:
                - light
                - medium
                - shield
              weapons:
                categories:
                  - simple
                  - martial
            spellcasting:
              caster_type: half-up
            table:
              '1':
                prof_bonus: 2
                columns:
                  Favored Enemy: '2'
                  Prepared Spells: '2'
                  1st: '2'
              '5':
                prof_bonus: 3
                columns:
                  1st: '4'
                  2nd: '2'
            features_by_level:
              '1':
                - id: favored-enemy
                  name: Favored Enemy
                  description: You always have the *Hunter's Mark* spell prepared.
              '2':
                - id: deft-explorer
                  name: Deft Explorer
                  description: Expertise and languages.
        """),
    )

    private val source = EntrySource { link ->
        CompendiumRepository.slugOf(link)?.let(entries::get)?.let(EntryParser::parse)
    }

    private val pc = PcYaml.parse("""
        name: Test
        edition: "2024"
        race: "[[homebrew_race_gravecomb]]"
        background: "[[homebrew_background_noble]]"
        class:
          - name: "[[srd-2024_class_ranger]]"
            level: 1
            subclass: null
        origin_choices:
          race:languages:
            - elvish
          background:feat:tools:
            - herbalism-kit
        abilities: {str: 14, dex: 18, con: 16, int: 14, wis: 17, cha: 10}
        ability_method: manual
        spells:
          known:
            - spell: "[[srd-2024_spell_ensnaring-strike]]"
              prepared: true
        equipment:
          - item: "[[srd-2024_weapon_scimitar]]"
            equipped: true
          - item: Gaming Set
        state:
          hp: {current: 13, max: 13, temp: 0}
    """.trimIndent())

    @Test
    fun buildsTheFullSheetDetails() = runBlocking {
        val d = DetailsLoader.load(pc, source)
        assertEquals("Gravecomb", d.raceName)
        assertEquals("Noble", d.backgroundName)
        assertEquals("Ranger 1", d.classLine)
        assertEquals(2, d.proficiencyBonus)
        assertEquals(mapOf(1 to 2), d.slotTable)
        assertEquals(listOf("d10" to 1), d.hitDice)
        assertEquals(setOf("DEX", "STR"), d.saveProficiencies)
        assertEquals(listOf("Darkvision 60 ft."), d.senses)
        assertEquals(listOf("Common", "Elvish"), d.languages)
        assertEquals(listOf("Light", "Medium", "Shield"), d.armor)
        assertTrue(d.tools.containsAll(listOf("Herbalism kit", "Gaming set")))

        val names = d.features.map { it.source to it.name }
        assertTrue(("Species · Gravecomb" to "Carrion Sting") in names)
        assertTrue(names.none { it.second == "Darkvision" })          // shown as a sense instead
        assertTrue(("Origin feat" to "Skilled") in names)
        assertTrue(("Ranger 1" to "Favored Enemy") in names)
        assertTrue(names.none { it.second == "Deft Explorer" })       // level 2, not yet

        val spell = d.spells.getValue("srd-2024_spell_ensnaring-strike")
        assertEquals(1, spell.level)
        assertEquals("Bonus action", spell.castingTime)
        assertTrue(spell.concentration)
        assertEquals("1d6", spell.damageRoll)
        assertEquals("Strength", spell.save)

        val scimitar = d.items.getValue("srd-2024_weapon_scimitar")
        assertEquals("1d6", scimitar.damageDice)
        assertEquals(listOf("Finesse", "Light"), scimitar.properties)
        assertEquals("Martial melee", scimitar.category)
        assertEquals(3.0, scimitar.weight!!, 0.0)
    }
}
