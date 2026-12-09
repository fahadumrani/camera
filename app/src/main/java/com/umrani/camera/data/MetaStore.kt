package com.umrani.camera.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/**
 * All app metadata lives on-device in SharedPreferences (serverless by design:
 * no account, no backend, no network). Stores:
 *  - favorite / hidden / trash flags per MediaStore id
 *  - camera settings (grid, level, mirror, preserve, haptics, lens correction)
 *  - the Hidden Album PIN (SHA-256 hash only, never the plain PIN)
 *  - last used camera mode / style (Preserve Settings)
 */
object MetaStore {

    private const val PREFS = "camera_meta"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- id sets (favorites / hidden / trash) ----------

    private fun getIdSet(context: Context, key: String): MutableSet<Long> {
        val raw = prefs(context).getStringSet(key, emptySet()) ?: emptySet()
        return raw.mapNotNull { it.toLongOrNull() }.toMutableSet()
    }

    private fun putIdSet(context: Context, key: String, ids: Set<Long>) {
        prefs(context).edit().putStringSet(key, ids.map { it.toString() }.toSet()).apply()
    }

    fun favorites(context: Context): Set<Long> = getIdSet(context, "favorites")
    fun isFavorite(context: Context, id: Long): Boolean = favorites(context).contains(id)
    fun setFavorite(context: Context, id: Long, fav: Boolean) {
        val set = getIdSet(context, "favorites")
        if (fav) set.add(id) else set.remove(id)
        putIdSet(context, "favorites", set)
    }

    fun hidden(context: Context): Set<Long> = getIdSet(context, "hidden")
    fun setHidden(context: Context, id: Long, hide: Boolean) {
        val set = getIdSet(context, "hidden")
        if (hide) set.add(id) else set.remove(id)
        putIdSet(context, "hidden", set)
    }

    fun trashed(context: Context): Set<Long> = getIdSet(context, "trash")
    fun setTrashed(context: Context, id: Long, trash: Boolean) {
        val set = getIdSet(context, "trash")
        if (trash) set.add(id) else set.remove(id)
        putIdSet(context, "trash", set)
    }

    // ---------- boolean settings ----------

    private fun bool(context: Context, key: String, def: Boolean): Boolean =
        prefs(context).getBoolean(key, def)

    private fun putBool(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }

    fun gridEnabled(context: Context) = bool(context, "set_grid", false)
    fun setGrid(context: Context, v: Boolean) = putBool(context, "set_grid", v)

    fun levelEnabled(context: Context) = bool(context, "set_level", false)
    fun setLevel(context: Context, v: Boolean) = putBool(context, "set_level", v)

    fun mirrorFront(context: Context) = bool(context, "set_mirror", true)
    fun setMirrorFront(context: Context, v: Boolean) = putBool(context, "set_mirror", v)

    fun preserveSettings(context: Context) = bool(context, "set_preserve", true)
    fun setPreserveSettings(context: Context, v: Boolean) = putBool(context, "set_preserve", v)

    fun hapticsEnabled(context: Context) = bool(context, "set_haptics", true)
    fun setHaptics(context: Context, v: Boolean) = putBool(context, "set_haptics", v)

    fun lensCorrection(context: Context) = bool(context, "set_lenscorr", true)
    fun setLensCorrection(context: Context, v: Boolean) = putBool(context, "set_lenscorr", v)

    fun liveEnabled(context: Context) = bool(context, "set_live", false)
    fun setLive(context: Context, v: Boolean) = putBool(context, "set_live", v)

    // ---------- preserved camera state ----------

    fun lastMode(context: Context): String =
        prefs(context).getString("last_mode", "PHOTO") ?: "PHOTO"

    fun setLastMode(context: Context, mode: String) {
        prefs(context).edit().putString("last_mode", mode).apply()
    }

    fun lastStyle(context: Context): String =
        prefs(context).getString("last_style", "Standard") ?: "Standard"

    fun setLastStyle(context: Context, style: String) {
        prefs(context).edit().putString("last_style", style).apply()
    }

    // ---------- Hidden Album PIN (hash only) ----------

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun hasPin(context: Context): Boolean =
        prefs(context).getString("pin_hash", null) != null

    fun setPin(context: Context, pin: String) {
        prefs(context).edit().putString("pin_hash", sha256(pin)).apply()
    }

    fun checkPin(context: Context, pin: String): Boolean {
        val stored = prefs(context).getString("pin_hash", null) ?: return false
        return stored == sha256(pin)
    }
}
