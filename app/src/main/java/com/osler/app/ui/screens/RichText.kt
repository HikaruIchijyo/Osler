package com.osler.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SafeRichText(text: String, modifier: Modifier = Modifier) {
    // Minimal safe Markdown/HTML rendering: strip dangerous tags/links/scripts, render basic blocks.
    val cleaned = remember(text) { sanitizeRichText(text) }
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cleaned.forEach { block ->
            when (block.type) {
                BlockType.HEADING -> Text(block.text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                BlockType.BULLET -> Row {
                    Text("• ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(block.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                BlockType.CODE -> Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                    Text(block.text, Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                }
                else -> Text(block.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        }
    }
}

private enum class BlockType { PARA, HEADING, BULLET, CODE }
private data class Block(val type: BlockType, val text: String)

private fun sanitizeRichText(raw: String): List<Block> {
    // Safe minimal Markdown/HTML rendering: strip scripts/styles/handlers/unsafe URLs, keep simple text.
    var s = raw.replace("\r\n", "\n").take(12000)
    s = s.replace(Regex("(?is)<script.*?>.*?</script>"), "")
    s = s.replace(Regex("(?is)<style.*?>.*?</style>"), "")
    s = s.replace(Regex("(?is)<iframe.*?>.*?</iframe>"), "")
    s = s.replace(Regex("(?i)\\son\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)"), "")
    s = s.replace(Regex("(?i)(href|src)\\s*=\\s*(\"|')\\s*(javascript:|data:|file:|content:)[^\"]*(\"|')"), "$1=\"#\"")
    s = s.replace(Regex("(?is)<br\\s*/?>"), "\n")
    s = s.replace(Regex("(?is)</p>"), "\n\n")
    s = s.replace(Regex("(?is)<li[^>]*>"), "\n- ")
    s = s.replace(Regex("(?is)</li>"), "")
    s = s.replace(Regex("(?is)<h[1-6][^>]*>"), "\n## ")
    s = s.replace(Regex("(?is)</h[1-6]>"), "\n")
    s = s.replace(Regex("(?is)<(strong|b)>"), "**").replace(Regex("(?is)</(strong|b)>"), "**")
    s = s.replace(Regex("(?is)<(em|i)>"), "*").replace(Regex("(?is)</(em|i)>"), "*")
    s = s.replace(Regex("(?is)<pre><code[^>]*>"), "\n```\n").replace(Regex("(?is)</code></pre>"), "\n```\n")
    s = s.replace(Regex("(?is)<code[^>]*>"), "`").replace(Regex("(?is)</code>"), "`")
    s = s.replace(Regex("(?is)<[^>]+>"), "")
    s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
    val lines = s.lines()
    val out = mutableListOf<Block>()
    val codeBuf = StringBuilder()
    var inCode = false
    for (line in lines) {
        val t = line.trimEnd()
        if (t.trim().startsWith("```")) {
            if (inCode) { out += Block(BlockType.CODE, codeBuf.toString().trimEnd().take(4000)); codeBuf.clear(); inCode = false }
            else inCode = true
            continue
        }
        if (inCode) { if (codeBuf.length < 4000) codeBuf.appendLine(t); continue }
        val trimmed = t.trim()
        if (trimmed.isBlank()) continue
        when {
            trimmed.startsWith("### ") -> out += Block(BlockType.HEADING, inlineMd(trimmed.removePrefix("### ").trim()))
            trimmed.startsWith("## ") -> out += Block(BlockType.HEADING, inlineMd(trimmed.removePrefix("## ").trim()))
            trimmed.startsWith("# ") -> out += Block(BlockType.HEADING, inlineMd(trimmed.removePrefix("# ").trim()))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> out += Block(BlockType.BULLET, inlineMd(trimmed.drop(2).trim()))
            Regex("^\\d+\\.\\s+").containsMatchIn(trimmed) -> out += Block(BlockType.BULLET, inlineMd(trimmed.replace(Regex("^\\d+\\.\\s+"), "")))
            else -> out += Block(BlockType.PARA, inlineMd(trimmed))
        }
    }
    if (inCode && codeBuf.isNotBlank()) out += Block(BlockType.CODE, codeBuf.toString().trimEnd().take(4000))
    return out.ifEmpty { listOf(Block(BlockType.PARA, raw.trim().take(4000))) }
}

private fun inlineMd(s: String): String {
    return s
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        .replace(Regex("__(.+?)__"), "$1")
        .replace(Regex("(?<!\\*)\\*(?!\\*)(.+?)(?<!\\*)\\*(?!\\*)"), "$1")
        .replace(Regex("`(.+?)`"), "$1")
        .replace(Regex("\\[(.+?)\\]\\((.+?)\\)"), "$1")
        .trim()
}
