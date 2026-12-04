package com.prism.glass.ble

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Nordic-UART packet framing for the WA37V1.
 * EVIDENCE: decompiled from the user's own companion APK (NordicUartProtocol) and cross-checked with the
 * third-party boat-watch README opcodes. Not yet verified by this project on the physical watch.
 * Frame: [group, command, len_lo, len_hi] + payload, len = payload size + 4, payload <= 146 bytes.
 */
object Nordic {
    const val MAX_PAYLOAD = 146

    class Frame(val group: Int, val command: Int, val payload: ByteArray)

    fun frame(group: Int, cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        require(payload.size <= MAX_PAYLOAD) { "payload exceeds 146 bytes" }
        val n = payload.size + 4
        val head = byteArrayOf(group.toByte(), cmd.toByte(), (n and 255).toByte(), ((n shr 8) and 255).toByte())
        return head + payload
    }

    fun parse(b: ByteArray): Frame? {
        if (b.size < 4) return null
        val n = (b[2].toInt() and 255) or ((b[3].toInt() and 255) shl 8)
        if (n < 4 || n > b.size) return null
        return Frame(b[0].toInt() and 255, b[1].toInt() and 255, b.copyOfRange(4, n))
    }

    private fun clean(s: String): String {
        val sb = StringBuilder()
        for (ch in s) sb.append(if (ch.code < 32) ' ' else ch)
        return sb.toString()
    }

    private fun utf8Limit(s: String, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val bytes = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)
            if (out.size() + bytes.size > limit) break
            out.write(bytes)
            i += Character.charCount(cp)
        }
        return out.toByteArray()
    }

    fun battery(): ByteArray = frame(0, 0x08)
    fun clock24h(on: Boolean): ByteArray = frame(0, 0x82, byteArrayOf(if (on) 0 else 1))
    fun setPhoneType(): ByteArray = frame(0, 0x86, byteArrayOf(0))
    fun enableAppAlerts(): ByteArray = frame(2, 0x82, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F, 0))
    fun vibrate(): ByteArray = frame(4, 0x81, byteArrayOf(1, 1, 80, 40))
    fun liveHeartRate(on: Boolean): ByteArray = frame(1, 0x85, byteArrayOf(if (on) 1 else 2))
    fun liveSteps(on: Boolean): ByteArray = frame(1, 0x93, byteArrayOf(if (on) 1 else 2))

    fun selectFace(id: Int): ByteArray {
        require(id in 0..65535) { "face id must fit in uint16" }
        return frame(2, 0x8F, byteArrayOf((id and 255).toByte(), ((id shr 8) and 255).toByte()))
    }

    /** month is 1..12; offsetMinutes is the UTC offset of the phone's zone. */
    fun setTime(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int, offsetMinutes: Int): ByteArray {
        val a = Math.abs(offsetMinutes)
        val sign = if (offsetMinutes < 0) '-'.code else '+'.code
        return frame(
            0, 0x87,
            byteArrayOf(
                (year / 100).toByte(), (year % 100).toByte(), month.toByte(), day.toByte(),
                hour.toByte(), minute.toByte(), second.toByte(), sign.toByte(), (a / 60).toByte(), (a % 60).toByte()
            )
        )
    }

    fun setTimeNow(): ByteArray {
        val c = java.util.Calendar.getInstance()
        val off = c.timeZone.getOffset(c.timeInMillis) / 60000
        return setTime(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
            c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND), off)
    }

    fun notification(appType: Int, title: String, message: String): ByteArray {
        require(appType in 1..23) { "unsupported notification app type" }
        val body = ByteArrayOutputStream()
        body.write(appType)
        body.write(utf8Limit(clean(title), 40))
        body.write(0xFF)
        body.write(utf8Limit(clean(message), 104))
        return frame(2, 0x83, body.toByteArray())
    }

    fun liveHeartRateValue(f: Frame): Int? =
        if (f.group == 6 && f.command == 0x80 && f.payload.isNotEmpty()) (f.payload[0].toInt() and 255) else null

    /** steps plus two float32 extras whose units are NOT verified (probably distance and calories). */
    class LiveSteps(val steps: Int, val extra1: Int?, val extra2: Int?)

    fun liveStepsValue(f: Frame): LiveSteps? {
        if (f.group != 6 || f.command != 0x81 || f.payload.size < 4) return null
        val bb = ByteBuffer.wrap(f.payload).order(ByteOrder.LITTLE_ENDIAN)
        val steps = maxOf(bb.getInt(), 0)
        fun next(): Int? {
            if (bb.remaining() < 4) return null
            val v = bb.getFloat()
            return if (v.isNaN() || v.isInfinite() || v < 0f) null else v.toInt()
        }
        return LiveSteps(steps, next(), next())
    }

    fun hex(b: ByteArray): String = b.joinToString("") { String.format("%02x", it.toInt() and 255) }
}
