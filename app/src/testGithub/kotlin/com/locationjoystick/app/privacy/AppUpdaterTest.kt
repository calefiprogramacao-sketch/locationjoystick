package com.locationjoystick.app.privacy

import com.locationjoystick.core.common.constants.AppConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AppUpdaterTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun release(vararg urls: String) =
        """{"tag_name":"v1.2.3","assets":[${urls.joinToString(",") { """{"browser_download_url":"$it"}""" }}]}"""

    @Test
    fun `picks the apk asset and strips the tag prefix`() {
        val json =
            release("https://github.com/a/b/releases/download/v1.2.3/notes.txt", "https://github.com/a/b/releases/download/v1.2.3/app.apk")
        assertEquals(ReleaseApk("1.2.3", "https://github.com/a/b/releases/download/v1.2.3/app.apk"), parseLatestRelease(json))
    }

    @Test
    fun `release without an apk or with a plain http apk is rejected`() {
        assertNull(parseLatestRelease(release("https://github.com/a/b/notes.txt")))
        assertNull(parseLatestRelease(release("http://github.com/a/b/app.apk")))
        assertNull(parseLatestRelease("not json"))
    }

    @Test
    fun `newer versions are the published releases above the installed one, newest first`() {
        val json =
            """[{"tag_name":"v1.3.0","prerelease":false},{"tag_name":"v1.4.0","prerelease":false},""" +
                """{"tag_name":"v1.5.0-beta","prerelease":true},{"tag_name":"v1.2.1","prerelease":false},{"tag_name":"v1.10.0"}]"""
        assertEquals(listOf("1.10.0", "1.4.0", "1.3.0"), parseNewerVersions(json, "1.2.1"))
        assertEquals(emptyList<String>(), parseNewerVersions("not json", "1.2.1"))
    }

    @Test
    fun `newer fork builds of one version are ordered by build number`() {
        val json = """[{"tag_name":"v1.9.0-mod-ddf-v9"},{"tag_name":"v1.9.0-mod-ddf-v16"},{"tag_name":"v1.9.0-mod-ddf-v15"}]"""
        assertEquals(listOf("1.9.0-mod-ddf-v16", "1.9.0-mod-ddf-v15"), parseNewerVersions(json, "1.9.0_MOD_by_DDF_v14"))
    }

    private fun signedApk(packageId: String): Pair<File, String> {
        val unsigned = tmp.newFile()
        ZipOutputStream(unsigned.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("AndroidManifest.xml"))
            z.write("x".toByteArray())
            z.closeEntry()
        }
        val out = tmp.newFile()
        val (key, cert) = createSigningKey(packageId)
        signApk(unsigned, out, key, cert)
        return out to certDigest(cert.encoded)
    }

    @Test
    fun `accepts only an apk signed by the expected signer`() {
        val (apk, digest) = signedApk("com.xq7.notes")
        val (_, other) = signedApk("com.xq7.other")
        assertTrue(isSignedBy(apk, setOf(digest)))
        assertFalse(isSignedBy(apk, setOf(other)))
        assertFalse(isSignedBy(apk, emptySet()))
    }

    @Test
    fun `unsigned file is rejected`() {
        assertFalse(isSignedBy(tmp.newFile().apply { writeText("not an apk") }, setOf("ab")))
    }

    private val releasesUrl = AppConstants.UpdateCheckConstants.GITHUB_RELEASES_URL
    private val buildsUrl = AppConstants.WhatsNewConstants.modBuildsUrl("1.9.0-mod-ddf-v17")
    private val builds =
        listOf(18, 17, 16, 14).joinToString(",", """{"builds":[""", "]}") {
            """{"build":$it,"entries":[{"category":"feat","scope":"Home","scope_pt":"Início","summary":"b$it","summary_pt":"pt$it"}]}"""
        }

    private fun notes(
        installed: String,
        portuguese: Boolean = false,
        vararg pages: Pair<String, String>,
    ) = newerNotes(installed, portuguese, mapOf(*pages)::get).map { it.version to it.entries.single().summary }

    @Test
    fun `lists each fork build after the installed one, up to the newest release`() {
        val pages = arrayOf(releasesUrl to """[{"tag_name":"v1.9.0-mod-ddf-v16"},{"tag_name":"v1.9.0-mod-ddf-v17"}]""", buildsUrl to builds)
        assertEquals(listOf("17" to "b17", "16" to "b16"), notes("1.9.0_MOD_by_DDF_v14", pages = pages))
        assertEquals(listOf("17" to "pt17"), notes("1.9.0_MOD_by_DDF_v16", portuguese = true, pages = pages))
        assertEquals(listOf("17", "16", "14"), notes("1.9.0", pages = pages).map { it.first })
        assertEquals(emptyList<Any>(), notes("1.9.0_MOD_by_DDF_v17", pages = pages))
    }

    @Test
    fun `missing or broken fork notes leave the website notes in place`() {
        val releases = releasesUrl to """[{"tag_name":"v1.10.0-mod-ddf-v18"}]"""
        val website =
            AppConstants.WhatsNewConstants.websiteUrl("1.10.0") to
                """{"entries":[{"category":"feat","scope":"Map","summary":"website"}]}"""
        val broken = AppConstants.WhatsNewConstants.modBuildsUrl("1.10.0-mod-ddf-v18") to "not json"
        val expected = listOf("1.10.0-mod-ddf-v18" to "website")
        assertEquals(expected, notes("1.9.0_MOD_by_DDF_v17", pages = arrayOf(releases, website)))
        assertEquals(expected, notes("1.9.0_MOD_by_DDF_v17", pages = arrayOf(releases, website, broken)))
        assertEquals(emptyList<Any>(), notes("1.9.0_MOD_by_DDF_v17"))
    }
}
