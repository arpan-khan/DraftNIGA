package com.draftniga.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.Prefs
import com.draftniga.app.data.StatsData
import com.draftniga.app.data.TierListMeta
import com.draftniga.app.scoring.ScoringEngine
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.T
import java.util.Locale

val LocalBundle = staticCompositionLocalOf<BundleData?> { null }
val LocalEngine = staticCompositionLocalOf<ScoringEngine?> { null }
val LocalPrefs = staticCompositionLocalOf<Prefs?> { null }

object HeroImages {
    
    private const val MAX_DIMENSION = 256

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8L).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    
    fun peek(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        return cache.get(path)?.asImageBitmap()
    }

    fun load(context: Context, path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        cache.get(path)?.let { return it.asImageBitmap() }
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            com.draftniga.app.data.BundleRepository.openImage(context, path)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_DIMENSION &&
                bounds.outHeight / (sample * 2) >= MAX_DIMENSION
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            com.draftniga.app.data.BundleRepository.openImage(context, path)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }
        }.getOrNull() ?: return null
        cache.put(path, bitmap)
        return bitmap.asImageBitmap()
    }

    fun clear() {
        cache.evictAll()
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = T.small,
            color = Ink.c.ink3,
            textAlign = TextAlign.Center,
        )
    }
}

fun formatPct(fraction: Double, digits: Int = 1): String =
    String.format(Locale.US, "%.${digits}f%%", fraction * 100.0)

fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)

fun formatSigned(value: Double, digits: Int = 1): String {
    val fmt = String.format(Locale.US, "%.${digits}f", value)
    return if (value > 0) "+$fmt" else fmt
}

fun parseInstant(iso: String?): java.time.Instant? {
    val text = iso?.trim()
    if (text.isNullOrBlank() || text.equals("null", ignoreCase = true)) return null
    return runCatching { java.time.Instant.parse(text) }.getOrElse {
        runCatching {
            java.time.OffsetDateTime.parse(text).toInstant()
        }.getOrElse {
            runCatching {
                java.time.LocalDateTime.parse(text.take(19))
                    .toInstant(java.time.ZoneOffset.UTC)
            }.getOrElse {
                runCatching {
                    java.time.LocalDate.parse(text.take(10))
                        .atStartOfDay(java.time.ZoneOffset.UTC)
                        .toInstant()
                }.getOrNull()
            }
        }
    }
}

fun ageDays(iso: String?): Int? {
    val instant = parseInstant(iso) ?: return null
    val days = java.time.Duration.between(instant, java.time.Instant.now()).toDays()
    return days.coerceAtLeast(0).toInt()
}


fun tierListAgeDays(meta: TierListMeta): Int? {
    val iso = listOf(meta.reviewedAt, meta.date, meta.scannedAt, meta.generatedAt)
        .firstOrNull { parseInstant(it) != null }
    return ageDays(iso)
}


fun statsAgeDays(stats: StatsData): Int? {
    if (parseInstant(stats.generatedAt) != null) return ageDays(stats.generatedAt)
    val latest = stats.data.values
        .filter { parseInstant(it.updatedAt) != null }
        .maxByOrNull { parseInstant(it.updatedAt)!! }
    return latest?.let { ageDays(it.updatedAt) }
}

fun dateLabel(iso: String?): String {
    val instant = parseInstant(iso) ?: return "—"
    return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
        .withZone(java.time.ZoneId.systemDefault())
        .format(instant)
}

fun ageLabel(days: Int?): String = when {
    days == null -> "—"
    days <= 0 -> "today"
    else -> "${days}d"
}
