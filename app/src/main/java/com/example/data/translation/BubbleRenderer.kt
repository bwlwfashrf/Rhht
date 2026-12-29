package com.example.data.translation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.PageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BubbleRenderer {

    fun loadScaledBitmap(path: String, maxDimension: Int): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sample = 1
        val maxSide = maxOf(rawW, rawH)
        while ((maxSide / sample) > maxDimension * 1.4f) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        val curMax = maxOf(decoded.width, decoded.height)
        return if (curMax > maxDimension) {
            val scale = maxDimension.toFloat() / curMax.toFloat()
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
    }

    /**
     * Renders translated Arabic text cleanly inside detected speech bubbles onto a copy of the page bitmap.
     */
    fun renderTranslatedPage(
        context: Context,
        source: Bitmap,
        bubbles: List<SpeechBubble>,
        fontScale: Float = 1.0f
    ): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val imgW = output.width.toFloat()
        val imgH = output.height.toFloat()
        val typeface = runCatching { ResourcesCompat.getFont(context, R.font.tajawal) }.getOrNull()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (imgW * 0.002f).coerceIn(1f, 3f)
        }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            if (typeface != null) this.typeface = typeface
            isFakeBoldText = true
        }

        bubbles.forEach { rawBubble ->
            val bubble = rawBubble.clamped()
            val left = (bubble.xMin / 1000f) * imgW
            val top = (bubble.yMin / 1000f) * imgH
            val right = (bubble.xMax / 1000f) * imgW
            val bottom = (bubble.yMax / 1000f) * imgH

            val boxW = (right - left).coerceAtLeast(16f)
            val boxH = (bottom - top).coerceAtLeast(16f)
            val padX = boxW * 0.06f
            val padY = boxH * 0.06f
            val rect = RectF(left, top, right, bottom)

            val parsedBg = runCatching { Color.parseColor(bubble.backgroundHex) }
                .getOrDefault(Color.WHITE)
            val parsedFg = runCatching { Color.parseColor(bubble.textHex) }
                .getOrDefault(Color.BLACK)

            fillPaint.color = if (bubble.isSfx) {
                Color.argb(215, Color.red(parsedBg), Color.green(parsedBg), Color.blue(parsedBg))
            } else {
                parsedBg
            }

            val cornerRadius = minOf(boxW, boxH) * if (bubble.isSfx) 0.18f else 0.42f
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

            if (bubble.isSfx) {
                strokePaint.color = Color.argb(140, Color.red(parsedFg), Color.green(parsedFg), Color.blue(parsedFg))
                canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
            }

            val availW = (boxW - padX * 2f).toInt().coerceAtLeast(10)
            val availH = (boxH - padY * 2f).toInt().coerceAtLeast(10)

            var fontSize = (minOf(boxW, boxH) * 0.34f * fontScale).coerceIn(10f, imgW * 0.06f)
            textPaint.color = parsedFg
            var layout: StaticLayout
            while (true) {
                textPaint.textSize = fontSize
                layout = StaticLayout.Builder
                    .obtain(bubble.arabicText, 0, bubble.arabicText.length, textPaint, availW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setLineSpacing(0f, 1.05f)
                    .setIncludePad(false)
                    .build()
                if (layout.height <= availH || fontSize <= 9f) break
                fontSize *= 0.88f
            }

            canvas.save()
            val textTop = top + (boxH - layout.height) / 2f
            canvas.translate(left + padX, textTop.coerceAtLeast(top))
            layout.draw(canvas)
            canvas.restore()
        }

        return output
    }

    suspend fun exportChapterToCbz(
        context: Context,
        destUri: Uri,
        pages: List<PageEntity>,
        fontScale: Float,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destUri)?.use { os ->
            ZipOutputStream(BufferedOutputStream(os)).use { zos ->
                pages.forEachIndexed { index, page ->
                    onProgress(index + 1, pages.size)
                    val entryName = String.format(Locale.ROOT, "page_%04d.jpg", index + 1)
                    val bubbles = SpeechBubbleCodec.decode(page.bubblesJson)
                    zos.putNextEntry(ZipEntry(entryName))
                    if (bubbles.isNotEmpty() && page.imagePath.isNotBlank()) {
                        val base = loadScaledBitmap(page.imagePath, 1600)
                        if (base != null) {
                            val rendered = renderTranslatedPage(context, base, bubbles, fontScale)
                            rendered.compress(Bitmap.CompressFormat.JPEG, 90, zos)
                            if (rendered !== base) rendered.recycle()
                            base.recycle()
                        }
                    } else if (page.imagePath.isNotBlank()) {
                        val file = File(page.imagePath)
                        if (file.exists()) file.inputStream().use { it.copyTo(zos) }
                    }
                    zos.closeEntry()
                }
            }
        } ?: throw IllegalStateException("تعذر الكتابة إلى ملف الوجهة المختار.")
    }

    suspend fun saveBitmapToTempFile(context: Context, bitmap: Bitmap, prefix: String): File =
        withContext(Dispatchers.IO) {
            val outDir = File(context.filesDir, "captured_pages").apply { mkdirs() }
            val file = File(outDir, "${prefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            file
        }
}
