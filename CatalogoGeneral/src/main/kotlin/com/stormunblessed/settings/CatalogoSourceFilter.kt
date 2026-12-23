package com.stormunblessed.settings

import android.content.SharedPreferences
import java.text.Normalizer
import java.util.Locale

/**
 * Source filter shared by the catalog providers (CatalogoInfantil,
 * CatalogoNetflix, CatalogoHboMax, CatalogoGeneral).
 *
 * Storage is a blacklist, so the default state (no stored names) means
 * "everything allowed": every installed provider can be used to find links.
 * There are two additive levels:
 *
 *  - global ([GLOBAL_KEY]): the provider is blocked in every catalog.
 *  - own ([ownKey]): the provider is blocked only in this catalog.
 *
 * The effective list is the union of both, so a global block cannot be undone
 * from a single catalog; a catalog can only add blocks. This keeps the state
 * unambiguous when settings are edited from different providers.
 *
 * All catalog plugins use the same preferences file ([PREFS_NAME]) so the
 * global level is actually common. Values are read from [SharedPreferences] on
 * every query (an in-memory read), so a change made from one catalog's panel is
 * picked up immediately by the other installed catalogs.
 */
class CatalogoSourceFilter(
    private val prefs: SharedPreferences,
    val catalogKey: String,
) {
    companion object {
        /** Preferences file shared by every catalog plugin. */
        const val PREFS_NAME = "CatalogoSourceFilter"

        /** Catalog ids; must match the [catalogKey] passed by each plugin. */
        const val KEY_INFANTIL = "infantil"
        const val KEY_NETFLIX = "netflix"
        const val KEY_HBOMAX = "hbomax"
        const val KEY_GENERAL = "general"

        /** Providers blocked in every catalog. */
        const val GLOBAL_KEY = "blocked_global"

        private const val OWN_PREFIX = "blocked_"
        private const val VIP_SERVERS_PREFIX = "vip_servers_"
        private const val PROBE_SERVERS_PREFIX = "probe_servers_"

        /** Default priority (VIP) servers that win over OKRu when audio is valid Latino. */
        val DEFAULT_VIP_SERVERS = listOf("vidara", "voe")

        /** Default servers that must pass the live-signal probe before beating OKRu Pass 1. */
        val DEFAULT_PROBE_SERVERS = listOf(
            "dood",
            "ds2play",
            "d000d",
            "d0000d",
            "myvidplay",
            "doply",
            "vidply",
        )

        private val combiningMarksRegex = Regex("""\p{InCombiningDiacriticalMarks}+""")
        private val tokenCleanSepRegex = Regex("""[_\-\[\]():/|.]+""")
        private val multiSpaceRegex = Regex("""\s+""")

        private fun ownKeyFor(catalogKey: String) = OWN_PREFIX + catalogKey
        private fun vipServersKeyFor(catalogKey: String) = VIP_SERVERS_PREFIX + catalogKey
        private fun probeServersKeyFor(catalogKey: String) = PROBE_SERVERS_PREFIX + catalogKey

        fun normalizeServerToken(raw: String): String {
            val stripped = combiningMarksRegex.replace(
                Normalizer.normalize(raw, Normalizer.Form.NFD),
                "",
            )
            return stripped
                .lowercase(Locale.US)
                .replace(tokenCleanSepRegex, " ")
                .replace(multiSpaceRegex, " ")
                .trim()
        }

        fun parseServerList(raw: String): List<String> {
            return raw.split(',', ';', '\n')
                .map { normalizeServerToken(it) }
                .filter { it.length >= 2 }
                .distinct()
        }
    }

    private fun readSet(key: String): Set<String> =
        prefs.getStringSet(key, null)?.toSet() ?: emptySet()

    private fun writeSet(key: String, names: Set<String>) {
        // A copy is stored: SharedPreferences keeps a reference to the set.
        prefs.edit().putStringSet(key, names.toSet()).apply()
    }

    /** Providers blocked in every catalog. */
    fun globalBlocked(): Set<String> = readSet(GLOBAL_KEY)

    /** Providers blocked only in this catalog. */
    fun ownBlocked(): Set<String> = readSet(ownKeyFor(catalogKey))

    /** Union of both levels: what is actually excluded. */
    fun effectiveBlocked(): Set<String> = globalBlocked() + ownBlocked()

    /** True unless the provider is blocked in this catalog (globally or locally). */
    fun isAllowed(apiName: String?): Boolean =
        apiName == null || apiName !in effectiveBlocked()

    fun isGloballyBlocked(apiName: String): Boolean = apiName in globalBlocked()

    /** Current blocklist of the selected scope (global or this catalog). */
    fun blockedFor(global: Boolean): Set<String> =
        if (global) globalBlocked() else ownBlocked()

    fun setBlocked(names: Set<String>, global: Boolean) {
        if (global) writeSet(GLOBAL_KEY, names) else writeSet(ownKeyFor(catalogKey), names)
    }

    /** Raw editable string of priority (VIP) servers for this catalog. */
    fun vipServersRaw(): String {
        val key = vipServersKeyFor(catalogKey)
        return if (prefs.contains(key)) {
            prefs.getString(key, "") ?: ""
        } else {
            DEFAULT_VIP_SERVERS.joinToString(", ")
        }
    }

    /** Normalized priority (VIP) server tokens for this catalog. */
    fun vipServers(): List<String> = parseServerList(vipServersRaw())

    fun setVipServersRaw(raw: String) {
        prefs.edit().putString(vipServersKeyFor(catalogKey), raw.trim()).apply()
    }

    fun resetVipServers() {
        prefs.edit().remove(vipServersKeyFor(catalogKey)).apply()
    }

    /** Raw editable string of probed servers for this catalog. */
    fun probeServersRaw(): String {
        val key = probeServersKeyFor(catalogKey)
        return if (prefs.contains(key)) {
            prefs.getString(key, "") ?: ""
        } else {
            DEFAULT_PROBE_SERVERS.joinToString(", ")
        }
    }

    /** Normalized probed server tokens for this catalog. */
    fun probeServers(): List<String> = parseServerList(probeServersRaw())

    fun setProbeServersRaw(raw: String) {
        prefs.edit().putString(probeServersKeyFor(catalogKey), raw.trim()).apply()
    }

    fun resetProbeServers() {
        prefs.edit().remove(probeServersKeyFor(catalogKey)).apply()
    }

    /**
     * Signature of the effective list, included in the provider search cache key
     * so a settings change does not return results cached with the old
     * selection.
     */
    fun signature(): Int =
        effectiveBlocked().sorted().joinToString("\u0000").hashCode()
}
