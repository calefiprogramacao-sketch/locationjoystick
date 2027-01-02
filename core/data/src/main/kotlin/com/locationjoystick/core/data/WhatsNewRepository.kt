package com.locationjoystick.core.data

import android.content.Context
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.LocaleContextWrapper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** A user-facing entry in the shared, versioned changelog. */
data class WhatsNewEntry(
    val category: String,
    val scope: String,
    val summary: String,
)

/** One fork build's localized changelog entries from `mod/builds.json`. */
data class ModBuildNotes(
    val build: Int,
    val entries: List<WhatsNewEntry>,
)

/** Reads the same authored JSON used to generate the wiki, packaged for offline use. */
@Singleton
class WhatsNewRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        suspend fun fetchEntries(version: String): List<WhatsNewEntry>? =
            withContext(Dispatchers.IO) {
                runCatching {
                    context.assets
                        .open(AppConstants.WhatsNewConstants.assetFileName(version))
                        .bufferedReader()
                        .use { parseWhatsNewEntries(it.readText()) }
                }.getOrNull()
            }

        suspend fun fetchModBuilds(portuguese: Boolean? = null): List<ModBuildNotes>? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val usePortuguese = portuguese ?: LocaleContextWrapper.isPortuguese(context)
                    context.assets
                        .open(AppConstants.WhatsNewConstants.MOD_BUILDS_ASSET)
                        .bufferedReader()
                        .use { parseModBuildNotes(it.readText(), usePortuguese) }
                }.getOrNull()
            }
    }

fun parseWhatsNewEntries(body: String): List<WhatsNewEntry>? =
    runCatching {
        val entries = JSONObject(body).getJSONArray("entries")
        List(entries.length()) { i ->
            val entry = entries.getJSONObject(i)
            WhatsNewEntry(entry.getString("category"), entry.getString("scope"), entry.getString("summary"))
        }.takeIf { it.isNotEmpty() }
    }.getOrNull()

/**
 * Parses `mod/builds.json` into builds ordered newest first, picking `_pt` fields when [portuguese]
 * is true and English otherwise. Returns null on malformed JSON or when no non-empty builds exist.
 */
fun parseModBuildNotes(
    body: String,
    portuguese: Boolean = false,
): List<ModBuildNotes>? =
    runCatching {
        val builds = JSONObject(body).getJSONArray("builds")
        (0 until builds.length())
            .mapNotNull { i ->
                val buildObj = builds.getJSONObject(i)
                val build = buildObj.getInt("build")
                if (build <= 0) return@mapNotNull null
                val entriesArray = buildObj.getJSONArray("entries")
                val entries =
                    List(entriesArray.length()) { j ->
                        val entry = entriesArray.getJSONObject(j)
                        val scope =
                            if (portuguese) {
                                entry.optString("scope_pt").ifBlank { entry.getString("scope") }
                            } else {
                                entry.getString("scope")
                            }
                        val summary =
                            if (portuguese) {
                                entry.optString("summary_pt").ifBlank { entry.getString("summary") }
                            } else {
                                entry.getString("summary")
                            }
                        WhatsNewEntry(entry.getString("category"), scope, summary)
                    }
                entries.takeIf { it.isNotEmpty() }?.let { ModBuildNotes(build, it) }
            }.sortedByDescending { it.build }
            .takeIf { it.isNotEmpty() }
    }.getOrNull()
