package hu.sajat.btakku

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BtWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        updateAll(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        when (intent.action) {
            ACTION_REFRESH -> updateAll(ctx)

            ACTION_BATTERY_LEVEL_CHANGED -> {
                val dev = deviceFrom(intent)
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                if (dev != null) BtReader.cacheLevel(ctx, dev.address, level)
                updateAll(ctx)
            }

            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                deviceFrom(intent)?.let { BtReader.cacheLevel(ctx, it.address, -1) }
                updateNowAndLater(ctx)
            }

            BluetoothDevice.ACTION_ACL_CONNECTED,
            "android.bluetooth.adapter.action.STATE_CHANGED" -> updateNowAndLater(ctx)

            Intent.ACTION_MY_PACKAGE_REPLACED -> updateAll(ctx)
        }
    }

    /** Csatlakozás után az akkuszint néhány mp-cel később érkezik, ezért újra frissítünk. */
    private fun updateNowAndLater(ctx: Context) {
        updateAll(ctx)
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try { updateAll(ctx) } finally { pending.finish() }
        }, 5000)
    }

    @Suppress("DEPRECATION")
    private fun deviceFrom(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

    companion object {
        const val ACTION_REFRESH = "hu.sajat.btakku.REFRESH"
        private const val ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BtWidget::class.java))
            if (ids.isEmpty()) return

            val result = BtReader.read(ctx)
            val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

            val views = RemoteViews(ctx.packageName, R.layout.bt_widget)
            views.setTextViewText(R.id.widget_list, BtReader.format(result))
            views.setTextViewText(R.id.widget_time, "Frissítve: $time · koppints a frissítéshez")

            // Koppintás: engedély hiányában az app nyílik meg, különben frissítés
            val click: PendingIntent = if (result.needsPermission) {
                PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                val i = Intent(ctx, BtWidget::class.java).setAction(ACTION_REFRESH)
                PendingIntent.getBroadcast(
                    ctx, 1, i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(R.id.widget_root, click)

            mgr.updateAppWidget(ids, views)
        }
    }
}
