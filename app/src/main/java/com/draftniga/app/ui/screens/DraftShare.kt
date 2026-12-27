package com.draftniga.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.draftniga.app.R
import com.draftniga.app.data.BundleData
import com.draftniga.app.draft.DraftState
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.WinResult
import com.draftniga.app.ui.theme.InkColors
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

internal data class SharePalette(
    val bg: Int,
    val surface: Int,
    val raised: Int,
    val hair: Int,
    val hairStrong: Int,
    val ink: Int,
    val ink2: Int,
    val ink3: Int,
    val accent: Int,
    val onAccent: Int,
    val ember: Int,
)

internal fun sharePalette(ink: InkColors): SharePalette = SharePalette(
    bg = ink.bg.toArgb(),
    surface = ink.surface.toArgb(),
    raised = ink.raised.toArgb(),
    hair = ink.hair.toArgb(),
    hairStrong = ink.hairStrong.toArgb(),
    ink = ink.ink.toArgb(),
    ink2 = ink.ink2.toArgb(),
    ink3 = ink.ink3.toArgb(),
    accent = ink.accent.toArgb(),
    onAccent = ink.onAccent.toArgb(),
    ember = ink.ember.toArgb(),
)

private fun shortLaneName(lane: Int): String = when (val name = EngineConfig.laneName(lane).lowercase()) {
    "jungle" -> "jg"
    else -> name
}

private fun heroName(bundle: BundleData, id: Int): String = bundle.byId[id]?.name ?: "#$id"

private fun filledPicks(ids: List<Int?>): List<Int> = ids.filterNotNull()

internal fun draftShareText(
    bundle: BundleData,
    state: DraftState,
    win: WinResult?,
    today: LocalDate = LocalDate.now(),
): String = buildString {
    appendLine("Draft summary · $today")
    win?.let {
        val ally = (it.pA * 100).toInt()
        val lo = (it.band10 * 100).toInt()
        val hi = (it.band90 * 100).toInt()
        appendLine("Win estimate: $ally% ($lo-$hi%)")
    } ?: appendLine("Win estimate: not available")
    appendLine()
    appendLine("Ally")
    val allies = state.allies.mapIndexedNotNull { index, id ->
        id?.let { heroName(bundle, it) + state.allyLanes[index]?.let { lane -> " · ${shortLaneName(lane)}" }.orEmpty() }
    }
    if (allies.isEmpty()) appendLine("- none") else allies.forEach { appendLine("- $it") }
    appendLine()
    appendLine("Enemy")
    val enemies = state.enemies.mapIndexedNotNull { index, id ->
        id?.let { heroName(bundle, it) + state.enemyLanes[index]?.let { lane -> " · ${shortLaneName(lane)}" }.orEmpty() }
    }
    if (enemies.isEmpty()) appendLine("- none") else enemies.forEach { appendLine("- $it") }
    appendLine()
    appendLine("Bans")
    val bans = filledPicks(state.bans).map { heroName(bundle, it) }
    if (bans.isEmpty()) appendLine("- none") else bans.forEach { appendLine("- $it") }
}.trimEnd()

internal fun draftShareFileName(): String = "draft-summary.png"


internal fun renderDraftShareImage(
    context: Context,
    bundle: BundleData,
    state: DraftState,
    win: WinResult?,
    palette: SharePalette,
    today: LocalDate = LocalDate.now(),
): Bitmap {
    val width = 1080
    val pad = 56f
    val height = 1060
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(palette.bg)

    val bold = runCatching { ResourcesCompat.getFont(context, R.font.archivo_sc_bold) }.getOrNull()
        ?: Typeface.DEFAULT_BOLD
    val regular = runCatching { ResourcesCompat.getFont(context, R.font.archivo_sc_regular) }.getOrNull()
        ?: Typeface.DEFAULT
    val mono = runCatching { ResourcesCompat.getFont(context, R.font.jbmono_medium) }.getOrNull()
        ?: Typeface.MONOSPACE

    fun paint(color: Int, size: Float, typeface: Typeface, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            this.typeface = typeface
            textAlign = align
        }

    val headerPaint = paint(palette.ink, 62f, bold)
    val metaPaint = paint(palette.ink2, 29f, mono)
    val sectionPaint = paint(palette.ink3, 28f, mono)
    val namePaint = paint(palette.ink, 27f, bold, Paint.Align.CENTER)
    val lanePaint = paint(palette.ink2, 22f, mono, Paint.Align.CENTER)
    val winPaint = paint(palette.accent, 36f, mono)

    var y = pad + 52f
    canvas.drawText("draft summary", pad, y, headerPaint)
    y += 54f
    canvas.drawText(today.toString(), pad, y, metaPaint)
    win?.let {
        val ally = (it.pA * 100).toInt()
        val lo = (it.band10 * 100).toInt()
        val hi = (it.band90 * 100).toInt()
        val text = "win $ally%  ($lo-$hi%)"
        canvas.drawText(text, width - pad - winPaint.measureText(text), y, winPaint)
    }

    val gap = 18f
    val slot = (width - pad * 2 - gap * 4) / 5f
    val head = slot

    fun drawSection(title: String, ids: List<Int?>, lanes: List<Int?>? = null) {
        y += 54f
        canvas.drawLine(pad, y - 26f, width - pad, y - 26f, Paint().apply { color = palette.hair; strokeWidth = 2f })
        canvas.drawText(title, pad, y, sectionPaint)
        y += 30f
        for (i in 0 until 5) {
            val left = pad + i * (slot + gap)
            val top = y
            val id = ids.getOrNull(i)
            val card = RectF(left, top, left + head, top + head)
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(card, 24f, 24f, Path.Direction.CW) })
            canvas.drawRect(card, Paint().apply { color = palette.surface })
            if (id != null) {
                val art = decodeHead(context, bundle.byId[id]?.head, head.toInt())
                if (art != null) {
                    drawCenterCrop(canvas, art, card)
                    art.recycle()
                } else {
                    canvas.drawText(
                        heroName(bundle, id).take(1).uppercase(),
                        card.centerX(),
                        card.centerY() + 18f,
                        paint(palette.ink3, 46f, bold, Paint.Align.CENTER),
                    )
                }
            }
            canvas.restore()
            if (id == null) {
                canvas.drawRoundRect(card, 24f, 24f, Paint().apply {
                    color = palette.hair
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                })
                continue
            }
            val name = fitText(heroName(bundle, id), namePaint, slot)
            canvas.drawText(name, card.centerX(), top + head + 38f, namePaint)
            val lane = lanes?.getOrNull(i)
            if (lane != null) {
                canvas.drawText(shortLaneName(lane), card.centerX(), top + head + 72f, lanePaint)
            }
        }
        y += head + 94f
    }

    drawSection("ally", state.allies, state.allyLanes)
    drawSection("enemy", state.enemies, state.enemyLanes)

    y += 24f
    canvas.drawLine(pad, y - 26f, width - pad, y - 26f, Paint().apply { color = palette.hair; strokeWidth = 2f })
    canvas.drawText("bans", pad, y, sectionPaint)
    y += 26f
    val banGap = 16f
    val ban = ((width - pad * 2 - banGap * 9) / 10f).toInt().coerceAtMost(72)
    for (i in 0 until 10) {
        val id = state.bans.getOrNull(i)
        val left = pad + i * (ban + banGap)
        val rect = RectF(left, y, left + ban, y + ban)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(rect, 16f, 16f, Path.Direction.CW) })
        canvas.drawRect(rect, Paint().apply { color = palette.surface })
        if (id != null) {
            val art = decodeHead(context, bundle.byId[id]?.head, ban)
            if (art != null) {
                drawCenterCrop(canvas, art, rect)
                art.recycle()
            } else {
                canvas.drawText(
                    heroName(bundle, id).take(1).uppercase(),
                    rect.centerX(),
                    rect.centerY() + 12f,
                    paint(palette.ink3, 30f, bold, Paint.Align.CENTER),
                )
                val stroke = 4f
                canvas.drawLine(left + 12f, y + 12f, left + ban - 12f, y + ban - 12f, Paint().apply {
                    color = palette.ember
                    strokeWidth = stroke
                })
                canvas.drawLine(left + ban - 12f, y + 12f, left + 12f, y + ban - 12f, Paint().apply {
                    color = palette.ember
                    strokeWidth = stroke
                })
            }
        }
        canvas.restore()
        if (id == null) {
            canvas.drawRoundRect(rect, 16f, 16f, Paint().apply {
                color = palette.hair
                style = Paint.Style.STROKE
                strokeWidth = 2f
            })
        }
    }
    return bitmap
}

internal fun saveShareImage(context: Context, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, draftShareFileName())
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return file
}

private fun decodeHead(context: Context, path: String?, targetPx: Int): Bitmap? {
    if (path.isNullOrBlank()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        com.draftniga.app.data.BundleRepository.openImage(context, path)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        com.draftniga.app.data.BundleRepository.openImage(context, path)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
    }.getOrNull()
}

private fun drawCenterCrop(canvas: Canvas, bitmap: Bitmap, dst: RectF) {
    val scale = maxOf(dst.width() / bitmap.width, dst.height() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    val left = dst.left + (dst.width() - w) / 2f
    val top = dst.top + (dst.height() - h) / 2f
    canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun fitText(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.take(end) + "…") > maxWidth) end--
    return text.take(end) + "…"
}
