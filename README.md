# 影音聚合启动器（MediaHubLauncher）

一个轻量级原生 Android（Kotlin + Jetpack Compose）聚合入口 App，默认集成 **MusicFree**（`fun.upup.musicfree`）与 **FongMi 影视**（`com.fongmi.android.tv`）：

- **已安装时**：首页卡片点击「立即打开」，通过安卓包名直接无感拉起，无浏览器跳转弹窗。
- **未安装 / 需更新时**：自动拉取对应 GitHub Releases 最新 APK，支持进度条下载并调起系统安装器。
- **可选离线内置**：将 `musicfree.apk` / `fongmi.apk` 放入 `app/src/main/assets/apks/` 再打包，即可实现单包离线释放安装。
- **自由扩展**：点击右下角 `+` 可继续添加其他 GitHub 开源应用；右上角设置支持配置 GitHub 下载加速前缀。

## 零环境云端打包 APK（GitHub Actions）

不需要在本机安装 Android Studio，按以下 3 步即可生成可安装的 `.apk`：

1. 在 GitHub 新建一个仓库（公开或私有均可），把本压缩包解压后的全部文件上传到仓库根目录（确保 `.github/workflows/build-apk.yml` 在仓库内）。
2. 打开仓库顶部的 **Actions** 页面，等待 **Build Android APK** 自动运行完成（或手动点击 **Run workflow**）。
3. 进入该次运行记录页面，在底部的 **Artifacts** 区域下载 `MediaHubLauncher-debug-apk`，解压即可得到安装到手机的 `.apk`。

## 本地编译（可选）

使用 Android Studio（Ladybug / Koala 及以上，JDK 17）直接打开本目录，等待 Gradle Sync 完成后点击 **Build → Build Bundle(s) / APK(s) → Build APK(s)**。
