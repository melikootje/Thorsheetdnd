package dev.luniko.thorsheet.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.luniko.thorsheet.data.CompendiumRepository
import dev.luniko.thorsheet.data.Edits
import dev.luniko.thorsheet.data.Rules
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Page(val label: String, val icon: ImageVector) {
    ROLL("Roll", Icons.Filled.Casino),
    HP("HP", Icons.Filled.Favorite),
    SPELLS("Spells", Icons.Filled.AutoAwesome),
    STATUS("Status", Icons.Filled.Shield),
    LOG("Log", Icons.Filled.History),
}

@Composable
fun PanelScreen(vm: Session, openSignIn: (Uri) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (!s.signedIn) SignIn(vm, openSignIn) else Signed(vm, s)
            s.message?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                    action = { TextButton(onClick = vm::dismissMessage) { Text("OK") } },
                ) { Text(msg, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun SignIn(vm: Session, open: (Uri) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("ThorSheet", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text("Sign in once; both screens share it.", textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Button(onClick = { scope.launch { vm.signInUri()?.let(open) } }) { Text("Sign in to Archivist") }
    }
}

@Composable
private fun Signed(vm: Session, s: PanelState) {
    var page by rememberSaveable { mutableStateOf(Page.ROLL.name) }
    val current = Page.valueOf(page)
    Column(Modifier.fillMaxSize()) {
        TopStrip(vm, s)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val sheet = s.sheet
            if (sheet == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (s.busy) CircularProgressIndicator() else Text("No character loaded")
                }
            } else when (current) {
                Page.ROLL -> RollPage(vm, s)
                Page.HP -> HpPage(vm, sheet)
                Page.SPELLS -> SpellsPage(vm, s, sheet)
                Page.STATUS -> StatusPage(vm, sheet)
                Page.LOG -> LogPage(vm, s)
            }
        }
        BottomNav(current) { page = it.name }
    }
}

// --- chrome ------------------------------------------------------------------------------------

@Composable
private fun TopStrip(vm: Session, s: PanelState) {
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().height(38.dp).background(MaterialTheme.colorScheme.surface).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.character?.name ?: "ThorSheet", style = MaterialTheme.typography.titleSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        s.sheet?.let { sh ->
            Text("${sh.hp}/${sh.hpMax}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (sh.hp * 2 <= sh.hpMax) Fumble else MaterialTheme.colorScheme.onSurface)
            Text(" HP", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            s.saving -> Text("  saving…", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            s.pendingEdits > 0 -> Text("  unsaved", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = vm::flushNow))
            s.busy -> CircularProgressIndicator(Modifier.padding(start = 8.dp).size(14.dp), strokeWidth = 2.dp)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                s.characters.forEach { c ->
                    DropdownMenuItem(
                        text = { Text(c.name, fontWeight = if (c.id == s.selectedId) FontWeight.Bold else null) },
                        onClick = { menu = false; if (c.id != s.selectedId) vm.select(c.id) },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Refresh from Archivist") }, onClick = { menu = false; vm.refresh() })
                DropdownMenuItem(text = { Text("Open in Archivist") }, onClick = {
                    menu = false
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.character?.appUrl ?: "https://app.archivist.gg/"))) }
                })
                DropdownMenuItem(text = { Text("Sign out") }, onClick = { menu = false; vm.signOut() })
            }
        }
    }
}

@Composable
private fun BottomNav(current: Page, onSelect: (Page) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(54.dp).background(MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Page.entries.forEach { p ->
            val on = p == current
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(p) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                        RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 3.dp),
                ) {
                    Icon(p.icon, p.label, Modifier.size(20.dp),
                        tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(p.label, fontSize = 11.sp,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// --- Roll --------------------------------------------------------------------------------------

private enum class RollMode(val label: String) { DICE("Dice"), ATTACKS("Attacks"), SAVES("Saves"), CHECKS("Checks"), SKILLS("Skills") }

@Composable
private fun RollPage(vm: Session, s: PanelState) {
    var mode by rememberSaveable { mutableStateOf(RollMode.DICE.name) }
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
        DiceTray(
            s.rolls.firstOrNull(), s.advantage, vm::setAdvantage, vm::reroll,
            Modifier.fillMaxWidth().height(124.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RollMode.entries.forEach { m ->
                val on = mode == m.name
                Text(
                    m.label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                            RoundedCornerShape(50))
                        .clickable { mode = m.name }
                        .padding(vertical = 6.dp),
                )
            }
        }
        Box(Modifier.weight(1f)) {
            when (RollMode.valueOf(mode)) {
                RollMode.DICE -> DiceBuilder(vm)
                RollMode.ATTACKS -> Attacks(vm, s)
                RollMode.SAVES -> AbilityGrid(vm, s, saves = true)
                RollMode.CHECKS -> AbilityGrid(vm, s, saves = false)
                RollMode.SKILLS -> Skills(vm, s)
            }
        }
    }
}

@Composable
private fun DiceBuilder(vm: Session) {
    var pool by remember { mutableStateOf(mapOf<Int, Int>()) }
    var modifier by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        // 4 + 3 grid of real dice shapes, plus the modifier in the last slot.
        listOf(Dice.TRAY.take(4), Dice.TRAY.drop(4)).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { sides ->
                    DieButton(
                        sides, pool[sides] ?: 0,
                        onAdd = { pool = pool + (sides to ((pool[sides] ?: 0) + 1).coerceAtMost(20)) },
                        onRemove = { pool = pool + (sides to ((pool[sides] ?: 0) - 1).coerceAtLeast(0)) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 3) {
                    Column(
                        Modifier.weight(1f).height(70.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp)),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(Dice.signed(modifier), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Row {
                            Text("−", fontSize = 22.sp, modifier = Modifier.clickable { modifier-- }.padding(horizontal = 10.dp))
                            Text("+", fontSize = 22.sp, modifier = Modifier.clickable { modifier++ }.padding(horizontal = 10.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        val empty = pool.values.none { it > 0 }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (empty) "Tap a die · hold to remove" else Dice.notation(pool, modifier),
                fontSize = if (empty) 12.sp else 16.sp, fontWeight = if (empty) FontWeight.Normal else FontWeight.SemiBold,
                color = if (empty) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (!empty || modifier != 0) {
                IconButton(onClick = { pool = emptyMap(); modifier = 0 }) { Icon(Icons.Filled.Close, "Clear") }
            }
            Button(
                onClick = { vm.rollPool(if (empty) mapOf(20 to 1) else pool, modifier) },
                contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
            ) { Text(if (empty) "Roll d20" else "Roll", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Attacks(vm: Session, s: PanelState) {
    val c = s.character!!.computed
    val last = s.rolls.firstOrNull()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (c.attacks.isEmpty()) item { Muted("No weapon attacks on this sheet.") }
        items(c.attacks) { (name, toHit) ->
            val damage = Rules.weaponDamage(c, s.details, name)
            val crit = last?.isCrit == true && last.label.startsWith("$name to hit")
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FilledTonalButton(onClick = { vm.rollTest("$name to hit", toHit) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("Hit ${Dice.signed(toHit)}", fontWeight = FontWeight.Bold)
                }
                damage?.let { (expr, type) ->
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { vm.rollExpression("$name damage", expr, critical = crit) },
                        colors = if (crit) ButtonDefaults.buttonColors(containerColor = Crit) else ButtonDefaults.buttonColors(),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (crit) "CRIT $expr" else expr, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            type?.let { Text(it, fontSize = 9.sp) }
                        }
                    }
                }
            }
        }
        item { Muted("After a natural 20, the damage button turns green and doubles the dice.") }
    }
}

@Composable
private fun AbilityGrid(vm: Session, s: PanelState, saves: Boolean) {
    val c = s.character!!.computed
    val profSaves = s.details?.saveProficiencies.orEmpty()
    LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(Rules.ABILITIES) { a ->
            val bonus = if (saves) c.saves[a] ?: Rules.mod(c, a) else Rules.mod(c, a)
            val label = Rules.ABILITY_NAMES.getValue(a)
            Column(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                    .clickable { vm.rollTest(if (saves) "$label save" else "$label check", bonus) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (saves && a in profSaves) Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    Text(" $a", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Dice.signed(bonus), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (!saves) Text("${c.abilities[a] ?: "–"}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(span = { GridItemSpan(3) }) {
            c.initiative?.let { init ->
                OutlinedButton(onClick = { vm.rollTest("Initiative", init) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Initiative ${Dice.signed(init)}")
                }
            }
        }
    }
}

@Composable
private fun Skills(vm: Session, s: PanelState) {
    val c = s.character!!.computed
    LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(c.skills) { (name, bonus) ->
            Row(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
                    .clickable { vm.rollTest(name, bonus) }.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Dice.signed(bonus), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// --- HP ----------------------------------------------------------------------------------------

@Composable
private fun HpPage(vm: Session, sheet: Sheet) {
    var amount by rememberSaveable { mutableStateOf("") }
    val cap = if (sheet.hpMax > 0) sheet.hpMax else Int.MAX_VALUE
    fun set(current: Int, temp: Int = sheet.tempHp) = vm.edit(Edits.hp(current.coerceIn(0, cap), temp))
    val n = amount.toIntOrNull()

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${sheet.hp}", fontSize = 44.sp, fontWeight = FontWeight.Bold,
                color = if (sheet.hp * 2 <= sheet.hpMax) Fumble else MaterialTheme.colorScheme.onSurface)
            Text(" / ${sheet.hpMax}", fontSize = 20.sp, modifier = Modifier.padding(bottom = 7.dp))
            Spacer(Modifier.weight(1f))
            if (sheet.tempHp > 0) Text("+${sheet.tempHp} temp", color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 9.dp))
        }
        HpBar(sheet)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.weight(1f)) {
            Column(Modifier.weight(1.5f).fillMaxHeight()) {
                Text(
                    amount.ifEmpty { "0" }, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
                    color = if (amount.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                )
                Spacer(Modifier.height(6.dp))
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "⌫")).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { k ->
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
                                    .clickable {
                                        amount = when (k) {
                                            "C" -> ""
                                            "⌫" -> amount.dropLast(1)
                                            else -> (amount + k).trimStart('0').take(3)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (k == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, "Delete", Modifier.size(18.dp))
                                else Text(k, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HpAction("Damage", Fumble, n != null, Modifier.weight(1.3f)) {
                    val v = n ?: return@HpAction
                    val fromTemp = minOf(v, sheet.tempHp)
                    set(sheet.hp - (v - fromTemp), sheet.tempHp - fromTemp); amount = ""
                }
                HpAction("Heal", Crit, n != null, Modifier.weight(1f)) {
                    val v = n ?: return@HpAction
                    set(sheet.hp + v); amount = ""
                }
                HpAction("Temp HP", MaterialTheme.colorScheme.tertiary, n != null, Modifier.weight(0.8f), outlined = true) {
                    val v = n ?: return@HpAction
                    set(sheet.hp, maxOf(sheet.tempHp, v)); amount = ""
                }
            }
        }
    }
}

@Composable
private fun HpBar(sheet: Sheet) {
    val frac = if (sheet.hpMax > 0) sheet.hp.toFloat() / sheet.hpMax else 0f
    val tempFrac = if (sheet.hpMax > 0) (sheet.tempHp.toFloat() / sheet.hpMax).coerceAtMost(1f) else 0f
    Box(Modifier.fillMaxWidth().height(10.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).fillMaxHeight()
            .background(if (frac <= 0.5f) Fumble else Crit, RoundedCornerShape(50)))
        if (tempFrac > 0f) Box(Modifier.align(Alignment.CenterEnd).fillMaxWidth(tempFrac).fillMaxHeight()
            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f), RoundedCornerShape(50)))
    }
}

@Composable
private fun HpAction(label: String, color: Color, enabled: Boolean, modifier: Modifier, outlined: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth()
            .background(if (outlined) Color.Transparent else color.copy(alpha = if (enabled) 1f else 0.35f), RoundedCornerShape(12.dp))
            .border(if (outlined) 1.5.dp else 0.dp, color, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            color = if (outlined) color else Color(0xFF1A1714).copy(alpha = if (enabled) 1f else 0.6f))
    }
}

// --- Spells ------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpellsPage(vm: Session, s: PanelState, sheet: Sheet) {
    val c = s.character!!.computed
    var editSlots by remember { mutableStateOf(false) }
    var preparedOnly by rememberSaveable { mutableStateOf(true) }
    LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DC ${c.spellSaveDc ?: "–"}", fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                c.spellAttack?.let { a ->
                    Text("Attack ${Dice.signed(a)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { vm.rollTest("Spell attack", a) })
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { editSlots = true }, Modifier.size(32.dp)) { Icon(Icons.Filled.Edit, "Slot counts", Modifier.size(18.dp)) }
            }
        }
        // Slots: filled = free. Tap a slot to spend or restore it.
        items(s.slotTotals.toSortedMap().toList()) { (level, total) ->
            val used = (sheet.slotsUsed[level] ?: 0).coerceAtMost(total)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Level $level", Modifier.width(64.dp), fontSize = 13.sp)
                repeat(total) { i ->
                    val free = i < total - used
                    Box(
                        Modifier.padding(end = 8.dp).size(28.dp)
                            .background(if (free) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .clickable { vm.edit(Edits.slotUsed(level, if (free) total - i else total - i - 1, total)) },
                    )
                }
                Text("${total - used}/$total", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (s.slotTotals.isEmpty()) item {
            Muted(if (s.detailsLoading) "Reading slot counts…" else "No spell slots. Tap the pencil to set them.")
        }
        sheet.concentration?.let { conc ->
            item {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Concentrating: ${Sheet.prettySlug(conc)}", Modifier.weight(1f), fontSize = 13.sp)
                    TextButton(onClick = { vm.edit(Edits.endConcentration()) }) { Text("End") }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SPELLS", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                FilterChip(selected = preparedOnly, onClick = { preparedOnly = !preparedOnly }, label = { Text("Prepared") })
            }
        }
        val rows = sheet.spells
            .map { it to s.details?.spells?.get(CompendiumRepository.slugOf(it.slug)) }
            .filter { (row, info) -> !preparedOnly || row.prepared || row.alwaysPrepared || info?.level == 0 }
            .sortedBy { it.second?.level ?: 99 }
        if (rows.isEmpty()) item { Muted(if (preparedOnly) "No prepared spells. Turn off the Prepared filter to see all." else "No spells.") }
        items(rows) { (row, info) ->
            val prepared = row.prepared || row.alwaysPrepared
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (!row.alwaysPrepared) vm.edit(Edits.setPrepared(row.slug, !row.prepared)) },
                    )
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(if (prepared) MaterialTheme.colorScheme.tertiary else Color.Transparent, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.tertiary, CircleShape))
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(info?.name ?: row.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    info?.let {
                        Text(
                            listOfNotNull(
                                if (it.level == 0) "Cantrip" else "L${it.level}", it.castingTime.ifBlank { null },
                                if (it.concentration) "Conc." else null, it.damageRoll,
                            ).joinToString(" · "),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        )
                    }
                }
                if (info != null && (info.level > 0 || info.damageRoll != null)) {
                    val canCast = info.level == 0 || Rules.slotToSpend(info.level, s.slotTotals, sheet.slotsUsed) != null
                    Button(onClick = { vm.cast(info) }, enabled = canCast, contentPadding = PaddingValues(horizontal = 14.dp)) {
                        Text(if (info.level == 0) "Roll" else "Cast", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Muted("Cast spends the lowest free slot, starts concentration and rolls damage. Hold a spell to (un)prepare it.") }
    }
    if (editSlots) SlotDialog(s.slotTotals, onSet = vm::setSlotTotal, onReset = vm::resetSlotTotals, onDone = { editSlots = false })
}

@Composable
private fun SlotDialog(current: Map<Int, Int>, onSet: (Int, Int) -> Unit, onReset: () -> Unit, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
        dismissButton = { TextButton(onClick = onReset) { Text("Use class table") } },
        title = { Text("Spell slots per level") },
        text = {
            LazyColumn {
                items((1..9).toList()) { level ->
                    Stepper("Level $level", current[level] ?: 0, 0..9, Modifier.fillMaxWidth().padding(vertical = 3.dp)) { onSet(level, it) }
                }
            }
        },
    )
}

// --- Status ------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusPage(vm: Session, sheet: Sheet) {
    var confirmRest by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (sheet.hp == 0) item {
            Column(Modifier.fillMaxWidth().background(Fumble.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(10.dp)) {
                Text("DEATH SAVES", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Fumble)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Successes", Modifier.width(84.dp), fontSize = 13.sp)
                    Pips(3, sheet.deathSuccesses, Crit) { vm.edit(Edits.deathSaves(it, sheet.deathFailures)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Failures", Modifier.width(84.dp), fontSize = 13.sp)
                    Pips(3, sheet.deathFailures, Fumble) { vm.edit(Edits.deathSaves(sheet.deathSuccesses, it)) }
                }
                TextButton(onClick = { vm.rollTest("Death save", 0) }) { Text("Roll death save") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper("Inspiration", sheet.inspiration, 0..9, Modifier.weight(1f)) { vm.edit(Edits.inspiration(it)) }
                Stepper("Exhaustion", sheet.exhaustion, 0..6, Modifier.weight(1f)) { vm.edit(Edits.exhaustion(it)) }
            }
        }
        item {
            Text("CONDITIONS", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Sheet.CONDITIONS.forEach { cond ->
                    val on = sheet.conditions.any { it.equals(cond, ignoreCase = true) }
                    Text(
                        cond.replaceFirstChar { it.uppercase() }, fontSize = 13.sp,
                        color = if (on) Color(0xFF1A1714) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .background(if (on) Fumble else MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(50))
                            .clickable { vm.edit(Edits.setCondition(cond, !on)) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        item {
            OutlinedButton(onClick = { confirmRest = true }, modifier = Modifier.fillMaxWidth()) { Text("Long rest") }
        }
    }
    if (confirmRest) AlertDialog(
        onDismissRequest = { confirmRest = false },
        title = { Text("Take a long rest?") },
        text = { Text("Restores HP and spell slots, clears temp HP and concentration, removes one exhaustion level and gives Hit Dice back.") },
        confirmButton = { TextButton(onClick = { confirmRest = false; vm.edit(Edits.longRest(sheet.hpMax)) }) { Text("Rest") } },
        dismissButton = { TextButton(onClick = { confirmRest = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, modifier: Modifier, onChange: (Int) -> Unit) {
    Row(
        modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp)).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { if (value > range.first) onChange(value - 1) }) { Text("−", fontSize = 22.sp) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { if (value < range.last) onChange(value + 1) }) { Text("+", fontSize = 22.sp) }
    }
}

@Composable
private fun Pips(count: Int, filled: Int, color: Color, onSet: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) { i ->
            val on = i < filled
            Box(Modifier.size(28.dp).background(if (on) color else Color.Transparent, CircleShape)
                .border(2.dp, color, CircleShape).clickable { onSet(if (on) i else i + 1) })
        }
    }
}

// --- Log ---------------------------------------------------------------------------------------

private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

@Composable
private fun LogPage(vm: Session, s: PanelState) {
    LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ROLLS THIS SESSION", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::clearRolls, enabled = s.rolls.isNotEmpty()) { Text("Clear") }
            }
        }
        if (s.rolls.isEmpty()) item { Muted("Nothing rolled yet.") }
        items(s.rolls) { r -> LogRow(r) }
    }
}

@Composable
private fun LogRow(r: Roll) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${timeFormat.format(Date(r.time))} · ${r.detail}", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${r.total}", fontSize = 22.sp, fontWeight = FontWeight.Bold,
            color = when { r.isCrit -> Crit; r.isFumble -> Fumble; else -> MaterialTheme.colorScheme.primary })
    }
}

@Composable
private fun Muted(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
