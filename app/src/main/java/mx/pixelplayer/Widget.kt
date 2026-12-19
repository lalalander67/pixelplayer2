package mx.pixelplayer

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object WidgetUpdater {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun save(ctx: Context, id: Int, mode: String, ref: String, minutes: Int) {
        val o = JSONObject().put("mode", mode).put("ref", ref).put("min", minutes).put("idx", 0)
        sp(ctx).edit().putString("w$id", o.toString()).apply()
    }

    fun clear(ctx: Context, id: Int) {
        sp(ctx).edit().remove("w$id").apply()
        WorkManager.getInstance(ctx).cancelUniqueWork("widget_$id")
    }

    fun schedule(ctx: Context, id: Int, minutes: Int) {
        val req = PeriodicWorkRequestBuilder<WidgetWorker>(minutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setInputData(workDataOf("id" to id))
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("widget_$id", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    private fun uris(ctx: Context, mode: String, ref: String): List<Uri> = when (mode) {
        "fixed" -> listOf(Uri.parse(ref))
        "folder" -> Repo.scanImages(ctx).filter { !it.isGif && it.folder == ref }.map { it.uri }
        "album" -> {
            val s = Store(ctx).loadSets().firstOrNull { it.id == ref }
            s?.items?.filter { it.startsWith("i:") }
                ?.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.substring(2).toLong()) }
                ?: emptyList()
        }
        else -> emptyList()
    }

    fun update(ctx: Context, id: Int, advance: Boolean) {
        val raw = sp(ctx).getString("w$id", null) ?: return
        val o = JSONObject(raw)
        val list = uris(ctx, o.getString("mode"), o.getString("ref"))
        if (list.isEmpty()) return
        var idx = o.optInt("idx", 0)
        if (advance) idx += 1
        idx = if (idx >= list.size || idx < 0) 0 else idx
        o.put("idx", idx)
        sp(ctx).edit().putString("w$id", o.toString()).apply()
        val bmp = Repo.decode(ctx, list[idx], 480) ?: return
        val rv = RemoteViews(ctx.packageName, R.layout.widget_photo)
        rv.setImageViewBitmap(R.id.img, bmp)
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        rv.setOnClickPendingIntent(R.id.root, pi)
        AppWidgetManager.getInstance(ctx).updateAppWidget(id, rv)
    }
}

class WidgetWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        val id = inputData.getInt("id", -1)
        if (id >= 0) WidgetUpdater.update(applicationContext, id, true)
        return Result.success()
    }
}

class PhotoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetUpdater.update(context, it, false) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetUpdater.clear(context, it) }
    }
}

class PhotoWidgetConfigActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pickedUri by mutableStateOf<String?>(null)
    private var granted by mutableStateOf(false)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            pickedUri = uri.toString()
        }
    }
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted = has() }

    private fun perm() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    private fun has() = ContextCompat.checkSelfPermission(this, perm()) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        granted = has()
        if (!granted) permLauncher.launch(perm())
        val store = Store(this)
        val theme = PixelTheme(store.sp)
        setContent { CompositionLocalProvider(LocalTheme provides theme) { ConfigUi(store) } }
    }

    @Composable
    private fun ConfigUi(store: Store) {
        val th = LocalTheme.current
        val ctx = LocalContext.current
        var mode by remember { mutableStateOf("fixed") }
        var folderSel by remember { mutableStateOf<String?>(null) }
        var albumSel by remember { mutableStateOf<String?>(null) }
        var minutes by remember { mutableStateOf("60") }
        val folders = remember(granted) {
            if (granted) Repo.scanImages(ctx).filter { !it.isGif }.map { it.folder }.distinct().sorted() else emptyList()
        }
        val albums = remember { store.loadSets().filter { it.group == "album" } }

        Column(Modifier.fillMaxSize().background(th.bg).systemBarsPadding().padding(8.dp)) {
            PixelWindow("WIDGET DE FOTOS", Modifier.fillMaxSize(), onClose = { finish() }) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    PText("ORIGEN", color = th.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelButton("FOTO FIJA", { mode = "fixed" }, active = mode == "fixed")
                        PixelButton("CARPETA", { mode = "folder" }, active = mode == "folder")
                        PixelButton("ALBUM", { mode = "album" }, active = mode == "album")
                    }
                    Spacer(Modifier.height(10.dp))
                    when (mode) {
                        "fixed" -> {
                            PixelButton("ELEGIR FOTO", { picker.launch(arrayOf("image/*")) })
                            PText(if (pickedUri != null) "Foto elegida" else "N/A: sin foto", size = 18.sp)
                        }
                        "folder" -> {
                            if (!granted) PText("Falta permiso para leer fotos.", size = 18.sp)
                            folders.forEach { f ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    PixelButton(f, { folderSel = f }, active = folderSel == f)
                                }
                            }
                        }
                        else -> {
                            if (albums.isEmpty()) PText("N/A: aun no tienes albumes", size = 18.sp)
                            albums.forEach { a ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    PixelButton(a.name, { albumSel = a.id }, active = albumSel == a.id)
                                }
                            }
                        }
                    }
                    if (mode != "fixed") {
                        Spacer(Modifier.height(12.dp))
                        PText("CAMBIAR CADA (minutos, minimo 15)", color = th.label)
                        PInput(minutes, { minutes = it.filter { c -> c.isDigit() }.take(5) })
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            PixelButton("15", { minutes = "15" })
                            PixelButton("60", { minutes = "60" })
                            PixelButton("360", { minutes = "360" })
                            PixelButton("1440", { minutes = "1440" })
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    PixelButton("GUARDAR", {
                        val ref = when (mode) {
                            "fixed" -> pickedUri
                            "folder" -> folderSel
                            else -> albumSel
                        }
                        if (ref == null) {
                            Toast.makeText(ctx, "Elige una opcion primero", Toast.LENGTH_SHORT).show()
                        } else {
                            val mins = (minutes.toIntOrNull() ?: 60).coerceAtLeast(15)
                            WidgetUpdater.save(ctx, widgetId, mode, ref, mins)
                            if (mode == "fixed") {
                                WorkManager.getInstance(ctx).cancelUniqueWork("widget_$widgetId")
                            } else {
                                WidgetUpdater.schedule(ctx, widgetId, mins)
                            }
                            WidgetUpdater.update(ctx, widgetId, false)
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                            finish()
                        }
                    })
                }
            }
        }
    }
}
