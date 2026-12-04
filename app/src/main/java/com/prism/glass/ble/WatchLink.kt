package com.prism.glass.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque

enum class LinkState { IDLE, SCANNING, CONNECTING, CONNECTED, FAILED }

class ScanDev(val name: String, val address: String, val rssi: Int)

interface LinkListener {
    fun onState(state: LinkState, detail: String)
    fun onScan(devices: List<ScanDev>)
    fun onReady()
    fun onFrame(frame: Nordic.Frame)
    fun onBattery(pct: Int)
    fun onLog(line: String)
}

/**
 * One BLE link to the watch. Writes are serialized through a queue (one GATT operation in flight), every
 * frame passes the Safety gate first, and OTA/DFU characteristics are never touched.
 */
@SuppressLint("MissingPermission")
class WatchLink(private val ctx: Context, private val listener: LinkListener) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var wantConnected = false
    private var retry = 0
    private var address: String? = null

    private val ops = ArrayDeque<() -> Boolean>()
    private var busy = false
    private val found = LinkedHashMap<String, ScanDev>()

    // ---------------------------------------------------------------- scan
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name ?: return
            if (!name.startsWith("PRISM_")) return
            found[result.device.address] = ScanDev(name, result.device.address, result.rssi)
            listener.onScan(found.values.toList())
        }

        override fun onScanFailed(errorCode: Int) {
            listener.onState(LinkState.FAILED, "Scan failed ($errorCode)")
        }
    }

    fun startScan() {
        val sc = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || sc == null) {
            listener.onState(LinkState.FAILED, "Bluetooth is off")
            return
        }
        found.clear()
        listener.onState(LinkState.SCANNING, "Looking for PRISM_ watches")
        try {
            sc.startScan(scanCb)
        } catch (e: SecurityException) {
            listener.onState(LinkState.FAILED, "Bluetooth permission missing")
            return
        }
        main.postDelayed({ stopScan() }, 12000)
    }

    fun stopScan() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCb)
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------------- connect
    fun connect(mac: String) {
        val ad = adapter
        if (ad == null || !ad.isEnabled) {
            listener.onState(LinkState.FAILED, "Bluetooth is off")
            return
        }
        stopScan()
        address = mac
        wantConnected = true
        listener.onState(LinkState.CONNECTING, "Connecting")
        val dev: BluetoothDevice = try {
            ad.getRemoteDevice(mac)
        } catch (e: IllegalArgumentException) {
            listener.onState(LinkState.FAILED, "Bad address")
            return
        }
        closeGatt()
        gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        wantConnected = false
        closeGatt()
        listener.onState(LinkState.IDLE, "Disconnected")
    }

    private fun closeGatt() {
        ops.clear(); busy = false; writeChar = null
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
    }

    private fun scheduleRetry() {
        val mac = address ?: return
        if (!wantConnected) return
        if (retry >= 6) {
            listener.onState(LinkState.FAILED, "Could not reconnect")
            return
        }
        val delay = minOf(30000L, 1000L shl retry)
        retry++
        listener.onLog("reconnect in ${delay / 1000}s")
        main.postDelayed({ if (wantConnected) connect(mac) }, delay)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                main.postDelayed({ try { g.discoverServices() } catch (_: Exception) {} }, 600)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeGatt()
                listener.onState(LinkState.CONNECTING, "Link lost")
                scheduleRetry()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val nus = g.getService(Uuids.NUS_SERVICE)
            val tx = nus?.getCharacteristic(Uuids.NUS_WRITE)
            val rx = nus?.getCharacteristic(Uuids.NUS_NOTIFY)
            if (nus == null || tx == null || rx == null) {
                listener.onState(LinkState.FAILED, "Nordic UART service not found")
                return
            }
            writeChar = tx
            enqueue { enableNotify(g, rx) }
            g.getService(Uuids.BATTERY_SERVICE)?.getCharacteristic(Uuids.BATTERY_LEVEL)?.let { bl ->
                enqueue { g.readCharacteristic(bl) }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            complete()
            if (d.characteristic.uuid == Uuids.NUS_NOTIFY) {
                retry = 0
                listener.onState(LinkState.CONNECTED, "Connected")
                listener.onReady()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) listener.onLog("write failed ($status)")
            complete()
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (c.uuid == Uuids.BATTERY_LEVEL && status == BluetoothGatt.GATT_SUCCESS) {
                val v = c.value
                if (v != null && v.isNotEmpty()) {
                    val pct = v[0].toInt() and 255
                    if (pct in 0..100) listener.onBattery(pct)
                }
            }
            complete()
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value ?: return
            if (c.uuid == Uuids.NUS_NOTIFY) {
                Nordic.parse(v)?.let { listener.onFrame(it) }
            } else if (c.uuid == Uuids.BATTERY_LEVEL && v.isNotEmpty()) {
                val pct = v[0].toInt() and 255
                if (pct in 0..100) listener.onBattery(pct)
            }
        }
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean {
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(Uuids.CCCD) ?: return false
        @Suppress("DEPRECATION")
        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        @Suppress("DEPRECATION")
        return g.writeDescriptor(d)
    }

    // ---------------------------------------------------------------- writes (gated + serialized)
    /** Returns false (and logs) when the safety gate refuses the frame or there is no link. */
    fun send(frame: ByteArray, label: String): Boolean {
        val g = gatt
        val wc = writeChar
        if (g == null || wc == null) {
            listener.onLog("$label: not connected")
            return false
        }
        try {
            Safety.checkFrame(frame)
            Safety.checkTarget(wc.uuid)
        } catch (e: Blocked) {
            listener.onLog("$label blocked: ${e.message}")
            return false
        }
        enqueue {
            @Suppress("DEPRECATION")
            wc.value = frame
            wc.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(wc)
        }
        listener.onLog("$label sent (${Nordic.hex(frame).take(24)}...)")
        return true
    }

    private fun enqueue(op: () -> Boolean) {
        main.post {
            ops.add(op)
            drain()
        }
    }

    private fun drain() {
        while (!busy) {
            val op = ops.poll() ?: return
            busy = true
            val ok = try { op() } catch (e: Exception) { false }
            if (!ok) busy = false
        }
    }

    private fun complete() {
        main.post {
            busy = false
            drain()
        }
    }

    fun isConnected(): Boolean = gatt != null && writeChar != null
}
