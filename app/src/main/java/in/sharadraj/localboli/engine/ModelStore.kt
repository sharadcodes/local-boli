package `in`.sharadraj.localboli.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import `in`.sharadraj.localboli.Problem
import `in`.sharadraj.localboli.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** @param size and [sha256] are those of the file at [url], before unzipping. */
data class Download(val file: String, val url: String, val size: Long, val sha256: String, val gzip: Boolean)

sealed interface DownloadState {
    data class Running(val done: Long, val total: Long) : DownloadState
    data class Failed(val reason: Exception) : DownloadState
}

/** Model files in the app's private storage. A file in [dir] with its final name is complete and verified. */
class ModelStore(private val context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.noBackupFilesDir, "models").apply { mkdirs() }
    private val jobs = mutableMapOf<String, Job>()

    private val _downloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = _downloads

    private val _installed = MutableStateFlow(scan())
    /** Names of the files that are ready to use. */
    val installed: StateFlow<Set<String>> = _installed

    private fun scan() = dir.list().orEmpty().filterNot { it.endsWith(".part") || it.endsWith(".unpack") }.toSet()

    fun size(file: String): Long = File(dir, file).length()

    fun file(name: String): File = File(dir, name).also { if (!it.exists()) throw Problem(R.string.error_download_first) }

    @Synchronized
    fun download(d: Download) {
        if (jobs[d.file]?.isActive == true || d.file in _installed.value) return
        _downloads.update { it + (d.file to DownloadState.Running(0, d.size)) }
        jobs[d.file] = scope.launch(Dispatchers.IO) {
            try {
                fetch(d) { done -> _downloads.update { it + (d.file to DownloadState.Running(done, d.size)) } }
                _installed.value = scan()
                _downloads.update { it - d.file }
            } catch (e: CancellationException) {
                _downloads.update { it - d.file }
                throw e
            } catch (e: Exception) {
                _downloads.update { it + (d.file to DownloadState.Failed(reason(e))) }
            }
        }
    }

    @Synchronized
    fun cancel(d: Download) {
        jobs.remove(d.file)?.cancel()
        _downloads.update { it - d.file }
    }

    fun delete(file: String) {
        File(dir, file).delete()
        File(dir, "$file.part").delete()
        _installed.value = scan()
    }

    /** Copies a model the user picked; returns its file name. */
    fun import(uri: Uri): String {
        val shown = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val name = File(shown ?: "model.gguf").name
        if (!name.endsWith(".gguf", ignoreCase = true)) throw Problem(R.string.error_pick_gguf)
        val target = File(dir, name.dropLast(5) + ".gguf")
        val part = File(dir, "$name.unpack")
        try {
            (context.contentResolver.openInputStream(uri) ?: throw Problem(R.string.error_read)).use { i ->
                val magic = ByteArray(4)
                if (i.read(magic) != 4 || String(magic) != "GGUF") throw Problem(R.string.error_pick_gguf)
                part.outputStream().use { o -> o.write(magic); i.copyTo(o, 1 shl 16) }
            }
            if (!part.renameTo(target)) throw Problem(R.string.error_save)
        } finally {
            part.delete()
        }
        _installed.value = scan()
        return target.name
    }

    private fun reason(e: Exception) = when (e) {
        is java.net.UnknownHostException, is java.net.SocketException, is java.net.SocketTimeoutException -> Problem(R.string.error_connection)
        else -> e
    }

    /** Continues a partial file, then checks it before it gets its final name. */
    private suspend fun fetch(d: Download, progress: (Long) -> Unit) {
        val part = File(dir, "${d.file}.part")
        if (part.length() > d.size) part.delete()
        if (dir.usableSpace < (d.size - part.length()) + (if (d.gzip) d.size * 3 / 2 else 0) + 50_000_000) throw Problem(R.string.error_storage, megabytes(d.size))
        if (part.length() < d.size) {
            val c = URL(d.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            val have = part.length()
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            try {
                if (c.responseCode !in 200..206) throw Problem(R.string.error_server, c.responseCode)
                val resume = c.responseCode == HttpURLConnection.HTTP_PARTIAL
                c.inputStream.use { copy(it, part, resume, progress) }
            } finally {
                c.disconnect()
            }
        }
        if (part.length() != d.size || sha256(part) != d.sha256) {
            part.delete()
            throw Problem(R.string.error_damaged)
        }
        val target = File(dir, d.file)
        if (!d.gzip) {
            if (!part.renameTo(target)) throw Problem(R.string.error_save)
            return
        }
        val unpacked = File(dir, "${d.file}.unpack")
        GZIPInputStream(part.inputStream().buffered()).use { i -> unpacked.outputStream().use { i.copyTo(it, 1 shl 16) } }
        if (!unpacked.renameTo(target)) throw Problem(R.string.error_save)
        part.delete()
    }

    private suspend fun copy(from: InputStream, to: File, append: Boolean, progress: (Long) -> Unit) {
        val job = kotlinx.coroutines.currentCoroutineContext()
        java.io.FileOutputStream(to, append).use { out ->
            var done = if (append) to.length() else 0L
            var shown = 0L
            val buffer = ByteArray(1 shl 16)
            while (true) {
                job.ensureActive()
                val n = from.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                done += n
                if (done - shown > 500_000) {
                    shown = done
                    progress(done)
                }
            }
        }
    }
}

internal fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { i ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = i.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
