package com.nightdash.app.car

import android.content.Context
import android.graphics.Color
import org.json.JSONObject

/**
 * Reads car packs dynamically from assets/cars/<id>/car.json.
 * Dropping a third car folder into assets/cars makes it appear in Settings
 * with zero Kotlin changes.
 */
data class CarPack(
    val id: String,
    val name: String,
    val defaultColour: String,
    val lampsFile: String?,
    val colours: List<PaintSet>,
    val folderPath: String
) {
    fun colourOrDefault(colourId: String?): PaintSet {
        return colours.firstOrNull { it.id == colourId }
            ?: colours.firstOrNull { it.id == defaultColour }
            ?: colours.first()
    }

    fun bodyAssetPath(colourId: String?): String = "$folderPath/${colourOrDefault(colourId).file}"

    fun lampsAssetPath(): String? = lampsFile?.takeIf { it.isNotBlank() }?.let { "$folderPath/$it" }

    companion object {
        private const val CARS_DIR = "cars"

        fun loadAll(context: Context): List<CarPack> {
            val assets = context.assets
            val entries = try {
                assets.list(CARS_DIR)?.sorted() ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
            val packs = mutableListOf<CarPack>()
            for (folder in entries) {
                val pack = loadOne(context, "$CARS_DIR/$folder", folder)
                if (pack != null) packs.add(pack)
            }
            return packs
        }

        private fun loadOne(context: Context, folderPath: String, fallbackId: String): CarPack? {
            return try {
                val jsonText = context.assets.open("$folderPath/car.json").bufferedReader().use { it.readText() }
                parseJson(jsonText, folderPath, fallbackId)
            } catch (_: Exception) {
                null
            }
        }

        fun parseJson(jsonText: String, folderPath: String, fallbackId: String): CarPack? {
            val obj = JSONObject(jsonText)
            val id = obj.optString("id", fallbackId).ifBlank { fallbackId }
            val name = obj.optString("name", id).ifBlank { id }
            val defaultColour = obj.optString("defaultColour", "black").ifBlank { "black" }
            val lamps = obj.optString("lamps", "").takeIf { it.isNotBlank() && it != "null" }
            val coloursArray = obj.optJSONArray("colours") ?: return null
            val colours = mutableListOf<PaintSet>()
            for (i in 0 until coloursArray.length()) {
                val c = coloursArray.optJSONObject(i) ?: continue
                val cId = c.optString("id", "").trim()
                if (cId.isEmpty()) continue
                val cLabel = c.optString("label", cId)
                val cFile = c.optString("file", "").trim()
                if (cFile.isEmpty()) continue
                val swatchHex = c.optString("swatch", "#0B0C0D")
                val swatch = try {
                    Color.parseColor(swatchHex)
                } catch (_: Exception) {
                    0xFF0B0C0D.toInt()
                }
                colours.add(PaintSet(cId, cLabel, swatch, cFile))
            }
            if (colours.isEmpty()) return null
            return CarPack(
                id = id,
                name = name,
                defaultColour = defaultColour,
                lampsFile = lamps,
                colours = colours,
                folderPath = folderPath
            )
        }
    }
}
