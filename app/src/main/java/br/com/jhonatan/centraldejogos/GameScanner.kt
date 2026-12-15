package br.com.jhonatan.centraldejogos

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

data class AppEntry(val pkg: String, val label: String, val isGame: Boolean, val manual: Boolean = false)

object GameScanner {
    fun scan(context: Context): Pair<List<AppEntry>, List<AppEntry>> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val games = mutableListOf<AppEntry>()
        val others = mutableListOf<AppEntry>()
        val seen = HashSet<String>()
        for (ri in resolves) {
            val ai = ri.activityInfo.applicationInfo
            val pkg = ai.packageName
            if (!seen.add(pkg)) continue
            if (pkg == context.packageName) continue
            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (e: Exception) {
                pkg
            }
            val isGame = (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0 ||
                ai.category == ApplicationInfo.CATEGORY_GAME
            val entry = AppEntry(pkg, label, isGame)
            if (isGame) games.add(entry) else others.add(entry)
        }
        games.sortBy { it.label.lowercase() }
        others.sortBy { it.label.lowercase() }
        return games to others
    }
}
