package com.itemreport.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import com.itemreport.app.export.ExportItem
import com.itemreport.app.export.ReportData
import com.itemreport.app.export.ReportPdf
import com.itemreport.app.export.XlsxWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Exporter {

    const val PDF_COMPACT = 0
    const val PDF_LARGE = 1
    /** Excel with pictures placed inside the cells. */
    const val XLSX = 2
    /** Excel with pictures floating over the cells. */
    const val XLSX_FLOAT = 3

    const val MIME_PDF = "application/pdf"
    const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun formatTime(millis: Long): String =
        SimpleDateFormat("dd MMM yyyy HH:mm", Locale.ENGLISH).format(Date(millis))

    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(millis))

    fun formatClock(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date(millis))

    fun mimeFor(file: File): String = if (file.name.endsWith(".pdf")) MIME_PDF else MIME_XLSX

    fun dimensionsText(item: Item): String {
        if (item.length.isBlank() && item.width.isBlank() && item.height.isBlank()) return ""
        val l = item.length.ifBlank { "-" }
        val w = item.width.ifBlank { "-" }
        val h = item.height.ifBlank { "-" }
        return ("$l × $w × $h " + item.dimUnit).trim()
    }

    fun weightText(item: Item): String =
        if (item.weight.isBlank()) "" else (item.weight + " " + item.weightUnit).trim()

    fun locationText(item: Item): String {
        val parts = ArrayList<String>()
        if (item.aisle.isNotBlank()) parts.add("Aisle " + item.aisle)
        if (item.rack.isNotBlank()) parts.add("Rack " + item.rack)
        if (item.shelf.isNotBlank()) parts.add("Shelf " + item.shelf)
        return parts.joinToString(", ")
    }

    /**
     * Fills in one report entry showing [photos].
     * [index] is the position of the photo when the item is repeated once per photo, else -1.
     */
    private fun entry(item: Item, photos: List<Photo>, index: Int, total: Int): ExportItem {
        val e = ExportItem()
        e.uid = item.uid
        e.name = item.name
        e.description = item.description
        e.area = item.area
        e.quantity = item.quantity
        e.quantityText = item.quantity
        e.length = item.length
        e.width = item.width
        e.height = item.height
        e.dimUnit = if (dimensionsText(item).isEmpty()) "" else item.dimUnit
        e.weight = item.weight
        e.weightUnit = if (item.weight.isBlank()) "" else item.weightUnit
        e.aisle = item.aisle
        e.rack = item.rack
        e.shelf = item.shelf
        e.condition = item.condition
        e.conditionAt = formatTime(item.conditionAt)
        e.dimensionsText = dimensionsText(item)
        e.weightText = weightText(item)
        e.locationText = locationText(item)
        val first = photos.firstOrNull()
        if (first != null) {
            e.photoPath = first.shown
            for (p in photos.drop(1)) e.morePhotos.add(p.shown)
            val from = formatTime(photos.minOf { it.takenAt })
            val to = formatTime(photos.maxOf { it.takenAt })
            e.photoTaken = if (from == to) from else "$from to $to"
        }
        if (index >= 0 && total > 1) {
            e.photoLabel = (index + 1).toString() + " of " + total
            // One photo per piece: each entry stands for a single piece, so that
            // adding up the quantity column still gives the real total.
            if (item.quantity.trim().toDoubleOrNull() == total.toDouble()) {
                e.quantity = "1"
                e.quantityText = "1 (item total $total)"
            }
        } else if (photos.size > 1) {
            e.photoLabel = photos.size.toString() + " photos"
        }
        val captured = Qr.captureTime(first != null, first?.takenAt ?: 0L, item.conditionAt)
        e.qr = Qr.matrix(Qr.text(item.uid, item.name, captured))
        return e
    }

    /**
     * Builds the file in the cache folder and returns it. Call off the main thread.
     * [repeat] true: an item appears once for every photo it has;
     * false: an item appears once, with all of its photos together.
     */
    fun export(
        context: Context,
        report: Report,
        items: List<Item>,
        kind: Int,
        repeat: Boolean
    ): File {
        val data = ReportData()
        data.title = report.title
        data.prefix = report.prefix
        data.created = formatTime(report.createdAt)
        data.generated = formatTime(System.currentTimeMillis())
        data.itemCount = items.size
        for (item in items) {
            val photos = item.photos.filter { File(it.shown).isFile }
            if (repeat && photos.size > 1) {
                for ((index, p) in photos.withIndex()) {
                    data.items.add(entry(item, listOf(p), index, photos.size))
                }
            } else {
                data.items.add(entry(item, photos, -1, photos.size))
            }
        }

        val dir = File(context.cacheDir, "exports")
        dir.mkdirs()
        val old = dir.listFiles()
        if (old != null) {
            for (f in old) f.delete()
        }

        var base = report.title.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_')
        if (base.length > 40) base = base.substring(0, 40)
        if (base.isEmpty()) base = "report"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val excel = kind == XLSX || kind == XLSX_FLOAT
        val ext = if (excel) ".xlsx" else ".pdf"
        val file = File(dir, base + "_" + stamp + ext)

        try {
            FileOutputStream(file).use { os ->
                if (excel) {
                    XlsxWriter.write(os, data, kind == XLSX)
                } else {
                    ReportPdf.write(os, data, kind == PDF_LARGE, AndroidRasterizer())
                }
            }
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
        return file
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    fun share(context: Context, file: File) {
        val uri = uriFor(context, file)
        val send = Intent(Intent.ACTION_SEND)
        send.type = mimeFor(file)
        send.putExtra(Intent.EXTRA_STREAM, uri)
        send.clipData = ClipData.newRawUri(file.name, uri)
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share report"))
    }

    fun open(context: Context, file: File) {
        val uri = uriFor(context, file)
        val view = Intent(Intent.ACTION_VIEW)
        view.setDataAndType(uri, mimeFor(file))
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(view)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No app installed that can open this file", Toast.LENGTH_LONG)
                .show()
        }
    }

    /** Draws text in scripts the PDF's built-in fonts do not cover. */
    private class AndroidRasterizer : ReportPdf.TextRasterizer {
        override fun render(
            text: String,
            sizePt: Float,
            bold: Boolean,
            maxWidthPt: Float
        ): ReportPdf.Raster {
            val scale = 3f
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            paint.textSize = sizePt * scale
            paint.color = Color.BLACK
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val widthPx = (maxWidthPt * scale).toInt().coerceAtLeast(16)
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
                .setMaxLines(12)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            val heightPx = layout.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            layout.draw(canvas)
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, bos)
            bmp.recycle()
            return ReportPdf.Raster(bos.toByteArray(), widthPx / scale, heightPx / scale)
        }
    }
}
