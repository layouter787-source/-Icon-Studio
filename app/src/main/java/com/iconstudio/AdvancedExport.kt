package com.iconstudio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

enum class IconFilter { ORIGINAL, GRAYSCALE, SEPIA, INVERT }

object AdvancedExport {
    fun exportPng(context: Context, layers: List<Layer>, transparent: Boolean, filter: IconFilter = IconFilter.ORIGINAL) {
        runCatching {
            val bitmap = render(layers, transparent, filter)
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            save(context, "IconStudio-${System.currentTimeMillis()}.png", "image/png", "Pictures/IconStudio", bytes)
            bitmap.recycle()
            toast(context, "PNG exportado para Pictures/IconStudio")
        }.onFailure { toast(context, "Falha ao exportar PNG: ${it.message}") }
    }

    fun exportSvg(context: Context, layers: List<Layer>, filter: IconFilter = IconFilter.ORIGINAL) {
        runCatching {
            val svg = buildString {
                append("""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="1024" height="1024" viewBox="0 0 512 512">""")
                append("<rect width=\"512\" height=\"512\" fill=\"#ffffff\"/>")
                val filterName = when (filter) {
                    IconFilter.ORIGINAL -> ""
                    IconFilter.GRAYSCALE -> "grayscale(1)"
                    IconFilter.SEPIA -> "sepia(1)"
                    IconFilter.INVERT -> "invert(1)"
                }
                append("<g")
                if (filterName.isNotEmpty()) append(" style=\"filter:$filterName\"")
                append(">")
                var gradientCounter = 0
                layers.filter { it.visible }.forEach { layer ->
                    layer.marks.forEach markLoop@{ mark ->
                        val pts = mark.points
                        val paintColor = if (mark.endColor != null) {
                            val id = "gradient${gradientCounter++}"
                            append("<defs><linearGradient id=\"$id\"><stop offset=\"0%\" stop-color=\"${hex(mark.color)}\"/><stop offset=\"100%\" stop-color=\"${hex(mark.endColor)}\"/></linearGradient></defs>")
                            "url(#$id)"
                        } else hex(mark.color)
                        if (mark.bitmap != null && pts.isNotEmpty()) {
                            val image = ByteArrayOutputStream().use { out ->
                                mark.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                                android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
                            }
                            val a = pts[0]
                            val b = pts.getOrNull(1) ?: Offset(a.x + 128f, a.y + 128f)
                            val x = min(a.x, b.x); val y = min(a.y, b.y)
                            append("<image x=\"$x\" y=\"$y\" width=\"${abs(b.x-a.x)}\" height=\"${abs(b.y-a.y)}\" xlink:href=\"data:image/png;base64,$image\"/>")
                            return@markLoop
                        }
                        if (mark.text != null && pts.isNotEmpty()) {
                            append("<text x=\"${pts[0].x}\" y=\"${pts[0].y}\" font-size=\"${mark.width}\" fill=\"$paintColor\">${xml(mark.text)}</text>")
                            return@markLoop
                        }
                        if (pts.isEmpty()) return@markLoop
                        val strokeWidth = mark.width
                        when (mark.tool) {
                            Tool.PEN, Tool.ERASER, Tool.BEZIER -> {
                                val stroke = if (mark.tool == Tool.ERASER) "#ffffff" else paintColor
                                val d = if (mark.tool == Tool.BEZIER && pts.size > 2) {
                                    buildString {
                                        append("M ${pts.first().x} ${pts.first().y} ")
                                        for (i in 1 until pts.size) {
                                            val previous = pts[i-1]; val current = pts[i]
                                            val midX = (previous.x + current.x)/2f
                                            val midY = (previous.y + current.y)/2f
                                            append("Q ${previous.x} ${previous.y} $midX $midY ")
                                        }
                                        append("L ${pts.last().x} ${pts.last().y}")
                                    }
                                } else pts.joinToString(" ") { p -> "${if (p == pts.first()) "M" else "L"} ${p.x} ${p.y}" }
                                append("<path d=\"$d\" fill=\"none\" stroke=\"$stroke\" stroke-width=\"$strokeWidth\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>")
                            }
                            Tool.LINE -> if (pts.size > 1) append("<line x1=\"${pts.first().x}\" y1=\"${pts.first().y}\" x2=\"${pts.last().x}\" y2=\"${pts.last().y}\" stroke=\"$paintColor\" stroke-width=\"$strokeWidth\" stroke-linecap=\"round\"/>")
                            Tool.RECT -> if (pts.size > 1) {
                                val a=pts.first(); val b=pts.last()
                                append("<rect x=\"${min(a.x,b.x)}\" y=\"${min(a.y,b.y)}\" width=\"${abs(b.x-a.x)}\" height=\"${abs(b.y-a.y)}\" fill=\"${if (mark.filled) paintColor else "none"}\" stroke=\"$paintColor\" stroke-width=\"$strokeWidth\"/>")
                            }
                            Tool.CIRCLE -> if (pts.size > 1) {
                                val a=pts.first(); val b=pts.last()
                                append("<circle cx=\"${a.x}\" cy=\"${a.y}\" r=\"${hypot(a.x-b.x,a.y-b.y)}\" fill=\"${if (mark.filled) paintColor else "none"}\" stroke=\"$paintColor\" stroke-width=\"$strokeWidth\"/>")
                            }
                            Tool.TEXT, Tool.NODE, Tool.MOVE -> Unit
                        }
                    }
                }
                append("</g></svg>")
            }
            save(context, "IconStudio-${System.currentTimeMillis()}.svg", "image/svg+xml", "Documents/IconStudio", svg.toByteArray(Charsets.UTF_8))
            toast(context, "SVG exportado para Documents/IconStudio")
        }.onFailure { toast(context, "Falha ao exportar SVG: ${it.message}") }
    }

    fun exportPdf(context: Context, layers: List<Layer>, filter: IconFilter = IconFilter.ORIGINAL) {
        runCatching {
            val bitmap = render(layers, false, filter)
            val document = PdfDocument()
            val page = document.startPage(PdfDocument.PageInfo.Builder(1024, 1024, 1).create())
            page.canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
            document.finishPage(page)
            val out = ByteArrayOutputStream()
            document.writeTo(out)
            document.close()
            bitmap.recycle()
            save(context, "IconStudio-${System.currentTimeMillis()}.pdf", "application/pdf", "Documents/IconStudio", out.toByteArray())
            toast(context, "PDF exportado para Documents/IconStudio")
        }.onFailure { toast(context, "Falha ao exportar PDF: ${it.message}") }
    }

    fun exportIco(context: Context, layers: List<Layer>, transparent: Boolean, filter: IconFilter = IconFilter.ORIGINAL) {
        runCatching {
            val source = render(layers, transparent, filter)
            val icon = Bitmap.createScaledBitmap(source, 256, 256, true)
            source.recycle()
            val png = ByteArrayOutputStream().use { out ->
                icon.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            icon.recycle()
            val bytes = ByteArrayOutputStream()
            write16(bytes, 0)
            write16(bytes, 1)
            write16(bytes, 1)
            bytes.write(0) // width 256
            bytes.write(0) // height 256
            bytes.write(0) // palette
            bytes.write(0) // reserved
            write16(bytes, 1)
            write16(bytes, 32)
            write32(bytes, png.size)
            write32(bytes, 22)
            bytes.write(png)
            save(context, "IconStudio-${System.currentTimeMillis()}.ico", "image/x-icon", "Documents/IconStudio", bytes.toByteArray())
            toast(context, "ICO exportado para Documents/IconStudio")
        }.onFailure { toast(context, "Falha ao exportar ICO: ${it.message}") }
    }

    fun exportAndroidPack(context: Context, layers: List<Layer>, filter: IconFilter = IconFilter.ORIGINAL) {
        runCatching {
            val artwork = render(layers, true, filter)
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                val densities = listOf(
                    Triple("mdpi", 48, 108),
                    Triple("hdpi", 72, 162),
                    Triple("xhdpi", 96, 216),
                    Triple("xxhdpi", 144, 324),
                    Triple("xxxhdpi", 192, 432)
                )
                densities.forEach { (density, legacySize, foregroundSize) ->
                    val legacy = Bitmap.createScaledBitmap(artwork, legacySize, legacySize, true)
                    putZip(zip, "res/mipmap-$density/ic_launcher.png", png(legacy))
                    putZip(zip, "res/mipmap-$density/ic_launcher_round.png", png(legacy))
                    legacy.recycle()

                    val inset = Bitmap.createBitmap(foregroundSize, foregroundSize, Bitmap.Config.ARGB_8888)
                    val insetCanvas = android.graphics.Canvas(inset)
                    val safeSize = (foregroundSize * 2f / 3f).toInt()
                    val margin = (foregroundSize - safeSize) / 2
                    insetCanvas.drawBitmap(artwork, null,
                        RectF(margin.toFloat(), margin.toFloat(), (margin+safeSize).toFloat(), (margin+safeSize).toFloat()),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    putZip(zip, "res/mipmap-$density/ic_launcher_foreground.png", png(inset))
                    inset.recycle()
                }
                putZip(zip, "res/mipmap-anydpi-v26/ic_launcher.xml", """<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@color/ic_launcher_background"/><foreground android:drawable="@mipmap/ic_launcher_foreground"/></adaptive-icon>""".toByteArray())
                putZip(zip, "res/mipmap-anydpi-v26/ic_launcher_round.xml", """<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@color/ic_launcher_background"/><foreground android:drawable="@mipmap/ic_launcher_foreground"/></adaptive-icon>""".toByteArray())
                putZip(zip, "res/values/ic_launcher_background.xml", """<resources><color name="ic_launcher_background">#FFFFFFFF</color></resources>""".toByteArray())
                val store = Bitmap.createScaledBitmap(artwork, 512, 512, true)
                val storeOpaque = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                val storeCanvas = android.graphics.Canvas(storeOpaque)
                storeCanvas.drawColor(Color.WHITE)
                storeCanvas.drawBitmap(store, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                putZip(zip, "play-store/icon-512.png", png(storeOpaque))
                store.recycle()
                storeOpaque.recycle()
                putZip(zip, "README.txt", """Icon Studio - Android icon pack
Copy the res/ folders into your Android app's app/src/main/res/.
The mipmap folders contain legacy launcher icons and adaptive foreground images.
The adaptive icon XML uses a white background. Replace ic_launcher_background if your design needs a different solid background.
play-store/icon-512.png is the 512 x 512 store artwork.
""".toByteArray())
            }
            artwork.recycle()
            save(context, "IconStudio-Android-Icon-Pack.zip", "application/zip", "Documents/IconStudio", output.toByteArray())
            toast(context, "Pacote de ícones Android exportado (ZIP)")
        }.onFailure { toast(context, "Falha ao exportar pacote: ${it.message}") }
    }

    private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }

    private fun putZip(zip: ZipOutputStream, path: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun render(layers: List<Layer>, transparent: Boolean, filter: IconFilter): Bitmap {
        val bitmap = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val scale = 2f
        layers.filter { it.visible }.forEach { layer ->
            val layerSave = canvas.saveLayer(0f, 0f, 1024f, 1024f, null)
            layer.marks.forEach markLoop@{ mark ->
                val pts = mark.points
                if (mark.bitmap != null && pts.isNotEmpty()) {
                    val a = pts[0]
                    val b = pts.getOrNull(1) ?: Offset(a.x + 128f, a.y + 128f)
                    val rect = RectF(min(a.x,b.x)*scale, min(a.y,b.y)*scale, maxOf(a.x,b.x)*scale, maxOf(a.y,b.y)*scale)
                    canvas.drawBitmap(mark.bitmap, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    return@markLoop
                }
                if (mark.text != null && pts.isNotEmpty()) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mark.color.toArgb()
                        textSize = mark.width * scale
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        style = Paint.Style.FILL
                        if (mark.endColor != null) shader = LinearGradient(
                            pts[0].x*scale, pts[0].y*scale, (pts[0].x+80f)*scale, pts[0].y*scale,
                            mark.color.toArgb(), mark.endColor.toArgb(), Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawText(mark.text, pts[0].x*scale, pts[0].y*scale, paint)
                    return@markLoop
                }
                if (pts.isEmpty()) return@markLoop
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mark.color.toArgb()
                    strokeWidth = mark.width * scale
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    if (mark.endColor != null && mark.tool != Tool.ERASER) {
                        shader = LinearGradient(pts.first().x*scale, pts.first().y*scale,
                            pts.last().x*scale, pts.last().y*scale,
                            mark.color.toArgb(), mark.endColor.toArgb(), Shader.TileMode.CLAMP)
                    }
                    if (mark.tool == Tool.ERASER) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                }
                val path = android.graphics.Path()
                val first = pts.first()
                path.moveTo(first.x*scale, first.y*scale)
                if (mark.tool == Tool.BEZIER && pts.size > 2) {
                    for (i in 1 until pts.size) {
                        val previous = pts[i-1]; val current = pts[i]
                        path.quadTo(previous.x*scale, previous.y*scale,
                            (previous.x+current.x)*scale/2f, (previous.y+current.y)*scale/2f)
                    }
                    path.lineTo(pts.last().x*scale, pts.last().y*scale)
                } else {
                    pts.drop(1).forEach { path.lineTo(it.x*scale, it.y*scale) }
                }
                when (mark.tool) {
                    Tool.RECT -> if (pts.size > 1) {
                        val a=pts.first(); val b=pts.last()
                        path.reset()
                        path.addRect(min(a.x,b.x)*scale, min(a.y,b.y)*scale, maxOf(a.x,b.x)*scale, maxOf(a.y,b.y)*scale, android.graphics.Path.Direction.CW)
                    }
                    Tool.CIRCLE -> if (pts.size > 1) {
                        val a=pts.first(); val b=pts.last()
                        path.reset()
                        path.addCircle(a.x*scale, a.y*scale, hypot(a.x-b.x,a.y-b.y)*scale, android.graphics.Path.Direction.CW)
                    }
                    Tool.TEXT, Tool.NODE, Tool.MOVE -> Unit
                    else -> Unit
                }
                if (mark.filled && (mark.tool == Tool.RECT || mark.tool == Tool.CIRCLE)) {
                    val fillPaint = Paint(paint).apply { style = Paint.Style.FILL; strokeWidth = 0f; xfermode = null }
                    canvas.drawPath(path, fillPaint)
                }
                canvas.drawPath(path, paint)
                if (pts.size == 1 && (mark.tool == Tool.PEN || mark.tool == Tool.ERASER)) {
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mark.color.toArgb()
                        if (mark.tool == Tool.ERASER) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    }
                    canvas.drawCircle(first.x*scale, first.y*scale, paint.strokeWidth/2f, dotPaint)
                }
            }
            canvas.restoreToCount(layerSave)
        }
        if (!transparent) {
            val flattened = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val backgroundCanvas = android.graphics.Canvas(flattened)
            backgroundCanvas.drawColor(Color.WHITE)
            backgroundCanvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
            bitmap.recycle()
            return applyFilter(flattened, filter)
        }
        if (filter != IconFilter.ORIGINAL) {
            return applyFilter(bitmap, filter)
        }
        return bitmap
    }

    private fun applyFilter(bitmap: Bitmap, filter: IconFilter): Bitmap {
            val matrix = ColorMatrix()
            when (filter) {
                IconFilter.GRAYSCALE -> matrix.setSaturation(0f)
                IconFilter.SEPIA -> matrix.set(floatArrayOf(
                    .393f,.769f,.189f,0f,0f,
                    .349f,.686f,.168f,0f,0f,
                    .272f,.534f,.131f,0f,0f,
                    0f,0f,0f,1f,0f
                ))
                IconFilter.INVERT -> matrix.set(floatArrayOf(
                    -1f,0f,0f,0f,255f,
                    0f,-1f,0f,0f,255f,
                    0f,0f,-1f,0f,255f,
                    0f,0f,0f,1f,0f
                ))
                IconFilter.ORIGINAL -> Unit
            }
            val filtered = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(filtered).drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            })
            bitmap.recycle()
            return filtered
    }

    private fun save(context: Context, name: String, mime: String, folder: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (folder.startsWith("Pictures/")) {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val uri = context.contentResolver.insert(collection, values)
                ?: error("Não foi possível criar o ficheiro")
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Não foi possível escrever o ficheiro")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (error: Throwable) {
                context.contentResolver.delete(uri, null, null)
                throw error
            }
        } else {
            val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folder.substringAfter('/'))
            if (!directory.exists() && !directory.mkdirs()) error("Não foi possível criar a pasta")
            FileOutputStream(File(directory, name)).use { it.write(bytes) }
        }
    }

    private fun hex(color: androidx.compose.ui.graphics.Color): String =
        String.format("#%06X", 0xFFFFFF and color.toArgb())

    private fun xml(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    private fun write16(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF); out.write((value shr 8) and 0xFF)
    }

    private fun write32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF); out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF); out.write((value shr 24) and 0xFF)
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
