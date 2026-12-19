@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package mx.pixelplayer

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class Actions(
    val rename: (Media, String) -> Unit,
    val pickCover: (Media) -> Unit,
    val perms: () -> Unit,
    val floatOverlay: (Media) -> Unit
)

class Ui(
    val push: (Screen) -> Unit,
    val back: () -> Unit,
    val openItem: (List<Media>, Media, String) -> Unit,
    val dialog: (Dlg) -> Unit,
    val perms: () -> Unit,
    val pickCover: (Media) -> Unit,
    val floatInApp: (Media) -> Unit,
    val floatOverlay: (Media) -> Unit
)

@Composable
fun App(model: AppModel, act: Actions) {
    val th = model.theme
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Screen>(Screen.Menu) }
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    BackHandler(stack.size > 1) { stack.removeAt(stack.lastIndex) }
    LaunchedEffect(model.granted) { if (model.granted) model.refresh() }

    val ui = remember {
        Ui(
            push = { stack.add(it) },
            back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) },
            openItem = { list, m, from ->
                when {
                    m.section == Section.AUDIO -> {
                        val q = list.filter { it.section == Section.AUDIO }
                        model.startAudio(q, q.indexOf(m), from, scope)
                        stack.add(Screen.Audio)
                    }
                    m.section == Section.PHOTO || m.isGif -> {
                        val q = list.filter { it.section == Section.PHOTO || it.isGif }
                        stack.add(Screen.Photo(q.map { it.key }, q.indexOf(m)))
                    }
                    else -> {
                        val q = list.filter { it.section == Section.VIDEO && !it.isGif }
                        stack.add(Screen.Video(q.map { it.key }, q.indexOf(m)))
                    }
                }
            },
            dialog = { dialog = it },
            perms = act.perms,
            pickCover = act.pickCover,
            floatInApp = { m -> model.floats.add(FloatPhoto(System.nanoTime(), m.uri, m.ratio)) },
            floatOverlay = act.floatOverlay
        )
    }

    CompositionLocalProvider(LocalTheme provides th) {
        MaterialTheme(colorScheme = darkColorScheme()) {
            Box(Modifier.fillMaxSize().background(th.bg).systemBarsPadding()) {
                when (val s = stack.last()) {
                    is Screen.Menu -> MenuScreen(model, ui)
                    is Screen.Home -> HomeScreen(model, ui, s.section)
                    is Screen.Folder -> FolderScreen(model, ui, s.section, s.folder)
                    is Screen.Sets -> SetsScreen(model, ui, s.group)
                    is Screen.SetDetail -> SetDetailScreen(model, ui, s.id)
                    is Screen.Settings -> SettingsScreen(model, ui)
                    is Screen.Video -> VideoScreen(model, ui, s.keys, s.index)
                    is Screen.Audio -> AudioScreen(model, ui)
                    is Screen.Photo -> PhotoScreen(model, ui, s.keys, s.index)
                }
                FloatLayer(model)
            }
            DialogHost(model, act, dialog) { dialog = null }
        }
    }
}

// ============================ MENU ============================
@Composable
fun MenuRow(label: String, text: String, onClick: () -> Unit) {
    val th = LocalTheme.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PText("> ", color = th.accent, size = 26.sp)
            LabelLine(label, text, Modifier.weight(1f), size = 26.sp, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(th.frame.copy(alpha = 0.25f)))
    }
}

fun setLabel(s: MediaSet): String = when (s.group) {
    "playlist" -> s.type.uppercase()
    "album" -> "ALBUM"
    else -> "CARPETA"
}

@Composable
fun MenuScreen(model: AppModel, ui: Ui) {
    PixelWindow("PIXELPLAYER", Modifier.fillMaxSize().padding(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (!model.granted) {
                PText("Necesito permiso para leer tus archivos.")
                Spacer(Modifier.height(6.dp))
                PixelButton("DAR PERMISO", { ui.perms() })
                Spacer(Modifier.height(10.dp))
            }
            MenuRow("AUDIO", "${model.section(Section.AUDIO).size} archivos") { ui.push(Screen.Home(Section.AUDIO)) }
            MenuRow("VIDEO", "${model.section(Section.VIDEO).size} archivos") { ui.push(Screen.Home(Section.VIDEO)) }
            MenuRow("FOTO", "${model.section(Section.PHOTO).size} archivos") { ui.push(Screen.Home(Section.PHOTO)) }
            MenuRow("PLAYLISTS", "${model.sets.count { it.group == "playlist" }} listas") { ui.push(Screen.Sets("playlist")) }
            MenuRow("CARPETAS", "${model.sets.count { it.group == "folder" }} conjuntos") { ui.push(Screen.Sets("folder")) }
            if (model.nowFrom.isNotEmpty()) {
                MenuRow("AHORA", model.nowFrom) { ui.push(Screen.Audio) }
            }
            MenuRow("AJUSTES", "colores") { ui.push(Screen.Settings) }
            Spacer(Modifier.height(12.dp))
            PText(
                "Widgets: mantén pulsada la pantalla de inicio > Widgets > PixelPlayer.",
                color = LocalTheme.current.text.copy(alpha = 0.6f), size = 18.sp
            )
        }
    }
}

@Composable
fun HomeScreen(model: AppModel, ui: Ui, section: Section) {
    val files = remember(model.media, section) { model.media.filter { it.section == section } }
    val folders = remember(files) { files.groupBy { it.folder }.toList().sortedBy { it.first.lowercase() } }
    val albums = model.sets.filter { it.group == "album" }
    PixelWindow(section.label, Modifier.fillMaxSize().padding(8.dp), onClose = ui.back) {
        if (files.isEmpty() && albums.isEmpty()) PText("N/A: sin archivos")
        LazyColumn(Modifier.weight(1f)) {
            item { MenuRow("TODOS", "${files.size} archivos") { ui.push(Screen.Folder(section, null)) } }
            if (section == Section.PHOTO) {
                items(albums, key = { it.id }) { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            MenuRow("ALBUM", "${a.name} (${a.items.size})") { ui.push(Screen.SetDetail(a.id)) }
                        }
                        DotsMenu(
                            listOf(
                                MenuEntry("RENOMBRAR") { ui.dialog(Dlg.RenameSet(a.id)) },
                                MenuEntry("BORRAR") { ui.dialog(Dlg.DeleteSet(a.id)) }
                            )
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    PixelButton("+ NUEVO ALBUM", { ui.dialog(Dlg.NewSet("album")) })
                    Spacer(Modifier.height(6.dp))
                }
            }
            items(folders, key = { it.first }) { (f, l) ->
                MenuRow("RUTA", "$f (${l.size})") { ui.push(Screen.Folder(section, f)) }
            }
        }
    }
}

@Composable
fun FolderScreen(model: AppModel, ui: Ui, section: Section, folder: String?) {
    val items = remember(model.media, section, folder) {
        model.media.filter { it.section == section && (folder == null || it.folder == folder) }
    }
    PixelWindow("${section.label} > ${folder ?: "TODOS"}", Modifier.fillMaxSize().padding(8.dp), onClose = ui.back) {
        MediaList(model, ui, items, section.label, null, Modifier.weight(1f))
    }
}

// ============================ LISTAS ============================
@Composable
fun rememberCover(model: AppModel, m: Media?, px: Int): State<Bitmap?> {
    val ctx = LocalContext.current
    val custom = m?.let { model.covers[it.key] }
    return produceState<Bitmap?>(null, m?.key, custom, px) {
        value = if (m == null) null else withContext(Dispatchers.IO) { Repo.loadCover(ctx, m, custom, px) }
    }
}

@Composable
fun Thumb(model: AppModel, m: Media, modifier: Modifier) {
    val ctx = LocalContext.current
    if (m.section == Section.AUDIO) {
        val bmp by rememberCover(model, m, 360)
        Box(modifier.background(Color(0xFF111111)), contentAlignment = Alignment.Center) {
            val b = bmp
            if (b != null) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
            } else {
                PText("AUDIO", color = Color.White.copy(alpha = 0.5f))
            }
        }
    } else {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(m.uri).size(720, 405).videoFrameMillis(1000).build(),
            contentDescription = null,
            imageLoader = model.thumbLoader,
            modifier = modifier,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High
        )
    }
}

@Composable
fun MediaRow(model: AppModel, ui: Ui, m: Media, list: List<Media>, from: String, set: MediaSet?) {
    val th = LocalTheme.current
    val entries = buildList {
        add(MenuEntry("INFO") { ui.dialog(Dlg.Info(m)) })
        add(MenuEntry("RENOMBRAR") { ui.dialog(Dlg.Rename(m)) })
        add(MenuEntry("AÑADIR A...") { ui.dialog(Dlg.AddTo(m)) })
        if (m.section == Section.AUDIO) {
            add(MenuEntry("CAMBIAR PORTADA") { ui.pickCover(m) })
            if (model.covers.containsKey(m.key)) add(MenuEntry("QUITAR PORTADA") { model.setCover(m.key, null) })
        }
        if (set != null) {
            add(MenuEntry("QUITAR DE AQUI") { model.removeFrom(set.id, m.key) })
            add(MenuEntry("SUBIR") { model.move(set.id, m.key, -1) })
            add(MenuEntry("BAJAR") { model.move(set.id, m.key, 1) })
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { ui.openItem(list, m, from) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f).border(1.dp, th.frame)) {
            Thumb(model, m, Modifier.fillMaxSize())
            val badge = when {
                m.isGif -> "GIF"
                m.section != Section.PHOTO && m.durationMs > 0 -> Repo.fmtDur(m.durationMs)
                else -> null
            }
            if (badge != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 7.dp)
                        .background(Color(0xCC000000)).padding(horizontal = 4.dp)
                ) { PText(badge, color = Color.White, size = 18.sp) }
            }
            val p = model.progress(m)
            if (p > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(th.accent))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            LabelLine(m.format, m.title, maxLines = 2)
            val sub = if (m.section == Section.AUDIO) m.artist.ifBlank { "N/A" } else Repo.fmtSize(m.size)
            PText(sub, color = th.text.copy(alpha = 0.6f), size = 18.sp, maxLines = 1)
            if (m.section != Section.AUDIO && m.width > 0) {
                PText("${m.width}x${m.height}", color = th.text.copy(alpha = 0.6f), size = 18.sp, maxLines = 1)
            }
        }
        DotsMenu(entries)
    }
}

@Composable
fun MediaList(model: AppModel, ui: Ui, items: List<Media>, from: String, set: MediaSet?, modifier: Modifier = Modifier) {
    if (items.isEmpty()) {
        PText("N/A: sin archivos", modifier)
        return
    }
    LazyColumn(modifier) {
        itemsIndexed(items, key = { i, m -> "$i-${m.key}" }) { _, m -> MediaRow(model, ui, m, items, from, set) }
    }
}

@Composable
fun SetsScreen(model: AppModel, ui: Ui, group: String) {
    val title = if (group == "playlist") "PLAYLISTS" else "CARPETAS"
    val list = model.sets.filter { it.group == group }
    PixelWindow(title, Modifier.fillMaxSize().padding(8.dp), onClose = ui.back) {
        PixelButton(if (group == "playlist") "+ NUEVA PLAYLIST" else "+ NUEVA CARPETA", { ui.dialog(Dlg.NewSet(group)) })
        Spacer(Modifier.height(8.dp))
        if (list.isEmpty()) PText("N/A: aun no hay nada aqui")
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.id }) { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        MenuRow(setLabel(s), "${s.name} (${s.items.size})") { ui.push(Screen.SetDetail(s.id)) }
                    }
                    DotsMenu(
                        listOf(
                            MenuEntry("RENOMBRAR") { ui.dialog(Dlg.RenameSet(s.id)) },
                            MenuEntry("BORRAR") { ui.dialog(Dlg.DeleteSet(s.id)) }
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun SetDetailScreen(model: AppModel, ui: Ui, id: String) {
    val set = model.sets.firstOrNull { it.id == id }
    if (set == null) {
        LaunchedEffect(Unit) { ui.back() }
        return
    }
    val items = model.itemsOf(set)
    PixelWindow("${setLabel(set)} > ${set.name}", Modifier.fillMaxSize().padding(8.dp), onClose = ui.back) {
        if (set.group == "playlist" && items.isNotEmpty()) {
            PixelButton("REPRODUCIR TODO", { ui.openItem(items, items[0], set.name) })
            Spacer(Modifier.height(8.dp))
        }
        MediaList(model, ui, items, set.name, set, Modifier.weight(1f))
    }
}

// ============================ AJUSTES ============================
@Composable
fun SettingsScreen(model: AppModel, ui: Ui) {
    val th = model.theme
    val entries = listOf(
        "label" to "ETIQUETAS (tipos, carpetas)",
        "text" to "TEXTO",
        "accent" to "ACENTO (progreso)",
        "frame" to "MARCOS",
        "bg" to "FONDO",
        "player" to "LETRAS DEL REPRODUCTOR"
    )
    PixelWindow("AJUSTES", Modifier.fillMaxSize().padding(8.dp), onClose = ui.back) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            LabelLine("MP4", "ejemplo_de_archivo", size = 26.sp)
            Spacer(Modifier.height(10.dp))
            entries.forEach { (k, name) ->
                Row(
                    Modifier.fillMaxWidth().clickable { ui.dialog(Dlg.Pick(k, name)) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PText(name, Modifier.weight(1f), color = th[k])
                    Box(Modifier.size(30.dp).background(th[k]).border(2.dp, th.frame))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(th.frame.copy(alpha = 0.25f)))
            }
            Spacer(Modifier.height(14.dp))
            PixelButton("RESTABLECER COLORES", { th.reset() })
        }
    }
}

// ============================ DIALOGOS ============================
@Composable
fun DialogHost(model: AppModel, act: Actions, d: Dlg?, close: () -> Unit) {
    when (d) {
        null -> {}
        is Dlg.Info -> PDialog("INFO", close) {
            Repo.infoLines(d.m).forEach { (k, v) -> LabelLine(k, v, Modifier.padding(vertical = 2.dp)) }
            Spacer(Modifier.height(10.dp))
            PixelButton("CERRAR", close)
        }
        is Dlg.Rename -> {
            var name by remember { mutableStateOf(d.m.title) }
            PDialog("RENOMBRAR", close) {
                PText("Si no escribes extension se conserva .${d.m.format.lowercase()}", size = 18.sp)
                Spacer(Modifier.height(6.dp))
                PInput(name, { name = it })
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton("ACEPTAR", { act.rename(d.m, name); close() })
                    PixelButton("CANCELAR", close)
                }
            }
        }
        is Dlg.AddTo -> AddToDialog(model, d.m, close)
        is Dlg.NewSet -> {
            var name by remember { mutableStateOf("") }
            var type by remember { mutableStateOf("audio") }
            PDialog(if (d.group == "playlist") "NUEVA PLAYLIST" else if (d.group == "album") "NUEVO ALBUM" else "NUEVA CARPETA", close) {
                PInput(name, { name = it })
                if (d.group == "playlist") {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelButton("AUDIO", { type = "audio" }, active = type == "audio")
                        PixelButton("VIDEO", { type = "video" }, active = type == "video")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton("CREAR", {
                        val t = when (d.group) { "playlist" -> type; "album" -> "photo"; else -> "mixed" }
                        model.newSet(d.group, name, t)
                        close()
                    })
                    PixelButton("CANCELAR", close)
                }
            }
        }
        is Dlg.RenameSet -> {
            var name by remember { mutableStateOf(model.sets.firstOrNull { it.id == d.id }?.name ?: "") }
            PDialog("RENOMBRAR", close) {
                PInput(name, { name = it })
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton("ACEPTAR", { model.renameSet(d.id, name); close() })
                    PixelButton("CANCELAR", close)
                }
            }
        }
        is Dlg.DeleteSet -> PDialog("BORRAR", close) {
            PText("Se borra solo la lista, no los archivos.")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelButton("BORRAR", { model.deleteSet(d.id); close() })
                PixelButton("CANCELAR", close)
            }
        }
        is Dlg.Pick -> ColorPickerDialog(d.title, model.theme[d.key], close) {
            model.theme.set(d.key, it.toArgb())
            close()
        }
    }
}

@Composable
fun AddToDialog(model: AppModel, m: Media, close: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    val compatible = model.sets.filter { s ->
        when (s.group) {
            "playlist" -> (m.section == Section.AUDIO && s.type == "audio") || (m.section == Section.VIDEO && s.type == "video")
            "album" -> m.section == Section.PHOTO
            else -> true
        }
    }
    fun done(id: String) {
        model.addTo(id, m.key)
        Toast.makeText(ctx, "Añadido", Toast.LENGTH_SHORT).show()
        close()
    }
    PDialog("AÑADIR A", close) {
        if (compatible.isEmpty()) PText("N/A: aun no tienes listas compatibles. Crea una abajo.", size = 18.sp)
        compatible.forEach { s ->
            Box(Modifier.fillMaxWidth().clickable { done(s.id) }.padding(vertical = 8.dp)) {
                LabelLine(setLabel(s), s.name, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        PText("NUEVA:", color = LocalTheme.current.label)
        PInput(name, { name = it })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (m.section == Section.PHOTO) {
                PixelButton("+ ALBUM", { done(model.newSet("album", name, "photo")) })
            } else {
                val t = if (m.section == Section.AUDIO) "audio" else "video"
                PixelButton("+ PLAYLIST", { done(model.newSet("playlist", name, t)) })
            }
            PixelButton("+ CARPETA", { done(model.newSet("folder", name, "mixed")) })
        }
    }
}

// ============================ VIDEO ============================
@Composable
fun VideoScreen(model: AppModel, ui: Ui, keys: List<String>, index: Int) {
    val ctx = LocalContext.current
    val items = remember(keys) { keys.mapNotNull { model.byKey[it] } }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { ui.back() }
        return
    }
    val player = remember { ExoPlayer.Builder(ctx).build() }
    fun save() {
        val id = player.currentMediaItem?.mediaId ?: return
        val d = player.duration
        val p = player.currentPosition
        model.savePosition(id, if (d > 0 && p > d - 3000) 0L else p)
    }
    LaunchedEffect(Unit) {
        val idx = index.coerceIn(0, items.lastIndex)
        player.setMediaItems(
            items.map { MediaItem.Builder().setMediaId(it.key).setUri(it.uri).build() },
            idx, model.resumePos(items[idx])
        )
        player.prepare()
        player.playWhenReady = true
        while (true) {
            delay(2000)
            save()
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val ob = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
        owner.lifecycle.addObserver(ob)
        onDispose {
            owner.lifecycle.removeObserver(ob)
            save()
            player.release()
        }
    }
    val th = LocalTheme.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = player
                    useController = true
                    keepScreenOn = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x99000000)).border(2.dp, th.frame)
                .clickable { ui.back() }.padding(8.dp)
        ) { PixelIcon(Pat.back, th.frame, 22.dp) }
    }
}

// ============================ FOTOS ============================
@Composable
fun ZoomImage(model: AppModel, m: Media) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        val multi = ev.changes.count { it.pressed } > 1
                        if (multi || scale > 1f) {
                            val zoom = ev.calculateZoom()
                            val pan = ev.calculatePan()
                            scale = (scale * zoom).coerceIn(1f, 8f)
                            val mx = size.width * (scale - 1f) / 2f
                            val my = size.height * (scale - 1f) / 2f
                            offset = if (scale <= 1f) Offset.Zero
                            else Offset((offset.x + pan.x).coerceIn(-mx, mx), (offset.y + pan.y).coerceIn(-my, my))
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else scale = 3f
                })
            }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(m.uri).size(3000).build(),
            contentDescription = null,
            imageLoader = model.fullLoader,
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y
            ),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High
        )
    }
}

@Composable
fun PhotoScreen(model: AppModel, ui: Ui, keys: List<String>, index: Int) {
    val th = LocalTheme.current
    val items = remember(keys) { keys.mapNotNull { model.byKey[it] } }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { ui.back() }
        return
    }
    val pager = rememberPagerState(initialPage = index.coerceIn(0, items.lastIndex)) { items.size }
    val cur = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.border(2.dp, th.frame).clickable { ui.back() }.padding(6.dp)) { PixelIcon(Pat.back, th.frame, 20.dp) }
            Spacer(Modifier.width(10.dp))
            LabelLine("${pager.currentPage + 1}/${items.size}", cur.title, Modifier.weight(1f), maxLines = 1)
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page -> ZoomImage(model, items[page]) }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton("INFO", { ui.dialog(Dlg.Info(cur)) })
            PixelButton("FLOTAR", { ui.floatInApp(cur) })
            PixelButton("SOBRE APPS", { ui.floatOverlay(cur) })
        }
    }
}

@Composable
fun FloatLayer(model: AppModel) {
    val th = LocalTheme.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    model.floats.toList().forEach { p ->
        key(p.id) {
            Box(
                Modifier
                    .offset { IntOffset(p.x.roundToInt(), p.y.roundToInt()) }
                    .width(with(density) { p.w.toDp() })
                    .aspectRatio(p.ratio)
                    .background(th.bg)
                    .border(2.dp, th.frame)
                    .pointerInput(p.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            p.x += pan.x
                            p.y += pan.y
                            p.w = (p.w * zoom).coerceIn(200f, 4000f)
                        }
                    }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(p.uri).size(2000).build(),
                    contentDescription = null,
                    imageLoader = model.fullLoader,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.High
                )
                Box(
                    Modifier.align(Alignment.TopEnd).background(th.frame).clickable { model.floats.remove(p) }.padding(4.dp)
                ) { PixelIcon(Pat.close, th.bg, 14.dp) }
            }
        }
    }
}

// ============================ AUDIO (estilo Spotify) ============================
@Composable
fun AudioScreen(model: AppModel, ui: Ui) {
    val th = LocalTheme.current
    val c = model.controller
    var playing by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf<String?>(null) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var shuffle by remember { mutableStateOf(false) }
    var rep by remember { mutableIntStateOf(0) }

    DisposableEffect(c) {
        if (c == null) return@DisposableEffect onDispose { }
        val sync = {
            playing = c.isPlaying
            key = c.currentMediaItem?.mediaId
            dur = c.duration.coerceAtLeast(0L)
            shuffle = c.shuffleModeEnabled
            rep = c.repeatMode
        }
        val l = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                sync()
                if (player.playbackState == Player.STATE_ENDED) key?.let { model.savePosition(it, 0L) }
            }
        }
        sync()
        c.addListener(l)
        onDispose { c.removeListener(l) }
    }
    LaunchedEffect(c) {
        var n = 0
        while (true) {
            if (c != null) {
                pos = c.currentPosition
                dur = c.duration.coerceAtLeast(0L)
                n++
                if (c.isPlaying && n % 4 == 0) key?.let { model.savePosition(it, pos) }
            }
            delay(500)
        }
    }

    val m = key?.let { model.byKey[it] }
    val bmp by rememberCover(model, m, 1024)
    val avg = remember(bmp) { bmp?.let { Repo.avgColor(it) } }
    val top = avg?.let { Color(it).copy(alpha = 1f).dim(0.55f) } ?: th.frame.copy(alpha = 0.25f)
    val pc = th.player

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, th.bg))).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable { ui.back() }.padding(8.dp)) { PixelIcon(Pat.back, pc, 24.dp) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                PText("REPRODUCIENDO DESDE", color = pc.copy(alpha = 0.7f), size = 18.sp)
                PText(model.nowFrom, color = pc, maxLines = 1)
            }
            DotsMenu(
                buildList {
                    if (m != null) {
                        add(MenuEntry("CAMBIAR PORTADA") { ui.pickCover(m) })
                        if (model.covers.containsKey(m.key)) add(MenuEntry("QUITAR PORTADA") { model.setCover(m.key, null) })
                        add(MenuEntry("INFO") { ui.dialog(Dlg.Info(m)) })
                        add(MenuEntry("AÑADIR A...") { ui.dialog(Dlg.AddTo(m)) })
                    }
                }
            )
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(1f).border(2.dp, th.frame), contentAlignment = Alignment.Center) {
            val b = bmp
            if (b != null) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
            } else {
                PText("SIN PORTADA", color = pc)
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth()) {
            PText(m?.title ?: "-", color = pc, size = 32.sp, maxLines = 2)
            PText(m?.artist?.ifBlank { null } ?: "N/A", color = pc.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(12.dp))
        PixelSeekBar(if (dur > 0) pos.toFloat() / dur else 0f, { f -> c?.seekTo((f * dur).toLong()) })
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            PText(Repo.fmtDur(pos), color = pc.copy(alpha = 0.7f), size = 18.sp)
            PText(Repo.fmtDur(dur), color = pc.copy(alpha = 0.7f), size = 18.sp)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            PixelButton("ALEAT", { c?.shuffleModeEnabled = !shuffle }, active = shuffle)
            Box(Modifier.border(2.dp, th.frame).clickable { c?.seekToPrevious() }.padding(10.dp)) { PixelIcon(Pat.prev, pc, 28.dp) }
            Box(
                Modifier.size(76.dp).background(pc).border(3.dp, th.frame).clickable { if (playing) c?.pause() else c?.play() },
                contentAlignment = Alignment.Center
            ) { PixelIcon(if (playing) Pat.pause else Pat.play, th.bg, 40.dp) }
            Box(Modifier.border(2.dp, th.frame).clickable { c?.seekToNext() }.padding(10.dp)) { PixelIcon(Pat.next, pc, 28.dp) }
            PixelButton(
                when (rep) { 0 -> "REP:NO"; 2 -> "REP:TODO"; else -> "REP:UNO" },
                { c?.repeatMode = when (rep) { 0 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } },
                active = rep != 0
            )
        }
    }
}
