package com.custom.parentguard

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

enum class ExternalShortcutAction {
    NONE,
    QUICK_CLEAN,
    RESTORE_VOLUME,
    OPEN_FAMILY_CARD,
    OPEN_CHILD_MODE
}

data class ExternalActionRequest(
    val action: ExternalShortcutAction = ExternalShortcutAction.NONE,
    val timestampMs: Long = 0L
)

const val ACTION_APP_PREFERENCES_COMPAT = "android.intent.action.APPLICATION_PREFERENCES"

/** 纯函数路由解析：供 MainActivity 与 JUnit 单测共同验证快捷方式与系统应用内设置入口 */
fun resolveExternalShortcutAction(action: String?, hasWidgetCleanExtra: Boolean): ExternalShortcutAction {
    return when {
        hasWidgetCleanExtra || action == "com.custom.parentguard.ACTION_WIDGET_CLEAN" -> ExternalShortcutAction.QUICK_CLEAN
        action == "com.custom.parentguard.ACTION_SHORTCUT_VOLUME" -> ExternalShortcutAction.RESTORE_VOLUME
        action == "com.custom.parentguard.ACTION_SHORTCUT_FAMILY_CARD" -> ExternalShortcutAction.OPEN_FAMILY_CARD
        action == ACTION_APP_PREFERENCES_COMPAT -> ExternalShortcutAction.OPEN_CHILD_MODE
        else -> ExternalShortcutAction.NONE
    }
}

class MainActivity : ComponentActivity() {
    private val externalActionFlow = MutableStateFlow(ExternalActionRequest())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            @Suppress("DEPRECATION")
            window.statusBarColor = 0xFFF5F6F8.toInt()
            @Suppress("DEPRECATION")
            window.navigationBarColor = 0xFFFFFFFF.toInt()
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = true
        } catch (_: Exception) {
        }
        GuardStore.ensureLoaded(this)
        FlashlightController.ensureSyncedWithSystem(this)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            MaterialTheme(colorScheme = UiTokens.ColorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = UiTokens.PageBg) {
                    ParentSuperGuardApp(externalActionFlow = externalActionFlow)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val hasExtra = intent.getBooleanExtra(CleanQuickWidgetProvider.EXTRA_TRIGGER_CLEAN, false)
        val resolved = resolveExternalShortcutAction(intent.action, hasExtra)
        if (resolved != ExternalShortcutAction.NONE) {
            intent.removeExtra(CleanQuickWidgetProvider.EXTRA_TRIGGER_CLEAN)
            intent.action = null
            externalActionFlow.value = ExternalActionRequest(resolved, System.currentTimeMillis())
        }
    }
}

private fun hasExternalStorageAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun ParentSuperGuardApp(externalActionFlow: MutableStateFlow<ExternalActionRequest>) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val rom = remember { BrandDetector.detect() }

    val cfg by GuardStore.config.collectAsState()
    val cleanState by GuardStore.cleanState.collectAsState()
    val bannerMessage by GuardStore.bannerMessage.collectAsState()
    val lastCleanSummary by GuardStore.lastCleanSummary.collectAsState()
    val lastRunDiagLine by GuardStore.lastRunDiagLine.collectAsState()
    val blockLogs by GuardStore.blockLogs.collectAsState()
    val cleanHistory by GuardStore.cleanHistory.collectAsState()
    val checklistDoneIds by GuardStore.checklistDoneIds.collectAsState()
    val notifHandledPkgs by GuardStore.notifHandledPkgs.collectAsState()
    val adminPinHash by GuardStore.adminPinHash.collectAsState()
    val recoveryCodeHash by GuardStore.recoveryCodeHash.collectAsState()
    val pinFailedAttempts by GuardStore.pinFailedAttempts.collectAsState()
    val pinLockoutUntilMs by GuardStore.pinLockoutUntilMs.collectAsState()
    val cleanConnected by GuardStore.cleanServiceConnected.collectAsState()
    val rogueConnected by GuardStore.rogueServiceConnected.collectAsState()
    val pausedUntil by GuardStore.guardPausedUntilMs.collectAsState()
    val onboardingCompleted by GuardStore.onboardingCompleted.collectAsState()
    val restrictedConfirmed by GuardStore.restrictedConfirmed.collectAsState()
    val emergencyName by GuardStore.emergencyName.collectAsState()
    val emergencyPhone by GuardStore.emergencyPhone.collectAsState()
    val homeAddress by GuardStore.homeAddress.collectAsState()
    val wifiName by GuardStore.wifiName.collectAsState()
    val wifiPassword by GuardStore.wifiPassword.collectAsState()
    val medicalNote by GuardStore.medicalNote.collectAsState()
    val torchOn by FlashlightController.isOn.collectAsState()
    val externalAction by externalActionFlow.collectAsState()

    var snapshot by remember { mutableStateOf(GuardSnapshot()) }
    var batteryHealth by remember { mutableStateOf(ElderRescueTools.readBatteryHealth(context)) }
    var thirdPartyA11y by remember { mutableStateOf<List<ThirdPartyAccessibilityItem>>(emptyList()) }
    var defaultAppAudit by remember { mutableStateOf(DefaultAppAuditReport("", "系统默认", false, "", "系统默认", false)) }
    var networkDiagReport by remember { mutableStateOf<NetworkDiagReport?>(null) }
    var dndVolumeMessage by remember { mutableStateOf<String?>(null) }
    var showFamilyBigCard by rememberSaveable { mutableStateOf(false) }
    var showConfirmSecretEnterDialog by remember { mutableStateOf(false) }
    var showConfirmRaiseFromSilentDialog by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var hasUsageLive by remember { mutableStateOf(SystemScanner.hasUsageStats(context)) }
    var hasFilesPerm by remember { mutableStateOf(hasExternalStorageAccess(context)) }
    var hasAdbSilent by remember { mutableStateOf(SecureAccessibilityHelper.hasWriteSecureSettings(context)) }
    var cleanInSettings by remember { mutableStateOf(CacheCleanAccessibilityService.isEnabledInSettings(context)) }
    var resumeTick by remember { mutableStateOf(0) }
    var activeScanDeferred by remember { mutableStateOf<Deferred<GuardSnapshot>?>(null) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    // P3-3 修复：使用 rememberSaveable，旋转屏幕 / 分屏 / 折叠屏展开不丢失页签和解锁状态
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var adminUnlocked by rememberSaveable { mutableStateOf(false) }

    var showUnlockDialog by remember { mutableStateOf(false) }
    var unlockUsingRecoveryMode by remember { mutableStateOf(false) }
    var unlockPinInput by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var isVerifyingPin by remember { mutableStateOf(false) }

    var showNeedSwitchDialog by remember { mutableStateOf(false) }
    var needSwitchIsZombie by remember { mutableStateOf(false) }

    var showPermissionCenter by rememberSaveable {
        mutableStateOf(
            PermissionStepPlanner.shouldAutoOpenCenterOnLaunch(
                onboardingCompleted = onboardingCompleted,
                hasUsageStats = SystemScanner.hasUsageStats(context)
            )
        )
    }

    val cleanSvcRunning = cleanConnected || CacheCleanAccessibilityService.isServiceRunning()
    val rogueSvcRunning = rogueConnected || RogueGuardAccessibilityService.isServiceRunning()
    val isGuardPaused = nowMs < pausedUntil
    val hasAdminPin = !adminPinHash.isNullOrBlank()
    val hasRecoveryCode = !recoveryCodeHash.isNullOrBlank()
    val pinLockoutRemainingMs = (pinLockoutUntilMs - nowMs).coerceAtLeast(0L)
    val isPinLockedOut = pinLockoutRemainingMs > 0L

    val permSnapshot = PermissionSnapshot(
        hasUsageStats = hasUsageLive,
        isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        restrictedConfirmed = restrictedConfirmed,
        cleanServiceRunning = cleanSvcRunning,
        cleanServiceZombie = !cleanSvcRunning && cleanInSettings,
        hasExternalFiles = hasFilesPerm,
        rogueServiceRunning = rogueSvcRunning
    )

    // P2-9 修复：自动关闭无障碍（disableSelf）后延迟刷新系统设置态，消除回主页状态灯短暂不一致
    LaunchedEffect(cleanConnected) {
        if (!cleanConnected) {
            delay(800L)
            cleanInSettings = CacheCleanAccessibilityService.isEnabledInSettings(context)
        }
    }

    // P3-4：在子女管理页停留时每 30 秒轻量刷新一次电池电量与温度（粘性广播，零耗电）
    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            while (true) {
                batteryHealth = ElderRescueTools.readBatteryHealth(context)
                val customLockedNow = GuardStore.customProtected.value
                thirdPartyA11y = withContext(Dispatchers.IO) { SecurityAuditTools.scanThirdPartyAccessibilityServices(context, customLockedNow) }
                defaultAppAudit = withContext(Dispatchers.IO) { SecurityAuditTools.auditDefaultApps(context, customLockedNow) }
                delay(30_000L)
            }
        }
    }

    // 暂停防流氓倒计时刷新
    LaunchedEffect(pausedUntil) {
        nowMs = System.currentTimeMillis()
        while (System.currentTimeMillis() < pausedUntil) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // P2-1 修复：管理锁冷却倒计时每秒刷新
    LaunchedEffect(pinLockoutUntilMs, showUnlockDialog) {
        nowMs = System.currentTimeMillis()
        while (showUnlockDialog && System.currentTimeMillis() < pinLockoutUntilMs) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // P1-1 修复：系统锁屏密码 / 指纹认证回调（验证通过立即无损重置管理锁）
    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    GuardStore.resetAdminPinBySystemAuth(context)
                }
                adminUnlocked = true
                selectedTab = 1
                showUnlockDialog = false
                unlockUsingRecoveryMode = false
                unlockPinInput = ""
                unlockError = null
            }
        } else {
            unlockError = "未完成手机锁屏验证，请重试或使用 8 位恢复码"
        }
    }

    fun launchSystemLockScreenRecovery() {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null || !km.isDeviceSecure) {
            if (hasRecoveryCode) {
                unlockUsingRecoveryMode = true
                unlockPinInput = ""
                unlockError = "此手机未设锁屏密码，请输入设置管理锁时保存的 8 位恢复码。"
            } else {
                unlockError = "此手机未设锁屏密码。可在系统「设置 → 应用 → 安心超级卫士 → 清除数据」重置（会清空个人保护名单）。"
            }
            return
        }
        try {
            @Suppress("DEPRECATION")
            val intent = km.createConfirmDeviceCredentialIntent(
                "验证手机身份以重置管理锁",
                "验证手机锁屏密码或指纹后，将关闭子女管理锁并完整保留所有白名单"
            )
            if (intent != null) {
                deviceCredentialLauncher.launch(intent)
            } else {
                unlockError = "当前系统不支持锁屏认证，请改用 8 位恢复码。"
            }
        } catch (_: Exception) {
            unlockError = "无法唤起系统锁屏验证，请改用 8 位恢复码。"
        }
    }

    fun startSharedScan(): Deferred<GuardSnapshot> {
        activeScanDeferred?.takeIf { it.isActive }?.let { return it }
        val deferred = scope.async {
            scanning = true
            try {
                nowMs = System.currentTimeMillis()
                hasUsageLive = SystemScanner.hasUsageStats(context)
                hasFilesPerm = hasExternalStorageAccess(context)
                hasAdbSilent = SecureAccessibilityHelper.hasWriteSecureSettings(context)
                batteryHealth = ElderRescueTools.readBatteryHealth(context)
                val customLockedNow = GuardStore.customProtected.value
                thirdPartyA11y = withContext(Dispatchers.IO) { SecurityAuditTools.scanThirdPartyAccessibilityServices(context, customLockedNow) }
                defaultAppAudit = withContext(Dispatchers.IO) { SecurityAuditTools.auditDefaultApps(context, customLockedNow) }
                cleanInSettings = CacheCleanAccessibilityService.isEnabledInSettings(context)

                if (CacheCleanAccessibilityService.isServiceRunning() && !GuardStore.restrictedConfirmed.value) {
                    GuardStore.markRestrictedConfirmed(context, true)
                }
                if (GuardStore.sessionActive && !CacheCleanAccessibilityService.isServiceRunning()) {
                    GuardStore.resetIfServiceNotEnabled(context, waitForBind = GuardStore.waitingSilentBind)
                }
                val fresh = SystemScanner.scanSnapshot(context)
                snapshot = fresh
                hasUsageLive = fresh.hasUsagePermission
                CleanQuickWidgetProvider.updateAllWidgets(context)
                fresh
            } finally {
                scanning = false
                activeScanDeferred = null
            }
        }
        activeScanDeferred = deferred
        return deferred
    }

    fun refreshAll() {
        startSharedScan()
    }

    /** v7.5 修复：若后台正在扫描（如桌面小组件冷启动触发 ON_RESUME），直接 await 拿到最新快照，绝不返回空快照误报“很干净” */
    suspend fun prepareFreshSnapshot(): GuardSnapshot {
        activeScanDeferred?.takeIf { it.isActive }?.let { return it.await() }
        return if (snapshot.scannedAtMs == 0L || System.currentTimeMillis() - snapshot.scannedAtMs > 45_000L) {
            startSharedScan().await()
        } else {
            snapshot
        }
    }

    fun launchCleanOrPrompt() {
        if (!hasUsageLive) {
            if (hasAdminPin && !adminUnlocked) {
                GuardStore.postBanner(
                    if (cfg.hideChildTabOnHome) {
                        "首次使用还差一步设置，请把手机交给孩子：滑到首页最底部连点版本号 5 次进入子女管理。"
                    } else {
                        "首次使用还差一步设置，请把手机交给孩子在下方「子女管理」里帮点一下。"
                    },
                    clearCleanSummary = true
                )
            } else {
                showPermissionCenter = true
            }
            return
        }

        GuardStore.postBanner(null)
        scope.launch {
            val cur = prepareFreshSnapshot()

            val targets = cur.cacheCandidates
            val currentSvc = CacheCleanAccessibilityService.instance
            if (targets.isNotEmpty() && currentSvc == null) {
                if (SecureAccessibilityHelper.hasWriteSecureSettings(context)) {
                    val availBefore = SystemScanner.getCurrentAvailBytes()
                    // 不提前删外置文件，交由服务真正绑定启动后统一清理（避免绑定失败误删或重复清理）
                    val queued = GuardStore.startCleanQueue(
                        allApps = targets,
                        availBeforeBytes = availBefore,
                        extFreedBytes = 0L,
                        deferExternalCleanToService = true
                    )
                    if (queued == 0) {
                        GuardStore.postBanner("刚刚已经全部清理过啦，手机现在很干净！")
                        refreshAll()
                        return@launch
                    }
                    GuardStore.markWaitingSilentBind(true)
                    if (SecureAccessibilityHelper.ensureCacheCleanServiceEnabledSilently(context)) {
                        var waited = 0
                        while (CacheCleanAccessibilityService.instance == null && waited < 6000) {
                            delay(150L)
                            waited += 150
                        }
                        val bound = CacheCleanAccessibilityService.instance
                        if (bound != null) {
                            GuardStore.markWaitingSilentBind(false)
                            bound.beginCacheQueueIfIdle()
                            return@launch
                        }
                        // 开关已静默写入成功，只是系统绑定较慢：保留队列等待 onServiceConnected 自动接上，文案与按钮状态保持一致
                        GuardStore.postBanner("已帮你打开清理开关，正在等系统响应，请稍等几秒自动开始（若一直没动可点下方「停止清理」重试）。")
                        return@launch
                    }
                    GuardStore.markWaitingSilentBind(false)
                    GuardStore.resetIfServiceNotEnabled(context)
                }
                needSwitchIsZombie = CacheCleanAccessibilityService.isEnabledInSettings(context)
                showNeedSwitchDialog = true
                return@launch
            }

            val availBefore = SystemScanner.getCurrentAvailBytes()
            val extFreed = SystemScanner.cleanExternalSafeFiles(cur)
            if (targets.isEmpty()) {
                val msg = if (extFreed > 0L) {
                    GuardStore.recordCleanHistory(context, 0, extFreed)
                    GuardStore.recordExternalOnlySummary(extFreed)
                    "已经清理好了！释放了 ${SystemScanner.formatBytes(extFreed)} 空间，手机现在很干净。"
                } else {
                    "手机现在很干净，不需要清理啦！"
                }
                GuardStore.postBanner(msg, clearCleanSummary = (extFreed <= 0L))
                refreshAll()
                return@launch
            }

            val queuedCount = GuardStore.startCleanQueue(targets, availBefore, extFreed)
            if (queuedCount == 0) {
                GuardStore.postBanner("刚刚已经全部清理过啦，手机现在很干净！")
                refreshAll()
                return@launch
            }
            // P1-6 修复：启动前再次实时取 instance，避免点击瞬间服务销毁导致主页永久卡死
            val liveNow = CacheCleanAccessibilityService.instance
            if (liveNow != null) {
                liveNow.beginCacheQueue()
            } else {
                GuardStore.resetIfServiceNotEnabled(context)
            }
        }
    }

    fun handleRestoreVolume(forceFromSilent: Boolean = false) {
        if (!forceFromSilent && ElderRescueTools.isCurrentlySilentOrVibrateOrDnd(context)) {
            showConfirmRaiseFromSilentDialog = true
            return
        }
        val res = ElderRescueTools.restoreComfortableVolume(context)
        if (res.blockedByDnd) {
            dndVolumeMessage = res.message
        } else {
            GuardStore.postBanner(res.message, clearCleanSummary = true)
        }
    }

    LaunchedEffect(externalAction.timestampMs) {
        if (externalAction.timestampMs > 0L && externalAction.action != ExternalShortcutAction.NONE) {
            val act = externalAction.action
            externalActionFlow.value = ExternalActionRequest()
            selectedTab = 0
            if (hasAdminPin) adminUnlocked = false
            showUnlockDialog = false
            showNeedSwitchDialog = false
            showConfirmSecretEnterDialog = false
            when (act) {
                ExternalShortcutAction.QUICK_CLEAN -> {
                    val liveUsage = SystemScanner.hasUsageStats(context)
                    hasUsageLive = liveUsage
                    if (showPermissionCenter && liveUsage) {
                        GuardStore.markOnboardingCompleted(context, true)
                        showPermissionCenter = false
                    }
                    if (!showPermissionCenter && !cleanState.running) {
                        launchCleanOrPrompt()
                    }
                }
                ExternalShortcutAction.RESTORE_VOLUME -> {
                    showPermissionCenter = false
                    handleRestoreVolume()
                }
                ExternalShortcutAction.OPEN_FAMILY_CARD -> {
                    showPermissionCenter = false
                    showFamilyBigCard = true
                }
                ExternalShortcutAction.OPEN_CHILD_MODE -> {
                    showPermissionCenter = false
                    if (hasAdminPin && !adminUnlocked) {
                        nowMs = System.currentTimeMillis()
                        showUnlockDialog = true
                    } else {
                        selectedTab = 1
                    }
                }
                ExternalShortcutAction.NONE -> Unit
            }
        }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasFilesPerm = granted
        if (granted) refreshAll()
    }

    fun requestExternalFilesPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                })
            } catch (_: Exception) {
                try { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (_: Exception) {}
            }
        } else {
            legacyStorageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                // 同步先读一次实时权限态，确保连续授权接力能立刻判断上一步是否已开启
                hasUsageLive = SystemScanner.hasUsageStats(context)
                hasFilesPerm = hasExternalStorageAccess(context)
                cleanInSettings = CacheCleanAccessibilityService.isEnabledInSettings(context)
                if (CacheCleanAccessibilityService.isServiceRunning() && !GuardStore.restrictedConfirmed.value) {
                    GuardStore.markRestrictedConfirmed(context, true)
                }
                resumeTick++
                refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    if (showPermissionCenter) {
        PermissionCenterScreen(
            rom = rom,
            permState = permSnapshot,
            resumeTick = resumeTick,
            hideChildTabOnHome = cfg.hideChildTabOnHome,
            onRequestExternalFiles = { requestExternalFilesPermission() },
            onMarkRestrictedDone = { GuardStore.markRestrictedConfirmed(context, true) },
            onFinishAndEnterHome = {
                if (permSnapshot.essentialReady) {
                    GuardStore.markOnboardingCompleted(context, true)
                }
                showPermissionCenter = false
                refreshAll()
            },
            onOpenChildMode = {
                if (permSnapshot.essentialReady) {
                    GuardStore.markOnboardingCompleted(context, true)
                }
                showPermissionCenter = false
                if (hasAdminPin && !adminUnlocked) {
                    nowMs = System.currentTimeMillis()
                    showUnlockDialog = true
                } else {
                    selectedTab = 1
                }
                refreshAll()
            }
        )
        return
    }

    if (showNeedSwitchDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showNeedSwitchDialog = false },
            title = {
                Text(
                    text = if (needSwitchIsZombie) "清理开关休息了，重新点开即可" else "需要打开一下清理开关",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (needSwitchIsZombie) {
                        "手机刚刚把清理开关休眠了。\n\n点下面绿色按钮后，找到「安心卫士 · 自动清缓存」，先关一下再打开，就会自动帮您清完手机垃圾！"
                    } else {
                        "为了安全不惹银行软件弹窗，上次清完已自动关掉开关。\n\n点下面绿色按钮后，在「已下载的应用 / 服务」里找到「安心卫士 · 自动清缓存」打开开关，就会自动开始清理。\n\n（如果不想自己找，也可以拿给孩子帮忙点一下，或让孩子在「子女管理」里配置无感免开模式。）"
                    },
                    fontSize = 15.sp,
                    color = UiTokens.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNeedSwitchDialog = false
                        scope.launch {
                            val cur = prepareFreshSnapshot()
                            val availBefore = SystemScanner.getCurrentAvailBytes()
                            // 此时无障碍尚未开启，先不提前删外置文件，待用户真正打开开关后由服务启动时统一安全清理
                            val queuedCount = GuardStore.startCleanQueue(cur.cacheCandidates, availBefore, 0L, deferExternalCleanToService = true)
                            if (queuedCount == 0) {
                                GuardStore.postBanner("刚刚已经全部清理过啦，手机现在很干净！")
                                refreshAll()
                                return@launch
                            }
                            try {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } catch (_: Exception) {
                                GuardStore.resetIfServiceNotEnabled(context)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
                ) {
                    Text("现在去打开", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNeedSwitchDialog = false }) {
                    Text("先不弄了", fontSize = 15.sp, color = UiTokens.TextMuted)
                }
            }
        )
    }

    // P1-1 & P2-1 升级版解锁弹窗（带防穷举冷却倒计时 + 手机锁屏密码找回 + 8 位恢复码兜底）
    if (showUnlockDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = {
                showUnlockDialog = false
                unlockUsingRecoveryMode = false
                unlockPinInput = ""
                unlockError = null
                isVerifyingPin = false
            },
            title = {
                Text(
                    text = if (unlockUsingRecoveryMode) "输入 8 位备用恢复码" else "请输入 4 位子女管理密码",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = if (unlockUsingRecoveryMode) {
                            "输入设置管理锁时保存的 8 位恢复码（不区分大小写与短横线），验证通过后将关闭管理锁。"
                        } else {
                            "用于防止家长误触修改高级开关，主页一键清理永远免密。"
                        },
                        fontSize = 13.5.sp,
                        color = UiTokens.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = unlockPinInput,
                        onValueChange = { v ->
                            if (unlockUsingRecoveryMode) {
                                if (v.length <= 10) {
                                    unlockPinInput = v
                                    unlockError = null
                                }
                            } else {
                                if (v.length <= 4 && v.all { it.isDigit() }) {
                                    unlockPinInput = v
                                    unlockError = null
                                }
                            }
                        },
                        enabled = !isPinLockedOut,
                        label = { Text(if (unlockUsingRecoveryMode) "例如：A3K9-7B2M" else "4 位数字密码") },
                        singleLine = true,
                        visualTransformation = if (unlockUsingRecoveryMode) {
                            androidx.compose.ui.text.input.VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (unlockUsingRecoveryMode) KeyboardType.Ascii else KeyboardType.NumberPassword
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isPinLockedOut) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "输错次数过多，请在 ${CleanDecisionRules.formatLockoutRemaining(pinLockoutRemainingMs)} 后重试（也可直接用手机锁屏密码找回）。",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = UiTokens.Danger
                        )
                    } else if (unlockError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(unlockError ?: "", fontSize = 12.5.sp, color = UiTokens.Danger)
                    }

                    Spacer(Modifier.height(10.dp))
                    // P1-1 核心找回入口：手机锁屏密码/指纹验证重置（即使在冷却中也可使用系统锁屏验证证明机主身份）
                    OutlinedButton(
                        onClick = { launchSystemLockScreenRecovery() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("忘记密码？用手机锁屏密码/指纹解锁", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UiTokens.AccentBlue)
                    }

                    if (hasRecoveryCode) {
                        TextButton(
                            onClick = {
                                unlockUsingRecoveryMode = !unlockUsingRecoveryMode
                                unlockPinInput = ""
                                unlockError = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (unlockUsingRecoveryMode) "返回输入 4 位数字密码" else "没设锁屏密码？改用 8 位恢复码解锁",
                                fontSize = 12.5.sp,
                                color = UiTokens.TextSecondary
                            )
                        }
                    }

                    if (pinFailedAttempts >= 5) {
                        Text(
                            text = "极端兜底：如既无锁屏密码又遗失恢复码，可在系统「设置 → 应用 → 安心超级卫士 → 清除数据」重置（会清空个人保护名单）。",
                            fontSize = 11.5.sp,
                            color = UiTokens.TextMuted
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isPinLockedOut && !isVerifyingPin,
                    onClick = {
                        val inputCopy = unlockPinInput
                        val useRecovery = unlockUsingRecoveryMode
                        isVerifyingPin = true
                        unlockError = null
                        scope.launch {
                            val res = try {
                                withContext(Dispatchers.Default) {
                                    if (useRecovery) {
                                        GuardStore.attemptResetWithRecoveryCode(context, inputCopy)
                                    } else {
                                        GuardStore.attemptVerifyAdminPin(context, inputCopy)
                                    }
                                }
                            } finally {
                                isVerifyingPin = false
                            }
                            when (res) {
                                is PinVerifyResult.Success -> {
                                    adminUnlocked = true
                                    selectedTab = 1
                                    showUnlockDialog = false
                                    unlockUsingRecoveryMode = false
                                    unlockPinInput = ""
                                    unlockError = null
                                }
                                is PinVerifyResult.LockedOut -> {
                                    nowMs = System.currentTimeMillis()
                                    unlockError = "请等待 ${CleanDecisionRules.formatLockoutRemaining(res.remainingMs)} 后重试"
                                }
                                is PinVerifyResult.Wrong -> {
                                    nowMs = System.currentTimeMillis()
                                    unlockError = if (res.lockoutMs > 0L) {
                                        "密码错误（已错 ${res.failedAttempts} 次），请等待 ${CleanDecisionRules.formatLockoutRemaining(res.lockoutMs)} 后再试"
                                    } else {
                                        if (useRecovery) "恢复码不正确，请检查后重试" else "密码不正确（已错 ${res.failedAttempts} 次）"
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        text = when {
                            isVerifyingPin -> "验证中..."
                            isPinLockedOut -> "冷却 ${CleanDecisionRules.formatLockoutRemaining(pinLockoutRemainingMs)}"
                            unlockUsingRecoveryMode -> "验证恢复码"
                            else -> "解锁进入"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnlockDialog = false
                        unlockUsingRecoveryMode = false
                        unlockPinInput = ""
                        unlockError = null
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    networkDiagReport?.let { rep ->
        NetworkDiagnosisDialog(
            report = rep,
            onDismiss = { networkDiagReport = null }
        )
    }

    dndVolumeMessage?.let { msg ->
        VolumeDndGuideDialog(
            message = msg,
            onDismiss = { dndVolumeMessage = null }
        )
    }

    if (showFamilyBigCard) {
        FamilyBigCardDialog(
            emergencyName = emergencyName,
            emergencyPhone = emergencyPhone,
            homeAddress = homeAddress,
            wifiName = wifiName,
            wifiPassword = wifiPassword,
            medicalNote = medicalNote,
            hideChildTabOnHome = cfg.hideChildTabOnHome,
            onDismiss = { showFamilyBigCard = false }
        )
    }

    if (showConfirmRaiseFromSilentDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showConfirmRaiseFromSilentDialog = false },
            title = { Text("确定要把声音调大吗？", fontSize = 19.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "手机当前处于静音、振动或勿扰状态。如果您正在医院、银行或开会，请点「先不调」以免突然出声；如果只是误触静音听不见，点「确定调大」。",
                    fontSize = 15.5.sp,
                    color = UiTokens.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmRaiseFromSilentDialog = false
                        handleRestoreVolume(forceFromSilent = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Warn)
                ) {
                    Text("确定调大", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmRaiseFromSilentDialog = false }) {
                    Text("先不调", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showConfirmSecretEnterDialog) {
        AlertDialog(
            containerColor = UiTokens.CardBg,
            onDismissRequest = { showConfirmSecretEnterDialog = false },
            title = { Text("进入子女管理？", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary) },
            text = {
                Text(
                    text = "这里是给孩子配置权限和排查风险的页面，平时清理手机不需要进入。如果是不小心点到了，点「返回」即可。",
                    fontSize = 15.5.sp,
                    color = UiTokens.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmSecretEnterDialog = false
                        selectedTab = 1
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
                ) {
                    Text("进入子女管理", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSecretEnterDialog = false }) {
                    Text("返回", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.TextSecondary)
                }
            }
        )
    }

    fun enterChildModeWithLockCheck(fromSecretGesture: Boolean = false) {
        if (hasAdminPin && !adminUnlocked) {
            nowMs = System.currentTimeMillis()
            showUnlockDialog = true
        } else if (fromSecretGesture && cfg.hideChildTabOnHome) {
            showConfirmSecretEnterDialog = true
        } else {
            selectedTab = 1
        }
    }

    fun lockAndReturnToElderHome() {
        GuardStore.postBanner(null, clearCleanSummary = false)
        selectedTab = 0
        if (hasAdminPin) adminUnlocked = false
    }

    // 在子女模式下按系统返回键/侧滑返回，自动锁上管理锁并回到长辈主页（不误退 App）
    BackHandler(enabled = selectedTab == 1 && !showUnlockDialog) {
        lockAndReturnToElderHome()
    }

    val hideBottomBar = cfg.hideChildTabOnHome

    Scaffold(
        containerColor = UiTokens.PageBg,
        bottomBar = {
            if (!hideBottomBar) {
                NavigationBar(containerColor = UiTokens.CardBg, tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = {
                            if (selectedTab == 1) {
                                lockAndReturnToElderHome()
                            } else {
                                selectedTab = 0
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_home),
                                contentDescription = "手机清理",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = { Text("手机清理", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { enterChildModeWithLockCheck() },
                        icon = {
                            Icon(
                                painter = painterResource(if (hasAdminPin && !adminUnlocked) R.drawable.ic_ui_lock else R.drawable.ic_ui_settings),
                                contentDescription = "子女管理",
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        label = { Text("子女管理", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (selectedTab == 0) {
                ElderHomeScreen(
                    snapshot = snapshot,
                    cleanState = cleanState,
                    bannerMessage = bannerMessage,
                    lastCleanSummary = lastCleanSummary,
                    latestCleanRecord = cleanHistory.firstOrNull(),
                    emergencyName = emergencyName,
                    emergencyPhone = emergencyPhone,
                    hasUsageLive = hasUsageLive,
                    scanning = scanning,
                    torchOn = torchOn,
                    onStartClean = { launchCleanOrPrompt() },
                    onRefreshAfterCancel = { refreshAll() },
                    onRestoreVolume = { handleRestoreVolume() },
                    onCheckNetwork = { networkDiagReport = ElderRescueTools.diagnoseNetworkOffline(context) },
                    hideChildTabOnHome = cfg.hideChildTabOnHome,
                    onToggleTorch = {
                        val (_, msg) = FlashlightController.toggle(context)
                        GuardStore.postBanner(msg, clearCleanSummary = true)
                    },
                    onOpenFamilyCard = { showFamilyBigCard = true },
                    onSecretEnterChildMode = { enterChildModeWithLockCheck(fromSecretGesture = true) }
                )
            } else {
                ChildToolsScreen(
                    rom = rom,
                    snapshot = snapshot,
                    permSnapshot = permSnapshot,
                    cfg = cfg,
                    isGuardPaused = isGuardPaused,
                    blockLogs = blockLogs,
                    checklistDoneIds = checklistDoneIds,
                    notifHandledPkgs = notifHandledPkgs,
                    hasAdminPin = hasAdminPin,
                    bannerMessage = bannerMessage,
                    lastRunDiagLine = lastRunDiagLine,
                    emergencyName = emergencyName,
                    emergencyPhone = emergencyPhone,
                    homeAddress = homeAddress,
                    wifiName = wifiName,
                    wifiPassword = wifiPassword,
                    medicalNote = medicalNote,
                    batteryHealth = batteryHealth,
                    thirdPartyA11y = thirdPartyA11y,
                    defaultAppAudit = defaultAppAudit,
                    hasAdbSilent = hasAdbSilent,
                    scanning = scanning,
                    onOpenPermissionCenter = { showPermissionCenter = true },
                    onRefresh = { refreshAll() },
                    onLockAndReturnToElder = { lockAndReturnToElderHome() }
                )
            }
        }
    }
}

@Composable
fun ElderHomeScreen(
    snapshot: GuardSnapshot,
    cleanState: CleanRunState,
    bannerMessage: String?,
    lastCleanSummary: LastCleanSummary?,
    latestCleanRecord: String?,
    emergencyName: String,
    emergencyPhone: String,
    hasUsageLive: Boolean,
    scanning: Boolean,
    torchOn: Boolean,
    onStartClean: () -> Unit,
    onRefreshAfterCancel: () -> Unit,
    onRestoreVolume: () -> Unit,
    onCheckNetwork: () -> Unit,
    hideChildTabOnHome: Boolean,
    onToggleTorch: () -> Unit,
    onOpenFamilyCard: () -> Unit,
    onSecretEnterChildMode: () -> Unit
) {
    val context = LocalContext.current
    var showWechatDialog by remember { mutableStateOf(false) }
    var showAutoPayDialog by remember { mutableStateOf(false) }
    var showAntiScamDialog by remember { mutableStateOf(false) }

    val usedRatio = if (snapshot.totalStorageBytes > 0) {
        (snapshot.usedStorageBytes.toFloat() / snapshot.totalStorageBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val storageTight = snapshot.totalStorageBytes > 0L && usedRatio >= 0.85f

    val statusBadgeText = when {
        scanning -> "检查中"
        snapshot.totalStorageBytes == 0L -> "守护中"
        storageTight -> "建议清理"
        else -> "空间充足"
    }

    if (showWechatDialog) {
        WechatCleanGuideDialog(onDismiss = { showWechatDialog = false })
    }
    if (showAutoPayDialog) {
        AutoPayCheckGuideDialog(onDismiss = { showAutoPayDialog = false })
    }
    if (showAntiScamDialog) {
        AntiScamHelpDialog(
            emergencyName = emergencyName,
            emergencyPhone = emergencyPhone,
            onDismiss = { showAntiScamDialog = false }
        )
    }

    // 共享 5 连点计数：首页正中安全区与底部放大版本区共用，防屏幕任意边角触控失灵
    var secretTapCount by remember { mutableStateOf(0) }
    var lastSecretTapMs by remember { mutableStateOf(0L) }
    LaunchedEffect(secretTapCount) {
        if (secretTapCount > 0) {
            delay(2500L)
            secretTapCount = 0
        }
    }
    fun handleSecretTap() {
        val now = System.currentTimeMillis()
        val next = if (now - lastSecretTapMs <= 2500L) secretTapCount + 1 else 1
        lastSecretTapMs = now
        if (next >= 5) {
            secretTapCount = 0
            onSecretEnterChildMode()
        } else {
            secretTapCount = next
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // 顶部极简原生标题栏（无渐变、无设置图标防误触）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "手机清理",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = if (storageTight) UiTokens.WarnSoft else UiTokens.BrandSoft
            ) {
                Text(
                    text = statusBadgeText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (storageTight) UiTokens.Warn else UiTokens.BrandDark,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // 主清理卡片：可用空间 + 清理成果 + 超大纯绿「一键清理」按钮
        NativeCard(contentPadding = 20.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "手机可用空间",
                    fontSize = 15.sp,
                    color = UiTokens.TextSecondary
                )
                if (hasUsageLive && !scanning) {
                    Text(
                        text = if (snapshot.totalCleanableBytes > 0L) {
                            "可清 ${SystemScanner.formatBytes(snapshot.totalCleanableBytes)}"
                        } else "已很干净",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (snapshot.totalCleanableBytes > 0L) UiTokens.BrandDark else UiTokens.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (snapshot.totalStorageBytes > 0L) {
                    SystemScanner.formatBytes(snapshot.availStorageBytes)
                } else if (scanning) "检查中..." else "--",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )

            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { usedRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (storageTight) UiTokens.Warn else UiTokens.Brand,
                trackColor = UiTokens.NeutralWell
            )

            // 清理完成大字成果 或 操作提示（融入主卡，不割裂视觉）
            val showBigFreedCard = !cleanState.running && lastCleanSummary != null &&
                (lastCleanSummary.freedBytes >= 1024L * 1024L || lastCleanSummary.cleanedApps > 0)

            if (showBigFreedCard && lastCleanSummary != null) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = UiTokens.BrandSoft
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (lastCleanSummary.cancelled) "已停止清理" else "清理完成",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = UiTokens.BrandDark
                            )
                            TextButton(
                                onClick = { GuardStore.dismissCleanResultNotice() },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text("知道了", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                            }
                        }
                        if (lastCleanSummary.freedBytes >= 1024L * 1024L) {
                            Text(
                                text = "本次腾出 ${SystemScanner.formatBytes(lastCleanSummary.freedBytes)}",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = UiTokens.TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                        } else if (lastCleanSummary.cleanedApps > 0) {
                            Text(
                                text = "已清理 ${lastCleanSummary.cleanedApps} 个软件缓存",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = UiTokens.TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        val detailLine = buildString {
                            if (lastCleanSummary.cleanedApps > 0) {
                                append("清理 ${lastCleanSummary.cleanedApps} 个软件")
                                if (lastCleanSummary.elapsedSec > 0L) append("（${lastCleanSummary.elapsedSec} 秒）")
                            } else {
                                append("已清理旧缩略图与系统日志")
                            }
                            if (lastCleanSummary.zeroApps > 0) append("，${lastCleanSummary.zeroApps} 个已为空")
                            if (lastCleanSummary.skippedApps > 0) append("，${lastCleanSummary.skippedApps} 个已保护跳过")
                            if (lastCleanSummary.failedApps > 0) append("，${lastCleanSummary.failedApps} 个未命中")
                        }
                        Text(
                            text = detailLine,
                            fontSize = 14.5.sp,
                            color = UiTokens.TextSecondary,
                            lineHeight = 20.sp
                        )
                    }
                }
            } else if (!bannerMessage.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = UiTokens.BrandSoft
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = bannerMessage,
                            modifier = Modifier.weight(1f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UiTokens.TextPrimary,
                            lineHeight = 22.sp
                        )
                        TextButton(
                            onClick = { GuardStore.dismissCleanResultNotice() },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text("知道了", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = UiTokens.BrandDark)
                        }
                    }
                }
            }

            if (cleanState.running) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = UiTokens.BrandSoft
                ) {
                    Column(Modifier.padding(14.dp)) {
                        val runningApp = cleanState.currentAppName.ifBlank { "准备中" }
                        Text(
                            text = "正在安全清理：$runningApp",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = UiTokens.TextPrimary,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        val stepText = if (cleanState.totalCount > 0) {
                            "进度 ${cleanState.currentIndex} / ${cleanState.totalCount}（请保持亮屏，马上就好）"
                        } else {
                            "正在等待系统响应，请稍候..."
                        }
                        Text(
                            text = stepText,
                            fontSize = 13.5.sp,
                            color = UiTokens.TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        if (cleanState.totalCount > 0) {
                            val cleanProgress = (cleanState.currentIndex.toFloat() / cleanState.totalCount.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { cleanProgress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = UiTokens.Brand,
                                trackColor = Color.White
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = UiTokens.Brand,
                                trackColor = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            val mainBtnColor = if (!hasUsageLive) UiTokens.Warn else UiTokens.Brand
            Button(
                onClick = onStartClean,
                enabled = !scanning && !cleanState.running,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp),
                shape = RoundedCornerShape(UiTokens.ButtonRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = mainBtnColor,
                    disabledContainerColor = mainBtnColor.copy(alpha = 0.58f),
                    disabledContentColor = Color.White
                )
            ) {
                if (hasUsageLive && !cleanState.running) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ui_clean),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = when {
                        !hasUsageLive -> "请孩子帮忙完成设置"
                        cleanState.running -> "正在清理 (${cleanState.currentIndex}/${cleanState.totalCount})..."
                        else -> "一键清理"
                    },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            if (cleanState.running) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        CacheCleanAccessibilityService.requestUserStop(context, bringAppToFront = false)
                        onRefreshAfterCancel()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, UiTokens.DangerBorder)
                ) {
                    Text("停止清理", fontSize = 17.sp, color = UiTokens.Danger, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { handleSecretTap() }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hideChildTabOnHome && secretTapCount in 3..4) {
                        "再连点 ${5 - secretTapCount} 次进入子女管理"
                    } else {
                        "仅清理软件缓存，不删照片、微信和手机银行"
                    },
                    fontSize = 14.5.sp,
                    fontWeight = if (hideChildTabOnHome && secretTapCount in 3..4) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (hideChildTabOnHome && secretTapCount in 3..4) UiTokens.BrandDark else UiTokens.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
            if (!latestCleanRecord.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "上次清理：$latestCleanRecord",
                    fontSize = 13.sp,
                    color = UiTokens.TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 日常工具 2×2 原生网格
        ElderRescueToolboxCard(
            torchOn = torchOn,
            onRestoreVolume = onRestoreVolume,
            onCheckNetwork = onCheckNetwork,
            onToggleTorch = onToggleTorch,
            onOpenFamilyCard = onOpenFamilyCard
        )

        Spacer(Modifier.height(20.dp))

        // 安全与帮助（统一收敛为 1 张干净原生列表卡，告别满屏彩色卡片）
        Text(
            text = "安全与帮助",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = UiTokens.TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        NativeCard(contentPadding = 0.dp) {
            ElderHelpListRow(
                iconRes = R.drawable.ic_ui_chat,
                title = "微信空间清理",
                subtitle = "不删照片和聊天，3 步释放空间",
                iconTint = UiTokens.BrandDark,
                onClick = { showWechatDialog = true }
            )
            HorizontalDivider(
                color = UiTokens.Divider,
                modifier = Modifier.padding(start = 66.dp, end = 16.dp)
            )
            ElderHelpListRow(
                iconRes = R.drawable.ic_ui_wallet,
                title = "查扣费与自动续费",
                subtitle = "关闭微信、支付宝陌生自动扣款",
                iconTint = UiTokens.Warn,
                onClick = { showAutoPayDialog = true }
            )
            HorizontalDivider(
                color = UiTokens.Divider,
                modifier = Modifier.padding(start = 66.dp, end = 16.dp)
            )
            ElderHelpListRow(
                iconRes = R.drawable.ic_ui_shield,
                title = "防诈骗与紧急求助",
                subtitle = if (emergencyPhone.isNotBlank()) "联系$emergencyName · 96110 反诈专线" else "防骗 3 条提醒 · 96110 反诈专线",
                iconTint = UiTokens.Danger,
                onClick = { showAntiScamDialog = true }
            )
        }

        // 防边角失灵大热区版本栏（居中 56dp 高，底部额外留白 48dp 远离底边手势区，与中屏说明区均可连点 5 次进入）
        Spacer(Modifier.height(28.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.height(22.dp),
                contentAlignment = Alignment.Center
            ) {
                if (hideChildTabOnHome && secretTapCount in 3..4) {
                    Text(
                        text = "再连点 ${5 - secretTapCount} 次进入子女管理",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UiTokens.BrandDark
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .heightIn(min = 56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { handleSecretTap() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = remember {
                        val vn = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "9.2" } catch (_: Exception) { "9.2" }
                        "安心超级卫士 v$vn · 离线本地版"
                    },
                    fontSize = 14.5.sp,
                    color = UiTokens.TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun ElderHelpListRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    iconTint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(UiTokens.NeutralWell),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 14.sp,
                color = UiTokens.TextSecondary
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_ui_chevron),
            contentDescription = null,
            tint = UiTokens.TextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun StatusChip(label: String, ok: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 12.sp, color = UiTokens.TextSecondary)
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (ok) "已就绪" else "未开启",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (ok) UiTokens.BrandDark else UiTokens.TextMuted
        )
    }
}

@Composable
fun GuardRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(desc, fontSize = 13.sp, color = UiTokens.TextSecondary, lineHeight = 18.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
