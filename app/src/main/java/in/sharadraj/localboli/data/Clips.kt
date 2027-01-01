package `in`.sharadraj.localboli.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Something the user has copied, at [time]. */
@Serializable
data class Clip(val text: String, val time: Long, val pinned: Boolean = false)

/** What was copied lately, for the keyboard: for an hour, or for as long as it is pinned. It stays on the phone. */
class Clips(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    private var list: List<Clip> = runCatching { Json.decodeFromString<List<Clip>>(file.readText()) }.getOrDefault(emptyList())

    /** The pinned ones first, then the latest. */
    val all: List<Clip>
        get() {
            val fresh = list.filter { it.pinned || now() - it.time in 0..HOUR }
            if (fresh.size != list.size) save(fresh)
            return list
        }

    fun add(text: String, time: Long = now()) {
        if (text.isBlank() || text.length > LONGEST || now() - time > HOUR || all.any { it.text == text && it.time >= time }) return
        val old = all.find { it.text == text }
        val (pinned, others) = (listOf(Clip(text, time, old?.pinned == true)) + (all - setOfNotNull(old))).partition { it.pinned }
        save(pinned + others.take(MOST))
    }

    fun pin(clip: Clip) = save(all.map { if (it == clip) it.copy(pinned = !it.pinned, time = now()) else it }.sortedWith(compareBy({ !it.pinned }, { -it.time })))
    fun delete(clip: Clip) = save(all - clip)
    /** Pinned ones stay. */
    fun clear() = save(all.filter { it.pinned })
    fun deleteAll() = save(emptyList())

    private fun save(l: List<Clip>) {
        list = l
        runCatching { if (l.isEmpty()) file.delete() else file.writeText(Json.encodeToString(l)) }
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val MOST = 20
        const val LONGEST = 10_000
    }
}
