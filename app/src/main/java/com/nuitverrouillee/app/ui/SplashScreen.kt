package com.nuitverrouillee.app.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuitverrouillee.app.R
import kotlinx.coroutines.delay

/** Durée de l'animation complète (hors fondu de sortie) : ~1,95 s au total. */
private const val ANIMATION_MS = 1_500
private const val HOLD_MS = 200
private const val EXIT_MS = 250
private const val REDUCED_STATIC_MS = 600

/** Positions des étoiles : (x, y en fraction du petit côté, rayon en dp). */
private val stars = listOf(
    Triple(-0.34f, -0.22f, 2.6f),
    Triple(0.32f, -0.28f, 2.1f),
    Triple(-0.38f, 0.10f, 1.9f),
    Triple(0.36f, 0.12f, 2.7f),
    Triple(-0.22f, -0.36f, 1.6f),
    Triple(0.20f, 0.34f, 2.0f),
    Triple(0.04f, -0.40f, 1.5f)
)

/**
 * Écran d'introduction Compose, affiché en surimpression de l'accueil (qui se compose
 * en dessous, donc aucun blocage du chargement). Se retire seul à la fin.
 * Si « Réduire les animations » est actif : affichage statique court, sans animation.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    val reduced = remember { isReducedMotion(context) }
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    val exitAlpha = remember { Animatable(1f) }
    val accent = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onBackground

    LaunchedEffect(Unit) {
        if (reduced) {
            delay(REDUCED_STATIC_MS.toLong())
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(ANIMATION_MS, easing = LinearEasing)
            )
            delay(HOLD_MS.toLong())
            exitAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(EXIT_MS, easing = LinearEasing)
            )
        }
        onFinished()
    }

    val p = progress.value
    val logoProgress = (p / 0.35f).coerceIn(0f, 1f)
    val logoEased = 1f - (1f - logoProgress) * (1f - logoProgress)
    val logoScale = 0.84f + 0.16f * logoEased
    val nameProgress = ((p - 0.42f) / 0.33f).coerceIn(0f, 1f)
    val nameEased = 1f - (1f - nameProgress) * (1f - nameProgress)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitAlpha.value }
            .background(Color.Black)
            // Bloque les touchers pendant l'introduction (le premier écran reste intact).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val unit = size.minDimension
            stars.forEachIndexed { index, (dx, dy, radiusDp) ->
                val start = 0.08f + index * 0.06f
                val starAlpha = ((p - start) / 0.25f).coerceIn(0f, 1f)
                if (starAlpha > 0f) {
                    drawCircle(
                        color = accent.copy(alpha = 0.55f * starAlpha),
                        radius = radiusDp.dp.toPx(),
                        center = Offset(cx + dx * unit, cy + dy * unit)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(176.dp)
                    .graphicsLayer {
                        alpha = logoProgress
                        scaleX = logoScale
                        scaleY = logoScale
                    }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Nuit Verrouillée",
                color = textColor.copy(alpha = nameEased),
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.sp,
                modifier = Modifier.graphicsLayer {
                    translationY = (1f - nameEased) * 18.dp.toPx()
                }
            )
        }
    }
}

/** Vrai si le système demande de réduire (voire supprimer) les animations. */
private fun isReducedMotion(context: Context): Boolean {
    return try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) <= 0f
    } catch (_: Throwable) {
        false
    }
}
