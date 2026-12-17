package app.nightstand.data

import app.nightstand.i18n.T

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Photos you choose in Google Photos (any album, including ones only in the cloud).
 *
 * Google Photos only lends the app a picture for a moment, so each one is copied, scaled down to
 * screen size, into the app's own storage. That way they keep showing at night, offline, and no
 * photo permission is needed.
 */
object PickedPhotos {
    private const val DIR = "frame"
    private const val MAX_DIM = 2560
    const val LIMIT = 500

    data class Progress(val done: Int, val total: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _count = MutableStateFlow(-1)
    /** How many photos are saved (-1 until first read). */
    val count: StateFlow<Int> = _count.asStateFlow()
    private val _progress = MutableStateFlow<Progress?>(null)
    /** Set while photos are being copied. */
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    private fun files(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".jpg") }?.toList().orEmpty()

    fun refresh(context: Context) {
        _count.value = files(context).size
    }

    /** The saved photos in random order. */
    fun uris(context: Context): List<Uri> = files(context).shuffled().map { Uri.fromFile(it) }.also { _count.value = it.size }

    /** Copies [uris] in the background; photos already saved are skipped. */
    fun add(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            val room = (LIMIT - files(app).size).coerceAtLeast(0)
            val todo = uris.distinct().take(room)
            _progress.value = Progress(0, todo.size)
            todo.forEachIndexed { i, uri ->
                runCatching { copy(app, uri) }
                _progress.value = Progress(i + 1, todo.size)
            }
            refresh(app)
            _progress.value = null
        }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        scope.launch {
            files(app).forEach { it.delete() }
            refresh(app)
        }
    }

    private fun copy(context: Context, uri: Uri) {
        val out = File(dir(context), "${sha1(uri.toString()).take(20)}.jpg")
        if (out.exists()) return
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = min(1f, MAX_DIM.toFloat() / max(w, h))
            if (scale < 1f) {
                decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
            }
        }
        val tmp = File(out.path + ".part")
        try {
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            tmp.renameTo(out)
        } finally {
            tmp.delete()
            bmp.recycle()
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * Opens Google Photos to choose several pictures (or, without Google Photos, the phone's own
 * picker). Returns the chosen pictures.
 */
class ChooseFromGooglePhotos : ActivityResultContract<Unit, List<Uri>>() {
    override fun createIntent(context: Context, input: Unit): Intent {
        val pick = Intent(Intent.ACTION_GET_CONTENT)
            .setType("image/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        val google = Intent(pick).setPackage(GoogleApps.PHOTOS)
        return if (google.resolveActivity(context.packageManager) != null) google else pick
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val clip: ClipData? = intent.clipData
        val list = ArrayList<Uri>()
        if (clip != null) for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { list += it }
        intent.data?.let { if (it !in list) list += it }
        return list
    }
}
