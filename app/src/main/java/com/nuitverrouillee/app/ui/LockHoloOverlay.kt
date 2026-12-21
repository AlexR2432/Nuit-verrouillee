package com.nuitverrouillee.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuitverrouillee.app.R
import com.nuitverrouillee.app.core.LockAnnounceText
import com.nuitverrouillee.app.core.LockHoloPolicy
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

// Palette holographique fixe (cyan électrique, violet lunaire, accent ambre),
// indépendante du thème de l'application.
private val HoloCyan = Color(0xFF6FE9FF)
private val HoloIce = Color(0xFFEAF9FF)
private val HoloLilac = Color(0xFFB9AEFF)
private val HoloViolet = Color(0xFF8E7DFF)
private val HoloAmber = Color(0xFFFFB45E)
private val HoloDeep = Color(0xFF030812)
private val HoloGlow = Color(0xFF0B3350)
private val HoloNebula = Color(0xFF141238)

private const val HOLO_REDUCED_STATIC_MS = 1_800L

/** Durée de la vidéo `res/raw/holo_lock.mp4` (5,000 s, 30 i/s, 150 images). */
private const val HOLO_VIDEO_DURATION_MS = 5_000L

/** Délai maximal laissé au lecteur pour se préparer avant de basculer sur Compose. */
private const val HOLO_VIDEO_PREPARE_TIMEOUT_MS = 3_000L

/** Garde-fou si la fin de lecture n'est jamais signalée par le lecteur. */
private const val HOLO_VIDEO_WATCHDOG_MS = 8_000L

/** Moteur de rendu de l'hologramme : vidéo embarquée, ou ancienne scène Compose en repli. */
private enum class HoloRenderMode { VIDEO, COMPOSE }

private data class HoloParticle(
    val x: Float,
    val y: Float,
    val speed: Float,
    val radius: Float,
    val phase: Float,
    val amber: Boolean
)

private fun seg(t: Float, start: Float, dur: Float): Float =
    ((t - start) / dur).coerceIn(0f, 1f)

private fun easeOutCubic(x: Float): Float = 1f - (1f - x).pow(3)

private fun easeInOut(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

/** Anneau orbital incliné : ellipse complète discrète + arc lumineux tournant. */
private fun DrawScope.orbit(
    center: Offset,
    rx: Float,
    ry: Float,
    tilt: Float,
    arcStart: Float,
    arcSweep: Float,
    ringColor: Color,
    arcColor: Color,
    ringAlpha: Float,
    arcAlpha: Float,
    strokeWidth: Float
) {
    rotate(degrees = tilt, pivot = center) {
        val topLeft = Offset(center.x - rx, center.y - ry)
        val oval = Size(rx * 2f, ry * 2f)
        drawOval(
            color = ringColor.copy(alpha = ringAlpha),
            topLeft = topLeft,
            size = oval,
            style = Stroke(strokeWidth * 0.7f)
        )
        drawArc(
            color = arcColor.copy(alpha = arcAlpha),
            startAngle = arcStart,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = topLeft,
            size = oval,
            style = Stroke(strokeWidth, cap = StrokeCap.Round)
        )
    }
}

/**
 * Moment holographique du verrouillage : lecture plein écran de la vidéo embarquée
 * `res/raw/holo_lock.mp4` (5 s, 1080 × 1920, sans son) sur fond noir pur, lancée en même
 * temps que l'annonce vocale. La vidéo est centrée sans déformation (bandes noires
 * acceptées) et se termine sur une image noire qui laisse place à l'écran de verrouillage.
 *
 * Repli : « Réduire les animations » actif ou échec du lecteur vidéo → ancienne scène
 * Compose (lune fil de fer → lune lumineuse ; image fixe sous « Réduire les animations »).
 *
 * Partagé par l'écran de verrouillage (déclenchement automatique, écran déjà allumé) et
 * par l'aperçu de l'écran principal. Les touchers sont consommés pendant la lecture ; les
 * touches volume restent traitées par `LockActivity` (geste d'urgence disponible).
 * Journalise `LOCK_HOLO|start source=… minutes=… durationMs=… phrase="…"`, puis
 * `LOCK_HOLO|stop reason=done|timeout|interrupted` ; un repli journalise
 * `LOCK_HOLO|fallback reason=…`. Le lecteur est libéré à la fin, à la sortie d'urgence,
 * à la fin du verrou et à la désactivation.
 */
@Composable
fun LockHoloOverlay(
    minutes: Int,
    source: String,
    modifier: Modifier = Modifier,
    phrase: String = LockAnnounceText.phraseForMinutes(minutes),
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val totalMs = remember(minutes) { LockHoloPolicy.durationMs(minutes) }
    val reduced = remember { holoReducedMotion(appContext) }
    val progress = remember(minutes, source) { Animatable(0f) }
    val loggedDone = remember(minutes, source) { AtomicBoolean(false) }
    val log = remember(appContext) { EventLog.get(appContext) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val onFinishedState = rememberUpdatedState(onFinished)
    val modeState = remember(minutes, source) {
        mutableStateOf(if (reduced) HoloRenderMode.COMPOSE else HoloRenderMode.VIDEO)
    }
    val videoStarted = remember(minutes, source) { mutableStateOf(false) }

    val finishHolo: (String) -> Unit = remember(minutes, source) {
        { reason ->
            if (loggedDone.compareAndSet(false, true)) {
                log.append(LogEvent.LOCK_HOLO, "stop reason=$reason")
                onFinishedState.value()
            }
        }
    }
    val fallbackToCompose: (String) -> Unit = remember(minutes, source) {
        { reason ->
            if (!loggedDone.get() && modeState.value == HoloRenderMode.VIDEO) {
                modeState.value = HoloRenderMode.COMPOSE
                videoStarted.value = false
                log.append(LogEvent.LOCK_HOLO, "fallback reason=$reason")
            }
        }
    }
    val onVideoStarted: () -> Unit = remember(minutes, source) {
        {
            if (!loggedDone.get() && modeState.value == HoloRenderMode.VIDEO) {
                videoStarted.value = true
            }
        }
    }
    val onVideoCompleted: () -> Unit = remember(minutes, source) {
        { finishHolo("done") }
    }
    val onVideoFailed: (String) -> Unit = remember(minutes, source) {
        { detail -> fallbackToCompose(detail) }
    }

    LaunchedEffect(minutes, source) {
        val startDurationMs = if (modeState.value == HoloRenderMode.VIDEO) {
            HOLO_VIDEO_DURATION_MS
        } else {
            totalMs
        }
        log.append(
            LogEvent.LOCK_HOLO,
            "start source=$source minutes=$minutes durationMs=$startDurationMs phrase=\"$phrase\""
        )
        if (reduced) {
            log.append(LogEvent.LOCK_HOLO, "fallback reason=reduced_motion")
        }
    }

    // Ancienne horloge Compose : utilisée sous « Réduire les animations » et en repli.
    LaunchedEffect(modeState.value, minutes, source) {
        if (modeState.value != HoloRenderMode.COMPOSE) return@LaunchedEffect
        if (reduced) {
            progress.snapTo(1f)
            delay(HOLO_REDUCED_STATIC_MS)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = totalMs.toInt(), easing = LinearEasing)
            )
        }
        finishHolo("done")
    }

    // Garde-fous du lecteur : préparation trop longue → repli Compose ; lecture dont la fin
    // n'est jamais signalée → fin de l'hologramme.
    LaunchedEffect(modeState.value, videoStarted.value, minutes, source) {
        if (modeState.value != HoloRenderMode.VIDEO) return@LaunchedEffect
        if (!videoStarted.value) {
            delay(HOLO_VIDEO_PREPARE_TIMEOUT_MS)
            if (modeState.value == HoloRenderMode.VIDEO && !videoStarted.value) {
                fallbackToCompose("prepare_timeout")
            }
        } else {
            delay(HOLO_VIDEO_WATCHDOG_MS)
            if (modeState.value == HoloRenderMode.VIDEO && !loggedDone.get()) {
                finishHolo("timeout")
            }
        }
    }

    // Sortie d'urgence (compte à rebours par-dessus), fin du verrou, désactivation, écran
    // verrouillé : l'Activity perd le premier plan → arrêt immédiat et libération du lecteur.
    DisposableEffect(lifecycleOwner, minutes, source) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                finishHolo("interrupted")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(minutes, source) {
        onDispose {
            if (loggedDone.compareAndSet(false, true)) {
                EventLog.get(appContext).append(LogEvent.LOCK_HOLO, "stop reason=interrupted")
            }
        }
    }

    if (modeState.value == HoloRenderMode.VIDEO) {
        HoloVideoLayer(
            appContext = appContext,
            modifier = modifier,
            onStarted = onVideoStarted,
            onCompleted = onVideoCompleted,
            onFailed = onVideoFailed
        )
    } else {
        HoloComposeScene(
            minutes = minutes,
            phrase = phrase,
            progressValue = progress.value,
            reduced = reduced,
            modifier = modifier
        )
    }
}

/**
 * Couche de lecture vidéo (API Android natives, aucune dépendance supplémentaire) :
 * `MediaPlayer` rendu dans une `TextureView` (donc dans le calque de l'application, sans
 * surface séparée ni prise de focus audio), centrée dans un cadre noir plein écran. Le
 * volume du lecteur est forcé à 0 : la vidéo est muette et ne gêne jamais la voix. Les
 * touchers sont consommés pour ne rien laisser filtrer vers l'écran sous-jacent ; les
 * touches volume restent gérées par `LockActivity` (geste d'urgence).
 */
@Composable
private fun HoloVideoLayer(
    appContext: Context,
    modifier: Modifier,
    onStarted: () -> Unit,
    onCompleted: () -> Unit,
    onFailed: (String) -> Unit
) {
    val uri = remember(appContext) {
        "android.resource://${appContext.packageName}/${R.raw.holo_lock}".toUri()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                HoloVideoFrame(ctx).also { frame ->
                    frame.play(
                        uri = uri,
                        started = onStarted,
                        completed = onCompleted,
                        failed = onFailed
                    )
                }
            },
            onRelease = { frame -> frame.release() }
        )
    }
}

/**
 * Conteneur du lecteur vidéo natif : `TextureView` centrée dans un cadre noir plein écran.
 * La vue se dimensionne au rapport d'aspect de la vidéo (1080 × 1920) à l'intérieur de
 * l'écran : aucune déformation, bandes noires acceptées (le cadre reste noir pur).
 */
@SuppressLint("ClickableViewAccessibility")
private class HoloVideoFrame(context: Context) : FrameLayout(context) {
    val textureView = AspectTextureView(context)
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var released = false

    init {
        setBackgroundColor(android.graphics.Color.BLACK)
        textureView.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.CENTER
        )
        textureView.isFocusable = false
        textureView.isFocusableInTouchMode = false
        textureView.isClickable = false
        textureView.isLongClickable = false
        textureView.setOnTouchListener { _, _ -> true }
        addView(textureView)
    }

    fun play(
        uri: Uri,
        started: () -> Unit,
        completed: () -> Unit,
        failed: (String) -> Unit
    ) {
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surfaceTexture: SurfaceTexture,
                width: Int,
                height: Int
            ) {
                if (!released) {
                    prepare(uri, surfaceTexture, started, completed, failed)
                }
            }

            override fun onSurfaceTextureSizeChanged(
                surfaceTexture: SurfaceTexture,
                width: Int,
                height: Int
            ) {
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                if (!released) {
                    releasePlayer()
                    post { if (!released) failed("surface_destroyed") }
                }
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
            }
        }
    }

    private fun prepare(
        uri: Uri,
        surfaceTexture: SurfaceTexture,
        started: () -> Unit,
        completed: () -> Unit,
        failed: (String) -> Unit
    ) {
        try {
            val mp = MediaPlayer()
            player = mp
            // Animation muette : usage inconnu, volume 0, aucun focus audio demandé.
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_UNKNOWN)
                    .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                    .build()
            )
            mp.setDataSource(context, uri)
            val target = Surface(surfaceTexture)
            surface = target
            mp.setSurface(target)
            mp.setVolume(0f, 0f)
            mp.isLooping = false
            mp.setOnVideoSizeChangedListener { _, width, height ->
                if (!released && width > 0 && height > 0) {
                    textureView.setVideoSize(width, height)
                }
            }
            mp.setOnPreparedListener { prepared ->
                if (released || prepared !== player) return@setOnPreparedListener
                val videoWidth = prepared.videoWidth
                val videoHeight = prepared.videoHeight
                if (videoWidth > 0 && videoHeight > 0) {
                    textureView.setVideoSize(videoWidth, videoHeight)
                }
                started()
                try {
                    prepared.start()
                } catch (t: Throwable) {
                    post { if (!released) failed("start_error=${t.javaClass.simpleName}") }
                }
            }
            mp.setOnCompletionListener { finished ->
                if (released || finished !== player) return@setOnCompletionListener
                releasePlayer()
                completed()
            }
            mp.setOnErrorListener { errored, what, extra ->
                if (!released && errored === player) {
                    post {
                        if (!released) failed("playback_error what=$what extra=$extra")
                    }
                }
                true
            }
            mp.prepareAsync()
        } catch (t: Throwable) {
            post { if (!released) failed("prepare_error=${t.javaClass.simpleName}") }
        }
    }

    private fun releasePlayer() {
        val mp = player
        player = null
        if (mp != null) {
            try {
                mp.setOnPreparedListener(null)
            } catch (_: Throwable) {
            }
            try {
                mp.setOnCompletionListener(null)
            } catch (_: Throwable) {
            }
            try {
                mp.setOnErrorListener(null)
            } catch (_: Throwable) {
            }
            try {
                mp.setOnVideoSizeChangedListener(null)
            } catch (_: Throwable) {
            }
            try {
                mp.setSurface(null)
            } catch (_: Throwable) {
            }
            try {
                mp.release()
            } catch (_: Throwable) {
            }
        }
        val target = surface
        surface = null
        try {
            target?.release()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        if (released) return
        released = true
        try {
            textureView.surfaceTextureListener = null
        } catch (_: Throwable) {
        }
        releasePlayer()
    }
}

/** `TextureView` dimensionnée au rapport d'aspect de la vidéo, centrée par son parent. */
private class AspectTextureView(context: Context) : TextureView(context) {
    private var videoWidth = 0
    private var videoHeight = 0

    fun setVideoSize(width: Int, height: Int) {
        if (videoWidth == width && videoHeight == height) return
        videoWidth = width
        videoHeight = height
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        if (videoWidth > 0 && videoHeight > 0 &&
            widthMode == MeasureSpec.EXACTLY && heightMode == MeasureSpec.EXACTLY
        ) {
            val scale = minOf(
                widthSize.toFloat() / videoWidth,
                heightSize.toFloat() / videoHeight
            )
            val fittedWidth = (videoWidth * scale).roundToInt().coerceIn(1, widthSize)
            val fittedHeight = (videoHeight * scale).roundToInt().coerceIn(1, heightSize)
            setMeasuredDimension(fittedWidth, fittedHeight)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}

/**
 * Ancienne scène Compose, conservée en repli (« Réduire les animations » actif ou échec de
 * la lecture vidéo) : le croissant de lune se matérialise au centre d'anneaux HUD et
 * d'orbites inclinées (fil de fer cyan puis lune lumineuse cyan-violet), avec la durée de
 * verrouillage en grand, la phrase prononcée et une onde vocale animée. Plein écran, fond
 * noir, se dissipe seul ; image fixe de 1,8 s sous « Réduire les animations ».
 */
@Composable
private fun HoloComposeScene(
    minutes: Int,
    phrase: String,
    progressValue: Float,
    reduced: Boolean,
    modifier: Modifier = Modifier
) {
    val totalMs = remember(minutes) { LockHoloPolicy.durationMs(minutes) }
    val headline = remember(minutes) { LockHoloPolicy.headline(minutes) }
    val density = LocalDensity.current
    val p = progressValue
    val t = if (reduced) totalMs * 0.42f else p * totalMs
    val fadeStart = LockHoloPolicy.fadeStartMs(minutes).toFloat()
    val exit = if (reduced) {
        0f
    } else {
        ((t - fadeStart) / LockHoloPolicy.FADE_OUT_MS).coerceIn(0f, 1f)
    }
    val exitEase = exit * exit * (3f - 2f * exit)
    val appear = (t / 260f).coerceIn(0f, 1f)
    val master = (0.10f + 0.90f * appear) * (1f - exitEase)

    // Chronologie (ms) : HUD → lune fil de fer → matérialisation lumineuse → textes.
    val topIn = easeOutCubic(seg(t, 0f, 380f))
    val ringIn = easeOutCubic(seg(t, 0f, 800f))
    val wireIn = easeOutCubic(seg(t, 100f, 720f))
    val reveal = easeInOut(seg(t, 880f, 560f))
    val flash = seg(t, 880f, 620f)
    val scan = seg(t, 820f, 640f)
    val titleIn = easeOutCubic(seg(t, 520f, 460f))
    val subIn = easeOutCubic(seg(t, 760f, 420f))
    val headlineIn = easeOutCubic(seg(t, 840f, 460f))
    val phraseIn = easeOutCubic(seg(t, 980f, 440f))

    // Scintillement du projecteur, léger glitch et respiration de la lune.
    val cycle = t.toLong() % 2_100L
    val glitchActive = !reduced && (cycle in 760L..800L || cycle in 1_540L..1_575L)
    val glitchDp = if (glitchActive) ((cycle % 23L) - 11L) / 5f else 0f
    val glitchPx = with(density) { glitchDp.dp.toPx() }
    val flicker = 0.93f + 0.07f * sin(t * 0.017f) * sin(t * 0.0081f + 0.7f)
    val settle = easeInOut(seg(t, 1_200f, 500f))
    val floatPx = if (reduced) {
        0f
    } else {
        with(density) { (sin(t * 0.0021f) * 3.2f * settle).dp.toPx() }
    }
    val breathe = if (reduced) 1f else 1f + 0.012f * sin(t * 0.0027f + 0.6f) * settle
    val moonScale = 0.82f + 0.18f * wireIn
    val glowScale = (0.90f + 0.10f * reveal) * breathe
    val introEase = easeOutCubic(seg(t, 0f, 950f))

    val particles = remember {
        val rnd = Random(20261218)
        List(36) {
            HoloParticle(
                x = rnd.nextFloat(),
                y = rnd.nextFloat(),
                speed = 0.35f + rnd.nextFloat() * 1.2f,
                radius = 0.8f + rnd.nextFloat() * 1.6f,
                phase = rnd.nextFloat() * 6.283f,
                amber = rnd.nextInt(8) == 0
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer { alpha = master }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        // 1. Décor : nuit bleu nuit, halo cyan-violet derrière la lune.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.40f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        HoloGlow.copy(alpha = 0.90f),
                        HoloNebula.copy(alpha = 0.55f),
                        HoloDeep,
                        Color.Black
                    ),
                    center = Offset(cx, cy),
                    radius = h * 0.62f
                ),
                size = size
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.70f)),
                    center = Offset(cx, h * 0.50f),
                    radius = h * 0.80f
                ),
                size = size
            )
        }

        // 2. Contenu central.
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "// PROTOCOLE NUIT VERROUILLÉE",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                color = HoloCyan.copy(alpha = 0.80f),
                modifier = Modifier.graphicsLayer { alpha = topIn }
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier.size(300.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    val sec = t / 1000f
                    val ringAlpha = (0.18f + 0.82f * ringIn) * flicker

                    // Éclat de matérialisation derrière la lune.
                    if (flash > 0f && flash < 1f) {
                        val f = 1f - flash
                        val flashR = r * (0.55f + 0.80f * flash)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    HoloCyan.copy(alpha = 0.42f * f * f),
                                    HoloViolet.copy(alpha = 0.18f * f * f),
                                    Color.Transparent
                                ),
                                center = c,
                                radius = flashR
                            ),
                            radius = flashR,
                            center = c
                        )
                    }
                    // Halo cyan-violet permanent.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                HoloCyan.copy(alpha = 0.16f * ringAlpha),
                                HoloViolet.copy(alpha = 0.08f * ringAlpha),
                                Color.Transparent
                            ),
                            center = c,
                            radius = r * 0.78f
                        ),
                        radius = r * 0.78f,
                        center = c
                    )
                    // Cercles HUD et graduations tournantes.
                    drawCircle(
                        color = HoloCyan.copy(alpha = 0.16f * ringAlpha),
                        radius = r * 0.86f,
                        center = c,
                        style = Stroke(1.dp.toPx())
                    )
                    for (i in 0 until 60) {
                        val ang = ((i * 6f + sec * 5f) % 360f) * PI.toFloat() / 180f
                        val long = i % 5 == 0
                        val r1 = r * 0.885f
                        val r2 = r * (if (long) 0.935f else 0.915f)
                        drawLine(
                            color = HoloCyan.copy(
                                alpha = (if (long) 0.42f else 0.20f) * ringAlpha
                            ),
                            start = Offset(c.x + cos(ang) * r1, c.y + sin(ang) * r1),
                            end = Offset(c.x + cos(ang) * r2, c.y + sin(ang) * r2),
                            strokeWidth = (if (long) 1.6.dp else 1.dp).toPx()
                        )
                    }
                    val arcR = r * 0.955f
                    for (i in 0 until 3) {
                        drawArc(
                            color = HoloCyan.copy(alpha = 0.80f * ringAlpha),
                            startAngle = sec * 46f + i * 120f,
                            sweepAngle = 54f,
                            useCenter = false,
                            topLeft = Offset(c.x - arcR, c.y - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    // Orbites inclinées façon anneaux lunaires (cyan et violet).
                    val orbitIn = easeOutCubic(seg(t, 140f, 760f))
                    val oR = r * (0.72f + 0.36f * orbitIn)
                    orbit(
                        center = c,
                        rx = oR,
                        ry = oR * 0.34f,
                        tilt = -24f,
                        arcStart = sec * 62f,
                        arcSweep = 128f,
                        ringColor = HoloCyan,
                        arcColor = HoloCyan,
                        ringAlpha = 0.16f * orbitIn * flicker,
                        arcAlpha = 0.82f * orbitIn * flicker,
                        strokeWidth = 1.8.dp.toPx()
                    )
                    orbit(
                        center = c,
                        rx = oR * 0.97f,
                        ry = oR * 0.30f,
                        tilt = 27f,
                        arcStart = -sec * 74f + 200f,
                        arcSweep = 112f,
                        ringColor = HoloViolet,
                        arcColor = HoloViolet,
                        ringAlpha = 0.18f * orbitIn * flicker,
                        arcAlpha = 0.82f * orbitIn * flicker,
                        strokeWidth = 1.8.dp.toPx()
                    )
                    // Progression de l'animation.
                    val progR = r * 0.80f
                    drawArc(
                        color = HoloCyan.copy(alpha = 0.50f * ringAlpha),
                        startAngle = -90f,
                        sweepAngle = 360f * (if (reduced) 1f else p),
                        useCenter = false,
                        topLeft = Offset(c.x - progR, c.y - progR),
                        size = Size(progR * 2f, progR * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    if (!reduced) {
                        val pulse = (t / 2_000f) % 1f
                        drawCircle(
                            color = HoloCyan.copy(alpha = 0.28f * (1f - pulse) * ringAlpha),
                            radius = r * (0.40f + 0.60f * pulse),
                            center = c,
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                    }
                    // Balayage vertical de matérialisation.
                    if (!reduced && scan > 0f && scan < 1f) {
                        val sy = size.height * scan
                        val a = sin(PI.toFloat() * scan)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    HoloCyan.copy(alpha = 0.22f * a),
                                    Color.Transparent
                                ),
                                startY = sy - 46f,
                                endY = sy + 46f
                            ),
                            topLeft = Offset(0f, sy - 46f),
                            size = Size(size.width, 92f)
                        )
                        drawLine(
                            color = HoloIce.copy(alpha = 0.65f * a),
                            start = Offset(c.x - r * 0.78f, sy),
                            end = Offset(c.x + r * 0.78f, sy),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                // Lune fil de fer (assemblage), puis lune lumineuse (matérialisation).
                Image(
                    painter = painterResource(R.drawable.holo_moon_wire),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = wireIn * (1f - 0.58f * reveal) * flicker
                            translationX = glitchPx
                            translationY = floatPx
                            rotationZ = -16f * (1f - wireIn)
                            scaleX = moonScale * breathe
                            scaleY = moonScale * breathe
                        }
                )
                Image(
                    painter = painterResource(R.drawable.holo_moon_glow),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = reveal * flicker
                            translationX = glitchPx * 0.6f
                            translationY = floatPx
                            scaleX = glowScale
                            scaleY = glowScale
                        }
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "NUIT VERROUILLÉE",
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 5.sp,
                style = TextStyle(
                    brush = Brush.linearGradient(
                        colors = listOf(HoloCyan, HoloIce, HoloLilac, HoloViolet)
                    ),
                    shadow = holoGlow(16f)
                ),
                modifier = Modifier.graphicsLayer {
                    alpha = titleIn
                    translationX = glitchPx * 0.4f
                    translationY = (1f - titleIn) * 6.dp.toPx()
                }
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "VERROUILLAGE ACTIF  ·  DURÉE",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 2.5.sp,
                color = HoloLilac.copy(alpha = 0.90f),
                modifier = Modifier.graphicsLayer { alpha = subIn }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = headline,
                color = HoloIce,
                fontSize = if (headline.length <= 10) 46.sp else 34.sp,
                lineHeight = if (headline.length <= 10) 50.sp else 38.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 2.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = holoGlow(24f)),
                modifier = Modifier.graphicsLayer {
                    alpha = headlineIn
                    translationX = glitchPx
                    translationY = (1f - headlineIn) * 8.dp.toPx()
                }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "« $phrase »",
                color = HoloIce.copy(alpha = 0.92f),
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = phraseIn
                    translationY = (1f - phraseIn) * 6.dp.toPx()
                }
            )
            Spacer(Modifier.height(16.dp))
            Canvas(
                modifier = Modifier
                    .width(238.dp)
                    .height(34.dp)
                    .graphicsLayer { alpha = subIn }
            ) {
                val bars = 29
                val step = size.width / bars
                val cy = size.height / 2f
                val speaking = t >= 900f && t <= fadeStart
                for (i in 0 until bars) {
                    val centerFactor =
                        1f - abs(i - (bars - 1) / 2f) / ((bars - 1) / 2f) * 0.55f
                    val energy = if (speaking) {
                        0.35f + 0.65f * abs(
                            sin(t * 0.018f + i * 0.83f) * cos(t * 0.0071f + i * 0.37f)
                        )
                    } else {
                        (0.14f + 0.10f * abs(sin(t * 0.004f + i * 0.5f))) * introEase
                    }
                    val barH = size.height * energy * centerFactor
                    val x = step * (i + 0.5f)
                    drawLine(
                        color = if (i % 5 == 0) {
                            HoloAmber.copy(alpha = 0.90f)
                        } else {
                            HoloCyan.copy(alpha = 0.88f)
                        },
                        start = Offset(x, cy - barH / 2f),
                        end = Offset(x, cy + barH / 2f),
                        strokeWidth = step * 0.42f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // 3. Surcouche HUD : scanlines, balayage, poussières, coins et repères.
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            var y = 0f
            val lineStep = 12f
            while (y < h) {
                drawLine(
                    color = HoloCyan.copy(alpha = 0.024f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f
                )
                y += lineStep
            }
            if (!reduced) {
                val sweep = (t / 2_300f) % 1f
                val sy = sweep * h
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            HoloCyan.copy(alpha = 0.09f),
                            Color.Transparent
                        ),
                        startY = sy - 140f,
                        endY = sy + 140f
                    ),
                    topLeft = Offset(0f, sy - 140f),
                    size = Size(w, 280f)
                )
                drawLine(
                    color = HoloCyan.copy(alpha = 0.36f),
                    start = Offset(0f, sy),
                    end = Offset(w, sy),
                    strokeWidth = 1.4f
                )
            }
            for (pt in particles) {
                val yy = ((pt.y - t * pt.speed * 0.00008f) % 1f + 1f) % 1f
                val xx = ((pt.x + 0.015f * sin(t * 0.0011f + pt.phase)) % 1f + 1f) % 1f
                val tw = 0.45f + 0.55f * abs(sin(t * 0.0032f + pt.phase))
                drawCircle(
                    color = (if (pt.amber) HoloAmber else HoloCyan).copy(alpha = 0.5f * tw),
                    radius = pt.radius.dp.toPx(),
                    center = Offset(xx * w, yy * h)
                )
            }
            val m = 22.dp.toPx()
            val len = 32.dp.toPx()
            val corner = HoloCyan.copy(alpha = 0.58f)
            val cw = 2.dp.toPx()
            drawLine(corner, Offset(m, m), Offset(m + len, m), cw, StrokeCap.Round)
            drawLine(corner, Offset(m, m), Offset(m, m + len), cw, StrokeCap.Round)
            drawLine(corner, Offset(w - m, m), Offset(w - m - len, m), cw, StrokeCap.Round)
            drawLine(corner, Offset(w - m, m), Offset(w - m, m + len), cw, StrokeCap.Round)
            drawLine(corner, Offset(m, h - m), Offset(m + len, h - m), cw, StrokeCap.Round)
            drawLine(corner, Offset(m, h - m), Offset(m, h - m - len), cw, StrokeCap.Round)
            drawLine(
                corner, Offset(w - m, h - m), Offset(w - m - len, h - m), cw, StrokeCap.Round
            )
            drawLine(
                corner, Offset(w - m, h - m), Offset(w - m, h - m - len), cw, StrokeCap.Round
            )
            val tick = 10.dp.toPx()
            for (i in 0 until 5) {
                val ty = h * 0.34f + i * h * 0.08f
                drawLine(
                    color = HoloCyan.copy(alpha = 0.24f),
                    start = Offset(m, ty),
                    end = Offset(m + tick, ty),
                    strokeWidth = 1.2.dp.toPx()
                )
                drawLine(
                    color = HoloCyan.copy(alpha = 0.24f),
                    start = Offset(w - m, ty),
                    end = Offset(w - m - tick, ty),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
        }

        // 4. Micro-libellés HUD.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 30.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NV—HOLO // 01",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                letterSpacing = 1.6.sp,
                color = HoloCyan.copy(alpha = 0.72f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(HoloAmber, CircleShape)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "CANAL LOCAL",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    letterSpacing = 1.6.sp,
                    color = HoloCyan.copy(alpha = 0.72f)
                )
            }
        }
        Text(
            text = "PROTOCOLE DE VERROUILLAGE NOCTURNE  ·  ACTIF",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            letterSpacing = 1.8.sp,
            color = HoloCyan.copy(alpha = 0.66f)
        )
    }
}

private fun holoGlow(blurRadius: Float): Shadow = Shadow(
    color = HoloCyan.copy(alpha = 0.85f),
    offset = Offset.Zero,
    blurRadius = blurRadius
)

private fun holoReducedMotion(context: Context): Boolean = try {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) <= 0f
} catch (_: Throwable) {
    false
}
