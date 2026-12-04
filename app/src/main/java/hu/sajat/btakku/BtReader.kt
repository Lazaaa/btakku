package hu.sajat.btakku

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Kiolvassa a csatlakoztatott Bluetooth-eszközöket és az akkuszintjüket. */
object BtReader {

    const val NO_INFO = "Nem ad információt"

    private const val PREFS = "bt_battery_cache"

    data class Entry(val name: String, val level: Int?)

    sealed class Result {
        object NoPermission : Result()
        object NoAdapter : Result()
        object BluetoothOff : Result()
        data class Devices(val list: List<Entry>) : Result()
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun read(ctx: Context): Result {
        if (!hasPermission(ctx)) return Result.NoPermission
        val mgr = ctx.getSystemService(BluetoothManager::class.java) ?: return Result.NoAdapter
        val adapter = mgr.adapter ?: return Result.NoAdapter
        if (!adapter.isEnabled) return Result.BluetoothOff

        val devices = LinkedHashMap<String, BluetoothDevice>()
        try {
            adapter.bondedDevices?.forEach { d -> if (isConnected(d)) devices[d.address] = d }
        } catch (_: Exception) { }
        try {
            mgr.getConnectedDevices(BluetoothProfile.GATT).forEach { devices[it.address] = it }
        } catch (_: Exception) { }

        val entries = devices.values.map { d ->
            Entry(displayName(d), batteryLevel(ctx, d))
        }.sortedBy { it.name.lowercase() }
        return Result.Devices(entries)
    }

    /** Szöveg a widgethez / apphoz. */
    fun format(result: Result): String = when (result) {
        Result.NoPermission -> "Nincs Bluetooth-engedély.\nNyisd meg a BT Akku appot, és add meg."
        Result.NoAdapter -> "Ezen a készüléken nincs Bluetooth."
        Result.BluetoothOff -> "A Bluetooth ki van kapcsolva."
        is Result.Devices ->
            if (result.list.isEmpty()) "Nincs csatlakoztatott eszköz."
            else result.list.joinToString("\n") { e ->
                "• ${e.name}: " + (e.level?.let { "$it%" } ?: NO_INFO)
            }
    }

    @SuppressLint("MissingPermission")
    private fun displayName(d: BluetoothDevice): String {
        val alias = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) d.alias else null
        } catch (_: Exception) { null }
        val name = try { d.name } catch (_: Exception) { null }
        return alias?.takeIf { it.isNotBlank() } ?: name?.takeIf { it.isNotBlank() } ?: d.address
    }

    private fun isConnected(d: BluetoothDevice): Boolean = try {
        d.javaClass.getMethod("isConnected").invoke(d) as Boolean
    } catch (_: Exception) {
        false
    }

    /** null, ha az eszköz nem közli az akkuszintet. */
    private fun batteryLevel(ctx: Context, d: BluetoothDevice): Int? {
        val direct = try {
            d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int
        } catch (_: Exception) {
            -1
        }
        if (direct in 0..100) return direct
        // Tartalék: a rendszer által korábban küldött érték (BATTERY_LEVEL_CHANGED)
        val cached = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(d.address, -1)
        return cached.takeIf { it in 0..100 }
    }

    fun cacheLevel(ctx: Context, address: String, level: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (level in 0..100) putInt(address, level) else remove(address)
        }.apply()
    }
}
