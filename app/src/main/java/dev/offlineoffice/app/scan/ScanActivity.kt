// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.offlineoffice.app.OfficeApp
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.session.recognize
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.ui.AppTheme
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

class ScanActivity : ComponentActivity() {
    private val scan by viewModels<ScanSession>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme(dark = true) {
                var confirmExit by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(scan.done) { if (scan.done) finish() }
                val leave = {
                    if (!scan.finishing) {
                        if (scan.pages.isEmpty() && scan.pending == 0) finish() else confirmExit = true
                    }
                }
                if (scan.reviewing && scan.pages.isNotEmpty()) {
                    ScanReview(scan.pages, scan.pages.lastIndex, scan.finishing, scan::applyCrop,
                        scan::remove, scan::addMore, scan::save, leave)
                } else {
                    CameraScreen(scan.directory, scan.pages.size, scan.pending, scan.pages.lastOrNull()?.image,
                        scan.finishing, scan::photo, scan::review, scan::finishScan, leave, scan::notifyUser)
                }
                if (confirmExit) AlertDialog(
                    onDismissRequest = { confirmExit = false },
                    title = { Text("Save this scan?") },
                    text = { Text("Save the PDF in Downloads/FileYo or discard all pages from this scan.") },
                    confirmButton = {
                        TextButton(onClick = { confirmExit = false; scan.save() }) { Text("Save PDF") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmExit = false; finish() }) {
                            Text("Discard", color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = { confirmExit = false }) { Text("Cancel") }
                    },
                )
            }
        }
    }
}

internal class ScanSession(application: Application, private val state: SavedStateHandle) : AndroidViewModel(application) {
    private val app = application as OfficeApp
    private val id = state.get<String>("folder") ?: UUID.randomUUID().toString().also { state["folder"] = it }
    val directory = File(app.cacheDir, "camera/$id").apply { mkdirs() }
    val pages = mutableStateListOf<ScanPage>()
    var pending by mutableIntStateOf(0)
        private set
    var finishing by mutableStateOf(false)
        private set
    var reviewing by mutableStateOf(false)
        private set
    var done by mutableStateOf(false)
        private set
    private var missed = false
    private var next = 0
    private var saveRequested = false
    private data class Shot(val file: File, val corners: FloatArray?)
    private val queue = Channel<Shot>(Channel.UNLIMITED)

    init {
        // Private camera originals allow non-destructive recropping. Never resume a pending save.
        val previous = directory.listFiles().orEmpty().filter { it.name.matches(Regex("frame-[0-9]+\\.jpg")) }
            .sortedBy { it.name }
        previous.forEach {
            next = it.nameWithoutExtension.substringAfter('-').toInt()
            enqueue(Shot(it, state[it.name]))
        }
        if (previous.isNotEmpty() && state.get<Boolean>("review") == true) finishing = true
        viewModelScope.launch {
            for (shot in queue) {
                try {
                    val page = withContext(Dispatchers.IO) { prepare(shot) }
                    pages += page
                    state[shot.file.name] = page.corners
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    missed = true
                    shot.file.delete()
                    notifyUser("Page could not be added. Check storage and retake it.")
                } finally { pending-- }
                if (pending == 0 && finishing) complete()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            directory.parentFile?.listFiles()?.filter { it != directory && it.lastModified() < System.currentTimeMillis()-86_400_000L }
                ?.forEach { it.deleteRecursively() }
        }
    }

    fun notifyUser(message: String) = Toast.makeText(app, message, Toast.LENGTH_LONG).show()

    private fun enqueue(shot: Shot) {
        pending++
        if (queue.trySend(shot).isFailure) { pending--; shot.file.delete() }
    }

    fun photo(file: File, crop: Boolean) {
        if (finishing || reviewing || done) { file.delete(); return }
        val raw = File(directory, "frame-${(++next).toString().padStart(6,'0')}.jpg")
        if (!file.renameTo(raw)) {
            file.delete()
            notifyUser("Could not prepare the photograph. Please retake it.")
            return
        }
        val corners = if (crop) null else fullFrameCorners()
        if (corners != null) state[raw.name] = corners
        enqueue(Shot(raw, corners))
    }

    fun remove(index: Int) {
        if (finishing || pending != 0 || index !in pages.indices) return
        val page = pages[index]
        if (page.original.exists() && !page.original.delete()) {
            notifyUser("Could not remove the page.")
            return
        }
        page.image.delete()
        state.remove<FloatArray>(page.original.name)
        pages.removeAt(index)
        if (pages.isEmpty()) addMore()
    }

    fun applyCrop(index: Int, corners: FloatArray) {
        if (!reviewing || finishing || index !in pages.indices) return
        if (!validCorners(corners)) { notifyUser("Move the corners farther apart without crossing edges."); return }
        val old = pages[index]
        if (corners.contentEquals(old.corners)) return
        finishing = true
        val shot = Shot(old.original, corners.copyOf())
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { prepare(shot) }
                pages[index] = page
                state[shot.file.name] = page.corners
                old.image.delete()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notifyUser("Could not adjust the page. Previous crop kept.") }
            finally { finishing = false }
        }
    }

    fun addMore() {
        if (finishing) return
        reviewing = false
        state["review"] = false
    }

    fun review() = request(false)
    fun finishScan() = request(app.settings.autoSaveScans.value)
    fun save() = request(true)

    private fun request(save: Boolean) {
        if (finishing || done || pending + pages.size == 0) return
        saveRequested = save
        finishing = true
        if (pending == 0) complete()
    }

    private fun complete() {
        val write = saveRequested && !missed
        saveRequested = false
        if (missed) notifyUser("A photo failed. Check the pages before saving.")
        missed = false
        if (!write || pages.isEmpty()) {
            reviewing = pages.isNotEmpty()
            state["review"] = reviewing
            finishing = false
            return
        }
        val snapshot = pages.toList()
        viewModelScope.launch {
            val uri = try {
                withContext(Dispatchers.IO) { saveScan(app, directory, snapshot) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                reviewing = true
                state["review"] = true
                finishing = false
                notifyUser("Could not save. Free some storage and try again.")
                return@launch
            }
            try {
                app.ready.await()
                app.tabs.open(uri, OpenOrigin.PICKER, "application/pdf")
                notifyUser("PDF saved in Downloads/FileYo")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notifyUser("Saved. Open the PDF from Downloads/FileYo.") }
            done = true
        }
    }

    private suspend fun prepare(shot: Shot): ScanPage {
        val source = decodeShot(shot.file, 2560)
        var result = source
        try {
            val detected = runCatching { detectPaper(source) }.getOrNull()?.takeIf(::validCorners)
            val corners = shot.corners ?: detected ?: fullFrameCorners()
            if (!corners.contentEquals(fullFrameCorners())) result = projectPaper(source, corners)
            if (result !== source) source.recycle()
            val target = File.createTempFile("preview-", ".jpg", directory)
            try {
                target.outputStream().buffered().use { check(result.compress(Bitmap.CompressFormat.JPEG, 91, it)) }
                val words = try {
                    recognize(result).textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { element ->
                        element.boundingBox?.let { ScanWord(element.text, it.left, it.top, it.right, it.bottom) }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    withContext(Dispatchers.Main) { notifyUser("Text recognition failed. The photo was kept.") }
                    emptyList()
                }
                return ScanPage(target, result.width, result.height, words, shot.file, corners, detected)
            } catch (t: Throwable) { target.delete(); throw t }
        } finally {
            if (!source.isRecycled) source.recycle()
            if (result !== source) result.recycle()
        }
    }

    override fun onCleared() {
        queue.close()
        app.scope.launch(Dispatchers.IO) { directory.deleteRecursively() }
    }
}

internal fun validCorners(points: FloatArray): Boolean {
    if (points.size != 8 || points.any { it !in 0f..1f }) return false
    return (0..6 step 2).all { i ->
        val j = (i+2)%8
        val k = (i+4)%8
        (points[j]-points[i])*(points[k+1]-points[i+1]) -
            (points[j+1]-points[i+1])*(points[k]-points[i]) > .001f
    }
}

private suspend fun saveScan(app: Application, directory: File, pages: List<ScanPage>): Uri {
    val file = File(directory, "output.pdf")
    val resolver = app.contentResolver
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss"))
    try {
        ScanPdf.write(pages, file)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Scan $stamp.pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FileYo/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            FileAccess(app).safeWrite(uri, file)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            return uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    } finally { file.delete() }
}

// Restrict decoding before allocation, then apply the camera's EXIF transform once.
internal fun decodeShot(file: File, limit: Int): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0 && limit > 0)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / sample > limit * 1.5) sample *= 2
    val exif = ExifInterface(file)
    val original = checkNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }))
    val scale = minOf(1f, limit.toFloat() / maxOf(original.width, original.height))
    val matrix = Matrix().apply {
        setScale(if (exif.isFlipped) -scale else scale, scale)
        postRotate(exif.rotationDegrees.toFloat())
    }
    if (matrix.isIdentity) return original
    val output = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
    if (output !== original) original.recycle()
    return output
}
