package dev.luniko.thorsheet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.luniko.thorsheet.data.Edits
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.dice.Advantage
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PanelScreen(vm: Session, openSignIn: (android.net.Uri) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (!s.signedIn) SignIn(vm, openSignIn) else Signed(vm, s)
            s.message?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    action = { TextButton(onClick = vm::dismissMessage) { Text("OK") } },
                ) { Text(msg, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun SignIn(vm: Session, open: (android.net.Uri) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("ThorSheet", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(
            "The panel reads and saves your Archivist characters. Sign in once; the top screen uses its own web login.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = { scope.launch { vm.signInUri()?.let(open) } }) { Text("Sign in to Archivist") }
    }
}

private val TABS = listOf("Vitals", "Roll", "Spells", "Log")

@Composable
private fun Signed(vm: Session, s: PanelState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Header(vm, s)
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
            TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        s.rolls.firstOrNull()?.let { LastRoll(it) }
        val sheet = s.sheet
        if (sheet == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (s.busy) CircularProgressIndicator() else Text("No character loaded")
            }
            return
        }
        when (tab) {
            0 -> VitalsTab(vm, s, sheet)
            1 -> RollTab(vm, s)
            2 -> SpellsTab(vm, s, sheet)
            else -> LogTab(vm, s)
        }
    }
}

@Composable
private fun Header(vm: Session, s: PanelState) {
    var pick by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(Modifier.clickable { pick = true }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.character?.name ?: "Choose a character",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(Icons.Filled.ArrowDropDown, null)
            }
            DropdownMenu(expanded = pick, onDismissRequest = { pick = false }) {
                s.characters.forEach { c ->
                    DropdownMenuItem(text = { Text(c.name) }, onClick = { pick = false; vm.select(c.id) })
                }
            }
        }
        when {
            s.saving -> Status("Saving…")
            s.pendingEdits > 0 -> Status("Unsaved", onClick = vm::flushNow)
            s.busy -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Open Archivist in the browser") }, onClick = {
                    menu = false
                    val url = s.character?.appUrl ?: "https://app.archivist.gg/"
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Sign out of the panel") }, onClick = { menu = false; vm.signOut() })
            }
        }
    }
}

@Composable
private fun Status(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

@Composable
private fun LastRoll(r: Roll) {
    val color = when {
        r.isCrit -> Crit
        r.isFumble -> Fumble
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text("${r.total}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

// --- Vitals ------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VitalsTab(vm: Session, s: PanelState, sheet: Sheet) {
    val c = s.character!!.computed
    var amount by rememberSaveable { mutableStateOf("") }

    val hpCap = if (sheet.hpMax > 0) sheet.hpMax else Int.MAX_VALUE
    fun setHp(current: Int, temp: Int = sheet.tempHp) = vm.edit(Edits.hp(current.coerceIn(0, hpCap), temp))

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile("AC", c.armorClass?.toString() ?: "–", Modifier.weight(1f))
                Tile("Init", c.initiative?.let(Dice::signed) ?: "–", Modifier.weight(1f)) {
                    c.initiative?.let { vm.rollTest("Initiative", it) }
                }
                Tile("Speed", c.speed?.removeSuffix(" ft.")?.removeSuffix(" ft") ?: "–", Modifier.weight(1f))
                Tile("Pass. Perc.", c.passivePerception?.toString() ?: "–", Modifier.weight(1f))
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("HIT POINTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${sheet.hp}", fontSize = 48.sp, fontWeight = FontWeight.Bold,
                            color = if (sheet.hp * 2 <= sheet.hpMax) Fumble else MaterialTheme.colorScheme.onSurface)
                        Text(" / ${sheet.hpMax}", fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp))
                        if (sheet.tempHp > 0) Text("  +${sheet.tempHp} temp", color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(bottom = 10.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-5, -1, 1, 5).forEach { d ->
                            FilledTonalButton(onClick = { setHp(sheet.hp + d) }, modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(0.dp)) { Text(Dice.signed(d)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = amount, onValueChange = { v -> amount = v.filter(Char::isDigit).take(3) },
                            label = { Text("Amt") }, singleLine = true, modifier = Modifier.width(76.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        Button(onClick = {
                            val n = amount.toIntOrNull() ?: return@Button
                            val fromTemp = minOf(n, sheet.tempHp)
                            setHp(sheet.hp - (n - fromTemp), sheet.tempHp - fromTemp)
                            amount = ""
                        }, modifier = Modifier.weight(1.3f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Damage", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = {
                            val n = amount.toIntOrNull() ?: return@OutlinedButton
                            setHp(minOf(sheet.hpMax, sheet.hp + n)); amount = ""
                        }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Heal", maxLines = 1) }
                        OutlinedButton(onClick = {
                            val n = amount.toIntOrNull() ?: return@OutlinedButton
                            setHp(sheet.hp, maxOf(sheet.tempHp, n)); amount = ""
                        }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("Temp") }
                    }
                }
            }
        }
        if (sheet.hp == 0) item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text("DEATH SAVES", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Successes", Modifier.width(90.dp))
                        Pips(3, sheet.deathSuccesses, Crit) { vm.edit(Edits.deathSaves(it, sheet.deathFailures)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Failures", Modifier.width(90.dp))
                        Pips(3, sheet.deathFailures, Fumble) { vm.edit(Edits.deathSaves(sheet.deathSuccesses, it)) }
                    }
                    TextButton(onClick = { vm.rollTest("Death save", 0) }) { Text("Roll death save") }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper("Inspiration", sheet.inspiration, 0..9, Modifier.weight(1f)) { vm.edit(Edits.inspiration(it)) }
                Stepper("Exhaustion", sheet.exhaustion, 0..6, Modifier.weight(1f)) { vm.edit(Edits.exhaustion(it)) }
            }
        }
        item {
            Text("CONDITIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Sheet.CONDITIONS.forEach { cond ->
                    val on = sheet.conditions.any { it.equals(cond, ignoreCase = true) }
                    FilterChip(selected = on, onClick = { vm.edit(Edits.setCondition(cond, !on)) },
                        label = { Text(cond.replaceFirstChar { it.uppercase() }) })
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, modifier: Modifier, onChange: (Int) -> Unit) {
    Row(
        modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { if (value > range.first) onChange(value - 1) }) { Text("−", fontSize = 20.sp) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { if (value < range.last) onChange(value + 1) }) { Text("+", fontSize = 20.sp) }
    }
}

/** Tapping pip i fills up to i, or empties down to i if it was already filled. */
@Composable
private fun Pips(count: Int, filled: Int, color: Color, onSet: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { i ->
            val on = i < filled
            Box(
                Modifier.size(30.dp)
                    .background(if (on) color else Color.Transparent, CircleShape)
                    .border(2.dp, color, CircleShape)
                    .clickable { onSet(if (on) i else i + 1) }
            )
        }
    }
}

// --- Roll --------------------------------------------------------------------------------------

private val ABILITIES = listOf("STR", "DEX", "CON", "INT", "WIS", "CHA")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RollTab(vm: Session, s: PanelState) {
    val c = s.character!!.computed
    var expr by rememberSaveable { mutableStateOf("") }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Advantage.DISADVANTAGE to "Disadv.", Advantage.NORMAL to "Normal", Advantage.ADVANTAGE to "Adv.")
                    .forEachIndexed { i, (a, label) ->
                        SegmentedButton(
                            selected = s.advantage == a, onClick = { vm.setAdvantage(a) },
                            shape = SegmentedButtonDefaults.itemShape(i, 3),
                        ) { Text(label) }
                    }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(4, 6, 8, 10, 12, 20, 100).forEach { d ->
                    FilledTonalButton(onClick = {
                        if (d == 20) vm.rollTest("d20", 0) else vm.rollExpression("d$d", "1d$d")
                    }) { Text("d$d") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(expr, { expr = it }, label = { Text("e.g. 2d6+3") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { if (expr.isNotBlank()) vm.rollExpression(expr, expr) }) { Text("Roll") }
            }
        }
        if (c.attacks.isNotEmpty()) {
            item { Section("Attacks") }
            items(c.attacks) { (name, bonus) -> RollRow(name, bonus) { vm.rollTest("$name to hit", bonus) } }
        }
        if (c.saves.isNotEmpty()) item {
            Section("Saving throws")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ABILITIES.forEach { a ->
                    val b = c.saves[a] ?: return@forEach
                    OutlinedButton(onClick = { vm.rollTest("$a save", b) }) { Text("$a ${Dice.signed(b)}") }
                }
            }
        }
        if (c.abilities.isNotEmpty()) item {
            Section("Ability checks")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ABILITIES.forEach { a ->
                    val score = c.abilities[a] ?: return@forEach
                    val mod = Math.floorDiv(score - 10, 2)
                    OutlinedButton(onClick = { vm.rollTest("$a check", mod) }) { Text("$a ${Dice.signed(mod)}") }
                }
            }
        }
        if (c.skills.isNotEmpty()) {
            item { Section("Skills") }
            items(c.skills.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { (name, b) ->
                        RollRow(name, b, Modifier.weight(1f)) { vm.rollTest(name, b) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) = Text(
    title.uppercase(), style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
)

@Composable
private fun RollRow(name: String, bonus: Int, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Row(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(Dice.signed(bonus), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

// --- Spells ------------------------------------------------------------------------------------

@Composable
private fun SpellsTab(vm: Session, s: PanelState, sheet: Sheet) {
    val c = s.character!!.computed
    var editSlots by remember { mutableStateOf(false) }
    var preparedOnly by rememberSaveable { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile("Save DC", c.spellSaveDc?.toString() ?: "–", Modifier.weight(1f))
                Tile("Spell attack", c.spellAttack?.let(Dice::signed) ?: "–", Modifier.weight(1f)) {
                    c.spellAttack?.let { vm.rollTest("Spell attack", it) }
                }
            }
        }
        sheet.concentration?.let { conc ->
            item {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Psychology, null, tint = MaterialTheme.colorScheme.primary)
                    Text("  Concentrating: ${Sheet.prettySlug(conc)}", Modifier.weight(1f))
                    TextButton(onClick = { vm.edit(Edits.endConcentration()) }) { Text("End") }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Section("Spell slots")
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { editSlots = true }) { Icon(Icons.Filled.Edit, "Set slot counts") }
            }
            if (s.slotTotals.isEmpty()) {
                Text(if (s.detailsLoading) "Reading the class's slot table…" else "No spell slots. Tap the pencil to set them by hand.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(s.slotTotals.entries.sortedBy { it.key }.toList()) { (level, total) ->
            val used = (sheet.slotsUsed[level] ?: 0).coerceAtMost(total)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Level $level", Modifier.width(80.dp))
                // Filled pip = slot still available.
                Pips(total, total - used, MaterialTheme.colorScheme.primary) { available ->
                    vm.edit(Edits.slotUsed(level, total - available, total))
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Section("Spells")
                Spacer(Modifier.weight(1f))
                Text("Prepared only", style = MaterialTheme.typography.labelMedium)
                Switch(checked = preparedOnly, onCheckedChange = { preparedOnly = it }, modifier = Modifier.padding(start = 6.dp))
            }
        }
        items(sheet.spells.filter { !preparedOnly || it.prepared || it.alwaysPrepared }) { sp ->
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = sp.prepared || sp.alwaysPrepared,
                    enabled = !sp.alwaysPrepared,
                    onCheckedChange = { vm.edit(Edits.setPrepared(sp.slug, it)) },
                )
                val info = s.details?.spells?.get(dev.luniko.thorsheet.data.CompendiumRepository.slugOf(sp.slug))
                Column(Modifier.weight(1f)) {
                    Text(info?.name ?: sp.name)
                    info?.let {
                        Text(
                            listOf(if (it.level == 0) "Cantrip" else "Level ${it.level}", it.castingTime, it.range)
                                .filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (info == null || info.concentration) {
                    TextButton(onClick = { vm.edit(Edits.concentrate(sp.slug)) }) { Text("Conc.") }
                }
            }
        }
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
                    Stepper("Level $level", current[level] ?: 0, 0..9, Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        onSet(level, it)
                    }
                }
            }
        },
    )
}

// --- Log ---------------------------------------------------------------------------------------

private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

@Composable
private fun LogTab(vm: Session, s: PanelState) {
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Section("Rolls this session")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = vm::clearRolls, enabled = s.rolls.isNotEmpty()) { Text("Clear") }
            }
        }
        items(s.rolls) { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(timeFormat.format(Date(r.time)), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.label)
                    Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${r.total}", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = if (r.isCrit) Crit else if (r.isFumble) Fumble else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
