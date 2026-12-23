package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

data class LexiCalcSummary(
    val id: Int,
    val title: String,
    val category: String,
)

data class LexiCalcDetail(
    val id: Int,
    val title: String,
    val category: String,
    val equationHtml: String,
    val calculatorHtml: String,
    val additionalInfo: String,
    val helpfulTips: String,
    val references: String,
    val disclaimer: String,
    val dataInputDisclaimer: String,
    val dosage: String,
    /** Full HTML page ready for a WebView (includes resolved CSS/scripts/includes). */
    val pageHtml: String,
)

/**
 * Reads the bundled Lexicom/EBMcalc calculator pack (calc.sqlite). The DB is shipped as an asset
 * and copied to internal storage once so SQLite can open it. All data is real pack content.
 */
class LexiCalculatorRepository(private val context: Context) {
    private val app = context.applicationContext

    private fun db(): SQLiteDatabase {
        val out = File(app.filesDir, "lexi_calc.sqlite")
        if (!out.exists() || out.length() < 1024) {
            val tmp = File(app.filesDir, "lexi_calc.sqlite.tmp")
            app.assets.open("lexi_calc.sqlite").use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                runCatching { tmp.delete() }
            }
        }
        return SQLiteDatabase.openDatabase(out.path, null, SQLiteDatabase.OPEN_READONLY)
    }

    private inline fun <T> withDb(block: (SQLiteDatabase) -> T): T {
        val d = db()
        try { return block(d) } finally { d.close() }
    }

    fun list(): List<LexiCalcSummary> = withDb { d ->
        val catMap = categoryMap(d)
        val calcChapter = chapterId(d, "Calculator") ?: return@withDb emptyList()
        val out = mutableListOf<LexiCalcSummary>()
        d.rawQuery(
            "SELECT id, title FROM document WHERE chapter_id=? ORDER BY title COLLATE NOCASE",
            arrayOf(calcChapter.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                out += LexiCalcSummary(id, c.getString(1).orEmpty().trim(), catMap[id] ?: "Other")
            }
        }
        out
    }

    fun detail(id: Int): LexiCalcDetail? = withDb { d ->
        val doc = d.rawQuery("SELECT title FROM document WHERE id=?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getString(0).orEmpty().trim() else return@withDb null
        }
        val fields = fieldMap(d, id)
        val category = categoryMap(d)[id] ?: "Other"
        val includeIds = parseIncludeIds(fields[1452].orEmpty())
        val includeScripts = buildString {
            for (inc in includeIds) {
                val incFields = fieldMap(d, inc)
                val css = incFields[1453].orEmpty()
                if (css.isNotBlank()) append("<style>").append(css).append("</style>\n")
                val js = incFields[1433].orEmpty()
                if (js.isNotBlank()) append("<script>").append(js).append("</script>\n")
            }
        }
        val ownCss = fields[1453].orEmpty()
        val ownScripts = fields[1433].orEmpty()
        val calcHtml = fields[1434].orEmpty()
        val equation = fields[2462].orEmpty()
        val extra = fields[12].orEmpty()
        val tips = fields[1646].orEmpty()
        val refs = fields[94].orEmpty()
        val disclaimer = fields[244].orEmpty()
        val dataDisclaimer = fields[2578].orEmpty()
        val dosage = fields[1454].orEmpty()

        val page = buildString {
            append("""<!DOCTYPE html><html><head><meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<style>
body{font-family:sans-serif;margin:0;padding:12px;color:#1a1a1a;background:#fff;line-height:1.4;}
input,select,button{font-size:16px;max-width:100%;}
table{width:100%;border-collapse:collapse;}
td,th{padding:4px;vertical-align:top;}
.block{margin:8px 0;}
#calc_equation{padding:10px 12px;background:#f3f6fb;border-radius:10px;margin:8px 0;}
#calc_result,.result,output{font-weight:700;}
.section{margin-top:16px;padding-top:12px;border-top:1px solid #e3e3e3;}
.section h3{margin:0 0 8px 0;font-size:14px;color:#444;}
</style>
""")
            if (ownCss.isNotBlank()) append("<style>").append(ownCss).append("</style>\n")
            append(includeScripts)
            if (ownScripts.isNotBlank()) append("<script>").append(ownScripts).append("</script>\n")
            append("</head><body>")
            if (equation.isNotBlank()) append("<div class=\"section\"><h3>Equation</h3>").append(equation).append("</div>")
            if (dataDisclaimer.isNotBlank()) append("<div class=\"section\">").append(dataDisclaimer).append("</div>")
            if (calcHtml.isNotBlank()) append("<div class=\"section\"><h3>Calculator</h3>").append(calcHtml).append("</div>")
            if (extra.isNotBlank()) append("<div class=\"section\"><h3>Additional information</h3>").append(extra).append("</div>")
            if (tips.isNotBlank()) append("<div class=\"section\"><h3>Helpful tips</h3>").append(tips).append("</div>")
            if (dosage.isNotBlank()) append("<div class=\"section\"><h3>Dosage and administration</h3>").append(dosage).append("</div>")
            if (refs.isNotBlank()) append("<div class=\"section\"><h3>References</h3>").append(refs).append("</div>")
            if (disclaimer.isNotBlank()) append("<div class=\"section\"><h3>Disclaimer</h3>").append(disclaimer).append("</div>")
            append("</body></html>")
        }

        LexiCalcDetail(
            id = id,
            title = doc,
            category = category,
            equationHtml = equation,
            calculatorHtml = calcHtml,
            additionalInfo = extra,
            helpfulTips = tips,
            references = refs,
            disclaimer = disclaimer,
            dataInputDisclaimer = dataDisclaimer,
            dosage = dosage,
            pageHtml = page,
        )
    }

    private fun chapterId(d: SQLiteDatabase, title: String): Int? =
        d.rawQuery("SELECT id FROM chapter WHERE title=? LIMIT 1", arrayOf(title)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else null
        }

    private fun categoryMap(d: SQLiteDatabase): Map<Int, String> {
        val out = mutableMapOf<Int, String>()
        // indextype 2 = Category
        d.rawQuery(
            """
            SELECT idoc.document_id, ii.name
            FROM indexitem_document idoc
            JOIN indexitem ii ON ii.id=idoc.indexitem_id
            WHERE ii.indextype_id=2
            """.trimIndent(), null
        ).use { c ->
            while (c.moveToNext()) out[c.getInt(0)] = c.getString(1).orEmpty().trim()
        }
        return out
    }

    private fun fieldMap(d: SQLiteDatabase, docId: Int): Map<Int, String> {
        val out = mutableMapOf<Int, String>()
        d.rawQuery("SELECT fieldtype_id, content FROM field WHERE document_id=?", arrayOf(docId.toString())).use { c ->
            while (c.moveToNext()) out[c.getInt(0)] = c.getString(1).orEmpty()
        }
        return out
    }

    private fun parseIncludeIds(html: String): List<Int> {
        // format: <ul><li>70017</li></ul>
        return Regex("""<li>(\d+)</li>""").findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
    }
}
