package com.majorwhiskey.huntertripper.protocol

import java.security.MessageDigest

/**
 * Pure Kotlin encoder and framing helpers for Hunter Tripper BLE protocol v1.
 * Keep free of Android framework imports so all codec tests run on the host JVM.
 */
object TripperProtocol {
    const val PROTOCOL_VERSION: UByte = 0x01u

    const val TYPE_NAV_TEXT: UByte = 0x01u
    const val TYPE_NAV_ICON: UByte = 0x02u
    const val TYPE_NAV_END: UByte = 0x03u
    const val TYPE_CALL: UByte = 0x10u
    const val TYPE_STATUS: UByte = 0x20u

    const val UNKNOWN_DIST_M: UInt = 0xFFFFFFFFu
    const val UNKNOWN_REMAINING_M: UInt = 0xFFFFFFFFu
    const val UNKNOWN_ETA_MIN: UShort = 0xFFFFu
    const val UNKNOWN_BATT_PCT: UByte = 0xFFu
    const val UNKNOWN_UNIX_TIME: UInt = 0u

    const val MAX_INSTR_BYTES = 96
    const val MAX_CALLER_BYTES = 48
    const val MAX_PACKET_BYTES = 244

    const val ICON_WIDTH = 64
    const val ICON_HEIGHT = 64
    const val ICON_BITMAP_BYTES = 512
    const val ICON_CHUNK_COUNT = 4
    const val ICON_CHUNK_DATA_BYTES = 128

    private const val HEADER_BYTES = 4
    private const val NAV_TEXT_FIXED_BYTES = 11
    private const val NAV_ICON_FIXED_BYTES = 3
    private const val STATUS_PAYLOAD_BYTES = 7
    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    fun encodeNavText(
        iconSeq: UByte,
        distM: UInt,
        etaMin: UShort,
        remainingM: UInt,
        instr: String
    ): ByteArray {
        val instrBytes = truncateUtf8(instr, MAX_INSTR_BYTES)
        val payloadLen = NAV_TEXT_FIXED_BYTES + instrBytes.size
        val out = ByteArray(HEADER_BYTES + payloadLen)
        writeHeader(out, TYPE_NAV_TEXT, payloadLen)
        var pos = HEADER_BYTES
        out[pos++] = iconSeq.toByte()
        writeUInt32Le(out, pos, distM)
        pos += 4
        writeUInt16Le(out, pos, etaMin)
        pos += 2
        writeUInt32Le(out, pos, remainingM)
        pos += 4
        instrBytes.copyInto(out, destinationOffset = pos)
        return out
    }

    fun encodeNavIconChunk(
        iconSeq: UByte,
        chunkIdx: Int,
        chunkCnt: Int,
        data: ByteArray
    ): ByteArray {
        require(chunkCnt == ICON_CHUNK_COUNT) { "chunkCnt must be $ICON_CHUNK_COUNT, got $chunkCnt" }
        require(chunkIdx in 0 until ICON_CHUNK_COUNT) { "chunkIdx out of range: $chunkIdx" }
        require(data.size == ICON_CHUNK_DATA_BYTES) {
            "chunk data must be $ICON_CHUNK_DATA_BYTES bytes, got ${data.size}"
        }
        val payloadLen = NAV_ICON_FIXED_BYTES + ICON_CHUNK_DATA_BYTES
        val out = ByteArray(HEADER_BYTES + payloadLen)
        writeHeader(out, TYPE_NAV_ICON, payloadLen)
        out[4] = iconSeq.toByte()
        out[5] = chunkIdx.toByte()
        out[6] = chunkCnt.toByte()
        data.copyInto(out, destinationOffset = HEADER_BYTES + NAV_ICON_FIXED_BYTES)
        return out
    }

    fun encodeNavIconChunks(iconSeq: UByte, bitmap512: ByteArray): List<ByteArray> {
        require(bitmap512.size == ICON_BITMAP_BYTES) {
            "bitmap must be $ICON_BITMAP_BYTES bytes, got ${bitmap512.size}"
        }
        return List(ICON_CHUNK_COUNT) { chunkIdx ->
            val start = chunkIdx * ICON_CHUNK_DATA_BYTES
            val chunk = bitmap512.copyOfRange(start, start + ICON_CHUNK_DATA_BYTES)
            encodeNavIconChunk(iconSeq, chunkIdx, ICON_CHUNK_COUNT, chunk)
        }
    }

    fun encodeNavEnd(): ByteArray {
        val out = ByteArray(HEADER_BYTES)
        writeHeader(out, TYPE_NAV_END, 0)
        return out
    }

    fun encodeCall(caller: String): ByteArray {
        val callerBytes = truncateUtf8(caller, MAX_CALLER_BYTES)
        val out = ByteArray(HEADER_BYTES + callerBytes.size)
        writeHeader(out, TYPE_CALL, callerBytes.size)
        callerBytes.copyInto(out, destinationOffset = HEADER_BYTES)
        return out
    }

    fun encodeStatus(
        phoneBattPct: UByte,
        unixTime: UInt,
        utcOffsetMin: Short
    ): ByteArray {
        val out = ByteArray(HEADER_BYTES + STATUS_PAYLOAD_BYTES)
        writeHeader(out, TYPE_STATUS, STATUS_PAYLOAD_BYTES)
        out[4] = phoneBattPct.toByte()
        writeUInt32Le(out, 5, unixTime)
        writeInt16Le(out, 9, utcOffsetMin)
        return out
    }

    fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        if (maxBytes <= 0 || text.isEmpty()) return ByteArray(0)
        val full = text.toByteArray(Charsets.UTF_8)
        if (full.size <= maxBytes) return full
        var end = maxBytes
        // Walk back past UTF-8 continuation bytes (10xxxxxx) so multi-byte code points stay whole.
        while (end > 0 && (full[end].toInt() and 0xC0) == 0x80) {
            end--
        }
        return full.copyOfRange(0, end)
    }

    fun sha256Bytes(data: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(data)
    }

    fun sha256Hex(data: ByteArray): String = toUpperHex(sha256Bytes(data))

    fun toUpperHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    fun fromHex(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Hex string must have even length" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex character at index ${i * 2}" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun writeHeader(dst: ByteArray, type: UByte, payloadLen: Int) {
        require(payloadLen in 0..(MAX_PACKET_BYTES - HEADER_BYTES)) {
            "Payload length out of range: $payloadLen"
        }
        dst[0] = PROTOCOL_VERSION.toByte()
        dst[1] = type.toByte()
        dst[2] = (payloadLen and 0xFF).toByte()
        dst[3] = ((payloadLen ushr 8) and 0xFF).toByte()
    }

    private fun writeUInt16Le(dst: ByteArray, offset: Int, value: UShort) {
        val v = value.toInt()
        dst[offset] = (v and 0xFF).toByte()
        dst[offset + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun writeInt16Le(dst: ByteArray, offset: Int, value: Short) {
        val v = value.toInt()
        dst[offset] = (v and 0xFF).toByte()
        dst[offset + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun writeUInt32Le(dst: ByteArray, offset: Int, value: UInt) {
        dst[offset] = (value and 0xFFu).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFFu).toByte()
        dst[offset + 2] = ((value shr 16) and 0xFFu).toByte()
        dst[offset + 3] = ((value shr 24) and 0xFFu).toByte()
    }
}
