package com.majorwhiskey.huntertripper.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TripperProtocolTest {

    @Test
    fun status_ist() {
        val pkt = TripperProtocol.encodeStatus(80u, 1795674600u, 330)
        assertEquals("0120070050E8D1076B4A01", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun status_negative_offset() {
        val pkt = TripperProtocol.encodeStatus(5u, 1795674600u, -210)
        assertEquals("0120070005E8D1076B2EFF", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun status_unknown() {
        val pkt = TripperProtocol.encodeStatus(
            TripperProtocol.UNKNOWN_BATT_PCT,
            TripperProtocol.UNKNOWN_UNIX_TIME,
            330
        )
        assertEquals("01200700FF000000004A01", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_text_basic() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 1u,
            distM = 300u,
            etaMin = 12u,
            remainingM = 4200u,
            instr = "Turn left onto MG Road"
        )
        assertEquals(
            "01012100012C0100000C00681000005475726E206C656674206F6E746F204D4720526F6164",
            TripperProtocol.toUpperHex(pkt)
        )
    }

    @Test
    fun nav_text_unknown_numbers() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 2u,
            distM = TripperProtocol.UNKNOWN_DIST_M,
            etaMin = TripperProtocol.UNKNOWN_ETA_MIN,
            remainingM = TripperProtocol.UNKNOWN_REMAINING_M,
            instr = "Head north"
        )
        assertEquals(
            "0101150002FFFFFFFFFFFFFFFFFFFF48656164206E6F727468",
            TripperProtocol.toUpperHex(pkt)
        )
    }

    @Test
    fun nav_text_no_data() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 0u,
            distM = TripperProtocol.UNKNOWN_DIST_M,
            etaMin = TripperProtocol.UNKNOWN_ETA_MIN,
            remainingM = TripperProtocol.UNKNOWN_REMAINING_M,
            instr = ""
        )
        assertEquals("01010B0000FFFFFFFFFFFFFFFFFFFF", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_text_kannada() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 3u,
            distM = 1200u,
            etaMin = 25u,
            remainingM = 18500u,
            instr = "\u0CAC\u0CB2\u0C95\u0CCD\u0C95\u0CC6 \u0CA4\u0CBF\u0CB0\u0CC1\u0C97\u0CBF"
        )
        assertEquals(
            "0101300003B0040000190044480000E0B2ACE0B2B2E0B295E0B38DE0B295E0B38620E0B2A4E0B2BFE0B2B0E0B381E0B297E0B2BF",
            TripperProtocol.toUpperHex(pkt)
        )
    }

    @Test
    fun nav_text_max_len() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 4u,
            distM = 50u,
            etaMin = 1u,
            remainingM = 50u,
            instr = "Continue onto " + "x".repeat(82)
        )
        assertEquals(
            "01016B000432000000010032000000436F6E74696E7565206F6E746F20" + "78".repeat(82),
            TripperProtocol.toUpperHex(pkt)
        )
    }

    @Test
    fun nav_text_truncated_utf8() {
        val pkt = TripperProtocol.encodeNavText(
            iconSeq = 5u,
            distM = 800u,
            etaMin = 3u,
            remainingM = 900u,
            instr = "x".repeat(94) + "\u0C95"
        )
        assertEquals(
            "010169000520030000030084030000" + "78".repeat(94),
            TripperProtocol.toUpperHex(pkt)
        )
    }

    @Test
    fun nav_end() {
        assertEquals("01030000", TripperProtocol.toUpperHex(TripperProtocol.encodeNavEnd()))
    }

    @Test
    fun call_ascii() {
        val pkt = TripperProtocol.encodeCall("Amma")
        assertEquals("01100400416D6D61", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun call_kannada() {
        val pkt = TripperProtocol.encodeCall("\u0C85\u0CAE\u0CCD\u0CAE")
        assertEquals("01100C00E0B285E0B2AEE0B38DE0B2AE", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun call_truncated_utf8() {
        val pkt = TripperProtocol.encodeCall("y".repeat(47) + "\u00E9")
        assertEquals("01102F00" + "79".repeat(47), TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_icon_arrow_chunk0() {
        val pkt = TripperProtocol.encodeNavIconChunk(1u, 0, 4, TripperProtocol.fromHex(CHUNK0_DATA))
        assertEquals("01028300010004$CHUNK0_DATA", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_icon_arrow_chunk1() {
        val pkt = TripperProtocol.encodeNavIconChunk(1u, 1, 4, TripperProtocol.fromHex(CHUNK1_DATA))
        assertEquals("01028300010104$CHUNK1_DATA", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_icon_arrow_chunk2() {
        val pkt = TripperProtocol.encodeNavIconChunk(1u, 2, 4, TripperProtocol.fromHex(CHUNK2_DATA))
        assertEquals("01028300010204$CHUNK2_DATA", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_icon_arrow_chunk3() {
        val pkt = TripperProtocol.encodeNavIconChunk(1u, 3, 4, TripperProtocol.fromHex(CHUNK3_DATA))
        assertEquals("01028300010304$CHUNK3_DATA", TripperProtocol.toUpperHex(pkt))
    }

    @Test
    fun nav_icon_split_and_sha256_digest() {
        val bitmap = TripperProtocol.fromHex(CHUNK0_DATA + CHUNK1_DATA + CHUNK2_DATA + CHUNK3_DATA)
        val chunks = TripperProtocol.encodeNavIconChunks(1u, bitmap)
        assertEquals(4, chunks.size)
        assertEquals("01028300010004$CHUNK0_DATA", TripperProtocol.toUpperHex(chunks[0]))
        assertEquals("01028300010104$CHUNK1_DATA", TripperProtocol.toUpperHex(chunks[1]))
        assertEquals("01028300010204$CHUNK2_DATA", TripperProtocol.toUpperHex(chunks[2]))
        assertEquals("01028300010304$CHUNK3_DATA", TripperProtocol.toUpperHex(chunks[3]))

        val digest1 = TripperProtocol.sha256Hex(bitmap)
        assertEquals(64, digest1.length)
        val mutated = bitmap.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
        assertNotEquals(digest1, TripperProtocol.sha256Hex(mutated))
    }

    companion object {
        private const val CHUNK0_DATA =
            "0000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000000000" +
                "0000000000000000000000000000000000000000000000000000000000020000" +
                "00000000000300000000000000038000000000000003C000000000000003E000"
        private const val CHUNK1_DATA =
            "000000000003F000000000000003F800000000000003FC00000000000003FE00" +
                "0003FFFFFFFFFF000003FFFFFFFFFF800003FFFFFFFFFFC00003FFFFFFFFFFE0" +
                "0003FFFFFFFFFFF00003FFFFFFFFFFF80003FFFFFFFFFFFC0003FFFFFFFFFFF8" +
                "0003FFFFFFFFFFF00003FFFFFFFFFFE00003FFFFFFFFFFC00003FFFFFFFFFF80"
        private const val CHUNK2_DATA =
            "0003FFC00003FF000003FFC00003FE000003FFC00003FC000003FFC00003F800" +
                "0003FFC00003F0000003FFC00003E0000003FFC00003C0000003FFC000038000" +
                "0003FFC0000300000003FFC0000200000003FFC0000000000003FFC000000000" +
                "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000"
        private const val CHUNK3_DATA =
            "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
                "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
                "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
                "0000000000000000000000000000000000000000000000000000000000000000"
    }
}
