package com.locationjoystick.core.common.util

// Matches the release tag ("1.9.0-mod-ddf-v14") and the installed version name ("1.9.0_MOD_by_DDF_v14").
private val MOD_NUMBER = Regex("[-_]mod[-_].*v(\\d+)$", RegexOption.IGNORE_CASE)

/**
 * True when [latest] is a strictly newer dotted version than [current]. Both are compared after
 * stripping a leading "v" (GitHub tag format) and any "-" or "_" suffix. Missing segments
 * count as 0; a non-numeric segment makes the comparison report false. The fork ships many builds of one
 * dotted version, so its build number decides between equal versions. A version without one counts as 0.
 */
fun isNewerVersion(
    latest: String,
    current: String,
): Boolean {
    val latestParts = versionParts(latest) ?: return false
    val currentParts = versionParts(current) ?: return false
    for (i in 0 until maxOf(latestParts.size, currentParts.size)) {
        val l = latestParts.getOrElse(i) { 0 }
        val c = currentParts.getOrElse(i) { 0 }
        if (l != c) return l > c
    }
    return (modBuildNumber(latest) ?: 0) > (modBuildNumber(current) ?: 0)
}

/** Short form for a small label: "v14" for a fork build, "v1.9.0" for any other. */
fun shortVersionLabel(version: String): String = "v${modBuildNumber(version) ?: version}"

/** Extracts the fork build number (e.g. 17 from "1.9.0_MOD_by_DDF_v17" or "1.9.0-mod-ddf-v17"), or null if none. */
fun modBuildNumber(version: String): Int? =
    MOD_NUMBER
        .find(version)
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull()

private fun versionParts(version: String): List<Int>? =
    version
        .removePrefix("v")
        .substringBefore("-")
        .substringBefore("_")
        .split(".")
        .map { it.toIntOrNull() ?: return null }
