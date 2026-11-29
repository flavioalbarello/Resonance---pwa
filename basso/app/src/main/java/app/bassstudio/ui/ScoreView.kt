package app.bassstudio.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import app.bassstudio.R
import app.bassstudio.core.EngraveOptions
import app.bassstudio.core.Engraver
import app.bassstudio.core.HitResult
import app.bassstudio.core.PBeam
import app.bassstudio.core.PGlyph
import app.bassstudio.core.PLine
import app.bassstudio.core.PRect
import app.bassstudio.core.PText
import app.bassstudio.core.PTie
import app.bassstudio.core.Role
import app.bassstudio.core.Song

/** Disegna pentagramma e tab con le primitive dell'Engraver, e passa i tocchi all'editor. */
@Composable
fun ScoreView(
    song: Song,
    modifier: Modifier = Modifier,
    viewMode: ViewMode,
    selected: Int,
    selString: Int,
    playing: Int,
    zoom: Float,
    italian: Boolean,
    onTap: (HitResult) -> Unit,
) {
    val ctx = LocalContext.current
    val bravura = remember { ResourcesCompat.getFont(ctx, R.font.bravura) ?: Typeface.DEFAULT }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val sp = with(density) { (7.5f * zoom).dp.toPx() }
        val engraving = remember(song, viewMode, selected, selString, playing, widthPx, sp, italian) {
            Engraver.engrave(song, EngraveOptions(
                width = widthPx, sp = sp,
                showStaff = viewMode != ViewMode.TAB, showTab = viewMode != ViewMode.STAFF,
                selected = selected, selString = selString, playing = playing, italian = italian,
            ))
        }
        val scroll = rememberScrollState()
        // segue la riproduzione e il cursore
        val focus = if (playing >= 0) playing else selected
        LaunchedEffect(focus, engraving) {
            val h = engraving.hits.firstOrNull { it.eventIndex == focus } ?: return@LaunchedEffect
            val sys = engraving.systems[h.system]
            val viewH = constraints.maxHeight
            if (sys.top < scroll.value || sys.bottom > scroll.value + viewH) scroll.animateScrollTo((sys.top - sp * 2).toInt().coerceAtLeast(0))
        }
        val ink = colors.onSurface
        val roleColor = { r: Role ->
            when (r) {
                Role.INK -> ink
                Role.MUTED -> colors.onSurfaceVariant
                Role.SELECT -> colors.primary.copy(alpha = 0.16f)
                Role.PLAY -> colors.tertiary.copy(alpha = 0.30f)
                Role.ERROR -> colors.error
                Role.BG -> colors.surface
                Role.ACCENT -> colors.primary
            }
        }
        val glyphPaint = remember(bravura) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravura } }
        val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        Canvas(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .height(with(density) { engraving.height.toDp() })
                .pointerInput(engraving) {
                    detectTapGestures { o -> engraving.hit(o.x, o.y)?.let(onTap) }
                }
        ) {
            drawRect(colors.surface)
            for (p in engraving.prims) when (p) {
                is PRect -> drawRect(roleColor(p.role), Offset(p.x, p.y), androidx.compose.ui.geometry.Size(p.w, p.h))
                is PLine -> drawLine(roleColor(p.role), Offset(p.x1, p.y1), Offset(p.x2, p.y2), p.w)
                is PBeam -> {
                    val path = Path().apply {
                        moveTo(p.x1, p.y1 - p.thick / 2); lineTo(p.x2, p.y2 - p.thick / 2)
                        lineTo(p.x2, p.y2 + p.thick / 2); lineTo(p.x1, p.y1 + p.thick / 2); close()
                    }
                    drawPath(path, roleColor(p.role))
                }
                is PTie -> {
                    val d = if (p.up) -p.sp * 0.9f else p.sp * 0.9f
                    val mx = (p.x1 + p.x2) / 2
                    val path = Path().apply {
                        moveTo(p.x1, p.y); quadraticTo(mx, p.y + d * 1.4f, p.x2, p.y)
                        quadraticTo(mx, p.y + d, p.x1, p.y); close()
                    }
                    drawPath(path, roleColor(p.role))
                }
                is PGlyph -> drawIntoCanvas {
                    glyphPaint.textSize = p.size; glyphPaint.color = roleColor(p.role).toArgb()
                    it.nativeCanvas.drawText(p.glyph.toString(), p.x, p.y, glyphPaint)
                }
                is PText -> drawIntoCanvas {
                    textPaint.textSize = p.size; textPaint.color = roleColor(p.role).toArgb()
                    textPaint.isFakeBoldText = p.bold
                    textPaint.textAlign = if (p.center) Paint.Align.CENTER else Paint.Align.LEFT
                    it.nativeCanvas.drawText(p.text, p.x, p.y, textPaint)
                }
            }
        }
    }
}

/** Un simbolo musicale (SMuFL) centrato nel suo riquadro: il Text di Compose taglia i glifi di Bravura. */
@Composable
fun MusicGlyph(glyph: String, modifier: Modifier = Modifier, sizeSp: Float = 7f, dy: Float = 0f) {
    val ctx = LocalContext.current
    val bravura = remember { ResourcesCompat.getFont(ctx, R.font.bravura) ?: Typeface.DEFAULT }
    val color = androidx.compose.material3.LocalContentColor.current
    val paint = remember(bravura) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravura; textAlign = Paint.Align.CENTER } }
    Canvas(modifier) {
        val sp = sizeSp.dp.toPx()
        paint.textSize = sp * 4; paint.color = color.toArgb()
        drawIntoCanvas { it.nativeCanvas.drawText(glyph, size.width / 2, size.height / 2 + dy * sp, paint) }
    }
}
