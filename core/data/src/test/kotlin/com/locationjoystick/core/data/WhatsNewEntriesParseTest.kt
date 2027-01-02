package com.locationjoystick.core.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WhatsNewEntriesParseTest {
    @Test
    fun `parses an entries array`() {
        val body =
            """{"entries":[
                {"category":"feat","scope":"General","summary":"First"},
                {"category":"fix","scope":"General","summary":"Second"}
            ]}"""
        assertEquals(
            listOf(WhatsNewEntry("feat", "General", "First"), WhatsNewEntry("fix", "General", "Second")),
            parseWhatsNewEntries(body),
        )
    }

    @Test
    fun `empty entries is missing`() {
        assertNull(parseWhatsNewEntries("""{"version":"0.20.16","entries":[]}"""))
    }

    @Test
    fun `invalid json is missing`() {
        assertNull(parseWhatsNewEntries("not-json"))
    }

    @Test
    fun `newest wiki changelog file has entries`() {
        val dir = changelogDir()
        // Newest, not VERSION_NAME: a tagged version's JSON is frozen, so the next release's file lands before the bump.
        val newest =
            dir
                .listFiles { f -> f.extension == "json" }!!
                .maxWith(compareBy({ v(it, 0) }, { v(it, 1) }, { v(it, 2) }))
        val highlights = parseWhatsNewEntries(newest.readText())
        assertTrue("no entries in ${newest.name}", !highlights.isNullOrEmpty())
    }

    @Test
    fun `parseModBuildNotes orders newest build first regardless of input order`() {
        val body =
            """{"builds":[
                {"build":14,"entries":[{"category":"feat","scope":"Settings","scope_pt":"Configurações","summary":"s14","summary_pt":"p14"}]},
                {"build":17,"entries":[{"category":"feat","scope":"Overlays","scope_pt":"Sobreposições","summary":"s17","summary_pt":"p17"}]},
                {"build":16,"entries":[{"category":"fix","scope":"Home","scope_pt":"Início","summary":"s16","summary_pt":"p16"}]}
            ]}"""
        val parsed = parseModBuildNotes(body, portuguese = false)
        assertEquals(listOf(17, 16, 14), parsed?.map { it.build })
    }

    @Test
    fun `parseModBuildNotes picks Portuguese or English fields and falls back if Portuguese is blank`() {
        val body =
            """{"builds":[
                {"build":17,"entries":[
                    {"category":"feat","scope":"Overlays","scope_pt":"Sobreposições","summary":"English","summary_pt":"Português"},
                    {"category":"fix","scope":"Home","summary":"Fallback"}
                ]}
            ]}"""
        val en = parseModBuildNotes(body, portuguese = false)!!.single().entries
        assertEquals(
            listOf(
                WhatsNewEntry("feat", "Overlays", "English"),
                WhatsNewEntry("fix", "Home", "Fallback"),
            ),
            en,
        )
        val pt = parseModBuildNotes(body, portuguese = true)!!.single().entries
        assertEquals(
            listOf(
                WhatsNewEntry("feat", "Sobreposições", "Português"),
                WhatsNewEntry("fix", "Home", "Fallback"),
            ),
            pt,
        )
    }

    @Test
    fun `parseModBuildNotes returns null on malformed or empty input without crashing`() {
        assertNull(parseModBuildNotes("not json"))
        assertNull(parseModBuildNotes("{}"))
        assertNull(parseModBuildNotes("""{"builds":[]}"""))
        assertNull(parseModBuildNotes("""{"builds":[{"build":17,"entries":[]}]}"""))
        assertNull(parseModBuildNotes("""{"builds":[{"build":"abc","entries":[{"category":"feat","scope":"A","summary":"B"}]}]}"""))
        assertNull(parseModBuildNotes("""{"builds":[{"build":0,"entries":[{"category":"feat","scope":"A","summary":"B"}]}]}"""))
    }

    @Test
    fun `real mod builds json parses, is strictly newest first, and has both languages in every entry`() {
        val file = File(changelogDir(), "mod/builds.json")
        assertTrue("missing ${file.path}", file.isFile)
        val rawText = file.readText()

        val rawBuilds = JSONObject(rawText).getJSONArray("builds")
        assertTrue("builds.json has no builds", rawBuilds.length() > 0)
        val buildNumbers = mutableListOf<Int>()
        for (i in 0 until rawBuilds.length()) {
            val buildObj = rawBuilds.getJSONObject(i)
            val buildNumber = buildObj.getInt("build")
            assertTrue("build number must be positive: $buildNumber", buildNumber > 0)
            buildNumbers += buildNumber
            val entries = buildObj.getJSONArray("entries")
            assertTrue("build $buildNumber has no entries", entries.length() > 0)
            for (j in 0 until entries.length()) {
                val entry = entries.getJSONObject(j)
                assertTrue(entry.getString("category") in setOf("feat", "fix"))
                assertFalse("blank scope in build $buildNumber", entry.getString("scope").isBlank())
                assertFalse("blank scope_pt in build $buildNumber", entry.getString("scope_pt").isBlank())
                assertFalse("blank summary in build $buildNumber", entry.getString("summary").isBlank())
                assertFalse("blank summary_pt in build $buildNumber", entry.getString("summary_pt").isBlank())
            }
        }
        assertTrue(
            "builds must be strictly newest first: $buildNumbers",
            buildNumbers.zipWithNext().all { (newer, older) -> newer > older },
        )

        val en = parseModBuildNotes(rawText, portuguese = false)
        val pt = parseModBuildNotes(rawText, portuguese = true)
        assertNotNull(en)
        assertNotNull(pt)
        assertEquals(buildNumbers, en!!.map { it.build })
        assertEquals(buildNumbers, pt!!.map { it.build })
    }

    private fun changelogDir(): File =
        listOf(File("docs/wiki/changelog"), File("../../docs/wiki/changelog"))
            .firstOrNull { it.isDirectory }
            .also { assertTrue("missing docs/wiki/changelog", it != null) }!!

    private fun v(
        file: File,
        index: Int,
    ) = file.nameWithoutExtension.split(".")[index].toInt()
}
