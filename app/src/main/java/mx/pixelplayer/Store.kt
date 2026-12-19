package mx.pixelplayer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class Store(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("pixelplayer", Context.MODE_PRIVATE)

    fun loadSets(): List<MediaSet> = try {
        val a = JSONArray(sp.getString("sets", "[]"))
        val out = ArrayList<MediaSet>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val arr = o.getJSONArray("items")
            val items = ArrayList<String>()
            for (j in 0 until arr.length()) items.add(arr.getString(j))
            out.add(MediaSet(o.getString("id"), o.getString("group"), o.getString("name"), o.getString("type"), items))
        }
        out
    } catch (_: Exception) {
        emptyList()
    }

    fun saveSets(list: List<MediaSet>) {
        val a = JSONArray()
        list.forEach { s ->
            a.put(
                JSONObject().put("id", s.id).put("group", s.group).put("name", s.name).put("type", s.type)
                    .put("items", JSONArray(s.items))
            )
        }
        sp.edit().putString("sets", a.toString()).apply()
    }

    fun loadPositions(): Map<String, Long> = try {
        val o = JSONObject(sp.getString("pos", "{}"))
        val out = HashMap<String, Long>()
        o.keys().forEach { out[it] = o.getLong(it) }
        out
    } catch (_: Exception) {
        emptyMap()
    }

    fun savePositions(m: Map<String, Long>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("pos", o.toString()).apply()
    }

    fun loadCovers(): Map<String, String> = try {
        val o = JSONObject(sp.getString("covers", "{}"))
        val out = HashMap<String, String>()
        o.keys().forEach { out[it] = o.getString(it) }
        out
    } catch (_: Exception) {
        emptyMap()
    }

    fun saveCovers(m: Map<String, String>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("covers", o.toString()).apply()
    }
}
