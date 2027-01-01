package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.inputmethod.InputMethodManager

/** A Quick Settings tile that opens Android's list of keyboards: one tap from any app, without a permission. */
class SwitchTile : TileService() {
    override fun onStartListening() {
        // It is a button, not a switch.
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the older call is the only one before Android 14
    override fun onClick() {
        val list = Intent(this, SwitchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, list, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(list)
    }
}

/** Invisible: Android shows the list of keyboards only to an app in front. Leaves as soon as the list is closed. */
class SwitchActivity : Activity() {
    private var opened = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (opened) return finish()
        opened = true
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    override fun onStop() {
        super.onStop()
        finish()
    }
}
