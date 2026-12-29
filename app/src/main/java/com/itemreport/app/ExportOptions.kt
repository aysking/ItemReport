package com.itemreport.app

import android.content.Context
import com.itemreport.app.export.Field
import com.itemreport.app.export.ReportPdf
import org.json.JSONArray
import org.json.JSONObject

/** Everything the user can choose before exporting. Remembered between exports. */
class ExportOptions {

    companion object {
        const val QUALITY_FULL = 0
        const val QUALITY_COMPRESSED = 1
        const val QUALITY_SMALLEST = 2

        private const val KEY = "export_options"

        fun load(context: Context): ExportOptions {
            val o = ExportOptions()
            val text = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
                .getString(KEY, null) ?: return o
            try {
                val j = JSONObject(text)
                o.kind = j.optInt("kind", o.kind)
                o.quality = j.optInt("quality", o.quality)
                o.photoSize = j.optInt("photoSize", o.photoSize)
                o.repeat = j.optBoolean("repeat", o.repeat)
                o.subtitle = j.optString("subtitle", "")
                val saved = j.optJSONArray("fields") ?: JSONArray()
                val rest = Field.defaults()
                val fields = ArrayList<Field>()
                for (i in 0 until saved.length()) {
                    val f = saved.getJSONObject(i)
                    val field = rest.firstOrNull { it.key == f.getString("key") } ?: continue
                    rest.remove(field)
                    field.label = f.optString("label", field.label)
                    field.visible = f.optBoolean("visible", true)
                    fields.add(field)
                }
                // Fields added in a newer version of the app go to the end.
                fields.addAll(rest)
                o.fields = fields
            } catch (e: Exception) {
                return ExportOptions()
            }
            return o
        }
    }

    var kind = Exporter.PDF
    var quality = QUALITY_FULL
    var photoSize = ReportPdf.PHOTO_MEDIUM
    var repeat = true
    var title = ""
    var subtitle = ""
    var fields: ArrayList<Field> = Field.defaults()

    fun save(context: Context) {
        val list = JSONArray()
        for (f in fields) {
            list.put(
                JSONObject().put("key", f.key).put("label", f.label).put("visible", f.visible)
            )
        }
        val j = JSONObject()
            .put("kind", kind)
            .put("quality", quality)
            .put("photoSize", photoSize)
            .put("repeat", repeat)
            .put("subtitle", subtitle)
            .put("fields", list)
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
            .putString(KEY, j.toString())
            .apply()
    }
}
