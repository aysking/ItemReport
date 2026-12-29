package com.itemreport.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.concurrent.Executors

class ItemActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_REPORT = "report_id"
        const val EXTRA_ITEM = "item_id"
        private const val PREFS = "prefs"
        private const val STATE_PHOTOS = "photo_paths"
        private const val STATE_TIMES = "photo_times"
        private const val STATE_SELECTED = "photo_selected"
        private const val STATE_PENDING = "pending_captures"
        private const val STATE_CONDITION_AT = "condition_at"
        private const val STATE_CAPTURE = "capture_path"
        private const val STATE_CREATED = "created_files"
    }

    private lateinit var db: Db
    private var reportId = 0L
    private var editing: Item? = null

    /** Pictures of this item, in order. The first one is the main photo. */
    private val photos = ArrayList<Photo>()
    private var selected = 0

    /** Camera files that are still being processed. */
    private val pendingCaptures = ArrayList<String>()
    private var importsRunning = 0
    private val stripAdapter = StripAdapter()
    private var conditionAt = 0L
    private var capturePath: String? = null
    private var createdFiles = ArrayList<String>()
    private var saved = false
    private var saving = false

    private val io = Executors.newSingleThreadExecutor()
    private val previewIo = Executors.newSingleThreadExecutor()

    private lateinit var uidLabel: TextView
    private lateinit var photoView: ImageView
    private lateinit var photoHint: TextView
    private lateinit var stampPreview: TextView
    private lateinit var stampSwitch: MaterialSwitch
    private lateinit var burstSwitch: MaterialSwitch
    private lateinit var photoTools: View
    private lateinit var photoCount: TextView
    private lateinit var btnMainPhoto: MaterialButton
    private lateinit var photoStrip: RecyclerView
    private lateinit var nameLayout: TextInputLayout
    private lateinit var nameEt: EditText
    private lateinit var descriptionEt: EditText
    private lateinit var areaEt: EditText
    private lateinit var quantityEt: EditText
    private lateinit var lengthEt: EditText
    private lateinit var widthEt: EditText
    private lateinit var heightEt: EditText
    private lateinit var dimUnitEt: MaterialAutoCompleteTextView
    private lateinit var weightEt: EditText
    private lateinit var weightUnitEt: MaterialAutoCompleteTextView
    private lateinit var aisleEt: EditText
    private lateinit var rackEt: EditText
    private lateinit var shelfEt: EditText
    private lateinit var conditionEt: MaterialAutoCompleteTextView
    private lateinit var btnDate: MaterialButton
    private lateinit var btnTime: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var qrView: ImageView
    private lateinit var qrCaption: TextView
    private var uidText = ""

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val path = capturePath
            capturePath = null
            if (path != null) {
                val file = File(path)
                if (ok && file.length() > 0) {
                    importCapture(file)
                    if (burstSwitch.isChecked) launchCamera()
                } else {
                    file.delete()
                }
            }
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            for (uri in uris) importFromGallery(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_item)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        db = Db.get(this)
        reportId = intent.getLongExtra(EXTRA_REPORT, 0L)
        val itemId = intent.getLongExtra(EXTRA_ITEM, 0L)
        val report = db.report(reportId)
        if (report == null) {
            finish()
            return
        }
        val existing = if (itemId != 0L) db.item(itemId) else null
        editing = existing

        uidLabel = findViewById(R.id.uidLabel)
        photoView = findViewById(R.id.photo)
        photoHint = findViewById(R.id.photoHint)
        stampPreview = findViewById(R.id.stampPreview)
        stampSwitch = findViewById(R.id.stampSwitch)
        burstSwitch = findViewById(R.id.burstSwitch)
        photoTools = findViewById(R.id.photoTools)
        photoCount = findViewById(R.id.photoCount)
        btnMainPhoto = findViewById(R.id.btnMainPhoto)
        photoStrip = findViewById(R.id.photoStrip)
        photoStrip.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        photoStrip.adapter = stripAdapter
        nameLayout = findViewById(R.id.nameLayout)
        nameEt = findViewById(R.id.name)
        descriptionEt = findViewById(R.id.description)
        areaEt = findViewById(R.id.area)
        quantityEt = findViewById(R.id.quantity)
        lengthEt = findViewById(R.id.length)
        widthEt = findViewById(R.id.width)
        heightEt = findViewById(R.id.height)
        dimUnitEt = findViewById(R.id.dimUnit)
        weightEt = findViewById(R.id.weight)
        weightUnitEt = findViewById(R.id.weightUnit)
        aisleEt = findViewById(R.id.aisle)
        rackEt = findViewById(R.id.rack)
        shelfEt = findViewById(R.id.shelf)
        conditionEt = findViewById(R.id.condition)
        btnDate = findViewById(R.id.btnDate)
        btnTime = findViewById(R.id.btnTime)
        btnSave = findViewById(R.id.btnSave)
        qrView = findViewById(R.id.qrImage)
        qrCaption = findViewById(R.id.qrCaption)

        dimUnitEt.setSimpleItems(arrayOf("cm", "mm", "m", "in", "ft"))
        weightUnitEt.setSimpleItems(arrayOf("kg", "g", "lb", "t"))
        conditionEt.setSimpleItems(
            arrayOf("New", "Good", "Fair", "Poor", "Damaged", "Needs repair", "Scrap")
        )

        if (existing != null) {
            title = "Edit item"
            uidText = existing.uid
            uidLabel.text = "ID  " + existing.uid
        } else {
            title = "New item"
            uidText = Db.formatUid(report.prefix, report.nextSeq)
            uidLabel.text = "ID  " + uidText
        }

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        burstSwitch.isChecked = prefs.getBoolean("burst", false)
        val unfinished = ArrayList<String>()
        if (savedInstanceState == null) {
            if (existing != null) {
                for (p in existing.photos) photos.add(p.copy())
                conditionAt = existing.conditionAt
                stampSwitch.isChecked = existing.stamped
                nameEt.setText(existing.name)
                descriptionEt.setText(existing.description)
                areaEt.setText(existing.area)
                quantityEt.setText(existing.quantity)
                lengthEt.setText(existing.length)
                widthEt.setText(existing.width)
                heightEt.setText(existing.height)
                dimUnitEt.setText(existing.dimUnit, false)
                weightEt.setText(existing.weight)
                weightUnitEt.setText(existing.weightUnit, false)
                aisleEt.setText(existing.aisle)
                rackEt.setText(existing.rack)
                shelfEt.setText(existing.shelf)
                conditionEt.setText(existing.condition, false)
            } else {
                conditionAt = System.currentTimeMillis()
                stampSwitch.isChecked = prefs.getBoolean("stamp", true)
                quantityEt.setText("1")
                dimUnitEt.setText(prefs.getString("dim_unit", "cm") ?: "cm", false)
                weightUnitEt.setText(prefs.getString("weight_unit", "kg") ?: "kg", false)
                conditionEt.setText("Good", false)
            }
        } else {
            val paths = savedInstanceState.getStringArrayList(STATE_PHOTOS) ?: ArrayList()
            val times = savedInstanceState.getLongArray(STATE_TIMES) ?: LongArray(0)
            for ((i, path) in paths.withIndex()) {
                val old = existing?.photos?.firstOrNull { it.orig == path }
                photos.add(Photo(path, old?.shown ?: "", times.getOrElse(i) { 0L }))
            }
            selected = savedInstanceState.getInt(STATE_SELECTED)
            unfinished.addAll(
                savedInstanceState.getStringArrayList(STATE_PENDING) ?: ArrayList()
            )
            conditionAt = savedInstanceState.getLong(STATE_CONDITION_AT)
            capturePath = savedInstanceState.getString(STATE_CAPTURE)
            createdFiles = savedInstanceState.getStringArrayList(STATE_CREATED) ?: ArrayList()
        }

        findViewById<View>(R.id.btnCamera).setOnClickListener { launchCamera() }
        findViewById<View>(R.id.btnGallery).setOnClickListener {
            if (!saving) {
                try {
                    pickImage.launch("image/*")
                } catch (e: ActivityNotFoundException) {
                    toast("No gallery app found")
                }
            }
        }
        btnMainPhoto.setOnClickListener { makeFirst() }
        findViewById<View>(R.id.btnRemovePhoto).setOnClickListener { removeSelected() }
        burstSwitch.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("burst", on).apply()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
        })
        stampSwitch.setOnCheckedChangeListener { _, _ -> refreshStampPreview() }
        btnDate.setOnClickListener { pickDate() }
        btnTime.setOnClickListener { pickTime() }
        btnSave.setOnClickListener { save() }
        nameEt.doAfterTextChanged { refreshQr() }

        refreshConditionButtons()
        refreshPhoto()
        // Photos that were still being processed when Android closed the app.
        for (path in unfinished) importCapture(File(path))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_PHOTOS, ArrayList(photos.map { it.orig }))
        outState.putLongArray(STATE_TIMES, photos.map { it.takenAt }.toLongArray())
        outState.putInt(STATE_SELECTED, selected)
        outState.putStringArrayList(STATE_PENDING, ArrayList(pendingCaptures))
        outState.putLong(STATE_CONDITION_AT, conditionAt)
        outState.putString(STATE_CAPTURE, capturePath)
        outState.putStringArrayList(STATE_CREATED, createdFiles)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !saved) {
            // Left without saving: remove photos taken during this visit.
            val leftovers = ArrayList(createdFiles)
            io.execute {
                for (p in leftovers) Photos.delete(p)
            }
        }
        if (isFinishing) io.shutdown() else io.shutdownNow()
        previewIo.shutdownNow()
    }

    override fun onSupportNavigateUp(): Boolean {
        leave()
        return true
    }

    /** Closes the screen, asking first if new photos would be lost. */
    private fun leave() {
        if (saving) return
        if (createdFiles.isEmpty() && importsRunning == 0) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Leave without saving?")
            .setMessage("The photos you just added will be lost.")
            .setNegativeButton("Stay", null)
            .setPositiveButton("Leave") { _, _ -> finish() }
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (editing != null) menuInflater.inflate(R.menu.menu_item, menu)
        return true
    }

    override fun onOptionsItemSelected(menuItem: MenuItem): Boolean {
        if (menuItem.itemId == R.id.action_delete_item) {
            confirmDelete()
            return true
        }
        return super.onOptionsItemSelected(menuItem)
    }

    // ---------- photo ----------

    private fun launchCamera() {
        if (saving) return
        val file = File(Photos.captureDir(this), "cap_" + System.currentTimeMillis() + ".jpg")
        capturePath = file.absolutePath
        val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
        try {
            takePicture.launch(uri)
        } catch (e: ActivityNotFoundException) {
            capturePath = null
            toast("No camera app found")
        }
    }

    private fun importCapture(file: File) {
        pendingCaptures.add(file.absolutePath)
        importInBackground(file, false) { true }
    }

    private fun importFromGallery(uri: Uri) {
        val temp = File(Photos.captureDir(this), "pick_" + System.nanoTime() + ".jpg")
        importInBackground(temp, true) {
            val input = contentResolver.openInputStream(uri)
            if (input == null) {
                false
            } else {
                input.use { ins -> FileOutputStream(temp).use { os -> ins.copyTo(os, 1 shl 16) } }
                true
            }
        }
    }

    /** Runs [prepare] to fill [source], then adds the picture to this item. */
    private fun importInBackground(source: File, useExifTime: Boolean, prepare: () -> Boolean) {
        importsRunning++
        refreshSaveButton()
        val appContext = applicationContext
        io.execute {
            var imported: Photos.Imported? = null
            var error: String? = null
            try {
                if (prepare()) {
                    imported = Photos.importImage(appContext, source, useExifTime)
                } else {
                    error = "Could not open that picture"
                }
            } catch (t: Throwable) {
                error = t.message ?: "Could not read the photo"
            }
            val result = imported
            val problem = error
            runOnUiThread {
                if (isDestroyed) {
                    // The screen is gone. If Android will restore it, it processes the source again.
                    if (result != null) Photos.delete(result.file.absolutePath)
                    if (isFinishing) source.delete()
                } else {
                    source.delete()
                    pendingCaptures.remove(source.absolutePath)
                    importsRunning--
                    if (result != null) {
                        val path = result.file.absolutePath
                        createdFiles.add(path)
                        photos.add(Photo(path, "", result.takenAt))
                        selected = photos.size - 1
                    } else {
                        toast(problem ?: "Could not read the photo")
                    }
                    refreshSaveButton()
                    refreshPhoto()
                }
            }
        }
    }

    private fun makeFirst() {
        if (saving || selected !in 1 until photos.size) return
        photos.add(0, photos.removeAt(selected))
        selected = 0
        refreshPhoto()
    }

    private fun removeSelected() {
        if (saving || selected !in photos.indices) return
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove photo " + (selected + 1) + "?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                // The file itself is deleted when the item is saved.
                if (selected in photos.indices) photos.removeAt(selected)
                refreshPhoto()
            }
            .show()
    }

    private fun refreshPhoto() {
        selected = selected.coerceIn(0, maxOf(0, photos.size - 1))
        val tools = if (photos.isEmpty()) View.GONE else View.VISIBLE
        photoTools.visibility = tools
        photoStrip.visibility = if (photos.size > 1) View.VISIBLE else View.GONE
        photoCount.text = "Photo " + (selected + 1) + " of " + photos.size
        btnMainPhoto.visibility = if (selected > 0) View.VISIBLE else View.GONE
        stripAdapter.notifyDataSetChanged()
        if (photos.isNotEmpty()) photoStrip.scrollToPosition(selected)
        refreshStampPreview()

        val path = photos.getOrNull(selected)?.orig
        if (path == null) {
            photoView.setImageDrawable(null)
            photoHint.text = "No photo yet"
            photoHint.visibility = View.VISIBLE
            return
        }
        previewIo.execute {
            var bmp: Bitmap? = null
            try {
                bmp = Photos.loadScaled(File(path), 1400)
            } catch (t: Throwable) {
                bmp = null
            }
            val preview = bmp
            runOnUiThread {
                if (!isDestroyed && path == photos.getOrNull(selected)?.orig) {
                    if (preview != null) {
                        photoView.setImageBitmap(preview)
                        photoHint.visibility = View.GONE
                    } else {
                        photoView.setImageDrawable(null)
                        photoHint.text = "Photo file is missing"
                        photoHint.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    private fun refreshQr() {
        val captured = Qr.captureTime(photos.isNotEmpty(), photos.firstOrNull()?.takenAt ?: 0L, conditionAt)
        val text = Qr.text(uidText, nameEt.text.toString().trim(), captured)
        val matrix = Qr.matrix(text)
        if (matrix != null) {
            qrView.setImageBitmap(Qr.bitmap(matrix, 8))
        } else {
            qrView.setImageDrawable(null)
        }
        qrCaption.text = text
    }

    private fun refreshStampPreview() {
        refreshQr()
        val current = photos.getOrNull(selected)
        if (current != null && stampSwitch.isChecked) {
            stampPreview.text = Exporter.formatTime(current.takenAt)
            stampPreview.visibility = View.VISIBLE
        } else {
            stampPreview.visibility = View.GONE
        }
    }

    // ---------- condition date and time ----------

    private fun refreshConditionButtons() {
        refreshQr()
        btnDate.text = Exporter.formatDate(conditionAt)
        btnTime.text = Exporter.formatClock(conditionAt)
    }

    private fun pickDate() {
        val cal = Calendar.getInstance()
        cal.timeInMillis = conditionAt
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val c = Calendar.getInstance()
                c.timeInMillis = conditionAt
                c.set(Calendar.YEAR, year)
                c.set(Calendar.MONTH, month)
                c.set(Calendar.DAY_OF_MONTH, day)
                conditionAt = c.timeInMillis
                refreshConditionButtons()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickTime() {
        val cal = Calendar.getInstance()
        cal.timeInMillis = conditionAt
        TimePickerDialog(
            this,
            { _, hour, minute ->
                val c = Calendar.getInstance()
                c.timeInMillis = conditionAt
                c.set(Calendar.HOUR_OF_DAY, hour)
                c.set(Calendar.MINUTE, minute)
                c.set(Calendar.SECOND, 0)
                c.set(Calendar.MILLISECOND, 0)
                conditionAt = c.timeInMillis
                refreshConditionButtons()
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            true
        ).show()
    }

    // ---------- save and delete ----------

    private fun save() {
        if (saving || importsRunning > 0) return
        val name = nameEt.text.toString().trim()
        if (name.isEmpty()) {
            nameLayout.error = "Enter the item name"
            nameEt.requestFocus()
            return
        }
        nameLayout.error = null

        val existing = editing
        val stampOn = stampSwitch.isChecked
        val chosen = photos.map { it.copy() }

        val item = Item()
        if (existing != null) {
            item.id = existing.id
            item.uid = existing.uid
        }
        item.reportId = reportId
        item.stamped = stampOn && chosen.isNotEmpty()
        item.name = name
        item.description = descriptionEt.text.toString().trim()
        item.area = areaEt.text.toString().trim()
        item.quantity = quantityEt.text.toString().trim()
        item.length = lengthEt.text.toString().trim()
        item.width = widthEt.text.toString().trim()
        item.height = heightEt.text.toString().trim()
        item.dimUnit = dimUnitEt.text.toString().trim()
        item.weight = weightEt.text.toString().trim()
        item.weightUnit = weightUnitEt.text.toString().trim()
        item.aisle = aisleEt.text.toString().trim()
        item.rack = rackEt.text.toString().trim()
        item.shelf = shelfEt.text.toString().trim()
        item.condition = conditionEt.text.toString().trim()
        item.conditionAt = conditionAt

        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("stamp", stampOn)
            .putString("dim_unit", item.dimUnit)
            .putString("weight_unit", item.weightUnit)
            .apply()

        saving = true
        refreshSaveButton()
        val created = ArrayList(createdFiles)

        io.execute {
            var error: String? = null
            val written = ArrayList<String>()
            try {
                for ((index, p) in chosen.withIndex()) {
                    if (chosen.size > 1) {
                        val step = "Saving photo " + (index + 1) + " of " + chosen.size + "\u2026"
                        runOnUiThread { btnSave.text = step }
                    }
                    if (stampOn) {
                        // Keep a stamped copy made earlier; otherwise make one now.
                        val reusable = existing != null && existing.stamped &&
                            p.shown.isNotEmpty() && File(p.shown).isFile
                        if (!reusable) {
                            val stamped = p.orig.removeSuffix(".jpg") + "_s" +
                                System.currentTimeMillis() + ".jpg"
                            written.add(stamped)
                            Photos.stamp(File(p.orig), File(stamped), Exporter.formatTime(p.takenAt))
                            p.shown = stamped
                        }
                    } else {
                        p.shown = p.orig
                    }
                    val thumb = Photos.thumbFor(p.shown)
                    if (!thumb.isFile) Photos.makeThumb(File(p.shown), thumb)
                }
                item.photos = chosen

                if (existing == null) db.insertItem(item) else db.updateItem(item)

                // Remove photo files this item no longer uses.
                val used = HashSet<String>()
                for (p in chosen) {
                    used.add(p.orig)
                    used.add(p.shown)
                }
                val stale = HashSet<String>(created)
                if (existing != null) {
                    for (p in existing.photos) {
                        stale.add(p.orig)
                        stale.add(p.shown)
                    }
                }
                for (path in stale) {
                    if (path !in used) Photos.delete(path)
                }
            } catch (t: Throwable) {
                error = t.message ?: t.javaClass.simpleName
                for (path in written) Photos.delete(path)
            }
            val problem = error
            runOnUiThread {
                if (problem == null) {
                    saved = true
                    finish()
                } else {
                    saving = false
                    refreshSaveButton()
                    toast("Could not save: $problem")
                }
            }
        }
    }

    private fun confirmDelete() {
        val existing = editing ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete " + existing.uid + "?")
            .setMessage("This item and all its photos will be removed. Its ID will not be reused.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                db.deleteItem(existing.id)
                for (p in existing.photos) {
                    Photos.delete(p.orig)
                    Photos.delete(p.shown)
                }
                finish()
            }
            .show()
    }

    private fun refreshSaveButton() {
        btnSave.isEnabled = !saving && importsRunning == 0
        btnSave.text = when {
            saving -> "Saving\u2026"
            importsRunning > 0 -> "Processing $importsRunning photo" +
                (if (importsRunning == 1) "" else "s") + "\u2026"
            else -> "Save item"
        }
    }

    private inner class StripAdapter : RecyclerView.Adapter<StripHolder>() {
        override fun getItemCount(): Int = photos.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StripHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.row_photo, parent, false)
            return StripHolder(v as ImageView)
        }

        override fun onBindViewHolder(holder: StripHolder, position: Int) {
            val p = photos[position]
            var thumb = Photos.thumbFor(p.orig)
            if (!thumb.isFile && p.shown.isNotEmpty()) thumb = Photos.thumbFor(p.shown)
            holder.image.setImageBitmap(
                if (thumb.isFile) BitmapFactory.decodeFile(thumb.absolutePath) else null
            )
            holder.image.contentDescription = "Photo " + (position + 1)
            holder.image.setBackgroundColor(
                ContextCompat.getColor(
                    this@ItemActivity,
                    if (position == selected) R.color.brand else R.color.photo_bg
                )
            )
            holder.image.setOnClickListener {
                val at = holder.bindingAdapterPosition
                if (at != RecyclerView.NO_POSITION) {
                    selected = at
                    refreshPhoto()
                }
            }
        }
    }

    private class StripHolder(val image: ImageView) : RecyclerView.ViewHolder(image)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
