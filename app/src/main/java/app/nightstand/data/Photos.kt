package app.nightstand.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import app.nightstand.core.Perms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Album(val id: String, val name: String, val count: Int, val cover: Uri)

object PhotoRepository {
    private val cache = LruCache<String, Bitmap>(8)
    private val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    suspend fun albums(context: Context): List<Album> = withContext(Dispatchers.IO) {
        if (!Perms.photos(context)) return@withContext emptyList()
        val map = LinkedHashMap<String, Album>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        try {
            context.contentResolver.query(
                collection, projection, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val bucket = c.getString(1) ?: continue
                    val existing = map[bucket]
                    map[bucket] = existing?.copy(count = existing.count + 1) ?: Album(
                        id = bucket,
                        name = c.getString(2) ?: "Photos",
                        count = 1,
                        cover = ContentUris.withAppendedId(collection, c.getLong(0)),
                    )
                }
            }
        } catch (_: Throwable) {
        }
        map.values.sortedByDescending { it.count }
    }

    /** Photos from the chosen albums (or everything except screenshots), shuffled. */
    suspend fun photos(context: Context, albums: Set<String>, limit: Int = 400): List<Uri> = withContext(Dispatchers.IO) {
        if (!Perms.photos(context)) return@withContext emptyList()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        val out = ArrayList<Uri>()
        try {
            context.contentResolver.query(
                collection, projection, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit * 3) {
                    val bucket = c.getString(1) ?: ""
                    val name = c.getString(2) ?: ""
                    if (albums.isNotEmpty()) {
                        if (bucket !in albums) continue
                    } else if (name.contains("screenshot", ignoreCase = true) || name.contains("screen record", ignoreCase = true)) {
                        continue
                    }
                    out += ContentUris.withAppendedId(collection, c.getLong(0))
                }
            }
        } catch (_: Throwable) {
        }
        out.shuffled().take(limit)
    }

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
