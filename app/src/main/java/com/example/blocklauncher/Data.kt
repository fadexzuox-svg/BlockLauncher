package com.example.blocklauncher

import android.content.Context
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AppInfo(val label: String, val pkg: String, val icon: ImageBitmap)
data class Folder(val name: String, val pkgs: List<String>)
data class Stats(val battery: Int, val wifi: Int, val freeFrac: Float)

/** Contenido de un slot: "" vacio, "a:paquete" app, "f:id" carpeta (shulker). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("layout", Context.MODE_PRIVATE)
    val home = mutableStateListOf<String>()
    val hot = mutableStateListOf<String>()
    val folders = mutableStateMapOf<String, Folder>()
    var seeded: Boolean
        get() = p.getBoolean("seeded", false)
        set(v) { p.edit().putBoolean("seeded", v).apply() }

    var look by mutableStateOf(p.getBoolean("look", false))
        private set
    fun toggleLook() { look = !look; p.edit().putBoolean("look", look).apply() }

    init {
        val j = runCatching { JSONObject(p.getString("d", "{}")!!) }.getOrDefault(JSONObject())
        val h = j.optJSONArray("home"); val b = j.optJSONArray("hot")
        for (i in 0 until 27) home.add(h?.optString(i, "") ?: "")
        for (i in 0 until 9) hot.add(b?.optString(i, "") ?: "")
        j.optJSONObject("folders")?.let { fo ->
            fo.keys().forEach { id ->
                val o = fo.getJSONObject(id); val a = o.getJSONArray("p")
                folders[id] = Folder(o.getString("n"), List(a.length()) { a.getString(it) })
            }
        }
    }

    fun save() {
        val fo = JSONObject()
        folders.forEach { (id, f) -> fo.put(id, JSONObject().put("n", f.name).put("p", JSONArray(f.pkgs))) }
        val j = JSONObject().put("home", JSONArray(home.toList())).put("hot", JSONArray(hot.toList())).put("folders", fo)
        p.edit().putString("d", j.toString()).apply()
    }
}

suspend fun loadApps(ctx: Context): List<AppInfo> = withContext(Dispatchers.Default) {
    val pm = ctx.packageManager
    val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
        .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm).toBitmap(96, 96).asImageBitmap()) }
        .sortedBy { it.label.lowercase() }
}

fun readStats(ctx: Context): Stats {
    val bm = ctx.getSystemService(BatteryManager::class.java)
    val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
    @Suppress("DEPRECATION") val rssi = runCatching { wm.connectionInfo?.rssi ?: -127 }.getOrDefault(-127)
    val wifi = if (rssi <= -127) 0 else ((rssi + 100) / 15).coerceIn(1, 4)
    val sf = StatFs(Environment.getDataDirectory().path)
    return Stats(bat, wifi, sf.availableBytes.toFloat() / sf.totalBytes.toFloat())
}
