package com.osler.app.data

import java.util.Locale
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/** One input on a calculator: a number or a small fixed choice. */
enum class CalcFieldType { Number, Select }

data class CalcOption(val value: Double, val label: String)

data class CalcField(
    val id: String,
    val label: String,
    val unit: String = "",
    val type: CalcFieldType = CalcFieldType.Number,
    val options: List<CalcOption> = emptyList(),
    val default: Double? = null,
    val optional: Boolean = false,
    val min: Double = 0.0,
    val max: Double = 100000.0,
)

/** Interpretation range: low is inclusive, high is exclusive; null means open-ended. */
data class CalcBand(val low: Double?, val high: Double?, val label: String) {
    fun matches(value: Double): Boolean =
        (low == null || value >= low) && (high == null || value < high)
}

data class CalcResult(
    val value: String,
    val unit: String = "",
    val note: String = "",
    /** Present when the headline is a number, so a band can be chosen. */
    val numeric: Double? = null,
)

data class CalcDef(
    val id: String,
    val name: String,
    val desc: String,
    val group: String,
    val fields: List<CalcField>,
    val compute: (Map<String, Double>) -> CalcResult,
    val bands: List<CalcBand> = emptyList(),
) {
    fun initialValues(): Map<String, Double> = buildMap {
        fields.forEach { f ->
            when {
                f.type == CalcFieldType.Select -> put(f.id, f.options.firstOrNull()?.value ?: 0.0)
                f.default != null -> put(f.id, f.default)
            }
        }
    }

    fun bandFor(value: Double?): CalcBand? =
        value?.let { v -> bands.firstOrNull { it.matches(v) } }
}

private fun roundTo(value: Double, digits: Int): Double {
    if (!value.isFinite()) return 0.0
    val p = 10.0.pow(digits)
    val r = round(value * p) / p
    return if (r.isFinite()) r else 0.0
}

private fun n(value: Double, digits: Int = 0): String {
    val r = roundTo(value, digits)
    return if (digits == 0) r.toLong().toString()
    else String.format(Locale.US, "%.${digits}f", r)
}

private fun num(
    id: String,
    label: String,
    unit: String = "",
    default: Double? = null,
    optional: Boolean = false,
) = CalcField(id, label, unit, CalcFieldType.Number, emptyList(), default, optional)

private fun sel(id: String, label: String, vararg options: Pair<Double, String>) =
    CalcField(id, label, "", CalcFieldType.Select, options.map { CalcOption(it.first, it.second) })

private fun band(low: Double?, high: Double?, label: String) = CalcBand(low, high, label)

/**
 * Clinical calculators used by the Tools tab. Every formula is implemented locally, so a fresh
 * install has working calculators without importing a pack first.
 */
object Calculators {

    private const val BODY = "Body & renal"
    private const val ACID = "Acid–base & electrolytes"
    private const val CRITICAL = "Cardiac & critical care"
    private const val RISK = "Risk & scores"

    val all: List<CalcDef> = listOf(
        CalcDef(
            id = "bmi", name = "BMI", desc = "Body Mass Index", group = BODY,
            fields = listOf(num("weight", "Weight", "kg"), num("height", "Height", "cm")),
            compute = { v ->
                val weight = v["weight"] ?: 0.0
                val heightCm = v["height"] ?: 0.0
                val hm = heightCm / 100.0
                val bmi = if (weight > 0.0 && hm > 0.0) weight / (hm * hm) else Double.NaN
                if (!bmi.isFinite()) CalcResult("—", "kg/m²", "Enter a valid height and weight.")
                else CalcResult(n(bmi, 1), "kg/m²", numeric = roundTo(bmi, 1))
            },
            bands = listOf(
                band(null, 18.5, "Underweight"),
                band(18.5, 25.0, "Normal weight"),
                band(25.0, 30.0, "Overweight"),
                band(30.0, null, "Obese"),
            ),
        ),
        CalcDef(
            id = "ibw", name = "Ideal Body Weight", desc = "Devine formula", group = BODY,
            fields = listOf(
                num("height", "Height", "cm"),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
            ),
            compute = { v ->
                val inches = (v["height"] ?: 0.0) / 2.54
                val base = if (v["sex"] == 1.0) 50.0 else 45.5
                val kg = max(base + 2.3 * (inches - 60.0), base)
                CalcResult(n(kg, 1), "kg")
            },
        ),
        CalcDef(
            id = "bsa", name = "Body Surface Area", desc = "Mosteller formula", group = BODY,
            fields = listOf(num("weight", "Weight", "kg"), num("height", "Height", "cm")),
            compute = { v ->
                val m2 = sqrt(((v["height"] ?: 0.0) * (v["weight"] ?: 0.0)) / 3600.0)
                CalcResult(n(m2, 2), "m²")
            },
        ),
        CalcDef(
            id = "egfr", name = "eGFR (CKD-EPI)", desc = "CKD-EPI equations for GFR", group = BODY,
            fields = listOf(
                sel(
                    "calc", "Equation",
                    3.0 to "2021 CKD-EPI Creatinine",
                    4.0 to "2021 CKD-EPI Creatinine-Cystatin C",
                    0.0 to "2009 CKD-EPI Creatinine",
                    1.0 to "2012 CKD-EPI Cystatin C",
                    2.0 to "2012 CKD-EPI Creatinine-Cystatin C",
                ),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
                num("age", "Age", "years"),
                num("creatinine", "Serum creatinine", "mg/dL", optional = true),
                num("cystatin", "Serum cystatin C", "mg/L", optional = true),
                sel("race", "Race for older equations", 2.0 to "Non-black / not used", 1.0 to "Black"),
            ),
            compute = { v ->
                val calc = v["calc"] ?: 3.0
                val cr = v["creatinine"]
                val cys = v["cystatin"]
                val needsCr = calc == 0.0 || calc == 2.0 || calc == 3.0 || calc == 4.0
                val needsCys = calc == 1.0 || calc == 2.0 || calc == 4.0
                if ((needsCr && cr == null) || (needsCys && cys == null)) {
                    CalcResult(
                        "Enter required lab values", "",
                        if (needsCr && needsCys) "Creatinine and cystatin C required"
                        else if (needsCr) "Creatinine required" else "Cystatin C required",
                    )
                } else {
                    val male = v["sex"] == 1.0
                    val k = if (male) 0.9 else 0.7
                    val black = v["race"] == 1.0
                    val age = v["age"] ?: 0.0
                    var egfr = 0.0
                    var label = "2021 CKD-EPI Creatinine"
                    when (calc) {
                        3.0 -> {
                            val a = if (male) -0.302 else -0.241
                            val x = (cr ?: 0.0) / k
                            egfr = 142.0 * min(x, 1.0).pow(a) * max(x, 1.0).pow(-1.2) *
                                0.9938.pow(age) * (if (!male) 1.012 else 1.0)
                        }
                        4.0 -> {
                            val c = cr ?: 0.0
                            val cy = cys ?: 0.0
                            egfr = 135.0 *
                                (c / k).pow(if (male) (if (c <= 0.9) -0.144 else -0.544) else (if (c <= 0.7) -0.219 else -0.544)) *
                                (cy / 0.8).pow(if (cy <= 0.8) -0.323 else -0.778) *
                                0.9961.pow(age) * (if (!male) 0.963 else 1.0)
                            label = "2021 CKD-EPI Creatinine-Cystatin C"
                        }
                        0.0 -> {
                            val c = cr ?: 0.0
                            egfr = (if (male) 141.0 else 144.0) *
                                (c / k).pow(if (male) (if (c <= 0.9) -0.411 else -1.209) else (if (c <= 0.7) -0.329 else -1.209)) *
                                0.993.pow(age) * (if (black) 1.159 else 1.0)
                            label = "2009 CKD-EPI Creatinine"
                        }
                        1.0 -> {
                            val cy = cys ?: 0.0
                            egfr = 133.0 * (cy / 0.8).pow(if (cy <= 0.8) -0.499 else -1.328) *
                                0.996.pow(age) * (if (!male) 0.932 else 1.0)
                            label = "2012 CKD-EPI Cystatin C"
                        }
                        else -> {
                            val c = cr ?: 0.0
                            val cy = cys ?: 0.0
                            egfr = (if (male) 135.0 else 130.0) *
                                (c / k).pow(if (male) (if (c <= 0.9) -0.207 else -0.601) else (if (c <= 0.7) -0.248 else -0.601)) *
                                (cy / 0.8).pow(if (cy <= 0.8) -0.375 else -0.711) *
                                0.995.pow(age) * (if (black) 1.08 else 1.0)
                            label = "2012 CKD-EPI Creatinine-Cystatin C"
                        }
                    }
                    CalcResult(n(egfr, 0), "mL/min/1.73m²", label, numeric = roundTo(egfr, 0))
                }
            },
            bands = listOf(
                band(90.0, null, "G1 — normal kidney function"),
                band(60.0, 90.0, "G2 — mildly decreased"),
                band(45.0, 60.0, "G3a — mild to moderate decrease"),
                band(30.0, 45.0, "G3b — moderate to severe decrease"),
                band(15.0, 30.0, "G4 — severely decreased"),
                band(null, 15.0, "G5 — kidney failure"),
            ),
        ),
        CalcDef(
            id = "cockcroft", name = "Creatinine Clearance", desc = "Cockcroft-Gault", group = BODY,
            fields = listOf(
                num("creatinine", "Serum creatinine", "mg/dL"),
                num("age", "Age", "years"),
                num("weight", "Weight", "kg"),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
            ),
            compute = { v ->
                val crcl = ((140.0 - (v["age"] ?: 0.0)) * (v["weight"] ?: 0.0) /
                    (72.0 * (v["creatinine"] ?: 1.0))) * (if (v["sex"] == 0.0) 0.85 else 1.0)
                CalcResult(n(crcl, 0), "mL/min", numeric = roundTo(crcl, 0))
            },
        ),
        CalcDef(
            id = "anion_gap", name = "Anion Gap", desc = "Albumin-corrected anion gap", group = ACID,
            fields = listOf(
                num("na", "Sodium", "mEq/L"),
                num("cl", "Chloride", "mEq/L"),
                num("bicarb", "HCO₃", "mEq/L"),
                num("albumin", "Albumin", "g/dL", default = 4.0),
            ),
            compute = { v ->
                val raw = (v["na"] ?: 0.0) - ((v["cl"] ?: 0.0) + (v["bicarb"] ?: 0.0))
                val corrected = raw + 2.5 * (4.0 - (v["albumin"] ?: 4.0))
                CalcResult(n(corrected, 1), "mEq/L", "Raw AG ${n(raw, 1)}", numeric = roundTo(corrected, 1))
            },
            bands = listOf(
                band(null, 12.0, "Normal anion gap"),
                band(12.0, null, "Elevated anion gap — consider unmeasured anions / high-gap metabolic acidosis"),
            ),
        ),
        CalcDef(
            id = "winters", name = "Winter's Formula", desc = "Expected pCO₂ for metabolic acidosis", group = ACID,
            fields = listOf(num("bicarb", "Serum HCO₃", "mEq/L")),
            compute = { v ->
                val low = 1.5 * (v["bicarb"] ?: 0.0) + 6.0
                val high = 1.5 * (v["bicarb"] ?: 0.0) + 10.0
                CalcResult("${n(low, 0)}–${n(high, 0)}", "mmHg", "Expected pCO₂ range")
            },
        ),
        CalcDef(
            id = "aa_gradient", name = "A-a Gradient", desc = "Alveolar-arterial oxygen gradient", group = CRITICAL,
            fields = listOf(
                num("fio2", "FiO₂", "%", default = 21.0),
                num("paco2", "PaCO₂", "mmHg"),
                num("pao2", "PaO₂", "mmHg"),
            ),
            compute = { v ->
                val g = ((v["fio2"] ?: 21.0) / 100.0) * (760.0 - 47.0) -
                    ((v["paco2"] ?: 0.0) / 0.8) - (v["pao2"] ?: 0.0)
                CalcResult(n(g, 1), "mmHg", numeric = roundTo(g, 1))
            },
            bands = listOf(
                band(null, 15.0, "Normal on room air"),
                band(15.0, null, "Elevated — suggests V/Q mismatch, diffusion impairment, or shunt"),
            ),
        ),
        CalcDef(
            id = "qtc", name = "Corrected QT (QTc)", desc = "QT interval corrected for heart rate", group = CRITICAL,
            fields = listOf(
                sel(
                    "formula", "Formula",
                    0.0 to "Bazett", 1.0 to "Fridericia", 2.0 to "Framingham",
                    3.0 to "Hodges", 4.0 to "Rautaharju",
                ),
                num("heart_rate", "Heart rate / pulse", "bpm"),
                num("qt", "QT interval", "ms"),
            ),
            compute = { v ->
                val hr = v["heart_rate"] ?: 1.0
                val qt = v["qt"] ?: 0.0
                val rr = 60.0 / hr
                val results = listOf(
                    qt / sqrt(rr),
                    qt / rr.pow(1.0 / 3.0),
                    qt + 154.0 * (1.0 - rr),
                    qt + 1.75 * (hr - 60.0),
                    qt * (120.0 + hr) / 180.0,
                )
                val names = listOf("Bazett", "Fridericia", "Framingham", "Hodges", "Rautaharju")
                val idx = (v["formula"] ?: 0.0).toInt().coerceIn(0, 4)
                CalcResult(
                    n(results[idx], 0), "ms",
                    "${names[idx]} formula; RR ${n(rr, 2)} sec",
                    numeric = roundTo(results[idx], 0),
                )
            },
            bands = listOf(
                band(null, 440.0, "Normal range for men"),
                band(440.0, 460.0, "Borderline prolonged"),
                band(460.0, null, "Prolonged — higher torsades risk"),
            ),
        ),
        CalcDef(
            id = "framingham", name = "Framingham Risk Score", desc = "10-year hard coronary heart disease risk", group = RISK,
            fields = listOf(
                num("age", "Age", "years"),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
                num("tc", "Total cholesterol", "mg/dL"),
                num("hdl", "HDL cholesterol", "mg/dL"),
                num("sbp", "Systolic BP", "mmHg"),
                sel("smoker", "Current smoker", 0.0 to "No", 1.0 to "Yes"),
                sel("tx_bp", "On BP treatment", 0.0 to "No", 1.0 to "Yes"),
            ),
            compute = { v ->
                val age = v["age"] ?: 0.0
                if (age < 30.0 || age > 79.0) {
                    CalcResult("N/A", "", "Framingham hard CHD equation is for ages 30–79")
                } else {
                    val male = v["sex"] == 1.0
                    val lnAge = ln(age)
                    val lnTc = ln(v["tc"] ?: 1.0)
                    val lnHdl = ln(v["hdl"] ?: 1.0)
                    val lnSbp = ln(v["sbp"] ?: 1.0)
                    val smoker = v["smoker"] ?: 0.0
                    val txBp = v["tx_bp"] ?: 0.0
                    val smokerAge = if (smoker > 0) ln(min(age, if (male) 70.0 else 78.0)) else 0.0
                    val sum = if (male) {
                        52.00961 * lnAge + 20.014077 * lnTc - 0.905964 * lnHdl + 1.305784 * lnSbp +
                            0.241549 * txBp + 12.096316 * smoker - 4.605038 * lnAge * lnTc -
                            2.84367 * smokerAge - 2.93323 * lnAge * lnAge - 172.300168
                    } else {
                        31.764001 * lnAge + 22.465206 * lnTc - 1.187731 * lnHdl + 2.552905 * lnSbp +
                            0.420251 * txBp + 13.07543 * smoker - 5.060998 * lnAge * lnTc -
                            2.996945 * smokerAge - 146.5933061
                    }
                    val risk = (1.0 - (if (male) 0.9402 else 0.98767).pow(
                        (if (sum > 700.0) 700.0 else sum).let { kotlin.math.exp(it) }
                    )) * 100.0
                    CalcResult(n(risk, 1), "% (10-yr hard CHD risk)", numeric = roundTo(risk, 1))
                }
            },
            bands = listOf(
                band(null, 10.0, "Low risk"),
                band(10.0, 20.0, "Intermediate risk"),
                band(20.0, null, "High risk"),
            ),
        ),
        CalcDef(
            id = "glasgow_blatchford", name = "Glasgow-Blatchford Score", desc = "Upper GI bleed risk", group = RISK,
            fields = listOf(
                num("bun", "BUN", "mg/dL"),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
                num("hgb", "Hemoglobin", "g/dL"),
                num("sbp", "Initial systolic BP", "mmHg"),
                sel("pulse", "Heart rate ≥100", 0.0 to "No", 1.0 to "Yes"),
                sel("melaena", "Melena present", 0.0 to "No", 1.0 to "Yes"),
                sel("syncope", "Recent syncope", 0.0 to "No", 2.0 to "Yes"),
                sel("liver", "Hepatic disease history", 0.0 to "No", 2.0 to "Yes"),
                sel("chf", "Cardiac failure present", 0.0 to "No", 2.0 to "Yes"),
            ),
            compute = { v ->
                val bun = when {
                    (v["bun"] ?: 0.0) >= 70.0 -> 6
                    (v["bun"] ?: 0.0) >= 28.0 -> 4
                    (v["bun"] ?: 0.0) >= 22.4 -> 3
                    (v["bun"] ?: 0.0) >= 18.2 -> 2
                    else -> 0
                }
                val hgb = if (v["sex"] == 1.0) {
                    val h = v["hgb"] ?: 0.0
                    when {
                        h < 10.0 -> 6
                        h < 12.0 -> 3
                        h < 13.0 -> 1
                        else -> 0
                    }
                } else {
                    val h = v["hgb"] ?: 0.0
                    when {
                        h < 10.0 -> 6
                        h < 12.0 -> 1
                        else -> 0
                    }
                }
                val sbp = when {
                    (v["sbp"] ?: 0.0) < 90.0 -> 3
                    (v["sbp"] ?: 0.0) < 100.0 -> 2
                    (v["sbp"] ?: 0.0) < 110.0 -> 1
                    else -> 0
                }
                val score = bun + hgb + sbp + (v["pulse"] ?: 0.0) + (v["melaena"] ?: 0.0) +
                    (v["syncope"] ?: 0.0) + (v["liver"] ?: 0.0) + (v["chf"] ?: 0.0)
                CalcResult(n(score, 0), "points", "Hemoglobin contributes $hgb point(s)", numeric = score)
            },
            bands = listOf(
                band(null, 2.0, "Score 0–1 — very low risk"),
                band(2.0, 6.0, "2–5 — increased risk"),
                band(6.0, null, "High risk — urgent endoscopy"),
            ),
        ),
        CalcDef(
            id = "meld", name = "MELD Score", desc = "Model for End-Stage Liver Disease", group = RISK,
            fields = listOf(
                num("creatinine", "Creatinine", "mg/dL"),
                num("bilirubin", "Bilirubin", "mg/dL"),
                num("inr", "INR"),
                sel("dialysis", "On dialysis", 0.0 to "No", 1.0 to "Yes"),
            ),
            compute = { v ->
                val cr = if (v["dialysis"] == 1.0) 4.0 else max(1.0, min(v["creatinine"] ?: 1.0, 4.0))
                val bil = max(1.0, v["bilirubin"] ?: 1.0)
                val inr = max(1.0, v["inr"] ?: 1.0)
                val score = round(3.78 * ln(bil) + 11.2 * ln(inr) + 9.57 * ln(cr) + 6.43)
                CalcResult(n(score, 0), "points", numeric = score)
            },
            bands = listOf(
                band(null, 10.0, "<10 — low short-term mortality"),
                band(10.0, 20.0, "10–19 — about 6% 90-day mortality"),
                band(20.0, 30.0, "20–29 — about 20% 90-day mortality"),
                band(30.0, null, "≥30 — high 90-day mortality risk"),
            ),
        ),
        CalcDef(
            id = "anc", name = "Absolute Neutrophil Count", desc = "ANC from WBC and neutrophil percentages", group = RISK,
            fields = listOf(
                num("wbc", "WBC count", "10^3/uL"),
                num("neutrophils", "Segmented neutrophils", "%"),
                num("bands", "Bands", "%", default = 0.0, optional = true),
            ),
            compute = { v ->
                val anc = (v["wbc"] ?: 0.0) * 1000.0 *
                    (((v["neutrophils"] ?: 0.0) + (v["bands"] ?: 0.0)) / 100.0)
                CalcResult(n(anc, 0), "cells/uL", numeric = roundTo(anc, 0))
            },
            bands = listOf(
                band(1500.0, null, "Normal or not neutropenic"),
                band(1000.0, 1500.0, "Mild neutropenia"),
                band(500.0, 1000.0, "Moderate neutropenia"),
                band(null, 500.0, "Severe neutropenia"),
            ),
        ),
        CalcDef(
            id = "acetaminophen_toxicity", name = "Acetaminophen Toxicity", desc = "Screens timed level against treatment thresholds", group = RISK,
            fields = listOf(
                num("dose", "Estimated ingestion dose", "mg/kg"),
                num("hours", "Hours since ingestion", "hours"),
                num("level", "Acetaminophen concentration", "mcg/mL"),
            ),
            compute = { v ->
                val hours = v["hours"] ?: 0.0
                val threshold = if (hours >= 4.0) 150.0 * 0.5.pow((hours - 4.0) / 4.0) else 150.0
                val treat = (hours >= 4.0 && (v["level"] ?: 0.0) >= threshold) ||
                    (v["dose"] ?: 0.0) >= 150.0
                CalcResult(
                    if (treat) "Treat / toxic risk" else "Below treatment line", "",
                    "Nomogram threshold at ${n(hours, 0)} h: ${n(threshold, 0)} mcg/mL",
                )
            },
        ),
        CalcDef(
            id = "als_adult", name = "Advanced Life Support: Adult", desc = "Adult resuscitation medication support", group = CRITICAL,
            fields = listOf(
                num("weight", "Weight", "kg"),
                sel(
                    "scenario", "Scenario",
                    0.0 to "Cardiac arrest", 1.0 to "Bradycardia",
                    2.0 to "Narrow-complex tachycardia", 3.0 to "Anaphylaxis IM epinephrine",
                ),
            ),
            compute = { v ->
                val lines = listOf(
                    "Epinephrine 1 mg IV/IO every 3–5 min",
                    "Atropine 1 mg IV every 3–5 min, max 3 mg; consider pacing/pressor infusion",
                    "Adenosine 6 mg rapid IV, then 12 mg if needed",
                    "Epinephrine IM 0.3–0.5 mg adult dose; weight entered ${n(v["weight"] ?: 0.0)} kg",
                )
                CalcResult(
                    lines[(v["scenario"] ?: 0.0).toInt().coerceIn(0, lines.lastIndex)], "",
                    "Verify against local ACLS protocol and patient context.",
                )
            },
        ),
        CalcDef(
            id = "meld_na", name = "MELD-Na Score", desc = "MELD with sodium correction", group = RISK,
            fields = listOf(
                num("creatinine", "Creatinine", "mg/dL"),
                num("bilirubin", "Bilirubin", "mg/dL"),
                num("inr", "INR"),
                num("sodium", "Sodium", "mEq/L"),
                sel("dialysis", "On dialysis", 0.0 to "No", 1.0 to "Yes"),
            ),
            compute = { v ->
                val cr = if (v["dialysis"] == 1.0) 4.0 else max(1.0, min(v["creatinine"] ?: 1.0, 4.0))
                val bil = max(1.0, v["bilirubin"] ?: 1.0)
                val meld = 3.78 * ln(bil) + 11.2 * ln(max(1.0, v["inr"] ?: 1.0)) + 9.57 * ln(cr) + 6.43
                val na = max(125.0, min(140.0, v["sodium"] ?: 140.0))
                val meldNa = max(6.0, min(40.0, meld - na - 0.025 * meld * (140.0 - na) + 140.0))
                CalcResult(
                    n(meldNa, 0), "points",
                    "MELD component ${n(meld, 0)}; sodium capped to ${n(na, 0)} mEq/L",
                    numeric = roundTo(meldNa, 0),
                )
            },
            bands = listOf(
                band(null, 10.0, "<10 — lower short-term mortality"),
                band(10.0, 20.0, "10–19 — moderate risk"),
                band(20.0, 30.0, "20–29 — high risk"),
                band(30.0, null, "≥30 — very high risk"),
            ),
        ),
        CalcDef(
            id = "steroid_conversion", name = "Steroid Conversion", desc = "Prednisone-equivalent corticosteroid dose", group = RISK,
            fields = listOf(
                num("dose", "Current steroid dose", "mg"),
                sel(
                    "equivalent", "Steroid",
                    20.0 to "Hydrocortisone", 25.0 to "Cortisone",
                    5.0 to "Prednisone / prednisolone",
                    4.0 to "Methylprednisolone / triamcinolone",
                    0.75 to "Dexamethasone", 0.6 to "Betamethasone",
                ),
            ),
            compute = { v ->
                val mg = (v["dose"] ?: 0.0) * (5.0 / (v["equivalent"] ?: 5.0))
                CalcResult(n(mg, 2), "mg prednisone equivalent", numeric = roundTo(mg, 2))
            },
        ),
        CalcDef(
            id = "opioid_mme", name = "Morphine Milligram Equivalents", desc = "Total daily oral morphine equivalent dose", group = RISK,
            fields = listOf(
                num("dailyDose", "Total daily dose", "mg/day or mcg/hr patch"),
                sel(
                    "factor", "Opioid",
                    1.0 to "Morphine PO / hydrocodone PO", 1.5 to "Oxycodone PO",
                    4.0 to "Hydromorphone PO", 3.0 to "Oxymorphone PO",
                    0.15 to "Codeine PO", 0.1 to "Tramadol PO",
                    0.4 to "Tapentadol PO", 2.4 to "Fentanyl transdermal mcg/hr",
                ),
            ),
            compute = { v ->
                val mme = (v["dailyDose"] ?: 0.0) * (v["factor"] ?: 1.0)
                CalcResult(
                    n(mme, 1), "MME/day",
                    "Use as a safety screen; conversion tables vary by opioid and route.",
                    numeric = roundTo(mme, 1),
                )
            },
        ),
        CalcDef(
            id = "calvert_carboplatin", name = "Carboplatin Dose (Calvert)", desc = "Dose from target AUC and GFR/CrCl", group = RISK,
            fields = listOf(
                num("auc", "Target AUC", "mg/mL/min"),
                num("gfr", "GFR or CrCl", "mL/min"),
            ),
            compute = { v ->
                val dose = (v["auc"] ?: 0.0) * ((v["gfr"] ?: 0.0) + 25.0)
                CalcResult(n(dose, 0), "mg", "Dose = target AUC × (GFR + 25).", numeric = roundTo(dose, 0))
            },
        ),
        CalcDef(
            id = "maintenance_fluids", name = "Maintenance Fluids", desc = "4-2-1 hourly maintenance fluid estimate", group = CRITICAL,
            fields = listOf(num("weight", "Weight", "kg")),
            compute = { v ->
                val w = v["weight"] ?: 0.0
                val hourly = when {
                    w <= 10.0 -> 4.0 * w
                    w <= 20.0 -> 40.0 + 2.0 * (w - 10.0)
                    else -> 60.0 + (w - 20.0)
                }
                CalcResult(
                    n(hourly, 0), "mL/hr",
                    "${n(hourly * 24.0, 0)} mL/day by 4-2-1 rule",
                    numeric = roundTo(hourly, 0),
                )
            },
        ),
        CalcDef(
            id = "corrected_calcium", name = "Corrected Calcium", desc = "Albumin-corrected serum calcium", group = ACID,
            fields = listOf(
                num("calcium", "Measured calcium", "mg/dL"),
                num("albumin", "Albumin", "g/dL"),
            ),
            compute = { v ->
                val ca = (v["calcium"] ?: 0.0) + 0.8 * (4.0 - (v["albumin"] ?: 4.0))
                CalcResult(n(ca, 2), "mg/dL", numeric = roundTo(ca, 2))
            },
        ),
        CalcDef(
            id = "corrected_sodium", name = "Corrected Sodium", desc = "Sodium correction for hyperglycemia", group = ACID,
            fields = listOf(
                num("sodium", "Measured sodium", "mEq/L"),
                num("glucose", "Glucose", "mg/dL"),
                sel("factor", "Correction factor", 1.6 to "1.6 mEq/L", 2.4 to "2.4 mEq/L"),
            ),
            compute = { v ->
                val na = (v["sodium"] ?: 0.0) +
                    (v["factor"] ?: 1.6) * (max(0.0, (v["glucose"] ?: 0.0) - 100.0) / 100.0)
                CalcResult(n(na, 1), "mEq/L", numeric = roundTo(na, 1))
            },
        ),
        CalcDef(
            id = "serum_osmolality", name = "Serum Osmolality", desc = "Calculated osmolality with optional osmolar gap", group = ACID,
            fields = listOf(
                num("sodium", "Sodium", "mEq/L"),
                num("glucose", "Glucose", "mg/dL"),
                num("bun", "BUN", "mg/dL"),
                num("ethanol", "Ethanol", "mg/dL", default = 0.0, optional = true),
                num("measured", "Measured osmolality", "mOsm/kg", default = 0.0, optional = true),
            ),
            compute = { v ->
                val calculated = 2.0 * (v["sodium"] ?: 0.0) + (v["glucose"] ?: 0.0) / 18.0 +
                    (v["bun"] ?: 0.0) / 2.8 + (v["ethanol"] ?: 0.0) / 3.7
                val measured = v["measured"] ?: 0.0
                if (measured > 0.0) {
                    val gap = measured - calculated
                    CalcResult(
                        n(gap, 1), "mOsm/kg gap",
                        "Calculated osmolality ${n(calculated, 1)}",
                        numeric = roundTo(gap, 1),
                    )
                } else {
                    CalcResult(n(calculated, 1), "mOsm/kg", numeric = roundTo(calculated, 1))
                }
            },
        ),
        CalcDef(
            id = "fena", name = "Fractional Excretion of Sodium", desc = "FENa from urine/plasma sodium and creatinine", group = BODY,
            fields = listOf(
                num("una", "Urine sodium", "mEq/L"),
                num("pna", "Plasma sodium", "mEq/L"),
                num("ucr", "Urine creatinine", ""),
                num("pcr", "Plasma creatinine", ""),
            ),
            compute = { v ->
                val pna = v["pna"] ?: 1.0
                val ucr = v["ucr"] ?: 1.0
                val fena = (((v["una"] ?: 0.0) * (v["pcr"] ?: 0.0)) / (pna * ucr)) * 100.0
                CalcResult(n(fena, 2), "%", numeric = roundTo(fena, 2))
            },
            bands = listOf(
                band(null, 1.0, "<1% — often prerenal physiology"),
                band(1.0, 2.0, "1–2% — indeterminate"),
                band(2.0, null, ">2% — often intrinsic renal injury"),
            ),
        ),
        CalcDef(
            id = "mdrd", name = "MDRD GFR", desc = "IDMS-traceable MDRD estimated GFR", group = BODY,
            fields = listOf(
                num("creatinine", "Serum creatinine", "mg/dL"),
                num("age", "Age", "years"),
                sel("sex", "Sex", 0.0 to "Female", 1.0 to "Male"),
                sel("black", "Black race coefficient", 0.0 to "No", 1.0 to "Yes"),
            ),
            compute = { v ->
                val gfr = 175.0 * (v["creatinine"] ?: 1.0).pow(-1.154) *
                    (v["age"] ?: 1.0).pow(-0.203) *
                    (if (v["sex"] == 0.0) 0.742 else 1.0) *
                    (if (v["black"] == 1.0) 1.212 else 1.0)
                CalcResult(n(gfr, 0), "mL/min/1.73m²", numeric = roundTo(gfr, 0))
            },
        ),
        CalcDef(
            id = "schwartz", name = "Schwartz GFR", desc = "Pediatric bedside Schwartz estimated GFR", group = BODY,
            fields = listOf(
                num("height", "Height", "cm"),
                num("creatinine", "Serum creatinine", "mg/dL"),
                sel(
                    "k", "Schwartz constant",
                    0.413 to "0.413 bedside Schwartz",
                    0.55 to "0.55 child/adolescent female",
                    0.7 to "0.70 adolescent male",
                ),
            ),
            compute = { v ->
                val gfr = ((v["k"] ?: 0.413) * (v["height"] ?: 0.0)) / (v["creatinine"] ?: 1.0)
                CalcResult(n(gfr, 0), "mL/min/1.73m²", numeric = roundTo(gfr, 0))
            },
        ),
        CalcDef(
            id = "mean_arterial_pressure", name = "Mean Arterial Pressure", desc = "MAP from systolic and diastolic blood pressure", group = CRITICAL,
            fields = listOf(
                num("sbp", "Systolic BP", "mmHg"),
                num("dbp", "Diastolic BP", "mmHg"),
            ),
            compute = { v ->
                val map = ((v["sbp"] ?: 0.0) + 2.0 * (v["dbp"] ?: 0.0)) / 3.0
                CalcResult(n(map, 0), "mmHg", numeric = roundTo(map, 0))
            },
            bands = listOf(
                band(null, 65.0, "<65 mmHg — low perfusion pressure"),
                band(65.0, 105.0, "Typical target range"),
                band(105.0, null, "Elevated MAP"),
            ),
        ),
        CalcDef(
            id = "shock_index", name = "Shock Index", desc = "Heart rate divided by systolic blood pressure", group = CRITICAL,
            fields = listOf(
                num("hr", "Heart rate", "bpm"),
                num("sbp", "Systolic BP", "mmHg"),
            ),
            compute = { v ->
                val si = (v["hr"] ?: 0.0) / (v["sbp"] ?: 1.0)
                CalcResult(n(si, 2), "", numeric = roundTo(si, 2))
            },
            bands = listOf(
                band(null, 0.7, "Lower shock index"),
                band(0.7, 0.9, "Borderline"),
                band(0.9, null, "Elevated — consider shock physiology"),
            ),
        ),
        CalcDef(
            id = "parkland", name = "Parkland Formula", desc = "Initial burn resuscitation crystalloid estimate", group = CRITICAL,
            fields = listOf(
                num("weight", "Weight", "kg"),
                num("tbsa", "Burn size", "% TBSA"),
            ),
            compute = { v ->
                val total = 4.0 * (v["weight"] ?: 0.0) * (v["tbsa"] ?: 0.0)
                CalcResult(
                    n(total, 0), "mL in first 24 h",
                    "${n(total / 2.0, 0)} mL first 8 h, ${n(total / 2.0, 0)} mL next 16 h",
                    numeric = roundTo(total, 0),
                )
            },
        ),
        CalcDef(
            id = "bicarbonate_deficit", name = "Bicarbonate Deficit", desc = "Estimated bicarbonate replacement deficit", group = ACID,
            fields = listOf(
                num("weight", "Weight", "kg"),
                num("current", "Current bicarbonate", "mEq/L"),
                num("target", "Target bicarbonate", "mEq/L", default = 24.0, optional = true),
                sel("volume", "Distribution volume", 0.5 to "0.5 × weight", 0.4 to "0.4 × weight", 0.6 to "0.6 × weight"),
            ),
            compute = { v ->
                val deficit = max(
                    0.0,
                    (v["volume"] ?: 0.5) * (v["weight"] ?: 0.0) *
                        ((v["target"] ?: 24.0) - (v["current"] ?: 0.0)),
                )
                CalcResult(
                    n(deficit, 0), "mEq",
                    "Estimate only; reassess with serial blood gases/chemistry.",
                    numeric = roundTo(deficit, 0),
                )
            },
        ),
        CalcDef(
            id = "perc", name = "PERC Rule", desc = "Pulmonary Embolism Rule-out Criteria", group = RISK,
            fields = listOf(
                sel("age50", "Age ≥50", 0.0 to "No", 1.0 to "Yes"),
                sel("hr100", "Heart rate ≥100", 0.0 to "No", 1.0 to "Yes"),
                sel("spo2", "O2 saturation <95%", 0.0 to "No", 1.0 to "Yes"),
                sel("leg", "Unilateral leg swelling", 0.0 to "No", 1.0 to "Yes"),
                sel("hemoptysis", "Hemoptysis", 0.0 to "No", 1.0 to "Yes"),
                sel("surgery", "Recent surgery or trauma", 0.0 to "No", 1.0 to "Yes"),
                sel("prior", "Prior PE or DVT", 0.0 to "No", 1.0 to "Yes"),
                sel("hormone", "Hormone use", 0.0 to "No", 1.0 to "Yes"),
            ),
            compute = { v ->
                val count = v.values.sum().toInt()
                CalcResult(
                    if (count == 0) "PERC negative" else "PERC positive", "",
                    "$count criteria present",
                    numeric = count.toDouble(),
                )
            },
        ),
        CalcDef(
            id = "ldl_calculated", name = "LDL Calculated", desc = "Friedewald estimated LDL cholesterol", group = RISK,
            fields = listOf(
                num("tc", "Total cholesterol", "mg/dL"),
                num("hdl", "HDL cholesterol", "mg/dL"),
                num("tg", "Triglycerides", "mg/dL"),
            ),
            compute = { v ->
                val ldl = (v["tc"] ?: 0.0) - (v["hdl"] ?: 0.0) - (v["tg"] ?: 0.0) / 5.0
                CalcResult(
                    n(ldl, 1), "mg/dL",
                    if ((v["tg"] ?: 0.0) >= 400.0)
                        "Friedewald estimate is unreliable when triglycerides are ≥400 mg/dL."
                    else "Friedewald equation.",
                    numeric = roundTo(ldl, 1),
                )
            },
        ),
        CalcDef(
            id = "free_water_deficit", name = "Free Water Deficit", desc = "Estimated free water deficit in hypernatremia", group = ACID,
            fields = listOf(
                num("weight", "Weight", "kg"),
                num("sodium", "Current sodium", "mEq/L"),
                num("target", "Target sodium", "mEq/L", default = 140.0, optional = true),
                sel(
                    "tbw", "TBW fraction",
                    0.6 to "0.6 adult male / child",
                    0.5 to "0.5 adult female / older male",
                    0.45 to "0.45 older female",
                ),
            ),
            compute = { v ->
                val liters = max(
                    0.0,
                    (v["tbw"] ?: 0.6) * (v["weight"] ?: 0.0) *
                        (((v["sodium"] ?: 0.0) / (v["target"] ?: 140.0)) - 1.0),
                )
                CalcResult(n(liters, 2), "L", numeric = roundTo(liters, 2))
            },
        ),
        CalcDef(
            id = "sodium_deficit", name = "Sodium Deficit", desc = "Estimated sodium deficit in hyponatremia", group = ACID,
            fields = listOf(
                num("weight", "Weight", "kg"),
                num("current", "Current sodium", "mEq/L"),
                num("target", "Target sodium", "mEq/L", default = 135.0, optional = true),
                sel(
                    "tbw", "TBW fraction",
                    0.6 to "0.6 adult male / child",
                    0.5 to "0.5 adult female / older male",
                    0.45 to "0.45 older female",
                ),
            ),
            compute = { v ->
                val deficit = max(
                    0.0,
                    ((v["target"] ?: 135.0) - (v["current"] ?: 0.0)) *
                        (v["weight"] ?: 0.0) * (v["tbw"] ?: 0.6),
                )
                CalcResult(n(deficit, 0), "mEq Na", numeric = roundTo(deficit, 0))
            },
        ),
        CalcDef(
            id = "fib4", name = "FIB-4 Index", desc = "Noninvasive estimate of liver fibrosis", group = RISK,
            fields = listOf(
                num("age", "Age", "years"),
                num("ast", "AST", "U/L"),
                num("alt", "ALT", "U/L"),
                num("platelets", "Platelet count", "10^3/uL"),
            ),
            compute = { v ->
                val age = v["age"] ?: 0.0
                val score = (age * (v["ast"] ?: 0.0)) /
                    ((v["platelets"] ?: 1.0) * sqrt(v["alt"] ?: 1.0))
                val label = when {
                    age <= 35.0 -> "Use alternative fibrosis assessment; less reliable at age ≤35"
                    age < 65.0 -> when {
                        score < 1.3 -> "Advanced fibrosis excluded"
                        score <= 2.67 -> "Further investigation needed"
                        else -> "Advanced fibrosis likely"
                    }
                    else -> when {
                        score < 2.0 -> "Advanced fibrosis excluded"
                        score <= 2.67 -> "Further investigation needed"
                        else -> "Advanced fibrosis likely"
                    }
                }
                CalcResult(n(score, 2), "points", label, numeric = roundTo(score, 2))
            },
            bands = listOf(
                band(null, 1.45, "<1.45 — approximate Ishak 0–1"),
                band(1.45, 3.25, "1.45–3.25 — indeterminate by original validation"),
                band(3.25, null, ">3.25 — approximate Ishak 4–6"),
            ),
        ),
    )

    private val byId: Map<String, CalcDef> = all.associateBy { it.id }

    fun byId(id: String): CalcDef? = byId[id]

    val groups: List<String> = all.map { it.group }.distinct()

    fun inGroup(group: String): List<CalcDef> = all.filter { it.group == group }
}
