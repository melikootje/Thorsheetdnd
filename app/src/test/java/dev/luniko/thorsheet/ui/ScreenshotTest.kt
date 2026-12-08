package dev.luniko.thorsheet.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.luniko.thorsheet.ThorSheetApp
import dev.luniko.thorsheet.data.CharacterParser
import dev.luniko.thorsheet.data.Details
import dev.luniko.thorsheet.data.Feature
import dev.luniko.thorsheet.data.ItemInfo
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.data.SpellInfo
import dev.luniko.thorsheet.dice.Dice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders both screens at AYN Thor sizes (top 1920x1080, bottom 1080x1240, ~420 dpi).
 * Run: ./gradlew testDebugUnitTest -Droborazzi.test.record=true  → app/build/outputs/roborazzi/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val id = "ee50ad99-d5de-4999-b2b0-c44ae40e0d79"
    private val answer = """
Character: Lord Aurélien Théodore de Mellivaux
Yours: you can change it.
characterId $id · revision 3 · opens in the app: https://app.archivist.gg/#/characters/$id
What the sheet works out:
  Armor Class 16, Hit Points 13, Speed 30 ft., Initiative +4, Passive Perception 15, Spell save DC 13, Spell attack +5
  Ability scores: STR 15, DEX 18, CON 16, INT 15, WIS 17, CHA 11
  Saving throws: STR +4, DEX +6, CON +3, INT +2, WIS +3, CHA +0
  Skills: acrobatics +4, animal-handling +3, arcana +2, athletics +2, deception +0, history +4, insight +3, intimidation +0, investigation +4, medicine +5, nature +4, perception +5, performance +0, persuasion +2, religion +2, sleight-of-hand +4, stealth +6, survival +5
  Weapon attacks: Scimitar +6, Shortsword +6, Unarmed Strike +4
<<<data 1a2b3c
---
archivist-type: pc
name: Lord Aurélien Théodore de Mellivaux
---

```pc
name: Lord Aurélien Théodore de Mellivaux
edition: "2024"
abilities: {str: 14, dex: 18, con: 16, int: 14, wis: 17, cha: 10}
ability_method: manual
spells:
  known:
    - spell: "[[srd-2024_spell_cure-wounds]]"
      prepared: true
    - spell: "[[srd-2024_spell_ensnaring-strike]]"
      prepared: true
    - spell: "[[srd-2024_spell_goodberry]]"
      prepared: false
equipment:
  - item: "[[srd-2024_armor_studded-leather-armor]]"
    equipped: true
  - item: "[[srd-2024_weapon_scimitar]]"
    equipped: true
  - item: "[[srd-2024_weapon_shortsword]]"
    equipped: true
  - item: "[[srd-2024_weapon_longbow]]"
  - item: Gaming Set
currency: {cp: 0, sp: 0, ep: 0, gp: 29, pp: 0}
notes: |-
  ## Meadowlark High
  Year 3 student at Meadowlark High. Student house: **Heron**, West Wing.
state:
  hp: {current: 9, max: 13, temp: 2}
  conditions: [poisoned]
  spell_slots:
    '1': {used: 1, total: 2}
  concentration: srd-2024_spell_ensnaring-strike
```

data 1a2b3c>>>
"""

    private fun spell(slug: String, name: String, level: Int, time: String, conc: Boolean, roll: String? = null) =
        SpellInfo(slug, name, level, "Conjuration", time, "Self", "V", "1 minute", conc, false,
            "As you hit the target, grasping vines appear on it, and it makes a **Strength** saving throw.",
            "", roll, listOf("piercing"), "Strength")

    private fun state(): PanelState {
        val c = CharacterParser.parseCharacter(id, answer, multipart = false)
        val d = Details(
            raceName = "Gravecomb", backgroundName = "Noble", classLine = "Ranger 1", totalLevel = 1,
            proficiencyBonus = 2, hitDice = listOf("d10" to 1), slotTable = mapOf(1 to 2),
            saveProficiencies = setOf("DEX", "STR"), senses = listOf("Darkvision 60 ft."), size = "Medium",
            languages = listOf("Common", "Elvish", "Gnomish"), armor = listOf("Light", "Medium", "Shield"),
            weapons = listOf("Simple", "Martial"), tools = listOf("Herbalism kit", "Gaming set"),
            features = listOf(
                Feature("Species · Gravecomb", "Carrion Sting", "Once on your turn, when you hit with a melee attack, deal extra necrotic damage equal to 2 + your PB."),
                Feature("Origin feat", "Skilled", "You gain proficiency in any combination of three skills or tools."),
                Feature("Ranger 1", "Favored Enemy", "You always have the *Hunter's Mark* spell prepared."),
            ),
            spells = mapOf(
                "srd-2024_spell_cure-wounds" to spell("srd-2024_spell_cure-wounds", "Cure Wounds", 1, "Action", false),
                "srd-2024_spell_ensnaring-strike" to spell("srd-2024_spell_ensnaring-strike", "Ensnaring Strike", 1, "Bonus action", true, "1d6"),
                "srd-2024_spell_goodberry" to spell("srd-2024_spell_goodberry", "Goodberry", 1, "Action", false),
            ),
            items = mapOf(
                "srd-2024_weapon_scimitar" to ItemInfo("srd-2024_weapon_scimitar", "Scimitar", "weapon", 3.0, "", "1d6", "slashing",
                    listOf("Finesse", "Light"), listOf("Nick"), "Martial melee"),
                "srd-2024_weapon_shortsword" to ItemInfo("srd-2024_weapon_shortsword", "Shortsword", "weapon", 2.0, "", "1d6", "piercing",
                    listOf("Finesse", "Light"), listOf("Vex"), "Martial melee"),
                "srd-2024_armor_studded-leather-armor" to ItemInfo("srd-2024_armor_studded-leather-armor", "Studded Leather Armor", "armor", 13.0, "", armorClass = "12 + Dex"),
            ),
        )
        val sheet = Sheet.from(c.pc, c.computed)
        return PanelState(
            signedIn = true, characters = listOf(), selectedId = id, character = c, sheet = sheet, details = d,
            slotTotals = mapOf(1 to 2), rolls = listOf(Dice.pool(mapOf(6 to 2, 4 to 1), 3, dev.luniko.thorsheet.dice.Advantage.NORMAL, "2d6 + 1d4 + 3")),
        )
    }

    private fun session(): Session =
        ApplicationProvider.getApplicationContext<ThorSheetApp>().session.also { it.replaceStateForTest(state()) }

    @Test
    @Config(qualifiers = "w731dp-h411dp-land-xxhdpi")
    fun topScreen() {
        val s = session()
        compose.setContent { ThorTheme { SheetScreen(s) {} } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/top.png")
    }

    @Test
    @Config(qualifiers = "w411dp-h472dp-port-xxhdpi")
    fun bottomScreen() {
        val s = session()
        compose.setContent { ThorTheme { PanelScreen(s) {} } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-roll.png")
        fun tap(text: String) { compose.onAllNodesWithText(text)[0].performClick(); compose.waitForIdle() }
        tap("d6"); tap("d6"); tap("d8")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-roll-pool.png")
        tap("Attacks")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-attacks.png")
        tap("Saves")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-saves.png")
        tap("HP")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-hp.png")
        tap("Spells")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-spells.png")
        tap("Status")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/bottom-status.png")
    }
}
