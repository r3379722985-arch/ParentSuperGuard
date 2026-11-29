package com.custom.parentguard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

data class ThirdPartyAccessibilityItem(
    val packageName: String,
    val appName: String,
    val serviceName: String
)

data class DefaultAppAuditReport(
    val homePackage: String,
    val homeAppName: String,
    val homeSuspicious: Boolean,
    val browserPackage: String,
    val browserAppName: String,
    val browserSuspicious: Boolean
) {
    val hasAnyHijack: Boolean get() = homeSuspicious || browserSuspicious
}

/**
 * 零新增权限反诈安检工具 v8.2：
 * 1. 扫描所有已开启无障碍权限的第三方软件（精准揪出“黑屏盗刷/自动输验证码”电诈木马）；
 * 2. 检测默认桌面与默认浏览器是否被陌生第三方流氓软件劫持。
 */
object SecurityAuditTools {

    fun isSuspiciousThirdPartyAccessibility(
        packageName: String,
        isSystemApp: Boolean,
        selfPackage: String,
        customProtected: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isBlank() || packageName == selfPackage) return false
        if (isSystemApp) return false
        if (packageName in customProtected) return false
        if (IroncladWhitelist.isStrictlyProtectedFromClean(packageName, selfPackage, customProtected)) return false
        return true
    }

    fun scanThirdPartyAccessibilityServices(
        context: Context,
        customProtected: Set<String> = emptySet()
    ): List<ThirdPartyAccessibilityItem> {
        return try {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return emptyList()
            val pm = context.packageManager
            val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?: return emptyList()
            val seen = LinkedHashSet<String>()
            val result = mutableListOf<ThirdPartyAccessibilityItem>()
            for (svc in enabled) {
                val svcInfo = svc.resolveInfo?.serviceInfo ?: continue
                val pkg = svcInfo.packageName ?: continue
                if (pkg in seen) continue
                val appInfo = try {
                    pm.getApplicationInfo(pkg, 0)
                } catch (_: Exception) {
                    null
                }
                val isSys = appInfo != null &&
                    ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
                if (!isSuspiciousThirdPartyAccessibility(pkg, isSys, context.packageName, customProtected)) {
                    continue
                }
                seen.add(pkg)
                val appLabel = try {
                    if (appInfo != null) pm.getApplicationLabel(appInfo).toString() else pkg
                } catch (_: Exception) {
                    pkg
                }
                val svcLabel = try {
                    svcInfo.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: svcInfo.name
                } catch (_: Exception) {
                    svcInfo.name
                }
                result.add(ThirdPartyAccessibilityItem(pkg, appLabel, svcLabel))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * 常见正规第三方浏览器（家人主动装的）：默认浏览器是它们属于正常使用，不能报「被劫持」，
     * 否则长辈会收到一次纯属虚惊的红色警报。真正要抓的是陌生劫持类桌面/浏览器。
     */
    private val TRUSTED_BROWSERS = setOf(
        "com.tencent.mtt",          // QQ 浏览器
        "com.microsoft.emmx",       // Microsoft Edge
        "org.mozilla.firefox",      // Firefox
        "com.brave.browser",        // Brave
        "com.opera.browser",        // Opera
        "mark.via",                 // Via 浏览器
        "com.android.chrome"        // Chrome（通常为系统更新应用，这里兜底）
    )

    fun isSuspiciousDefaultApp(
        packageName: String,
        isSystemApp: Boolean,
        selfPackage: String,
        customProtected: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isBlank() || packageName == "android" || packageName == selfPackage) return false
        if (isSystemApp) return false
        if (packageName in customProtected) return false
        if (packageName in TRUSTED_BROWSERS) return false
        if (IroncladWhitelist.isTrustedFamilyApp(packageName, selfPackage, customProtected)) return false
        return true
    }

    fun auditDefaultApps(
        context: Context,
        customProtected: Set<String> = emptySet()
    ): DefaultAppAuditReport {
        val pm = context.packageManager

        fun resolveTarget(intent: Intent): Triple<String, String, Boolean> {
            return try {
                val ri = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                val pkg = ri?.activityInfo?.packageName ?: ""
                if (pkg.isBlank() || pkg == "android") {
                    return Triple("", "系统默认", false)
                }
                val appInfo = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { null }
                val isSys = appInfo != null &&
                    ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
                val label = try {
                    if (appInfo != null) pm.getApplicationLabel(appInfo).toString() else pkg
                } catch (_: Exception) {
                    pkg
                }
                val suspicious = isSuspiciousDefaultApp(pkg, isSys, context.packageName, customProtected)
                Triple(pkg, label, suspicious)
            } catch (_: Exception) {
                Triple("", "未知", false)
            }
        }

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val (homePkg, homeName, homeSus) = resolveTarget(homeIntent)
        val (browserPkg, browserName, browserSus) = resolveTarget(browserIntent)

        return DefaultAppAuditReport(
            homePackage = homePkg,
            homeAppName = homeName,
            homeSuspicious = homeSus,
            browserPackage = browserPkg,
            browserAppName = browserName,
            browserSuspicious = browserSus
        )
    }

    fun openDefaultAppsSettings(context: Context) {
        val intents = listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) else null,
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }
}
