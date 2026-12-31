package com.mediahub.launcher

data class HubAppEntry(
    val id: String,
    val name: String,
    val subtitle: String,
    val packageNames: List<String>,
    val githubRepo: String,
    val assetKeyword: String,
    val bundledAssetName: String = "",
    val accentHex: Long = 0xFF4F46E5L,
    val iconType: String = "apps" // "music", "movie", "apps"
)

data class ReleaseInfo(
    val tagName: String,
    val assetName: String,
    val downloadUrl: String,
    val htmlUrl: String
)

object DefaultApps {
    fun list(): List<HubAppEntry> = listOf(
        HubAppEntry(
            id = "musicfree",
            name = "MusicFree",
            subtitle = "插件化开源音乐播放器 · 支持自定义音源与歌词",
            packageNames = listOf("fun.upup.musicfree"),
            githubRepo = "maotoumao/MusicFree",
            assetKeyword = "arm64",
            bundledAssetName = "musicfree.apk",
            accentHex = 0xFF10B981L,
            iconType = "music"
        ),
        HubAppEntry(
            id = "fongmi_tv",
            name = "影视 (FongMi)",
            subtitle = "开源多源影视播放器 · 支持点播、直播与爬虫源",
            packageNames = listOf(
                "com.fongmi.android.tv",
                "com.fongmi.android.tv.mobile",
                "com.fongmi.android.tv.dev",
                "com.github.tvbox.osc"
            ),
            githubRepo = "FongMi/Release",
            assetKeyword = "mobile-arm64",
            bundledAssetName = "fongmi.apk",
            accentHex = 0xFF6366F1L,
            iconType = "movie"
        )
    )
}
