package com.prism.glass.ble

import java.util.UUID

object Uuids {
    private fun short(v: Int): UUID = UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", v))

    val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    val NUS_WRITE: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")   // phone -> watch
    val NUS_NOTIFY: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")  // watch -> phone
    val BATTERY_SERVICE: UUID = short(0x180F)
    val BATTERY_LEVEL: UUID = short(0x2A19)
    val CCCD: UUID = short(0x2902)
}
