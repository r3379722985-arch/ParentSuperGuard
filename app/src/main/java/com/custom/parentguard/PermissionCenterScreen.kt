package com.custom.parentguard

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun PermissionCenterScreen(
    rom: RomFamily,
    permState: PermissionSnapshot,
    resumeTick: Int = 0,
    hideChildTabOnHome: Boolean = true,
    onRequestExternalFiles: () -> Unit,
    onMarkRestrictedDone: () -> Unit,
    onFinishAndEnterHome: () -> Unit,
    onOpenChildMode: () -> Unit = {}
) {
    val context = LocalContext.current
    val nextStep = PermissionStepPlanner.nextRecommendedStep(permState)
    val remainingSteps = PermissionStepPlanner.remainingChainStepsCount(permState)

    // 连续授权接力状态（抗旋转屏/内存回收）
    var chainActive by rememberSaveable { mutableStateOf(false) }
    var lastLaunchedStepName by rememberSaveable { mutableStateOf<String?>(null) }
    var chainNotice by remember { mutableStateOf<String?>(null) }

    val latestPermState by rememberUpdatedState(permState)

    BackHandler(enabled = true) {
        if (chainActive) {
            chainActive = false
            lastLaunchedStepName = null
            chainNotice = "已暂停连续授权。"
        } else {
            onFinishAndEnterHome()
        }
    }

    fun openUsageStats() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                )
                return
            } catch (_: Exception) {
            }
        }
        try {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    fun openAppDetailsForRestricted() {
        onMarkRestrictedDone()
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            })
        } catch (_: Exception) {}
    }

    fun openAccessibilitySettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    fun openUnknownAppSources() {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
        } catch (_: Exception) {
            try { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (_: Exception) {}
        }
    }

    fun launchStep(step: PermissionActionStep, continueChain: Boolean) {
        if (step == PermissionActionStep.ALL_DONE) {
            chainActive = false
            lastLaunchedStepName = null
            onFinishAndEnterHome()
            return
        }
        chainActive = continueChain
        lastLaunchedStepName = if (continueChain) step.name else null
        chainNotice = null
        when (step) {
            PermissionActionStep.USAGE_STATS -> openUsageStats()
            PermissionActionStep.RESTRICTED_SETTINGS -> openAppDetailsForRestricted()
            PermissionActionStep.CLEAN_ACCESSIBILITY -> openAccessibilitySettings()
            PermissionActionStep.EXTERNAL_FILES -> onRequestExternalFiles()
            PermissionActionStep.ALL_DONE -> Unit
        }
    }

    // 返回本页时自动接力推进下一项权限（若用户未开启直接返回则自动暂停，绝不死循环）
    LaunchedEffect(resumeTick) {
        if (resumeTick <= 0 || !chainActive) return@LaunchedEffect
        val launched = lastLaunchedStepName?.let {
            try { PermissionActionStep.valueOf(it) } catch (_: Exception) { null }
        } ?: return@LaunchedEffect

        // 等待系统完成权限刷新；小米/vivo 开启无障碍后绑定 onServiceConnected 常需 500~1500ms，
        // 若系统设置已勾选（cleanServiceZombie）则耐心轮询最多 2.1 秒，避免误判“未开启”而中断接力
        delay(350L)
        if (launched == PermissionActionStep.CLEAN_ACCESSIBILITY) {
            var waitedMs = 0
            while (chainActive && !latestPermState.cleanServiceRunning && latestPermState.cleanServiceZombie && waitedMs < 1800) {
                delay(150L)
                waitedMs += 150
            }
        }
        if (!chainActive) return@LaunchedEffect

        val freshNext = PermissionStepPlanner.nextRecommendedStep(latestPermState)
        when (PermissionStepPlanner.decideChainOnResume(chainActive, launched, freshNext)) {
            ChainResumeDecision.COMPLETE_ALL -> {
                chainActive = false
                lastLaunchedStepName = null
                chainNotice = "全部权限已连续开启完成，点下方按钮即可进入首页。"
            }
            ChainResumeDecision.PAUSE_STEP_INCOMPLETE -> {
                chainActive = false
                lastLaunchedStepName = null
                chainNotice = "上一步似乎还没打开，已自动暂停连续跳转；如需继续点下方按钮即可。"
            }
            ChainResumeDecision.ADVANCE_TO_NEXT -> {
                val nextTitle = when (freshNext) {
                    PermissionActionStep.USAGE_STATS -> "使用情况权限"
                    PermissionActionStep.RESTRICTED_SETTINGS -> "解锁受限设置"
                    PermissionActionStep.CLEAN_ACCESSIBILITY -> "自动清缓存无障碍"
                    PermissionActionStep.EXTERNAL_FILES -> "缩略图与日志清理权限"
                    PermissionActionStep.ALL_DONE -> "完成"
                }
                chainNotice = "上一步已生效，马上自动跳转下一步：$nextTitle..."
                delay(500L)
                if (chainActive) {
                    launchStep(freshNext, continueChain = true)
                }
            }
            ChainResumeDecision.IDLE -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UiTokens.PageBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            NativeCard(contentPadding = 18.dp) {
                Text(
                    text = "权限配置",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = UiTokens.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "当前设备：${rom.displayName}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.BrandDark
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "系统限制免 Root 权限需逐页开启。点底部「一键连续授权」，每开完一项按返回即自动跳到下一项，全程接力。",
                    fontSize = 13.5.sp,
                    color = UiTokens.TextSecondary,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(14.dp))

                val progress = (permState.readyCount.toFloat() / 4f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = UiTokens.Brand,
                    trackColor = UiTokens.NeutralWell
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "已就绪 ${permState.readyCount} / 4 项",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.TextSecondary
                )

                // 居中大热区快捷按钮（远离右上角边缘，防边角触控失灵）
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            chainActive = false
                            lastLaunchedStepName = null
                            onOpenChildMode()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text("子女管理", color = UiTokens.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            chainActive = false
                            lastLaunchedStepName = null
                            onFinishAndEnterHome()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, UiTokens.BrandDark)
                    ) {
                        Text("进入首页", color = UiTokens.BrandDark, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    }
                }
            }

            if (!chainNotice.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = if (chainActive) UiTokens.BrandSoft else UiTokens.WarnSoft,
                    border = BorderStroke(1.dp, if (chainActive) Color(0xFFC2E7D3) else UiTokens.WarnBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = chainNotice ?: "",
                            modifier = Modifier.weight(1f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (chainActive) UiTokens.BrandDark else UiTokens.Warn
                        )
                        if (chainActive) {
                            TextButton(
                                onClick = {
                                    chainActive = false
                                    lastLaunchedStepName = null
                                    chainNotice = "已暂停连续授权。"
                                },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text("暂停", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = UiTokens.Danger)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            PermissionChecklistCard(
                stepLabel = "1",
                tagText = "必选 · 只需1次",
                tagColor = UiTokens.Danger,
                title = "使用情况访问权限",
                desc = "用于精准识别缓存大于 5MB 的高缓存软件（如抖音、拼多多），避免盲目翻页。",
                statusText = if (permState.hasUsageStats) "✓ 已开启" else "待开启",
                isReady = permState.hasUsageStats,
                isHighlighted = nextStep == PermissionActionStep.USAGE_STATS,
                actionLabel = if (permState.hasUsageStats) "查看" else "去开启",
                onAction = { launchStep(PermissionActionStep.USAGE_STATS, continueChain = false) }
            )

            Spacer(Modifier.height(10.dp))

            if (permState.isAndroid13Plus) {
                val restrictedDone = permState.cleanServiceRunning || permState.restrictedConfirmed
                PermissionChecklistCard(
                    stepLabel = "2",
                    tagText = "小米/vivo 新系统必看",
                    tagColor = UiTokens.AccentBlue,
                    title = "解锁「受限设置」（防止无障碍变灰）",
                    desc = "若无障碍开关变灰：打开本软件「应用信息」→ 右上角「⋮ 三个点」（或底部菜单）→ 允许受限设置。",
                    statusText = if (restrictedDone) "✓ 已确认" else "建议先做",
                    isReady = restrictedDone,
                    isHighlighted = nextStep == PermissionActionStep.RESTRICTED_SETTINGS,
                    actionLabel = if (restrictedDone) "重新查看" else "去解锁",
                    onAction = { launchStep(PermissionActionStep.RESTRICTED_SETTINGS, continueChain = false) }
                )
                Spacer(Modifier.height(10.dp))
            }

            val cleanStepNo = if (permState.isAndroid13Plus) "3" else "2"
            val cleanStatus = when {
                permState.cleanServiceRunning -> "✓ 运行中"
                permState.cleanServiceZombie -> "已休眠（需重开）"
                else -> "待开启"
            }
            val cleanDesc = if (permState.cleanServiceZombie) {
                "系统休眠了该服务：点右侧进入无障碍，把「安心卫士 · 自动清缓存」先关再开一次即可恢复。"
            } else {
                "自动点击系统「清除缓存」，清完默认自动关闭自身，不触发银行 App 风控。\n路径：${rom.accessibilityPathHint}"
            }
            PermissionChecklistCard(
                stepLabel = cleanStepNo,
                tagText = "核心 · 清完即关",
                tagColor = UiTokens.BrandDark,
                title = "自动清缓存无障碍服务",
                desc = cleanDesc,
                statusText = cleanStatus,
                isReady = permState.cleanServiceRunning,
                isHighlighted = nextStep == PermissionActionStep.CLEAN_ACCESSIBILITY,
                actionLabel = if (permState.cleanServiceRunning) "已就绪" else "去开启",
                onAction = { launchStep(PermissionActionStep.CLEAN_ACCESSIBILITY, continueChain = false) }
            )

            Spacer(Modifier.height(10.dp))

            val filesStepNo = if (permState.isAndroid13Plus) "4" else "3"
            PermissionChecklistCard(
                stepLabel = filesStepNo,
                tagText = "可选 · 只需1次",
                tagColor = UiTokens.BrandDark,
                title = "缩略图与系统日志清理权限",
                desc = "开启后顺手清理相册旧预览缩略图（.thumbnails）与系统调试日志，绝不碰照片和用户文件夹。",
                statusText = if (permState.hasExternalFiles) "✓ 已授权" else "未开启",
                isReady = permState.hasExternalFiles,
                isHighlighted = nextStep == PermissionActionStep.EXTERNAL_FILES,
                actionLabel = if (permState.hasExternalFiles) "已授权" else "去授权",
                onAction = { launchStep(PermissionActionStep.EXTERNAL_FILES, continueChain = false) }
            )

            Spacer(Modifier.height(10.dp))

            val guardStepNo = if (permState.isAndroid13Plus) "5" else "4"
            NativeCard(contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepBadge(guardStepNo, permState.rogueServiceRunning)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("防流氓误装与弹窗守护（可选）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                        Text(
                            text = "推荐先用系统「安装未知应用」关掉浏览器/短视频装软件权限（零银行风控）；如需拦快应用广告再开常驻守护。",
                            fontSize = 13.sp,
                            color = UiTokens.TextSecondary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { openUnknownAppSources() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text("系统防误装(推荐)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                    }
                    OutlinedButton(
                        onClick = { openAccessibilitySettings() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text(
                            text = if (permState.rogueServiceRunning) "✓ 常驻已开" else "开启常驻守护",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (permState.rogueServiceRunning) UiTokens.BrandDark else UiTokens.TextSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }

        Surface(color = UiTokens.CardBg) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = UiTokens.CardBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp)
                ) {
                    val (btnLabel, btnColor, btnAction) = when (nextStep) {
                        PermissionActionStep.USAGE_STATS -> Triple(
                            if (remainingSteps > 1) "一键连续授权（共 $remainingSteps 步，自动接力）" else "去开启「使用情况权限」（必选）",
                            UiTokens.Brand,
                            { launchStep(PermissionActionStep.USAGE_STATS, continueChain = true) }
                        )
                        PermissionActionStep.RESTRICTED_SETTINGS -> Triple(
                            if (remainingSteps > 1) "一键连续授权（剩 $remainingSteps 步：先解锁受限设置）" else "去解锁小米/vivo「受限设置」",
                            UiTokens.AccentBlue,
                            { launchStep(PermissionActionStep.RESTRICTED_SETTINGS, continueChain = true) }
                        )
                        PermissionActionStep.CLEAN_ACCESSIBILITY -> Triple(
                            if (remainingSteps > 1) "一键连续授权（剩 $remainingSteps 步：开清缓存无障碍）" else "去开启「自动清缓存无障碍」",
                            UiTokens.Brand,
                            { launchStep(PermissionActionStep.CLEAN_ACCESSIBILITY, continueChain = true) }
                        )
                        PermissionActionStep.EXTERNAL_FILES -> Triple(
                            "最后一步（可选）：授权缩略图与日志清理",
                            UiTokens.BrandDark,
                            { launchStep(PermissionActionStep.EXTERNAL_FILES, continueChain = true) }
                        )
                        PermissionActionStep.ALL_DONE -> Triple(
                            "全部就绪，进入首页",
                            UiTokens.Brand,
                            onFinishAndEnterHome
                        )
                    }

                    Button(
                        onClick = btnAction,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                        shape = RoundedCornerShape(UiTokens.ButtonRadius),
                        colors = ButtonDefaults.buttonColors(containerColor = btnColor)
                    ) {
                        Text(btnLabel, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    if (nextStep != PermissionActionStep.ALL_DONE && permState.essentialReady) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                chainActive = false
                                lastLaunchedStepName = null
                                onFinishAndEnterHome()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                        ) {
                            Text(
                                text = "必选权限已开好，跳过可选项直接进入首页",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UiTokens.TextSecondary
                            )
                        }
                    }

                    if (hideChildTabOnHome) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "提示：长辈首页默认隐藏底栏；以后连点主卡片下方说明文字（或底部版本号）5 次即可进「子女管理」。",
                            fontSize = 12.sp,
                            color = UiTokens.TextMuted,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepBadge(stepLabel: String, ready: Boolean) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(
                color = if (ready) UiTokens.Brand else UiTokens.NeutralWell,
                shape = RoundedCornerShape(999.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (ready) "✓" else stepLabel,
            color = if (ready) Color.White else UiTokens.TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PermissionChecklistCard(
    stepLabel: String,
    tagText: String,
    tagColor: Color,
    title: String,
    desc: String,
    statusText: String,
    isReady: Boolean,
    isHighlighted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val bgColor = if (isHighlighted && !isReady) UiTokens.WarnSoft else UiTokens.CardBg
    val borderColor = when {
        isReady -> Color(0xFFC2E7D3)
        isHighlighted -> UiTokens.WarnBorder
        else -> UiTokens.CardBorder
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepBadge(stepLabel, isReady)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tagText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = tagColor)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isReady) UiTokens.BrandDark else UiTokens.Warn
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                }
                Spacer(Modifier.width(8.dp))
                if (isReady) {
                    OutlinedButton(
                        onClick = onAction,
                        modifier = Modifier.heightIn(min = 46.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFC2E7D3)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(actionLabel, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.BrandDark)
                    }
                } else {
                    Button(
                        onClick = onAction,
                        modifier = Modifier.heightIn(min = 46.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(actionLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(desc, fontSize = 13.sp, color = UiTokens.TextSecondary, lineHeight = 18.sp)
        }
    }
}
