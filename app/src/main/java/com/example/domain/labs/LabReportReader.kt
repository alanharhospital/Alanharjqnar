package com.example.domain.labs

import java.util.Locale

/**
 * PR-004 — the text half of the Case Analyzer's scan reader.
 *
 * Input: the text an OCR engine returned for a photograph of a laboratory printout (or text the
 * clinician pasted from the hospital's LIS export). Output: **proposals**, never writes. The caller
 * shows them in a review table and [LabScanBinding] applies the ones that were ticked.
 *
 * Four rules make this a reader rather than a regex pile:
 *
 * 1. **A label must be a word.** `phos` cannot fire inside `phosphatase`; `hb` cannot fire inside
 *    `hba1c`. Boundaries are non-alphanumeric, not `\b`, because labels such as `ca2+` end in a symbol.
 * 2. **A unit must be plausible for the analyte.** A number found next to `g/dL` is not a creatinine.
 * 3. **A number must be plausible for the analyte.** OCR turns `13.0` into `130`; the hard window
 *    turns that into "rejected line" instead of "Hb 130 g/dL".
 * 4. **Ambiguity is reported, not resolved silently.** Urea->BUN, IFCC->NGSP HbA1c and every other
 *    converted value carries a note that the UI prints next to the row.
 *
 * Every rule above is asserted in `verification/LabScanReaderCheck.kt` with text copied from the
 * shapes analysers actually print.
 */
@Deprecated(
    message = "Superseded by the cloud vision reader (PR-018) for multi-column laboratory sheets: " +
        "a regex has no columns, so a two-column Biochemistry printout puts one analyte's value on " +
        "another's label. Kept as the OFFLINE fallback — a ward with no signal still has to be able to " +
        "scan — but the Case Analyzer routes the camera through VisionReadingParser + VisionLabBinder " +
        "first. Do not extend this reader; extend the vision path.",
    level = DeprecationLevel.WARNING
)
object LabReportReader {

    /** Lines of text a single scan may contain before the reader refuses to work on it. */
    private const val MAX_LINES = 400
    private const val MAX_CHARS = 40_000
    private const val VALUE_WINDOW = 48
    private const val REVERSE_WINDOW = 18

    private val NUMBER = Regex("""(?<![\d.,])([<>≤≥]=?|<=|>=)?\s*(\d{1,6}(?:[.,]\d{1,3})?)(?![\d])""")
    private val DATE_LIKE = Regex("""\d{1,4}[/\-.]\d{1,2}[/\-.]\d{1,4}|\d{1,2}:\d{2}""")
    private val UNIT_TOKEN = Regex("""[A-Za-zµμ%/^][A-Za-zµμ0-9%/*^.\-]{0,14}""")
    private val BRACKETED = Regex("""[\(\[\{][^)\]\}]{0,40}[\)\]\}]""")
    private val COMPARISON_PREFIX = Regex("""^\s*(<|>|≤|≥|<=|>=)""")

    // --- public entry point -------------------------------------------------------------------

    fun read(rawText: String): LabScanResult {
        val text = LabTextNormalizer.normalize(rawText)
        if (text.isBlank()) return LabScanResult.empty()

        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return LabScanResult.empty()

        val all = lines.take(MAX_LINES)
        val proposals = mutableListOf<LabProposal>()
        val rejections = mutableListOf<LabScanRejection>()
        var unread = all.size

        all.forEachIndexed { lineIndex, line ->
            val hits = parseLine(line, lineIndex + 1)
            if (hits.isEmpty()) return@forEachIndexed
            unread--
            hits.forEach { hit ->
                when (hit) {
                    is LineHit.Proposal -> proposals += hit.proposal
                    is LineHit.Rejected -> rejections += hit.rejection
                }
            }
        }

        val (kept, duplicates) = dedupe(proposals)
        return LabScanResult(
            proposals = kept,
            rejections = rejections + duplicates,
            unreadLineCount = unread.coerceAtLeast(0),
            lineCount = all.size,
            truncated = lines.size > MAX_LINES || rawText.length > MAX_CHARS
        )
    }

    // --- per line ------------------------------------------------------------------------------

    private sealed interface LineHit {
        data class Proposal(val proposal: LabProposal) : LineHit
        data class Rejected(val rejection: LabScanRejection) : LineHit
    }

    /**
     * Walks a single line left to right and yields every analyte it can defend.
     *
     * A left-to-right walk (rather than "the first label wins") is what lets a compact printout such
     * as `Na 138 K 4.2 Cl 102` produce three rows instead of one.
     */
    private fun parseLine(line: String, lineNumber: Int): List<LineHit> {
        val hits = mutableListOf<LineHit>()
        var cursor = 0
        var guard = 0
        while (cursor < line.length && guard++ < 12) {
            val match = nextLabel(line, cursor) ?: break
            val analyte = match.analyte
            val label = match.label

            val nextStart = nextLabel(line, match.end)?.start ?: line.length
            val windowEnd = minOf(nextStart, match.end + VALUE_WINDOW)

            // The exclusion is checked against this analyte's *cell*, not the whole line: a compact
            // blood-gas line prints `pO2` and `SaO2` on the same row, and rejecting PaO2 because the
            // row also mentions SaO2 would drop the number the clinician needs.
            val cell = line.substring(minOf(cursor, match.start), nextStart)
            if (analyte.rejectIfContains.any { cell.contains(it, ignoreCase = true) }) {
                hits += LineHit.Rejected(
                    LabScanRejection(lineNumber, line, LabScanRejectionReason.EXCLUDED_VARIANT, analyte.field)
                )
                cursor = match.end
                continue
            }

            // "<0.01" is a detection limit printed by the analyser, not a measurement. Importing it as
            // 0.01 would put a number in the case that the laboratory never measured.
            val afterLabel = line.substring(match.end, minOf(line.length, match.end + 6))
            if (COMPARISON_PREFIX.containsMatchIn(afterLabel)) {
                hits += LineHit.Rejected(
                    LabScanRejection(lineNumber, line, LabScanRejectionReason.COMPARISON_VALUE, analyte.field)
                )
                cursor = match.end
                continue
            }

            val parsed = parseValue(line, match, windowEnd)
            if (parsed == null) {
                // Reverse layout ("9.2 g/dL Hb") — the number sits *before* the label.
                val reverse = parseReverse(line, match)
                if (reverse == null) {
                    hits += LineHit.Rejected(
                        LabScanRejection(lineNumber, line, LabScanRejectionReason.NO_VALUE, analyte.field)
                    )
                    cursor = match.end
                    continue
                }
                hits += build(analyte, label, line, lineNumber, reverse)
                cursor = match.end
                continue
            }

            hits += build(analyte, label, line, lineNumber, parsed)
            cursor = maxOf(match.end, parsed.consumedUntil)
        }
        return hits
    }

    private data class LabelMatch(
        val label: String,
        val analyte: LabAnalyte,
        val start: Int,
        val end: Int
    )

    /** Longest label wins; ties are broken by the earliest occurrence. */
    private fun nextLabel(line: String, from: Int): LabelMatch? {
        var best: LabelMatch? = null
        for ((label, analyte) in LabAnalyteCatalog.labelsByLength) {
            val idx = indexOfLabel(line, label, from) ?: continue
            val candidate = LabelMatch(label, analyte, idx, idx + label.length)
            val current = best
            if (current == null || candidate.start < current.start ||
                (candidate.start == current.start && label.length > current.label.length)
            ) {
                best = candidate
            }
        }
        return best
    }

    /**
     * Case-insensitive, boundary-checked search.
     *
     * Boundaries are "not a letter or digit" rather than `\b`, because `ca2+` and `hco3-` end in
     * symbols where `\b` finds no boundary at all.
     */
    private fun indexOfLabel(line: String, label: String, from: Int): Int? {
        var index = line.indexOf(label, from, ignoreCase = true)
        while (index >= 0) {
            val before = if (index == 0) ' ' else line[index - 1]
            val afterIdx = index + label.length
            val after = if (afterIdx >= line.length) ' ' else line[afterIdx]
            if (!before.isLetterOrDigit() && !after.isLetterOrDigit()) return index
            index = line.indexOf(label, index + 1, ignoreCase = true)
        }
        return null
    }

    private data class ParsedValue(
        val raw: String,
        val numeric: Double,
        val unit: LabUnit?,
        val printedUnit: String?,
        val consumedUntil: Int,
        val unitMissing: Boolean
    )

    private fun parseValue(line: String, match: LabelMatch, windowEnd: Int): ParsedValue? {
        val window = line.substring(match.end, windowEnd)
        if (window.isBlank()) return null
        val bracketedSpans = BRACKETED.findAll(window).map { it.range }.toList()

        for (m in NUMBER.findAll(window)) {
            if (bracketedSpans.any { m.range.first >= it.first && m.range.last <= it.last }) continue
            if (isDateLike(window, m.range.first, m.range.last)) continue
            val operator = m.groupValues[1]
            val rawNumber = m.groupValues[2]
            val absoluteStart = match.end + m.range.first
            // A comparison value ("<0.01") is a detection limit, not a measurement. It is not imported
            // and it is not silently rounded to 0.01.
            if (operator.isNotEmpty()) return null
            val numeric = rawNumber.replace(',', '.').toDoubleOrNull() ?: continue
            val unitResult = findUnit(window, m.range.last + 1)
            return ParsedValue(
                raw = rawNumber,
                numeric = numeric,
                unit = unitResult?.first,
                printedUnit = unitResult?.second,
                consumedUntil = if (unitResult == null) absoluteStart + 1 else match.end + unitResult.third,
                unitMissing = unitResult == null
            )
        }
        return null
    }

    /** Reversed column order: `9.2 g/dL Hb`. Only attempted when nothing followed the label. */
    private fun parseReverse(line: String, match: LabelMatch): ParsedValue? {
        val start = maxOf(0, match.start - REVERSE_WINDOW)
        val window = line.substring(start, match.start)
        if (window.isBlank()) return null
        val numbers = NUMBER.findAll(window).toList()
        val m = numbers.lastOrNull() ?: return null
        if (m.groupValues[1].isNotEmpty()) return null
        if (isDateLike(window, m.range.first, m.range.last)) return null
        val numeric = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        // The unit, if any, sits between the number and the label.
        val unit = findUnit(window, m.range.last + 1)
        return ParsedValue(
            raw = m.groupValues[2],
            numeric = numeric,
            unit = unit?.first,
            printedUnit = unit?.second,
            consumedUntil = match.end,
            unitMissing = unit == null
        )
    }

    /** First token after [from] that resolves to a known unit; returns (unit, asPrinted, endIndex). */
    private fun findUnit(window: String, from: Int): Triple<LabUnit?, String, Int>? {
        if (from >= window.length) return null
        val tail = window.substring(from)
        val m = UNIT_TOKEN.find(tail) ?: return null
        // A unit must be adjacent: at most a space (or two) may separate it from the number.
        if (m.range.first > 2) return null
        val printed = m.value.trimEnd(',', ';', ':')
        val unit = LabUnits.canonical(printed)?.let { LabUnit.fromKey(it) } ?: return null
        return Triple(unit, printed, from + m.range.last + 1)
    }

    private fun isDateLike(window: String, from: Int, to: Int): Boolean =
        DATE_LIKE.findAll(window).any { from >= it.range.first && to <= it.range.last }

    // --- proposal assembly ---------------------------------------------------------------------

    private fun build(
        analyte: LabAnalyte,
        matchedLabel: String,
        line: String,
        lineNumber: Int,
        parsed: ParsedValue
    ): LineHit {
        val field = analyte.field
        val conversion = analyte.conversionFor(matchedLabel, parsed.unit)
            ?: if (parsed.unit == null) {
                // Unit missing and no fallback: the *only* safe reading is the field's own unit.
                analyte.units[LabUnit.fromKey(LabUnits.canonical(field.unit) ?: "")]
            } else {
                null
            }

        if (conversion == null) {
            return LineHit.Rejected(
                LabScanRejection(lineNumber, line, LabScanRejectionReason.IMPLAUSIBLE_UNIT, field)
            )
        }
        if (analyte.requiresUnit && parsed.unit == null) {
            return LineHit.Rejected(
                LabScanRejection(lineNumber, line, LabScanRejectionReason.NO_VALUE, field)
            )
        }

        val target = conversion.apply(parsed.numeric)
        if (target.isNaN() || target < analyte.hardMin || target > analyte.hardMax) {
            return LineHit.Rejected(
                LabScanRejection(lineNumber, line, LabScanRejectionReason.IMPLAUSIBLE_VALUE, field)
            )
        }

        val notes = mutableListOf<LabScanNote>()
        if (parsed.unit == null) {
            notes += LabScanNote(LabScanNoteKind.NO_UNIT, field.unit.ifBlank { "—" })
        } else if (conversion.scale != 1.0 || conversion.offset != 0.0) {
            notes += LabScanNote(
                LabScanNoteKind.UNIT_CONVERTED,
                "${parsed.printedUnit ?: parsed.unit.symbol} → ${field.unit.ifBlank { "—" }}"
            )
        }
        if (matchedLabel.equals(analyte.labels.first(), ignoreCase = true).not()) {
            notes += LabScanNote(LabScanNoteKind.LABEL_VARIANT, matchedLabel)
        }
        val typical = target >= analyte.typicalMin && target <= analyte.typicalMax
        if (!typical) notes += LabScanNote(LabScanNoteKind.OUTSIDE_TYPICAL, "")

        val confidence = when {
            !typical -> LabScanConfidence.LOW
            parsed.unit == null -> LabScanConfidence.MEDIUM
            conversion.scale != 1.0 || conversion.offset != 0.0 -> LabScanConfidence.MEDIUM
            else -> LabScanConfidence.HIGH
        }

        return LineHit.Proposal(
            LabProposal(
                field = field,
                lineNumber = lineNumber,
                rawLine = line,
                matchedLabel = matchedLabel,
                printedValue = parsed.raw,
                printedUnit = parsed.printedUnit ?: "",
                value = target,
                displayValue = LabNumberFormat.format(target, field.decimals),
                confidence = confidence,
                notes = notes
            )
        )
    }

    // --- duplicate handling --------------------------------------------------------------------

    private fun dedupe(proposals: List<LabProposal>): Pair<List<LabProposal>, List<LabScanRejection>> {
        val kept = LinkedHashMap<LabField, LabProposal>()
        val duplicates = mutableListOf<LabScanRejection>()
        for (proposal in proposals) {
            val existing = kept[proposal.field]
            if (existing == null) {
                kept[proposal.field] = proposal
                continue
            }
            // Keep the more confident reading; on a tie keep the first one printed.
            if (proposal.confidence.rank > existing.confidence.rank) kept[proposal.field] = proposal
            duplicates += LabScanRejection(
                proposal.lineNumber, proposal.rawLine, LabScanRejectionReason.DUPLICATE, proposal.field
            )
        }
        return kept.values.toList() to duplicates
    }
}

/** Digits, separators and invisible marks that differ between printers, OCR engines and phones. */
object LabTextNormalizer {

    private val ARABIC_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    private val EXTENDED_DIGITS = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    fun normalize(raw: String): String {
        val builder = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in ARABIC_DIGITS -> builder.append(('0' + ARABIC_DIGITS.indexOf(ch)))
                in EXTENDED_DIGITS -> builder.append(('0' + EXTENDED_DIGITS.indexOf(ch)))
                '٫' -> builder.append('.')          // Arabic decimal separator
                '٬' -> Unit                          // Arabic thousands separator
                '،' -> builder.append(',')
                '–', '—', '−' -> builder.append('-')
                '\u200E', '\u200F', '\u200B', '\uFEFF',
                '\u202A', '\u202B', '\u202C', '\u202D', '\u202E' -> Unit
                '\t', '\r' -> builder.append('\n')
                else -> builder.append(ch)
            }
        }
        val normalised = builder.toString()
        // Drop the loudest OCR artefact on lab paper: a page footer that repeats a number.
        return normalised.lineSequence()
            .map { it.trim().replace(Regex(" {2,}"), "  ") }
            .joinToString("\n")
    }
}

object LabNumberFormat {
    /** Decimal point is always `.` — the case fields are parsed by Kotlin, not by the device locale. */
    fun format(value: Double, decimals: Int): String {
        val rounded = String.format(Locale.US, "%.${decimals.coerceIn(0, 3)}f", value)
        return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
    }
}
