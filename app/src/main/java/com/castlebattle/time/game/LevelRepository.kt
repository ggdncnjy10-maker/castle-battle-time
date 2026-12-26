package com.castlebattle.time.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap

class LevelRepository(private val context: Context) {

    private var cachedLevels: List<LevelDef>? = null
    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()

    fun getLevels(): List<LevelDef> {
        cachedLevels?.let { return it }
        val jsonText = context.assets.open("levels.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(jsonText)
        val out = ArrayList<LevelDef>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val m = o.getJSONObject("map")
            val nArr = m.getJSONArray("nodes")
            val nodes = ArrayList<NodeDef>(nArr.length())
            for (j in 0 until nArr.length()) {
                val no = nArr.getJSONObject(j)
                nodes.add(
                    NodeDef(
                        id = no.getInt("id"),
                        x = no.getDouble("x").toFloat(),
                        y = no.getDouble("y").toFloat(),
                        type = NodeType.fromId(no.optString("type", "castle")),
                        presetOwner = no.optInt("presetOwner", -1),
                        troops = no.optDouble("troops", 10.0).toFloat(),
                        lvl = no.optInt("lvl", 1)
                    )
                )
            }
            val eArr = m.getJSONArray("edges")
            val edges = ArrayList<EdgeDef>(eArr.length())
            for (j in 0 until eArr.length()) {
                val eo = eArr.getJSONArray(j)
                val a = eo.getInt(0)
                val b = eo.getInt(1)
                val cx = if (eo.length() > 2 && !eo.isNull(2)) eo.getDouble(2).toFloat() else {
                    val na = nodes.firstOrNull { it.id == a }
                    val nb = nodes.firstOrNull { it.id == b }
                    ((na?.x ?: 640f) + (nb?.x ?: 640f)) * 0.5f
                }
                val cy = if (eo.length() > 3 && !eo.isNull(3)) eo.getDouble(3).toFloat() else {
                    val na = nodes.firstOrNull { it.id == a }
                    val nb = nodes.firstOrNull { it.id == b }
                    ((na?.y ?: 360f) + (nb?.y ?: 360f)) * 0.5f
                }
                val road = if (eo.length() > 4 && !eo.isNull(4)) eo.optString(4, "stone") else "stone"
                edges.add(EdgeDef(a, b, cx, cy, road))
            }
            out.add(
                LevelDef(
                    id = o.getInt("id"),
                    name = o.getString("name"),
                    desc = o.optString("desc", ""),
                    diff = o.optString("diff", "normal"),
                    startGold = o.optInt("startGold", 45),
                    theme = m.optString("theme", "kingdom"),
                    bgImage = m.optString("bgImage", "royal_clean"),
                    nodes = nodes,
                    edges = edges
                )
            )
        }
        cachedLevels = out
        return out
    }

    /**
     * Returns curated balanced 2-player maps for local LAN duels.
     */
    fun getDuelLevels(): List<LevelDef> {
        val all = getLevels()
        return all.filter { lv ->
            val owners = lv.nodes.map { it.presetOwner }.filter { it >= 0 }.toSet()
            owners.contains(0) && owners.contains(1)
        }.take(20).ifEmpty { all.take(10) }
    }

    fun getBackgroundBitmap(bgKey: String): Bitmap? {
        bitmapCache[bgKey]?.let { return it }
        val fileName = if (bgKey.endsWith(".jpg")) bgKey else "$bgKey.jpg"
        return try {
            context.assets.open("backgrounds/$fileName").use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                if (bmp != null) bitmapCache[bgKey] = bmp
                bmp
            }
        } catch (_: Exception) {
            if (bgKey != "royal_clean") getBackgroundBitmap("royal_clean") else null
        }
    }
}
