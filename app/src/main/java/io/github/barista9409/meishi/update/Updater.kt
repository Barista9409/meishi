package io.github.barista9409.meishi.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import io.github.barista9409.meishi.BuildConfig
import io.github.barista9409.meishi.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * アプリ内更新。GitHub Releases の update.json を見て、新しい版があれば
 * ダウンロード → SHA-256 一致 → 同じパッケージ名・同じ署名を確かめてから PackageInstaller で入れる。
 * 通信するのはこの確認とダウンロードだけ（名刺のデータは送らない）。
 */
class Updater(private val context: Context) {
    private val settings = Settings(context)

    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    /** 新しい版があれば返す（なければ null）。失敗したら例外 */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val json = httpGet(BuildConfig.UPDATE_URL).toString(Charsets.UTF_8)
        val info = UpdateInfo.parse(json) ?: error("更新情報を読めませんでした")
        settings.lastUpdateCheck = System.currentTimeMillis()
        if (info.versionCode > currentVersionCode) {
            settings.availableUpdateJson = info.toJson(); info
        } else {
            settings.availableUpdateJson = ""; null
        }
    }

    fun pending(): UpdateInfo? =
        UpdateInfo.parse(settings.availableUpdateJson)?.takeIf { it.versionCode > currentVersionCode }

    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** ダウンロードして確かめ、インストールを始める */
    suspend fun downloadAndInstall(info: UpdateInfo, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val apk = File(dir, "meishi-${info.versionName}.apk")
        download(info.apkUrl, apk, onProgress)
        val hash = sha256(apk)
        if (!hash.equals(info.sha256, ignoreCase = true)) { apk.delete(); error("ファイルが壊れています（SHA-256 が一致しません）") }
        verifyPackage(apk)
        install(apk)
    }

    private fun verifyPackage(apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: error("APK を読めませんでした")
        if (archive.packageName != context.packageName) error("別のアプリの APK です（${archive.packageName}）")
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (signatures(archive) != signatures(installed)) error("署名が今のアプリと違うため入れられません")
    }

    private fun signatures(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return emptySet()
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else @Suppress("DEPRECATION") info.signatures
        return sigs.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    private fun httpGet(url: String): ByteArray {
        val conn = open(url)
        try { return conn.inputStream.use { it.readBytes() } } finally { conn.disconnect() }
    }

    private fun download(url: String, to: File, onProgress: (Float) -> Unit) {
        val conn = open(url)
        try {
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        } finally { conn.disconnect() }
    }

    /** GitHub はダウンロード先へ転送するので、転送をたどる（https のみ） */
    private fun open(url: String): HttpURLConnection {
        var current = url
        repeat(5) {
            require(current.startsWith("https://")) { "https 以外には接続しません" }
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000; conn.readTimeout = 60000
            conn.setRequestProperty("Accept", "application/octet-stream, application/json")
            when (val code = conn.responseCode) {
                in 200..299 -> return conn
                301, 302, 303, 307, 308 -> { current = conn.getHeaderField("Location") ?: error("転送先がありません"); conn.disconnect() }
                404 -> { conn.disconnect(); error("配布ファイルが見つかりません（まだリリースがない可能性）") }
                else -> { conn.disconnect(); error("通信エラー（HTTP $code）") }
            }
        }
        error("転送が多すぎます")
    }

    companion object {
        fun sha256(file: File): String = file.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
