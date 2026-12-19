package mx.pixelplayer

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var model: AppModel
    private var pendingRename: Pair<Media, String>? = null
    private var pendingCover: Media? = null
    private var future: ListenableFuture<MediaController>? = null

    private val renameLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val p = pendingRename
        pendingRename = null
        if (r.resultCode == RESULT_OK && p != null) tryRename(p.first, p.second, false)
    }

    private val coverLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val m = pendingCover
        pendingCover = null
        if (uri != null && m != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            model.setCover(m.key, uri.toString())
        }
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.granted = hasPerms()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun hasPerms(): Boolean =
        if (Build.VERSION.SDK_INT >= 33) {
            granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VIDEO) &&
                granted(Manifest.permission.READ_MEDIA_AUDIO)
        } else granted(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun askPerms() {
        val p = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS
            )
        } else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        permLauncher.launch(p)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = AppModel(applicationContext)
        model.granted = hasPerms()
        if (!model.granted) askPerms()
        val act = Actions(
            rename = { m, name -> rename(m, name) },
            pickCover = { m ->
                pendingCover = m
                coverLauncher.launch(arrayOf("image/*"))
            },
            perms = { askPerms() },
            floatOverlay = { m -> floatOverlay(m) }
        )
        setContent { App(model, act) }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        future = f
        f.addListener({
            model.controller = try {
                f.get()
            } catch (_: Exception) {
                null
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onResume() {
        super.onResume()
        model.granted = hasPerms()
        if (model.granted) lifecycleScope.launch { model.refresh() }
    }

    override fun onStop() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        model.controller = null
        super.onStop()
    }

    // ---------- renombrar ----------
    private fun rename(m: Media, input: String) {
        val clean = input.trim().replace('/', '_')
        if (clean.isEmpty()) return
        val ext = m.name.substringAfterLast('.', "")
        val finalName = if (clean.contains('.') || ext.isEmpty()) clean else "$clean.$ext"
        tryRename(m, finalName, true)
    }

    private fun tryRename(m: Media, finalName: String, retry: Boolean) {
        val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, finalName) }
        try {
            val n = contentResolver.update(m.uri, cv, null, null)
            if (n > 0) {
                toast("Renombrado")
                lifecycleScope.launch { model.refresh() }
            } else toast("No se pudo renombrar")
        } catch (e: SecurityException) {
            if (!retry) {
                toast("Sin permiso para renombrar")
                return
            }
            val sender = if (Build.VERSION.SDK_INT >= 30) {
                MediaStore.createWriteRequest(contentResolver, listOf(m.uri)).intentSender
            } else {
                (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
            }
            if (sender != null) {
                pendingRename = m to finalName
                renameLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } else toast("No se pudo renombrar")
        } catch (e: Exception) {
            toast("Error: ${e.message}")
        }
    }

    // ---------- foto sobre otras apps ----------
    private fun floatOverlay(m: Media) {
        if (!Settings.canDrawOverlays(this)) {
            toast("Activa 'Mostrar sobre otras apps' y vuelve a intentarlo")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val i = Intent(this, FloatingPhotoService::class.java)
            .setAction(FloatingPhotoService.ACTION_ADD)
            .setData(m.uri)
            .putExtra("ratio", m.ratio)
        ContextCompat.startForegroundService(this, i)
    }
}
