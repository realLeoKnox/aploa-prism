package com.aploa.prismmail

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * DecodeText — 移植自 frontend-decode/src/components/DecodeText.vue。
 *
 * 文本切换时，每个字符先在原位闪出电光蓝等宽字符（#*{}<>/=+@[]），
 * 再从做到右逐字落回真实字符（默认约 460ms）。真实字符始终在布局里占位
 * （仅被背景色临时覆盖），因此全程零布局重排。
 * 非 Decode 风格 / 关闭动效（LocalDecodeMotion == false）时退化为平滑 fadeIn。
 */
private const val DECODE_GLYPHS = "#*{}<>/=+@[]"
private const val DECODE_WINDOW = 6

internal data class DecodeCell(val text: String, val offset: Int)

/** 按 Unicode 码点拆分（代理对/emoji 算一个字符），同时记录 UTF-16 偏移供 TextLayout 定位。 */
internal fun decodeCells(text: String): List<DecodeCell> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<DecodeCell>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val n = Character.charCount(cp)
        out.add(DecodeCell(String(Character.toChars(cp)), i))
        i += n
    }
    return out
}

private fun decodeGlyphAt(k: Int, frame: Int): Char {
    val dir = k * 7 + frame * 13
    val n = DECODE_GLYPHS.length
    return DECODE_GLYPHS[((dir % n) + n) % n]
}

@Composable
fun DecodeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    decodeBg: Color = LocalDecodeColors.current.canvas,
    durationMs: Int = 460,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
    decodeFx: Boolean = LocalDecodeMotion.current,
) {
    val resolvedColor = if (color != Color.Unspecified) color else LocalContentColor.current
    val cells = remember(text) { decodeCells(text) }
    val total = cells.size
    val animate = decodeFx && total <= 140

    if (!animate) {
        // 简约经典 / 关闭解码动效：文本切换改为柔和淡入，同样无闪烁。
        val alpha = remember(text) { Animatable(1f) }
        LaunchedEffect(text) {
            alpha.snapTo(0f)
            alpha.animateTo(1f, tween(durationMillis = 200))
        }
        Text(
            text = text,
            modifier = modifier.graphicsLayer { this.alpha = alpha.value },
            color = resolvedColor,
            style = style,
            maxLines = maxLines,
            overflow = overflow,
            textAlign = textAlign ?: TextAlign.Unspecified,
        )
        return
    }

    var settled by remember(text) { mutableIntStateOf(-4) }
    var frame by remember(text) { mutableIntStateOf(0) }
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }

    LaunchedEffect(text) {
        settled = -4
        frame = 0
        if (total == 0) {
            settled = Int.MAX_VALUE
            return@LaunchedEffect
        }
        var start = 0L
        var done = false
        while (!done) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                val tMs = (now - start) / 1_000_000f
                val p = (tMs / durationMs).coerceAtMost(1f)
                if (p >= 1f) {
                    settled = Int.MAX_VALUE
                    done = true
                } else {
                    settled = floor((p * (total + 4)).toDouble()).toInt() - 4
                    frame = (tMs / 45f).toInt()
                }
            }
        }
    }

    val accent = LocalDecodeColors.current.accent
    val density = LocalDensity.current
    val baseFontPx = with(density) {
        (if (style.fontSize.isSpecified) style.fontSize else 16.sp).toPx()
    }
    val boldFx = (style.fontWeight?.weight ?: 400) >= 500
    val paint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }

    Box {
        Text(
            text = text,
            modifier = modifier,
            color = resolvedColor,
            style = style,
            maxLines = maxLines,
            overflow = overflow,
            textAlign = textAlign ?: TextAlign.Unspecified,
            onTextLayout = { layout = it },
        )
        // 覆盖层只在 draw 阶段读取 settled / frame → 动画期间不触发重组/重排。
        Canvas(Modifier.matchParentSize()) {
            val s = settled
            if (s >= total) return@Canvas
            val lr = layout ?: return@Canvas
            val from = s.coerceAtLeast(0).coerceAtMost(total)
            val winEnd = (s + DECODE_WINDOW).coerceIn(0, total)
            val laidLen = lr.layoutInput.text.length
            for (k in from until total) {
                val cell = cells[k]
                if (cell.text.isBlank()) continue
                if (cell.offset >= laidLen) continue
                val box = lr.getBoundingBox(cell.offset)
                if (box.width <= 0f || box.height <= 0f) continue
                // 用底色盖住尚未落定的真实字符（原位占位，零重排）。
                drawRect(
                    color = decodeBg,
                    topLeft = Offset(box.left - 0.5f, box.top),
                    size = Size(box.width + 1f, box.height),
                )
                if (k < winEnd) {
                    val glyph = decodeGlyphAt(k, frame)
                    val gx = box.center.x
                    val gy = box.center.y
                    drawIntoCanvas { canvas ->
                        paint.color = accent.toArgb()
                        paint.isAntiAlias = true
                        paint.typeface = Typeface.MONOSPACE
                        paint.isFakeBoldText = boldFx
                        paint.textAlign = AndroidPaint.Align.CENTER
                        paint.textSize = baseFontPx
                        canvas.nativeCanvas.drawText(
                            glyph.toString(),
                            gx,
                            gy - (paint.ascent() + paint.descent()) / 2f,
                            paint,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// GlyphSphere — 移植自 frontend-decode/src/components/DecodeField.vue mode="sphere"
// 340 个字符的 golden spiral 3D 字符球，电光蓝，缓慢旋转（约 52 秒一圈），
// 深度决定 alpha 与缩放（后 → 前，0.12→1.0 / 0.55→1.15）。
// ---------------------------------------------------------------------------
private const val SPHERE_GLYPHS = "@#*{}<>/+=●▲"
private const val SPHERE_SEED = 7
private const val SPHERE_POINTS = 340

private data class SpherePoint(
    val x: Float, val y: Float, val z: Float, val glyph: String, val scale: Float,
)

private data class ProjectedPoint(
    val px: Float, val py: Float, val depth: Float, val glyph: String, val scale: Float,
)

/** 与 DecodeField.vue 的 hash2 对齐的确定性散列（32-bit 回绕，结果 0..1）。 */
internal fun sphereHash2(x: Int, y: Int, s: Int): Float {
    var h = x * 374761393 + y * 668265263 + s * 2147483647
    h = h xor (h ushr 13)
    h = (h.toLong() * 1274126177L).toInt()
    h = h xor (h ushr 16)
    return ((h.toLong() and 0xFFFFFFFFL) % 10000L).toFloat() / 10000f
}

private fun buildSpherePoints(seed: Int = SPHERE_SEED, n: Int = SPHERE_POINTS): List<SpherePoint> {
    val golden = Math.PI * (3.0 - Math.sqrt(5.0))
    val glyphs = decodeCells(SPHERE_GLYPHS).map { it.text }
    val pts = ArrayList<SpherePoint>(n)
    for (i in 0 until n) {
        val y = 1.0 - (i.toDouble() / (n - 1)) * 2.0
        val r = Math.sqrt(1.0 - y * y)
        val theta = golden * i
        val pick = sphereHash2(i, 3, seed)
        val glyphIndex = (sphereHash2(i, 9, seed) * glyphs.size).toInt()
            .coerceIn(0, glyphs.size - 1)
        val glyph = if (pick > 0.42f) "●" else glyphs[glyphIndex]
        val scale = 0.75f + sphereHash2(i, 5, seed) * 0.5f
        pts.add(
            SpherePoint(
                x = (Math.cos(theta) * r).toFloat(),
                y = y.toFloat(),
                z = (Math.sin(theta) * r).toFloat(),
                glyph = glyph,
                scale = scale,
            )
        )
    }
    return pts
}

@Composable
fun GlyphSphere(
    modifier: Modifier = Modifier,
    color: Color = LocalDecodeColors.current.accent,
    animate: Boolean = true,
) {
    val points = remember { buildSpherePoints() }
    val timeMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(animate) {
        if (!animate) {
            timeMs.longValue = 0L
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeMs.longValue = (now - startNanos) / 1_000_000L
            }
        }
    }
    val paint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = min(size.width, size.height) * 0.42f
        if (radius <= 0f) return@Canvas
        val t = timeMs.longValue.toFloat()
        val a = t * 0.00012f
        val tilt = -0.32f
        val ca = cos(a)
        val sa = sin(a)
        val ct = cos(tilt)
        val st = sin(tilt)
        val base = max(7f, radius * 0.085f)

        val projected = ArrayList<ProjectedPoint>(points.size)
        for (p in points) {
            val x1 = p.x * ca + p.z * sa
            val z1 = -p.x * sa + p.z * ca
            val y2 = p.y * ct - z1 * st
            val z2 = p.y * st + z1 * ct
            projected.add(
                ProjectedPoint(
                    px = cx + x1 * radius,
                    py = cy + y2 * radius,
                    depth = z2,
                    glyph = p.glyph,
                    scale = p.scale,
                )
            )
        }
        projected.sortBy { it.depth }

        val colorArgb = color.toArgb()
        paint.typeface = Typeface.MONOSPACE
        paint.textAlign = AndroidPaint.Align.CENTER
        for (p in projected) {
            val front = ((p.depth + 1f) / 2f).coerceIn(0f, 1f)
            val alpha = 0.12f + front * 0.88f
            val sz = base * p.scale * (0.55f + front * 0.6f)
            if (p.glyph == "●") {
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = sz * 0.32f,
                    center = Offset(p.px, p.py),
                )
            } else {
                paint.color = colorArgb
                paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                paint.isFakeBoldText = false
                paint.textSize = sz
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText(
                        p.glyph, p.px, p.py - (paint.ascent() + paint.descent()) / 2f, paint,
                    )
                }
            }
        }
    }
}
