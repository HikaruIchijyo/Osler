package com.osler.app.ui.screens

import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.osler.app.data.CalcDef
import com.osler.app.data.CalcField
import com.osler.app.data.CalcFieldType
import com.osler.app.data.Calculators
import com.osler.app.data.LexiCalcDetail
import com.osler.app.data.LexiCalcSummary
import com.osler.app.data.LexiCalculatorRepository
import com.osler.app.data.SettingsStore
import com.osler.app.data.Tone
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.components.*
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CalcTones = listOf(Tone.Blue, Tone.Teal, Tone.Violet, Tone.Amber, Tone.Green, Tone.Rose)

private fun calcTone(key: String): Tone = CalcTones[(key.hashCode() and Int.MAX_VALUE) % CalcTones.size]

private fun calcInitial(title: String): String = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"

/** Tools tab: native quick calculators plus the full bundled Lexicom calculator pack. */
@Composable
fun ToolsScreen(onOpen: (String) -> Unit, onAi: () -> Unit, onDoctordle: () -> Unit = {}) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Tools", "Tools screen opened") }
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    var lexi by remember(context) { mutableStateOf<List<LexiCalcSummary>>(emptyList()) }
    LaunchedEffect(context) {
        lexi = withContext(Dispatchers.IO) { runCatching { LexiCalculatorRepository(context).list() }.getOrDefault(emptyList()) }
    }
    val nativeMatches = remember(term) {
        if (term.isEmpty()) Calculators.all
        else Calculators.all.filter {
            it.name.contains(term, true) || it.desc.contains(term, true) || it.group.contains(term, true)
        }
    }
    val lexiMatches = remember(term, lexi) {
        if (term.isEmpty()) lexi
        else lexi.filter { it.title.contains(term, true) || it.category.contains(term, true) }
    }
    val total = Calculators.all.size + lexi.size
    TopLevelScreen(
        "Tools",
        subtitle = when {
            term.isEmpty() && lexi.isEmpty() -> "${Calculators.all.size} clinical calculators"
            term.isEmpty() -> "$total clinical calculators"
            else -> "${nativeMatches.size + lexiMatches.size} matching calculators"
        },
    ) {
        if (settings.aiConsent) {
            item {
                NavRow("AI", Tone.Violet, "AI chats", "Ask Osler AI about any installed module", onClick = onAi)
            }
        }
        item {
            NavRow("DD", Tone.Amber, "Doctordle", "Guess the diagnosis from a clue (offline)", onClick = onDoctordle)
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Search calculators", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton({ query = "" }) {
                        Icon(Icons.Rounded.Close, "Clear search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            )
        }
        if (nativeMatches.isEmpty() && lexiMatches.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    InitialsChip("?", Tone.Blue, size = 48.dp, radius = 18.dp)
                    Text("No calculator matches \"$query\"", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                }
            }
        } else {
            if (nativeMatches.isNotEmpty()) {
                val sections = nativeMatches.groupBy { it.group }.toList()
                sections.forEach { (group, defs) ->
                    item { SectionHeader(group, Modifier.padding(top = 4.dp)) }
                    items(defs, key = { "n_${it.id}" }) { def ->
                        NavRow(calcInitial(def.name), calcTone(def.id), def.name, def.desc, onClick = { onOpen(def.id) })
                    }
                }
            }
            if (lexiMatches.isNotEmpty()) {
                val sections = lexiMatches.groupBy { it.category }.toList().sortedBy { it.first.lowercase(Locale.US) }
                sections.forEach { (group, defs) ->
                    item { SectionHeader(group, Modifier.padding(top = if (nativeMatches.isNotEmpty()) 6.dp else 4.dp)) }
                    items(defs, key = { "lx_${it.id}" }) { def ->
                        NavRow(calcInitial(def.title), calcTone("lexi_${def.id}"), def.title, "Calculator", onClick = { onOpen("lexi:${def.id}") })
                    }
                }
            }
        }
    }
}

private fun trimNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')

private fun parseNumber(text: String): Double? {
    val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return if (v.isFinite()) v else null
}

/** Calculator detail: native calculators keep the form UI; Lexicom calculators render the bundled pack. */
@Composable
fun CalculatorScreen(id: String, onBack: () -> Unit) {
    if (id.startsWith("lexi:")) {
        val docId = id.removePrefix("lexi:").toIntOrNull()
        if (docId == null) { MissingCalculator(onBack); return }
        LexiCalculatorBody(docId, onBack)
        return
    }
    val def = remember(id) { Calculators.byId(id) }
    if (def == null) { MissingCalculator(onBack); return }
    CalculatorBody(def, onBack)
}

@Composable
private fun MissingCalculator(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackBar("Calculator", onBack)
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            InitialsChip("?", Tone.Blue, size = 52.dp, radius = 18.dp)
            Text("Calculator not found", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            Text("This calculator isn't part of this build.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun LexiCalculatorBody(docId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    var detail by remember(docId) { mutableStateOf<LexiCalcDetail?>(null) }
    var loaded by remember(docId) { mutableStateOf(false) }
    LaunchedEffect(docId) {
        detail = withContext(Dispatchers.IO) { runCatching { LexiCalculatorRepository(context).detail(docId) }.getOrNull() }
        loaded = true
    }
    Column(Modifier.fillMaxSize()) {
        BackBar(detail?.title ?: "Calculator", onBack)
        when {
            !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.primary)
            }
            detail == null -> MissingCalculatorContent()
            else -> {
                val d = detail!!
                if (d.category.isNotBlank()) {
                    Text(
                        d.category,
                        Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            // Calculator HTML is local and fully self-contained. Block all
                            // navigation and any network fetch so embedded JS cannot phone home
                            // or load remote resources.
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                    val scheme = request.url.scheme?.lowercase()
                                    return if (scheme == "http" || scheme == "https" || scheme == "file" || scheme == "content") {
                                        WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                                    } else {
                                        super.shouldInterceptRequest(view, request)
                                    }
                                }
                            }
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL("https://lexicomp.local/", d.pageHtml, "text/html", "utf-8", null)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun MissingCalculatorContent() {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        InitialsChip("?", Tone.Blue, size = 52.dp, radius = 18.dp)
        Text("Calculator not found", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        Text("This calculator isn't part of this build.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CalculatorBody(def: CalcDef, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tones = com.osler.app.ui.theme.LocalOsler.current.tones
    val initial = remember(def) { def.initialValues() }
    val values = remember(def) { mutableStateMapOf<String, Double>().apply { putAll(initial) } }
    val texts = remember(def) {
        mutableStateMapOf<String, String>().apply {
            def.fields.filter { it.type == CalcFieldType.Number }.forEach { f ->
                initial[f.id]?.let { put(f.id, trimNumber(it)) }
            }
        }
    }
    var revision by remember(def) { mutableIntStateOf(0) }
    val result = remember(def, revision) {
        runCatching { def.compute(values.toMap()) }.getOrNull()?.let { r ->
            val n = r.numeric
            if (n != null && !n.isFinite()) null else r
        }
    }
    val band = result?.numeric?.takeIf { it.isFinite() }?.let { def.bandFor(it) }

    Column(Modifier.fillMaxSize()) {
        BackBar(def.name, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(def.desc, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)

            HairlineCard {
                def.fields.forEachIndexed { i, field ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    when (field.type) {
                        CalcFieldType.Number -> NumberField(
                            field = field,
                            text = texts[field.id].orEmpty(),
                            onChange = { text ->
                                val filtered = text.filter { it.isDigit() || it == '.' || it == ',' || (it == '-' && text.indexOf('-') == text.indexOf(it)) }
                                    .take(12)
                                texts[field.id] = filtered
                                val parsed = parseNumber(filtered)
                                if (parsed != null && parsed >= field.min && parsed <= field.max) {
                                    values[field.id] = parsed
                                } else {
                                    values.remove(field.id)
                                }
                                revision++
                            },
                        )
                        CalcFieldType.Select -> SelectField(
                            field = field,
                            selected = values[field.id] ?: field.options.firstOrNull()?.value,
                            onSelect = { v -> values[field.id] = v; revision++ },
                        )
                    }
                }
            }

            if (result == null) {
                HairlineCard {
                    Text("Enter the values above to calculate.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            } else {
                val bandKind = when {
                    def.bands.size <= 1 -> Band.Normal
                    band == null -> Band.Normal
                    def.bands.indexOf(band) >= def.bands.lastIndex -> Band.Critical
                    def.bands.indexOf(band) == 0 -> Band.Normal
                    else -> Band.Warn
                }
                ResultSlab(
                    label = def.name,
                    value = result.value,
                    unit = result.unit.ifBlank { null },
                    interpretation = band?.label ?: result.note.ifBlank { "Result" },
                    band = bandKind,
                )
                if (def.bands.size > 1) {
                    SectionLabel("Interpretation", Modifier.padding(top = 4.dp))
                    def.bands.forEach { b ->
                        val on = b == band
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = if (on) cs.primaryContainer else cs.surfaceContainerLow,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (on) cs.primary else cs.outlineVariant),
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(8.dp).background(
                                        if (on) cs.onPrimaryContainer else cs.outlineVariant,
                                        RoundedCornerShape(4.dp),
                                    ),
                                )
                                Text(
                                    b.label,
                                    Modifier.padding(start = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (on) cs.onPrimaryContainer else cs.onSurface,
                                )
                            }
                        }
                    }
                }
                Text(
                    "For clinical reference only. Confirm values against your local protocol.",
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = tones.amber,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun NumberField(field: CalcField, text: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(field.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (field.optional) TypeChip("optional")
        }
        OutlinedTextField(
            value = text,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = RoundedCornerShape(14.dp),
            suffix = if (field.unit.isNotBlank()) ({ Text(field.unit) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
    }
}

@Composable
private fun SelectField(field: CalcField, selected: Double?, onSelect: (Double) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        if (field.options.size <= 3) {
            val index = field.options.indexOfFirst { it.value == selected }.coerceAtLeast(0)
            Segmented(field.options.map { it.label }, index) { onSelect(field.options[it].value) }
        } else {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                field.options.forEach { o ->
                    FilterPill(o.label, selected == o.value, onClick = { onSelect(o.value) })
                }
            }
        }
    }
}
