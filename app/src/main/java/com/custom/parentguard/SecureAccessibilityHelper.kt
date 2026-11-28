package com.custom.parentguard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/**
 * ADB 一次性授权无感自动开关无障碍工具 v7.5：
 * - 修复僵尸无障碍（设置里已勾选但进程被系统杀掉）无法靠重写同字符串重新绑定的 Bug：
 *   检测到目标组件已在 ENABLED_ACCESSIBILITY_SERVICES 中时，自动先移除再等待 180ms 重新写入，强制系统重新拉起服务！
 */
object SecureAccessibilityHelper {

    const val ADB_GRANT_COMMAND =
        "adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS"

    const val ADB_GRANT_BOTH_COMMAND =
        "adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS && adb shell appops set com.custom.parentguard GET_USAGE_STATS allow"

    fun hasWriteSecureSettings(context: Context): Boolean {
        return try {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_SECURE_SETTINGS
            ) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun cacheCleanComponentName(context: Context): String {
        return "${context.packageName}/${CacheCleanAccessibilityService::class.java.name}"
    }

    fun containsComponent(existing: String?, targetComponent: String): Boolean {
        val parts = (existing ?: "")
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val shortForm = toShortComponentName(targetComponent)
        return parts.any { entry ->
            entry.equals(targetComponent, ignoreCase = false) ||
                (shortForm != null && entry.equals(shortForm, ignoreCase = false))
        }
    }

    fun buildUpdatedEnabledServices(
        existing: String?,
        targetComponent: String,
        enable: Boolean
    ): String {
        val parts = (existing ?: "")
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val shortForm = toShortComponentName(targetComponent)
        val filtered = parts.filterNot { entry ->
            entry.equals(targetComponent, ignoreCase = false) ||
                (shortForm != null && entry.equals(shortForm, ignoreCase = false))
        }

        val finalList = if (enable) {
            (filtered + targetComponent).distinct()
        } else {
            filtered.distinct()
        }
        return finalList.joinToString(":")
    }

    private fun toShortComponentName(fullComponent: String): String? {
        val slash = fullComponent.indexOf('/')
        if (slash <= 0 || slash >= fullComponent.length - 1) return null
        val pkg = fullComponent.substring(0, slash)
        val cls = fullComponent.substring(slash + 1)
        return if (cls.startsWith("$pkg.")) {
            "$pkg/${cls.removePrefix(pkg)}"
        } else {
            null
        }
    }

    /** 支持唤醒僵尸休眠服务：若组件已在设置中但服务未连接，先静默摘除 180ms 再重新写入强制拉起 */
    suspend fun ensureCacheCleanServiceEnabledSilently(context: Context): Boolean {
        if (!hasWriteSecureSettings(context)) return false
        return try {
            val resolver = context.contentResolver
            val comp = cacheCleanComponentName(context)
            val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val alreadyListed = containsComponent(current, comp)

            if (alreadyListed && !CacheCleanAccessibilityService.isServiceRunning()) {
                val stripped = buildUpdatedEnabledServices(current, comp, enable = false)
                Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, stripped)
                CleanDiagLogger.log(context, "adb_silent_revive_zombie step=disable_first")
                delay(180L)
            }

            val latest = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val updated = buildUpdatedEnabledServices(latest, comp, enable = true)
            val ok1 = Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
            val ok2 = Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            CleanDiagLogger.log(context, "adb_silent_enable ok=${ok1 && ok2} revivedZombie=$alreadyListed")
            ok1 && ok2
        } catch (e: Exception) {
            CleanDiagLogger.log(context, "adb_silent_enable_err ${e.message}")
            false
        }
    }

    fun disableCacheCleanServiceSilently(context: Context): Boolean {
        if (!hasWriteSecureSettings(context)) return false
        return try {
            val resolver = context.contentResolver
            val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val comp = cacheCleanComponentName(context)
            val updated = buildUpdatedEnabledServices(current, comp, enable = false)
            val ok = Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
            if (updated.isEmpty()) {
                Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
            }
            CleanDiagLogger.log(context, "adb_silent_disable ok=$ok")
            ok
        } catch (_: Exception) {
            false
        }
    }
}
