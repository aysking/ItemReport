package com.itemreport.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton

class ReportActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_REPORT = "report_id"
    }

    private lateinit var db: Db
    private lateinit var emptyView: TextView
    private var reportId = 0L
    private var report: Report? = null
    private var items: List<Item> = emptyList()
    private val adapter = ItemAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_list)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        db = Db.get(this)
        reportId = intent.getLongExtra(EXTRA_REPORT, 0L)

        emptyView = findViewById(R.id.empty)
        emptyView.text = "No items yet.\nTap “Add item” to record the first one."

        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        val fab = findViewById<ExtendedFloatingActionButton>(R.id.fab)
        fab.text = "Add item"
        fab.setOnClickListener {
            val intent = Intent(this, ItemActivity::class.java)
            intent.putExtra(ItemActivity.EXTRA_REPORT, reportId)
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        val r = db.report(reportId)
        if (r == null) {
            finish()
            return
        }
        report = r
        items = db.items(reportId)
        title = r.title
        val count = if (items.size == 1) "1 item" else items.size.toString() + " items"
        supportActionBar?.subtitle =
            count + "  •  next ID " + Db.formatUid(r.prefix, r.nextSeq)
        adapter.notifyDataSetChanged()
        emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_report, menu)
        return true
    }

    override fun onOptionsItemSelected(menuItem: MenuItem): Boolean {
        when (menuItem.itemId) {
            R.id.action_export -> {
                openExport()
                return true
            }
            R.id.action_edit_report -> {
                val r = report ?: return true
                ReportDialog.show(this, r) { newTitle, prefix, seq ->
                    db.updateReport(r.id, newTitle, prefix, seq)
                    reload()
                }
                return true
            }
            R.id.action_delete_report -> {
                confirmDelete()
                return true
            }
        }
        return super.onOptionsItemSelected(menuItem)
    }

    private fun confirmDelete() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete this report?")
            .setMessage("The report, its items and their photos will be removed from this phone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val doomed = items
                db.deleteReport(reportId)
                for (item in doomed) deletePhotos(item)
                finish()
            }
            .show()
    }

    private fun deletePhotos(item: Item) {
        for (p in item.photos) {
            Photos.delete(p.orig)
            Photos.delete(p.shown)
        }
    }

    private fun openExport() {
        if (items.isEmpty()) {
            Toast.makeText(this, "Add at least one item first", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, ExportActivity::class.java)
        intent.putExtra(ExportActivity.EXTRA_REPORT, reportId)
        startActivity(intent)
    }

    // ---------- list ----------

    private inner class ItemAdapter : RecyclerView.Adapter<ItemHolder>() {

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.row_item, parent, false)
            return ItemHolder(v)
        }

        override fun onBindViewHolder(holder: ItemHolder, position: Int) {
            val item = items[position]
            holder.uid.text = item.uid
            holder.title.text = item.name
            val parts = ArrayList<String>()
            if (item.quantity.isNotBlank()) parts.add("Qty " + item.quantity)
            if (item.photos.size > 1) parts.add(item.photos.size.toString() + " photos")
            if (item.condition.isNotBlank()) parts.add(item.condition)
            val location = Exporter.locationText(item)
            if (location.isNotEmpty()) parts.add(location)
            holder.subtitle.text = parts.joinToString("  •  ")

            val photo = item.photos.firstOrNull()?.shown
            val thumb = if (photo != null) Photos.thumbFor(photo) else null
            if (thumb != null && thumb.isFile) {
                holder.thumb.setImageBitmap(BitmapFactory.decodeFile(thumb.absolutePath))
            } else {
                holder.thumb.setImageDrawable(null)
            }
            holder.itemView.setOnClickListener {
                val intent = Intent(this@ReportActivity, ItemActivity::class.java)
                intent.putExtra(ItemActivity.EXTRA_REPORT, reportId)
                intent.putExtra(ItemActivity.EXTRA_ITEM, item.id)
                startActivity(intent)
            }
        }
    }

    private class ItemHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.thumb)
        val uid: TextView = view.findViewById(R.id.uid)
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView = view.findViewById(R.id.subtitle)
    }
}
