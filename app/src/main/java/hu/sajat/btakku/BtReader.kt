package hu.sajat.btakku

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.BatteryManager
import android.os.Build
import android.view.InputDevice

/**
 * Összegyűjti a kiírandó akkuszinteket:
 *  - a telefon saját akkuja,
 *  - a csatlakoztatott Bluetooth-eszközök,
 *  - a csatlakoztatott játékvezérlők és tollak (USB vagy Bluetooth, Android 12+).
 */
object BtReader {

    const val NO_INFO = "Nem ad információt"

    private const val PREFS = "bt_battery_cache"

    data class Entry(val name: String, val level: Int?, val charging: Boolean = false)

    data class Report(
        val phone: Entry?,
        val devices: List<Entry>,
        /** Bluetooth-állapot üzenet (pl. nincs engedély), ha van. */
        val btNote: String?,
        val needsPermission: Boolean
    )

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    fun read(ctx: Context): Report {
        val app = ctx.applicationContext
        val phone = phoneBattery(app)

        val byName = LinkedHashMap<String, Entry>()
        var btNote: String? = null
        val perm = hasPermission(app)

        if (!perm) {
            btNote = "Bluetooth: nincs engedély (nyisd meg az appot)"
        } else {
            when (val bt = bluetoothEntries(app)) {
                null -> btNote = "Bluetooth: nem elérhető"
                else -> {
                    if (bt.second) btNote = "Bluetooth ki van kapcsolva"
                    bt.first.forEach { byName[key(it.name)] = it }
                }
            }
        }

        // Vezérlők, tollak: ha ugyanaz az eszköz Bluetooth-on is látszik,
        // a jobb (adatot adó) bejegyzés marad meg.
        inputDeviceEntries(app).forEach { e ->
            val k = key(e.name)
            val existing = byName[k]
            if (existing == null || (existing.level == null && e.level != null)) byName[k] = e
        }

        return Report(
            phone = phone,
            devices = byName.values.sortedBy { it.name.lowercase() },
            btNote = btNote,
            needsPermission = !perm
        )
    }

    /** Szöveg a widgethez / apphoz. */
    fun format(r: Report): String {
        val lines = ArrayList<String>()
        r.phone?.let { lines += "📱 " + line(it) }
        r.devices.forEach { lines += "• " + line(it) }
        if (r.devices.isEmpty() && r.btNote == null) lines += "Nincs csatlakoztatott eszköz."
        r.btNote?.let { lines += "⚠ $it" }
        return lines.joinToString("\n")
    }

    private fun line(e: Entry): String =
        "${e.name}: " + (e.level?.let { "$it%" + if (e.charging) " (töltődik)" else "" } ?: NO_INFO)

    private fun key(name: String) = name.trim().lowercase()

    // ---------- Telefon ----------

    private fun phoneBattery(ctx: Context): Entry? {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        var level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        var charging = bm?.isCharging ?: false
        if (level !in 0..100) {
            // Tartalék: a rendszer utolsó akkuállapot-üzenete
            val i: Intent? = try {
                ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            } catch (_: Exception) { null }
            if (i != null) {
                val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (l >= 0 && s > 0) level = l * 100 / s
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING ||
                    st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        return Entry("Telefon", level.takeIf { it in 0..100 }, charging)
    }

    // ---------- Bluetooth ----------

    /** null: nincs Bluetooth; second = true: ki van kapcsolva. */
    @SuppressLint("MissingPermission")
    private fun bluetoothEntries(ctx: Context): Pair<List<Entry>, Boolean>? {
        val mgr = ctx.getSystemService(BluetoothManager::class.java) ?: return null
        val adapter = mgr.adapter ?: return null
        if (!adapter.isEnabled) return Pair(emptyList(), true)

        val devices = LinkedHashMap<String, BluetoothDevice>()
        try {
            adapter.bondedDevices?.forEach { d -> if (isConnected(d)) devices[d.address] = d }
        } catch (_: Exception) { }
        try {
            mgr.getConnectedDevices(BluetoothProfile.GATT).forEach { devices[it.address] = it }
        } catch (_: Exception) { }

        return Pair(devices.values.map { Entry(displayName(it), batteryLevel(ctx, it)) }, false)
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

    private fun batteryLevel(ctx: Context, d: BluetoothDevice): Int? {
        val direct = try {
            d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int
        } catch (_: Exception) {
            -1
        }
        if (direct in 0..100) return direct
        val cached = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(d.address, -1)
        return cached.takeIf { it in 0..100 }
    }

    fun cacheLevel(ctx: Context, address: String, level: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (level in 0..100) putInt(address, level) else remove(address)
        }.apply()
    }

    // ---------- Játékvezérlők, tollak ----------

    private fun inputDeviceEntries(ctx: Context): List<Entry> {
        val im = ctx.getSystemService(InputManager::class.java) ?: return emptyList()
        val result = ArrayList<Entry>()
        for (id in im.inputDeviceIds) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.isVirtual) continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !dev.isExternal) continue
            val isController = dev.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
                dev.supportsSource(InputDevice.SOURCE_JOYSTICK)
            val isStylus = dev.supportsSource(InputDevice.SOURCE_STYLUS) ||
                dev.supportsSource(InputDevice.SOURCE_BLUETOOTH_STYLUS)
            if (!isController && !isStylus) continue

            var level: Int? = null
            var charging = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    val bs = dev.batteryState
                    if (bs.isPresent) {
                        val cap = bs.capacity
                        if (!cap.isNaN()) level = Math.round(cap * 100).coerceIn(0, 100)
                        charging = bs.status == android.hardware.BatteryState.STATUS_CHARGING
                    }
                } catch (_: Exception) { }
            }
            val name = dev.name?.takeIf { it.isNotBlank() } ?: if (isStylus) "Toll" else "Vezérlő"
            result += Entry(name, level, charging)
        }
        return result
    }
}
