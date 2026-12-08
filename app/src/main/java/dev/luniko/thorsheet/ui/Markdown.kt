package dev.luniko.thorsheet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Just enough Markdown for Archivist notes and rules text: headings, bullets, **bold**, *italic*. */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = text.replace("\r\n", "\n").split(Regex("\n\\s*\n")).map { it.trim('\n') }.filter { it.isNotBlank() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            val lines = block.lines()
            when {
                block.startsWith("#") -> Text(
                    inline(block.trimStart('#').trim()),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                lines.all { it.trimStart().startsWith("- ") || it.trimStart().startsWith("* ") } -> Column {
                    lines.forEach { l ->
                        Row {
                            Text("•  ", style = MaterialTheme.typography.bodyMedium)
                            Text(inline(l.trimStart().drop(2)), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                else -> {
                    // A heading line followed by text in the same block.
                    val first = lines.first()
                    if (first.startsWith("#") && lines.size > 1) {
                        Text(inline(first.trimStart('#').trim()), style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Text(inline(lines.drop(1).joinToString("\n")), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 2.dp))
                    } else {
                        Text(inline(block), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private val INLINE = Regex("""\*\*(.+?)\*\*|\*(.+?)\*|\[\[([^\]|]+)(?:\|([^\]]+))?]]""")

fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in INLINE.findAll(s)) {
        append(s.substring(at, m.range.first))
        when {
            m.groupValues[1].isNotEmpty() -> pushStyle(SpanStyle(fontWeight = FontWeight.Bold)).also { append(m.groupValues[1]); pop() }
            m.groupValues[2].isNotEmpty() -> pushStyle(SpanStyle(fontStyle = FontStyle.Italic)).also { append(m.groupValues[2]); pop() }
            else -> append(m.groupValues[4].ifEmpty { dev.luniko.thorsheet.data.Sheet.prettySlug(m.groupValues[3]) })
        }
        at = m.range.last + 1
    }
    append(s.substring(at))
}
