package com.nuitverrouillee.app.ui

import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.ui.theme.Moon
import com.nuitverrouillee.app.ui.theme.Success
import com.nuitverrouillee.app.ui.theme.Warning
import kotlin.math.roundToInt

@Composable
fun ScreenScaffold(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // Surface : fournit LocalContentColor (onBackground) aux textes hors Card, comme le
    // titre d'écran ou les paragraphes d'aide, pour un contraste lisible dans tous les thèmes.
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                        Text("‹ Retour", color = Moon)
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.sp
            )
            content()
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun StatusDot(ok: Boolean, manual: Boolean = false) {
    val color = when {
        ok -> Success
        manual -> Warning
        else -> MaterialTheme.colorScheme.error
    }
    Box(
        modifier = Modifier
            .size(10.dp)
            .background(color, CircleShape)
    )
}

@Composable
fun SettingRow(
    title: String,
    description: String? = null,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
fun TimeRow(
    label: String,
    minutes: Int,
    onChange: (Int) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = { showTimePicker(context, minutes, onChange) }) {
            Text(
                TimeWindow.formatTime(minutes),
                style = MaterialTheme.typography.titleLarge,
                color = Moon
            )
        }
    }
}

fun showTimePicker(context: Context, minutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(hour * 60 + minute) },
        (minutes / 60).coerceIn(0, 23),
        (minutes % 60).coerceIn(0, 59),
        true
    ).show()
}

/**
 * Ligne de teinte (0–359°) : un rectangle dégradé arc-en-ciel sur lequel on touche ou glisse
 * pour choisir la couleur. Le curseur circulaire reprend la teinte sélectionnée.
 */
@Composable
fun HueBar(
    hue: Int,
    onHueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentHue = hue.mod(360)
    val currentOnHueChange by rememberUpdatedState(onHueChange)
    val spectrum = remember {
        (0..6).map { index -> Color.hsv((index * 60).toFloat() % 360f, 0.78f, 0.95f) }
    }
    val accent = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.onBackground

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = "Ligne de teinte"
                stateDescription = "Teinte $currentHue degrés"
                progressBarRangeInfo = ProgressBarRangeInfo(currentHue.toFloat(), 0f..359f)
                setProgress { target ->
                    currentOnHueChange(target.roundToInt().coerceIn(0, 359))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    currentOnHueChange(hueFromX(offset.x, size.width))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        currentOnHueChange(hueFromX(offset.x, size.width))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        currentOnHueChange(hueFromX(change.position.x, size.width))
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val barHeight = 18.dp.toPx()
            val barTop = (size.height - barHeight) / 2f
            val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
            drawRoundRect(
                brush = Brush.horizontalGradient(colors = spectrum),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = corner
            )
            val thumbRadius = 11.dp.toPx()
            val cx = (currentHue / 359f) * size.width
            val center = Offset(
                cx.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius)),
                size.height / 2f
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.55f),
                radius = thumbRadius + 2.dp.toPx(),
                center = center
            )
            drawCircle(color = ring, radius = thumbRadius, center = center)
            drawCircle(color = accent, radius = thumbRadius - 3.dp.toPx(), center = center)
        }
    }
}

private fun hueFromX(x: Float, width: Int): Int {
    if (width <= 0) return 0
    return ((x / width).coerceIn(0f, 1f) * 359f).roundToInt().coerceIn(0, 359)
}
