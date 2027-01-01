package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import `in`.sharadraj.localboli.app

/** Our keyboard is switched on in Android's list of keyboards. */
fun Context.hasKeyboard() = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }

/** Our keyboard is the one that opens. */
fun Context.usesKeyboard() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true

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

/**
 * Invisible: Android shows the list of keyboards only to an app in front. It must leave at once when the list is done,
 * as it lies over the app the user is writing in and would take its touches. Not every phone gives the focus back after
 * the list, so a newly chosen keyboard and a touch count as well.
 */
class SwitchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var opened = false

    /**
     * Android learns that this window is in front only after onWindowFocusChanged, and until then silently ignores the
     * request. The list takes the focus when it opens, so having it still means that another try is needed.
     */
    private val open = object : Runnable {
        private var tries = 0
        override fun run() {
            opened = true
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            if (++tries < 3) handler.postDelayed(this, 500)
        }
    }
    private val chosen = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, chosen)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        handler.removeCallbacks(open)
        if (!hasFocus) return
        if (opened) return finish()
        handler.postDelayed(open, 150)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        finish()
        return true
    }

    override fun finish() {
        // This window closed the keyboard of the app below. If Boli was chosen, it opens itself there.
        if (!isFinishing) app.openKeyboardUntil = SystemClock.elapsedRealtime() + 5000
        super.finish()
    }

    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(open)
        contentResolver.unregisterContentObserver(chosen)
        super.onDestroy()
    }
}
