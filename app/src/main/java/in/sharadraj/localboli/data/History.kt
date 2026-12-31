package `in`.sharadraj.localboli.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** [raw]: what was recognized, when the final [text] differs. */
@Serializable
data class Entry(val time: Long, val text: String, val raw: String? = null, val seconds: Float = 0f)

/** Past dictations, only on this phone. The newest [LIMIT] are kept. */
class History(context: Context, private val scope: CoroutineScope) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "history.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Dispatchers.IO.limitedParallelism(1)

    private val state = MutableStateFlow(runCatching { json.decodeFromString<List<Entry>>(file.readFully().decodeToString()) }.getOrDefault(emptyList()))
    /** Newest first. */
    val entries: StateFlow<List<Entry>> = state

    fun add(e: Entry) = change { (listOf(e) + it).take(LIMIT) }
    fun delete(e: Entry) = change { it - e }
    fun clear() = change { emptyList() }

    private fun change(f: (List<Entry>) -> List<Entry>) {
        state.update(f)
        scope.launch(writer) {
            val out = file.startWrite()
            try {
                out.write(json.encodeToString(state.value).encodeToByteArray())
                file.finishWrite(out)
            } catch (e: java.io.IOException) {
                file.failWrite(out)
            }
        }
    }

    private companion object {
        const val LIMIT = 500
    }
}
