package dev.luniko.thorsheet.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.luniko.thorsheet.data.CompendiumRepository
import dev.luniko.thorsheet.data.Computed
import dev.luniko.thorsheet.data.Details
import dev.luniko.thorsheet.data.ItemInfo
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.data.SpellInfo
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The top screen: a full, read-and-roll character sheet built from Archivist's data.
 * Tap any bonus to roll it; HP, conditions and slots are changed on the bottom panel.
 */
@Composable
fun SheetScreen(session: Session, openSignIn: (android.net.Uri) -> Unit) {
    val s by session.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val c = s.character
        val sheet = s.sheet
        when {
            !s.signedIn -> SheetSignIn(session, openSignIn)
            c == null || sheet == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (s.busy) CircularProgressIndicator() else Text("No character loaded")
            }
            else -> Box(Modifier.fillMaxSize()) {
                FullSheet(session, s, c.computed, sheet, s.details)
                RollToast(s.rolls.firstOrNull(), Modifier.align(Alignment.BottomEnd).padding(10.dp))
                s.message?.let { msg ->
                    Snackbar(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).widthIn(max = 520.dp),
                        action = { TextButton(onClick = session::dismissMessage) { Text("OK") } },
                    ) { Text(msg, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

@Composable
private fun SheetSignIn(session: Session, open: (android.net.Uri) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("ThorSheet", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text("Sign in once (here or on the bottom panel); both screens share it.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { scope.launch { session.signInUri()?.let(open) } }) { Text("Sign in to Archivist") }
    }
}

// --- layout ------------------------------------------------------------------------------------

private enum class SheetTab(val title: String) {
    ABILITIES("Abilities"), SKILLS("Skills"), ACTIONS("Actions"), SPELLS("Spells"),
    INVENTORY("Inventory"), FEATURES("Features"), NOTES("Notes"),
}

@Composable
private fun FullSheet(session: Session, s: PanelState, c: Computed, sheet: Sheet, d: Details?) {
    val ctx = SheetContext(session, s, c, sheet, d)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 560.dp && maxWidth > maxHeight
        val w = maxWidth
        Column(Modifier.fillMaxSize()) {
            Header(ctx)
            if (wide) {
                Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
                    LazyColumn(Modifier.width(w * 0.19f).fillMaxHeight(), contentPadding = PaddingValues(vertical = 6.dp)) {
                        abilities(ctx)
                    }
                    VerticalDivider(Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
                    LazyColumn(Modifier.width(w * 0.25f).fillMaxHeight(), contentPadding = PaddingValues(vertical = 6.dp)) {
                        skills(ctx)
                    }
                    VerticalDivider(Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
                    Tabs(ctx, listOf(SheetTab.ACTIONS, SheetTab.SPELLS, SheetTab.INVENTORY, SheetTab.FEATURES, SheetTab.NOTES),
                        Modifier.weight(1f))
                }
            } else {
                Tabs(ctx, SheetTab.entries, Modifier.fillMaxSize())
            }
        }
    }
}

private class SheetContext(
    val session: Session,
    val state: PanelState,
    val c: Computed,
    val sheet: Sheet,
    val d: Details?,
) {
    val prof = d?.proficiencyBonus ?: 2
    private val edition = state.character?.pc?.get("edition")?.toString()
    /** 2024 exhaustion takes 2 per level off every d20 test; undo it to see proficiency. */
    private val exhaustionPenalty = if (edition == "2024") 2 * sheet.exhaustion else 0

    fun mod(ability: String) = c.abilities[ability]?.let { Math.floorDiv(it - 10, 2) } ?: 0

    /** 0 none, 1 half, 2 proficient, 3 expertise, worked out from the bonus Archivist computed. */
    fun profLevel(bonus: Int, ability: String): Int {
        val extra = bonus - mod(ability) + exhaustionPenalty
        return when {
            extra >= 2 * prof -> 3
            extra >= prof -> 2
            extra >= prof / 2 && extra > 0 -> 1
            else -> 0
        }
    }
}

@Composable
private fun Tabs(ctx: SheetContext, tabs: List<SheetTab>, modifier: Modifier) {
    var selected by rememberSaveable { mutableStateOf(tabs.first { it == SheetTab.ACTIONS }.name) }
    val tab = tabs.firstOrNull { it.name == selected } ?: tabs.first()
    Column(modifier) {
        ScrollableTabRow(
            selectedTabIndex = tabs.indexOf(tab), edgePadding = 4.dp,
            containerColor = MaterialTheme.colorScheme.background, divider = {},
        ) {
            tabs.forEach { t ->
                Tab(selected = t == tab, onClick = { selected = t.name },
                    text = { Text(t.title, style = MaterialTheme.typography.labelLarge) })
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (tab) {
                SheetTab.ABILITIES -> abilities(ctx)
                SheetTab.SKILLS -> skills(ctx)
                SheetTab.ACTIONS -> actions(ctx)
                SheetTab.SPELLS -> spells(ctx)
                SheetTab.INVENTORY -> inventory(ctx)
                SheetTab.FEATURES -> features(ctx)
                SheetTab.NOTES -> notes(ctx)
            }
        }
    }
}

// --- header ------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(ctx: SheetContext) {
    val s = ctx.state
    val sheet = ctx.sheet
    val c = ctx.c
    val d = ctx.d
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(sheet.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subtitle = listOfNotNull(d?.raceName, d?.backgroundName, d?.classLine?.takeIf { it.isNotBlank() })
                .joinToString(" · ")
            Text(
                subtitle.ifBlank { if (s.detailsLoading) "Loading details…" else "" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (sheet.conditions.isNotEmpty() || sheet.exhaustion > 0 || sheet.concentration != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                    sheet.conditions.forEach { Badge(it.replaceFirstChar(Char::uppercase), Fumble) }
                    if (sheet.exhaustion > 0) Badge("Exhaustion ${sheet.exhaustion}", Fumble)
                    sheet.concentration?.let { Badge("Conc.: ${Sheet.prettySlug(it)}", MaterialTheme.colorScheme.primary) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Stat("AC", c.armorClass?.toString() ?: "–")
            Stat(
                "HP", "${sheet.hp}/${sheet.hpMax}" + if (sheet.tempHp > 0) "+${sheet.tempHp}" else "",
                color = if (sheet.hp * 2 <= sheet.hpMax) Fumble else null, wide = true,
            )
            Stat("Init", c.initiative?.let(Dice::signed) ?: "–") { c.initiative?.let { ctx.session.rollTest("Initiative", it) } }
            Stat("Speed", c.speed?.substringBefore(" ft")?.trim() ?: "–")
            Stat("Prof", Dice.signed(ctx.prof))
            if (sheet.inspiration > 0) Stat("Insp.", "★".repeat(minOf(sheet.inspiration, 3)), color = MaterialTheme.colorScheme.primary)
            IconButton(onClick = { ctx.session.refresh() }, modifier = Modifier.size(36.dp)) {
                if (s.busy || s.detailsLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color? = null, wide: Boolean = false, onClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .widthIn(min = if (wide) 64.dp else 44.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, fontSize = 11.sp, color = color, maxLines = 1,
        modifier = Modifier.border(1.dp, color, RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

// --- abilities and saves -----------------------------------------------------------------------

private val ABILITY_NAMES = linkedMapOf(
    "STR" to "Strength", "DEX" to "Dexterity", "CON" to "Constitution",
    "INT" to "Intelligence", "WIS" to "Wisdom", "CHA" to "Charisma",
)

private fun LazyListScope.abilities(ctx: SheetContext) {
    item { SectionTitle("Abilities · saves") }
    items(ABILITY_NAMES.entries.toList()) { (abbr, name) ->
        val score = ctx.c.abilities[abbr]
        val mod = ctx.mod(abbr)
        val save = ctx.c.saves[abbr]
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).clickable { ctx.session.rollTest("$name check", mod) }.padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                Text(abbr, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Dice.signed(mod), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("  ${score ?: "–"}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            if (save != null) {
                Column(
                    Modifier.clickable { ctx.session.rollTest("$name save", save) }.padding(horizontal = 8.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Save", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfDot(maxOf(ctx.profLevel(save, abbr), if (abbr in (ctx.d?.saveProficiencies ?: emptySet())) 2 else 0))
                        Text(" ${Dice.signed(save)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

// --- skills, senses, proficiencies -------------------------------------------------------------

private val SKILL_ABILITY = mapOf(
    "acrobatics" to "DEX", "animal handling" to "WIS", "arcana" to "INT", "athletics" to "STR",
    "deception" to "CHA", "history" to "INT", "insight" to "WIS", "intimidation" to "CHA",
    "investigation" to "INT", "medicine" to "WIS", "nature" to "INT", "perception" to "WIS",
    "performance" to "CHA", "persuasion" to "CHA", "religion" to "INT", "sleight of hand" to "DEX",
    "stealth" to "DEX", "survival" to "WIS",
)

private fun LazyListScope.skills(ctx: SheetContext) {
    item { SectionTitle("Skills") }
    items(ctx.c.skills) { (name, bonus) ->
        val ability = SKILL_ABILITY[name.lowercase()] ?: "DEX"
        Row(
            Modifier.fillMaxWidth().clickable { ctx.session.rollTest(name, bonus) }.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfDot(ctx.profLevel(bonus, ability))
            Text(" $name", Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ability.lowercase(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Dice.signed(bonus), Modifier.width(30.dp), textAlign = TextAlign.End, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
        }
    }
    item {
        SectionTitle("Senses")
        val bonusOf = { skill: String -> ctx.c.skills.firstOrNull { it.first.equals(skill, true) }?.second }
        InfoLine("Passive Perception", (ctx.c.passivePerception ?: bonusOf("perception")?.plus(10))?.toString())
        InfoLine("Passive Investigation", bonusOf("investigation")?.plus(10)?.toString())
        InfoLine("Passive Insight", bonusOf("insight")?.plus(10)?.toString())
        ctx.d?.senses?.forEach { InfoLine(it, null) }
    }
    ctx.d?.let { d ->
        item {
            SectionTitle("Proficiencies")
            InfoLine("Armor", d.armor.joinToString(", ").ifBlank { "–" })
            InfoLine("Weapons", d.weapons.joinToString(", ").ifBlank { "–" })
            InfoLine("Tools", d.tools.joinToString(", ").ifBlank { "–" })
            InfoLine("Languages", d.languages.joinToString(", ").ifBlank { "–" })
            if (d.hitDice.isNotEmpty()) InfoLine("Hit dice", d.hitDice.joinToString(" + ") { (die, n) -> "$n$die" })
            d.size?.let { InfoLine("Size", it) }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (value != null) Modifier.width(96.dp) else Modifier)
        value?.let { Text(it, fontSize = 12.sp, modifier = Modifier.weight(1f)) }
    }
}

@Composable
private fun ProfDot(level: Int) {
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(10.dp)
            .border(1.5.dp, color, if (level == 3) RoundedCornerShape(2.dp) else CircleShape)
            .background(
                when (level) { 0 -> Color.Transparent; 1 -> color.copy(alpha = 0.45f); else -> color },
                if (level == 3) RoundedCornerShape(2.dp) else CircleShape,
            )
    )
}

@Composable
private fun SectionTitle(text: String) = Text(
    text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
)

// --- actions -----------------------------------------------------------------------------------

private fun LazyListScope.actions(ctx: SheetContext) {
    item { SectionTitle("Attacks") }
    if (ctx.c.attacks.isEmpty()) item { Muted("No weapon attacks. Equip a weapon in Archivist.") }
    items(ctx.c.attacks) { (name, toHit) ->
        val weapon = ctx.d?.items?.values?.firstOrNull { it.name.equals(name, true) && it.damageDice != null }
        val damage = damageFor(ctx, name, weapon)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold)
                    val meta = listOfNotNull(
                        weapon?.category,
                        weapon?.range,
                        weapon?.properties?.takeIf { it.isNotEmpty() }?.joinToString(", "),
                        weapon?.mastery?.takeIf { it.isNotEmpty() }?.let { "Mastery: ${it.joinToString()}" },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) Muted(meta)
                }
                FilledTonalButton(onClick = { ctx.session.rollTest("$name to hit", toHit) },
                    contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Hit ${Dice.signed(toHit)}") }
                Spacer(Modifier.width(4.dp))
                damage?.let { (expr, type) ->
                    OutlinedButton(onClick = { ctx.session.rollExpression("$name damage", expr) },
                        contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Text(expr + (type?.let { " ${it.take(5)}." } ?: ""), maxLines = 1)
                    }
                }
            }
        }
    }
    val bonusSpells = ctx.d?.spells?.values?.filter { it.castingTime.contains("bonus", true) || it.castingTime.contains("reaction", true) }
    if (!bonusSpells.isNullOrEmpty()) {
        item { SectionTitle("Bonus actions and reactions (spells)") }
        items(bonusSpells) { sp -> Muted("${sp.name} · ${sp.castingTime}${if (sp.level > 0) " · level ${sp.level}" else ""}") }
    }
    item {
        SectionTitle("Quick rolls")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ctx.c.initiative?.let { OutlinedButton(onClick = { ctx.session.rollTest("Initiative", it) }) { Text("Initiative ${Dice.signed(it)}") } }
            if (ctx.sheet.hp == 0) OutlinedButton(onClick = { ctx.session.rollTest("Death save", 0) }) { Text("Death save") }
        }
    }
}

/** Weapon damage: its die plus Str (Dex for finesse if higher, Dex for ranged). Unarmed: 1 + Str. */
private fun damageFor(ctx: SheetContext, name: String, weapon: ItemInfo?): Pair<String, String?>? {
    if (name.equals("Unarmed Strike", true)) {
        val total = 1 + ctx.mod("STR")
        return "${maxOf(total, 1)}" to "bludgeoning"
    }
    val dice = weapon?.damageDice ?: return null
    val ranged = weapon.category?.contains("ranged", true) == true
    val finesse = weapon.properties.any { it.equals("Finesse", true) }
    val mod = when {
        ranged -> ctx.mod("DEX")
        finesse -> maxOf(ctx.mod("STR"), ctx.mod("DEX"))
        else -> ctx.mod("STR")
    }
    return (dice + if (mod != 0) Dice.signed(mod) else "") to weapon.damageType
}

@Composable
private fun Muted(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

// --- spells ------------------------------------------------------------------------------------

private fun LazyListScope.spells(ctx: SheetContext) {
    val s = ctx.state
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ctx.c.spellSaveDc?.let { Stat("Save DC", "$it") }
            ctx.c.spellAttack?.let { a -> Stat("Spell atk", Dice.signed(a)) { ctx.session.rollTest("Spell attack", a) } }
            Spacer(Modifier.width(6.dp))
            Column {
                s.slotTotals.toSortedMap().forEach { (level, total) ->
                    val used = (ctx.sheet.slotsUsed[level] ?: 0).coerceAtMost(total)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("L$level ", fontSize = 12.sp)
                        repeat(total) { i ->
                            val free = i < total - used
                            Box(Modifier.padding(1.dp).size(11.dp)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .background(if (free) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape))
                        }
                    }
                }
            }
        }
    }
    val rows = ctx.sheet.spells.map { row -> row to ctx.d?.spells?.get(CompendiumRepository.slugOf(row.slug)) }
    if (rows.isEmpty()) { item { Muted("No spells.") }; return }
    val grouped = rows.groupBy { it.second?.level ?: -1 }.toSortedMap()
    for ((level, list) in grouped) {
        item { SectionTitle(when (level) { -1 -> "Spells"; 0 -> "Cantrips"; else -> "Level $level" }) }
        items(list) { (row, info) -> SpellCard(ctx, row.name, row.prepared || row.alwaysPrepared, row.alwaysPrepared, info) }
    }
}

@Composable
private fun SpellCard(ctx: SheetContext, fallbackName: String, prepared: Boolean, always: Boolean, info: SpellInfo?) {
    var open by rememberSaveable(info?.slug ?: fallbackName) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().clickable { open = !open },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(info?.name ?: fallbackName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (info?.concentration == true) Badge("C", MaterialTheme.colorScheme.primary)
                if (info?.ritual == true) { Spacer(Modifier.width(4.dp)); Badge("R", MaterialTheme.colorScheme.tertiary) }
                Spacer(Modifier.width(6.dp))
                Text(
                    when { always -> "Always"; prepared -> "Prepared"; info?.level == 0 -> ""; else -> "Not prepared" },
                    fontSize = 11.sp,
                    color = if (prepared) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            info?.let { sp ->
                Muted(listOf(sp.castingTime, sp.range, sp.components, sp.duration).filter(String::isNotBlank).joinToString(" · "))
                if (open) {
                    Spacer(Modifier.height(4.dp))
                    if (sp.school.isNotBlank()) Muted(sp.school + if (sp.level == 0) " cantrip" else " · level ${sp.level}")
                    MarkdownText(sp.description, Modifier.padding(top = 4.dp))
                    if (sp.higherLevels.isNotBlank()) {
                        Text(inline("**At higher levels.** ${sp.higherLevels}"), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                        sp.damageRoll?.let { roll ->
                            FilledTonalButton(onClick = { ctx.session.rollExpression("${sp.name}", roll) }) {
                                Text("$roll ${sp.damageTypes.joinToString("/")}".trim())
                            }
                        }
                        sp.save?.let { save -> Muted("$save save, DC ${ctx.c.spellSaveDc ?: "–"}") }
                    }
                }
            }
        }
    }
}

// --- inventory ---------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.inventory(ctx: SheetContext) {
    @Suppress("UNCHECKED_CAST")
    val equipment = ctx.state.character?.pc?.get("equipment") as? List<Map<String, Any?>> ?: emptyList()
    item {
        SectionTitle("Coins")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ctx.sheet.gold.forEach { (coin, n) -> Stat(coin.uppercase(), "$n") }
        }
    }
    val rows = equipment.map { e ->
        val slug = CompendiumRepository.slugOf(e["item"] as? String)
        Triple(e, slug?.let { ctx.d?.items?.get(it) }, slug)
    }
    item {
        val weight = rows.sumOf { (e, info, _) -> (info?.weight ?: 0.0) * ((e["qty"] as? Number)?.toInt() ?: 1) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Equipment")
            Spacer(Modifier.weight(1f))
            if (weight > 0) Muted("${"%.1f".format(weight)} lb")
        }
    }
    if (rows.isEmpty()) item { Muted("Nothing carried.") }
    items(rows) { (e, info, slug) ->
        var open by rememberSaveable(slug ?: e["item"].toString()) { mutableStateOf(false) }
        val name = (e["overrides"] as? Map<*, *>)?.get("name")?.toString()
            ?: info?.name ?: slug?.let(Sheet::prettySlug) ?: e["item"].toString()
        val qty = (e["qty"] as? Number)?.toInt() ?: 1
        val equipped = e["equipped"] == true
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                .clickable { open = !open }.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(if (equipped) MaterialTheme.colorScheme.tertiary else Color.Transparent, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.tertiary, CircleShape))
                Text("  $name" + if (qty > 1) " ×$qty" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (e["attuned"] == true) Badge("Attuned", MaterialTheme.colorScheme.primary)
                info?.weight?.let { Muted("  ${it * qty} lb") }
            }
            if (open && info != null) {
                val meta = listOfNotNull(
                    info.armorClass?.let { "AC $it" },
                    info.damageDice?.let { "${it} ${info.damageType.orEmpty()}" },
                    info.category, info.range,
                    info.properties.takeIf { it.isNotEmpty() }?.joinToString(", "),
                ).joinToString(" · ")
                if (meta.isNotBlank()) Muted(meta)
                if (info.description.isNotBlank()) MarkdownText(info.description, Modifier.padding(top = 4.dp))
            }
            (e["notes"] as? String)?.takeIf { open && it.isNotBlank() }?.let { Muted("Note: $it") }
        }
    }
}

// --- features and notes ------------------------------------------------------------------------

private fun LazyListScope.features(ctx: SheetContext) {
    val d = ctx.d
    if (d == null) {
        item { Muted(if (ctx.state.detailsLoading) "Reading species, background and class features…" else "No features loaded.") }
        return
    }
    d.features.groupBy { it.source }.forEach { (source, list) ->
        item { SectionTitle(source) }
        items(list) { f ->
            var open by rememberSaveable(source + f.name) { mutableStateOf(false) }
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                    .clickable { open = !open }.padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(f.name, fontWeight = FontWeight.SemiBold)
                if (open) MarkdownText(f.description, Modifier.padding(top = 4.dp))
                else Text(f.description.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().replace("**", ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun LazyListScope.notes(ctx: SheetContext) {
    val notes = ctx.state.character?.pc?.get("notes") as? String
    item {
        if (notes.isNullOrBlank()) Muted("No notes. Add them in Archivist's Notes tab.")
        else MarkdownText(notes, Modifier.padding(4.dp))
    }
}

// --- roll toast --------------------------------------------------------------------------------

@Composable
private fun RollToast(roll: Roll?, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(roll?.time) {
        if (roll == null) return@LaunchedEffect
        visible = true
        delay(4000)
        visible = false
    }
    AnimatedVisibility(visible && roll != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        roll ?: return@AnimatedVisibility
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            elevation = CardDefaults.cardElevation(6.dp),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(max = 220.dp)) {
                    Text(roll.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(roll.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Spacer(Modifier.width(12.dp))
                Text("${roll.total}", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    color = when { roll.isCrit -> Crit; roll.isFumble -> Fumble; else -> MaterialTheme.colorScheme.primary })
            }
        }
    }
}

