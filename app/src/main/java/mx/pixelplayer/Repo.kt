package mx.pixelplayer

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

object Repo {
    private object M {
        const val _ID = MediaStore.MediaColumns._ID
        const val DISPLAY_NAME = MediaStore.MediaColumns.DISPLAY_NAME
        const val SIZE = MediaStore.MediaColumns.SIZE
        const val MIME_TYPE = MediaStore.MediaColumns.MIME_TYPE
        const val DATE_MODIFIED = MediaStore.MediaColumns.DATE_MODIFIED
        const val DATE_TAKEN = MediaStore.MediaColumns.DATE_TAKEN
        const val DURATION = MediaStore.MediaColumns.DURATION
        const val RELATIVE_PATH = MediaStore.MediaColumns.RELATIVE_PATH
        const val WIDTH = MediaStore.MediaColumns.WIDTH
        const val HEIGHT = MediaStore.MediaColumns.HEIGHT
    }

    private fun q(ctx: Context, uri: Uri, proj: Array<String>, sel: String?, sort: String, row: (Cursor) -> Unit) {
        try {
            ctx.contentResolver.query(uri, proj, sel, null, sort)?.use { c -> while (c.moveToNext()) row(c) }
        } catch (_: Exception) {
        }
    }

    private fun folderOf(p: String?): String = p?.trim('/')?.takeIf { it.isNotEmpty() } ?: "Sin carpeta"

    fun scanAudio(ctx: Context): List<Media> {
        val out = ArrayList<Media>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val sel = "${MediaStore.Audio.Media.IS_RINGTONE}=0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION}=0 AND ${MediaStore.Audio.Media.IS_ALARM}=0"
        q(
            ctx, base,
            arrayOf(M._ID, M.DISPLAY_NAME, M.SIZE, M.MIME_TYPE, M.DATE_MODIFIED, M.DURATION, M.RELATIVE_PATH, MediaStore.Audio.Media.ARTIST),
            sel, "${M.DISPLAY_NAME} COLLATE NOCASE ASC"
        ) { c ->
            val id = c.getLong(0)
            val artist = c.getString(7)?.takeIf { it != "<unknown>" } ?: ""
            out.add(
                Media(
                    "a:$id", Section.AUDIO, ContentUris.withAppendedId(base, id),
                    c.getString(1) ?: "audio_$id", c.getLong(2), c.getString(3) ?: "audio/*",
                    c.getLong(4) * 1000, 0, 0, c.getLong(5), folderOf(c.getString(6)), artist
                )
            )
        }
        return out
    }

    fun scanVideos(ctx: Context): List<Media> {
        val out = ArrayList<Media>()
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        q(
            ctx, base,
            arrayOf(M._ID, M.DISPLAY_NAME, M.SIZE, M.MIME_TYPE, M.DATE_TAKEN, M.DATE_MODIFIED, M.DURATION, M.WIDTH, M.HEIGHT, M.RELATIVE_PATH),
            null, "${M.DATE_MODIFIED} DESC"
        ) { c ->
            val id = c.getLong(0)
            val taken = c.getLong(4)
            out.add(
                Media(
                    "v:$id", Section.VIDEO, ContentUris.withAppendedId(base, id),
                    c.getString(1) ?: "video_$id", c.getLong(2), c.getString(3) ?: "video/*",
                    if (taken > 0) taken else c.getLong(5) * 1000,
                    c.getInt(7), c.getInt(8), c.getLong(6), folderOf(c.getString(9)), ""
                )
            )
        }
        return out
    }

    /** Fotos (PHOTO) y GIFs (VIDEO, porque se agrupan con los videos). */
    fun scanImages(ctx: Context): List<Media> {
        val out = ArrayList<Media>()
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        q(
            ctx, base,
            arrayOf(M._ID, M.DISPLAY_NAME, M.SIZE, M.MIME_TYPE, M.DATE_TAKEN, M.DATE_MODIFIED, M.WIDTH, M.HEIGHT, M.RELATIVE_PATH),
            null, "${M.DATE_MODIFIED} DESC"
        ) { c ->
            val id = c.getLong(0)
            val mime = c.getString(3) ?: "image/*"
            val taken = c.getLong(4)
            out.add(
                Media(
                    "i:$id", if (mime == "image/gif") Section.VIDEO else Section.PHOTO,
                    ContentUris.withAppendedId(base, id),
                    c.getString(1) ?: "img_$id", c.getLong(2), mime,
                    if (taken > 0) taken else c.getLong(5) * 1000,
                    c.getInt(6), c.getInt(7), 0L, folderOf(c.getString(8)), ""
                )
            )
        }
        return out
    }

    fun scan(ctx: Context): List<Media> = scanAudio(ctx) + scanVideos(ctx) + scanImages(ctx)

    // ---------- formato ----------
    fun fmtSize(b: Long): String = when {
        b >= (1L shl 30) -> "%.2f GB".format(b / 1073741824.0)
        b >= (1L shl 20) -> "%.1f MB".format(b / 1048576.0)
        b >= 1024 -> "%.0f KB".format(b / 1024.0)
        else -> "$b B"
    }

    fun fmtDur(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun fmtDate(ms: Long): String =
        if (ms <= 0) "N/A" else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(ms))

    fun infoLines(m: Media): List<Pair<String, String>> {
        val l = ArrayList<Pair<String, String>>()
        l.add("NOMBRE" to m.name)
        l.add("FORMATO" to m.format)
        l.add("PESO" to fmtSize(m.size))
        if (m.section != Section.AUDIO) {
            l.add("DIMENSIONES" to if (m.width > 0 && m.height > 0) "${m.width}x${m.height} px" else "N/A")
        }
        if (m.section == Section.AUDIO || (m.section == Section.VIDEO && !m.isGif)) {
            l.add("DURACION" to if (m.durationMs > 0) fmtDur(m.durationMs) else "N/A")
        }
        if (m.section == Section.AUDIO) l.add("ARTISTA" to m.artist.ifBlank { "N/A" })
        l.add("FECHA" to fmtDate(m.dateMs))
        l.add("RUTA" to m.folder)
        return l
    }

    // ---------- imagenes ----------
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun soft(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.HARDWARE) (b.copy(Bitmap.Config.ARGB_8888, false) ?: b) else b

    fun decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val s = max(info.size.width, info.size.height)
            if (s > maxSide) {
                val f = maxSide.toFloat() / s
                dec.setTargetSize(max(1, (info.size.width * f).toInt()), max(1, (info.size.height * f).toInt()))
            }
        }
    } catch (_: Throwable) {
        null
    }

    fun loadCover(ctx: Context, m: Media, custom: String?, px: Int): Bitmap? {
        val k = "${m.key}|${custom ?: ""}|$px"
        cache.get(k)?.let { return it }
        var b: Bitmap? = null
        if (custom != null) b = decode(ctx, Uri.parse(custom), px)
        if (b == null) {
            b = try {
                ctx.contentResolver.loadThumbnail(m.uri, Size(px, px), null)
            } catch (_: Throwable) {
                null
            }
        }
        if (b != null) {
            b = soft(b)
            cache.put(k, b)
        }
        return b
    }

    fun avgColor(b: Bitmap): Int = try {
        Bitmap.createScaledBitmap(soft(b), 1, 1, true).getPixel(0, 0)
    } catch (_: Throwable) {
        0xFF202020.toInt()
    }

    fun jpeg(b: Bitmap, maxSide: Int = 400): ByteArray {
        val src = soft(b)
        val s = max(src.width, src.height)
        val bb = if (s > maxSide) Bitmap.createScaledBitmap(src, max(1, src.width * maxSide / s), max(1, src.height * maxSide / s), true) else src
        val os = ByteArrayOutputStream()
        bb.compress(Bitmap.CompressFormat.JPEG, 85, os)
        return os.toByteArray()
    }
}
