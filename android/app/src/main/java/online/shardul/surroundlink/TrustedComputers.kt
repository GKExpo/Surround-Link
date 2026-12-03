package online.shardul.surroundlink

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class TrustedComputer(
    val fingerprint: String,
    val name: String,
    val lastIp: String,
    val lastConnectedMs: Long,
    val autoApprove: Boolean
)

object TrustedComputers {
    private const val PREFS = "trusted_computers"
    private const val KEY_LIST = "items_json"

    @JvmStatic
    fun all(context: Context): List<TrustedComputer> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val fp = o.optString("fp", "")
                    if (fp.isNotEmpty()) {
                        add(
                            TrustedComputer(
                                fingerprint = fp,
                                name = o.optString("name", "Windows Computer"),
                                lastIp = o.optString("ip", ""),
                                lastConnectedMs = o.optLong("ts", 0L),
                                autoApprove = o.optBoolean("auto", true)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @JvmStatic
    fun isAutoApprove(context: Context, fingerprint: String?): Boolean {
        if (fingerprint.isNullOrEmpty()) return false
        val globalEnabled = context.getSharedPreferences("surround_prefs", Context.MODE_PRIVATE)
            .getBoolean("auto_approve_trusted", true)
        if (!globalEnabled) return false
        return all(context).any { it.fingerprint.equals(fingerprint, ignoreCase = true) && it.autoApprove }
    }

    @JvmStatic
    fun upsert(context: Context, fingerprint: String, name: String, ip: String, autoApprove: Boolean) {
        if (fingerprint.isEmpty()) return
        val list = all(context).toMutableList()
        val idx = list.indexOfFirst { it.fingerprint.equals(fingerprint, ignoreCase = true) }
        val updated = TrustedComputer(
            fingerprint = fingerprint,
            name = name.ifBlank { "Windows Computer" },
            lastIp = ip,
            lastConnectedMs = System.currentTimeMillis(),
            autoApprove = if (idx >= 0) list[idx].autoApprove else autoApprove
        )
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        save(context, list)
    }

    @JvmStatic
    fun setAutoApprove(context: Context, fingerprint: String, autoApprove: Boolean) {
        val list = all(context).map {
            if (it.fingerprint.equals(fingerprint, ignoreCase = true)) it.copy(autoApprove = autoApprove) else it
        }
        save(context, list)
    }

    @JvmStatic
    fun remove(context: Context, fingerprint: String) {
        val list = all(context).filterNot { it.fingerprint.equals(fingerprint, ignoreCase = true) }
        save(context, list)
    }

    private fun save(context: Context, list: List<TrustedComputer>) {
        val arr = JSONArray()
        for (item in list) {
            val o = JSONObject()
            o.put("fp", item.fingerprint)
            o.put("name", item.name)
            o.put("ip", item.lastIp)
            o.put("ts", item.lastConnectedMs)
            o.put("auto", item.autoApprove)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }
}
