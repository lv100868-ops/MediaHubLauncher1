package com.mediahub.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppStorage(context: Context) {
    private val prefs = context.getSharedPreferences("media_hub_prefs", Context.MODE_PRIVATE)

    fun loadApps(): List<HubAppEntry> {
        val raw = prefs.getString(KEY_APPS, null) ?: return DefaultApps.list()
        return try {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return DefaultApps.list()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val pkgsArr = obj.optJSONArray("packageNames")
                    val pkgs = buildList {
                        if (pkgsArr != null) {
                            for (j in 0 until pkgsArr.length()) {
                                val p = pkgsArr.optString(j).trim()
                                if (p.isNotEmpty()) add(p)
                            }
                        }
                    }
                    add(
                        HubAppEntry(
                            id = obj.optString("id", "app_$i"),
                            name = obj.optString("name", "未命名应用"),
                            subtitle = obj.optString("subtitle", ""),
                            packageNames = pkgs,
                            githubRepo = obj.optString("githubRepo", ""),
                            assetKeyword = obj.optString("assetKeyword", ""),
                            bundledAssetName = obj.optString("bundledAssetName", ""),
                            accentHex = obj.optLong("accentHex", 0xFF4F46E5L),
                            iconType = obj.optString("iconType", "apps")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            DefaultApps.list()
        }
    }

    fun saveApps(apps: List<HubAppEntry>) {
        val arr = JSONArray()
        apps.forEach { app ->
            val obj = JSONObject()
            obj.put("id", app.id)
            obj.put("name", app.name)
            obj.put("subtitle", app.subtitle)
            obj.put("packageNames", JSONArray(app.packageNames))
            obj.put("githubRepo", app.githubRepo)
            obj.put("assetKeyword", app.assetKeyword)
            obj.put("bundledAssetName", app.bundledAssetName)
            obj.put("accentHex", app.accentHex)
            obj.put("iconType", app.iconType)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_APPS, arr.toString()).apply()
    }

    fun getMirrorPrefix(): String = prefs.getString(KEY_MIRROR, "") ?: ""

    fun saveMirrorPrefix(prefix: String) {
        prefs.edit().putString(KEY_MIRROR, prefix.trim()).apply()
    }

    companion object {
        private const val KEY_APPS = "hub_apps_v1"
        private const val KEY_MIRROR = "github_mirror_prefix"
    }
}
