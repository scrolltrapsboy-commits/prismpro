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
 * One BLE link to the watch. GATT operations are serialized, connection callbacks are checked
 * against the active GATT instance, and OTA/DFU characteristics are never written.
 */
@SuppressLint("MissingPermission")
class WatchLink(private val ctx: Context, private val listener: LinkListener) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyUuid: java.util.UUID? = null
    private var nordicFramesEnabled = false
    private var wantConnected = false
    private var retry = 0
    private var address: String? = null
    private var scanStop: Runnable? = null
    private var connectTimeout: Runnable? = null

    private val ops = ArrayDeque<() -> Boolean>()
    private var busy = false
    private val found = LinkedHashMap<String, ScanDev>()

    private fun cancelConnectTimeout() {
        connectTimeout?.let(main::removeCallbacks)
        connectTimeout = null
    }

    // ---------------------------------------------------------------- scan
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName
                ?: try { result.device.name } catch (_: SecurityException) { null }
                // Some boAt firmware advertises no local name. Keep it selectable by address suffix.
                ?: "BLE device …" + result.device.address.takeLast(5)
            found[result.device.address] = ScanDev(name, result.device.address, result.rssi)
            listener.onScan(found.values.sortedByDescending { it.rssi })
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { onScanResult(0, it) }
        }

        override fun onScanFailed(errorCode: Int) {
            scanStop?.let(main::removeCallbacks)
            scanStop = null
            listener.onState(LinkState.FAILED, "Bluetooth scan failed (code $errorCode)")
            listener.onLog("BLE scan failed: $errorCode")
        }
    }

    fun startScan() {
        val sc = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || sc == null) {
            listener.onState(LinkState.FAILED, "Turn on Bluetooth and try scanning again")
            return
        }
        stopScan()
        found.clear()
        listener.onScan(emptyList())
        listener.onState(LinkState.SCANNING, "Scanning for nearby BLE devices…")
        try {
            sc.startScan(scanCb)
        } catch (e: SecurityException) {
            listener.onState(LinkState.FAILED, "Bluetooth scan permission denied. Allow Nearby devices.")
            return
        } catch (e: Exception) {
            listener.onState(LinkState.FAILED, "Could not start Bluetooth scan: ${e.message}")
            return
        }
        val stop = Runnable {
            stopScan()
            if (found.isEmpty()) {
                listener.onState(LinkState.FAILED, "No named BLE devices found. Keep the watch awake and scan again.")
            } else {
                listener.onState(LinkState.IDLE, "Found ${found.size} BLE device(s). Select your watch.")
            }
        }
        scanStop = stop
        main.postDelayed(stop, 15000)
    }

    fun stopScan() {
        scanStop?.let(main::removeCallbacks)
        scanStop = null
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
        cancelConnectTimeout()
        closeGatt()
        address = mac
        wantConnected = true
        listener.onState(LinkState.CONNECTING, "Connecting to $mac…")
        val dev: BluetoothDevice = try {
            ad.getRemoteDevice(mac)
        } catch (e: IllegalArgumentException) {
            wantConnected = false
            listener.onState(LinkState.FAILED, "Invalid Bluetooth device address")
            return
        } catch (e: SecurityException) {
            wantConnected = false
            listener.onState(LinkState.FAILED, "Allow Nearby devices / Bluetooth connect permission")
            return
        }
        try {
            gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (gatt == null) {
                wantConnected = false
                listener.onState(LinkState.FAILED, "Android could not start the BLE connection")
                return
            }
            val timeout = Runnable {
                if (wantConnected && writeChar == null && gatt != null) {
                    listener.onLog("GATT connection timed out; closing stale connection")
                    closeGatt()
                    listener.onState(LinkState.FAILED, "Connection timed out. Keep the watch awake and retry.")
                    scheduleRetry()
                }
            }
            connectTimeout = timeout
            main.postDelayed(timeout, 18000)
        } catch (e: SecurityException) {
            wantConnected = false
            listener.onState(LinkState.FAILED, "Bluetooth connect permission denied")
        } catch (e: Exception) {
            wantConnected = false
            listener.onState(LinkState.FAILED, "Could not connect: ${e.message}")
        }
    }

    fun disconnect() {
        wantConnected = false
        retry = 0
        cancelConnectTimeout()
        closeGatt()
        listener.onState(LinkState.IDLE, "Disconnected")
    }

    private fun closeGatt() {
        cancelConnectTimeout()
        ops.clear()
        busy = false
        writeChar = null
        notifyUuid = null
        nordicFramesEnabled = false
        val old = gatt
        gatt = null
        try {
            old?.disconnect()
            old?.close()
        } catch (_: Exception) {
        }
    }

    private fun scheduleRetry() {
        val mac = address ?: return
        if (!wantConnected) return
        if (retry >= 5) {
            wantConnected = false
            listener.onState(LinkState.FAILED, "Could not reconnect after 5 attempts. Tap Reconnect to try again.")
            return
        }
        val delayMs = minOf(30000L, 1500L shl retry)
        retry++
        listener.onLog("Reconnect attempt $retry in ${delayMs / 1000}s")
        main.postDelayed({ if (wantConnected) connect(mac) }, delayMs)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) {
                try { g.close() } catch (_: Exception) {}
                return
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("BLE connection failed: GATT status $status")
                closeGatt()
                listener.onState(LinkState.CONNECTING, "Connection failed (GATT $status); retrying…")
                scheduleRetry()
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                listener.onLog("BLE connected; discovering watch services")
                try {
                    if (!g.discoverServices()) {
                        listener.onLog("discoverServices() was rejected")
                        closeGatt()
                        listener.onState(LinkState.FAILED, "Could not discover watch services")
                        scheduleRetry()
                    }
                } catch (e: Exception) {
                    listener.onLog("Service discovery error: ${e.message}")
                    closeGatt()
                    listener.onState(LinkState.FAILED, "Service discovery failed")
                    scheduleRetry()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                listener.onLog("BLE disconnected (GATT $status)")
                closeGatt()
                if (wantConnected) {
                    listener.onState(LinkState.CONNECTING, "Watch disconnected; reconnecting…")
                    scheduleRetry()
                } else {
                    listener.onState(LinkState.IDLE, "Disconnected")
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("Service discovery failed: GATT $status")
                closeGatt()
                listener.onState(LinkState.FAILED, "Could not read watch services (GATT $status)")
                scheduleRetry()
                return
            }
            val serviceIds = try { g.services.map { it.uuid.toString().lowercase() } } catch (_: Exception) { emptyList() }
            listener.onLog("GATT services (\${serviceIds.size}): \${serviceIds.joinToString()}")
            try {
                g.services.forEach { service ->
                    service.characteristics.forEach { characteristic ->
                        val p = characteristic.properties
                        val flags = buildList {
                            if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("read")
                            if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("write")
                            if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("write-no-response")
                            if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("notify")
                            if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("indicate")
                        }
                        listener.onLog("GATT char \${service.uuid} / \${characteristic.uuid}: \${flags.joinToString()}")
                    }
                }
            } catch (e: Exception) {
                listener.onLog("GATT characteristic inspection failed: \${e.message}")
            }

            val nus = g.getService(Uuids.NUS_SERVICE)
            val nusTx = nus?.getCharacteristic(Uuids.NUS_WRITE)
            val nusRx = nus?.getCharacteristic(Uuids.NUS_NOTIFY)
            if (nusTx != null && nusRx != null) {
                writeChar = nusTx
                notifyUuid = nusRx.uuid
                nordicFramesEnabled = true
                listener.onLog("Nordic UART profile found; enabling notifications")
                enqueue { enableNotify(g, nusRx) }
                return
            }

            // The original boAt app contains SMA/KaHa UUID families (FFF0 and 8800).
            // Discover a writable + notify characteristic by GATT properties. Do not
            // transmit Nordic packets on this profile; its command framing is different.
            val smaService = g.services.firstOrNull { s ->
                val id = s.uuid.toString().lowercase()
                id.startsWith("0000fff0-") || id.startsWith("00008800-")
            }
            if (smaService != null) {
                val chars = smaService.characteristics
                val tx = chars.firstOrNull {
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                }
                val rx = chars.firstOrNull {
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                }
                listener.onLog("SMA service \${smaService.uuid}; characteristics: " +
                    chars.joinToString { "\${it.uuid}[\${it.properties}]" })
                if (tx != null && rx != null) {
                    writeChar = tx
                    notifyUuid = rx.uuid
                    nordicFramesEnabled = false
                    listener.onLog("SMA/KaHa GATT channel found; enabling raw notifications")
                    enqueue { enableNotify(g, rx) }
                    return
                }
            }

            listener.onState(LinkState.FAILED, "No supported BLE data channel. Services: \${serviceIds.joinToString()}")
            wantConnected = false
            closeGatt()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            complete()
            if (d.characteristic.uuid == notifyUuid) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    listener.onLog("Notification setup failed: GATT $status")
                    closeGatt()
                    listener.onState(LinkState.FAILED, "Could not enable watch notifications")
                    return
                }
                retry = 0
                cancelConnectTimeout()
                val profile = if (nordicFramesEnabled) "Nordic UART" else "SMA/KaHa"
                listener.onState(LinkState.CONNECTED, "BLE connected (\${profile}). Protocol-specific sync is being prepared.")
                if (nordicFramesEnabled) listener.onReady()
                else listener.onLog("SMA raw channel ready. Nordic commands are disabled until vendor packet framing is ported.")
                g.getService(Uuids.BATTERY_SERVICE)?.getCharacteristic(Uuids.BATTERY_LEVEL)?.let { bl ->
                    enqueue { g.readCharacteristic(bl) }
                }
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) listener.onLog("GATT write failed ($status)")
            complete()
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (g !== gatt) return
            if (c.uuid == Uuids.BATTERY_LEVEL && status == BluetoothGatt.GATT_SUCCESS) {
                val v = c.value
                if (v != null && v.isNotEmpty()) {
                    val pct = v[0].toInt() and 255
                    if (pct in 0..100) listener.onBattery(pct)
                }
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("Characteristic read failed ($status)")
            }
            complete()
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (g !== gatt) return
            val v = c.value ?: return
            if (c.uuid == Uuids.NUS_NOTIFY && nordicFramesEnabled) {
                Nordic.parse(v)?.let { listener.onFrame(it) }
            } else if (c.uuid == notifyUuid) {
                listener.onLog("SMA notification ${Nordic.hex(v).take(80)}")
            } else if (c.uuid == Uuids.BATTERY_LEVEL && v.isNotEmpty()) {
                val pct = v[0].toInt() and 255
                if (pct in 0..100) listener.onBattery(pct)
            }
        }
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean {
        if (!g.setCharacteristicNotification(c, true)) {
            listener.onLog("setCharacteristicNotification returned false")
            return false
        }
        val d = c.getDescriptor(Uuids.CCCD) ?: run {
            listener.onLog("Watch notify characteristic has no CCCD descriptor")
            return false
        }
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
        if (!nordicFramesEnabled) {
            listener.onLog("$label blocked: this watch uses SMA/KaHa framing, not Nordic UART")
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
            val started = g.writeCharacteristic(wc)
            if (!started) listener.onLog("$label: Android rejected GATT write request")
            started
        }
        listener.onLog("$label queued (${Nordic.hex(frame).take(24)}…)")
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
            val ok = try { op() } catch (e: Exception) {
                listener.onLog("GATT operation error: ${e.message}")
                false
            }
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
