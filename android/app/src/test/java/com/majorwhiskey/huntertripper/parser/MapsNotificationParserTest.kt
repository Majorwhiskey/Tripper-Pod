package com.majorwhiskey.huntertripper.parser

import com.majorwhiskey.huntertripper.protocol.TripperProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

class MapsNotificationParserTest {

    @Test
    fun separated_maps_layout_full_nav() {
        val parsed = MapsNotificationParser.parse(
            title = "300 m",
            text = "Turn left onto MG Road",
            subText = "12 min \u00B7 4.2 km \u00B7 3:05 PM ETA",
            bigText = null,
            hasIcon = true
        )
        assertEquals(NavMode.FULL_NAV, parsed.mode)
        assertEquals(300u, parsed.distM)
        assertEquals(12.toUShort(), parsed.etaMin)
        assertEquals(4200u, parsed.remainingM)
        assertEquals("Turn left onto MG Road", parsed.instr)
    }

    @Test
    fun separated_maps_layout_missing_icon_degrades_to_text_only() {
        val parsed = MapsNotificationParser.parse(
            title = "1.2 km",
            text = "Keep right toward NICE Road",
            subText = "1 hr 25 min \u00B7 48.5 km",
            bigText = null,
            hasIcon = false
        )
        assertEquals(NavMode.TEXT_ONLY, parsed.mode)
        assertEquals(1200u, parsed.distM)
        assertEquals(85.toUShort(), parsed.etaMin)
        assertEquals(48500u, parsed.remainingM)
        assertEquals("Keep right toward NICE Road", parsed.instr)
    }

    @Test
    fun combined_title_format_parses_distance_and_instruction() {
        val parsed = MapsNotificationParser.parse(
            title = "300 m \u00B7 Turn left onto MG Road",
            text = "",
            subText = "12 min \u00B7 4.2 km",
            bigText = null,
            hasIcon = false
        )
        assertEquals(NavMode.TEXT_ONLY, parsed.mode)
        assertEquals(300u, parsed.distM)
        assertEquals(12.toUShort(), parsed.etaMin)
        assertEquals(4200u, parsed.remainingM)
        assertEquals("Turn left onto MG Road", parsed.instr)
    }

    @Test
    fun imperial_and_comma_decimal_units_convert_to_meters() {
        assertEquals(805u, MapsNotificationParser.parseDistanceMeters("0.5 mi"))
        assertEquals(152u, MapsNotificationParser.parseDistanceMeters("500 ft"))
        assertEquals(1200u, MapsNotificationParser.parseDistanceMeters("1,2 km"))
        assertEquals(1200u, MapsNotificationParser.parseDistanceMeters("1,200 m"))
    }

    @Test
    fun meters_are_not_misread_as_eta_minutes() {
        assertEquals(TripperProtocol.UNKNOWN_ETA_MIN, MapsNotificationParser.parseEtaMinutes("300 m"))
        assertEquals(65.toUShort(), MapsNotificationParser.parseEtaMinutes("1 h 5 m"))
        assertEquals(120.toUShort(), MapsNotificationParser.parseEtaMinutes("2 hrs"))
    }

    @Test
    fun missing_numbers_degrade_to_unknown_sentinels_text_only() {
        val parsed = MapsNotificationParser.parse(
            title = "Head north",
            text = "",
            subText = "",
            bigText = null,
            hasIcon = false
        )
        assertEquals(NavMode.TEXT_ONLY, parsed.mode)
        assertEquals(TripperProtocol.UNKNOWN_DIST_M, parsed.distM)
        assertEquals(TripperProtocol.UNKNOWN_ETA_MIN, parsed.etaMin)
        assertEquals(TripperProtocol.UNKNOWN_REMAINING_M, parsed.remainingM)
        assertEquals("Head north", parsed.instr)
    }

    @Test
    fun unparseable_notification_returns_no_data_packet_fields() {
        val parsed = MapsNotificationParser.parse(
            title = "---",
            text = "",
            subText = null,
            bigText = null,
            hasIcon = false
        )
        assertEquals(NavMode.NO_DATA, parsed.mode)
        assertEquals(TripperProtocol.UNKNOWN_DIST_M, parsed.distM)
        assertEquals(TripperProtocol.UNKNOWN_ETA_MIN, parsed.etaMin)
        assertEquals(TripperProtocol.UNKNOWN_REMAINING_M, parsed.remainingM)
        assertEquals("", parsed.instr)

        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 0u,
            distM = parsed.distM,
            etaMin = parsed.etaMin,
            remainingM = parsed.remainingM,
            instr = parsed.instr
        )
        assertEquals("01010B0000FFFFFFFFFFFFFFFFFFFF", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun big_text_fallback_used_when_text_is_blank() {
        val parsed = MapsNotificationParser.parse(
            title = "500 m",
            text = null,
            subText = "4 min \u00B7 1.8 km",
            bigText = "Take exit 3 onto Outer Ring Road",
            hasIcon = true
        )
        assertEquals(NavMode.FULL_NAV, parsed.mode)
        assertEquals(500u, parsed.distM)
        assertEquals(4.toUShort(), parsed.etaMin)
        assertEquals(1800u, parsed.remainingM)
        assertEquals("Take exit 3 onto Outer Ring Road", parsed.instr)
    }
}
