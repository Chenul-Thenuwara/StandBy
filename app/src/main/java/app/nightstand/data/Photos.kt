package app.nightstand.data

import app.nightstand.i18n.T

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Decodes the photos Nightstand keeps (see [PickedPhotos]), scaled down, with a small cache. */
object PhotoRepository {
    private val cache = LruCache<String, Bitmap>(8)

    suspend fun load(context: Context, uri: Uri, maxDim: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri@$maxDim"
        cache.get(key)?.let { return@withContext it }
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = min(1f, maxDim.toFloat() / max(w, h))
                if (scale < 1f) {
                    decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
                }
            }
            cache.put(key, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}
