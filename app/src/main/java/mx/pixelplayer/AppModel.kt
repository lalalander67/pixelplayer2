package mx.pixelplayer

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import coil.ImageLoader
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class AppModel(val ctx: Context) {
    val store = Store(ctx)
    val theme = PixelTheme(store.sp)

    var media by mutableStateOf<List<Media>>(emptyList())
    var byKey by mutableStateOf<Map<String, Media>>(emptyMap())
    val sets = mutableStateListOf<MediaSet>()
    val positions = mutableStateMapOf<String, Long>()
    val covers = mutableStateMapOf<String, String>()
    val floats = mutableStateListOf<FloatPhoto>()
    var granted by mutableStateOf(false)
    var controller by mutableStateOf<MediaController?>(null)
    var nowFrom by mutableStateOf("")

    /** Miniaturas de lista: primer cuadro de GIF/video, sin animar. */
    val thumbLoader: ImageLoader by lazy {
        ImageLoader.Builder(ctx).components { add(VideoFrameDecoder.Factory()) }.build()
    }

    /** Visor: GIFs animados. */
    val fullLoader: ImageLoader by lazy {
        ImageLoader.Builder(ctx).components {
            add(ImageDecoderDecoder.Factory())
            add(VideoFrameDecoder.Factory())
        }.build()
    }

    init {
        sets.addAll(store.loadSets())
        positions.putAll(store.loadPositions())
        covers.putAll(store.loadCovers())
    }

    suspend fun refresh() {
        val list = withContext(Dispatchers.IO) { Repo.scan(ctx) }
        media = list
        byKey = list.associateBy { it.key }
    }

    fun section(s: Section): List<Media> = media.filter { it.section == s }

    fun itemsOf(s: MediaSet): List<Media> = s.items.mapNotNull { byKey[it] }

    // ---------- conjuntos (playlists, carpetas, albumes) ----------
    fun newSet(group: String, name: String, type: String): String {
        val id = UUID.randomUUID().toString()
        sets.add(MediaSet(id, group, name.ifBlank { "SIN NOMBRE" }, type, emptyList()))
        store.saveSets(sets)
        return id
    }

    private fun update(id: String, f: (MediaSet) -> MediaSet) {
        val i = sets.indexOfFirst { it.id == id }
        if (i >= 0) {
            sets[i] = f(sets[i])
            store.saveSets(sets)
        }
    }

    fun renameSet(id: String, name: String) = update(id) { it.copy(name = name.ifBlank { it.name }) }

    fun deleteSet(id: String) {
        sets.removeAll { it.id == id }
        store.saveSets(sets)
    }

    fun addTo(id: String, key: String) = update(id) { if (key in it.items) it else it.copy(items = it.items + key) }

    fun removeFrom(id: String, key: String) = update(id) { it.copy(items = it.items - key) }

    fun move(id: String, key: String, delta: Int) = update(id) { s ->
        val l = s.items.toMutableList()
        val i = l.indexOf(key)
        val j = i + delta
        if (i >= 0 && j in l.indices) {
            l[i] = l[j].also { l[j] = l[i] }
        }
        s.copy(items = l)
    }

    // ---------- posiciones y portadas ----------
    fun savePosition(key: String, ms: Long) {
        positions[key] = ms
        store.savePositions(positions)
    }

    fun progress(m: Media): Float {
        val p = positions[m.key] ?: return 0f
        return if (m.durationMs > 0) (p.toFloat() / m.durationMs).coerceIn(0f, 1f) else 0f
    }

    fun resumePos(m: Media): Long {
        val p = positions[m.key] ?: return 0L
        return if (p > 3000 && (m.durationMs == 0L || p < m.durationMs - 3000)) p else 0L
    }

    fun setCover(key: String, uri: String?) {
        if (uri == null) covers.remove(key) else covers[key] = uri
        store.saveCovers(covers)
    }

    // ---------- audio ----------
    private fun toItem(m: Media, art: Boolean): MediaItem {
        val md = MediaMetadata.Builder().setTitle(m.title).setArtist(m.artist.ifBlank { null })
        if (art) {
            Repo.loadCover(ctx, m, covers[m.key], 400)?.let {
                md.setArtworkData(Repo.jpeg(it), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
        }
        return MediaItem.Builder()
            .setMediaId(m.key)
            .setUri(m.uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(m.uri).build())
            .setMediaMetadata(md.build())
            .build()
    }

    fun startAudio(items: List<Media>, index: Int, from: String, scope: CoroutineScope) {
        scope.launch {
            val c = controller
            if (c == null || items.isEmpty()) {
                Toast.makeText(ctx, "Reproductor no listo, reintenta", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val idx = index.coerceIn(0, items.lastIndex)
            val mis = withContext(Dispatchers.IO) {
                items.mapIndexed { i, m -> toItem(m, i in idx..(idx + 20)) }
            }
            nowFrom = from
            c.setMediaItems(mis, idx, resumePos(items[idx]))
            c.prepare()
            c.play()
        }
    }
}
