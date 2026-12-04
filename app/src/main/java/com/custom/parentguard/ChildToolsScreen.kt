package com.custom.parentguard

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ComponentName
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val APK_VISIBLE_LIMIT = 15
private const val MEDIA_VISIBLE_LIMIT = 15
private const val AUDIT_VISIBLE_LIMIT = 15
private const val RECENT_VISIBLE_LIMIT = 15

/**
 * 「子女管理与防坑中心」页面（v6.2）：
 * - P1-1 配套：设锁时生成并展示 8 位一次性恢复码（同时支持用手机锁屏密码随时忘记重置）；
 * - P2-3 修复：通知大扫除默认只展示高骚扰广告推送大户，普通第三方软件折叠在「其它普通软件（不推荐关）」中，
 *   外卖/快递/医疗挂号类自动剔除保护；
 * - P3-1 & P3-2 修复：支持「展开全部」不再截断前 20，且每行清晰显示「✓ 已关闭 / ✓ 已处理 / 待关闭」状态。
 */
@Composable
fun ChildToolsScreen(
    rom: RomFamily,
    snapshot: GuardSnapshot,
    permSnapshot: PermissionSnapshot,
    cfg: GuardConfig,
    isGuardPaused: Boolean,
    blockLogs: List<String>,
    checklistDoneIds: Set<String>,
    notifHandledPkgs: Set<String>,
    hasAdminPin: Boolean,
    bannerMessage: String?,
    lastRunDiagLine: String?,
    emergencyName: String,
    emergencyPhone: String,
    homeAddress: String,
    wifiName: String,
    wifiPassword: String,
    medicalNote: String,
    batteryHealth: BatteryHealthInfo,
    thirdPartyA11y: List<ThirdPartyAccessibilityItem>,
    defaultAppAudit: DefaultAppAuditReport,
    hasAdbSilent: Boolean,
    scanning: Boolean,
    onOpenPermissionCenter: () -> Unit,
    onRefresh: () -> Unit,
    onLockAndReturnToElder: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showChecklist by remember { mutableStateOf(true) }
    var showNotificationCleaner by remember { mutableStateOf(false) }
    var expandAllHighSpamNotifs by remember { mutableStateOf(false) }
    var showOtherNormalNotifs by remember { mutableStateOf(false) }
    var expandAllOtherNotifs by remember { mutableStateOf(false) }
    var showHighCacheList by remember { mutableStateOf(false) }
    var expandAllHighCache by remember { mutableStateOf(false) }
    var showAppAudit by remember { mutableStateOf(true) }
    var appAuditQuery by remember { mutableStateOf("") }
    var expandAllAudit by remember { mutableStateOf(false) }
    // 0 = 体检权限, 1 = 反诈排查, 2 = 空间清理, 3 = 设置与锁
    var childSection by rememberSaveable { mutableStateOf(0) }
    var showHideTabConfirmDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    LaunchedEffect(childSection) { scrollState.scrollTo(0) }

    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var newlyGeneratedRecoveryCode by remember { mutableStateOf<String?>(null) }
    var isSavingPin by remember { mutableStateOf(false) }

    fun openNotificationSettingsForApp(pkg: String) {
        GuardStore.markNotificationHandled(context, pkg)
        try {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                })
            } catch (_: Exception) {}
        }
    }

    // 设锁成功后的一次性 8 位恢复码展示弹窗
    if (newlyGeneratedRecoveryCode != null) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { newlyGeneratedRecoveryCode = null },
            title = { Text("管理锁已开启 · 请记住找回方式", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "以后如果忘记 4 位密码，可以直接在解锁框点「用手机锁屏密码解锁」一键关闭锁。",
                        fontSize = 14.sp,
                        color = UiTokens.TextPrimary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "如果家长手机没设锁屏密码，请截图或抄下这组 8 位备用恢复码：",
                        fontSize = 13.5.sp,
                        color = UiTokens.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text(
                            text = newlyGeneratedRecoveryCode ?: "",
                            modifier = Modifier.padding(14.dp),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = UiTokens.BrandDark
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { newlyGeneratedRecoveryCode = null }) {
                    Text("我记下了")
                }
            }
        )
    }

    if (showPinDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = {
                showPinDialog = false
                pinInput = ""
                pinError = null
                isSavingPin = false
            },
            title = {
                Text(
                    text = if (hasAdminPin) "修改或关闭 4 位管理锁" else "设置 4 位子女管理锁",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "设置后进入「子女管理」需输 4 位数字密码（PBKDF2 加密 + 防穷举冷却），长辈主页一键清理永远免密。忘记时可用手机锁屏密码或恢复码找回。",
                        fontSize = 13.5.sp,
                        color = UiTokens.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { v ->
                            if (v.length <= 4 && v.all { it.isDigit() }) {
                                pinInput = v
                                pinError = null
                            }
                        },
                        label = { Text("输入 4 位数字密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(pinError ?: "", fontSize = 12.5.sp, color = UiTokens.Danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSavingPin,
                    onClick = {
                        if (!CleanDecisionRules.isValidPinFormat(pinInput)) {
                            pinError = "请输入 4 位纯数字密码"
                        } else {
                            val pinCopy = pinInput
                            isSavingPin = true
                            scope.launch {
                                val saveRes = try {
                                    withContext(Dispatchers.Default) {
                                        GuardStore.setAdminPin(context, pinCopy)
                                    }
                                } finally {
                                    isSavingPin = false
                                }
                                when (saveRes) {
                                    is PinSaveResult.Saved -> {
                                        showPinDialog = false
                                        pinInput = ""
                                        pinError = null
                                        newlyGeneratedRecoveryCode = saveRes.recoveryCode
                                    }
                                    is PinSaveResult.Cleared -> {
                                        showPinDialog = false
                                        pinInput = ""
                                        pinError = null
                                    }
                                    is PinSaveResult.Failed -> {
                                        pinError = saveRes.reason
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text(if (isSavingPin) "加密保存中..." else "保存密码")
                }
            },
            dismissButton = {
                Row {
                    if (hasAdminPin) {
                        TextButton(
                            enabled = !isSavingPin,
                            onClick = {
                                isSavingPin = true
                                scope.launch {
                                    val res = try {
                                        withContext(Dispatchers.IO) {
                                            GuardStore.setAdminPin(context, null)
                                        }
                                    } finally {
                                        isSavingPin = false
                                    }
                                    when (res) {
                                        is PinSaveResult.Failed -> pinError = res.reason
                                        else -> {
                                            GuardStore.postBanner("已关闭子女管理锁。")
                                            showPinDialog = false
                                            pinInput = ""
                                            pinError = null
                                        }
                                    }
                                }
                            }
                        ) {
                            Text("关闭锁", color = UiTokens.Danger)
                        }
                    }
                    TextButton(
                        onClick = {
                            showPinDialog = false
                            pinInput = ""
                            pinError = null
                        }
                    ) {
                        Text("取消")
                    }
                }
            }
        )
    }

    if (showHideTabConfirmDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showHideTabConfirmDialog = false },
            title = { Text("开启「纯净隐身入口」？", fontWeight = FontWeight.Bold) },
            text = {
                val baseHint = "开启后，长辈首页底部的「子女管理」按钮会完全隐藏，父母点不到任何复杂设置。\n\n" +
                    "以后想进入子女管理，连点首页主卡片下方说明文字（或最底部版本号）5 次即可进入。"
                val pinWarning = if (!hasAdminPin) {
                    "\n\n提示：您尚未设置 4 位管理锁，建议同时设锁，进一步防误触。"
                } else ""
                Text(
                    text = baseHint + pinWarning,
                    fontSize = 14.5.sp,
                    color = UiTokens.TextPrimary
                )
            },
            confirmButton = {
                if (!hasAdminPin) {
                    Button(
                        onClick = {
                            showHideTabConfirmDialog = false
                            showPinDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = UiTokens.BrandDark)
                    ) {
                        Text("先设锁再开启", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = {
                            showHideTabConfirmDialog = false
                            GuardStore.saveConfig(context, GuardStore.config.value.copy(hideChildTabOnHome = true))
                            GuardStore.postBanner("已隐藏首页底栏。以后在首页最底部连点版本号 5 次即可进入子女管理。")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = UiTokens.BrandDark)
                    ) {
                        Text("记住啦，开启隐身", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                Row {
                    if (!hasAdminPin) {
                        TextButton(
                            onClick = {
                                showHideTabConfirmDialog = false
                                GuardStore.saveConfig(context, GuardStore.config.value.copy(hideChildTabOnHome = true))
                                GuardStore.postBanner("已隐藏首页底栏（无密码，5 连点将弹确认框）；在首页最底部连点版本号 5 次即可回来。")
                            }
                        ) {
                            Text("暂不设锁", color = UiTokens.TextSecondary)
                        }
                    }
                    TextButton(onClick = { showHideTabConfirmDialog = false }) { Text("取消") }
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // P1-1 修复：子女管理页专属顶部操作提示条（复制命令、删除大文件/APK、导入备份、发测试通知立刻可见）
        if (!bannerMessage.isNullOrBlank()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = UiTokens.BrandSoft)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bannerMessage,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = UiTokens.BrandDark
                    )
                    TextButton(onClick = { GuardStore.postBanner(null, clearCleanSummary = false) }) {
                        Text("知道了", fontSize = 13.sp, color = UiTokens.BrandDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 子女管理顶部原生栏（一键锁上交还长辈）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("子女管理", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                val hasTopRisk = thirdPartyA11y.isNotEmpty() || snapshot.highRiskRemoteCount > 0 || defaultAppAudit.hasAnyHijack || snapshot.suspectRogueCount > 0
                val riskSummary = when {
                    thirdPartyA11y.isNotEmpty() -> "检测到 ${thirdPartyA11y.size} 个第三方软件开着无障碍，请进「反诈」核对"
                    snapshot.highRiskRemoteCount > 0 -> "检测到 ${snapshot.highRiskRemoteCount} 个远控/屏幕共享软件，请进「反诈」核对"
                    defaultAppAudit.hasAnyHijack -> "默认桌面或浏览器疑被第三方劫持，请进「反诈」核对"
                    snapshot.suspectRogueCount > 0 -> "发现 ${snapshot.suspectRogueCount} 个疑似流氓马甲软件"
                    else -> "调好后点右侧返回，长辈首页保持极简"
                }
                Text(
                    text = riskSummary,
                    fontSize = 12.5.sp,
                    color = if (hasTopRisk) UiTokens.Danger else UiTokens.TextSecondary,
                    fontWeight = if (thirdPartyA11y.isNotEmpty() || snapshot.highRiskRemoteCount > 0) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onLockAndReturnToElder,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    painter = painterResource(if (hasAdminPin) R.drawable.ic_ui_lock else R.drawable.ic_ui_home),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(if (hasAdminPin) "锁上返回" else "回首页", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }

        // 原生分段控制栏（体检 / 反诈 / 清理 / 设置，去 Emoji、清晰清爽）
        val antiScamAlertCount = snapshot.antiScamAlertCount + thirdPartyA11y.size + (if (defaultAppAudit.hasAnyHijack) 1 else 0)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .background(UiTokens.NeutralWell, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val tabs = listOf(
                0 to "体检",
                1 to (if (antiScamAlertCount > 0) "反诈($antiScamAlertCount)" else "反诈"),
                2 to "清理",
                3 to "设置"
            )
            tabs.forEach { (idx, label) ->
                val active = childSection == idx
                val hasAlert = idx == 1 && antiScamAlertCount > 0
                Surface(
                    onClick = { childSection = idx },
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    shape = RoundedCornerShape(9.dp),
                    color = when {
                        active && hasAlert -> UiTokens.Danger
                        active -> UiTokens.CardBg
                        hasAlert -> UiTokens.DangerSoft
                        else -> Color.Transparent
                    },
                    border = if (active && !hasAlert) BorderStroke(1.dp, UiTokens.CardBorder) else null
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text(
                            text = label,
                            fontSize = 13.5.sp,
                            fontWeight = if (active || hasAlert) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                active && hasAlert -> Color.White
                                active -> UiTokens.TextPrimary
                                hasAlert -> UiTokens.Danger
                                else -> UiTokens.TextSecondary
                            }
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
        when (childSection) {
            0 -> {
        // ==================== 分区 0：体检权限与快速配机 ====================
        DeviceHealthOverviewCard(
            rom = rom,
            snapshot = snapshot,
            batteryHealth = batteryHealth,
            permSnapshot = permSnapshot,
            hasAdbSilent = hasAdbSilent,
            thirdPartyA11yCount = thirdPartyA11y.size,
            hasDefaultHijack = defaultAppAudit.hasAnyHijack,
            scanning = scanning,
            onRefresh = onRefresh,
            onJumpToAntiScam = { childSection = 1 }
        )

        Spacer(Modifier.height(14.dp))

        // 1. 统一权限配置中心入口卡片
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenPermissionCenter() },
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "一站式权限配置中心 (${permSnapshot.readyCount}/4)",
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = UiTokens.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text("去配置 ›", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatusChip("统计权限", permSnapshot.hasUsageStats)
                    StatusChip("清缓存", permSnapshot.cleanServiceRunning)
                    StatusChip("文件清理", permSnapshot.hasExternalFiles)
                    StatusChip("防流氓", permSnapshot.rogueServiceRunning)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        SilentCleanAndWidgetCard(context = context, hasAdbSilent = hasAdbSilent)

        Spacer(Modifier.height(14.dp))

        // 2. 子女 3 分钟防坑体检清单
        val checklistTotal = 5
        val checklistDoneCount = checklistDoneIds.size.coerceAtMost(checklistTotal)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("子女 3 分钟防坑体检清单 ($checklistDoneCount/$checklistTotal)", fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                        Text("零耗电、零银行风控，设完打勾一劳永逸", fontSize = 13.sp, color = UiTokens.TextSecondary)
                    }
                    TextButton(onClick = { showChecklist = !showChecklist }) {
                        Text(if (showChecklist) "收起" else "展开", fontWeight = FontWeight.Bold)
                    }
                }
                if (showChecklist) {
                    Spacer(Modifier.height(8.dp))

                    AntiPitfallCheckItem(
                        checked = "unknown_apps" in checklistDoneIds,
                        title = "1. 关闭浏览器/短视频「安装未知应用」权限",
                        desc = "从源头杜绝 90% 广告误点装流氓软件。",
                        actionText = "直达设置",
                        onToggle = { GuardStore.toggleChecklistItem(context, "unknown_apps") },
                        onAction = {
                            try { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)) }
                            catch (_: Exception) {
                                try { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (_: Exception) {}
                            }
                        }
                    )
                    HorizontalDivider(color = UiTokens.Divider)

                    AntiPitfallCheckItem(
                        checked = "screen_timeout" in checklistDoneIds,
                        title = "2. 把自动息屏时间调成 2 分钟",
                        desc = "长辈打字看验证码慢，默认 30 秒总黑屏很急人。",
                        actionText = "显示设置",
                        onToggle = { GuardStore.toggleChecklistItem(context, "screen_timeout") },
                        onAction = {
                            try { context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) } catch (_: Exception) {}
                        }
                    )
                    HorizontalDivider(color = UiTokens.Divider)

                    AntiPitfallCheckItem(
                        checked = "lock_desktop" in checklistDoneIds,
                        title = "3. 开启「锁定桌面布局」防图标拖丢",
                        desc = rom.lockDesktopHint,
                        actionText = "桌面设置",
                        onToggle = { GuardStore.toggleChecklistItem(context, "lock_desktop") },
                        onAction = {
                            try { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                            catch (_: Exception) {
                                try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
                            }
                        }
                    )
                    HorizontalDivider(color = UiTokens.Divider)

                    AntiPitfallCheckItem(
                        checked = "shake_ads" in checklistDoneIds,
                        title = "4. 关闭常用软件「摇一摇动作」权限",
                        desc = "针对淘宝/拼多多/头条/百度：${rom.shakeSensorHint}",
                        actionText = "应用管理",
                        onToggle = { GuardStore.toggleChecklistItem(context, "shake_ads") },
                        onAction = {
                            try { context.startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) } catch (_: Exception) {}
                        }
                    )
                    HorizontalDivider(color = UiTokens.Divider)

                    AntiPitfallCheckItem(
                        checked = "overseas_calls" in checklistDoneIds,
                        title = "5. 开启运营商免费「拦截国际/境外来电」",
                        desc = "在微信搜：移动高频骚扰防护 / 联通来电管家 / 天翼防骚扰，免费开启最防电诈。",
                        actionText = "打开微信",
                        onToggle = { GuardStore.toggleChecklistItem(context, "overseas_calls") },
                        onAction = {
                            context.packageManager.getLaunchIntentForPackage("com.tencent.mm")?.let {
                                try { context.startActivity(it) } catch (_: Exception) {}
                            }
                        }
                    )
                }
            }
        }
            }

            1 -> {
        // ==================== 分区 1：反诈与软件排查 ====================
        ThirdPartyA11yAuditCard(
            items = thirdPartyA11y,
            onRefresh = onRefresh
        )

        Spacer(Modifier.height(14.dp))

        DefaultAppHijackCard(
            report = defaultAppAudit
        )

        Spacer(Modifier.height(14.dp))

        RemoteScamAuditCard(
            remoteApps = snapshot.highRiskRemoteApps,
            onRefresh = onRefresh
        )

        Spacer(Modifier.height(14.dp))

        RecentInstallRadarCard(
            recentApps = snapshot.recentInstalledApps,
            onRefresh = onRefresh
        )

        Spacer(Modifier.height(14.dp))

        // 可搜索的已装软件排查卡片
        val auditDateFmt = remember { SimpleDateFormat("MM-dd", Locale.CHINA) }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("已装软件排查（共 ${snapshot.auditedApps.size} 个 · 疑似流氓 ${snapshot.suspectRogueCount} 个）", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                        Text("支持按名称搜索，可核对银行保护、标记子女自用或卸载流氓马甲", fontSize = 12.5.sp, color = UiTokens.TextSecondary)
                    }
                    TextButton(onClick = { showAppAudit = !showAppAudit }) {
                        Text(if (showAppAudit) "收起" else "展开", fontWeight = FontWeight.Bold)
                    }
                }
                if (showAppAudit) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = appAuditQuery,
                        onValueChange = { if (it.length <= 32) appAuditQuery = it },
                        label = { Text("搜索软件名或包名（如：会议 / 清理 / 银行）") },
                        trailingIcon = if (appAuditQuery.isNotEmpty()) {
                            {
                                TextButton(onClick = { appAuditQuery = "" }) {
                                    Text("清空", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    val q = appAuditQuery.trim().lowercase()
                    val filteredApps = remember(snapshot.auditedApps, q) {
                        if (q.isEmpty()) snapshot.auditedApps
                        else snapshot.auditedApps.filter {
                            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                        }
                    }
                    if (filteredApps.isEmpty()) {
                        Text("没有匹配「$appAuditQuery」的已装软件。", fontSize = 13.5.sp, color = UiTokens.TextSecondary)
                    } else {
                        val visibleAudits = if (expandAllAudit || q.isNotEmpty()) filteredApps else filteredApps.take(AUDIT_VISIBLE_LIMIT)
                        visibleAudits.forEach { app ->
                            val dateTag = if (app.firstInstallTimeMs > 0L) " · 装于 ${auditDateFmt.format(Date(app.firstInstallTimeMs))}" else ""
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.appName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                                    Text(
                                        text = when {
                                            app.isHighRiskRemote -> "高危远控/屏幕共享（非子女亲装请卸载）$dateTag"
                                            app.isBuiltInStrict -> "铁壁保护（微信/银行/反诈/相册）$dateTag"
                                            app.isCustomLocked -> "已手动加保护（不自动清理）$dateTag"
                                            app.isTrustedRegular -> "正规常用软件（安全，可清缓存）$dateTag"
                                            app.isSuspectRogue -> "疑似流氓清理/领红包马甲（建议卸载）$dateTag"
                                            else -> "普通第三方软件$dateTag"
                                        },
                                        fontSize = 12.5.sp,
                                        color = when {
                                            app.isHighRiskRemote || app.isSuspectRogue -> UiTokens.Danger
                                            app.isStrictProtected || app.isTrustedRegular -> UiTokens.BrandDark
                                            else -> UiTokens.TextSecondary
                                        },
                                        fontWeight = if (app.isHighRiskRemote) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                                if (app.isCustomLocked) {
                                    TextButton(
                                        onClick = {
                                            GuardStore.toggleCustomProtected(context, app.packageName)
                                            GuardStore.postBanner("已将「${app.appName}」移出个人保护名单。")
                                            onRefresh()
                                        }
                                    ) {
                                        Text("解除保护", fontSize = 13.sp, color = UiTokens.AccentBlue)
                                    }
                                } else if (!app.isBuiltInStrict && !app.isTrustedRegular) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_DELETE).apply {
                                                    data = Uri.parse("package:${app.packageName}")
                                                })
                                            } catch (_: Exception) {}
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("卸载", fontSize = 13.sp, color = UiTokens.Danger, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            HorizontalDivider(color = UiTokens.Divider)
                        }
                        if (q.isEmpty() && filteredApps.size > AUDIT_VISIBLE_LIMIT) {
                            TextButton(
                                onClick = { expandAllAudit = !expandAllAudit },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (expandAllAudit) "收起已装软件列表" else "展开全部已装软件（共 ${filteredApps.size} 个）",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3. 通知栏垃圾大扫除（P2-3 分组保护 + P3-1 完整展开 + P3-2 状态回显）
        val highSpamNotifs = remember(snapshot.notificationCandidates) {
            snapshot.notificationCandidates.filter { it.isHighSpam }
        }
        val otherNormalNotifs = remember(snapshot.notificationCandidates) {
            snapshot.notificationCandidates.filter { !it.isHighSpam }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("通知栏垃圾大扫除（建议关 ${highSpamNotifs.size} 个）", fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                        Text("已自动保护微信/银行/反诈/外卖/快递/医院挂号", fontSize = 13.sp, color = UiTokens.TextSecondary)
                    }
                    TextButton(onClick = { showNotificationCleaner = !showNotificationCleaner }) {
                        Text(if (showNotificationCleaner) "收起" else "去关", fontWeight = FontWeight.Bold)
                    }
                }
                if (showNotificationCleaner) {
                    Spacer(Modifier.height(8.dp))
                    if (highSpamNotifs.isEmpty()) {
                        Text("未发现高发广告推送大户，通知栏很清爽。", fontSize = 14.sp, color = UiTokens.BrandDark)
                    } else {
                        val visibleHigh = if (expandAllHighSpamNotifs) highSpamNotifs else highSpamNotifs.take(10)
                        visibleHigh.forEach { item ->
                            NotificationCleanerRow(
                                item = item,
                                handledLocally = item.packageName in notifHandledPkgs,
                                emphasizeAction = true,
                                onToggleHandled = { GuardStore.toggleNotificationHandled(context, item.packageName) },
                                onOpenSettings = { openNotificationSettingsForApp(item.packageName) }
                            )
                            HorizontalDivider(color = UiTokens.Divider)
                        }
                        if (highSpamNotifs.size > 10) {
                            TextButton(
                                onClick = { expandAllHighSpamNotifs = !expandAllHighSpamNotifs },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (expandAllHighSpamNotifs) "收起高发广告列表" else "展开全部高发广告软件（共 ${highSpamNotifs.size} 个）",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // 其余普通软件默认折叠，不主动诱导关通知
                    if (otherNormalNotifs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showOtherNormalNotifs = !showOtherNormalNotifs },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (showOtherNormalNotifs) "收起其它普通软件" else "查看其它普通软件（不推荐关，共 ${otherNormalNotifs.size} 个）",
                                fontSize = 13.sp,
                                color = UiTokens.TextSecondary
                            )
                        }
                        if (showOtherNormalNotifs) {
                            Spacer(Modifier.height(6.dp))
                            val visibleOther = if (expandAllOtherNotifs) otherNormalNotifs else otherNormalNotifs.take(15)
                            visibleOther.forEach { item ->
                                NotificationCleanerRow(
                                    item = item,
                                    handledLocally = item.packageName in notifHandledPkgs,
                                    emphasizeAction = false,
                                    onToggleHandled = { GuardStore.toggleNotificationHandled(context, item.packageName) },
                                    onOpenSettings = { openNotificationSettingsForApp(item.packageName) }
                                )
                                HorizontalDivider(color = UiTokens.Divider)
                            }
                            if (otherNormalNotifs.size > 15) {
                                TextButton(
                                    onClick = { expandAllOtherNotifs = !expandAllOtherNotifs },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (expandAllOtherNotifs) "收起列表" else "展开全部（共 ${otherNormalNotifs.size} 个）",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (blockLogs.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(UiTokens.CardRadius),
                colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("最近拦截记录（已持久化保存）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    blockLogs.forEach { item ->
                        Text("• $item", fontSize = 14.sp, color = UiTokens.TextPrimary, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }
            }

            2 -> {
        // ==================== 分区 2：深度空间清理 ====================
        // 5. 高缓存软件手动去清理 + 一键加保护
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("高缓存软件排行（手动清理 / 加保护）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                        Text("不想清理某个软件可点「加保护」锁进个人白名单", fontSize = 13.sp, color = UiTokens.TextSecondary)
                    }
                    TextButton(onClick = { showHighCacheList = !showHighCacheList }) {
                        Text(if (showHighCacheList) "收起" else "查看(${snapshot.cacheCandidates.size})", fontWeight = FontWeight.Bold)
                    }
                }
                if (showHighCacheList) {
                    Spacer(Modifier.height(8.dp))
                    if (!snapshot.hasUsagePermission) {
                        Text("请先在「体检权限 → 一站式权限配置中心」开启使用情况权限。", fontSize = 14.sp, color = UiTokens.Warn)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenPermissionCenter, shape = RoundedCornerShape(10.dp)) {
                            Text("去开启权限", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                        }
                    } else if (snapshot.cacheCandidates.isEmpty()) {
                        Text(
                            text = if (scanning) "扫描中..." else "目前非常干净，没有大于 5MB 缓存的软件！",
                            fontSize = 14.5.sp, color = UiTokens.BrandDark, fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        val visibleCaches = if (expandAllHighCache) snapshot.cacheCandidates else snapshot.cacheCandidates.take(15)
                        visibleCaches.forEach { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.appName, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                                    Text(
                                        text = "缓存约 ${SystemScanner.formatBytes(app.cacheBytes)}",
                                        fontSize = 13.sp, color = UiTokens.Warn, fontWeight = FontWeight.SemiBold
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        GuardStore.toggleCustomProtected(context, app.packageName)
                                        GuardStore.postBanner("已将「${app.appName}」加入个人保护名单。")
                                        onRefresh()
                                    }
                                ) {
                                    Text("加保护", fontSize = 13.sp, color = UiTokens.BrandDark, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${app.packageName}")
                                            })
                                        } catch (_: Exception) {}
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.AccentBlue)
                                ) {
                                    Text("去清理", fontSize = 13.5.sp, color = Color.White)
                                }
                            }
                            HorizontalDivider(color = UiTokens.Divider)
                        }
                        if (snapshot.cacheCandidates.size > 15) {
                            TextButton(
                                onClick = { expandAllHighCache = !expandAllHighCache },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (expandAllHighCache) "收起列表" else "展开全部（共 ${snapshot.cacheCandidates.size} 个）",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        ApkResidueCleanerCard(onRefresh = onRefresh)

        Spacer(Modifier.height(14.dp))

        LargeMediaCleanerCard(onRefresh = onRefresh)
            }

            else -> {
        // ==================== 分区 3：设置、隐身锁、大字卡与诊断 ====================
        // 隐身入口模式（防长辈误触子女管理）
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                GuardRow(
                    "隐藏首页底部「子女管理」入口（推荐）",
                    if (cfg.hideChildTabOnHome) "已隐藏底栏：长辈首页无管理入口。以后连点首页主卡片说明区或底部版本号 5 次（或系统「应用信息 → 应用内设置」）即可进入"
                    else "开启后长辈主页只留清理与救急按钮，彻底防止父母误点进管理后台",
                    cfg.hideChildTabOnHome
                ) { wantHide ->
                    if (wantHide) {
                        showHideTabConfirmDialog = true
                    } else {
                        GuardStore.saveConfig(context, GuardStore.config.value.copy(hideChildTabOnHome = false))
                        GuardStore.postBanner("已恢复首页底部的「子女管理」入口按钮。")
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 7. 可选 4 位子女管理锁 + 拦截日志
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("子女管理锁（4位密码，支持锁屏找回）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Text(
                        text = if (hasAdminPin) "已开启：切回主页自动上锁；忘记密码可用手机锁屏密码或恢复码找回。" else "未开启：可设 4 位密码防家长手滑误改设置。",
                        fontSize = 13.sp,
                        color = UiTokens.TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = { showPinDialog = true },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (hasAdminPin) "修改/关闭" else "设置锁", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 4. 清理策略与防流氓规则开关
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(UiTokens.CardRadius),
            colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("清理与防流氓规则开关", fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                Spacer(Modifier.height(8.dp))

                GuardRow(
                    "清完自动关闭无障碍（银行防拦截模式）",
                    "开启=清完自动关，不惹银行弹窗；若实测家长手机银行不弹窗，关闭此项即可让家长每次真正【点一下直接清】，彻底不用再进系统设置！",
                    cfg.autoDisableCleanAccessibility
                ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(autoDisableCleanAccessibility = it)) }

                HorizontalDivider(color = UiTokens.CardBorder)

                GuardRow(
                    "清理缓存时顺便强停多余后台",
                    "绝不强停微信、QQ、支付宝、银行与闹钟（且核对目标页应用名）",
                    cfg.alsoForceStopOnClean
                ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(alsoForceStopOnClean = it)) }

                HorizontalDivider(color = UiTokens.CardBorder)

                GuardRow(
                    "拦截高风险/未知来源安装包弹窗（需开常驻）",
                    "仅挡高风险与流氓马甲安装，绝不拦截卸载或官方商店更新",
                    cfg.blockHighRiskInstall
                ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(blockHighRiskInstall = it)) }

                HorizontalDivider(color = UiTokens.CardBorder)

                GuardRow(
                    "拦截快应用广告与流氓马甲乱跳（需开常驻）",
                    "自动退回快应用弹窗与疑似领红包/极速清理马甲",
                    cfg.blockQuickAppPopup && cfg.blockRogueAppJump
                ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(blockQuickAppPopup = it, blockRogueAppJump = it)) }

                HorizontalDivider(color = UiTokens.CardBorder)

                GuardRow(
                    "清理完成大白话语音播报（离线）",
                    "适合视力不便的长辈，清完后轻声播报腾出空间，零震动零联网",
                    cfg.voiceAnnounceOnFinish
                ) {
                    GuardStore.saveConfig(context, GuardStore.config.value.copy(voiceAnnounceOnFinish = it))
                    if (it) ElderVoiceHelper.speakNow(context, "语音播报已开启，以后清理完成会提醒您。")
                }

                HorizontalDivider(color = UiTokens.CardBorder)

                var pendingTestReminder by remember { mutableStateOf(false) }

                val notifPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    val shouldTest = pendingTestReminder
                    pendingTestReminder = false
                    if (granted) {
                        if (shouldTest) {
                            // N2 修复：仅测试提醒，绝不顺手改动每周提醒开关或调度任务
                            val sent = StorageReminderWorker.postGentleReminderNotification(
                                context = context,
                                availBytes = snapshot.availStorageBytes,
                                cleanableBytes = snapshot.totalCleanableBytes,
                                isTest = true
                            )
                            GuardStore.postBanner(if (sent) "已发送测试提醒到通知栏，下拉即可看到真实效果。" else "发送测试提醒失败，请检查系统通知开关。")
                        } else {
                            GuardStore.saveConfig(context, GuardStore.config.value.copy(weeklyStorageReminder = true))
                            StorageReminderWorker.scheduleOrCancel(context, true)
                            GuardStore.postBanner("已开启每周存储告急提醒（2 分钟后首次检查，之后每 7 天检查一次）。")
                        }
                    } else {
                        GuardStore.postBanner("未授予通知权限，无法发送存储提醒。")
                    }
                }

                GuardRow(
                    "每周存储告急本地提醒（零耗电）",
                    "首次 2 分钟后检查，之后每 7 天仅在剩余<15%或缓存≥1GB时温和提醒",
                    cfg.weeklyStorageReminder
                ) { wantEnable ->
                    if (wantEnable) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !StorageReminderWorker.hasNotificationPermission(context)) {
                            pendingTestReminder = false
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            GuardStore.saveConfig(context, GuardStore.config.value.copy(weeklyStorageReminder = true))
                            StorageReminderWorker.scheduleOrCancel(context, true)
                            GuardStore.postBanner("已开启每周存储告急提醒（2 分钟后首次检查）。")
                        }
                    } else {
                        GuardStore.saveConfig(context, GuardStore.config.value.copy(weeklyStorageReminder = false))
                        StorageReminderWorker.scheduleOrCancel(context, false)
                        GuardStore.postBanner("已关闭每周存储提醒。")
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !StorageReminderWorker.hasNotificationPermission(context)) {
                            pendingTestReminder = true
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val sent = StorageReminderWorker.postGentleReminderNotification(
                                context = context,
                                availBytes = snapshot.availStorageBytes,
                                cleanableBytes = snapshot.totalCleanableBytes,
                                isTest = true
                            )
                            GuardStore.postBanner(if (sent) "已发送测试提醒到通知栏，下拉即可看到真实效果。" else "发送失败，请确认本应用通知权限未被系统屏蔽。")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("立即试一下提醒（发一条测试通知）", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (isGuardPaused) {
                            GuardStore.pauseGuardForMinutes(context, 0)
                            GuardStore.postBanner("已恢复防流氓拦截守护。")
                        } else {
                            GuardStore.pauseGuardForMinutes(context, 10)
                            GuardStore.postBanner("已暂停防流氓拦截 10 分钟（已持久化，杀后台不失效），子女可放心装软件。")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (isGuardPaused) "当前已暂停拦截 · 点此立即恢复" else "暂停防流氓拦截 10 分钟（方便子女装软件）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = UiTokens.Warn
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        EmergencyContactCard(
            currentName = emergencyName,
            currentPhone = emergencyPhone
        )

        Spacer(Modifier.height(14.dp))

        FamilyInfoEditorCard(
            currentAddress = homeAddress,
            currentWifiName = wifiName,
            currentWifiPassword = wifiPassword,
            currentMedicalNote = medicalNote
        )

        Spacer(Modifier.height(14.dp))

        WhitelistBackupCard(onRefresh = onRefresh)

        Spacer(Modifier.height(14.dp))

        DiagLogCard(cfg = cfg, lastRunDiagLine = lastRunDiagLine)

        Spacer(Modifier.height(14.dp))

        UpdateEntryCard()

        Spacer(Modifier.height(14.dp))

        VersionInfoCard(rom = rom)
            }
        }

        Spacer(Modifier.height(20.dp))
        OutlinedButton(
            onClick = onLockAndReturnToElder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Text(
                text = if (hasAdminPin) "锁上并返回长辈首页" else "返回长辈首页",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.BrandDark
            )
        }
        Spacer(Modifier.height(44.dp))
        }
    }
}

@Composable
private fun NotificationCleanerRow(
    item: NotificationMuteCandidate,
    handledLocally: Boolean,
    emphasizeAction: Boolean,
    onToggleHandled: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isSysDisabled = item.systemNotifState == AppNotifState.DISABLED
    val isDone = isSysDisabled || handledLocally
    val statusText = when {
        isSysDisabled -> "✓ 系统已关闭通知"
        handledLocally -> "✓ 已去设置过（点此可取消标记）"
        item.systemNotifState == AppNotifState.ENABLED -> "● 通知开启中（高发广告，建议关闭）"
        item.isHighSpam -> "高发广告推送软件（建议关闭）"
        else -> "普通第三方软件（按需处理）"
    }
    val statusColor = when {
        isDone -> UiTokens.BrandDark
        item.isHighSpam -> UiTokens.Warn
        else -> UiTokens.TextSecondary
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(enabled = !isSysDisabled) { onToggleHandled() }
        ) {
            Text(item.appName, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
            Text(text = statusText, fontSize = 12.5.sp, color = statusColor, fontWeight = if (isDone) FontWeight.SemiBold else FontWeight.Normal)
        }
        Spacer(Modifier.width(8.dp))
        if (isDone) {
            OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("复查", fontSize = 13.sp, color = UiTokens.BrandDark, fontWeight = FontWeight.Bold)
            }
        } else {
            Button(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (emphasizeAction) UiTokens.Warn else UiTokens.TextSecondary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (emphasizeAction) "关通知" else "去设置", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AntiPitfallCheckItem(
    checked: Boolean,
    title: String,
    desc: String,
    actionText: String?,
    onToggle: () -> Unit,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (checked) UiTokens.BrandDark else UiTokens.TextPrimary
            )
            Text(desc, fontSize = 12.5.sp, color = UiTokens.TextSecondary)
        }
        if (actionText != null) {
            TextButton(onClick = onAction) {
                Text(actionText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
            }
        }
    }
}


@Composable
private fun DiagLogCard(
    cfg: GuardConfig,
    lastRunDiagLine: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("清缓存诊断日志（离线排错）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Text(
                        text = lastRunDiagLine ?: "纯本地记录每步点击与耗时，出问题导出发出来一眼定位",
                        fontSize = 12.5.sp,
                        color = if (lastRunDiagLine != null) UiTokens.BrandDark else UiTokens.TextSecondary,
                        fontWeight = if (lastRunDiagLine != null) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起" else "查看", fontWeight = FontWeight.Bold)
                }
            }
            if (expanded) {
                DiagLogExpandedBody(
                    cfg = cfg,
                    onExport = {
                        scope.launch {
                            val (ok, pathOrErr) = withContext(Dispatchers.IO) {
                                CleanDiagLogger.exportNow(context)
                            }
                            GuardStore.postBanner(
                                if (ok) "诊断日志已导出至：$pathOrErr" else "导出失败：$pathOrErr"
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun DiagLogExpandedBody(
    cfg: GuardConfig,
    onExport: () -> Unit
) {
    val context = LocalContext.current
    val diagLines by CleanDiagLogger.lines.collectAsState()

    Spacer(Modifier.height(8.dp))
    GuardRow(
        "自动追加日志到 Download 文件夹",
        "文件名为 ParentSuperGuard-diag-日期.txt（含本机应用名，排查完请删除）",
        cfg.exportDiagToDownload
    ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(exportDiagToDownload = it)) }

    HorizontalDivider(color = UiTokens.CardBorder)

    GuardRow(
        "超时抓拍设置页按钮摘要（免 ADB 适配新机型）",
        "仅在系统设置页超时未命中时记录按钮文案，绝不读取任何个人软件",
        cfg.captureTimeoutUiSnapshot
    ) { GuardStore.saveConfig(context, GuardStore.config.value.copy(captureTimeoutUiSnapshot = it)) }

    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("ParentSuperGuardDiag", CleanDiagLogger.getFullText()))
                GuardStore.postBanner("已复制全部诊断日志（共 ${diagLines.size} 条）到剪贴板。")
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("复制日志", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onExport,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("导出文件", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
        }
        TextButton(
            onClick = {
                CleanDiagLogger.clear(context)
                GuardStore.postBanner("已清空诊断日志。")
            }
        ) {
            Text("清空", fontSize = 13.sp, color = UiTokens.Danger)
        }
    }

    Spacer(Modifier.height(8.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = UiTokens.PageBg)
    ) {
        val preview = if (diagLines.isEmpty()) {
            "暂无日志，执行一次清理后会记录每一步状态。"
        } else {
            "共 ${diagLines.size} 条（仅显示最近 25 条）：\n" + diagLines.takeLast(25).joinToString("\n")
        }
        Text(
            text = preview,
            modifier = Modifier.padding(12.dp),
            fontSize = 11.5.sp,
            color = UiTokens.TextPrimary
        )
    }
}


@Composable
private fun VersionInfoCard(rom: RomFamily) {
    val context = LocalContext.current
    val (verName, verCode) = remember {
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            Pair(pi.versionName ?: "9.2", code)
        } catch (_: Exception) {
            Pair("9.2", 0L)
        }
    }
    val summaryText = "安心超级卫士 v$verName (code=$verCode) · ${rom.displayName} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text("版本信息 · v$verName (Build $verCode)", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${rom.displayName} · Android ${Build.VERSION.RELEASE} · 零联网开源版",
                    fontSize = 12.5.sp,
                    color = UiTokens.TextSecondary
                )
            }
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("ParentSuperGuardVersion", summaryText))
                    GuardStore.postBanner("已复制版本信息：$summaryText")
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("复制信息", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


@Composable
private fun SilentCleanAndWidgetCard(
    context: Context,
    hasAdbSilent: Boolean
) {
    val widgetManager = remember { AppWidgetManager.getInstance(context) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("无感清理与桌面组件", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary, modifier = Modifier.weight(1f))
                Text(
                    text = if (hasAdbSilent) "✓ 无感已激活" else "未授权",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasAdbSilent) UiTokens.BrandDark else UiTokens.TextSecondary
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (hasAdbSilent) {
                    "已获得 ADB 无感权限（重启永久有效）：家长点一下清理即可自动静默开无障碍、清完自动关，彻底告别 10 秒警告且不惹银行风控！"
                } else {
                    "手机插一次电脑跑完下面这行 ADB 命令（免 Root、重启不失效），即可实现清理前静默开无障碍、清完静默关，家长再也不用看 10 秒警告！"
                },
                fontSize = 13.sp,
                color = UiTokens.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("PSG_ADB_CMD", SecureAccessibilityHelper.ADB_GRANT_BOTH_COMMAND))
                        GuardStore.postBanner("已复制一键 ADB 授权命令（附带统计权限），在电脑终端粘贴运行即可。")
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("复制 ADB 命令", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                }
                Button(
                    onClick = {
                        val provider = ComponentName(context, CleanQuickWidgetProvider::class.java)
                        val pinned = try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && widgetManager?.isRequestPinAppWidgetSupported == true) {
                                widgetManager.requestPinAppWidget(provider, null, null)
                            } else false
                        } catch (_: Exception) {
                            false
                        }
                        if (pinned) {
                            GuardStore.postBanner("已发起添加「手机一键安全清理」桌面小组件，请在弹窗中确认添加。")
                        } else {
                            GuardStore.postBanner("请长按手机桌面空白处 → 添加小组件 → 找到「安心超级卫士 · 手机一键安全清理」拖到首页。")
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.BrandDark)
                ) {
                    Text("加到桌面首页", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ApkResidueCleanerCard(onRefresh: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var scanningApks by remember { mutableStateOf(false) }
    var deletingApks by remember { mutableStateOf(false) }
    var apkList by remember { mutableStateOf<List<ApkResidueItem>>(emptyList()) }
    var expandAllApks by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showConfirmDelete by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    fun scanNow() {
        if (scanningApks) return
        scanningApks = true
        scope.launch {
            val found = try { ApkResidueScanner.scanResidueApks() } finally { scanningApks = false }
            apkList = found
            // F1 修复：默认全不选，彻底杜绝隐藏行被误删；用户可手动勾选或点「全选可见」
            selectedPaths = emptySet()
        }
    }

    if (showConfirmDelete) {
        val selectedItems = apkList
            .filter { it.absolutePath in selectedPaths }
            .sortedByDescending { it.lastModifiedMs }
        val selectedTotalBytes = selectedItems.sumOf { it.sizeBytes }
        val previewNames = selectedItems.take(10).joinToString("\n") { "• ${it.fileName}" }
        val moreSuffix = if (selectedItems.size > 10) "\n…等共 ${selectedItems.size} 个安装包" else ""
        val newestDate = selectedItems.firstOrNull()?.lastModifiedMs?.takeIf { it > 0L }?.let { dateFormatter.format(Date(it)) }
        val oldestDate = selectedItems.lastOrNull()?.lastModifiedMs?.takeIf { it > 0L }?.let { dateFormatter.format(Date(it)) }
        val dateRangeLine = if (newestDate != null && oldestDate != null) {
            if (newestDate == oldestDate) "文件日期：$newestDate" else "日期范围：$oldestDate 至 $newestDate"
        } else ""

        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("确认删除选中的 ${selectedItems.size} 个旧安装包？", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "共释放 ${SystemScanner.formatBytes(selectedTotalBytes)}（不会卸载已装好的软件，绝不碰照片和微信聊天）。",
                        fontSize = 13.5.sp,
                        color = UiTokens.TextPrimary
                    )
                    if (dateRangeLine.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(dateRangeLine, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.TextSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = previewNames + moreSuffix,
                        fontSize = 12.5.sp,
                        color = UiTokens.TextPrimary
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !deletingApks,
                    onClick = {
                        if (deletingApks) return@Button
                        showConfirmDelete = false
                        deletingApks = true
                        val toDelete = selectedPaths
                        scope.launch {
                            val (cnt, freed) = try {
                                ApkResidueScanner.deleteSelectedApks(context, toDelete)
                            } finally {
                                deletingApks = false
                            }
                            GuardStore.postBanner("已清理 $cnt 个残留安装包，释放空间 ${SystemScanner.formatBytes(freed)}。")
                            scanNow()
                            onRefresh()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                ) {
                    Text("确认删除", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) { Text("取消") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("残留安装包（.apk）清理", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Text("只扫描系统下载、微信下载与浏览器下载目录中的 .apk，绝不碰照片和文档", fontSize = 13.sp, color = UiTokens.TextSecondary)
                }
                TextButton(
                    onClick = {
                        expanded = !expanded
                        if (expanded && apkList.isEmpty()) scanNow()
                    }
                ) {
                    Text(if (expanded) "收起" else "扫描", fontWeight = FontWeight.Bold)
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                if (scanningApks) {
                    Text("正在扫描下载目录中的旧安装包...", fontSize = 14.sp, color = UiTokens.TextSecondary)
                } else if (apkList.isEmpty()) {
                    Text("没有发现残留的 .apk 安装包（需在权限中心开启文件清理权限才可扫描下载目录）。", fontSize = 13.5.sp, color = UiTokens.BrandDark)
                } else {
                    val visibleApks = if (expandAllApks) apkList else apkList.take(APK_VISIBLE_LIMIT)
                    val visiblePathSet = visibleApks.map { it.absolutePath }.toSet()
                    val allVisibleSelected = visiblePathSet.isNotEmpty() && visiblePathSet.all { it in selectedPaths }
                    val totalSize = apkList.filter { it.absolutePath in selectedPaths }.sumOf { it.sizeBytes }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "按时间从新到旧排序（共 ${apkList.size} 个，已选 ${selectedPaths.size} 个）",
                            fontSize = 12.5.sp,
                            color = UiTokens.TextSecondary
                        )
                        TextButton(
                            onClick = {
                                selectedPaths = if (allVisibleSelected) {
                                    selectedPaths - visiblePathSet
                                } else {
                                    selectedPaths + visiblePathSet
                                }
                            }
                        ) {
                            Text(if (allVisibleSelected) "取消可见" else "全选可见的 ${visibleApks.size} 个", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    visibleApks.forEach { item ->
                        val checked = item.absolutePath in selectedPaths
                        val dateLabel = if (item.lastModifiedMs > 0L) " · ${dateFormatter.format(Date(item.lastModifiedMs))}" else ""
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedPaths = if (checked) selectedPaths - item.absolutePath else selectedPaths + item.absolutePath
                                }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.fileName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                                Text(
                                    text = "${item.folderHint} · ${SystemScanner.formatBytes(item.sizeBytes)}$dateLabel",
                                    fontSize = 12.5.sp,
                                    color = UiTokens.TextSecondary
                                )
                            }
                        }
                        HorizontalDivider(color = UiTokens.Divider)
                    }
                    if (apkList.size > APK_VISIBLE_LIMIT) {
                        TextButton(
                            onClick = { expandAllApks = !expandAllApks },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (expandAllApks) "收起安装包列表" else "展开全部安装包（共 ${apkList.size} 个）",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { scanNow() },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("重扫", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            enabled = selectedPaths.isNotEmpty(),
                            onClick = { showConfirmDelete = true },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                        ) {
                            Text(
                                text = if (selectedPaths.isEmpty()) "请先勾选要删的安装包" else "删除选中的 ${selectedPaths.size} 个（${SystemScanner.formatBytes(totalSize)}）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmergencyContactCard(
    currentName: String,
    currentPhone: String
) {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var nameInput by remember(currentName) { mutableStateOf(currentName) }
    var phoneInput by remember(currentPhone) { mutableStateOf(currentPhone) }

    if (showDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showDialog = false },
            title = { Text("设置长辈紧急联系号码", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("设置后，长辈主页「防诈骗急救」卡片会出现一键打给您的按钮（仅调起系统拨号盘，不申请通话和通讯录权限）。", fontSize = 13.5.sp, color = UiTokens.TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { if (it.length <= 12) nameInput = it },
                        label = { Text("称呼（如：儿子 / 女儿）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = CleanDecisionRules.sanitizePhoneNumber(it) },
                        label = { Text("手机号（留空则隐藏按钮）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        GuardStore.saveEmergencyContact(context, nameInput, phoneInput)
                        GuardStore.postBanner(if (phoneInput.isBlank()) "已清除紧急联系号码。" else "已保存紧急联系人：$nameInput ($phoneInput)")
                        showDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text("紧急联系孩子号码", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                Text(
                    text = if (currentPhone.isNotBlank()) "当前已设：打给$currentName ($currentPhone)" else "未设置：设好后家长遇到可疑电话可一键打给您核实",
                    fontSize = 13.sp,
                    color = UiTokens.TextSecondary
                )
            }
            OutlinedButton(
                onClick = {
                    nameInput = currentName
                    phoneInput = currentPhone
                    showDialog = true
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (currentPhone.isNotBlank()) "修改" else "设置", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WhitelistBackupCard(onRefresh: () -> Unit) {
    val context = LocalContext.current
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importErr by remember { mutableStateOf<String?>(null) }

    if (showImportDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = {
                showImportDialog = false
                importErr = null
            },
            title = { Text("导入白名单与配置备份", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("粘贴从另一台手机导出的 JSON 文本，将自动合并个人保护名单与核心开关（不会覆盖内置铁壁白名单）。", fontSize = 13.sp, color = UiTokens.TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = {
                            importText = it
                            importErr = null
                        },
                        label = { Text("粘贴备份 JSON") },
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (importErr != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(importErr ?: "", fontSize = 12.5.sp, color = UiTokens.Danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val (ok, msg) = GuardStore.importBackupJson(context, importText)
                        if (ok) {
                            GuardStore.postBanner(msg)
                            showImportDialog = false
                            importText = ""
                            importErr = null
                            onRefresh()
                        } else {
                            importErr = msg
                        }
                    }
                ) { Text("确认导入") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false; importErr = null }) { Text("取消") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("白名单与配置备份（双机同步）", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text("家里小米和 vivo 手机可一键同步自定义保护名单、联系人与开关", fontSize = 13.sp, color = UiTokens.TextSecondary)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val json = GuardStore.exportBackupJson()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ParentSuperGuardBackup", json))
                        GuardStore.postBanner("已复制配置备份 JSON 到剪贴板，可发给另一台手机导入。")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("复制导出", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("粘贴导入", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                }
            }
        }
    }
}


@Composable
private fun DeviceHealthOverviewCard(
    rom: RomFamily,
    snapshot: GuardSnapshot,
    batteryHealth: BatteryHealthInfo,
    permSnapshot: PermissionSnapshot,
    hasAdbSilent: Boolean,
    thirdPartyA11yCount: Int,
    hasDefaultHijack: Boolean,
    scanning: Boolean,
    onRefresh: () -> Unit,
    onJumpToAntiScam: () -> Unit
) {
    val context = LocalContext.current
    val freeRatioPct = if (snapshot.totalStorageBytes > 0L) {
        ((snapshot.availStorageBytes.toDouble() / snapshot.totalStorageBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    } else 0
    val tempStr = batteryHealth.tempCelsius?.let { String.format(Locale.CHINA, "%.1f℃", it) } ?: "--"
    val chargeTag = if (batteryHealth.isCharging) "充电中" else "未充电"
    val hasRisk = thirdPartyA11yCount > 0 || snapshot.highRiskRemoteCount > 0 || hasDefaultHijack || snapshot.suspectRogueCount > 0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("手机健康总览", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, color = UiTokens.BrandDark)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
                            val report = buildString {
                                val verTag = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "9.2" } catch (_: Exception) { "9.2" }
                                appendLine("【安心超级卫士 v$verTag 家庭巡检体检单】")
                                appendLine("巡检时间：$ts")
                                appendLine("设备机型：${Build.MANUFACTURER} ${Build.MODEL}（${rom.displayName} · Android ${Build.VERSION.RELEASE}）")
                                appendLine("剩余存储：${SystemScanner.formatBytes(snapshot.availStorageBytes)} ($freeRatioPct%)｜可清缓存：${SystemScanner.formatBytes(snapshot.totalCleanableBytes)}")
                                appendLine("电池健康：${batteryHealth.levelPercent}% · $tempStr（健康${batteryHealth.healthLabel} · ${batteryHealth.tempLabel} · $chargeTag）")
                                appendLine("权限状态：${if (hasAdbSilent) "ADB无感已激活" else "手动开关模式"}｜核心权限 ${permSnapshot.readyCount}/4")
                                append("反诈排查：第三方无障碍 $thirdPartyA11yCount 个｜高危远控 ${snapshot.highRiskRemoteCount} 个｜默认应用劫持 ${if (hasDefaultHijack) "有" else "无"}｜疑似流氓 ${snapshot.suspectRogueCount} 个｜近7天新装 ${snapshot.recentInstalledApps.size} 个")
                            }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("PSGHealthReport", report))
                            GuardStore.postBanner("已复制「家庭巡检体检单」到剪贴板，可直接粘贴留档或发给家人。")
                        }
                    ) {
                        Text("复制体检单", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                    }
                    TextButton(enabled = !scanning, onClick = onRefresh) {
                        Text(if (scanning) "体检中" else "刷新", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HealthMetricTile(
                    title = "剩余存储",
                    value = if (snapshot.totalStorageBytes > 0L) "${SystemScanner.formatBytes(snapshot.availStorageBytes)} ($freeRatioPct%)" else "--",
                    sub = if (snapshot.totalCleanableBytes > 0L) "可清 ${SystemScanner.formatBytes(snapshot.totalCleanableBytes)}" else "缓存很干净",
                    modifier = Modifier.weight(1f)
                )
                HealthMetricTile(
                    title = "电池与温度",
                    value = "${batteryHealth.levelPercent}% · $tempStr",
                    sub = "健康${batteryHealth.healthLabel} · ${batteryHealth.tempLabel} ($chargeTag)",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HealthMetricTile(
                    title = "清理与权限",
                    value = if (hasAdbSilent) "无感已激活" else "权限 ${permSnapshot.readyCount}/4",
                    sub = if (hasAdbSilent) "点一下自动开关无障碍" else "按需开启清缓存开关",
                    modifier = Modifier.weight(1f)
                )
                HealthMetricTile(
                    title = "反诈安全巡检",
                    value = when {
                        thirdPartyA11yCount > 0 -> "无障碍异常 $thirdPartyA11yCount 个"
                        snapshot.highRiskRemoteCount > 0 -> "远控风险 ${snapshot.highRiskRemoteCount} 个"
                        hasDefaultHijack -> "默认桌面/浏览器异常"
                        snapshot.suspectRogueCount > 0 -> "疑似流氓 ${snapshot.suspectRogueCount} 个"
                        else -> "未发现异常"
                    },
                    sub = if (hasRisk) "点此立刻排查 ›" else "近7天新装 ${snapshot.recentInstalledApps.size} 个",
                    valueColor = if (hasRisk) UiTokens.Danger else UiTokens.TextPrimary,
                    subColor = if (hasRisk) UiTokens.Danger else UiTokens.BrandDark,
                    modifier = Modifier.weight(1f).clickable { onJumpToAntiScam() }
                )
            }
        }
    }
}

@Composable
private fun HealthMetricTile(
    title: String,
    value: String,
    sub: String,
    valueColor: Color = UiTokens.TextPrimary,
    subColor: Color = UiTokens.BrandDark,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = UiTokens.PageBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(title, fontSize = 12.sp, color = UiTokens.TextSecondary, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
            Spacer(Modifier.height(2.dp))
            Text(sub, fontSize = 11.5.sp, color = subColor)
        }
    }
}

@Composable
private fun LargeMediaCleanerCard(onRefresh: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(CleanMediaCategory.LARGE_VIDEO) }
    var scanningMedia by remember { mutableStateOf(false) }
    var deletingMedia by remember { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var videoScanned by remember { mutableStateOf(false) }
    var screenshotScanned by remember { mutableStateOf(false) }
    var duplicateScanned by remember { mutableStateOf(false) }
    var videoList by remember { mutableStateOf<List<CleanMediaItem>>(emptyList()) }
    var screenshotList by remember { mutableStateOf<List<CleanMediaItem>>(emptyList()) }
    var duplicateGroups by remember { mutableStateOf<List<DuplicateFileGroup>>(emptyList()) }
    var expandAll by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showConfirmDelete by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }
    val duplicateFlatList = remember(duplicateGroups) { duplicateGroups.flatMap { it.duplicates } }
    val currentList = when (activeTab) {
        CleanMediaCategory.LARGE_VIDEO -> videoList
        CleanMediaCategory.SCREENSHOT -> screenshotList
        CleanMediaCategory.DUPLICATE -> duplicateFlatList
    }

    fun scanActiveTab(targetTab: CleanMediaCategory = activeTab) {
        scanJob?.cancel()
        scanningMedia = true
        var currentJob: Job? = null
        currentJob = scope.launch {
            try {
                when (targetTab) {
                    CleanMediaCategory.LARGE_VIDEO -> {
                        videoList = LargeMediaCleaner.scanLargeVideos()
                        videoScanned = true
                    }
                    CleanMediaCategory.SCREENSHOT -> {
                        screenshotList = LargeMediaCleaner.scanScreenshots()
                        screenshotScanned = true
                    }
                    CleanMediaCategory.DUPLICATE -> {
                        duplicateGroups = LargeMediaCleaner.scanDuplicateLargeFiles()
                        duplicateScanned = true
                    }
                }
                if (scanJob === currentJob && activeTab == targetTab) {
                    selectedPaths = emptySet()
                    expandAll = false
                }
            } finally {
                // P2-3 修复：严格按协程实例身份判断，绝不被旧任务的 finally 覆盖成假空态
                if (scanJob === currentJob) {
                    scanningMedia = false
                }
            }
        }
        scanJob = currentJob
    }

    if (showConfirmDelete) {
        val selectedItems = currentList
            .filter { it.absolutePath in selectedPaths }
            .sortedByDescending { it.lastModifiedMs }
        val selectedTotalBytes = selectedItems.sumOf { it.sizeBytes }
        val previewNames = selectedItems.take(10).joinToString("\n") { "• ${it.fileName} (${SystemScanner.formatBytes(it.sizeBytes)})" }
        val moreSuffix = if (selectedItems.size > 10) "\n…等共 ${selectedItems.size} 个文件" else ""
        val newestDate = selectedItems.firstOrNull()?.lastModifiedMs?.takeIf { it > 0L }?.let { dateFormatter.format(Date(it)) }
        val oldestDate = selectedItems.lastOrNull()?.lastModifiedMs?.takeIf { it > 0L }?.let { dateFormatter.format(Date(it)) }
        val dateRangeLine = if (newestDate != null && oldestDate != null) {
            if (newestDate == oldestDate) "文件日期：$newestDate" else "日期范围：$oldestDate 至 $newestDate"
        } else ""

        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("确认删除选中的 ${selectedItems.size} 个文件？", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "删除后将释放约 ${SystemScanner.formatBytes(selectedTotalBytes)}，此操作无法恢复，请确认不需要后再删除。",
                        fontSize = 13.5.sp,
                        color = UiTokens.DangerDark,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (dateRangeLine.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(dateRangeLine, fontSize = 12.5.sp, color = UiTokens.TextSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(previewNames + moreSuffix, fontSize = 12.5.sp, color = UiTokens.TextPrimary)
                }
            },
            confirmButton = {
                Button(
                    enabled = !deletingMedia,
                    onClick = {
                        if (deletingMedia) return@Button
                        showConfirmDelete = false
                        deletingMedia = true
                        val toDelete = selectedPaths
                        val tabCopy = activeTab
                        scope.launch {
                            val (cnt, freed) = try {
                                LargeMediaCleaner.deleteSelectedMedia(context, toDelete)
                            } finally {
                                deletingMedia = false
                            }
                            GuardStore.postBanner("已安全清理 $cnt 个大文件/截屏，释放空间 ${SystemScanner.formatBytes(freed)}。")
                            if (activeTab == tabCopy) {
                                scanActiveTab(tabCopy)
                            } else {
                                when (tabCopy) { CleanMediaCategory.LARGE_VIDEO -> videoScanned = false; CleanMediaCategory.SCREENSHOT -> screenshotScanned = false; CleanMediaCategory.DUPLICATE -> duplicateScanned = false }
                            }
                            onRefresh()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                ) {
                    Text("确认删除", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) { Text("取消") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("大视频、截屏与重复文件清理", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Text("专清大视频、多余截屏与微信重复保存的副本，可先预览再勾选删除，绝不碰普通相册照片", fontSize = 13.sp, color = UiTokens.TextSecondary)
                }
                TextButton(
                    onClick = {
                        expanded = !expanded
                        val alreadyScanned = when (activeTab) { CleanMediaCategory.LARGE_VIDEO -> videoScanned; CleanMediaCategory.SCREENSHOT -> screenshotScanned; CleanMediaCategory.DUPLICATE -> duplicateScanned }
                        if (expanded && !alreadyScanned) scanActiveTab(activeTab)
                    }
                ) {
                    Text(if (expanded) "收起" else "扫描", fontWeight = FontWeight.Bold)
                }
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CleanMediaCategory.LARGE_VIDEO to "大视频",
                        CleanMediaCategory.SCREENSHOT to "误触截屏",
                        CleanMediaCategory.DUPLICATE to "重复文件"
                    ).forEach { (cat, label) ->
                        val selected = activeTab == cat
                        Button(
                            onClick = {
                                if (activeTab != cat) {
                                    activeTab = cat
                                    selectedPaths = emptySet()
                                    expandAll = false
                                    val scanned = when (cat) {
                                        CleanMediaCategory.LARGE_VIDEO -> videoScanned
                                        CleanMediaCategory.SCREENSHOT -> screenshotScanned
                                        CleanMediaCategory.DUPLICATE -> duplicateScanned
                                    }
                                    if (!scanned) scanActiveTab(cat) else { scanJob?.cancel(); scanJob = null; scanningMedia = false }
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) UiTokens.BrandDark else UiTokens.Divider
                            )
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                color = if (selected) Color.White else UiTokens.TextSecondary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (scanningMedia) {
                    Text("正在扫描，请稍候...", fontSize = 14.sp, color = UiTokens.TextSecondary)
                } else if (currentList.isEmpty()) {
                    Text(
                        text = when (activeTab) {
                            CleanMediaCategory.LARGE_VIDEO -> "未发现大于 50MB 的视频文件（需在权限中心开启文件清理权限）。"
                            CleanMediaCategory.SCREENSHOT -> "未发现截屏图片（需在权限中心开启文件清理权限）。"
                            CleanMediaCategory.DUPLICATE -> "未发现重复保存的大视频副本（≥5MB），没有重复占空间！"
                        },
                        fontSize = 13.5.sp,
                        color = UiTokens.BrandDark
                    )
                } else {
                    val visibleItems = if (expandAll) currentList else currentList.take(MEDIA_VISIBLE_LIMIT)
                    val visiblePathSet = visibleItems.map { it.absolutePath }.toSet()
                    val allVisibleSelected = visiblePathSet.isNotEmpty() && visiblePathSet.all { it in selectedPaths }
                    val totalSize = currentList.filter { it.absolutePath in selectedPaths }.sumOf { it.sizeBytes }

                    if (activeTab == CleanMediaCategory.DUPLICATE && duplicateGroups.isNotEmpty()) {
                        val reclaimableTotal = currentList.sumOf { it.sizeBytes }
                        Text(
                            text = "已自动保留每组最新 1 份，下方仅列出 ${duplicateGroups.size} 组共 ${currentList.size} 个可安全删除的多余副本（共约 ${SystemScanner.formatBytes(reclaimableTotal)}）。",
                            fontSize = 12.5.sp,
                            color = UiTokens.BrandDark,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "共 ${currentList.size} 个，已选 ${selectedPaths.size} 个",
                            fontSize = 12.5.sp,
                            color = UiTokens.TextSecondary
                        )
                        TextButton(
                            onClick = {
                                selectedPaths = if (allVisibleSelected) {
                                    selectedPaths - visiblePathSet
                                } else {
                                    selectedPaths + visiblePathSet
                                }
                            }
                        ) {
                            Text(if (allVisibleSelected) "取消可见" else "全选可见的 ${visibleItems.size} 个", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    visibleItems.forEach { item ->
                        val checked = item.absolutePath in selectedPaths
                        val dateLabel = if (item.lastModifiedMs > 0L) " · ${dateFormatter.format(Date(item.lastModifiedMs))}" else ""
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedPaths = if (checked) selectedPaths - item.absolutePath else selectedPaths + item.absolutePath
                                }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.fileName, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary, maxLines = 1)
                                Text(
                                    text = "${item.folderHint} · ${SystemScanner.formatBytes(item.sizeBytes)}$dateLabel",
                                    fontSize = 12.sp,
                                    color = UiTokens.TextSecondary
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (!LargeMediaCleaner.openPreviewSafely(context, item)) {
                                        GuardStore.postBanner("未找到可预览该文件的系统相册或播放器。")
                                    }
                                }
                            ) {
                                Text("预览", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                            }
                        }
                        HorizontalDivider(color = UiTokens.Divider)
                    }

                    if (currentList.size > MEDIA_VISIBLE_LIMIT) {
                        TextButton(
                            onClick = { expandAll = !expandAll },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (expandAll) "收起列表" else "展开全部（共 ${currentList.size} 个）",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { scanActiveTab(activeTab) },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("重扫", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            enabled = selectedPaths.isNotEmpty(),
                            onClick = { showConfirmDelete = true },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                        ) {
                            Text(
                                text = if (selectedPaths.isEmpty()) "请先勾选要删的文件" else "删除选中的 ${selectedPaths.size} 个（${SystemScanner.formatBytes(totalSize)}）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyInfoEditorCard(
    currentAddress: String,
    currentWifiName: String,
    currentWifiPassword: String,
    currentMedicalNote: String
) {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var addrInput by remember(currentAddress) { mutableStateOf(currentAddress) }
    var wifiNameInput by remember(currentWifiName) { mutableStateOf(currentWifiName) }
    var wifiPassInput by remember(currentWifiPassword) { mutableStateOf(currentWifiPassword) }
    var medicalInput by remember(currentMedicalNote) { mutableStateOf(currentMedicalNote) }

    if (showDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showDialog = false },
            title = { Text("编辑家庭常用大字卡（纯本地）", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "填写后，家长在首页点「家庭大字卡」即可全屏展示超大字体，方便打车给司机看住址或给亲戚连家里 Wi-Fi。仅存本机，绝不联网上传。",
                        fontSize = 13.sp,
                        color = UiTokens.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = addrInput,
                        onValueChange = { if (it.length <= 120) addrInput = it },
                        label = { Text("家庭住址（选填）") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = wifiNameInput,
                        onValueChange = { if (it.length <= 48) wifiNameInput = it },
                        label = { Text("家里 Wi-Fi 名称（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = wifiPassInput,
                        onValueChange = { if (it.length <= 48) wifiPassInput = it },
                        label = { Text("家里 Wi-Fi 密码（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = medicalInput,
                        onValueChange = { if (it.length <= 160) medicalInput = it },
                        label = { Text("医疗备忘：血型/过敏史/慢病常用药（选填）") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        GuardStore.saveFamilyInfoCard(context, addrInput, wifiNameInput, wifiPassInput, medicalInput)
                        GuardStore.postBanner("已保存家庭大字卡信息（纯本地存储）。")
                        showDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消") }
            }
        )
    }

    val filledParts = buildList {
        if (currentAddress.isNotBlank()) add("住址")
        if (currentWifiName.isNotBlank()) add("Wi-Fi($currentWifiName)")
        if (currentMedicalNote.isNotBlank()) add("医疗备忘")
    }
    val summary = if (filledParts.isNotEmpty()) {
        "已填写：${filledParts.joinToString("、")}"
    } else {
        "未填写：可填入家庭住址、Wi-Fi 密码与医疗备忘，方便家长一键大字展示"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text("家庭信息卡内容设置", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                Text(summary, fontSize = 13.sp, color = UiTokens.TextSecondary)
            }
            OutlinedButton(
                onClick = {
                    addrInput = currentAddress
                    wifiNameInput = currentWifiName
                    wifiPassInput = currentWifiPassword
                    medicalInput = currentMedicalNote
                    showDialog = true
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (filledParts.isNotEmpty()) "修改" else "填写", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


@Composable
private fun RemoteScamAuditCard(
    remoteApps: List<InstalledAppAuditItem>,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val hasRisk = remoteApps.isNotEmpty()
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (hasRisk) UiTokens.DangerSoft else UiTokens.CardBg
        ),
        border = BorderStroke(1.dp, if (hasRisk) UiTokens.DangerBorder else UiTokens.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = if (hasRisk) "发现 ${remoteApps.size} 个高危远控 / 屏幕共享软件" else "未发现高危远控 / 屏幕共享软件",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (hasRisk) UiTokens.DangerDark else UiTokens.BrandDark
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (hasRisk) {
                    "“百万保障 / 客服退款 / 安全账户”骗局最常诱导长辈装这类远控或会议软件偷看验证码。如果不是您本人安装用来远程帮父母的，请立刻卸载！"
                } else {
                    "已排查向日葵、ToDesk、AnyDesk、TeamViewer、AirDroid、RustDesk 及常见涉诈「屏幕共享 / 银联会议 / 客服共享」马甲，当前安全。"
                },
                fontSize = 13.sp,
                color = if (hasRisk) UiTokens.DangerDark else UiTokens.BrandDark
            )
            if (hasRisk) {
                Spacer(Modifier.height(10.dp))
                remoteApps.forEach { app ->
                    val timeStr = if (app.firstInstallTimeMs > 0L) "装于 ${dateFmt.format(Date(app.firstInstallTimeMs))}" else app.packageName
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(app.appName, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                            Text(timeStr, fontSize = 12.sp, color = UiTokens.TextSecondary)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        GuardStore.toggleCustomProtected(context, app.packageName)
                                        GuardStore.postBanner("已将「${app.appName}」标为子女自用安全软件（加入个人保护名单）。")
                                        onRefresh()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("子女自用·标安全", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                                }
                                Button(
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_DELETE).apply {
                                                data = Uri.parse("package:${app.packageName}")
                                            })
                                        } catch (_: Exception) {}
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                                ) {
                                    Text("立即卸载", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentInstallRadarCard(
    recentApps: List<InstalledAppAuditItem>,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    var userToggled by remember { mutableStateOf(false) }
    var manualExpanded by remember { mutableStateOf(false) }
    var expandAllRecent by remember { mutableStateOf(false) }
    val expanded = if (userToggled) manualExpanded else recentApps.isNotEmpty()
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("最近 7 天新装软件（${recentApps.size} 个）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    Text("一眼核对家长这周有没有手滑误装陌生软件", fontSize = 13.sp, color = UiTokens.TextSecondary)
                }
                TextButton(
                    onClick = {
                        userToggled = true
                        manualExpanded = !expanded
                    }
                ) {
                    Text(if (expanded) "收起" else "查看", fontWeight = FontWeight.Bold)
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                if (recentApps.isEmpty()) {
                    Text("最近 7 天没有新安装的第三方软件，很稳！", fontSize = 13.5.sp, color = UiTokens.BrandDark)
                } else {
                    val visibleRecent = if (expandAllRecent) recentApps else recentApps.take(RECENT_VISIBLE_LIMIT)
                    visibleRecent.forEach { app ->
                        val timeText = if (app.firstInstallTimeMs > 0L) dateFmt.format(Date(app.firstInstallTimeMs)) else "近期"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.appName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                                Text(
                                    text = "安装于 $timeText" + when {
                                        app.isHighRiskRemote -> " · 高危远控/共享"
                                        app.isSuspectRogue -> " · 疑似流氓马甲"
                                        app.isStrictProtected -> " · 已保护"
                                        else -> ""
                                    },
                                    fontSize = 12.5.sp,
                                    color = if (app.isHighRiskRemote || app.isSuspectRogue) UiTokens.Danger else UiTokens.TextSecondary
                                )
                            }
                            if (!app.isBuiltInStrict) {
                                if (!app.isCustomLocked) {
                                    TextButton(
                                        onClick = {
                                            GuardStore.toggleCustomProtected(context, app.packageName)
                                            GuardStore.postBanner("已将「${app.appName}」加入个人保护名单。")
                                            onRefresh()
                                        }
                                    ) {
                                        Text("加保护", fontSize = 12.5.sp, color = UiTokens.BrandDark, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (!app.isTrustedRegular) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_DELETE).apply {
                                                    data = Uri.parse("package:${app.packageName}")
                                                })
                                            } catch (_: Exception) {}
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("卸载", fontSize = 12.5.sp, color = UiTokens.Danger, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = UiTokens.Divider)
                    }
                    if (recentApps.size > RECENT_VISIBLE_LIMIT) {
                        TextButton(
                            onClick = { expandAllRecent = !expandAllRecent },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (expandAllRecent) "收起新装列表" else "展开全部新装软件（共 ${recentApps.size} 个）",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun ThirdPartyA11yAuditCard(
    items: List<ThirdPartyAccessibilityItem>,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val hasRisk = items.isNotEmpty()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (hasRisk) UiTokens.DangerSoft else UiTokens.CardBg
        ),
        border = BorderStroke(1.dp, if (hasRisk) UiTokens.DangerBorder else UiTokens.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = if (hasRisk) "发现 ${items.size} 个第三方软件开启了无障碍" else "第三方无障碍权限安检通过",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (hasRisk) UiTokens.DangerDark else UiTokens.BrandDark
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (hasRisk) {
                    "“黑屏盗刷 / 自动输密码”电诈核心就是诱骗开启陌生软件无障碍。若非您本人常用工具（如 GKD/李跳跳），请立刻去系统无障碍里关掉！"
                } else {
                    "当前没有未知第三方软件常驻无障碍服务，手机防黑屏盗刷状态安全。"
                },
                fontSize = 13.sp,
                color = if (hasRisk) UiTokens.DangerDark else UiTokens.BrandDark
            )
            if (hasRisk) {
                Spacer(Modifier.height(8.dp))
                items.forEach { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = UiTokens.CardBg),
        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(item.appName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                            Text(item.packageName, fontSize = 12.sp, color = UiTokens.TextSecondary)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        GuardStore.toggleCustomProtected(context, item.packageName)
                                        GuardStore.postBanner("已将「${item.appName}」标为子女自用安全软件。")
                                        onRefresh()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("子女自用·标安全", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                                }
                                Button(
                                    onClick = {
                                        try { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                                ) {
                                    Text("去无障碍关闭", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultAppHijackCard(report: DefaultAppAuditReport) {
    val context = LocalContext.current
    val hasRisk = report.hasAnyHijack
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (hasRisk) UiTokens.WarnSoft else UiTokens.CardBg
        ),
        border = BorderStroke(1.dp, if (hasRisk) UiTokens.WarnBorder else UiTokens.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (hasRisk) "默认桌面或浏览器疑被第三方替换" else "默认桌面与浏览器正常",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasRisk) UiTokens.Warn else UiTokens.TextPrimary
                    )
                    Text(
                        text = "默认桌面：${report.homeAppName}${if (report.homeSuspicious) "（非原厂）" else "（正常）"}\n" +
                            "默认浏览器：${report.browserAppName}${if (report.browserSuspicious) "（陌生第三方）" else "（正常）"}",
                        fontSize = 13.sp,
                        color = if (hasRisk) UiTokens.Warn else UiTokens.TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = { SecurityAuditTools.openDefaultAppsSettings(context) },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (hasRisk) "去恢复原厂" else "去核对", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
