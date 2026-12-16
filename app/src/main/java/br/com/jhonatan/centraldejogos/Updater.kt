package br.com.jhonatan.centraldejogos

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualização do app pelo GitHub: o GitHub Actions compila o APK a cada mudança na branch main
 * e publica uma release chamada "build-N" (N = versionCode). O app consulta a última release,
 * compara N com o versionCode instalado, baixa o APK e instala por cima.
 */
object Updater {
    private const val REPO = "jhonatanlim/central-de-jogos"
    private const val TAG_PREFIX = "build-"
    const val ACTION_INSTALL_RESULT = "br.com.jhonatan.centraldejogos.INSTALL_RESULT"

    data class UpdateInfo(val versionCode: Long, val apkUrl: String, val size: Long)

    /** [info] preenchido = há versão nova; [error] preenchido = a checagem falhou; os dois nulos = já está atualizado. */
    data class CheckResult(val info: UpdateInfo?, val error: String?)

    @Suppress("DEPRECATION")
    fun currentVersionCode(context: Context): Long {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode
        else pi.versionCode.toLong()
    }

    @Suppress("DEPRECATION")
    fun currentVersionName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

    /** Consulta a última release publicada. Rodar fora da thread principal. */
    fun fetchLatest(context: Context): CheckResult {
        try {
            val conn = URL("https://api.github.com/repos/$REPO/releases/latest")
                .openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "CentralDeJogos")

                val status = conn.responseCode
                if (status == 404) return CheckResult(null, "nenhuma versão publicada ainda")
                if (status != 200) return CheckResult(null, "o GitHub respondeu $status")

                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = json.getString("tag_name")
                val code = tag.removePrefix(TAG_PREFIX).toLongOrNull()
                    ?: return CheckResult(null, "versão desconhecida ($tag)")

                var apkUrl: String? = null
                var size = 0L
                val assets = json.getJSONArray("assets")
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk")) {
                        apkUrl = a.getString("browser_download_url")
                        size = a.optLong("size", 0L)
                        break
                    }
                }
                if (apkUrl == null) return CheckResult(null, "a versão $tag não tem APK")

                return if (code > currentVersionCode(context)) {
                    CheckResult(UpdateInfo(code, apkUrl, size), null)
                } else {
                    CheckResult(null, null)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            return CheckResult(null, e.message ?: "sem conexão")
        }
    }

    /** Baixa o APK para o cache do app, avisando o progresso (0 a 100). Rodar fora da thread principal. */
    fun download(context: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "update.apk")

        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "CentralDeJogos")
            if (conn.responseCode != 200) {
                throw IllegalStateException("download falhou (${conn.responseCode})")
            }
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else info.size
            var done = 0L
            var lastPercent = -1
            conn.inputStream.use { input ->
                FileOutputStream(file).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return file
    }

    /** Entrega o APK ao instalador do Android; o resultado chega no [InstallReceiver]. */
    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Nas próximas atualizações o Android pode instalar sem pedir confirmação.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            FileInputStream(apk).use { input ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallReceiver::class.java).setAction(ACTION_INSTALL_RESULT)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    /** O Android exige que o usuário libere "instalar apps desconhecidos" para o app uma vez. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
}
