package com.prism.glass.ble

import java.util.UUID

class Blocked(message: String) : Exception(message)

/** Fail-closed gate: only frames whose (group, command) is registered below can leave the phone. */
object Safety {
    /** Every command this app may send. Evidence: user's companion APK + README opcode match; untested on hardware here. */
    val ALLOWED: Map<Int, String> = mapOf(
        0x0008 to "battery", 0x0087 to "time_sync", 0x0082 to "clock_24h", 0x0086 to "phone_type",
        0x0481 to "vibrate", 0x0282 to "notify_enable", 0x0283 to "notify", 0x028F to "face_switch",
        0x0185 to "heart_rate_live", 0x0193 to "steps_live"
    )

    /** Realtek OTA / DFU services and the characteristic reported to enter update mode. Never written. */
    private val BLOCKED_UUID16 = setOf("d0ff", "6287", "ffd1")

    fun checkFrame(frame: ByteArray) {
        if (frame.size < 4) throw Blocked("frame too short")
        val key = ((frame[0].toInt() and 255) shl 8) or (frame[1].toInt() and 255)
        if (ALLOWED[key] == null) throw Blocked("unregistered opcode %04x refused".format(key))
        val n = (frame[2].toInt() and 255) or ((frame[3].toInt() and 255) shl 8)
        if (n != frame.size) throw Blocked("length field does not match frame size")
    }

    fun checkTarget(uuid: UUID) {
        val s = uuid.toString().lowercase()
        val short = s.substring(4, 8)
        if (short in BLOCKED_UUID16 || s.startsWith("0000d0ff") || s.startsWith("00006287") || s.startsWith("0000ffd1")) {
            throw Blocked("OTA/DFU characteristic refused: $uuid")
        }
        if (uuid != Uuids.NUS_WRITE) throw Blocked("only the Nordic UART write characteristic may be written")
    }
}
