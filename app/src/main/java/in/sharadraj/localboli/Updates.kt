package `in`.sharadraj.localboli

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import `in`.sharadraj.localboli.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

/**
 * update.json in the repository. Releases raise the version by themselves.
 * [message]: a short note to everyone, written by hand (see CONTRIBUTING.md).
 */
@Serializable
data class UpdateFile(val versionCode: Int, val versionName: String, val message: Message? = null) {
    /** [id]: goes up with every message, so that each is shown once. [text]: by language; English is the fallback. */
    @Serializable
    data class Message(val id: Int, val text: Map<String, String>, val url: String = "") {
        fun textFor(language: String): String? = text[language] ?: text["en"]
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): UpdateFile = json.decodeFromString(text)
    }
}

/** Looks for new versions three times a day. The user installs them; versions from the Play Store leave this out. */
class Updates(private val context: Context, private val settings: SettingsStore, private val scope: CoroutineScope) {
    enum class Check { Idle, Running, UpToDate, Failed }

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** The name of a newer version, if the last check found one. */
    private val _newer = MutableStateFlow(prefs.getString(NAME, null)?.takeIf { prefs.getInt(CODE, 0) > BuildConfig.VERSION_CODE })
    val newer: StateFlow<String?> = _newer

    private val _check = MutableStateFlow(Check.Idle)
    val check: StateFlow<Check> = _check

    /** Checks if eight hours have passed since the last time, and the user has not switched it off. */
    fun checkIfDue() {
        val s = settings.now
        val sinceLast = System.currentTimeMillis() - prefs.getLong(CHECKED_AT, 0)
        if (BuildConfig.UPDATE_CHECK && s.updateCheck && s.guideSeen && sinceLast !in 0 until CHECK_EVERY_MS) checkNow(notify = true)
    }

    fun checkNow(notify: Boolean = false) {
        if (_check.value == Check.Running) return
        _check.value = Check.Running
        scope.launch {
            _check.value = try {
                val file = withContext(Dispatchers.IO) { UpdateFile.parse(read()) }
                take(file, notify)
                if (_newer.value == null) Check.UpToDate else Check.Idle
            } catch (_: Exception) {
                Check.Failed
            }
        }
    }

    /** Asks for the file only: no cookies, no phone model, nothing about the user. */
    private fun read(): String {
        val c = URL(FILE).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "LocalBoli")
        try {
            if (c.responseCode != 200) throw Problem(R.string.error_server, c.responseCode)
            return c.inputStream.use { String(it.readNBytesCompat(MAX_BYTES), Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }

    private fun take(file: UpdateFile, notify: Boolean) {
        val isNewer = file.versionCode > BuildConfig.VERSION_CODE
        _newer.value = file.versionName.takeIf { isNewer }
        val edit = prefs.edit().putLong(CHECKED_AT, System.currentTimeMillis()).putInt(CODE, file.versionCode).putString(NAME, file.versionName)
        // Whoever has just installed the app does not need last month's news.
        val seen = prefs.getInt(MESSAGE_SEEN, -1)
        if (seen < 0) edit.putInt(MESSAGE_SEEN, file.message?.id ?: 0)
        if (notify && notifications.areNotificationsEnabled()) {
            val texts = context.localized()
            if (isNewer && prefs.getInt(NOTIFIED, 0) < file.versionCode) {
                show(UPDATE_ID, texts.getString(R.string.update_title, file.versionName), texts.getString(R.string.update_text), RELEASES)
                edit.putInt(NOTIFIED, file.versionCode)
            }
            val m = file.message
            val text = m?.textFor(texts.resources.configuration.locales[0].language)
            if (m != null && text != null && seen >= 0 && m.id > seen) {
                show(MESSAGE_ID, "Local Boli", text, m.url.takeIf { it.startsWith("https://") } ?: RELEASES)
                edit.putInt(MESSAGE_SEEN, m.id)
            }
        }
        edit.apply()
    }

    private fun show(id: Int, title: String, text: String, url: String) {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, context.localized().getString(R.string.updates), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, id, Intent(Intent.ACTION_VIEW, Uri.parse(url)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notifications.notify(
            id,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_logo).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    companion object {
        /** Always the page of the newest release. */
        const val RELEASES = "https://github.com/sharadcodes/local-boli/releases/latest"
        private const val FILE = "https://raw.githubusercontent.com/sharadcodes/local-boli/main/update.json"
        private const val MAX_BYTES = 20_000
        private const val CHECK_EVERY_MS = 8 * 60 * 60_000L
        private const val CHANNEL = "updates"
        private const val UPDATE_ID = 2
        private const val MESSAGE_ID = 3
        private const val CHECKED_AT = "checkedAt"
        private const val CODE = "versionCode"
        private const val NAME = "versionName"
        private const val NOTIFIED = "notified"
        private const val MESSAGE_SEEN = "messageSeen"
    }
}

/** InputStream.readNBytes exists only since Android 13. */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (out.size() < max) {
        val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
