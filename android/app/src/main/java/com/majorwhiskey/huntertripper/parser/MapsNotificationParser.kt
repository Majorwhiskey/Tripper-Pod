package com.majorwhiskey.huntertripper.parser

import com.majorwhiskey.huntertripper.protocol.TripperProtocol
import kotlin.math.roundToLong

enum class NavMode {
    IDLE,
    FULL_NAV,
    TEXT_ONLY,
    NO_DATA
}

data class ParsedMapsNav(
    val mode: NavMode,
    val distM: UInt,
    val etaMin: UShort,
    val remainingM: UInt,
    val instr: String
)

/**
 * Pure Kotlin parser for Google Maps ongoing navigation notification strings.
 * Maps layouts are uncontracted, so parsing supports separated and combined
 * formats and degrades gracefully to TEXT_ONLY or NO_DATA.
 */
object MapsNotificationParser {

    private val DIST_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(km|m|mi|ft)\b""",
        RegexOption.IGNORE_CASE
    )

    // Require "min/mins" unless hours are present so "300 m" (meters) never parses as 300 minutes.
    private val ETA_REGEX = Regex(
        """\b(?:(\d+)\s*h(?:r|rs|our|ours)?(?:\s*(\d+)\s*m(?:in|ins)?\b)?|(\d+)\s*m(?:in|ins)\b)""",
        RegexOption.IGNORE_CASE
    )

    private val SEGMENT_SPLIT_REGEX = Regex("""\s*(?:\u00B7|\u2022|\||\n|\s-\s)\s*""")

    fun parse(
        title: String?,
        text: String?,
        subText: String?,
        bigText: String?,
        hasIcon: Boolean
    ): ParsedMapsNav {
        val cleanTitle = title?.trim().orEmpty()
        val cleanText = text?.trim().orEmpty()
        val cleanSub = subText?.trim().orEmpty()
        val cleanBig = bigText?.trim().orEmpty()

        val subEta = parseEtaMinutes(cleanSub)
        val subDist = parseDistanceMeters(cleanSub)

        val titleParts = splitParts(cleanTitle)
        val textParts = splitParts(cleanText)
        val bigParts = splitParts(cleanBig)

        var distM = TripperProtocol.UNKNOWN_DIST_M
        val instrCandidates = mutableListOf<String>()

        extractParts(titleParts, onDist = { if (distM == TripperProtocol.UNKNOWN_DIST_M) distM = it }, instrCandidates)
        extractParts(textParts, onDist = { if (distM == TripperProtocol.UNKNOWN_DIST_M) distM = it }, instrCandidates)
        if (instrCandidates.isEmpty()) {
            extractParts(bigParts, onDist = { if (distM == TripperProtocol.UNKNOWN_DIST_M) distM = it }, instrCandidates)
        }

        val instr = instrCandidates.firstOrNull().orEmpty()
        val etaMin = if (subEta != TripperProtocol.UNKNOWN_ETA_MIN) {
            subEta
        } else {
            parseEtaMinutes(cleanText).takeIf { it != TripperProtocol.UNKNOWN_ETA_MIN }
                ?: parseEtaMinutes(cleanTitle)
        }
        val remainingM = subDist

        if (instr.isEmpty() && distM == TripperProtocol.UNKNOWN_DIST_M) {
            return ParsedMapsNav(
                mode = NavMode.NO_DATA,
                distM = TripperProtocol.UNKNOWN_DIST_M,
                etaMin = TripperProtocol.UNKNOWN_ETA_MIN,
                remainingM = TripperProtocol.UNKNOWN_REMAINING_M,
                instr = ""
            )
        }

        val mode = if (hasIcon) NavMode.FULL_NAV else NavMode.TEXT_ONLY
        return ParsedMapsNav(
            mode = mode,
            distM = distM,
            etaMin = etaMin,
            remainingM = remainingM,
            instr = instr
        )
    }

    fun parseDistanceMeters(input: String?): UInt {
        if (input.isNullOrBlank()) return TripperProtocol.UNKNOWN_DIST_M
        val match = DIST_REGEX.find(input) ?: return TripperProtocol.UNKNOWN_DIST_M
        val rawNum = match.groupValues[1]
        val unit = match.groupValues[2].lowercase()
        val value = parseLocalizedNumber(rawNum) ?: return TripperProtocol.UNKNOWN_DIST_M

        val meters = when (unit) {
            "km" -> value * 1000.0
            "m" -> value
            "mi" -> value * 1609.344
            "ft" -> value * 0.3048
            else -> return TripperProtocol.UNKNOWN_DIST_M
        }
        if (meters < 0.0) return TripperProtocol.UNKNOWN_DIST_M
        val rounded = meters.roundToLong()
        return if (rounded >= 0xFFFFFFFEL) {
            0xFFFFFFFEu
        } else {
            rounded.toUInt()
        }
    }

    fun parseEtaMinutes(input: String?): UShort {
        if (input.isNullOrBlank()) return TripperProtocol.UNKNOWN_ETA_MIN
        val match = ETA_REGEX.find(input) ?: return TripperProtocol.UNKNOWN_ETA_MIN
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val minsWithHours = match.groupValues[2].toIntOrNull() ?: 0
        val minsOnly = match.groupValues[3].toIntOrNull() ?: 0
        val total = hours * 60 + minsWithHours + minsOnly
        if (total < 0) return TripperProtocol.UNKNOWN_ETA_MIN
        return total.coerceAtMost(0xFFFE).toUShort()
    }

    private fun splitParts(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(SEGMENT_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun extractParts(
        parts: List<String>,
        onDist: (UInt) -> Unit,
        instrCandidates: MutableList<String>
    ) {
        val textSegments = mutableListOf<String>()
        for (part in parts) {
            if (isPureDistance(part)) {
                onDist(parseDistanceMeters(part))
            } else if (!isPureSummaryMetric(part) && part.any { it.isLetterOrDigit() }) {
                textSegments += part
            }
        }
        if (textSegments.isNotEmpty()) {
            instrCandidates += textSegments.joinToString(" - ")
        }
    }

    private fun isPureDistance(part: String): Boolean {
        val match = DIST_REGEX.matchEntire(part.trim())
        return match != null
    }

    private fun isPureSummaryMetric(part: String): Boolean {
        val trimmed = part.trim()
        if (ETA_REGEX.matchEntire(trimmed) != null) return true
        return trimmed.endsWith("ETA", ignoreCase = true) && trimmed.any { it.isDigit() }
    }

    private fun parseLocalizedNumber(raw: String): Double? {
        val normalized = if (',' in raw && '.' !in raw) {
            val afterComma = raw.substringAfter(',')
            if (afterComma.length == 3) raw.replace(",", "") else raw.replace(',', '.')
        } else {
            raw.replace(",", "")
        }
        return normalized.toDoubleOrNull()
    }
}
