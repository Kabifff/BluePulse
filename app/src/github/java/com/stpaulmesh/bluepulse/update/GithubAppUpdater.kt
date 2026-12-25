/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.stpaulmesh.bluepulse.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates the sideloaded build from the project's GitHub Releases.
 *
 * Safety checks before anything is installed:
 *  - downloads only over HTTPS from github.com / githubusercontent.com;
 *  - the APK must be this app (same package name) with a higher version code;
 *  - it must be signed with the same key as the installed app (Android enforces this too);
 *  - if the release publishes a SHA-256 (APK name + ".sha256", or SHA256SUMS), it must match.
 * Android's installer always asks the user to confirm.
 */
class GithubAppUpdater(context: Context) : AppUpdater {
    private val app = context.applicationContext
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state

    private val apkFile: File get() = File(File(app.cacheDir, "updates").apply { mkdirs() }, "BluePulse-update.apk")

    override suspend fun check() {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        _state.value = orGoBackTo(UpdateState.Idle) {
            runCatching { fetchLatest() }.fold(
                onSuccess = { release ->
                    when {
                        VersionCompare.isNewer(release.version, BuildConfig.VERSION_NAME) -> UpdateState.Available(release)
                        else -> UpdateState.UpToDate(BuildConfig.VERSION_NAME)
                    }
                },
                onFailure = { UpdateState.Failed(friendly(it, "Couldn't check for updates")) }
            )
        }
    }

    private fun fetchLatest(): ReleaseInfo {
        val json = JSONObject(httpGetText("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"))
        val assets = json.optJSONArray("assets") ?: JSONArray()
        val list = (0 until assets.length()).map { assets.getJSONObject(it) }
        // CI's "-test" / debug APKs are signed with a throwaway key, so they could never install
        // over a release; skip them. Prefer the plain APK over a store-flavored one.
        val apk = list.filter {
            val n = it.optString("name").lowercase()
            n.endsWith(".apk") && "-test" !in n && "debug" !in n
        }
            .sortedBy { a -> if ("store" in a.optString("name").lowercase()) 1 else 0 }
            .firstOrNull() ?: throw NoApkException(noApkMessage(list.map { it.optString("name") }))
        val apkName = apk.getString("name")
        val sha256 = list.firstOrNull { it.optString("name").equals("$apkName.sha256", ignoreCase = true) }
            ?.let { parseChecksum(httpGetText(it.getString("browser_download_url")), apkName) }
            ?: list.firstOrNull { it.optString("name").equals("SHA256SUMS", ignoreCase = true) || it.optString("name").equals("SHA256SUMS.txt", ignoreCase = true) }
                ?.let { parseChecksum(httpGetText(it.getString("browser_download_url")), apkName) }
        val tag = json.optString("tag_name")
        return ReleaseInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            title = json.optString("name").ifBlank { tag },
            notes = json.optString("body"),
            pageUrl = json.optString("html_url"),
            apkUrl = apk.getString("browser_download_url"),
            apkName = apkName,
            apkSizeBytes = apk.optLong("size"),
            sha256 = sha256
        )
    }

    override suspend fun download() {
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release ?: return
            is UpdateState.ReadyToInstall -> s.release
            else -> return
        }
        _state.value = UpdateState.Downloading(release, 0f)
        val result = orGoBackTo(UpdateState.Available(release)) {
            runCatching {
                downloadTo(release, apkFile)
                verify(release, apkFile)
                UpdateState.ReadyToInstall(release)
            }.getOrElse {
                apkFile.delete()
                UpdateState.Failed(friendly(it, "Download failed"), release)
            }
        }
        // Updates may have been turned off meanwhile (see reset).
        if (_state.value is UpdateState.Downloading) _state.value = result else apkFile.delete()
    }

    /**
     * Runs [work] on a background thread. This updater outlives the screen that asked, so if the screen is
     * closed halfway the state goes back to [state]; otherwise it would say "downloading" until a restart.
     */
    private suspend fun orGoBackTo(state: UpdateState, work: () -> UpdateState): UpdateState =
        try {
            withContext(Dispatchers.IO) { work() }
        } catch (e: CancellationException) {
            _state.value = state
            throw e
        }

    private fun downloadTo(release: ReleaseInfo, out: File) {
        val conn = open(release.apkUrl)
        try {
            if (conn.responseCode != 200) throw IOException("Server answered ${conn.responseCode}.")
            checkHost(conn.url) // after redirects
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes.takeIf { it > 0 }
            if ((total ?: 0) > MAX_APK_BYTES) throw IOException("The download is unexpectedly large.")
            var done = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done > MAX_APK_BYTES) throw IOException("The download is unexpectedly large.")
                        if (done - lastReport > 256 * 1024) {
                            lastReport = done
                            if (_state.value !is UpdateState.Downloading) throw IOException("Updates were turned off.")
                            _state.value = UpdateState.Downloading(release, total?.let { done.toFloat() / it })
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun verify(release: ReleaseInfo, file: File) {
        release.sha256?.let { expected ->
            val actual = sha256(file)
            if (!actual.equals(expected, ignoreCase = true)) throw SecurityException("The download is corrupted (checksum mismatch).")
        }
        val pm = app.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive: PackageInfo = pm.getPackageArchiveInfo(file.path, flags)
            ?: throw SecurityException("The download isn't a valid Android app.")
        if (archive.packageName != app.packageName) throw SecurityException("The download is a different app (${archive.packageName}).")
        val installed = pm.getPackageInfo(app.packageName, flags)
        if (versionCode(archive) <= versionCode(installed)) throw SecurityException("The download isn't newer than the installed version.")
        val newCerts = certDigests(archive)
        val oldCerts = certDigests(installed)
        // If Android can't read the archive's certificates we still rely on the installer, which
        // refuses an update signed by a different key.
        if (newCerts.isNotEmpty() && oldCerts.isNotEmpty() && newCerts != oldCerts) {
            throw SecurityException(
                "The update is signed with a different key than this copy of Blue Pulse, so Android won't install it over this one."
            )
        }
    }

    override suspend fun install() {
        val release = when (val st = _state.value) {
            is UpdateState.ReadyToInstall -> st.release
            is UpdateState.NeedsPermission -> st.release
            else -> return
        }
        val file = apkFile
        if (!file.exists()) {
            _state.value = UpdateState.Failed("The downloaded file is gone. Download it again.", release)
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
            // One-time permission: "Install unknown apps" for Blue Pulse.
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(intent) }
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        _state.value = UpdateState.Installing(release)
        // Copying the APK into the installer takes a while, too long for the screen's own thread.
        withContext(Dispatchers.IO + NonCancellable) { startInstall(release, file) }
    }

    private fun startInstall(release: ReleaseInfo, file: File) {
        val installer = app.packageManager.packageInstaller
        var sessionId = -1
        runCatching {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            sessionId = id
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val callback = PendingIntent.getBroadcast(
                    app, id,
                    Intent(app, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION),
                    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                )
                session.commit(callback.intentSender)
            }
        }.onFailure {
            if (sessionId != -1) runCatching { installer.abandonSession(sessionId) }
            _state.value = UpdateState.Failed(friendly(it, "Couldn't start the install"), release)
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        val release = (_state.value as? UpdateState.Installing)?.release
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Idle.also { apkFile.delete() }
            PackageInstaller.STATUS_FAILURE_ABORTED -> release?.let { UpdateState.ReadyToInstall(it) } ?: UpdateState.Idle
            else -> UpdateState.Failed("Android didn't install the update${message?.let { ": $it" } ?: "."}", release)
        }
    }

    override fun reset() {
        apkFile.delete()
        _state.value = UpdateState.Idle
    }

    // ---------------------------------------------------------------- helpers

    private fun open(url: String): HttpURLConnection {
        val u = URL(url)
        checkHost(u)
        return (u.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
            setRequestProperty("User-Agent", "BluePulse-Android-Updater")
        }
    }

    private fun httpGetText(url: String): String {
        val conn = open(url)
        try {
            when (conn.responseCode) {
                200 -> Unit
                404 -> throw IOException("No release has been published yet.")
                403, 429 -> throw IOException("GitHub is limiting requests right now. Try again later.")
                else -> throw IOException("Server answered ${conn.responseCode}.")
            }
            checkHost(conn.url)
            return conn.inputStream.bufferedReader().use { it.readText().take(1_000_000) }
        } finally {
            conn.disconnect()
        }
    }

    private fun checkHost(url: URL) {
        val host = url.host.lowercase()
        val ok = url.protocol == "https" &&
            (host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com"))
        if (!ok) throw SecurityException("Refusing to download from $host.")
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun versionCode(p: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun certDigests(p: PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28) {
            val info = p.signingInfo ?: return emptySet()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            p.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return certs.map { md.digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    private fun friendly(t: Throwable, prefix: String): String = when (t) {
        is NoApkException -> t.message.orEmpty()
        is SecurityException -> t.message ?: "$prefix: the file failed a safety check."
        is java.net.UnknownHostException -> "$prefix: no internet connection."
        is java.net.SocketTimeoutException -> "$prefix: the server took too long."
        else -> t.message?.let { "$prefix: $it" } ?: "$prefix."
    }

    private class NoApkException(message: String) : Exception(message)

    companion object {
        private const val MAX_APK_BYTES = 150L * 1024 * 1024

        /** Says why a release whose files are [assetNames] has no APK the updater can use. */
        fun noApkMessage(assetNames: List<String>): String =
            if (assetNames.any { it.endsWith(".apk", ignoreCase = true) })
                "The latest release only has a test build for Android, which can't be installed as an update."
            else "The latest release has no Android APK attached."

        /** Finds the SHA-256 for [apkName] in a ".sha256" file or a SHA256SUMS list. */
        fun parseChecksum(text: String, apkName: String): String? {
            val hex = Regex("\\b[0-9a-fA-F]{64}\\b")
            val lines = text.lines().filter { it.isNotBlank() }
            // sha256sum lines are "<hash>  <name>" (or "<hash> *<name>" in binary mode).
            val line = lines.firstOrNull { l ->
                l.trim().split(Regex("\\s+")).lastOrNull()?.removePrefix("*") == apkName
            } ?: lines.singleOrNull() ?: return null
            return hex.find(line)?.value?.lowercase()
        }
    }
}
