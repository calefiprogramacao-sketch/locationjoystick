package com.locationjoystick.app.privacy

import android.content.Context
import android.content.pm.PackageManager
import com.android.apksig.ApkVerifier
import com.android.apksig.apk.ApkFormatException
import com.locationjoystick.app.BuildConfig
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.di.IoDispatcher
import com.locationjoystick.core.common.util.LocaleContextWrapper
import com.locationjoystick.core.common.util.installedVersionName
import com.locationjoystick.core.common.util.isNewerVersion
import com.locationjoystick.core.common.util.modBuildNumber
import com.locationjoystick.core.data.WhatsNewEntry
import com.locationjoystick.core.data.parseModBuildNotes
import com.locationjoystick.core.data.parseWhatsNewEntries
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_NOTES_VERSIONS = 10

data class ReleaseApk(
    val version: String,
    val url: String,
)

sealed interface UpdatePrepareResult {
    data object UpToDate : UpdatePrepareResult

    data class Ready(
        val apk: File,
    ) : UpdatePrepareResult

    data class Failed(
        val reason: String,
    ) : UpdatePrepareResult
}

/** Reads GitHub's latest-release JSON. The release workflow attaches one APK. */
fun parseLatestRelease(json: String): ReleaseApk? =
    runCatching {
        val release = JSONObject(json)
        val assets = release.getJSONArray("assets")
        val url =
            (0 until assets.length())
                .map { assets.getJSONObject(it).getString("browser_download_url") }
                .firstOrNull { it.startsWith("https://") && it.endsWith(".apk") } ?: return null
        ReleaseApk(release.getString("tag_name").removePrefix("v"), url)
    }.getOrNull()

/** Published releases newer than [current], newest first. A pre-release is skipped, as the update check skips it. */
fun parseNewerVersions(
    json: String,
    current: String,
): List<String> =
    runCatching {
        val releases = JSONArray(json)
        (0 until releases.length())
            .map { releases.getJSONObject(it) }
            .filterNot { it.optBoolean("prerelease") || it.optBoolean("draft") }
            .map { it.getString("tag_name").removePrefix("v") }
            .filter { isNewerVersion(it, current) }
            .sortedWith { a, b ->
                if (isNewerVersion(a, b)) {
                    -1
                } else if (isNewerVersion(b, a)) {
                    1
                } else {
                    0
                }
            }
    }.getOrDefault(emptyList())

data class VersionNotes(
    val version: String,
    val entries: List<WhatsNewEntry>,
)

/** Notes of every release newer than [installed]. [fetch] returns null for a page it cannot read, which skips only that page. */
internal fun newerNotes(
    installed: String,
    portuguese: Boolean,
    fetch: (url: String) -> String?,
): List<VersionNotes> {
    val releases = fetch(AppConstants.UpdateCheckConstants.GITHUB_RELEASES_URL) ?: return emptyList()
    val newer = parseNewerVersions(releases, installed)
    // shortcut: one fetch per version, capped; publish a single index JSON if users skip many releases.
    val websiteNotes =
        newer
            // Fork builds of the installed version have no notes of their own on the website.
            .filterNot { it.substringBefore("-") == AppConstants.AppInfo.VERSION_NAME }
            .distinctBy(AppConstants.WhatsNewConstants::websiteUrl)
            .take(MAX_NOTES_VERSIONS)
            .mapNotNull { version ->
                fetch(AppConstants.WhatsNewConstants.websiteUrl(version))
                    ?.let(::parseWhatsNewEntries)
                    ?.let { VersionNotes(version, it) }
            }
    return newerBuildNotes(newer.firstOrNull(), installed, portuguese, fetch) + websiteNotes
}

/** The fork's notes up to [newest]. Its file lists every build, so the copy at the newest release covers them all. */
private fun newerBuildNotes(
    newest: String?,
    installed: String,
    portuguese: Boolean,
    fetch: (url: String) -> String?,
): List<VersionNotes> {
    val newestBuild = newest?.let(::modBuildNumber) ?: return emptyList()
    val installedBuild = modBuildNumber(installed) ?: 0
    return fetch(AppConstants.WhatsNewConstants.modBuildsUrl(newest))
        ?.let { parseModBuildNotes(it, portuguese) }
        .orEmpty()
        .filter { it.build in installedBuild + 1..newestBuild }
        .map { VersionNotes(it.build.toString(), it.entries) }
}

/** True only when every signer of [apk] is in [expected], so a tampered or foreign APK never installs. */
fun isSignedBy(
    apk: File,
    expected: Set<String>,
): Boolean {
    if (expected.isEmpty()) return false
    val result =
        try {
            ApkVerifier
                .Builder(apk)
                .setMinCheckedPlatformVersion(28)
                .build()
                .verify()
        } catch (e: ApkFormatException) {
            return false
        } catch (e: IOException) {
            return false
        }
    return result.isVerified && result.signerCertificates.map { certDigest(it.encoded) }.toSet() == expected
}

fun installedSignerDigests(context: Context): Set<String> =
    context.packageManager
        .getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        .signingInfo
        ?.apkContentsSigners
        ?.map { certDigest(it.toByteArray()) }
        ?.toSet()
        .orEmpty()

/** Downloads the latest GitHub release and, inside a copy, rewrites it into that copy. See docs/features/privacy-mode.md. */
@Singleton
class AppUpdater
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: CloneStore,
        @IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) {
        // A copy keeps the original application ID in BuildConfig.
        private val isCopy get() = context.packageName != BuildConfig.APPLICATION_ID

        suspend fun prepare(): UpdatePrepareResult =
            withContext(dispatcher) {
                try {
                    prepareBlocking()
                } catch (e: IOException) {
                    UpdatePrepareResult.Failed(e.message ?: "network error")
                } catch (e: GeneralSecurityException) {
                    UpdatePrepareResult.Failed(e.message ?: "signing error")
                } catch (e: ApkFormatException) {
                    UpdatePrepareResult.Failed(e.message ?: "apk format error")
                } catch (e: RuntimeException) {
                    UpdatePrepareResult.Failed(e.message ?: "update error")
                } catch (e: OutOfMemoryError) {
                    UpdatePrepareResult.Failed(e.message ?: "out of memory")
                }
            }

        /** Release notes of the newer releases. Empty when offline: the notes are optional. */
        suspend fun newerNotes(): List<VersionNotes> =
            withContext(dispatcher) {
                newerNotes(installedVersionName(context), LocaleContextWrapper.isPortuguese(context)) { url ->
                    try {
                        open(url).inputStream.use { it.readBytes() }.decodeToString()
                    } catch (e: IOException) {
                        null
                    }
                }
            }

        private fun prepareBlocking(): UpdatePrepareResult {
            val body = open(AppConstants.UpdateCheckConstants.GITHUB_API_URL).inputStream.use { it.readBytes() }
            val release = parseLatestRelease(body.decodeToString()) ?: return UpdatePrepareResult.Failed("no APK in the latest release")
            if (!isNewerVersion(release.version, installedVersionName(context))) return UpdatePrepareResult.UpToDate
            if (isCopy && store.origin().isEmpty()) importEmbeddedPayload()
            val download = File(File(context.cacheDir, "privacy-clone").apply { mkdirs() }, "download.apk")
            try {
                open(release.url).inputStream.use { input -> download.outputStream().use { input.copyTo(it) } }
                return installable(download, isCopy)
            } finally {
                download.delete()
            }
        }

        // A copy signs the result itself, so Android cannot catch a foreign download. It trusts the fork's release
        // key and not its stored origin: a copy made by the upstream app carries the upstream key.
        private fun trustedSigners(isCopy: Boolean): Set<String> =
            if (isCopy) setOf(AppConstants.UpdateCheckConstants.RELEASE_SIGNER_SHA256) else installedSignerDigests(context)

        /** Checks the signers of [download] and, in a copy, rewrites it into that copy. */
        internal fun installable(
            download: File,
            isCopy: Boolean,
            expected: Set<String> = trustedSigners(isCopy),
        ): UpdatePrepareResult {
            if (!isSignedBy(download, expected)) return UpdatePrepareResult.Failed("the download is not signed by this app's publisher")
            // CloneInstaller deletes clone.apk at each terminal install status.
            val dir = File(context.cacheDir, "privacy-clone").apply { mkdirs() }
            val apk = File(dir, "clone.apk")
            if (!isCopy) {
                check(download.renameTo(apk)) { "cannot replace clone.apk" }
                return UpdatePrepareResult.Ready(apk)
            }
            val record = store.read() ?: return UpdatePrepareResult.Failed("this copy has no update key")
            val signer = store.loadSigner() ?: return UpdatePrepareResult.Failed("this copy has no update key")
            val unsigned = File(dir, "clone-unsigned.apk")
            try {
                rewriteApk(download, BuildConfig.APPLICATION_ID, record, unsigned)
                signApk(unsigned, apk, signer.first, signer.second)
            } finally {
                unsigned.delete()
            }
            return UpdatePrepareResult.Ready(apk)
        }

        // The copy's own rewrite omits the payload, so the key leaves the APK at the first self-update.
        private fun importEmbeddedPayload() {
            val bytes =
                try {
                    context.assets.open(PAYLOAD_ASSET).use { it.readBytes() }
                } catch (e: IOException) {
                    return
                }
            store.importPayload(bytes)
        }

        private fun open(url: String): HttpURLConnection {
            val connection =
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = AppConstants.UpdateCheckConstants.CONNECT_TIMEOUT_MS
                    readTimeout = AppConstants.UpdateCheckConstants.READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", AppConstants.UpdateCheckConstants.userAgent())
                }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return connection
        }
    }
