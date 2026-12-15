package br.com.jhonatan.centraldejogos

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class GameSession(val pkg: String, val label: String, val start: Long, val end: Long, val mode: String)
data class ManualGame(val label: String, val pkg: String)
data class ActiveSession(val pkg: String, val label: String, val start: Long, val mode: String)

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return when {
        h > 0 -> "${h}h ${m}min"
        m > 0 -> "${m}min"
        else -> "${s}s"
    }
}

object Store {
    private const val PREFS = "central_de_jogos"
    private const val KEY_SESSIONS = "sessions"
    private const val KEY_MANUAL = "manual_games"
    private const val KEY_HIDDEN = "hidden_pkgs"
    private const val KEY_MODE = "mode"
    private const val KEY_ACTIVE = "active_session"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getSessions(context: Context): List<GameSession> {
        val list = mutableListOf<GameSession>()
        val arr = JSONArray(prefs(context).getString(KEY_SESSIONS, "[]") ?: "[]")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                GameSession(
                    o.getString("pkg"),
                    o.getString("label"),
                    o.getLong("start"),
                    o.getLong("end"),
                    o.optString("mode", "Turbo")
                )
            )
        }
        return list
    }

    fun addSession(context: Context, s: GameSession) {
        val arr = JSONArray(prefs(context).getString(KEY_SESSIONS, "[]") ?: "[]")
        arr.put(
            JSONObject().apply {
                put("pkg", s.pkg)
                put("label", s.label)
                put("start", s.start)
                put("end", s.end)
                put("mode", s.mode)
            }
        )
        while (arr.length() > 500) arr.remove(0)
        prefs(context).edit().putString(KEY_SESSIONS, arr.toString()).apply()
    }

    fun getManualGames(context: Context): List<ManualGame> {
        val list = mutableListOf<ManualGame>()
        val arr = JSONArray(prefs(context).getString(KEY_MANUAL, "[]") ?: "[]")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(ManualGame(o.getString("label"), o.getString("pkg")))
        }
        return list
    }

    fun addManualGame(context: Context, g: ManualGame) {
        val arr = JSONArray(prefs(context).getString(KEY_MANUAL, "[]") ?: "[]")
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).getString("pkg") == g.pkg) return
        }
        arr.put(JSONObject().apply { put("label", g.label); put("pkg", g.pkg) })
        prefs(context).edit().putString(KEY_MANUAL, arr.toString()).apply()
    }

    fun removeManualGame(context: Context, pkg: String) {
        val arr = JSONArray(prefs(context).getString(KEY_MANUAL, "[]") ?: "[]")
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getString("pkg") != pkg) kept.put(o)
        }
        prefs(context).edit().putString(KEY_MANUAL, kept.toString()).apply()
    }

    fun getHidden(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN, emptySet()) ?: emptySet()

    fun hidePackage(context: Context, pkg: String) {
        val hidden = getHidden(context).toMutableSet()
        hidden.add(pkg)
        prefs(context).edit().putStringSet(KEY_HIDDEN, hidden).apply()
    }

    fun getMode(context: Context): String =
        prefs(context).getString(KEY_MODE, "Turbo") ?: "Turbo"

    fun setMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_MODE, mode).apply()
    }

    fun getActiveSession(context: Context): ActiveSession? {
        val raw = prefs(context).getString(KEY_ACTIVE, null) ?: return null
        return try {
            val o = JSONObject(raw)
            ActiveSession(o.getString("pkg"), o.getString("label"), o.getLong("start"), o.getString("mode"))
        } catch (e: Exception) {
            null
        }
    }

    fun setActiveSession(context: Context, a: ActiveSession?) {
        val editor = prefs(context).edit()
        if (a == null) {
            editor.remove(KEY_ACTIVE)
        } else {
            val o = JSONObject().apply {
                put("pkg", a.pkg)
                put("label", a.label)
                put("start", a.start)
                put("mode", a.mode)
            }
            editor.putString(KEY_ACTIVE, o.toString())
        }
        editor.apply()
    }
}
