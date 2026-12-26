package com.example.calllogbackup

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One row of the sync history shown on the main screen. */
data class SyncLogEntry(val timestamp: Long, val count: Int, val success: Boolean, val message: String)

enum class Frequency(val hours: Long) {
    HOURLY(1), EVERY_6H(6), DAILY(24), MANUAL(0)
}

/** Local settings and sync history, all stored in SharedPreferences. */
object Prefs {
    private const val FILE = "backup_prefs"
    private const val MAX_LOG = 100

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getEmail(c: Context): String = sp(c).getString("email", "") ?: ""
    fun setEmail(c: Context, v: String) = sp(c).edit().putString("email", v.trim()).apply()

    fun getSenderEmail(c: Context): String = sp(c).getString("sender_email", "") ?: ""
    fun setSenderEmail(c: Context, v: String) = sp(c).edit().putString("sender_email", v.trim()).apply()

    fun getAppPassword(c: Context): String {
        val secure = SecurePrefs.getAppPassword(c)
        if (secure.isNotBlank()) return secure
        // One-time migration from the old plaintext value, if any.
        val legacy = sp(c).getString("app_password", "") ?: ""
        if (legacy.isNotBlank()) {
            SecurePrefs.setAppPassword(c, legacy)
            sp(c).edit().remove("app_password").apply()
        }
        return legacy
    }

    fun setAppPassword(c: Context, v: String) = SecurePrefs.setAppPassword(c, v)

    fun getFrequency(c: Context): Frequency =
        runCatching { Frequency.valueOf(sp(c).getString("freq", Frequency.HOURLY.name)!!) }
            .getOrDefault(Frequency.HOURLY)

    fun setFrequency(c: Context, f: Frequency) = sp(c).edit().putString("freq", f.name).apply()

    /** Timestamp (ms) of the newest call already backed up. */
    fun getLastSynced(c: Context): Long = sp(c).getLong("last_synced", 0L)
    fun setLastSynced(c: Context, v: Long) = sp(c).edit().putLong("last_synced", v).apply()

    fun isRationaleDone(c: Context): Boolean = sp(c).getBoolean("rationale_done", false)
    fun setRationaleDone(c: Context) = sp(c).edit().putBoolean("rationale_done", true).apply()

    @Synchronized
    fun addLog(c: Context, e: SyncLogEntry) {
        val arr = JSONArray(sp(c).getString("log", "[]"))
        val out = JSONArray()
        out.put(
            JSONObject().put("t", e.timestamp).put("n", e.count)
                .put("ok", e.success).put("m", e.message)
        )
        // Newest first, capped.
        for (i in 0 until minOf(arr.length(), MAX_LOG - 1)) out.put(arr.get(i))
        sp(c).edit().putString("log", out.toString()).apply()
    }

    fun getLogs(c: Context): List<SyncLogEntry> {
        val arr = JSONArray(sp(c).getString("log", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            SyncLogEntry(o.getLong("t"), o.getInt("n"), o.getBoolean("ok"), o.optString("m"))
        }
    }
}
