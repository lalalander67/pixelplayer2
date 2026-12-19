package mx.pixelplayer

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

enum class Section(val label: String) { AUDIO("AUDIO"), VIDEO("VIDEO"), PHOTO("FOTO") }

data class Media(
    val key: String,          // "a:12" audio, "v:5" video, "i:77" imagen/gif
    val section: Section,
    val uri: Uri,
    val name: String,
    val size: Long,
    val mime: String,
    val dateMs: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val folder: String,
    val artist: String
) {
    val isGif: Boolean get() = mime == "image/gif"
    val format: String get() = name.substringAfterLast('.', "").ifEmpty { mime.substringAfter('/') }.uppercase()
    val title: String get() = name.substringBeforeLast('.')
    val ratio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 1f
}

/** group: "playlist" | "folder" | "album". type: "audio" | "video" | "mixed" | "photo". */
data class MediaSet(
    val id: String,
    val group: String,
    val name: String,
    val type: String,
    val items: List<String>
)

class FloatPhoto(val id: Long, val uri: Uri, val ratio: Float) {
    var x by mutableFloatStateOf(60f)
    var y by mutableFloatStateOf(240f)
    var w by mutableFloatStateOf(520f)
}

sealed interface Screen {
    data object Menu : Screen
    data class Home(val section: Section) : Screen
    data class Folder(val section: Section, val folder: String?) : Screen
    data class Sets(val group: String) : Screen
    data class SetDetail(val id: String) : Screen
    data object Settings : Screen
    data class Video(val keys: List<String>, val index: Int) : Screen
    data object Audio : Screen
    data class Photo(val keys: List<String>, val index: Int) : Screen
}

sealed interface Dlg {
    data class Info(val m: Media) : Dlg
    data class Rename(val m: Media) : Dlg
    data class AddTo(val m: Media) : Dlg
    data class NewSet(val group: String) : Dlg
    data class RenameSet(val id: String) : Dlg
    data class DeleteSet(val id: String) : Dlg
    data class Pick(val key: String, val title: String) : Dlg
}
