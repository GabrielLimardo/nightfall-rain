package com.lluvia.nocturna

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Copia de seguridad en un archivo que elige la persona (mezclas, ajustes y estadísticas).
 * Sirve para pasar del APK de GitHub a la versión de Google Play (que obliga a desinstalar) o a otro teléfono.
 * El archivo queda donde la persona lo guarde; la app no lo manda a ningún lado.
 */
object Backup {
    const val FORMAT = 1
    val FILES = listOf("stats.jsonl", "sleep.jsonl", "alarms.jsonl")
    /** Estado de este teléfono que no tiene sentido copiar (la compra de Plus la restaura Google Play). */
    val SKIP = setOf("wakeAdjusted", "alarmSnoozes", "plus", "paywallSince", "graceUntil")

    data class Data(val prefs: Map<String, Any>, val files: Map<String, String>)

    fun encode(prefs: Map<String, *>, files: Map<String, String>, appVersion: String, created: Long): String {
        val p = JSONObject()
        for ((k, v) in prefs) {
            if (k in SKIP || v == null) continue
            val (type, value) = when (v) {
                is Boolean -> "b" to v
                is Int -> "i" to v
                is Long -> "l" to v
                is Float -> "f" to v.toDouble()
                is String -> "s" to v
                is Set<*> -> "ss" to org.json.JSONArray(v.map { it.toString() })
                else -> continue
            }
            p.put(k, JSONObject().put("t", type).put("v", value))
        }
        val f = JSONObject()
        for ((name, text) in files) if (name in FILES) f.put(name, text)
        return JSONObject().put("app", "nightfall-rain").put("format", FORMAT).put("version", appVersion)
            .put("created", created).put("prefs", p).put("files", f).toString(1)
    }

    /** Lee una copia. Lanza IllegalArgumentException si el archivo no es una copia de Nightfall Rain. */
    fun decode(json: String): Data {
        val o = try { JSONObject(json) } catch (e: Exception) { throw IllegalArgumentException("not json") }
        if (o.optString("app") != "nightfall-rain" || o.optInt("format", 0) !in 1..FORMAT) throw IllegalArgumentException("not a backup")
        val prefs = HashMap<String, Any>()
        val p = o.optJSONObject("prefs") ?: JSONObject()
        for (k in p.keys()) {
            if (k in SKIP) continue
            val e = p.optJSONObject(k) ?: continue
            prefs[k] = when (e.optString("t")) {
                "b" -> e.getBoolean("v")
                "i" -> e.getInt("v")
                "l" -> e.getLong("v")
                "f" -> e.getDouble("v").toFloat()
                "s" -> e.getString("v")
                "ss" -> e.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                else -> continue
            }
        }
        val files = HashMap<String, String>()
        val f = o.optJSONObject("files") ?: JSONObject()
        for (k in f.keys()) if (k in FILES) files[k] = f.getString(k)
        return Data(prefs, files)
    }

    fun fileName(now: Long = System.currentTimeMillis()) =
        "nightfall-rain-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now)) + ".json"

    fun export(ctx: Context, uri: Uri) {
        val prefs = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE).all
        val files = FILES.associateWith { File(ctx.filesDir, it) }.filterValues { it.exists() }.mapValues { it.value.readText() }
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(encode(prefs, files, version, System.currentTimeMillis()).toByteArray()) }
    }

    /** Reemplaza los datos de este teléfono por los de la copia. */
    fun restore(ctx: Context, uri: Uri) {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val data = decode(text)
        val sp = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE)
        val keep = sp.all.filterKeys { it in SKIP }
        val e = sp.edit().clear()
        for ((k, v) in data.prefs + keep) when (v) {
            is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v); is String -> e.putString(k, v)
            is Set<*> -> e.putStringSet(k, v.map { it.toString() }.toSet())
        }
        e.commit()
        for (name in FILES) {
            val f = File(ctx.filesDir, name)
            val content = data.files[name]
            if (content == null) f.delete() else f.writeText(content)
        }
    }

    /** Noches de sueño en CSV (Plus), para abrir en una planilla. */
    fun sleepCsv(nights: List<SleepAnalyzer.Night>, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }
        val hm = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = zone }
        fun time(t: Long) = if (t > 0) hm.format(Date(t)) else ""
        val sb = StringBuilder("night,phone_down,asleep,wake,sleep_minutes,cycles,awakenings,awake_minutes,rain_sound,rain_minutes,alarm,snoozes\n")
        for (n in nights) {
            val rainMin = if (n.rainEnd > n.rainStart) ((n.rainEnd - n.rainStart) / 60_000L).toString() else ""
            sb.append(listOf(
                day.format(Date(n.night)), time(n.phoneDown), time(n.asleep), time(n.wake), n.sleepMinutes.toString(),
                String.format(Locale.US, "%.1f", n.cycles), n.awakenings.toString(), n.awakeMinutes.toString(),
                csvField(n.rainSound), rainMin, time(n.alarmAt), n.snoozes.toString(),
            ).joinToString(",")).append('\n')
        }
        return sb.toString()
    }

    private fun csvField(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun csvName(now: Long = System.currentTimeMillis()) =
        "nightfall-rain-sleep-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now)) + ".csv"

    fun exportCsv(ctx: Context, uri: Uri, nights: List<SleepAnalyzer.Night>) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(sleepCsv(nights).toByteArray()) }
    }
}
