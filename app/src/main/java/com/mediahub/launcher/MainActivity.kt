package com.mediahub.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF818CF8),
                    background = Color(0xFF0F172A),
                    surface = Color(0xFF1E293B)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF4F46E5),
                    background = Color(0xFFF8FAFC),
                    surface = Color(0xFFFFFFFF)
                )
            }
            MaterialTheme(colorScheme = scheme) {
                MediaHubApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaHubApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val storage = remember { AppStorage(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var apps by remember { mutableStateOf(storage.loadApps()) }
    var mirrorPrefix by remember { mutableStateOf(storage.getMirrorPrefix()) }

    val installedMap = remember { mutableStateMapOf<String, InstalledStatus>() }
    val releaseMap = remember { mutableStateMapOf<String, ReleaseInfo>() }
    val progressMap = remember { mutableStateMapOf<String, Float>() }
    val busyMap = remember { mutableStateMapOf<String, String>() }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<HubAppEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    fun refreshInstallStates() {
        apps.forEach { app ->
            installedMap[app.id] = AppLauncherHelper.checkInstalled(context, app.packageNames)
        }
    }

    LaunchedEffect(apps) {
        refreshInstallStates()
    }

    // 返回本应用时自动刷新安装状态（比如刚装完 MusicFree 或影视回来）
    DisposableEffect(lifecycleOwner, apps) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshInstallStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun startInstallOrUpdate(app: HubAppEntry) {
        if (busyMap.containsKey(app.id)) return
        scope.launch {
            if (!AppLauncherHelper.canInstallPackages(context)) {
                snackbarHostState.showSnackbar("请先授予“安装未知应用”权限，授权后返回重试")
                AppLauncherHelper.openInstallPermissionSettings(context)
                return@launch
            }

            try {
                // 如果打包时在 assets/apks/ 内置了离线包，优先离线安装
                if (AppLauncherHelper.hasBundledApk(context, app.bundledAssetName)) {
                    busyMap[app.id] = "正在释放内置安装包..."
                    val apkFile = AppLauncherHelper.extractBundledApk(context, app.bundledAssetName)
                    busyMap.remove(app.id)
                    AppLauncherHelper.installApk(context, apkFile)
                    return@launch
                }

                if (app.githubRepo.isBlank()) {
                    snackbarHostState.showSnackbar("未配置 GitHub 仓库，请先编辑配置")
                    return@launch
                }

                busyMap[app.id] = "正在获取最新版本..."
                val release = AppLauncherHelper.fetchLatestRelease(app.githubRepo, app.assetKeyword)
                releaseMap[app.id] = release

                busyMap[app.id] = "正在下载 ${release.assetName}..."
                progressMap[app.id] = 0f
                val apkFile = AppLauncherHelper.downloadApk(
                    context = context,
                    rawUrl = release.downloadUrl,
                    mirrorPrefix = mirrorPrefix,
                    fileName = release.assetName,
                    onProgress = { p -> progressMap[app.id] = p }
                )

                busyMap.remove(app.id)
                progressMap.remove(app.id)
                AppLauncherHelper.installApk(context, apkFile)
            } catch (e: Exception) {
                busyMap.remove(app.id)
                progressMap.remove(app.id)
                snackbarHostState.showSnackbar("操作失败：${e.message ?: "请检查网络或配置镜像加速"}")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("影音聚合", fontWeight = FontWeight.Bold)
                        Text(
                            "MusicFree · 影视原生直达入口",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        refreshInstallStates()
                        scope.launch { snackbarHostState.showSnackbar("已刷新本机安装状态") }
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新状态")
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "下载设置")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "添加应用")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(apps, key = { it.id }) { app ->
                val status = installedMap[app.id] ?: InstalledStatus(null, null)
                val release = releaseMap[app.id]
                val busyText = busyMap[app.id]
                val progress = progressMap[app.id]
                val hasOffline = remember(app.bundledAssetName) {
                    AppLauncherHelper.hasBundledApk(context, app.bundledAssetName)
                }

                HubAppCard(
                    app = app,
                    status = status,
                    release = release,
                    busyText = busyText,
                    progress = progress,
                    hasOfflineApk = hasOffline,
                    onLaunch = {
                        val pkg = status.installedPackage
                        if (pkg != null) {
                            val ok = AppLauncherHelper.launchApp(context, pkg)
                            if (!ok) {
                                scope.launch { snackbarHostState.showSnackbar("无法拉起 $pkg") }
                            }
                        } else {
                            startInstallOrUpdate(app)
                        }
                    },
                    onUpdateOrInstall = { startInstallOrUpdate(app) },
                    onOpenRepo = {
                        if (app.githubRepo.isNotBlank()) {
                            AppLauncherHelper.openUrl(context, "https://github.com/${app.githubRepo}/releases")
                        }
                    },
                    onEdit = { editingApp = app }
                )
            }

            item {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    if (showSettingsDialog) {
        MirrorSettingsDialog(
            currentPrefix = mirrorPrefix,
            onDismiss = { showSettingsDialog = false },
            onSave = { prefix ->
                mirrorPrefix = prefix
                storage.saveMirrorPrefix(prefix)
                showSettingsDialog = false
                scope.launch { snackbarHostState.showSnackbar("已保存下载配置") }
            },
            onResetApps = {
                apps = DefaultApps.list()
                storage.saveApps(apps)
                showSettingsDialog = false
                scope.launch { snackbarHostState.showSnackbar("已恢复默认应用列表") }
            }
        )
    }

    if (showAddDialog || editingApp != null) {
        AppEditDialog(
            initial = editingApp,
            onDismiss = {
                showAddDialog = false
                editingApp = null
            },
            onSave = { updated ->
                val list = apps.toMutableList()
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) {
                    list[idx] = updated
                } else {
                    list.add(updated)
                }
                apps = list
                storage.saveApps(apps)
                showAddDialog = false
                editingApp = null
            },
            onDelete = if (editingApp != null) {
                {
                    val targetId = editingApp!!.id
                    apps = apps.filterNot { it.id == targetId }
                    storage.saveApps(apps)
                    editingApp = null
                }
            } else null
        )
    }
}

@Composable
private fun HubAppCard(
    app: HubAppEntry,
    status: InstalledStatus,
    release: ReleaseInfo?,
    busyText: String?,
    progress: Float?,
    hasOfflineApk: Boolean,
    onLaunch: () -> Unit,
    onUpdateOrInstall: () -> Unit,
    onOpenRepo: () -> Unit,
    onEdit: () -> Unit
) {
    val accent = Color(app.accentHex)
    val isInstalled = status.installedPackage != null
    val icon = when (app.iconType) {
        "music" -> Icons.Rounded.MusicNote
        "movie" -> Icons.Rounded.Movie
        else -> Icons.Rounded.Apps
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = app.name,
                        tint = accent,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isInstalled) Color(0xFF10B981).copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (isInstalled) "已安装 ${status.versionName ?: ""}".trim() else "未安装",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isInstalled) Color(0xFF059669)
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (app.subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = app.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (release != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "GitHub 最新版：${release.tagName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }

                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "编辑配置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (busyText != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = busyText,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                    if (progress != null && progress > 0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = accent
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = accent
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onLaunch,
                    enabled = busyText == null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Icon(
                        imageVector = if (isInstalled) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isInstalled -> "立即打开"
                            hasOfflineApk -> "离线安装"
                            else -> "下载并安装"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (isInstalled) {
                    FilledTonalButton(
                        onClick = onUpdateOrInstall,
                        enabled = busyText == null,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CloudDownload,
                            contentDescription = "检查更新",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("更新")
                    }
                }

                if (app.githubRepo.isNotBlank()) {
                    OutlinedButton(
                        onClick = onOpenRepo,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.OpenInNew,
                            contentDescription = "打开发布页",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MirrorSettingsDialog(
    currentPrefix: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onResetApps: () -> Unit
) {
    var prefix by remember { mutableStateOf(currentPrefix) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("下载与工程设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "如直连 GitHub 下载较慢，可填入下载加速前缀（例如自建反代地址，留空则直连 GitHub）。",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it },
                    label = { Text("GitHub 下载加速前缀 (可选)") },
                    placeholder = { Text("https://your-mirror.example.com/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = onResetApps) {
                    Text("恢复默认应用列表（MusicFree + 影视）")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(prefix) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun AppEditDialog(
    initial: HubAppEntry?,
    onDismiss: () -> Unit,
    onSave: (HubAppEntry) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var packages by remember { mutableStateOf(initial?.packageNames?.joinToString(", ") ?: "") }
    var repo by remember { mutableStateOf(initial?.githubRepo ?: "") }
    var keyword by remember { mutableStateOf(initial?.assetKeyword ?: "arm64") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加开源应用" else "编辑「${initial.name}」") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("应用名称 *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = packages,
                    onValueChange = { packages = it },
                    label = { Text("安卓包名（多个用逗号隔开）*") },
                    placeholder = { Text("fun.upup.musicfree") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it },
                    label = { Text("GitHub 仓库 (owner/repo)") },
                    placeholder = { Text("maotoumao/MusicFree") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text("APK 文件名匹配关键词") },
                    placeholder = { Text("mobile-arm64 或 leanback-arm64") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("简介") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && packages.isNotBlank(),
                onClick = {
                    val pkgList = packages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onSave(
                        HubAppEntry(
                            id = initial?.id ?: "custom_${System.currentTimeMillis()}",
                            name = name.trim(),
                            subtitle = subtitle.trim(),
                            packageNames = pkgList,
                            githubRepo = repo.trim(),
                            assetKeyword = keyword.trim(),
                            bundledAssetName = initial?.bundledAssetName ?: "",
                            accentHex = initial?.accentHex ?: 0xFF0EA5E9L,
                            iconType = initial?.iconType ?: "apps"
                        )
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}
