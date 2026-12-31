package com.peterish8.luvlyrics.social

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import java.util.UUID

/**
 * Phones beside this one, over Bluetooth LE. Each says one service and a token that means nothing to anyone but the server,
 * which only tells friends whose it is. The token does not fit in one packet with a 128-bit service id, so the service is
 * in the advertisement and the token in its scan response.
 */
object Near {
    private val SERVICE = ParcelUuid(UUID.fromString("7b1f4a52-9c3d-4e8a-a2f6-5d0b8c1e6a94"))
    /** The company id Bluetooth keeps for tests: nothing here is a company's. */
    private const val MAKER = 0xFFFF
    private val HEX = Regex("[0-9a-f]{32}")

    fun tokenBytes(token: String): ByteArray? = if (!HEX.matches(token)) null else ByteArray(16) { token.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    fun tokenHex(bytes: ByteArray?): String? = bytes?.takeIf { it.size == 16 }?.joinToString("") { "%02x".format(it) }
    /** How close a signal is, 0 at the edge of hearing and 1 beside the phone. */
    fun closeness(rssi: Int): Float = ((rssi + 95) / 55f).coerceIn(0f, 1f)

    /** What Android has to be asked for before looking or being seen. */
    fun permissions(sdk: Int = Build.VERSION.SDK_INT): List<String> = if (sdk >= 31) listOf("android.permission.BLUETOOTH_ADVERTISE", "android.permission.BLUETOOTH_SCAN") else listOf("android.permission.ACCESS_FINE_LOCATION")

    /** Why this phone cannot be found right now, or null. */
    @SuppressLint("MissingPermission")
    fun trouble(context: Context): String? {
        val a = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return "This phone has no Bluetooth."
        if (runCatching { !a.isEnabled }.getOrDefault(true)) return "Bluetooth is off. Turn it on to find each other."
        if (a.bluetoothLeAdvertiser == null) return "This phone can’t tell others it is here."
        return null
    }

    /** Says [token] and listens for others until the returned function is called. [heard] may come on any thread. */
    @SuppressLint("MissingPermission")
    fun start(context: Context, token: String, heard: (String, Int) -> Unit, failed: () -> Unit): () -> Unit {
        val bytes = tokenBytes(token); val a = context.getSystemService(BluetoothManager::class.java)?.adapter
        val out = a?.bluetoothLeAdvertiser; val look = a?.bluetoothLeScanner
        if (bytes == null || out == null || look == null) { failed(); return {} }
        val said = object : AdvertiseCallback() { override fun onStartFailure(errorCode: Int) = failed() }
        val found = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) { tokenHex(result.scanRecord?.getManufacturerSpecificData(MAKER))?.let { heard(it, result.rssi) } }
            override fun onScanFailed(errorCode: Int) = failed()
        }
        val stop = { runCatching { out.stopAdvertising(said) }; runCatching { look.stopScan(found) }; Unit }
        runCatching {
            out.startAdvertising(AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED).setConnectable(false).setTimeout(0).build(),
                AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false).addServiceUuid(SERVICE).build(),
                AdvertiseData.Builder().setIncludeDeviceName(false).addManufacturerData(MAKER, bytes).build(), said)
            look.startScan(listOf(ScanFilter.Builder().setServiceUuid(SERVICE).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), found)
        }.onFailure { stop(); failed() }
        return stop
    }
}
