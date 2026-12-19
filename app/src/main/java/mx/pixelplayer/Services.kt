package mx.pixelplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Reproduce audio en segundo plano y publica la notificacion tipo Spotify (pantalla bloqueada incluida). */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(pi).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/** Fotos flotantes sobre cualquier otra app (permiso "Mostrar sobre otras apps"). */
class FloatingPhotoService : Service() {
    companion object {
        const val ACTION_ADD = "mx.pixelplayer.FLOAT_ADD"
        const val ACTION_CLOSE = "mx.pixelplayer.FLOAT_CLOSE"
    }

    private lateinit var wm: WindowManager
    private val views = mutableListOf<View>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        when (intent?.action) {
            ACTION_CLOSE -> {
                closeAll()
                stopSelf()
            }
            ACTION_ADD -> {
                val uri = intent.data
                if (uri != null) add(uri, intent.getFloatExtra("ratio", 1f))
                if (views.isEmpty()) stopSelf()
            }
            else -> if (views.isEmpty()) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("floating", "Fotos flotantes", NotificationManager.IMPORTANCE_LOW))
        val close = PendingIntent.getService(
            this, 1, Intent(this, FloatingPhotoService::class.java).setAction(ACTION_CLOSE), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, "floating")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("Fotos flotantes activas")
            .setContentText("Toca para cerrarlas todas")
            .setContentIntent(close)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
    }

    private fun add(uri: Uri, ratio: Float) {
        val bmp = Repo.decode(this, uri, 1600) ?: return
        val dm = resources.displayMetrics
        val w0 = (dm.widthPixels * 0.6f).toInt()
        val lp = WindowManager.LayoutParams(
            w0, (w0 / ratio).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 60 + views.size * 40
            y = 200 + views.size * 40
        }
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                setStroke(4, Color.WHITE)
            }
            setPadding(4, 4, 4, 4)
        }
        root.addView(
            ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_XY
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            TextView(this).apply {
                text = "X"
                typeface = Typeface.MONOSPACE
                setTextColor(Color.BLACK)
                setBackgroundColor(Color.WHITE)
                setPadding(18, 6, 18, 6)
                setOnClickListener { remove(root) }
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        )

        var lastX = 0f
        var lastY = 0f
        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val nw = (lp.width * d.scaleFactor).toInt().coerceIn(200, dm.widthPixels * 3)
                lp.height = (nw / ratio).toInt()
                lp.width = nw
                wm.updateViewLayout(root, lp)
                return true
            }
        })
        root.setOnTouchListener { _, e ->
            sd.onTouchEvent(e)
            if (!sd.isInProgress && e.pointerCount == 1) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = e.rawX
                        lastY = e.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x += (e.rawX - lastX).toInt()
                        lp.y += (e.rawY - lastY).toInt()
                        lastX = e.rawX
                        lastY = e.rawY
                        wm.updateViewLayout(root, lp)
                    }
                }
            }
            if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                val idx = if (e.actionIndex == 0) 1 else 0
                lastX = e.rawX + (e.getX(idx) - e.getX(0))
                lastY = e.rawY + (e.getY(idx) - e.getY(0))
            }
            true
        }
        wm.addView(root, lp)
        views.add(root)
    }

    private fun remove(v: View) {
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
        views.remove(v)
        if (views.isEmpty()) stopSelf()
    }

    private fun closeAll() {
        views.toList().forEach {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        views.clear()
    }

    override fun onDestroy() {
        closeAll()
        super.onDestroy()
    }
}
