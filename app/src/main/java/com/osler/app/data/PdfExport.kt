package com.osler.app.data

/**
 * A tiny dependency-free PDF writer for exporting question banks.
 *
 * It emits a minimal PDF 1.4 document with one Helvetica text page per ~50 lines. Everything written
 * is ASCII (unsupported characters become `?`), so a string's length equals its byte offset and the
 * cross-reference table can be built without a binary layer. The result opens in any PDF reader.
 *
 * It is a text export, not a layout engine: no images, fonts or colours are embedded. Ported from
 * MedOsArchive's `PdfExport` (MIT).
 */
object PdfExport {

    data class Doc(val fileName: String, val text: String, val pageCount: Int)

    private const val WIDTH = 90      // characters per line at 11 pt on A4
    private const val LINES_PER_PAGE = 50
    private const val LEFT = 50
    private const val TOP = 800
    private const val LEADING = 14

    /**
     * [blocks] are preformatted question/answer sections (see [QuestionExport.block]); a blank line
     * is inserted between them. [stamp] only names the file, so tests can pass a fixed date.
     */
    fun build(bank: String, count: Int, blocks: List<String>, stamp: String): Doc {
        val lines = ArrayList<String>()
        lines += QuestionExport.ascii(bank).take(WIDTH)
        lines += QuestionExport.ascii("$count question${if (count == 1) "" else "s"} - exported $stamp")
        lines += "Exported from Osler - verify against current guidelines before clinical use."
        lines += ""
        blocks.forEachIndexed { i, block ->
            if (i > 0) lines += ""
            lines += wrap(block)
        }

        val pages = lines.chunked(LINES_PER_PAGE).ifEmpty { listOf(emptyList<String>()) }
        val objects = LinkedHashMap<Int, String>()
        val kids = pages.indices.map { 3 + it * 2 }
        objects[1] = "<< /Type /Catalog /Pages 2 0 R >>"
        objects[2] = "<< /Type /Pages /Kids [${kids.joinToString(" ") { "$it 0 R" }}] /Count ${pages.size} >>"
        val fontObj = 3 + pages.size * 2
        pages.forEachIndexed { i, pageLines ->
            val pageObj = 3 + i * 2
            val contentObj = pageObj + 1
            objects[pageObj] =
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                    "/Resources << /Font << /F1 $fontObj 0 R >> >> /Contents $contentObj 0 R >>"
            val content = buildString {
                append("BT\n/F1 11 Tf\n$LEFT $TOP Td\n$LEADING TL\n")
                pageLines.forEach { line -> append("(").append(escape(line)).append(") Tj\nT*\n") }
                append("ET\n")
            }
            objects[contentObj] = "<< /Length ${content.length} >>\nstream\n${content}endstream"
        }
        objects[fontObj] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"

        val out = StringBuilder("%PDF-1.4\n")
        val offsets = LinkedHashMap<Int, Int>()
        for (n in 1..fontObj) {
            offsets[n] = out.length
            out.append(n).append(" 0 obj\n").append(objects[n]).append("\nendobj\n")
        }
        val xrefAt = out.length
        out.append("xref\n0 ${fontObj + 1}\n0000000000 65535 f \n")
        // Locale.US keeps the ten-digit offsets ASCII even when the phone is set to Arabic or Hindi.
        for (n in 1..fontObj) out.append("%010d 00000 n \n".format(java.util.Locale.US, offsets[n]))
        out.append("trailer\n<< /Size ${fontObj + 1} /Root 1 0 R >>\nstartxref\n$xrefAt\n%%EOF\n")

        return Doc(
            fileName = "osler-${QuestionExport.slug(bank)}-$stamp.pdf",
            text = out.toString(),
            pageCount = pages.size,
        )
    }

    private fun wrap(block: String): List<String> {
        val out = ArrayList<String>()
        val ascii = QuestionExport.ascii(block)
        for (raw in ascii.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            var line = raw.replace('\t', ' ').trim()
            if (line.isEmpty()) {
                out += ""
                continue
            }
            while (line.length > WIDTH) {
                val cut = line.lastIndexOf(' ', WIDTH).takeIf { it > WIDTH / 2 } ?: WIDTH
                out += line.substring(0, cut).trimEnd()
                line = line.substring(cut).trimStart()
            }
            out += line
        }
        return out
    }

    private fun escape(raw: String): String = buildString {
        for (c in raw) when (c) {
            '\\' -> append("\\\\")
            '(' -> append("\\(")
            ')' -> append("\\)")
            else -> append(if (c.code in 32..126) c else '?')
        }
    }
}
