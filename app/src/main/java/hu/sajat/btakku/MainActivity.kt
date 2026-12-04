package hu.sajat.btakku

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var list: TextView
    private lateinit var permButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Csatlakoztatott Bluetooth-eszközök"
            textSize = 20f
        })
        list = TextView(this).apply {
            textSize = 16f
            setPadding(0, pad, 0, pad)
        }
        root.addView(list)

        permButton = Button(this).apply {
            text = "Bluetooth-engedély megadása"
            setOnClickListener { askPermission() }
        }
        root.addView(permButton)
        root.addView(Button(this).apply {
            text = "Frissítés"
            setOnClickListener { refresh() }
        })
        root.addView(TextView(this).apply {
            text = "Tipp: tedd ki a „Bluetooth akkuk” widgetet a kezdőképernyőre " +
                "(hosszan nyomva a képernyőn → Widgetek → BT Akku)."
            textSize = 13f
            gravity = Gravity.START
            setPadding(0, pad, 0, 0)
        })
        setContentView(root)

        if (!BtReader.hasPermission(this)) askPermission()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun askPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        refresh()
    }

    private fun refresh() {
        list.text = BtReader.format(BtReader.read(this))
        permButton.visibility =
            if (BtReader.hasPermission(this)) android.view.View.GONE else android.view.View.VISIBLE
        BtWidget.updateAll(this)
    }
}
