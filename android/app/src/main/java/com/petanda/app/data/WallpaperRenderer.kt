package com.petanda.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

data class WallpaperPalette(
    val id: String,
    val name: String,
    val bgTop: Int,
    val bgBottom: Int,
    val cardBg: Int,
    val gridLine: Int,
    val titleColor: Int,
    val mutedColor: Int,
    val accent: Int,
    val pillBg: Int,
)

val WALLPAPER_PALETTES = listOf(
    WallpaperPalette(
        id = "oled",
        name = "Pure OLED Black",
        bgTop = Color.parseColor("#000000"),
        bgBottom = Color.parseColor("#070912"),
        cardBg = Color.parseColor("#0C0E16"),
        gridLine = Color.parseColor("#1C2030"),
        titleColor = Color.parseColor("#F4F6FA"),
        mutedColor = Color.parseColor("#94A3B8"),
        accent = Color.parseColor("#6E8BFF"),
        pillBg = Color.parseColor("#151926"),
    ),
    WallpaperPalette(
        id = "midnight",
        name = "Midnight Ink",
        bgTop = Color.parseColor("#0B0F1A"),
        bgBottom = Color.parseColor("#182038"),
        cardBg = Color.parseColor("#1A2338"),
        gridLine = Color.parseColor("#24304A"),
        titleColor = Color.parseColor("#F8FAFC"),
        mutedColor = Color.parseColor("#94A3B8"),
        accent = Color.parseColor("#6B84FF"),
        pillBg = Color.parseColor("#232F4A"),
    ),
    WallpaperPalette(
        id = "matcha",
        name = "Matcha Studio",
        bgTop = Color.parseColor("#F2F5EE"),
        bgBottom = Color.parseColor("#E3EAD9"),
        cardBg = Color.parseColor("#FFFFFF"),
        gridLine = Color.parseColor("#CFD9C4"),
        titleColor = Color.parseColor("#22301E"),
        mutedColor = Color.parseColor("#5C6F55"),
        accent = Color.parseColor("#4A7C59"),
        pillBg = Color.parseColor("#E5EDDC"),
    ),
    WallpaperPalette(
        id = "sunset",
        name = "Sunset Shah Alam",
        bgTop = Color.parseColor("#2E1A36"),
        bgBottom = Color.parseColor("#6E2F3B"),
        cardBg = Color.parseColor("#3D2342"),
        gridLine = Color.parseColor("#573452"),
        titleColor = Color.parseColor("#FFF5EB"),
        mutedColor = Color.parseColor("#E7BEB0"),
        accent = Color.parseColor("#FF926B"),
        pillBg = Color.parseColor("#4F2C4C"),
    ),
    WallpaperPalette(
        id = "nordic",
        name = "Nordic Minimal",
        bgTop = Color.parseColor("#F8F7F4"),
        bgBottom = Color.parseColor("#ECEAE4"),
        cardBg = Color.parseColor("#FFFFFF"),
        gridLine = Color.parseColor("#DFDDD6"),
        titleColor = Color.parseColor("#0F172A"),
        mutedColor = Color.parseColor("#64748B"),
        accent = Color.parseColor("#3B5BFF"),
        pillBg = Color.parseColor("#E9EBF5"),
    ),
    WallpaperPalette(
        id = "cyber",
        name = "Cyber Neon",
        bgTop = Color.parseColor("#07080F"),
        bgBottom = Color.parseColor("#111329"),
        cardBg = Color.parseColor("#161A36"),
        gridLine = Color.parseColor("#262D59"),
        titleColor = Color.parseColor("#E0F2FE"),
        mutedColor = Color.parseColor("#7DD3FC"),
        accent = Color.parseColor("#22D3EE"),
        pillBg = Color.parseColor("#1D2347"),
    ),
    WallpaperPalette(
        id = "kopi",
        name = "Kopi Susu",
        bgTop = Color.parseColor("#EFE5D8"),
        bgBottom = Color.parseColor("#DFCEB9"),
        cardBg = Color.parseColor("#FBF7F2"),
        gridLine = Color.parseColor("#D5C3AE"),
        titleColor = Color.parseColor("#3B281B"),
        mutedColor = Color.parseColor("#7D634F"),
        accent = Color.parseColor("#A46233"),
        pillBg = Color.parseColor("#E8DAC8"),
    ),
    WallpaperPalette(
        id = "sakura",
        name = "Sakura Blush",
        bgTop = Color.parseColor("#FDF4F7"),
        bgBottom = Color.parseColor("#F5E2EA"),
        cardBg = Color.parseColor("#FFFFFF"),
        gridLine = Color.parseColor("#EBD0DC"),
        titleColor = Color.parseColor("#321622"),
        mutedColor = Color.parseColor("#7D5364"),
        accent = Color.parseColor("#D9467A"),
        pillBg = Color.parseColor("#FCE2EB"),
    ),
)

data class WallpaperOptions(
    val title: String = "My Timetable",
    val subtitle: String = "UiTM Semester Schedule",
    val paletteId: String = "oled",
    val weekPreset: String = "mon_fri",
    val showVenue: Boolean = true,
    val showLecturer: Boolean = false,
    val showTimeLabels: Boolean = true,
    val lockScreenSafeTop: Boolean = true,
)

object WallpaperRenderer {
    fun render(
        slots: List<ScheduleSlot>,
        opts: WallpaperOptions,
        width: Int = 1080,
        height: Int = 2400,
    ): Bitmap {
        val palette = WALLPAPER_PALETTES.find { it.id == opts.paletteId } ?: WALLPAPER_PALETTES.first()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = 1080f
        val h = 2400f
        canvas.scale(width / w, height / h)

        // Gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.4f, h,
                palette.bgTop, palette.bgBottom, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Subtle decorative glow orb
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accent
            alpha = 32
        }
        canvas.drawCircle(w * 0.88f, h * 0.14f, w * 0.46f, orbPaint)
        canvas.drawCircle(w * 0.12f, h * 0.90f, w * 0.34f, orbPaint)

        val padX = w * 0.05f
        val topHeaderY = if (opts.lockScreenSafeTop) h * 0.25f else h * 0.09f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.titleColor
            textSize = 58f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedColor
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        canvas.drawText(opts.title.ifBlank { "Petanda Schedule" }.take(28), padX, topHeaderY, titlePaint)
        if (opts.subtitle.isNotBlank()) {
            canvas.drawText(opts.subtitle.take(44), padX, topHeaderY + 46f, subPaint)
        }

        // Accent bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
        canvas.drawRoundRect(
            RectF(padX, topHeaderY + 66f, padX + 96f, topHeaderY + 76f),
            5f, 5f, barPaint,
        )

        val gridTop = topHeaderY + 116f
        val gridBottom = h * 0.90f
        val cardRect = RectF(padX, gridTop, w - padX, gridBottom)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardBg
            alpha = 235
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gridLine
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        val days = getActiveDays(opts.weekPreset, slots)
        val minH = (slots.minOfOrNull { it.startMin / 60 } ?: 8).coerceAtMost(8)
        val maxH = (slots.maxOfOrNull { (it.endMin + 59) / 60 } ?: 18)
            .coerceAtLeast(minH + 8)
            .coerceAtMost(23)
        val totalMins = ((maxH - minH) * 60).toFloat().coerceAtLeast(60f)

        val innerPad = 24f
        val timeAxisW = if (opts.showTimeLabels) 88f else 14f
        val dayHeaderH = 64f
        val contentLeft = cardRect.left + innerPad + timeAxisW
        val contentRight = cardRect.right - innerPad
        val contentTop = cardRect.top + innerPad + dayHeaderH
        val contentBottom = cardRect.bottom - innerPad
        val colW = (contentRight - contentLeft) / days.size.coerceAtLeast(1)
        val gridH = contentBottom - contentTop

        val dayLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.titleColor
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedColor
            textSize = 22f
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gridLine
            strokeWidth = 1.5f
        }

        // Day headers
        days.forEachIndexed { idx, d ->
            val cx = contentLeft + colW * idx + colW / 2f
            canvas.drawText(DAY_SHORT[d].uppercase(), cx, cardRect.top + innerPad + 38f, dayLabelPaint)
            if (idx > 0) {
                val lx = contentLeft + colW * idx
                canvas.drawLine(lx, contentTop, lx, contentBottom, linePaint)
            }
        }

        // Hour lines
        for (h in minH..maxH) {
            val y = contentTop + ((h - minH) * 60f / totalMins) * gridH
            canvas.drawLine(contentLeft, y, contentRight, y, linePaint)
            if (opts.showTimeLabels && h < maxH) {
                canvas.drawText(
                    String.format("%02d:00", h),
                    contentLeft - 14f,
                    y + 24f,
                    hourPaint,
                )
            }
        }

        // Class blocks
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.titleColor
            textSize = if (days.size <= 5) 24f else 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedColor
            textSize = if (days.size <= 5) 19f else 16f
        }

        days.forEachIndexed { idx, d ->
            val colLeft = contentLeft + colW * idx + 5f
            val colRight = contentLeft + colW * (idx + 1) - 5f
            val daySlots = slots.filter { it.day == d && it.startMin < it.endMin }
            for (s in daySlots) {
                val yTop = contentTop + ((s.startMin - minH * 60) / totalMins) * gridH + 3f
                val yBot = contentTop + ((s.endMin - minH * 60) / totalMins) * gridH - 3f
                val blockRect = RectF(colLeft, yTop, colRight, maxOf(yTop + 44f, yBot))

                val c = runCatching { Color.parseColor(sanitizeHex(s.color)) }.getOrDefault(palette.accent)
                val fill = Color.argb(56, Color.red(c), Color.green(c), Color.blue(c))
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
                canvas.drawRoundRect(blockRect, 14f, 14f, fillPaint)

                val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
                canvas.drawRoundRect(
                    RectF(blockRect.left, blockRect.top, blockRect.left + 8f, blockRect.bottom),
                    4f, 4f, stripePaint,
                )

                val tx = blockRect.left + 16f
                val maxChars = if (days.size <= 5) 11 else 8
                canvas.save()
                canvas.clipRect(blockRect)
                canvas.drawText(s.courseCode.ifEmpty { s.title }.take(maxChars), tx, blockRect.top + 30f, codePaint)

                val bh = blockRect.height()
                if (opts.showVenue && s.venue.isNotBlank() && bh >= 66f) {
                    canvas.drawText(s.venue.take(maxChars + 2), tx, blockRect.top + 56f, metaPaint)
                }
                if (opts.showLecturer && s.lecturer.isNotBlank() && bh >= 94f) {
                    canvas.drawText(s.lecturer.take(maxChars + 2), tx, blockRect.top + 82f, metaPaint)
                }
                canvas.restore()
            }
        }

        // Minimal Petanda signature footer
        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedColor
            textSize = 22f
            textAlign = Paint.Align.CENTER
            alpha = 180
        }
        canvas.drawText("PETANDA", w / 2f, h * 0.945f, footPaint)
        return bmp
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Result<String> = runCatching {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Petanda")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create gallery entry")
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: error("Could not write PNG")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri.toString()
    }

    fun writeCachePng(context: Context, bitmap: Bitmap, fileName: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }
}
