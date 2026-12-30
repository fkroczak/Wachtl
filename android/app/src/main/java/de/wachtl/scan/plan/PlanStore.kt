package de.wachtl.scan.plan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Legt Grundrisse im eigenen Speicher der App ab: das entzerrte Bild als PNG,
 * die Messpunkte als JSON daneben. Nichts davon verlässt das Gerät.
 */
object PlanStore {

    private fun dir(context: Context): File =
        File(context.filesDir, "plans").apply { mkdirs() }

    private fun indexFile(context: Context): File = File(dir(context), "plans.json")

    fun imageFile(context: Context, plan: Plan): File = File(dir(context), plan.imageFile)

    fun saveImage(context: Context, id: String, bitmap: Bitmap): String {
        val name = "$id.png"
        File(dir(context), name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return name
    }

    fun loadImage(context: Context, plan: Plan): Bitmap? {
        val file = imageFile(context, plan)
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.absolutePath)
    }

    fun load(context: Context): List<Plan> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { array.getJSONObject(it).toPlan() }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, plans: List<Plan>) {
        val array = JSONArray()
        plans.forEach { array.put(it.toJson()) }
        indexFile(context).writeText(array.toString())
    }

    fun delete(context: Context, plan: Plan) {
        imageFile(context, plan).delete()
    }

    // ------------------------------------------------------------------ JSON
    private fun Plan.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("image", imageFile)
        metersPerPixel?.let { put("mpp", it.toDouble()) }
        put("points", JSONArray().also { array ->
            points.forEach { p ->
                array.put(JSONObject().apply {
                    put("x", p.x.toDouble())
                    put("y", p.y.toDouble())
                    put("s", JSONArray().also { samples ->
                        p.samples.forEach { s ->
                            samples.put(JSONObject().apply {
                                put("b", s.bssid)
                                put("n", s.ssid)
                                put("r", s.rssi)
                                put("f", s.freqMhz)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun JSONObject.toPlan(): Plan {
        val pointsArray = optJSONArray("points") ?: JSONArray()
        val points = (0 until pointsArray.length()).map { i ->
            val p = pointsArray.getJSONObject(i)
            val samplesArray = p.optJSONArray("s") ?: JSONArray()
            SurveyPoint(
                x = p.getDouble("x").toFloat(),
                y = p.getDouble("y").toFloat(),
                samples = (0 until samplesArray.length()).map { j ->
                    val s = samplesArray.getJSONObject(j)
                    Sample(
                        bssid = s.optString("b"),
                        ssid = s.optString("n"),
                        rssi = s.optInt("r"),
                        freqMhz = s.optInt("f"),
                    )
                },
            )
        }
        return Plan(
            id = getString("id"),
            name = optString("name", "Grundriss"),
            imageFile = getString("image"),
            metersPerPixel = if (has("mpp")) getDouble("mpp").toFloat() else null,
            points = points,
        )
    }
}
