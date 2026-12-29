package com.itemreport.app

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.itemreport.app.export.Field
import com.itemreport.app.export.ReportPdf
import java.io.File
import java.io.FileInputStream
import java.util.Collections
import java.util.concurrent.Executors

/** Lets the user set up the report format, then builds the file. */
class ExportActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_REPORT = "report_id"
        private const val STATE_EXPORTED = "exported"
        private const val STATE_TITLE = "title"

        private val KINDS = mapOf(
            R.id.formatPdf to Exporter.PDF,
            R.id.formatXlsx to Exporter.XLSX,
            R.id.formatXlsxFloat to Exporter.XLSX_FLOAT
        )
        private val QUALITIES = mapOf(
            R.id.qualityFull to ExportOptions.QUALITY_FULL,
            R.id.qualityCompressed to ExportOptions.QUALITY_COMPRESSED,
            R.id.qualitySmallest to ExportOptions.QUALITY_SMALLEST
        )
        private val SIZES = mapOf(
            R.id.sizeSmall to ReportPdf.PHOTO_SMALL,
            R.id.sizeMedium to ReportPdf.PHOTO_MEDIUM,
            R.id.sizeLarge to ReportPdf.PHOTO_LARGE,
            R.id.sizeFull to ReportPdf.PHOTO_FULL
        )
    }

    private lateinit var report: Report
    private lateinit var items: List<Item>
    private lateinit var options: ExportOptions
    private lateinit var fieldList: LinearLayout
    private lateinit var titleEt: EditText
    private lateinit var subtitleEt: EditText
    private var loaded = false
    private val io = Executors.newSingleThreadExecutor()
    private var exportedPath: String? = null

    private val savePdf =
        registerForActivityResult(ActivityResultContracts.CreateDocument(Exporter.MIME_PDF)) { uri ->
            copyExportTo(uri)
        }
    private val saveXlsx =
        registerForActivityResult(ActivityResultContracts.CreateDocument(Exporter.MIME_XLSX)) { uri ->
            copyExportTo(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_export)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = "Export report"
        val db = Db.get(this)
        val found = db.report(intent.getLongExtra(EXTRA_REPORT, 0L))
        if (found == null) {
            finish()
            return
        }
        report = found
        items = db.items(found.id)
        options = ExportOptions.load(this)
        exportedPath = savedInstanceState?.getString(STATE_EXPORTED)

        fieldList = findViewById(R.id.fieldList)
        titleEt = findViewById(R.id.exportTitle)
        subtitleEt = findViewById(R.id.exportSubtitle)
        titleEt.setText(savedInstanceState?.getString(STATE_TITLE) ?: found.title)
        subtitleEt.setText(options.subtitle)

        val sizeSection = findViewById<View>(R.id.sizeSection)
        bind(R.id.formatGroup, KINDS, options.kind) {
            options.kind = it
            sizeSection.visibility = if (it == Exporter.PDF) View.VISIBLE else View.GONE
        }
        bind(R.id.qualityGroup, QUALITIES, options.quality) { options.quality = it }
        bind(R.id.sizeGroup, SIZES, options.photoSize) { options.photoSize = it }
        val multi = mapOf(R.id.multiRepeat to 1, R.id.multiGrouped to 0)
        bind(R.id.multiGroup, multi, if (options.repeat) 1 else 0) { options.repeat = it == 1 }
        // This choice only matters when some item has more than one photo.
        findViewById<View>(R.id.multiSection).visibility =
            if (items.any { it.photos.size > 1 }) View.VISIBLE else View.GONE

        showFields()
        findViewById<View>(R.id.btnResetFields).setOnClickListener {
            options.fields = Field.defaults()
            showFields()
        }
        findViewById<View>(R.id.btnExport).setOnClickListener { startExport() }
        loaded = true
    }

    /** Selects the radio button for [current] and reports every choice, including the first. */
    private fun bind(groupId: Int, values: Map<Int, Int>, current: Int, onPick: (Int) -> Unit) {
        val group = findViewById<RadioGroup>(groupId)
        val start = values.entries.firstOrNull { it.value == current } ?: values.entries.first()
        // The options object holds the state, so the views must not restore their own.
        for (id in values.keys) findViewById<View>(id).isSaveEnabled = false
        group.isSaveEnabled = false
        group.check(start.key)
        onPick(start.value)
        group.setOnCheckedChangeListener { _, id ->
            val value = values[id]
            if (value != null) onPick(value)
        }
    }

    override fun onPause() {
        super.onPause()
        if (loaded) {
            options.subtitle = subtitleEt.text.toString().trim()
            options.save(this)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_EXPORTED, exportedPath)
        if (loaded) outState.putString(STATE_TITLE, titleEt.text.toString())
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    // ---------- fields ----------

    private fun showFields() {
        fieldList.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for ((index, field) in options.fields.withIndex()) {
            val row = inflater.inflate(R.layout.row_field, fieldList, false)
            val box = row.findViewById<CheckBox>(R.id.fieldVisible)
            val label = row.findViewById<TextView>(R.id.fieldLabel)
            val up = row.findViewById<View>(R.id.fieldUp)
            val down = row.findViewById<View>(R.id.fieldDown)
            box.isSaveEnabled = false
            box.isChecked = field.visible
            box.contentDescription = "Include " + field.label
            box.setOnCheckedChangeListener { _, on ->
                field.visible = on
                label.alpha = if (on) 1f else 0.5f
            }
            label.text = field.label
            label.alpha = if (field.visible) 1f else 0.5f
            label.setOnClickListener { rename(field) }
            up.visibility = if (index > 0) View.VISIBLE else View.INVISIBLE
            down.visibility =
                if (index < options.fields.size - 1) View.VISIBLE else View.INVISIBLE
            up.setOnClickListener { move(index, index - 1) }
            down.setOnClickListener { move(index, index + 1) }
            fieldList.addView(row)
        }
    }

    private fun move(from: Int, to: Int) {
        Collections.swap(options.fields, from, to)
        showFields()
    }

    private fun rename(field: Field) {
        val input = EditText(this)
        input.setText(field.label)
        input.setSingleLine()
        input.setSelection(input.text.length)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(this)
        frame.setPadding(pad, pad / 3, pad, 0)
        frame.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle("Rename field")
            .setView(frame)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("OK") { _, _ ->
                val name = input.text.toString().trim()
                field.label = if (name.isEmpty()) Field.defaultLabel(field.key) else name
                showFields()
            }
            .show()
    }

    // ---------- export ----------

    private fun startExport() {
        if (options.fields.none { it.visible }) {
            Toast.makeText(this, "Tick at least one field", Toast.LENGTH_LONG).show()
            return
        }
        options.title = titleEt.text.toString().trim().ifEmpty { report.title }
        options.subtitle = subtitleEt.text.toString().trim()
        val progress: AlertDialog = MaterialAlertDialogBuilder(this)
            .setTitle("Exporting\u2026")
            .setMessage("Adding photos. This can take a moment.")
            .setCancelable(false)
            .show()
        io.execute {
            var file: File? = null
            var error: String? = null
            try {
                file = Exporter.export(applicationContext, report, items, options)
            } catch (t: Throwable) {
                error = t.message ?: t.javaClass.simpleName
            }
            val result = file
            val problem = error
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    progress.dismiss()
                    if (result != null) {
                        exportedPath = result.absolutePath
                        showExported(result)
                    } else {
                        MaterialAlertDialogBuilder(this)
                            .setTitle("Export failed")
                            .setMessage(problem ?: "Unknown error")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun showExported(file: File) {
        val mb = file.length() / (1024.0 * 1024.0)
        val size = String.format(java.util.Locale.US, "%.1f MB", mb)
        MaterialAlertDialogBuilder(this)
            .setTitle("Report ready")
            .setMessage(file.name + "\n" + size)
            .setPositiveButton("Share") { _, _ -> Exporter.share(this, file) }
            .setNegativeButton("Save to phone") { _, _ ->
                if (file.name.endsWith(".pdf")) savePdf.launch(file.name)
                else saveXlsx.launch(file.name)
            }
            .setNeutralButton("Open") { _, _ -> Exporter.open(this, file) }
            .show()
    }

    private fun copyExportTo(uri: Uri?) {
        val path = exportedPath
        if (uri == null || path == null) return
        val source = File(path)
        io.execute {
            var ok = false
            try {
                contentResolver.openOutputStream(uri)?.use { os ->
                    FileInputStream(source).use { input -> input.copyTo(os, 1 shl 16) }
                    ok = true
                }
            } catch (e: Exception) {
                ok = false
            }
            val saved = ok
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (saved) "Saved" else "Could not save the file",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
