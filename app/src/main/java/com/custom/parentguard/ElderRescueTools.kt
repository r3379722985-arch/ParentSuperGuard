package com.custom.parentguard

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class NetworkFixAction {
    NONE,
    OPEN_AIRPLANE_SETTINGS,
    OPEN_INTERNET_PANEL
}

data class VolumeRestoreResult(
    val restoredOk: Boolean,
    val blockedByDnd: Boolean,
    val message: String
)

data class NetworkDiagReport(
    val isHealthy: Boolean,
    val headline: String,
    val detail: String,
    val action: NetworkFixAction,
    val actionLabel: String
)

data class BatteryHealthInfo(
    val levelPercent: Int,
    val tempCelsius: Double?,
    val tempLabel: String,
    val healthLabel: String,
    val isCharging: Boolean
)

/**
 * 长辈高频救急工具引擎 v8.0.1（零联网、零敏感权限、零震动）：
 * 1. 一键恢复大音量（精准识别勿扰模式，绝不把 INTERRUPTION_FILTER_UNKNOWN 误判成勿扰）；
 * 2. 离线断网自检（飞行模式 / Wi-Fi 无外网 / 流量关闭一眼查明）；
 * 3. 一键应急手电筒（接入 TorchCallback 与系统控制中心双向实时同步）；
 * 4. 电池与设备健康读取（可空温度防 0℃ 假值误判）。
 */
object ElderRescueTools {

    fun computeTargetVolume(maxVolume: Int, ratio: Float = 0.8f): Int {
        if (maxVolume <= 0) return 0
        return (maxVolume * ratio).roundToInt().coerceIn(1, maxVolume)
    }

    /** 只有明确的勿扰枚举才算开启勿扰，绝不把 INTERRUPTION_FILTER_UNKNOWN (0) 误判成勿扰 */
    fun isExplicitDndInterruptionFilter(filter: Int): Boolean {
        return filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
            filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
    }

    /** P3-5：检测当前是否处于静音/振动或明确勿扰态，避免老人在医院/银行/开会时手滑一下音量突然炸出 */
    fun isCurrentlySilentOrVibrateOrDnd(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val silentOrVibrate = am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val dnd = try {
                nm != null && isExplicitDndInterruptionFilter(nm.currentInterruptionFilter)
            } catch (_: Exception) {
                false
            }
            silentOrVibrate || dnd
        } catch (_: Exception) {
            false
        }
    }

    /** P2-2：严格区分明确勿扰、系统权限拦截与铃声未升起，绝不把权限异常误报成「手机开着勿扰」 */
    fun buildVolumeRestoreResult(
        dndActive: Boolean,
        ringPermissionDenied: Boolean,
        ringStillZero: Boolean
    ): VolumeRestoreResult {
        return when {
            dndActive -> VolumeRestoreResult(
                restoredOk = true,
                blockedByDnd = true,
                message = "已把微信/视频声音调大！但手机正开着「勿扰/免打扰」挡住了来电铃声，请去声音设置里关掉「勿扰」。"
            )
            ringPermissionDenied -> VolumeRestoreResult(
                restoredOk = true,
                blockedByDnd = false,
                message = "已把微信/视频声音调大！但系统不让本软件修改来电铃声，请按一下手机侧边音量加键调大铃声。"
            )
            ringStillZero -> VolumeRestoreResult(
                restoredOk = true,
                blockedByDnd = false,
                message = "已把微信/视频声音调大！来电铃声没调上去，请手动按一下手机侧边音量加键。"
            )
            else -> VolumeRestoreResult(
                restoredOk = true,
                blockedByDnd = false,
                message = "声音恢复好啦！来电铃声、微信语音和闹钟都已调成大音量（约 80%）。"
            )
        }
    }

    fun restoreComfortableVolume(context: Context): VolumeRestoreResult {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return VolumeRestoreResult(false, false, "无法读取手机音量服务。")
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val dndActive = try {
                nm != null && isExplicitDndInterruptionFilter(nm.currentInterruptionFilter)
            } catch (_: Exception) {
                false
            }

            val musicTarget = computeTargetVolume(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0.80f)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, musicTarget, 0)

            val alarmTarget = computeTargetVolume(am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0.85f)
            try {
                am.setStreamVolume(AudioManager.STREAM_ALARM, alarmTarget, 0)
            } catch (_: Exception) {
            }

            var ringPermissionDenied = false
            var ringStillZero = false
            val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING)
            try {
                if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                    am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                }
                val ringTarget = computeTargetVolume(ringMax, 0.85f)
                am.setStreamVolume(AudioManager.STREAM_RING, ringTarget, 0)
                if (ringMax > 0 && am.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                    ringStillZero = true
                }
            } catch (_: SecurityException) {
                ringPermissionDenied = true
            } catch (_: Exception) {
                if (ringMax > 0 && am.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                    ringStillZero = true
                }
            }

            buildVolumeRestoreResult(
                dndActive = dndActive,
                ringPermissionDenied = ringPermissionDenied,
                ringStillZero = ringStillZero
            )
        } catch (e: Exception) {
            VolumeRestoreResult(false, false, "恢复音量遇到限制：${e.message ?: "请手动按手机侧边音量加键"}")
        }
    }

    fun evaluateNetworkDiagnosis(
        airplaneModeOn: Boolean,
        hasWifi: Boolean,
        hasCellular: Boolean,
        mobileDataEnabled: Boolean,
        internetValidated: Boolean = true
    ): NetworkDiagReport {
        if (airplaneModeOn) {
            return NetworkDiagReport(
                isHealthy = false,
                headline = "查出原因啦：误开了「飞行模式」",
                detail = if (hasWifi) {
                    "虽然连着 Wi-Fi，但手机开着「飞行模式」，别人打不进电话、也收不到短信验证码。点下面按钮把「飞行模式」关掉！"
                } else {
                    "飞行模式会把 Wi-Fi、流量和电话信号全断掉。点下面按钮进去把「飞行模式」开关关掉，网络立刻恢复！"
                },
                action = NetworkFixAction.OPEN_AIRPLANE_SETTINGS,
                actionLabel = "去关飞行模式"
            )
        }
        if (hasWifi) {
            return if (internetValidated) {
                NetworkDiagReport(
                    isHealthy = true,
                    headline = "Wi-Fi 已连上，手机网络正常",
                    detail = "当前正连着 Wi-Fi 且网络通畅。如果某个软件打不开，可以退回桌面重新打开该软件试试。",
                    action = NetworkFixAction.OPEN_INTERNET_PANEL,
                    actionLabel = "看看 Wi-Fi 列表"
                )
            } else {
                NetworkDiagReport(
                    isHealthy = false,
                    headline = "连着 Wi-Fi，但路由器没网",
                    detail = "手机已经连上 Wi-Fi，但路由器目前上不去网（或公共 Wi-Fi 需要认证）。建议拔掉家里路由器电源等 10 秒再插上，或点下面改用手机流量。",
                    action = NetworkFixAction.OPEN_INTERNET_PANEL,
                    actionLabel = "切换 Wi-Fi / 流量"
                )
            }
        }
        if (hasCellular) {
            return if (internetValidated) {
                NetworkDiagReport(
                    isHealthy = true,
                    headline = "手机流量（4G/5G）已连上",
                    detail = "当前用的是手机流量。如果在家想省流量，点下面按钮连上家里 Wi-Fi 就行。",
                    action = NetworkFixAction.OPEN_INTERNET_PANEL,
                    actionLabel = "去连家里 Wi-Fi"
                )
            } else {
                NetworkDiagReport(
                    isHealthy = false,
                    headline = "手机有信号，但流量上不去网",
                    detail = "可能是手机卡欠费停机，或当前位置信号太弱。可先点下面检查网络，或连上家里 Wi-Fi。",
                    action = NetworkFixAction.OPEN_INTERNET_PANEL,
                    actionLabel = "去检查网络开关"
                )
            }
        }
        if (!mobileDataEnabled) {
            return NetworkDiagReport(
                isHealthy = false,
                headline = "查出原因啦：Wi-Fi 没连，手机流量也关了",
                detail = "出门在外需要打开「移动数据 / 手机流量」，在家需要连上 Wi-Fi。点下面按钮打开其中一个就能上网！",
                action = NetworkFixAction.OPEN_INTERNET_PANEL,
                actionLabel = "去开 Wi-Fi / 流量"
            )
        }
        return NetworkDiagReport(
            isHealthy = false,
            headline = "当前没有连上网络",
            detail = "既没连上 Wi-Fi，手机流量也没有信号（可能是停机欠费，或所在位置信号太弱）。点下面按钮检查 Wi-Fi 或移动数据开关。",
            action = NetworkFixAction.OPEN_INTERNET_PANEL,
            actionLabel = "去检查网络开关"
        )
    }

    fun diagnoseNetworkOffline(context: Context): NetworkDiagReport {
        val airplaneOn = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
        val mobileDataOn = try {
            Settings.Global.getInt(context.contentResolver, "mobile_data", 1) != 0
        } catch (_: Exception) {
            true
        }
        var hasWifi = false
        var hasCellular = false
        var validated = true
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
            if (caps != null) {
                hasWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                hasCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        } catch (_: Exception) {
        }
        return evaluateNetworkDiagnosis(
            airplaneModeOn = airplaneOn,
            hasWifi = hasWifi,
            hasCellular = hasCellular,
            mobileDataEnabled = mobileDataOn,
            internetValidated = validated
        )
    }

    fun openNetworkFixSettings(context: Context, action: NetworkFixAction) {
        try {
            when (action) {
                NetworkFixAction.OPEN_AIRPLANE_SETTINGS -> {
                    context.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                }
                NetworkFixAction.OPEN_INTERNET_PANEL -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        context.startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                    } else {
                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                    }
                }
                NetworkFixAction.NONE -> Unit
            }
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            } catch (_: Exception) {
                try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
            }
        }
    }

    fun evaluateBatteryTempLabel(tempCelsius: Double?): String {
        if (tempCelsius == null) return "未知"
        return when {
            tempCelsius >= 43.0 -> "偏烫（建议歇一会再充）"
            tempCelsius >= 38.5 -> "微温"
            tempCelsius <= 5.0 -> "偏冷"
            else -> "正常"
        }
    }

    fun readBatteryHealth(context: Context): BatteryHealthInfo {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 0
            val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            val tempC = if (tempRaw != Int.MIN_VALUE && tempRaw > -500 && tempRaw < 1500) tempRaw / 10.0 else null
            val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
                ?: BatteryManager.BATTERY_HEALTH_GOOD
            val healthText = when (healthCode) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "良好"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "过热"
                BatteryManager.BATTERY_HEALTH_DEAD -> "老化严重"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "电压异常"
                BatteryManager.BATTERY_HEALTH_COLD -> "低温"
                else -> "正常"
            }
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            BatteryHealthInfo(
                levelPercent = pct,
                tempCelsius = tempC,
                tempLabel = evaluateBatteryTempLabel(tempC),
                healthLabel = healthText,
                isCharging = charging
            )
        } catch (_: Exception) {
            BatteryHealthInfo(0, null, "未知", "未知", false)
        }
    }
}

/** 免相机权限后置手电筒控制器（接入系统 TorchCallback，与控制中心状态双向同步） */
object FlashlightController {

    private val _isOn = MutableStateFlow(false)
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var callbackRegistered = false
    @Volatile
    private var trackedCameraId: String? = null

    private fun findBackFlashCameraId(cm: CameraManager): String? {
        return try {
            var fallback: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) return id
                if (fallback == null) fallback = id
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }

    fun ensureSyncedWithSystem(context: Context) {
        if (callbackRegistered) return
        val appCtx = context.applicationContext ?: context
        try {
            val cm = appCtx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val targetId = findBackFlashCameraId(cm) ?: return
            trackedCameraId = targetId
            cm.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == trackedCameraId) {
                            _isOn.value = enabled
                        }
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId == trackedCameraId) {
                            _isOn.value = false
                        }
                    }
                },
                mainHandler
            )
            callbackRegistered = true
        } catch (_: Exception) {
        }
    }

    fun toggle(context: Context): Pair<Boolean, String> {
        ensureSyncedWithSystem(context)
        val next = !_isOn.value
        return setTorch(context, next)
    }

    fun setTorch(context: Context, enable: Boolean): Pair<Boolean, String> {
        ensureSyncedWithSystem(context)
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return Pair(false, "当前手机不支持手电筒控制。")
            val camId = trackedCameraId ?: findBackFlashCameraId(cm)
                ?: return Pair(false, "未检测到可用闪光灯。")
            trackedCameraId = camId
            cm.setTorchMode(camId, enable)
            _isOn.value = enable
            Pair(true, if (enable) "手电筒已打开！用完再点一下即可关闭。" else "手电筒已关闭。")
        } catch (_: Exception) {
            _isOn.value = false
            Pair(false, "闪光灯正被相机或微信占用，暂时无法切换手电筒。")
        }
    }
}
