package com.custom.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IroncladWhitelistTest {

    private val selfPkg = "com.custom.parentguard"

    @Test
    fun strictProtectionCoversWeChatBanksGalleriesAndAntiFraud() {
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.tencent.mm", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.tencent.wework", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.alibaba.android.rimet", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.eg.android.AlipayGphone", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("cn.gov.pbc.dcep", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.hicorenational.antifraud", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.icbc", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.local.rural.ebank", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.prov.rcb.app", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.miui.gallery", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.vivo.gallery", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.sohu.inputmethod.sogou", selfPkg))
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.custom.ime.pinyin", selfPkg))
    }

    @Test
    fun notificationCleanerProtectsLifeServicesAndSurfacesAdSpamApps() {
        // 金融/反诈/通讯
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.tencent.mm", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.icbc", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.hicorenational.antifraud", selfPkg))
        // P2-3 新增保护：外卖、快递、导航、医院挂号
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.sankuai.meituan", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("me.ele", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.cainiao.wireless", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.sf.activity", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.jingdong.app.mall", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.autonavi.minimap", selfPkg))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.city.hospital.guahao", selfPkg))
        // 广告推送大户仍允许关闭通知
        assertFalse(IroncladWhitelist.shouldKeepNotifications("com.xunmeng.pinduoduo", selfPkg))
        assertFalse(IroncladWhitelist.shouldKeepNotifications("com.ss.android.article.news", selfPkg))
        assertFalse("com.jingdong.app.mall" in IroncladWhitelist.HIGH_SPAM_NOTIFICATION_PKGS)
    }

    @Test
    fun shortTokensDoNotFalseMatchUnrelatedPackages() {
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.goodtime.cleaner", selfPkg))
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.primetime.video", selfPkg))
    }

    @Test
    fun trustedRegularAppsAllowSafeCacheCleaning() {
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.ss.android.ugc.aweme", selfPkg))
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.xunmeng.pinduoduo", selfPkg))
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.taobao.taobao", selfPkg))
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.xingin.xhs", selfPkg))
        assertFalse(IroncladWhitelist.isStrictlyProtectedFromClean("com.ct.client", selfPkg))
        assertTrue(IroncladWhitelist.isTrustedFamilyApp("com.ss.android.ugc.aweme", selfPkg))
        assertTrue(IroncladWhitelist.isTrustedFamilyApp("com.ct.client", selfPkg))
    }

    @Test
    fun customUserProtectionWorks() {
        val custom = setOf("com.hospital.reg.app")
        assertTrue(IroncladWhitelist.isStrictlyProtectedFromClean("com.hospital.reg.app", selfPkg, custom))
        assertTrue(IroncladWhitelist.isTrustedFamilyApp("com.hospital.reg.app", selfPkg, custom))
        assertTrue(IroncladWhitelist.shouldKeepNotifications("com.hospital.reg.app", selfPkg, custom))
    }

    @Test
    fun targetAppWindowVerificationPreventsStalePageClicks() {
        assertTrue(
            CleanDecisionRules.matchesTargetAppWindow(
                "应用信息 抖音 版本 31.2.0 存储占用 1.2 GB 结束运行 卸载 清除数据",
                "抖音",
                "com.ss.android.ugc.aweme"
            )
        )
        assertFalse(
            CleanDecisionRules.matchesTargetAppWindow(
                "应用信息 微信 版本 8.0.50 存储占用 12 GB 结束运行 清除数据",
                "今日头条",
                "com.ss.android.article.news"
            )
        )
    }

    @Test
    fun dangerOnlyMenuNeverMisclassifiesBackgroundAppInfoPage() {
        val clearLabels = listOf("清除缓存", "清空缓存", "清理缓存", "clear cache")
        assertFalse(
            CleanDecisionRules.isDangerOnlyMenu(
                "应用信息 抖音 存储占用 1.2 GB 结束运行 卸载 清除数据",
                clearLabels
            )
        )
        assertTrue(CleanDecisionRules.isDangerOnlyMenu("清除全部数据 取消", clearLabels))
        assertFalse(CleanDecisionRules.isDangerOnlyMenu("清除全部数据 清除缓存 取消", clearLabels))
    }

    @Test
    fun installerBlockerUsesBuiltinRiskKeywordsAndAllowsUninstall() {
        val riskWords = IroncladWhitelist.ROGUE_NAME_HINTS
        // 卸载流氓软件无条件放行
        assertFalse(
            CleanDecisionRules.shouldBlockInstallerWindow(
                "要卸载「极速清理大师」吗？ 取消 卸载",
                riskWords
            )
        )
        // 恢复回归测试：即便调用方传入空词表，内置风险词仍拦截高风险未审核安装弹窗！
        assertTrue(
            CleanDecisionRules.shouldBlockInstallerWindow(
                "安全风险提示：该应用未经官方审核 取消 继续安装",
                emptyList()
            )
        )
        assertTrue(
            CleanDecisionRules.shouldBlockInstallerWindow(
                "是否安装「极速清理大师」？来自未知来源 取消 安装",
                riskWords
            )
        )
        assertFalse(
            CleanDecisionRules.shouldBlockInstallerWindow(
                "是否安装更新「高德地图」？ 取消 安装",
                riskWords
            )
        )
    }

    @Test
    fun dialogSafetyRulesWorkAccurately() {
        assertEquals(
            DialogDecision.NOT_A_DIALOG,
            CleanDecisionRules.evaluateCacheConfirmWindow("抖音 存储 256MB 结束运行 卸载 清除数据")
        )
        assertEquals(
            DialogDecision.WAIT_TRANSITION,
            CleanDecisionRules.evaluateCacheConfirmWindow("清除全部数据 清除缓存 取消")
        )
        assertEquals(
            DialogDecision.ABORT_DANGEROUS,
            CleanDecisionRules.evaluateCacheConfirmWindow("清除全部数据？所有文件、设置和账号都将永久删除 取消 确定")
        )
        assertEquals(
            DialogDecision.CONFIRM_CACHE,
            CleanDecisionRules.evaluateCacheConfirmWindow("清除缓存？ 取消 确定")
        )
    }

    @Test
    fun pbkdf2PinHashingLegacyUpgradeAndRecoveryCodeWork() {
        assertTrue(CleanDecisionRules.isValidPinFormat("2580"))
        assertFalse(CleanDecisionRules.isValidPinFormat("123"))
        assertFalse(CleanDecisionRules.isValidPinFormat("12ab"))

        // P2-2: 同一密码两次哈希因随机盐必须不同，但 verifyPin 均通过
        val h1 = CleanDecisionRules.hashPin("2580")
        val h2 = CleanDecisionRules.hashPin("2580")
        assertTrue(h1.startsWith("pbkdf2_sha256:100000:"))
        assertNotEquals(h1, h2)
        assertTrue(CleanDecisionRules.verifyPin("2580", h1))
        assertTrue(CleanDecisionRules.verifyPin("2580", h2))
        assertFalse(CleanDecisionRules.verifyPin("0852", h1))
        assertFalse(CleanDecisionRules.isLegacyPinHash(h1))

        // 兼容旧版 v6.1 单次 SHA-256 哈希
        val legacy = CleanDecisionRules.legacySha256Hash("2580")
        assertTrue(CleanDecisionRules.isLegacyPinHash(legacy))
        assertTrue(CleanDecisionRules.verifyPin("2580", legacy))
        assertFalse(CleanDecisionRules.verifyPin("9999", legacy))

        // P1-1: 8 位恢复码生成与校验（忽略大小写与短横线）
        val code = CleanDecisionRules.generateRecoveryCode()
        assertEquals(9, code.length)
        assertEquals('-', code[4])
        val recHash = CleanDecisionRules.hashRecoveryCode(code)
        assertTrue(CleanDecisionRules.verifyRecoveryCode(code, recHash))
        assertTrue(CleanDecisionRules.verifyRecoveryCode(code.lowercase().replace("-", " "), recHash))
        assertFalse(CleanDecisionRules.verifyRecoveryCode("AAAA-BBBB", recHash))
    }

    @Test
    fun pinLockoutBackoffScheduleIsAccurate() {
        assertEquals(0L, CleanDecisionRules.lockoutDurationMsForFailures(0))
        assertEquals(0L, CleanDecisionRules.lockoutDurationMsForFailures(2))
        assertEquals(30_000L, CleanDecisionRules.lockoutDurationMsForFailures(3))
        assertEquals(30_000L, CleanDecisionRules.lockoutDurationMsForFailures(5))
        assertEquals(300_000L, CleanDecisionRules.lockoutDurationMsForFailures(6))
        assertEquals(300_000L, CleanDecisionRules.lockoutDurationMsForFailures(9))
        assertEquals(1_800_000L, CleanDecisionRules.lockoutDurationMsForFailures(10))
        assertEquals(1_800_000L, CleanDecisionRules.lockoutDurationMsForFailures(15))
    }

    @Test
    fun permissionWizardPlansSequentialStepsProperly() {
        val s0 = PermissionSnapshot(
            hasUsageStats = false,
            isAndroid13Plus = true,
            restrictedConfirmed = false,
            cleanServiceRunning = false,
            cleanServiceZombie = false,
            hasExternalFiles = false,
            rogueServiceRunning = false
        )
        assertEquals(PermissionActionStep.USAGE_STATS, PermissionStepPlanner.nextRecommendedStep(s0))
        assertTrue(PermissionStepPlanner.shouldAutoOpenCenterOnLaunch(false, false))
        assertEquals(PermissionActionStep.RESTRICTED_SETTINGS, PermissionStepPlanner.nextRecommendedStep(s0.copy(hasUsageStats = true)))
        assertEquals(PermissionActionStep.CLEAN_ACCESSIBILITY, PermissionStepPlanner.nextRecommendedStep(s0.copy(hasUsageStats = true, restrictedConfirmed = true)))
        assertEquals(PermissionActionStep.EXTERNAL_FILES, PermissionStepPlanner.nextRecommendedStep(s0.copy(hasUsageStats = true, restrictedConfirmed = true, cleanServiceRunning = true)))
        assertEquals(PermissionActionStep.ALL_DONE, PermissionStepPlanner.nextRecommendedStep(s0.copy(hasUsageStats = true, restrictedConfirmed = true, cleanServiceRunning = true, hasExternalFiles = true)))
        assertFalse(PermissionStepPlanner.shouldAutoOpenCenterOnLaunch(true, true))
    }

    @Test
    fun recentlyCleanedFilterSkipsAlreadyCleanedAppsAfterMidwayCancel() {
        val apps = listOf("com.dragon.read", "com.ss.android.ugc.aweme", "com.xunmeng.pinduoduo")
        val now = 1_000_000L
        val ttl = 10L * 60_000L
        val cleaned = mapOf(
            "com.dragon.read" to (now - 60_000L),          // 1 分钟前刚清完 -> 必须跳过
            "com.ss.android.ugc.aweme" to (now - 700_000L) // 11 分钟前清的 -> 已过冷却，可重新清
        )
        val remaining = CleanDecisionRules.filterRecentlyCleaned(apps, cleaned, now, ttl) { it }
        assertEquals(listOf("com.ss.android.ugc.aweme", "com.xunmeng.pinduoduo"), remaining)
    }

    @Test
    fun userInterruptionDetectsHomeAndOtherAppsWithoutFalseTriggeringSettings() {
        val allowed = setOf("com.android.settings", "com.miui.securitycenter", "com.oplus.appdetail")
        assertFalse(CleanDecisionRules.isUserInterruptedForeground("com.android.settings", allowed))
        assertFalse(CleanDecisionRules.isUserInterruptedForeground("com.oplus.appdetail", allowed))
        assertFalse(CleanDecisionRules.isUserInterruptedForeground("com.android.systemui", allowed))
        assertFalse(CleanDecisionRules.isUserInterruptedForeground(null, allowed))
        // 按 Home 回到桌面或切去微信 -> 判定为用户主动中断！
        assertTrue(CleanDecisionRules.isUserInterruptedForeground("com.oppo.launcher", allowed))
        assertTrue(CleanDecisionRules.isUserInterruptedForeground("com.miui.home", allowed))
        assertTrue(CleanDecisionRules.isUserInterruptedForeground("com.tencent.mm", allowed))
    }

    @Test
    fun watchdogRequiresTwoConsecutiveNonAllowedHits() {
        val allowed = setOf("com.android.settings", "com.miui.securitycenter")
        var hits = 0
        hits = CleanDecisionRules.nextInterruptHits(hits, "com.miui.home", allowed)
        assertEquals(1, hits)
        hits = CleanDecisionRules.nextInterruptHits(hits, null, allowed)
        assertEquals(0, hits)
        hits = CleanDecisionRules.nextInterruptHits(hits, "com.miui.home", allowed)
        hits = CleanDecisionRules.nextInterruptHits(hits, "com.miui.home", allowed)
        assertEquals(2, hits)
        hits = CleanDecisionRules.nextInterruptHits(hits, "com.miui.securitycenter", allowed)
        assertEquals(0, hits)
    }

    @Test
    fun benignAccountNoticeInCacheDialogIsNotFalseAborted() {
        assertEquals(
            DialogDecision.CONFIRM_CACHE,
            CleanDecisionRules.evaluateCacheConfirmWindow("确定清除应用缓存？清除缓存不会影响您的账号登录 取消 确定")
        )
        assertEquals(
            DialogDecision.ABORT_DANGEROUS,
            CleanDecisionRules.evaluateCacheConfirmWindow("确定删除账号及所有本地记录？ 取消 确定")
        )
    }

    @Test
    fun sizeTokenExtractorDetectsStorageChangeAndIgnoresMobileTraffic() {
        val before = CleanDecisionRules.extractSizeTokens("应用信息 拼多多 存储占用 607MB 流量消耗 881.3MB 数据流量 1.5GB 缓存 120.5 MB")
        val after = CleanDecisionRules.extractSizeTokens("应用信息 拼多多 存储占用 486.5MB 流量消耗 882.0MB 数据流量 1.6GB 缓存 0 B")
        assertTrue("607mb" in before)
        assertTrue("120.5mb" in before)
        assertFalse("881.3mb" in before)
        assertFalse("1.5gb" in before)
        assertNotEquals(before, after)
        val onlyTrafficChanged = CleanDecisionRules.extractSizeTokens("应用信息 拼多多 存储占用 607MB 流量消耗 999.9MB 缓存 120.5 MB")
        assertEquals(before, onlyTrafficChanged)
    }

    @Test
    fun candidateRootFilterIgnoresSystemUiAndSelf() {
        assertTrue(CleanDecisionRules.shouldIgnoreCandidateRoot("com.android.systemui", selfPkg))
        assertTrue(CleanDecisionRules.shouldIgnoreCandidateRoot(selfPkg, selfPkg))
        assertFalse(CleanDecisionRules.shouldIgnoreCandidateRoot("com.miui.securitycenter", selfPkg))
        assertFalse(CleanDecisionRules.shouldIgnoreCandidateRoot("com.android.settings", selfPkg))
        assertFalse(CleanDecisionRules.shouldIgnoreCandidateRoot(null, selfPkg))
    }

    @Test
    fun secureAccessibilityStringBuilderPreservesOtherServices() {
        val selfComp = "com.custom.parentguard/com.custom.parentguard.CacheCleanAccessibilityService"
        val rogueComp = "com.custom.parentguard/com.custom.parentguard.RogueGuardAccessibilityService"
        val talkback = "com.google.android.marvin.talkback/.TalkBackService"

        val enabled1 = SecureAccessibilityHelper.buildUpdatedEnabledServices("$talkback:$rogueComp", selfComp, true)
        assertTrue(talkback in enabled1 && rogueComp in enabled1 && selfComp in enabled1)
        val enabled2 = SecureAccessibilityHelper.buildUpdatedEnabledServices(enabled1, selfComp, true)
        assertEquals(enabled1, enabled2)

        val disabled = SecureAccessibilityHelper.buildUpdatedEnabledServices(enabled1, selfComp, false)
        assertTrue(talkback in disabled && rogueComp in disabled)
        assertFalse(selfComp in disabled)

        val shortComp = "com.custom.parentguard/.CacheCleanAccessibilityService"
        val disabledShort = SecureAccessibilityHelper.buildUpdatedEnabledServices("$talkback:$shortComp", selfComp, false)
        assertEquals(talkback, disabledShort)
    }

    @Test
    fun apkResidueFilterOnlyMatchesApkFiles() {
        assertTrue(ApkResidueScanner.isSafeRemovableApkFileName("WeChat_8.0.50.apk"))
        assertTrue(ApkResidueScanner.isSafeRemovableApkFileName("installer.APK"))
        assertFalse(ApkResidueScanner.isSafeRemovableApkFileName(".apk"))
        assertFalse(ApkResidueScanner.isSafeRemovableApkFileName("family_photo.jpg"))
        assertFalse(ApkResidueScanner.isSafeRemovableApkFileName("video.mp4"))
        assertFalse(ApkResidueScanner.isSafeRemovableApkFileName("notes.apk.bak"))
    }

    @Test
    fun storageReminderThresholdTriggersAppropriately() {
        assertFalse(StorageReminderRules.shouldNotifyLowStorage(100_000_000_000L, 20_000_000_000L, 200_000_000L))
        assertTrue(StorageReminderRules.shouldNotifyLowStorage(100_000_000_000L, 10_000_000_000L, 100_000_000L))
        assertTrue(StorageReminderRules.shouldNotifyLowStorage(100_000_000_000L, 40_000_000_000L, 1_200_000_000L))
    }

    @Test
    fun whitelistBackupJsonRoundTripAndMalformedRejection() {
        val cfg = GuardConfig(
            autoDisableCleanAccessibility = false,
            alsoForceStopOnClean = true,
            voiceAnnounceOnFinish = true,
            weeklyStorageReminder = true
        )
        val encoded = WhitelistTransferCodec.encode(
            customProtected = setOf("com.local.hospital", "com.my.bank.app"),
            cfg = cfg,
            emergencyName = "儿子",
            emergencyPhone = "13800138000"
        )
        val decoded = WhitelistTransferCodec.decode(encoded)
        assertTrue(decoded != null)
        assertEquals(setOf("com.local.hospital", "com.my.bank.app"), decoded!!.customProtected)
        assertEquals(false, decoded.autoDisableCleanAccessibility)
        assertEquals(true, decoded.alsoForceStopOnClean)
        assertEquals(true, decoded.voiceAnnounceOnFinish)
        assertEquals(true, decoded.weeklyStorageReminder)
        assertEquals("儿子", decoded.emergencyName)
        assertEquals("13800138000", decoded.emergencyPhone)

        assertEquals(null, WhitelistTransferCodec.decode("not json"))
        assertEquals(null, WhitelistTransferCodec.decode("{\"format\":\"OTHER\"}"))
    }

    @Test
    fun phoneSanitizerKeepsSafeDialCharsOnly() {
        assertEquals("13800138000", CleanDecisionRules.sanitizePhoneNumber(" 138-0013-8000 "))
        assertEquals("+8613800138000", CleanDecisionRules.sanitizePhoneNumber("+86 138-0013-8000abc"))
    }

    @Test
    fun zombieComponentDetectionMatchesBothFullAndShortForms() {
        val full = "com.custom.parentguard/com.custom.parentguard.CacheCleanAccessibilityService"
        val short = "com.custom.parentguard/.CacheCleanAccessibilityService"
        val other = "com.google.android.marvin.talkback/.TalkBackService"

        assertTrue(SecureAccessibilityHelper.containsComponent("$other:$full", full))
        assertTrue(SecureAccessibilityHelper.containsComponent("$other:$short", full))
        assertFalse(SecureAccessibilityHelper.containsComponent(other, full))
        assertFalse(SecureAccessibilityHelper.containsComponent(null, full))
    }

    @Test
    fun volumeTargetCalculationRespectsBounds() {
        assertEquals(0, ElderRescueTools.computeTargetVolume(0))
        assertEquals(12, ElderRescueTools.computeTargetVolume(15, 0.8f))
        assertEquals(1, ElderRescueTools.computeTargetVolume(1, 0.8f))
        assertEquals(15, ElderRescueTools.computeTargetVolume(15, 1.5f))
    }

    @Test
    fun offlineNetworkDiagnosisIdentifiesAirplaneWifiAndMobileStates() {
        val air = ElderRescueTools.evaluateNetworkDiagnosis(airplaneModeOn = true, hasWifi = false, hasCellular = false, mobileDataEnabled = true)
        assertFalse(air.isHealthy)
        assertEquals(NetworkFixAction.OPEN_AIRPLANE_SETTINGS, air.action)

        val wifi = ElderRescueTools.evaluateNetworkDiagnosis(airplaneModeOn = false, hasWifi = true, hasCellular = false, mobileDataEnabled = false)
        assertTrue(wifi.isHealthy)

        val cell = ElderRescueTools.evaluateNetworkDiagnosis(airplaneModeOn = false, hasWifi = false, hasCellular = true, mobileDataEnabled = true)
        assertTrue(cell.isHealthy)

        val off = ElderRescueTools.evaluateNetworkDiagnosis(airplaneModeOn = false, hasWifi = false, hasCellular = false, mobileDataEnabled = false)
        assertFalse(off.isHealthy)
        assertEquals(NetworkFixAction.OPEN_INTERNET_PANEL, off.action)
    }

    @Test
    fun batteryTemperatureEvaluationLabelsAccurately() {
        assertEquals("正常", ElderRescueTools.evaluateBatteryTempLabel(32.5))
        assertEquals("微温", ElderRescueTools.evaluateBatteryTempLabel(39.0))
        assertEquals("偏烫（建议歇一会再充）", ElderRescueTools.evaluateBatteryTempLabel(44.2))
        assertEquals("偏冷", ElderRescueTools.evaluateBatteryTempLabel(3.0))
    }

    @Test
    fun largeMediaCleanerFiltersVideosAndScreenshotsSafely() {
        assertTrue(LargeMediaCleaner.isLargeVideoCandidate("VID_20261129.mp4", 80L * 1024L * 1024L))
        assertFalse(LargeMediaCleaner.isLargeVideoCandidate("VID_short.mp4", 10L * 1024L * 1024L))
        assertFalse(LargeMediaCleaner.isLargeVideoCandidate("IMG_family.jpg", 100L * 1024L * 1024L))

        assertTrue(LargeMediaCleaner.isScreenshotImage("Screenshot_2026-11-29.png"))
        assertTrue(LargeMediaCleaner.isScreenshotImage("screen_01.JPG"))
        assertFalse(LargeMediaCleaner.isScreenshotImage(".trashed_01.png"))
        assertFalse(LargeMediaCleaner.isScreenshotImage("record.mp4"))
    }

    @Test
    fun dndFilterNeverMisclassifiesUnknownAsActiveDnd() {
        // NotificationManager.INTERRUPTION_FILTER_UNKNOWN = 0, ALL = 1, PRIORITY = 2, NONE = 3, ALARMS = 4
        assertFalse(ElderRescueTools.isExplicitDndInterruptionFilter(0))
        assertFalse(ElderRescueTools.isExplicitDndInterruptionFilter(1))
        assertTrue(ElderRescueTools.isExplicitDndInterruptionFilter(2))
        assertTrue(ElderRescueTools.isExplicitDndInterruptionFilter(3))
        assertTrue(ElderRescueTools.isExplicitDndInterruptionFilter(4))
    }

    @Test
    fun unvalidatedWifiIsReportedAsRouterWithoutInternet() {
        val noNetWifi = ElderRescueTools.evaluateNetworkDiagnosis(
            airplaneModeOn = false,
            hasWifi = true,
            hasCellular = false,
            mobileDataEnabled = false,
            internetValidated = false
        )
        assertFalse(noNetWifi.isHealthy)
        assertTrue(noNetWifi.headline.contains("没网"))
        assertEquals("未知", ElderRescueTools.evaluateBatteryTempLabel(null))
    }

    @Test
    fun pathNormalizationDeduplicatesWeixinCaseVariants() {
        val a = LargeMediaCleaner.normalizePathKey("/storage/emulated/0/Download/WeiXin/demo.mp4")
        val b = LargeMediaCleaner.normalizePathKey("/storage/emulated/0/Download/Weixin/demo.mp4")
        assertEquals(a, b)
        assertEquals(
            ApkResidueScanner.normalizePathKey("/storage/emulated/0/Download/WeiXin/app.apk"),
            ApkResidueScanner.normalizePathKey("/storage/emulated/0/Download/Weixin/app.apk")
        )
    }

    @Test
    fun highRiskRemoteAndScamAppsAreFlaggedUnlessChildMarksSafe() {
        // 常见远控工具与电诈涉诈马甲应被识别
        assertTrue(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.oray.sunlogin", "向日葵远程控制", selfPkg))
        assertTrue(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.todesk", "ToDesk", selfPkg))
        assertTrue(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.unknown.fake", "银联会议", selfPkg))
        assertTrue(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.unknown.fake2", "百万保障客服共享", selfPkg))

        // 正常软件与微信/银行绝不误报
        assertFalse(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.tencent.mm", "微信", selfPkg))
        assertFalse(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.ss.android.ugc.aweme", "抖音", selfPkg))

        // 若子女自用向日葵并加入个人保护名单，必须立刻消警
        val childCustom = setOf("com.oray.sunlogin")
        assertFalse(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.oray.sunlogin", "向日葵远程控制", selfPkg, childCustom))
    }

    @Test
    fun recentInstallWindowDetectsLastSevenDaysAccurately() {
        val now = 2_000_000_000_000L
        val twoDaysAgo = now - 2L * 86_400_000L
        val tenDaysAgo = now - 10L * 86_400_000L

        val recent = InstalledAppAuditItem("a.b", "新装软件", false, false, false, false, false, twoDaysAgo)
        val old = InstalledAppAuditItem("c.d", "旧软件", false, false, false, false, false, tenDaysAgo)
        val unknown = InstalledAppAuditItem("e.f", "未知时间", false, false, false, false, false, 0L)

        assertTrue(recent.isInstalledWithinDays(now, 7))
        assertFalse(old.isInstalledWithinDays(now, 7))
        assertFalse(unknown.isInstalledWithinDays(now, 7))
    }

    @Test
    fun backupCodecRoundTripsHideChildTabOption() {
        val cfg = GuardConfig(hideChildTabOnHome = true)
        val encoded = WhitelistTransferCodec.encode(emptySet(), cfg, "儿子", "13800138000")
        val decoded = WhitelistTransferCodec.decode(encoded)
        assertTrue(decoded != null)
        assertEquals(true, decoded!!.hideChildTabOnHome)
    }

    @Test
    fun antiScamAlertCountDoesNotDoubleCountDualFlaggedApps() {
        val dualApp = InstalledAppAuditItem(
            packageName = "com.scam.dual",
            appName = "银联会议强力清理",
            isBuiltInStrict = false,
            isCustomLocked = false,
            isTrustedRegular = false,
            isSuspectRogue = true,
            isHighRiskRemote = true
        )
        val rogueOnly = InstalledAppAuditItem(
            packageName = "com.scam.rogue",
            appName = "走路赚钱清理大师",
            isBuiltInStrict = false,
            isCustomLocked = false,
            isTrustedRegular = false,
            isSuspectRogue = true,
            isHighRiskRemote = false
        )
        val snap = GuardSnapshot(auditedApps = listOf(dualApp, rogueOnly))
        assertEquals(1, snap.highRiskRemoteCount)
        assertEquals(2, snap.suspectRogueCount)
        assertEquals(2, snap.antiScamAlertCount)
    }

    @Test
    fun installerBlockerStopsScamRemoteApkInstallButAllowsUninstall() {
        val keywords = listOf("未知来源", "高风险") + IroncladWhitelist.ROGUE_NAME_HINTS + IroncladWhitelist.SCAM_REMOTE_NAME_HINTS
        assertTrue(CleanDecisionRules.shouldBlockInstallerWindow("是否安装 银联会议？ 取消 安装", keywords))
        assertTrue(CleanDecisionRules.shouldBlockInstallerWindow("正在安装 百万保障客服共享 取消 继续安装", keywords))
        assertFalse(CleanDecisionRules.shouldBlockInstallerWindow("要卸载 银联会议 吗？ 取消 确定", keywords))
    }

    @Test
    fun volumeRestoreDistinguishesDndFromSecurityExceptionAndZeroRing() {
        val dnd = ElderRescueTools.buildVolumeRestoreResult(dndActive = true, ringPermissionDenied = false, ringStillZero = true)
        assertTrue(dnd.blockedByDnd)
        assertTrue(dnd.message.contains("勿扰"))

        val perm = ElderRescueTools.buildVolumeRestoreResult(dndActive = false, ringPermissionDenied = true, ringStillZero = false)
        assertFalse(perm.blockedByDnd)
        assertFalse(perm.message.contains("勿扰"))
        assertTrue(perm.message.contains("侧边音量加键"))

        val zero = ElderRescueTools.buildVolumeRestoreResult(dndActive = false, ringPermissionDenied = false, ringStillZero = true)
        assertFalse(zero.blockedByDnd)
        assertFalse(zero.message.contains("勿扰"))

        val ok = ElderRescueTools.buildVolumeRestoreResult(dndActive = false, ringPermissionDenied = false, ringStillZero = false)
        assertFalse(ok.blockedByDnd)
        assertTrue(ok.message.contains("恢复好啦"))
    }

    @Test
    fun genericRemoteWordsFlagAuditWithoutFalseBlockingNormalInstaller() {
        // 「云客服 / 远程协助」仍会在反诈列表提醒核对，但绝不放进自动安装拦截词表误杀正常 App 安装
        assertTrue(IroncladWhitelist.isHighRiskRemoteOrScamApp("com.normal.work", "企业云客服", selfPkg))
        val installKeywords = listOf("未知来源", "高风险") + IroncladWhitelist.ROGUE_NAME_HINTS + IroncladWhitelist.SCAM_REMOTE_NAME_HINTS
        assertFalse(CleanDecisionRules.shouldBlockInstallerWindow("是否安装 企业云客服？ 取消 安装", installKeywords))
        assertTrue(CleanDecisionRules.shouldBlockInstallerWindow("是否安装 银联会议？ 取消 安装", installKeywords))
    }

    @Test
    fun largeMediaPathWhitelistEnforcesStrictDirectoryBoundaries() {
        val allowed = listOf("/storage/emulated/0/Download", "/storage/emulated/0/Pictures/Screenshots")
        assertTrue(LargeMediaCleaner.isPathWithinAllowedDirs("/storage/emulated/0/Download/WeiXin/video.mp4", allowed))
        assertTrue(LargeMediaCleaner.isPathWithinAllowedDirs("/storage/emulated/0/pictures/screenshots/s1.png", allowed))
        // 前缀相似目录（Download2）与普通相册照片目录（DCIM/Camera 不在截屏白名单）必须拒绝
        assertFalse(LargeMediaCleaner.isPathWithinAllowedDirs("/storage/emulated/0/Download2/video.mp4", allowed))
        assertFalse(LargeMediaCleaner.isPathWithinAllowedDirs("/storage/emulated/0/DCIM/Camera/family.jpg", allowed))
    }

    @Test
    fun thirdPartyAccessibilityAuditFlagsUnknownButIgnoresSelfSystemAndCustomSafe() {
        assertTrue(SecurityAuditTools.isSuspiciousThirdPartyAccessibility("com.unknown.spy", isSystemApp = false, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousThirdPartyAccessibility(selfPkg, isSystemApp = false, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousThirdPartyAccessibility("com.miui.accessibility", isSystemApp = true, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousThirdPartyAccessibility("li.songe.gkd", isSystemApp = false, selfPackage = selfPkg, customProtected = setOf("li.songe.gkd")))
    }

    @Test
    fun defaultAppHijackAuditFlagsUnknownThirdPartyLauncherOrBrowser() {
        assertTrue(SecurityAuditTools.isSuspiciousDefaultApp("com.fake.speedlauncher", isSystemApp = false, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousDefaultApp("com.miui.home", isSystemApp = true, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousDefaultApp("com.quark.browser", isSystemApp = false, selfPackage = selfPkg))
        assertFalse(SecurityAuditTools.isSuspiciousDefaultApp("android", isSystemApp = false, selfPackage = selfPkg))
    }

    @Test
    fun duplicateFileGroupingKeepsNewestAndListsOlderCopies() {
        val a = CleanMediaItem("/d/v1.mp4", "v1.mp4", "微信下载", 10_000_000L, 1000L, CleanMediaCategory.DUPLICATE)
        val b = CleanMediaItem("/d/v2.mp4", "v2.mp4", "微信下载", 10_000_000L, 2000L, CleanMediaCategory.DUPLICATE)
        val c = CleanMediaItem("/d/unique.mp4", "unique.mp4", "微信下载", 12_000_000L, 3000L, CleanMediaCategory.DUPLICATE)
        val groups = LargeMediaCleaner.groupDuplicatesByHash(listOf(a, b, c)) {
            if (it.sizeBytes == 10_000_000L) "same_hash_123" else "other_hash"
        }
        assertEquals(1, groups.size)
        assertEquals("v2.mp4", groups[0].keeper.fileName)
        assertEquals(1, groups[0].duplicates.size)
        assertEquals("v1.mp4", groups[0].duplicates[0].fileName)
    }

    @Test
    fun defaultConfigHidesChildTabOnElderHomeToPreventAccidentalTaps() {
        val defaultCfg = GuardConfig()
        assertTrue(defaultCfg.hideChildTabOnHome)
    }

    @Test
    fun externalShortcutActionRoutingCoversWidgetShortcutsAndAppPreferences() {
        assertEquals(ExternalShortcutAction.QUICK_CLEAN, resolveExternalShortcutAction(null, true))
        assertEquals(ExternalShortcutAction.QUICK_CLEAN, resolveExternalShortcutAction("com.custom.parentguard.ACTION_WIDGET_CLEAN", false))
        assertEquals(ExternalShortcutAction.RESTORE_VOLUME, resolveExternalShortcutAction("com.custom.parentguard.ACTION_SHORTCUT_VOLUME", false))
        assertEquals(ExternalShortcutAction.OPEN_FAMILY_CARD, resolveExternalShortcutAction("com.custom.parentguard.ACTION_SHORTCUT_FAMILY_CARD", false))
        assertEquals(ExternalShortcutAction.OPEN_CHILD_MODE, resolveExternalShortcutAction(ACTION_APP_PREFERENCES_COMPAT, false))
        assertEquals(ExternalShortcutAction.NONE, resolveExternalShortcutAction("android.intent.action.MAIN", false))
    }

    @Test
    fun permissionChainAutoAdvancesOnProgressAndPausesIfStepSkipped() {
        // 开启使用情况后：从 USAGE_STATS 推进到 RESTRICTED_SETTINGS -> 自动接力
        assertEquals(
            ChainResumeDecision.ADVANCE_TO_NEXT,
            PermissionStepPlanner.decideChainOnResume(
                chainActive = true,
                lastLaunchedStep = PermissionActionStep.USAGE_STATS,
                currentNextStep = PermissionActionStep.RESTRICTED_SETTINGS
            )
        )
        // 用户没开就按返回（当前步骤仍停在 USAGE_STATS）-> 立即暂停防死循环
        assertEquals(
            ChainResumeDecision.PAUSE_STEP_INCOMPLETE,
            PermissionStepPlanner.decideChainOnResume(
                chainActive = true,
                lastLaunchedStep = PermissionActionStep.USAGE_STATS,
                currentNextStep = PermissionActionStep.USAGE_STATS
            )
        )
        // 全部就绪 -> 结束接力
        assertEquals(
            ChainResumeDecision.COMPLETE_ALL,
            PermissionStepPlanner.decideChainOnResume(
                chainActive = true,
                lastLaunchedStep = PermissionActionStep.EXTERNAL_FILES,
                currentNextStep = PermissionActionStep.ALL_DONE
            )
        )
        // 未开启连续接力 -> IDLE
        assertEquals(
            ChainResumeDecision.IDLE,
            PermissionStepPlanner.decideChainOnResume(
                chainActive = false,
                lastLaunchedStep = PermissionActionStep.USAGE_STATS,
                currentNextStep = PermissionActionStep.CLEAN_ACCESSIBILITY
            )
        )
    }

    @Test
    fun remainingChainStepsCountTracksPendingPermissionsAccurately() {
        val empty13 = PermissionSnapshot(
            hasUsageStats = false,
            isAndroid13Plus = true,
            restrictedConfirmed = false,
            cleanServiceRunning = false,
            cleanServiceZombie = false,
            hasExternalFiles = false,
            rogueServiceRunning = false
        )
        assertEquals(4, PermissionStepPlanner.remainingChainStepsCount(empty13))
        assertEquals(3, PermissionStepPlanner.remainingChainStepsCount(empty13.copy(hasUsageStats = true)))
        assertEquals(2, PermissionStepPlanner.remainingChainStepsCount(empty13.copy(hasUsageStats = true, restrictedConfirmed = true)))
        assertEquals(1, PermissionStepPlanner.remainingChainStepsCount(empty13.copy(hasUsageStats = true, restrictedConfirmed = true, cleanServiceRunning = true)))
        assertEquals(0, PermissionStepPlanner.remainingChainStepsCount(empty13.copy(hasUsageStats = true, restrictedConfirmed = true, cleanServiceRunning = true, hasExternalFiles = true)))
        // Android 12 及以下跳过受限设置步 -> 初始共 3 步
        assertEquals(3, PermissionStepPlanner.remainingChainStepsCount(empty13.copy(isAndroid13Plus = false)))
    }
}
